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
