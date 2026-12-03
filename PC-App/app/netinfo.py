"""Mencari alamat IP PC: di jaringan lokal (Wi-Fi/LAN) dan di Tailscale (akses dari luar jaringan)."""
import ipaddress
import json
import os
import re
import shutil
import socket
import subprocess
import time

# Alamat perangkat Tailscale selalu di rentang ini (IPv4 100.64.0.0/10, IPv6 fd7a:115c:a1e0::/48).
TAILSCALE_V4 = ipaddress.ip_network("100.64.0.0/10")
TAILSCALE_V6 = ipaddress.ip_network("fd7a:115c:a1e0::/48")


def is_tailscale(ip: str) -> bool:
    try:
        a = ipaddress.ip_address(ip)
    except ValueError:
        return False
    if a.version == 6 and a.ipv4_mapped:
        a = a.ipv4_mapped
    return a in (TAILSCALE_V4 if a.version == 4 else TAILSCALE_V6)


# Jenis adapter jaringan, dikenali dari namanya (Windows: keterangan adapter; Linux: nama antarmuka).
# "Microsoft Wi-Fi Direct Virtual Adapter" (hotspot laptop) sengaja TIDAK dianggap virtual: HP bisa menjangkaunya.
_VPN_RE = re.compile(
    r"vpn|\btap\b|tap-windows|wintun|wireguard|fortinet|forticlient|anyconnect|cisco secure|pangp|globalprotect|"
    r"juniper|pulse secure|ivanti|check ?point|sonicwall|sophos|zscaler|netskope|warp|nordlynx|zerotier|hamachi|"
    r"tailscale|^(tun|tap|wg|ppp|utun|zt|nordlynx|proton)", re.IGNORECASE)
_VIRTUAL_RE = re.compile(
    r"hyper-v|vethernet|vmware|virtualbox|docker|wsl|npcap loopback|bluetooth|^(docker|br-|veth|virbr|vmnet|vboxnet|lxc|lxd|podman)",
    re.IGNORECASE)

PHYSICAL, VIRTUAL, VPN = 0, 1, 2


def adapter_kind(*names: str) -> int:
    if any(_VPN_RE.search(n or "") for n in names):
        return VPN
    if any(_VIRTUAL_RE.search(n or "") for n in names):
        return VIRTUAL
    return PHYSICAL


def _usable(ip: str) -> bool:
    return not ip.startswith(("127.", "169.254.", "0."))


def adapters() -> list[tuple[str, int, int]]:
    """(alamat IPv4, panjang prefix, jenis) tiap adapter. Kosong bila paket ifaddr belum terpasang."""
    try:
        import ifaddr
        found = []
        for ad in ifaddr.get_adapters():
            for ip in ad.ips:
                # Windows: ip.nice_name = nama sambungan (mis. "vEthernet (WSL)"), ad.nice_name = keterangan adapter
                kind = adapter_kind(ad.nice_name, str(ip.nice_name), ad.name if isinstance(ad.name, str) else "")
                if ip.is_IPv4 and _usable(ip.ip):
                    found.append((ip.ip, int(ip.network_prefix), kind))
        return found
    except Exception:  # paket belum ada atau daftar adapter tidak terbaca: pakai cara lama
        return []


def all_ips() -> list[str]:
    """Semua alamat IPv4 PC ini (termasuk VPN dan Tailscale); adapter Wi-Fi/LAN asli paling depan."""
    ips = [ip for ip, _p, _k in sorted(adapters(), key=lambda a: (a[2], not a[0].startswith("192.168.")))]
    try:
        # Trik UDP: tidak ada paket yang dikirim, hanya memilih antarmuka utama (bisa jadi VPN).
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("10.255.255.255", 1))
            ips.append(s.getsockname()[0])
    except OSError:
        pass
    try:
        ips.extend(socket.gethostbyname_ex(socket.gethostname())[2])
    except OSError:
        pass
    ips.extend(_tailscale_cli()[0])
    return [ip for ip in dict.fromkeys(ips) if _usable(ip)]


def _kinds() -> dict[str, int]:
    return {ip: kind for ip, _p, kind in adapters()}


def lan_ips() -> list[str]:
    """Alamat yang bisa dijangkau HP di jaringan lokal (untuk link dan QR).

    Saat ada adapter Wi-Fi/LAN asli, alamat VPN dan adapter virtual tidak ditawarkan.
    """
    kinds = _kinds()
    ips = [ip for ip in all_ips() if not is_tailscale(ip)]
    for level in (PHYSICAL, VIRTUAL):
        best = [ip for ip in ips if kinds.get(ip) == level]
        if best:
            return best
    return ips


def broadcast_targets() -> list[tuple[str, str]]:
    """(alamat asal, alamat siaran) tiap jaringan lokal, supaya pencarian tidak ikut masuk VPN."""
    lan = set(lan_ips())
    nets = {ip: prefix for ip, prefix, _k in adapters()}
    out = []
    for ip in lan:
        net = ipaddress.ip_network(f"{ip}/{nets.get(ip) or 24}", strict=False)
        out.append((ip, str(net.broadcast_address)))
    return out


def lan_urls(port: int) -> list[str]:
    return [f"http://{ip}:{port}" for ip in lan_ips()]


# ---------- Tailscale ----------
_cache: dict = {"at": 0.0, "val": ([], "")}


def _tailscale_exe() -> str:
    found = shutil.which("tailscale")
    if found:
        return found
    if os.name == "nt":
        for base in (os.environ.get("ProgramFiles", r"C:\Program Files"), os.environ.get("ProgramFiles(x86)", "")):
            p = os.path.join(base, "Tailscale", "tailscale.exe") if base else ""
            if p and os.path.exists(p):
                return p
    return ""


def _tailscale_cli() -> tuple[list[str], str]:
    """(alamat IPv4, nama MagicDNS) dari perintah `tailscale status --json`. Disimpan 30 detik."""
    now = time.monotonic()
    if now - _cache["at"] < 30:
        return _cache["val"]
    ips: list[str] = []
    dns = ""
    exe = _tailscale_exe()
    if exe:
        try:
            flags = 0x08000000 if os.name == "nt" else 0  # CREATE_NO_WINDOW: tanpa kedip jendela hitam
            out = subprocess.run([exe, "status", "--json"], capture_output=True, timeout=3, creationflags=flags)
            if out.returncode == 0:
                me = json.loads(out.stdout.decode("utf-8", "replace")).get("Self") or {}
                if me.get("Online", True):
                    ips = [ip for ip in me.get("TailscaleIPs") or [] if ":" not in ip]
                    dns = (me.get("DNSName") or "").rstrip(".")
        except (OSError, ValueError, subprocess.SubprocessError):
            pass
    _cache["at"] = now
    _cache["val"] = (ips, dns)
    return _cache["val"]


def tailscale_ips() -> list[str]:
    # VPN kantor kadang juga memakai rentang 100.64.x.x: jangan dikira Tailscale.
    cli = set(_tailscale_cli()[0])
    kinds = _kinds()
    return [ip for ip in all_ips() if is_tailscale(ip) and (ip in cli or not cli and kinds.get(ip, VPN) == VPN)]


def remote_urls(port: int) -> list[str]:
    """Alamat untuk masuk dari luar jaringan lewat Tailscale (kosong bila Tailscale tidak aktif)."""
    return [f"http://{ip}:{port}" for ip in tailscale_ips()]


def tailscale_name() -> str:
    return _tailscale_cli()[1]
