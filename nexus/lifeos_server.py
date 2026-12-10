"""Life OS vault service for Nexus.

The Life OS app keeps its ideas, notes and career coaching in the Obsidian vault through this
small service. It only ever writes inside the vault's "Life OS" folder; it can search the whole
vault so Atlas can recall what's there. It is also the app's bridge to Home Assistant, so the
phone never holds a Home Assistant token.

No tokens to paste: a request is let in when it comes from one of Jon's own devices on his tailnet
(Tailscale says who owns the calling device, and it must be the same person who owns Nexus).
A bearer token still works too, for anything that isn't on the tailnet.

Run:  LIFEOS_VAULT=/path/to/vault uvicorn lifeos_server:app --host 0.0.0.0 --port 8766
Env:
    LIFEOS_VAULT   the Obsidian vault (falls back to ATLAS_VAULT, then ~/Documents/Hermes)
    LIFEOS_TOKEN   optional: a bearer token that is also accepted (falls back to ATLAS_TOKEN)
    LIFEOS_HA_STORE where the Home Assistant sign-in is kept (default ~/.config/lifeos/home-assistant.json)
Keep it on Tailscale only.
"""
import ipaddress
import json
import os
import re
import secrets
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path
from typing import Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import HTMLResponse, RedirectResponse, Response
from pydantic import BaseModel
from starlette.concurrency import run_in_threadpool

VAULT = Path(os.environ.get("LIFEOS_VAULT") or os.environ.get("ATLAS_VAULT") or str(Path.home() / "Documents" / "Hermes")).expanduser()
ROOT_NAME = "Life OS"
TOKEN = os.environ.get("LIFEOS_TOKEN") or os.environ.get("ATLAS_TOKEN")

app = FastAPI(title="Life OS vault service")


TAILNET = [ipaddress.ip_network("100.64.0.0/10"), ipaddress.ip_network("fd7a:115c:a1e0::/48")]
_who_cache: dict = {}


def _tailscale_json(*args: str) -> Optional[dict]:
    try:
        out = subprocess.run(["tailscale", args[0], "--json", *args[1:]], capture_output=True, text=True, timeout=4)
        return json.loads(out.stdout) if out.returncode == 0 and out.stdout.strip() else None
    except (OSError, ValueError, subprocess.SubprocessError):
        return None


def _owner() -> Optional[str]:
    """The Tailscale login that owns this node (Nexus), or None when Tailscale can't be asked."""
    hit = _who_cache.get("__self__")
    if hit and time.time() - hit[1] < 600:
        return hit[0]
    st = _tailscale_json("status")
    login = None
    if st:
        uid = str((st.get("Self") or {}).get("UserID", ""))
        login = ((st.get("User") or {}).get(uid) or {}).get("LoginName")
    _who_cache["__self__"] = (login, time.time())
    return login


def _login_of(ip: str) -> Optional[str]:
    hit = _who_cache.get(ip)
    if hit and time.time() - hit[1] < 600:
        return hit[0]
    w = _tailscale_json("whois", ip)
    login = ((w or {}).get("UserProfile") or {}).get("LoginName")
    _who_cache[ip] = (login, time.time())
    return login


def own_device(ip: Optional[str]) -> bool:
    """True for Nexus itself, or a device on the tailnet that belongs to the person who owns Nexus."""
    if not ip:
        return False
    try:
        addr = ipaddress.ip_address(ip)
    except ValueError:
        return False
    if addr.is_loopback:
        return True
    if not any(addr in n for n in TAILNET):
        return False
    owner = _owner()
    if owner is None:
        # Tailscale can't be asked (no CLI): the tailnet itself is the fence, as before.
        return True
    return _login_of(ip) == owner


def require_token(request: Request, authorization: Optional[str] = Header(default=None)):
    if TOKEN and authorization == f"Bearer {TOKEN}":
        return
    if own_device(request.client.host if request.client else None):
        return
    raise HTTPException(status_code=403, detail="only your own devices on your tailnet can use this")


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
    return {"ok": True, "vault": str(VAULT), "vault_exists": VAULT.exists(), "home_assistant": ha_load() is not None}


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


# ---------- Home Assistant, signed in once, kept on Nexus ----------
#
# The app sends Jon here to sign in to Home Assistant the normal way (its own login page). Home Assistant
# hands this service the sign-in, which stays on Nexus, and the app talks to the house through /lifeos/ha/api.
# Home Assistant allows this without any setup because the sign-in comes back to the same address it was asked
# from (IndieAuth: the client id and the redirect share a host).

HA_STORE = Path(os.environ.get("LIFEOS_HA_STORE") or str(Path.home() / ".config" / "lifeos" / "home-assistant.json")).expanduser()
_pending: dict = {}


def ha_load() -> Optional[dict]:
    try:
        return json.loads(HA_STORE.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def ha_save(d: dict) -> None:
    HA_STORE.parent.mkdir(parents=True, exist_ok=True)
    tmp = HA_STORE.with_suffix(".tmp")
    tmp.write_text(json.dumps(d), encoding="utf-8")
    os.chmod(tmp, 0o600)
    tmp.replace(HA_STORE)


def _ha_address(raw: str) -> str:
    """Only a Home Assistant on this machine or the tailnet, so this can't be pointed anywhere else."""
    u = urllib.parse.urlparse(raw.strip().rstrip("/"))
    if u.scheme not in ("http", "https") or not u.hostname:
        raise HTTPException(status_code=400, detail="Home Assistant address must be http(s)://host:port")
    host = u.hostname
    try:
        ok = ipaddress.ip_address(host).is_loopback or any(ipaddress.ip_address(host) in n for n in TAILNET)
    except ValueError:
        ok = "." not in host or host.endswith(".ts.net") or host.endswith(".local")
    if not ok:
        raise HTTPException(status_code=400, detail="Home Assistant must be on this machine or the tailnet")
    return f"{u.scheme}://{u.netloc}"


def _token_call(ha: str, form: dict) -> dict:
    req = urllib.request.Request(f"{ha}/auth/token", data=urllib.parse.urlencode(form).encode(),
                                 headers={"Content-Type": "application/x-www-form-urlencoded"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        raise HTTPException(status_code=502, detail=f"Home Assistant refused the sign-in ({e.code})")
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise HTTPException(status_code=502, detail=f"couldn't reach Home Assistant ({e})")


def _access_token() -> tuple:
    d = ha_load()
    if not d:
        raise HTTPException(status_code=409, detail="Home Assistant isn't connected yet: open Systems in Life OS and tap Connect")
    if d.get("access_token") and d.get("expires_at", 0) > time.time() + 30:
        return d["ha"], d["access_token"]
    t = _token_call(d["ha"], {"grant_type": "refresh_token", "refresh_token": d["refresh_token"], "client_id": d["client_id"]})
    d["access_token"] = t["access_token"]
    d["expires_at"] = time.time() + int(t.get("expires_in", 1800))
    ha_save(d)
    return d["ha"], d["access_token"]


def _base(request: Request) -> str:
    return f"{request.url.scheme}://{request.url.netloc}"


@app.get("/lifeos/ha/connect", dependencies=[Depends(require_token)])
def ha_connect(request: Request, ha: str):
    """Opened in the phone's browser: goes on to Home Assistant's own sign-in page."""
    address = _ha_address(ha)
    for k in [k for k, v in _pending.items() if time.time() - v["at"] > 900]:
        _pending.pop(k, None)
    state = secrets.token_urlsafe(24)
    client_id = _base(request) + "/"
    _pending[state] = {"ha": address, "client_id": client_id, "at": time.time()}
    q = urllib.parse.urlencode({"response_type": "code", "client_id": client_id,
                                "redirect_uri": _base(request) + "/lifeos/ha/callback", "state": state})
    return RedirectResponse(f"{address}/auth/authorize?{q}", status_code=302)


@app.get("/lifeos/ha/callback", response_class=HTMLResponse, dependencies=[Depends(require_token)])
def ha_callback(code: str = "", state: str = ""):
    p = _pending.pop(state, None)
    if not p or not code:
        raise HTTPException(status_code=400, detail="that sign-in link has expired; start again from Life OS")
    t = _token_call(p["ha"], {"grant_type": "authorization_code", "code": code, "client_id": p["client_id"]})
    ha_save({"ha": p["ha"], "client_id": p["client_id"], "refresh_token": t["refresh_token"],
             "access_token": t.get("access_token", ""), "expires_at": time.time() + int(t.get("expires_in", 1800))})
    return HTMLResponse("<!doctype html><meta name=viewport content='width=device-width'>"
                        "<body style='background:#000;color:#fff;font:18px system-ui;padding:32px'>"
                        "<h2>Home Assistant is connected</h2><p>You can close this and go back to Life OS.</p></body>")


@app.get("/lifeos/ha/status", dependencies=[Depends(require_token)])
def ha_status():
    d = ha_load()
    return {"connected": d is not None, "ha": (d or {}).get("ha", "")}


@app.post("/lifeos/ha/disconnect", dependencies=[Depends(require_token)])
def ha_disconnect():
    d = ha_load()
    if d:
        try:
            req = urllib.request.Request(f"{d['ha']}/auth/revoke", data=urllib.parse.urlencode({"token": d["refresh_token"]}).encode(),
                                         headers={"Content-Type": "application/x-www-form-urlencoded"}, method="POST")
            urllib.request.urlopen(req, timeout=10).close()
        except (urllib.error.URLError, OSError):
            pass
        HA_STORE.unlink(missing_ok=True)
    return {"ok": True}


def _forward(method: str, path: str, query: str, body: bytes, content_type: str) -> Response:
    ha, tok = _access_token()
    url = f"{ha}/api/{path}" + (f"?{query}" if query else "")
    req = urllib.request.Request(url, data=body if method == "POST" else None, method=method,
                                 headers={"Authorization": f"Bearer {tok}", "Content-Type": content_type or "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return Response(r.read(), status_code=r.status, media_type=r.headers.get("Content-Type"))
    except urllib.error.HTTPError as e:
        return Response(e.read(), status_code=e.code, media_type=e.headers.get("Content-Type"))
    except (urllib.error.URLError, OSError) as e:
        raise HTTPException(status_code=502, detail=f"couldn't reach Home Assistant ({e})")


@app.api_route("/lifeos/ha/api/{path:path}", methods=["GET", "POST"], dependencies=[Depends(require_token)])
async def ha_api(path: str, request: Request):
    """Home Assistant's REST API, with the sign-in added here on Nexus."""
    if ".." in path.split("/"):
        raise HTTPException(status_code=400, detail="bad path")
    body = await request.body()
    return await run_in_threadpool(_forward, request.method, path, request.url.query, body, request.headers.get("content-type", ""))
