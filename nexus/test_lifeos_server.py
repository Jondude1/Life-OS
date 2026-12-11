"""Checks for the Life OS vault service: who gets in without a token, and the Home Assistant bridge."""
import importlib
import io
import json
import time
import urllib.parse

import pytest
from fastapi.testclient import TestClient


@pytest.fixture()
def srv(tmp_path, monkeypatch):
    monkeypatch.setenv("LIFEOS_VAULT", str(tmp_path / "vault"))
    monkeypatch.setenv("LIFEOS_HA_STORE", str(tmp_path / "ha.json"))
    monkeypatch.setenv("LIFEOS_RESEARCH_DIR", str(tmp_path / "research"))
    monkeypatch.delenv("LIFEOS_TOKEN", raising=False)
    monkeypatch.delenv("ATLAS_TOKEN", raising=False)
    import lifeos_server
    m = importlib.reload(lifeos_server)
    (tmp_path / "vault" / "Life OS").mkdir(parents=True)
    return m


def ts(m, owner, logins):
    """Pretend Tailscale answers: this node belongs to owner; logins maps caller IPs to their owners."""
    def fake(*args):
        if args[0] == "status":
            return None if owner is None else {"Self": {"UserID": 1}, "User": {"1": {"LoginName": owner}}}
        return {"UserProfile": {"LoginName": logins.get(args[1])}} if args[1] in logins else None
    m._tailscale_json = fake
    m._who_cache.clear()


def test_own_devices_get_in_without_a_token(srv):
    ts(srv, "jon@example.com", {"100.70.1.2": "jon@example.com", "100.70.1.3": "someone@example.com"})
    assert srv.own_device("127.0.0.1")
    assert srv.own_device("100.70.1.2")
    assert not srv.own_device("100.70.1.3")      # someone else's device on a shared tailnet
    assert not srv.own_device("192.168.1.20")    # the home network, not the tailnet
    assert not srv.own_device("8.8.8.8")
    assert not srv.own_device("testclient")


def test_without_tailscale_the_tailnet_is_the_fence(srv):
    ts(srv, None, {})
    assert srv.own_device("100.70.1.3")
    assert not srv.own_device("192.168.1.20")


def test_strangers_are_turned_away_and_a_token_still_works(srv, monkeypatch):
    c = TestClient(srv.app)
    assert c.get("/lifeos/status").status_code == 403
    monkeypatch.setattr(srv, "TOKEN", "t0k")
    assert c.get("/lifeos/status", headers={"Authorization": "Bearer t0k"}).status_code == 200
    assert c.get("/lifeos/status", headers={"Authorization": "Bearer nope"}).status_code == 403


def test_files_stay_inside_the_life_os_folder(srv, monkeypatch):
    monkeypatch.setattr(srv, "own_device", lambda ip: True)
    c = TestClient(srv.app)
    assert c.put("/lifeos/file", json={"path": "Life OS/Ideas.md", "content": "# Ideas\n"}).status_code == 200
    assert c.get("/lifeos/file", params={"path": "Life OS/Ideas.md"}).json()["content"] == "# Ideas\n"
    assert c.put("/lifeos/file", json={"path": "Life OS/../secrets.md", "content": "x"}).status_code == 400
    assert c.put("/lifeos/file", json={"path": "Other/x.md", "content": "x"}).status_code == 400


def test_home_assistant_sign_in_and_bridge(srv, monkeypatch):
    monkeypatch.setattr(srv, "own_device", lambda ip: True)
    c = TestClient(srv.app, base_url="http://100.65.0.9:8766")
    assert c.get("/lifeos/ha/status").json()["connected"] is False
    assert c.get("/lifeos/ha/api/").status_code == 409

    # Only a Home Assistant on the tailnet or this machine.
    assert c.get("/lifeos/ha/connect", params={"ha": "https://evil.example.com"}, follow_redirects=False).status_code == 400

    r = c.get("/lifeos/ha/connect", params={"ha": "http://100.65.0.9:8123"}, follow_redirects=False)
    assert r.status_code == 302
    loc = urllib.parse.urlparse(r.headers["location"])
    q = dict(urllib.parse.parse_qsl(loc.query))
    assert loc.netloc == "100.65.0.9:8123" and loc.path == "/auth/authorize"
    # Home Assistant accepts this with no setup because the client id and the redirect share a host.
    assert q["client_id"] == "http://100.65.0.9:8766/"
    assert q["redirect_uri"] == "http://100.65.0.9:8766/lifeos/ha/callback"

    calls = []

    def token_call(ha, form):
        calls.append((ha, form))
        if form["grant_type"] == "authorization_code":
            return {"access_token": "a1", "refresh_token": "r1", "expires_in": 1800}
        return {"access_token": "a2", "expires_in": 1800}
    monkeypatch.setattr(srv, "_token_call", token_call)

    assert c.get("/lifeos/ha/callback", params={"code": "c", "state": "forged"}).status_code == 400
    r = c.get("/lifeos/ha/callback", params={"code": "c", "state": q["state"]})
    assert r.status_code == 200 and "connected" in r.text
    assert calls[0][1] == {"grant_type": "authorization_code", "code": "c", "client_id": "http://100.65.0.9:8766/"}
    assert c.get("/lifeos/ha/callback", params={"code": "c", "state": q["state"]}).status_code == 400   # used once
    saved = json.loads(srv.HA_STORE.read_text())
    assert saved["refresh_token"] == "r1" and oct(srv.HA_STORE.stat().st_mode & 0o777) == "0o600"
    assert c.get("/lifeos/ha/status").json() == {"connected": True, "ha": "http://100.65.0.9:8123"}

    seen = {}

    class Resp(io.BytesIO):
        status = 200
        headers = {"Content-Type": "application/json"}
        def __enter__(self): return self
        def __exit__(self, *a): pass

    def urlopen(req, timeout=0):
        seen["url"] = req.full_url; seen["auth"] = req.headers.get("Authorization"); seen["body"] = req.data
        return Resp(b'{"response":{"speech":{"plain":{"speech":"Turned on the lights"}}}}')
    monkeypatch.setattr(srv.urllib.request, "urlopen", urlopen)
    r = c.post("/lifeos/ha/api/conversation/process", json={"text": "lights on"})
    assert r.status_code == 200 and "Turned on" in r.text
    assert seen["url"] == "http://100.65.0.9:8123/api/conversation/process"
    assert seen["auth"] == "Bearer a1" and json.loads(seen["body"]) == {"text": "lights on"}

    # An expired sign-in is refreshed on Nexus; the phone never sees either token.
    saved["expires_at"] = time.time() - 5
    srv.ha_save(saved)
    c.get("/lifeos/ha/api/")
    assert calls[-1][1]["grant_type"] == "refresh_token" and seen["auth"] == "Bearer a2"
    assert c.get("/lifeos/ha/api/../secrets").status_code in (400, 404)


# ---------- Research jobs ----------

def wait(c, jid, until=("done", "failed", "cancelled"), timeout=10):
    end = time.time() + timeout
    while time.time() < end:
        j = c.get(f"/research/{jid}").json()
        if j["state"] in until:
            return j
        time.sleep(0.02)
    raise AssertionError(f"job {jid} still {j['state']} at {j['stage']}")


class FakeHermes:
    """Answers each research step the way Hermes would, and records what it was asked."""
    def __init__(self, report=None, sources=None):
        self.prompts = []
        self.report = report
        self.sources = sources

    def __call__(self, jid, prompt, timeout=0):
        self.prompts.append(prompt)
        if '"questions"' in prompt and "Don't look anything up yet" in prompt:
            return 'Here you go:\n```json\n{"title":"Bird cameras","questions":["Which cameras work on family Wi-Fi?","What do they cost?"]}\n```'
        if '"findings"' in prompt:
            n = 1 if "Which" in prompt else 2
            srcs = self.sources if self.sources is not None else [
                {"title": f"Review {n}", "url": f"https://example.com/review-{n}"},
                {"title": "Shared guide", "url": "https://example.com/guide"}]
            return json.dumps({"findings": f"- Finding {n} [1]\n- Also seen in the guide [2]", "sources": srcs})
        return self.report if self.report is not None else json.dumps({
            "title": "Bird cameras", "summary": "Two cameras fit; the cheaper one needs a hub.",
            "blocks": [{"type": "points", "title": "Key points", "items": ["Camera A works on 2.4 GHz [1]", "Camera B is $60 [2]"]},
                       {"type": "chart", "title": "Price", "kind": "bar", "labels": ["A", "B"], "values": [90, 60], "unit": "$"},
                       {"type": "image", "url": "https://example.com/a.jpg", "caption": "Camera A"},
                       {"type": "image", "url": "javascript:alert(1)"},
                       {"type": "video", "url": "https://example.com/v.mp4"},
                       {"type": "sources", "items": [{"title": "made up", "url": "https://fake.example"}]}]})


@pytest.fixture()
def research(srv, monkeypatch, tmp_path):
    monkeypatch.setattr(srv, "own_device", lambda ip: True)
    monkeypatch.setattr(srv, "RESEARCH_DIR", tmp_path / "research")
    srv._jobs.clear()
    return srv


def test_a_research_job_reports_progress_and_ends_with_a_report(research, monkeypatch):
    hermes = FakeHermes()
    monkeypatch.setattr(research, "run_hermes", hermes)
    c = TestClient(research.app)
    r = c.post("/research", json={"topic": "family Wi-Fi bird cameras for my aunt"})
    assert r.status_code == 200
    first = r.json()
    assert first["job_id"] and first["state"] == "working" and first["stages"][0] == "Planning"
    j = wait(c, first["job_id"])
    assert j["state"] == "done" and j["stage"] == "Done" and j["title"] == "Bird cameras"
    assert j["sources"] == 3                     # the guide both steps read counts once
    rep = j["report"]
    assert rep["need"] == "family Wi-Fi bird cameras for my aunt" and rep["summary"].startswith("Two cameras")
    types = [b["type"] for b in rep["blocks"]]
    assert types == ["text", "chart", "image", "sources"]     # bad image, video and the made-up sources are dropped
    assert j["blocks"] == 4
    # What a client shows while it works: the plan, how far through it is, and the latest pages read.
    assert len(j["plan"]) >= 2 and j["step"] == len(j["plan"])
    assert [s["url"] for s in j["recent"]] == ["https://example.com/review-1", "https://example.com/guide", "https://example.com/review-2"]
    assert rep["blocks"][0]["text"].startswith("- Camera A")
    # The sources block is the pages Hermes read, numbered as the findings cite them.
    assert [s["url"] for s in rep["blocks"][-1]["items"]] == [
        "https://example.com/review-1", "https://example.com/guide", "https://example.com/review-2"]
    build = hermes.prompts[-1]
    assert "Finding 2 [3]" in build and "Also seen in the guide [2]" in build
    # Every step carries the read-only guard.
    assert all("Only look things up" in p for p in hermes.prompts)
    # The report is in the vault too, and listed for any client.
    md = (research.VAULT / "Life OS" / "Research" / "Bird cameras.md").read_text()
    assert "# Bird cameras" in md and "[Review 1](https://example.com/review-1)" in md
    listed = c.get("/research").json()["jobs"]
    assert listed[0]["job_id"] == first["job_id"] and "report" not in listed[0]


def test_a_report_that_isnt_json_falls_back_to_readable_text(research, monkeypatch):
    monkeypatch.setattr(research, "run_hermes", FakeHermes(report="Short version: get camera A. It works on 2.4 GHz."))
    c = TestClient(research.app)
    j = wait(c, c.post("/research", json={"topic": "bird cameras"}).json()["job_id"])
    assert j["state"] == "done"
    assert [b["type"] for b in j["report"]["blocks"]] == ["text", "sources"]
    assert "get camera A" in j["report"]["blocks"][0]["text"] and j["summary"].startswith("Short version")


def test_nothing_backed_by_a_source_fails_in_plain_words(research, monkeypatch):
    monkeypatch.setattr(research, "run_hermes", FakeHermes(sources=[]))
    c = TestClient(research.app)
    j = wait(c, c.post("/research", json={"topic": "bird cameras"}).json()["job_id"])
    assert j["state"] == "failed" and "back up with a source" in j["error"] and j["report"] is None


def test_a_worker_failure_is_told_plainly(research, monkeypatch):
    def broken(jid, prompt, timeout=0):
        raise research.WorkerError("Couldn't reach Hermes: it isn't on Nexus and the ATLAS hub didn't answer.")
    monkeypatch.setattr(research, "run_hermes", broken)
    c = TestClient(research.app)
    j = wait(c, c.post("/research", json={"topic": "bird cameras"}).json()["job_id"])
    assert j["state"] == "failed" and j["error"].startswith("Couldn't reach Hermes")


def test_cancel_stops_the_job_and_says_so(research, monkeypatch):
    import threading
    gate = threading.Event()

    def slow(jid, prompt, timeout=0):
        gate.wait(5)
        research._check(jid)
        return "{}"
    monkeypatch.setattr(research, "run_hermes", slow)
    c = TestClient(research.app)
    jid = c.post("/research", json={"topic": "bird cameras"}).json()["job_id"]
    r = c.post(f"/research/{jid}/cancel").json()
    assert r["state"] == "cancelled" and "cancelled" in r["error"]
    gate.set()
    time.sleep(0.2)
    j = c.get(f"/research/{jid}").json()
    assert j["state"] == "cancelled" and j["report"] is None    # the worker doesn't overwrite a cancel


def test_a_follow_up_updates_the_same_report(research, monkeypatch):
    hermes = FakeHermes()
    monkeypatch.setattr(research, "run_hermes", hermes)
    c = TestClient(research.app)
    first = wait(c, c.post("/research", json={"topic": "bird cameras"}).json()["job_id"])
    assert c.post("/research", json={"follow_up": "what about battery life?", "base": "nope"}).status_code == 404
    r = c.post("/research", json={"follow_up": "what about battery life?", "base": first["job_id"]}).json()
    assert r["topic"] == "bird cameras" and r["base"] == first["job_id"]
    j = wait(c, r["job_id"])
    assert j["state"] == "done" and j["title"] == "Bird cameras" and j["note"] == first["note"]
    assert any("what about battery life?" in p for p in hermes.prompts)
    assert j["sources"] == 0    # every page it read was already in the report
    assert len(j["report"]["blocks"][-1]["items"]) == 3


def test_deskghost_reaches_the_same_jobs_under_its_own_paths(research, monkeypatch):
    """DeskGhost (ATLAS issue 5) calls /atlas/research and sends a follow-up as the topic with update_of."""
    hermes = FakeHermes()
    monkeypatch.setattr(research, "run_hermes", hermes)
    c = TestClient(research.app)
    started = c.post("/atlas/research", json={"topic": "bird cameras", "from": "desk"})
    assert started.status_code == 200 and started.json()["job_id"]
    first = wait(c, started.json()["job_id"])
    # The same job, read through either path, and listed for both apps.
    desk = c.get(f"/atlas/research/{first['job_id']}").json()
    assert desk["state"] == "done" and desk["report"]["title"] == "Bird cameras"
    assert isinstance(desk["sources"], int) and isinstance(desk["blocks"], int) and isinstance(desk["started"], float)
    assert {b["type"] for b in desk["report"]["blocks"]} >= {"text", "sources"}
    assert first["job_id"] in [j["job_id"] for j in c.get("/atlas/research?limit=10").json()["jobs"]]
    # DeskGhost's follow-up: the ask is the topic, update_of names the report.
    r = c.post("/atlas/research", json={"topic": "what about battery life?", "from": "desk",
                                        "update_of": first["job_id"], "parent_topic": "bird cameras"}).json()
    assert r["topic"] == "bird cameras" and r["follow_up"] == "what about battery life?" and r["base"] == first["job_id"]
    assert wait(c, r["job_id"])["state"] == "done"
    assert c.post("/atlas/research", json={"topic": "x", "update_of": "gone"}).status_code == 404
    assert c.post(f"/atlas/research/{r['job_id']}/cancel").json()["state"] == "done"


def test_jobs_survive_a_restart_and_an_unfinished_one_says_why(research, monkeypatch):
    monkeypatch.setattr(research, "run_hermes", FakeHermes())
    c = TestClient(research.app)
    done = wait(c, c.post("/research", json={"topic": "bird cameras"}).json()["job_id"])
    stuck = dict(done, id="rstuck", state="working", stage="Reading", report=None)
    research._save_job(stuck)
    research._load_jobs()
    assert c.get(f"/research/{done['job_id']}").json()["report"]["title"] == "Bird cameras"
    s = c.get("/research/rstuck").json()
    assert s["state"] == "failed" and "restarted" in s["error"]


def test_research_needs_a_topic_and_an_own_device(srv, monkeypatch, tmp_path):
    monkeypatch.setattr(srv, "RESEARCH_DIR", tmp_path / "research")
    c = TestClient(srv.app)
    assert c.post("/research", json={"topic": "x"}).status_code == 403
    monkeypatch.setattr(srv, "own_device", lambda ip: True)
    assert c.post("/research", json={"topic": "  "}).status_code == 400
    assert c.get("/research/missing").status_code == 404


def test_json_is_found_inside_chatter(srv):
    assert srv._json_in('Sure! {"a": {"b": "}"}} and more') == {"a": {"b": "}"}}
    assert srv._json_in("no json here") is None
