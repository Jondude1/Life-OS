"""Life OS vault service for Nexus.

The Life OS app keeps its ideas, notes and career coaching in the Obsidian vault through this
small service. It only ever writes inside the vault's "Life OS" folder; it can search the whole
vault so Atlas can recall what's there.

Run:  LIFEOS_VAULT=/path/to/vault uvicorn lifeos_server:app --host 0.0.0.0 --port 8766
Env:
    LIFEOS_VAULT   the Obsidian vault (falls back to ATLAS_VAULT, then ~/Documents/Hermes)
    LIFEOS_TOKEN   if set, every request needs Authorization: Bearer <token> (falls back to ATLAS_TOKEN)
Keep it on Tailscale only.
"""
import os
import re
from datetime import datetime
from pathlib import Path
from typing import Optional

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel

VAULT = Path(os.environ.get("LIFEOS_VAULT") or os.environ.get("ATLAS_VAULT") or str(Path.home() / "Documents" / "Hermes")).expanduser()
ROOT_NAME = "Life OS"
TOKEN = os.environ.get("LIFEOS_TOKEN") or os.environ.get("ATLAS_TOKEN")

app = FastAPI(title="Life OS vault service")


def require_token(authorization: Optional[str] = Header(default=None)):
    if TOKEN and authorization != f"Bearer {TOKEN}":
        raise HTTPException(status_code=401, detail="bad or missing bearer token")


def safe_path(rel: str) -> Path:
    """Resolve a vault-relative path and refuse anything outside the Life OS folder."""
    rel = rel.strip().lstrip("/")
    if not rel.startswith(ROOT_NAME + "/") or not rel.endswith(".md"):
        raise HTTPException(status_code=400, detail=f"path must be '{ROOT_NAME}/....md'")
    root = (VAULT / ROOT_NAME).resolve()
    p = (VAULT / rel).resolve()
    if root not in p.parents:
        raise HTTPException(status_code=400, detail="path escapes the Life OS folder")
    return p


class FileBody(BaseModel):
    path: str
    content: str


class AppendBody(BaseModel):
    path: str
    text: str


@app.get("/lifeos/status", dependencies=[Depends(require_token)])
def status():
    return {"ok": True, "vault": str(VAULT), "vault_exists": VAULT.exists()}


@app.put("/lifeos/file", dependencies=[Depends(require_token)])
def put_file(body: FileBody):
    p = safe_path(body.path)
    p.parent.mkdir(parents=True, exist_ok=True)
    tmp = p.with_suffix(".md.tmp")
    tmp.write_text(body.content, encoding="utf-8")
    tmp.replace(p)
    return {"ok": True, "path": body.path}


@app.post("/lifeos/append", dependencies=[Depends(require_token)])
def append(body: AppendBody):
    p = safe_path(body.path)
    p.parent.mkdir(parents=True, exist_ok=True)
    if not p.exists():
        p.write_text(f"# {p.stem}\n", encoding="utf-8")
    with p.open("a", encoding="utf-8") as f:
        f.write(body.text if body.text.endswith("\n") else body.text + "\n")
    return {"ok": True}


@app.get("/lifeos/file", dependencies=[Depends(require_token)])
def get_file(path: str):
    p = safe_path(path)
    if not p.exists():
        raise HTTPException(status_code=404, detail="not found")
    return {"path": path, "content": p.read_text(encoding="utf-8", errors="ignore"),
            "modified": datetime.fromtimestamp(p.stat().st_mtime).isoformat()}


@app.get("/lifeos/search", dependencies=[Depends(require_token)])
def search(q: str, limit: int = 8):
    """Lines anywhere in the vault that match the most words of q, newest notes first."""
    terms = [t for t in re.split(r"\W+", q.lower()) if len(t) > 2]
    hits = []
    if terms and VAULT.exists():
        files = sorted(VAULT.rglob("*.md"), key=lambda x: x.stat().st_mtime, reverse=True)[:3000]
        for path in files:
            if any(part.startswith(".") for part in path.relative_to(VAULT).parts):
                continue
            try:
                for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
                    low = line.lower()
                    score = sum(1 for t in terms if t in low)
                    if score:
                        hits.append((score, f"{path.stem}: {line.strip()[:260]}"))
            except OSError:
                continue
    hits.sort(key=lambda h: -h[0])
    return {"results": [h[1] for h in hits[:limit]]}
