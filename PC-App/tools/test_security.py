"""Uji izin perangkat dan pemilihan alamat saat VPN aktif. Jalankan: python tools/test_security.py"""
import json, sys, time, urllib.request
from pathlib import Path

PC = Path(__file__).resolve().parent.parent
# Pakai alat bantu server dari test_guest.py (tanpa menjalankan ujinya)
src = (PC / "tools" / "test_guest.py").read_text(encoding="utf-8").split("\ntry:\n    H, G")[0]
ns = {"__file__": str(PC / "tools" / "test_guest.py"), "__name__": "alat"}
exec(src, ns)
start, call, check, procs = ns["start"], ns["call"], ns["check"], ns["procs"]


def wait(base):
    for _ in range(60):
        try:
            urllib.request.urlopen(base + "/api/info", timeout=2).read()
            return
        except OSError:
            time.sleep(0.5)


def hp(base, dev, key=None):
    """Login seperti dari perangkat lain (header forwarded = bukan laptop ini)."""
    body = {"pin": "111222", "device": dev}
    if key is not None:
        body["key"] = key
    req = urllib.request.Request(base + "/api/login", data=json.dumps(body).encode(), headers={
        "Content-Type": "application/json", "x-forwarded-for": "192.168.1.50", "User-Agent": "uji"})
    return json.load(urllib.request.urlopen(req, timeout=10))


try:
    H, G = start("host", 18111), start("tamu", 18112)
    wait(H)
    wait(G)
    own = call(H, "POST", "/api/login", {"pin": "111222"})[1]["token"]

    def approve(role="full"):
        p = call(H, "GET", "/api/devices/pending", token=own)[1]["pending"][0]
        call(H, "POST", f"/api/devices/{p['id']}/approve", {"role": role}, token=own)

    print("Kunci perangkat")
    a = hp(H, "pc-laptopA", "")
    check("perangkat baru menunggu izin dan diberi rahasia", a["pending"] and a.get("key"))
    approve()
    b = hp(H, "pc-laptopA", a["key"])
    check("pemilik rahasia masuk lagi dengan hak penuh", not b["pending"] and b["role"] == "full" and "key" not in b)
    c = hp(H, "pc-laptopA", "")
    check("tiruan tanpa rahasia harus menunggu izin", c["pending"] and c["role"] == "send")
    check("tiruan klien lama (tanpa kolom key) juga menunggu", hp(H, "pc-laptopA")["pending"])
    check("tiruan tidak mengeluarkan sesi asli", call(H, "GET", "/api/session", token=b["token"])[0] == 200)
    old = hp(H, "a123")
    approve("send")
    check("HP lama (tanpa key) tetap jalan sebelum diperbarui", not hp(H, "a123")["pending"])
    n = hp(H, "a123", "")
    check("HP diperbarui: diikat saat pertama masuk", not n["pending"] and n.get("key"))
    check("sesudah diikat, kode perangkat saja tidak cukup", hp(H, "a123", "")["pending"])

    print("Cabut semua, termasuk yang offline")
    code = call(H, "GET", "/api/guest/code?new=1", token=own)[1]["code"]
    g = call(H, "POST", "/api/guest/pair", {"code": code, "device": "pc-tamuX", "name": "Tamu"})[1]
    call(H, "POST", "/api/logout", {}, token=g["token"])  # sesi hilang, sama seperti kedaluwarsa
    check("tamu tidak bisa ditiru lewat PIN", hp(H, "pc-tamuX", "")["pending"])
    call(H, "POST", "/api/devices/revoke-others", token=own)
    check("tamu offline ikut dicabut",
          call(H, "POST", "/api/guest/resume", {"device": "pc-tamuX", "secret": g["secret"]})[0] == 401)

    print("Laptop tamu mengirim saat token basi")
    gl = call(G, "POST", "/api/login", {"pin": "111222"})[1]["token"]
    code = call(H, "GET", "/api/guest/code?new=1", token=own)[1]["code"]
    call(G, "POST", "/api/remote/pair", {"id": "h", "url": H, "code": code}, token=gl)
    peers = ns["tmp"] / "tamu" / "local" / "DropBridge" / "data" / "peers.json"
    pj = json.loads(peers.read_text())
    pj["h"]["token"] = "basi"
    peers.write_text(json.dumps(pj))
    st, d = call(G, "POST", "/api/remote/upload?id=h&name=a.txt", raw=b"halo", token=gl)
    check("kiriman tetap sampai", st == 200 and d.get("saved"))

    print("Alamat saat VPN aktif")
    sys.path.insert(0, str(PC))
    from app import netinfo as n
    for name in ["Fortinet Virtual Ethernet Adapter (NDIS 6.30)", "TAP-Windows Adapter V9", "PANGP Virtual Ethernet Adapter",
                 "Cisco AnyConnect Secure Mobility Client", "WireGuard Tunnel", "OpenVPN Data Channel Offload", "tun0", "wg0",
                 "Cloudflare WARP Interface Tunnel"]:
        check("dikenali VPN: " + name, n.adapter_kind(name) == n.VPN)
    for name in ["Intel(R) Wi-Fi 6 AX201 160MHz", "Realtek PCIe GbE Family Controller", "wlp2s0", "enp3s0",
                 "Microsoft Wi-Fi Direct Virtual Adapter"]:
        check("dikenali jaringan asli: " + name, n.adapter_kind(name) == n.PHYSICAL)
    n.adapters = lambda: [("10.8.0.2", 24, n.VPN), ("192.168.1.19", 24, n.PHYSICAL), ("172.20.0.1", 20, n.VIRTUAL)]
    n._tailscale_cli = lambda: ([], "")
    check("link hanya memakai alamat Wi-Fi", n.lan_ips() == ["192.168.1.19"])
    check("siaran pencarian dari alamat Wi-Fi", n.broadcast_targets() == [("192.168.1.19", "192.168.1.255")])
    n.adapters = lambda: [("10.8.0.2", 24, n.VPN)]
    check("hanya VPN: tetap ditampilkan", "10.8.0.2" in n.lan_ips())
finally:
    for p in procs:
        p.terminate()
print(f"\n{ns['ok']} lulus, {ns['fail']} gagal")
sys.exit(1 if ns["fail"] else 0)
