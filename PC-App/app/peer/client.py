"""Memanggil perangkat DropBridge lain lewat dbp/1 (HTTP biasa sampai 4.3)."""
import http.client
import json
import time
from urllib.parse import quote

from ..config import os_label
from ..version import VERSION
from . import core

UA = f"DropBridge-PC/{VERSION} ({os_label()})"


class Unreachable(Exception):
    pass


def _headers(peer: dict | None, ctype: str = "application/json") -> dict:
    h = {"User-Agent": UA, "Content-Type": ctype, "X-DBP-From": core.me()["id"]}
    if peer and peer.get("secret"):
        h["Authorization"] = "Bearer " + peer["secret"]
    return h


def _split(addr: str) -> tuple[str, int]:
    addr = addr.replace("http://", "").rstrip("/")
    host, _, port = addr.rpartition(":")
    if not host:
        return addr, 8000
    return host.strip("[]"), int(port or 8000)


def call(addr: str, method: str, path: str, peer: dict | None = None, body=None, raw: bytes | None = None,
         timeout: float = 10.0, stream=None, length: int = 0):
    """Kembalikan (status, json). Galat jaringan → Unreachable."""
    host, port = _split(addr)
    conn = http.client.HTTPConnection(host, port, timeout=timeout)
    try:
        if stream is not None:
            h = _headers(peer, "application/octet-stream")
            h["Content-Length"] = str(length)
            conn.putrequest(method, path)
            for k, v in h.items():
                conn.putheader(k, v)
            conn.endheaders()
            left = length
            while left > 0:
                chunk = stream.read(min(1024 * 1024, left))
                if not chunk:
                    break
                conn.send(chunk)
                left -= len(chunk)
        elif raw is not None:
            conn.request(method, path, body=raw, headers=_headers(peer, "application/octet-stream"))
        else:
            conn.request(method, path, body=json.dumps(body).encode() if body is not None else None, headers=_headers(peer))
        r = conn.getresponse()
        data = r.read()
        try:
            return r.status, json.loads(data.decode("utf-8") or "{}")
        except ValueError:
            return r.status, {}
    except (OSError, http.client.HTTPException) as e:
        raise Unreachable(e.__class__.__name__)
    finally:
        conn.close()


def open_stream(addr: str, path: str, peer: dict | None, timeout: float = 20.0):
    """GET yang hasilnya dialirkan (unduh file / ZIP). Kembalikan (conn, response)."""
    host, port = _split(addr)
    conn = http.client.HTTPConnection(host, port, timeout=timeout)
    try:
        conn.request("GET", path, headers=_headers(peer))
        return conn, conn.getresponse()
    except (OSError, http.client.HTTPException) as e:
        conn.close()
        raise Unreachable(e.__class__.__name__)


def info(addr: str, timeout: float = 3.0) -> dict | None:
    try:
        st, d = call(addr, "GET", "/dbp/1/info", timeout=timeout)
    except Unreachable:
        return None
    return d if st == 200 and d.get("dbp") == core.DBP and d.get("id") else None


_where: dict[str, tuple[str, float]] = {}  # id -> (alamat yang terakhir berhasil, waktu)


def locate(pid: str, fresh: bool = False) -> str | None:
    """Alamat perangkat yang bisa dihubungi sekarang: sekitar dulu, lalu alamat yang diingat. Hasil disimpan ±20 dtk."""
    hit = _where.get(pid)
    if hit and not fresh and time.time() - hit[1] < 20:
        return hit[0]
    cands: list[str] = []
    n = core.nearby_one(pid)
    if n:
        cands.append(n["addr"])
    t = core.trusted(pid)
    for a in (t or {}).get("addrs", []):
        if a not in cands:
            cands.append(a)
    for a in cands:
        d = info(a, timeout=2.5)
        if d and d.get("id") == pid:
            _where[pid] = (a, time.time())
            core.seen(pid, a)
            return a
    _where.pop(pid, None)
    return None


def q(s: str) -> str:
    return quote(s, safe="")
