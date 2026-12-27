"""Memanggil perangkat DropBridge lain lewat dbp/1 (HTTP biasa sampai TLS, lihat PEKERJAAN_TERTUNDA T1)."""
import hmac
import http.client
import json
import secrets
import threading
import time
from urllib.parse import quote

from ..config import os_label
from ..version import VERSION
from . import core

UA = f"DropBridge-PC/{VERSION} ({os_label()})"


class Unreachable(Exception):
    pass


_proven: dict[tuple[str, str], float] = {}  # (alamat, id) -> waktu terbukti
PROVEN_SECONDS = 300


def verify(addr: str, pid: str, timeout: float = 3.0) -> dict | None:
    """4.2.10: perangkat di alamat ini benar perangkat Tepercaya [pid]? Ia harus membuktikan tahu rahasia pasangan
    (tanpa rahasia dikirim). Versi lama yang belum bisa membuktikan masih diterima, sampai sekali saja membuktikan."""
    t = core.trusted(pid)
    if not t or not t.get("secret"):
        return None
    nonce = secrets.token_hex(16)
    try:
        st, d = call(addr, "GET", f"/dbp/1/info?nonce={nonce}", timeout=timeout)
    except Unreachable:
        return None
    if st != 200 or d.get("id") != pid:
        return None
    got = str(d.get("proof") or "")
    if not got:
        return None if t.get("proves") else d
    if not hmac.compare_digest(got, core.proof(t["secret"], nonce, pid, core.me()["id"])):
        return None
    core.mark_proves(pid)
    _proven[(addr, pid)] = time.time()
    return d


def _ensure(addr: str, peer: dict) -> None:
    """Rahasia hanya dikirim ke alamat yang sudah membuktikan diri (±5 menit)."""
    pid = peer.get("id", "")
    hit = _proven.get((addr, pid))
    if hit and time.time() - hit < PROVEN_SECONDS:
        return
    if verify(addr, pid) is None:
        raise Unreachable("Perangkat di alamat ini tidak bisa membuktikan dirinya")
    _proven.setdefault((addr, pid), time.time())


_checking: dict[str, float] = {}


def confirm_later(pid: str, addr: str) -> None:
    """Siaran UDP membawa alamat/nama baru: cek di latar (paling sering sekali per menit per perangkat)."""
    now = time.time()
    if now - _checking.get(pid, 0) < 60:
        return
    _checking[pid] = now

    def run():
        d = verify(addr, pid, timeout=2.5)
        if d is not None:
            core.seen(pid, addr)
            core.rename_trusted(pid, str(d.get("name") or ""))
    threading.Thread(target=run, daemon=True).start()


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
    if peer and peer.get("secret"):
        _ensure(addr, peer)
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
    if peer and peer.get("secret"):
        _ensure(addr, peer)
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
        d = verify(a, pid, timeout=2.5) if t else info(a, timeout=2.5)
        if d and d.get("id") == pid:
            _where[pid] = (a, time.time())
            core.seen(pid, a)
            if t:
                core.rename_trusted(pid, str(d.get("name") or ""))
            return a
    _where.pop(pid, None)
    return None


def q(s: str) -> str:
    return quote(s, safe="")
