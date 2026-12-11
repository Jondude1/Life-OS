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
    LIFEOS_RESEARCH_DIR where research jobs are kept (default ~/.config/lifeos/research)
    LIFEOS_HERMES_BIN  the Hermes CLI that does the research (falls back to ATLAS_HERMES_BIN, then ~/.local/bin/hermes)
    LIFEOS_ATLAS   the ATLAS hub, used for research steps when Hermes isn't on this machine (default http://127.0.0.1:8765)
    LIFEOS_RESEARCH_STUB=1  canned research jobs, for trying the app without Hermes
Keep it on Tailscale only.
"""
import ipaddress
import json
import os
import re
import secrets
import shutil
import subprocess
import threading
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


# ---------- Research jobs: ask, watch it work, get a report you can look at ----------
#
# One research service for every client (Life OS on the phone and tablet, Desk Ghost at the desk): a job runs
# here on Nexus, so closing an app never stops it, and any client can list the jobs and open a finished report.
# Hermes does the looking up, one step at a time, under a read-only guard. The job keeps its stage and its
# counters as it goes, so a client can show the work happening, and ends with a report in the Life OS face
# vocabulary (text, numbers, chart, image, sources). Every factual line cites a numbered source; the sources
# block is built here from the pages Hermes actually read, so its links are always the real ones.

RESEARCH_DIR = Path(os.environ.get("LIFEOS_RESEARCH_DIR") or str(Path.home() / ".config" / "lifeos" / "research")).expanduser()
HERMES_BIN = (os.environ.get("LIFEOS_HERMES_BIN") or os.environ.get("ATLAS_HERMES_BIN")
              or shutil.which("hermes") or str(Path.home() / ".local" / "bin" / "hermes"))
ATLAS_HUB = (os.environ.get("LIFEOS_ATLAS") or "http://127.0.0.1:8765").rstrip("/")
ATLAS_TOKEN = os.environ.get("ATLAS_TOKEN")
RESEARCH_STUB = os.environ.get("LIFEOS_RESEARCH_STUB") == "1"
STEP_TIMEOUT_S = 600
STAGES = ["Planning", "Searching", "Reading", "Building the report", "Done"]
GUARD = ("Only look things up. Do not change, send, post, buy, book, sign up for or install anything, "
         "and don't run anything that changes this machine.")
MAX_JOBS_KEPT = 200

_jobs: dict = {}
_procs: dict = {}
_jobs_lock = threading.RLock()
_slots = threading.BoundedSemaphore(2)


class Cancelled(Exception):
    pass


class WorkerError(Exception):
    """A failure told in plain words, shown to Jon as it is."""


def _now() -> float:
    return round(time.time(), 3)


def _save_job(job: dict) -> None:
    RESEARCH_DIR.mkdir(parents=True, exist_ok=True)
    p = RESEARCH_DIR / f"{job['id']}.json"
    tmp = p.with_suffix(".tmp")
    tmp.write_text(json.dumps({k: v for k, v in job.items() if not k.startswith("_")}), encoding="utf-8")
    tmp.replace(p)


def _load_jobs() -> None:
    """Jobs survive a restart of this service. One that was mid-way when it stopped can't be picked up again."""
    _jobs.clear()
    if not RESEARCH_DIR.exists():
        return
    for p in RESEARCH_DIR.glob("*.json"):
        try:
            job = json.loads(p.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        if job.get("state") == "working":
            job.update(state="failed", error="The research service on Nexus restarted before this finished. Retry runs it again.",
                       updated=_now())
            _save_job(job)
        _jobs[job["id"]] = job


def _view(job: dict, full: bool = True) -> dict:
    v = {k: job.get(k) for k in ("id", "topic", "follow_up", "base", "title", "state", "stage", "sources", "blocks",
                                  "summary", "error", "note", "started", "updated", "finished")}
    # What a client shows while it works: the plan, the step it's on, and the last few pages it read.
    v["plan"] = list(job.get("plan") or [])
    v["step"] = int(job.get("step") or 0)
    v["recent"] = list(job.get("recent") or [])
    v["job_id"] = job["id"]
    v["stages"] = STAGES
    if full:
        v["report"] = job.get("report")
    return v


def _set(jid: str, **kw) -> dict:
    with _jobs_lock:
        job = _jobs[jid]
        if job.get("state") != "working":
            raise Cancelled()
        job.update(kw, updated=_now())
        _save_job(job)
        return job


def _check(jid: str) -> None:
    if _jobs.get(jid, {}).get("state") != "working":
        raise Cancelled()


def _stub_answer(prompt: str) -> str:
    time.sleep(1.2)
    if "Reply with only JSON: {\"title\"" in prompt and "\"questions\"" in prompt:
        return json.dumps({"title": "Sample report", "questions": ["What are the options?", "What do they cost?", "What do people say?"]})
    if "\"findings\"" in prompt:
        n = prompt.count("?")
        return json.dumps({"findings": f"- A sample finding for this question [1].\n- Another sample finding [2].",
                           "sources": [{"title": f"Sample source {n}a", "url": f"https://example.com/{n}a"},
                                       {"title": f"Sample source {n}b", "url": f"https://example.com/{n}b"}]})
    return json.dumps({"title": "Sample report", "summary": "This is a sample report from the stand-in researcher, so the app can be tried without Hermes.",
                       "blocks": [{"type": "points", "title": "Key points", "items": ["A sample point [1].", "Another sample point [2]."]},
                                  {"type": "chart", "title": "Sample prices", "kind": "bar", "labels": ["A", "B", "C"], "values": [40, 65, 90], "unit": "$"}]})


def run_hermes(jid: str, prompt: str, timeout: float = STEP_TIMEOUT_S) -> str:
    """One step of the job, done by Hermes on this machine (or by the ATLAS hub's Hermes when it isn't here)."""
    _check(jid)
    if RESEARCH_STUB:
        out = _stub_answer(prompt)
        _check(jid)
        return out
    if os.path.exists(HERMES_BIN):
        try:
            proc = subprocess.Popen([HERMES_BIN, "-z", prompt], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        except OSError as e:
            raise WorkerError(f"Hermes couldn't start on Nexus ({e.strerror or e}).")
        _procs[jid] = proc
        try:
            out, err = proc.communicate(timeout=timeout)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.communicate()
            raise WorkerError("Hermes took too long on one step of the research.")
        finally:
            _procs.pop(jid, None)
        _check(jid)
        if proc.returncode != 0:
            raise WorkerError("Hermes couldn't finish a step: " + ((err or out or "").strip()[:160] or f"it stopped with code {proc.returncode}") + ".")
        if not (out or "").strip():
            raise WorkerError("Hermes didn't say anything back.")
        return out.strip()
    headers = {"Content-Type": "application/json"}
    if ATLAS_TOKEN:
        headers["Authorization"] = f"Bearer {ATLAS_TOKEN}"
    req = urllib.request.Request(f"{ATLAS_HUB}/atlas/delegate", data=json.dumps({"task": prompt}).encode(), headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            answer = str(json.loads(r.read().decode()).get("answer") or "").strip()
    except urllib.error.HTTPError as e:
        raise WorkerError(f"The ATLAS hub couldn't run a research step ({e.code}).")
    except (urllib.error.URLError, OSError, ValueError):
        raise WorkerError("Couldn't reach Hermes: it isn't on Nexus and the ATLAS hub didn't answer.")
    _check(jid)
    if not answer:
        raise WorkerError("Hermes didn't say anything back.")
    return answer


def _json_in(text: str) -> Optional[dict]:
    """The first JSON object in what Hermes said, allowing for code fences and words around it."""
    t = re.sub(r"```(?:json)?", "", text or "")
    start = t.find("{")
    while start != -1:
        depth, in_str, esc = 0, False, False
        for i in range(start, len(t)):
            ch = t[i]
            if in_str:
                esc = (ch == "\\") and not esc
                if ch == '"' and not esc:
                    in_str = False
                elif ch != "\\":
                    esc = False
                continue
            if ch == '"':
                in_str = True
            elif ch == "{":
                depth += 1
            elif ch == "}":
                depth -= 1
                if depth == 0:
                    try:
                        o = json.loads(t[start:i + 1])
                        return o if isinstance(o, dict) else None
                    except ValueError:
                        break
        start = t.find("{", start + 1)
    return None


def _http_url(u) -> Optional[str]:
    u = str(u or "").strip()
    p = urllib.parse.urlparse(u)
    return u if p.scheme in ("http", "https") and p.netloc and " " not in u else None


def _clean_text(s, limit: int) -> str:
    return re.sub(r"[ \t]+\n", "\n", str(s or "")).strip()[:limit]


def report_blocks(raw: list, nsources: int) -> list:
    """The worker's blocks, kept to the face vocabulary: text, numbers, chart and image. Anything else is dropped."""
    out = []
    for b in raw if isinstance(raw, list) else []:
        if not isinstance(b, dict):
            continue
        kind = str(b.get("type") or "").strip().lower()
        title = _clean_text(b.get("title"), 80)
        if kind in ("points", "key_points", "list", "bullets"):
            items = [_clean_text(i if not isinstance(i, dict) else i.get("text"), 400) for i in (b.get("items") or [])]
            items = [i for i in items if i]
            if items:
                out.append({"type": "text", "title": title, "text": "\n".join(f"- {i}" for i in items[:12])})
        elif kind in ("text", "markdown", "doc", "paragraph", "section"):
            text = _clean_text(b.get("text") or b.get("markdown") or b.get("body"), 4000)
            if text:
                out.append({"type": "text", "title": title, "text": text})
        elif kind == "chart":
            labels = [str(x)[:30] for x in (b.get("labels") or [])]
            try:
                values = [float(v) for v in (b.get("values") or [])]
            except (TypeError, ValueError):
                continue
            if 2 <= len(labels) == len(values) <= 20:
                out.append({"type": "chart", "title": title, "kind": "line" if b.get("kind") == "line" else "bar",
                            "labels": labels, "values": values, "unit": _clean_text(b.get("unit"), 12)})
        elif kind in ("image", "picture", "photo"):
            url = _http_url(b.get("url") or b.get("src"))
            if url and url.startswith("https://"):
                out.append({"type": "image", "title": title, "url": url, "caption": _clean_text(b.get("caption"), 200)})
        elif kind in ("numbers", "figures", "stats"):
            items = []
            for i in b.get("items") or []:
                if isinstance(i, dict) and str(i.get("label") or "").strip():
                    items.append({"label": _clean_text(i.get("label"), 60), "value": _clean_text(i.get("value"), 40),
                                  "unit": _clean_text(i.get("unit"), 20), "note": _clean_text(i.get("note"), 200)})
            if items:
                out.append({"type": "numbers", "title": title, "items": items[:12]})
        if len(out) >= 12:
            break
    return out


def _plan(jid: str, topic: str, follow_up: str, prior: Optional[dict]) -> dict:
    lines = [GUARD, "", f'You are planning a research job for Jon on: "{topic}".']
    if follow_up and prior:
        lines += [f'There is already a report, "{prior.get("title", topic)}". Its short version: {prior.get("summary", "")}',
                  f'Jon now asks: "{follow_up}". Plan only what is needed to answer that and update the report.']
    lines += ["Don't look anything up yet.",
              'Reply with only JSON: {"title":"a short report title, under 60 characters","questions":["2 to 5 specific questions to look up on the web"]}']
    o = _json_in(run_hermes(jid, "\n".join(lines))) or {}
    qs = [str(q).strip()[:300] for q in (o.get("questions") or []) if str(q).strip()][:5]
    return {"title": _clean_text(o.get("title"), 60), "questions": qs or [follow_up or topic]}


def _look_up(jid: str, topic: str, question: str) -> dict:
    prompt = "\n".join([GUARD, "", f"Research topic: {topic}", f"Look this up on the web now: {question}",
                        "Read real pages. Use only what they say.",
                        'Reply with only JSON: {"findings":"short markdown bullets of what the pages say, each ending with its source number like [1]",'
                        '"sources":[{"title":"page title","url":"https://..."}]}',
                        "Number the sources from 1 in the order you list them, and list only pages you actually read. "
                        "If you found nothing you can back up, return empty findings and sources."])
    answer = run_hermes(jid, prompt)
    o = _json_in(answer)
    if o is None:
        return {"findings": _clean_text(answer, 3000), "sources": []}
    srcs = []
    for s in o.get("sources") or []:
        url = _http_url(s.get("url") if isinstance(s, dict) else s)
        if url:
            srcs.append({"title": _clean_text((s.get("title") if isinstance(s, dict) else "") or url, 160), "url": url})
    return {"findings": _clean_text(o.get("findings"), 3000), "sources": srcs}


def _renumber(text: str, mapping: dict) -> str:
    return re.sub(r"\[(\d{1,2})\]", lambda m: f"[{mapping[int(m.group(1))]}]" if int(m.group(1)) in mapping else "", text)


def _markdown(report: dict, topic: str) -> str:
    out = [f"# {report.get('title') or topic}", "", f"> Research: {topic}", "", report.get("summary", ""), ""]
    for b in report.get("blocks", []):
        if b.get("title"):
            out += [f"## {b['title']}", ""]
        t = b.get("type")
        if t == "text":
            out += [b.get("text", ""), ""]
        elif t == "numbers":
            out += [f"- {i['label']}: {i.get('value') or 'unknown'} {i.get('unit', '')}".rstrip() for i in b.get("items", [])] + [""]
        elif t == "chart":
            out += [f"- {l}: {v:g} {b.get('unit', '')}".rstrip() for l, v in zip(b.get("labels", []), b.get("values", []))] + [""]
        elif t == "image":
            out += [f"![{b.get('caption', '')}]({b.get('url')})", ""]
        elif t == "sources":
            out += [f"{n}. [{s['title']}]({s['url']})" for n, s in enumerate(b.get("items", []), 1)] + [""]
    return "\n".join(out).strip() + "\n"


def _note_path(title: str) -> str:
    name = re.sub(r"[^\w\- ]+", "", title).strip()[:60] or "Report"
    return f"{ROOT_NAME}/Research/{name}.md"


def _work(jid: str) -> None:
    with _slots:
        try:
            _do_work(jid)
        except Cancelled:
            pass
        except WorkerError as e:
            _fail(jid, str(e))
        except Exception as e:  # noqa: BLE001 - a job must always end in plain words, never hang as "working"
            _fail(jid, f"Something went wrong on Nexus while researching ({type(e).__name__}). Retry runs it again.")


def _fail(jid: str, why: str) -> None:
    with _jobs_lock:
        job = _jobs.get(jid)
        if job and job.get("state") == "working":
            job.update(state="failed", error=why, updated=_now())
            _save_job(job)


def _do_work(jid: str) -> None:
    job = _jobs[jid]
    topic, follow_up = job["topic"], job.get("follow_up") or ""
    base = _jobs.get(job.get("base") or "")
    prior = (base or {}).get("report") if base else None
    _set(jid, stage="Planning")
    plan = _plan(jid, topic, follow_up, prior)
    title = (prior or {}).get("title") or plan["title"] or topic[:60]
    _set(jid, title=title, stage="Searching", plan=plan["questions"], step=0)

    # Sources keep their numbers across a follow-up, so the report's citations stay right.
    sources = []
    if prior:
        for b in prior.get("blocks", []):
            if b.get("type") == "sources":
                sources = [dict(s) for s in b.get("items", [])]
    findings = []
    read = 0
    recent = []
    for i, q in enumerate(plan["questions"]):
        if i:
            _set(jid, stage="Searching", step=i)
        got = _look_up(jid, topic, q)
        mapping = {}
        for n, s in enumerate(got["sources"], 1):
            have = next((i for i, x in enumerate(sources, 1) if x["url"] == s["url"]), None)
            if have is None:
                sources.append(s)
                have = len(sources)
                read += 1
                recent = (recent + [{"title": s["title"], "url": s["url"]}])[-5:]
            mapping[n] = have
        if got["findings"]:
            findings.append(f"Q: {q}\n{_renumber(got['findings'], mapping)}")
        _set(jid, stage="Reading", sources=read, recent=recent, step=i + 1)
    if not sources:
        raise WorkerError("Hermes couldn't find anything it could back up with a source. Try asking it a different way.")

    _set(jid, stage="Building the report")
    lines = [GUARD, "", f"Write a research report for Jon on: {topic}"]
    if prior:
        lines += [f'Update the existing report so it also answers "{follow_up}". Keep what is still right.',
                  "The report so far, as JSON:", json.dumps({k: prior.get(k) for k in ("title", "summary", "blocks")})[:12000]]
    lines += ["", "Findings (each line cites its source number):", "\n\n".join(findings)[:16000], "",
              "Sources:", "\n".join(f"[{n}] {s['title']} — {s['url']}" for n, s in enumerate(sources, 1)), "",
              "Use only what the findings say, and end every factual line with its source number like [3]. "
              "Anything you'd recommend doing is advice in words only.",
              'Reply with only JSON: {"title":"...","summary":"two or three plain sentences: the short answer","blocks":['
              '{"type":"points","title":"Key points","items":["... [1]"]},'
              '{"type":"text","title":"a section","text":"markdown, citing [n]"},'
              '{"type":"chart","title":"...","kind":"bar","labels":["A","B"],"values":[1,2],"unit":"$"} only where numbers from the findings matter,'
              '{"type":"image","url":"https://...","caption":"..."} only for an image a source page actually showed]}',
              "Don't add a sources block; it's added for you."]
    answer = run_hermes(jid, "\n".join(lines))
    o = _json_in(answer)
    blocks = report_blocks((o or {}).get("blocks"), len(sources))
    summary = _clean_text((o or {}).get("summary"), 800)
    if not blocks:
        # A report that can't be read as blocks still reads as text.
        text = summary or _clean_text(re.sub(r"```.*?```", "", answer, flags=re.S), 4000) or "\n\n".join(findings)[:4000]
        blocks = [{"type": "text", "title": "", "text": text}]
        summary = summary or text.split("\n")[0][:400]
    report_title = (prior or {}).get("title") or _clean_text((o or {}).get("title"), 60) or title
    blocks.append({"type": "sources", "title": "Sources", "items": sources[:40]})
    report = {"need": topic, "title": report_title, "summary": summary, "kind": "research", "blocks": blocks}
    _set(jid, blocks=len(blocks))
    note = (base or {}).get("note") or _note_path(report_title)
    try:
        p = safe_path(note)
        if not base and p.exists():
            note = note[:-3] + f" ({jid[-6:]}).md"
            p = safe_path(note)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(_markdown(report, topic), encoding="utf-8")
    except (OSError, HTTPException):
        note = ""
    _set(jid, state="done", stage="Done", title=report_title, summary=summary, report=report, note=note, finished=_now())


class ResearchBody(BaseModel):
    """What a client sends to start research. Life OS sends follow_up and base; DeskGhost sends a follow-up as the
    topic with update_of naming the report it updates. Both mean the same thing here."""
    topic: str = ""
    follow_up: str = ""
    base: str = ""
    update_of: str = ""
    parent_topic: str = ""


def _start_job(topic: str, follow_up: str = "", base: str = "") -> dict:
    jid = "r" + datetime.now().strftime("%y%m%d%H%M%S") + secrets.token_hex(3)
    job = {"id": jid, "topic": topic, "follow_up": follow_up, "base": base, "title": "", "state": "working",
           "stage": STAGES[0], "sources": 0, "blocks": 0, "summary": "", "error": "", "note": "",
           "report": None, "started": _now(), "updated": _now(), "finished": None}
    with _jobs_lock:
        _jobs[jid] = job
        _save_job(job)
        old = sorted(_jobs.values(), key=lambda j: j.get("started") or 0)[:-MAX_JOBS_KEPT]
        for j in old:
            if j.get("state") != "working":
                _jobs.pop(j["id"], None)
                (RESEARCH_DIR / f"{j['id']}.json").unlink(missing_ok=True)
    threading.Thread(target=_work, args=(jid,), daemon=True, name=f"research-{jid}").start()
    return job


# Every route also answers under /atlas/research, the path DeskGhost and other ATLAS clients use, so one service
# serves them all with the same jobs and the same reports.
@app.post("/research", dependencies=[Depends(require_token)])
@app.post("/atlas/research", dependencies=[Depends(require_token)], include_in_schema=False)
def research_start(body: ResearchBody):
    """Starts a research job. A follow_up with base set updates that job's report as a new job."""
    topic, follow_up = body.topic.strip()[:500], body.follow_up.strip()[:500]
    base_id = body.base.strip() or body.update_of.strip()
    if body.update_of.strip() and not follow_up:
        # DeskGhost's shape: the topic it sends is the follow-up ask; the report's own topic stays the topic.
        follow_up, topic = topic, ""
    base = None
    if base_id:
        base = _jobs.get(base_id)
        if base is None:
            raise HTTPException(status_code=404, detail="That report isn't on Nexus any more.")
        topic = topic or base["topic"]
        if follow_up and not base.get("report"):
            raise HTTPException(status_code=409, detail="That report hasn't finished yet.")
    if not topic:
        raise HTTPException(status_code=400, detail="What should I research?")
    return _view(_start_job(topic, follow_up, base["id"] if base else ""))


@app.get("/research", dependencies=[Depends(require_token)])
@app.get("/atlas/research", dependencies=[Depends(require_token)], include_in_schema=False)
def research_list(limit: int = 50):
    jobs = sorted(_jobs.values(), key=lambda j: j.get("updated") or 0, reverse=True)[:max(1, min(limit, MAX_JOBS_KEPT))]
    return {"jobs": [_view(j, full=False) for j in jobs]}


@app.get("/research/{job_id}", dependencies=[Depends(require_token)])
@app.get("/atlas/research/{job_id}", dependencies=[Depends(require_token)], include_in_schema=False)
def research_get(job_id: str):
    job = _jobs.get(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="That research job isn't on Nexus.")
    return _view(job)


@app.post("/research/{job_id}/cancel", dependencies=[Depends(require_token)])
@app.post("/atlas/research/{job_id}/cancel", dependencies=[Depends(require_token)], include_in_schema=False)
def research_cancel(job_id: str):
    with _jobs_lock:
        job = _jobs.get(job_id)
        if job is None:
            raise HTTPException(status_code=404, detail="That research job isn't on Nexus.")
        if job.get("state") == "working":
            job.update(state="cancelled", error="You cancelled this before it finished.", updated=_now())
            _save_job(job)
    proc = _procs.get(job_id)
    if proc is not None and proc.poll() is None:
        proc.kill()
    return _view(job)


_load_jobs()
