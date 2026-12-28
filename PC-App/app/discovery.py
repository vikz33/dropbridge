"""Penemuan lewat UDP port 47800.

- 3.x: HP menyiarkan 'DROPBRIDGE?', PC menjawab nama dan port (tetap dijawab sampai 4.2 untuk HP 3.x).
- 4.0 (dbp/1): pesan JSON {"dbp":1,"t":"who"} dijawab {"t":"hello",...}; laptop juga mengumumkan "hello"
  saat mulai dan tiap 30 detik. Semua "hello" yang terdengar dicatat di peer.core (daftar Sekitar).
"""
import ipaddress
import json
import select
import socket
import threading
import time

DISCOVERY_PORT = 47800


def _is_local(host: str) -> bool:
    try:
        ip = ipaddress.ip_address(host)
    except ValueError:
        return False
    return ip.is_private or ip.is_loopback or ip.is_link_local


def _serve(http_port: int) -> None:
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind(("", DISCOVERY_PORT))
    except OSError:
        return  # port dipakai (mis. jalan dua kali); pencarian otomatis dinonaktifkan, fitur lain tetap jalan
    from .config import os_label, settings
    from .version import VERSION
    from .peer import core
    def reply() -> bytes:  # 4.2.6: dibuat tiap kali, supaya nama baru (ganti nama di Terima) langsung terlihat
        return json.dumps({"name": "DropBridge", "port": http_port, "host": core.my_name(),
                           "id": settings.pc_id, "os": os_label(), "version": VERSION}).encode()
    while True:
        try:
            data, addr = sock.recvfrom(2048)
            if not _is_local(addr[0]):
                continue
            if data.strip() == b"DROPBRIDGE?":
                sock.sendto(reply(), addr)
                continue
            msg = _parse(data)
            if not msg:
                continue
            if msg.get("t") == "who":
                sock.sendto(hello(), addr)
            elif msg.get("t") == "hello":
                core.note_hello(msg, addr[0])
        except OSError:
            continue


def _parse(data: bytes) -> dict | None:
    if not data.startswith(b"{"):
        return None
    try:
        msg = json.loads(data.decode("utf-8", "replace"))
    except ValueError:
        return None
    return msg if isinstance(msg, dict) and msg.get("dbp") == 1 else None


def hello() -> bytes:
    from .peer import core
    return json.dumps({**core.me(), "t": "hello"}).encode()


def _targets() -> list[tuple[str, set]]:
    from .netinfo import broadcast_targets
    return [("", {"255.255.255.255"}), *[(src, {"255.255.255.255", b}) for src, b in broadcast_targets()]]


def scan(wait: float = 0.8) -> None:
    """Tanya 'siapa di sana?' ke semua jaringan lokal; jawaban 'hello' masuk ke daftar Sekitar."""
    from .peer import core
    socks: list[tuple[socket.socket, set]] = []
    for src, targets in _targets():
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
            s.bind((src, 0))
            socks.append((s, targets))
        except OSError:
            continue
    who = json.dumps({"dbp": 1, "t": "who"}).encode()
    me = hello()
    try:
        for s, targets in socks:
            for t in targets:
                for payload in (who, me):  # sekalian umumkan diri
                    try:
                        s.sendto(payload, (t, DISCOVERY_PORT))
                    except OSError:
                        pass
        end = time.time() + wait
        while socks and time.time() < end:
            ready, _, _ = select.select([x for x, _t in socks], [], [], 0.1)
            for s in ready:
                try:
                    data, addr = s.recvfrom(2048)
                except OSError:
                    continue
                msg = _parse(data)
                if msg and msg.get("t") == "hello":
                    core.note_hello(msg, addr[0])
    finally:
        for s, _t in socks:
            s.close()


def _announce() -> None:
    from .peer import core
    while True:
        try:
            scan(0.5)
        except Exception:  # noqa: BLE001 - pengumuman tidak boleh menghentikan server
            pass
        try:
            core.probe_missing()  # 4.3.9: yang siarannya hilang ditanya langsung (tidak muncul-hilang lagi)
        except Exception:  # noqa: BLE001
            pass
        time.sleep(30)


_peers_cache: tuple[float, list[dict]] = (0.0, [])
_peers_lock = threading.Lock()


def peers(max_age: float = 15.0) -> list[dict]:
    """Laptop DropBridge lain di Wi-Fi ini (siaran UDP yang sama dengan pencarian HP, ±1 detik).

    Untuk peta Hubungkan. Hasil disimpan sebentar supaya halaman yang dimuat ulang tidak menyiarkan terus.
    """
    import time
    from .config import settings
    from .netinfo import broadcast_targets
    global _peers_cache
    with _peers_lock:
        if time.time() - _peers_cache[0] < max_age:
            return list(_peers_cache[1])
        found: dict[str, dict] = {}
        socks: list[tuple[socket.socket, set]] = []
        # Satu soket per jaringan lokal (diikat ke alamatnya), plus satu soket biasa sebagai cadangan.
        for src, bcast in [("", "255.255.255.255"), *broadcast_targets()]:
            try:
                sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                sock.bind((src, 0))
                socks.append((sock, {"255.255.255.255", bcast}))
            except OSError:
                continue
        if not socks:
            return []
        try:
            for _round in range(2):
                for sock, targets in socks:
                    for t in targets:
                        try:
                            sock.sendto(b"DROPBRIDGE?", (t, DISCOVERY_PORT))
                        except OSError:
                            pass
                end = time.time() + 0.5
                while time.time() < end:
                    ready, _, _ = select.select([x for x, _t in socks], [], [], 0.1)
                    for sock in ready:
                        try:
                            data, addr = sock.recvfrom(1024)
                        except OSError:
                            continue
                        try:
                            j = json.loads(data.decode("utf-8", "replace"))
                        except ValueError:
                            continue
                        if j.get("name") != "DropBridge" or j.get("id") == settings.pc_id:
                            continue  # bukan DropBridge, atau laptop ini sendiri
                        key = j.get("id") or addr[0]
                        found[key] = {"id": j.get("id", ""), "name": j.get("host", ""), "os": j.get("os", ""),
                                      "version": j.get("version", ""), "url": f"http://{addr[0]}:{j.get('port', 8000)}"}
        finally:
            for sock, _t in socks:
                sock.close()
        _peers_cache = (time.time(), list(found.values()))
        return list(found.values())


def start(http_port: int, lan_only: bool = True) -> None:
    threading.Thread(target=_serve, args=(http_port,), daemon=True).start()
    threading.Thread(target=_announce, daemon=True).start()
