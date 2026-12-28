"""Uji protokol 4.0 (dbp/1) dengan dua server sungguhan di satu mesin. Jalankan: python tools/test_dbp.py"""
import json, os, subprocess, sys, tempfile, time, urllib.request, urllib.error
from pathlib import Path

PC = Path(__file__).resolve().parent.parent
AP, BP = 18111, 18112
tmp = Path(tempfile.mkdtemp(prefix="db_dbp_"))
procs = []


def start(name, port):
    home = tmp / name
    (home / "local").mkdir(parents=True)
    env = {**os.environ, "HOME": str(home), "LOCALAPPDATA": str(home / "local"), "USERPROFILE": str(home)}
    cfg = home / "local" / "DropBridge"
    cfg.mkdir(parents=True)
    (cfg / "config.json").write_text(json.dumps({"port": port, "pin": "111222", "shared_dir": str(home / "shared"),
                                                 "update_check": False, "device_name": "Laptop " + name}))
    p = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--port", str(port), "--host", "127.0.0.1"],
                         cwd=PC, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    procs.append(p)
    return f"http://127.0.0.1:{port}", home / "shared"


def call(base, method, path, body=None, token="", raw=None, headers=None):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    h = {"User-Agent": "Mozilla/5.0 (Windows) Chrome/1", **(headers or {})}
    if body is not None:
        h["Content-Type"] = "application/json"
    if raw is not None:
        h["Content-Type"] = "application/octet-stream"
    if token:
        h["Authorization"] = "Bearer " + token
    req = urllib.request.Request(base + path, data=data, method=method, headers=h)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            b = r.read()
            try:
                return r.status, json.loads(b.decode() or "{}")
            except ValueError:
                return r.status, b
    except urllib.error.HTTPError as e:
        b = e.read()
        try:
            return e.code, json.loads(b.decode() or "{}")
        except ValueError:
            return e.code, b


ok = fail = 0


def check(label, cond):
    global ok, fail
    print(("  ok   " if cond else "  GAGAL ") + label)
    ok, fail = ok + bool(cond), fail + (not cond)


def wait(fn, secs=10):
    end = time.time() + secs
    while time.time() < end:
        v = fn()
        if v:
            return v
        time.sleep(0.3)
    return None


try:
    (A, A_dir), (B, B_dir) = start("A", AP), start("B", BP)
    for base in (A, B):
        for _ in range(60):
            try:
                urllib.request.urlopen(base + "/dbp/1/info", timeout=2).read()
                break
            except OSError:
                time.sleep(0.5)
    ta = call(A, "POST", "/api/login", {"pin": "111222", "name": "A"})[1]["token"]
    tb = call(B, "POST", "/api/login", {"pin": "111222", "name": "B"})[1]["token"]

    print("Info dan identitas")
    st, ia = call(A, "GET", "/dbp/1/info")
    _, ib = call(B, "GET", "/dbp/1/info")
    check("info: dbp 1, id 22 karakter, nama dari pengaturan", st == 200 and ia["dbp"] == 1 and len(ia["id"]) == 22 and ia["name"] == "Laptop A")
    check("terima dari yang belum dikenal: bawaan menyala", ia["accept_unknown"] is True)
    check("jalur lama dihapus: /api/remote dan /api/guest", call(A, "GET", "/api/remote/peers", token=ta)[0] == 404
          and call(A, "POST", "/api/guest/pair", {"code": "1"})[0] in (404, 405))
    check("API lokal butuh masuk", call(A, "GET", "/api/peers")[0] == 401)

    print("Tawaran dari perangkat belum dikenal")
    who = {"id": "orang-asing-123", "name": "HP Asing", "kind": "phone"}
    st, d = call(B, "POST", "/dbp/1/offer", {"from": who, "folder": "Rahasia", "files": [{"fid": "f1", "name": "a.txt", "size": 5}]})
    check("belum dikenal: status pending (202)", st == 202 and d["status"] == "pending")
    oid = d["offer"]
    st, _ = call(B, "PUT", f"/dbp/1/upload?offer={oid}&fid=f1&offset=0", raw=b"hallo")
    check("isi ditolak sebelum Terima", st == 403)
    st, pr = call(B, "GET", "/api/peers/prompts", token=tb)
    check("muncul di prompts laptop B", any(p["id"] == oid and p["kind"] == "offer" for p in pr["prompts"]))
    call(B, "POST", f"/api/peers/prompts/{oid}", {"accept": True}, token=tb)
    st, d = call(B, "GET", f"/dbp/1/offer/{oid}")
    check("setelah Terima: accepted, folder dipaksa 'Masuk'", d["status"] == "accepted" and d["folder"] == "Masuk")
    st, d = call(B, "PUT", f"/dbp/1/upload?offer={oid}&fid=f1&offset=0", raw=b"hallo")
    check("file tersimpan di Masuk", st == 200 and (B_dir / "Masuk" / "a.txt").read_bytes() == b"hallo")
    st, d = call(B, "POST", "/dbp/1/offer", {"from": who, "files": [{"fid": "f1", "name": "x.bin", "size": 3 * 1024 ** 3}]})
    check("belum dikenal > 2 GB ditolak (413 too_large)", st == 413 and d.get("error") == "too_large")
    st, d = call(B, "POST", "/dbp/1/offer", {"from": who, "files": [{"fid": "f1", "name": "b.txt", "size": 1}]})
    call(B, "POST", f"/api/peers/prompts/{d['offer']}", {"accept": False}, token=tb)
    check("Tolak → rejected", call(B, "GET", f"/dbp/1/offer/{d['offer']}")[1]["status"] == "rejected")
    check("jelajah tanpa sambung ditolak (401)", call(B, "GET", "/dbp/1/folders")[0] == 401)

    print("Sambung A → B (kode 4 angka sama di dua layar)")
    st, pa = call(A, "POST", "/api/peers/pair", {"addr": f"127.0.0.1:{BP}"}, token=ta)
    check("A memulai sambung, dapat kode 4 angka", st == 200 and len(pa["code"]) == 4 and pa["code"].isdigit())
    _, pr = call(B, "GET", "/api/peers/prompts", token=tb)
    pb = next((p for p in pr["prompts"] if p["kind"] == "pair"), None)
    check("B melihat permintaan dengan kode yang SAMA", pb and pb["code"] == pa["code"] and pb["from"]["name"] == "Laptop A")
    st, d = call(A, "POST", "/api/peers/pair/confirm", {"pair": pa["pair"]}, token=ta)
    check("sebelum B menjawab: pending", d["status"] == "pending")
    call(B, "POST", f"/api/peers/prompts/{pb['id']}", {"accept": True, "grants": {"manage": False}}, token=tb)
    st, d = call(A, "POST", "/api/peers/pair/confirm", {"pair": pa["pair"]}, token=ta)
    check("setelah B menekan Sambung: accepted", d["status"] == "accepted" and d["id"] == ib["id"])
    _, ov = call(A, "GET", "/api/peers", token=ta)
    check("A: B ada di Tepercaya", any(t["id"] == ib["id"] for t in ov["trusted"]))
    _, ovb = call(B, "GET", "/api/peers", token=tb)
    check("B: A ada di Tepercaya dengan hak bawaan", any(t["id"] == ia["id"] and t["grants"]["view"] and not t["grants"]["manage"] for t in ovb["trusted"]))

    print("Kirim A → B lewat antrean (Tepercaya, tanpa ditanya)")
    st, d = call(A, "POST", f"/api/peers/send?id={ib['id']}&folder=TCKU%206177329&name=foto.jpg&last_modified=1700000000000",
                 raw=b"J" * 70000, token=ta)
    check("terkirim langsung, folder pilihan dipakai", st == 200 and d["status"] == "done", )
    check("file ada di B/TCKU 6177329 dengan waktu asli", (B_dir / "TCKU 6177329" / "foto.jpg").stat().st_size == 70000
          and abs((B_dir / "TCKU 6177329" / "foto.jpg").stat().st_mtime - 1700000000) < 2)
    st, d = call(A, "POST", f"/api/peers/send?id={ib['id']}&folder=TCKU%206177329&name=foto.jpg&last_modified=1700000000000",
                 raw=b"J" * 70000, token=ta)
    check("kirim ulang file sama: tidak disimpan dua kali", d["status"] == "done" and not (B_dir / "TCKU 6177329" / "foto (1).jpg").exists())
    big = os.urandom(6 * 1024 * 1024)
    st, d = call(A, "POST", f"/api/peers/send?id={ib['id']}&folder=Besar&name=besar.bin", raw=big, token=ta)
    check("file 6 MB (jalur lanjut) utuh", d["status"] == "done" and (B_dir / "Besar" / "besar.bin").read_bytes() == big)

    adev = json.loads((tmp / "A" / "local" / "DropBridge" / "data" / "devices.json").read_text(encoding="utf-8"))
    check("4.2.10: A mengirim hanya setelah B membuktikan diri, dan mencatatnya (sejak itu bukti selalu diminta)",
          adev.get(ib["id"], {}).get("proves") is True)
    print("Jelajah B dari A")
    _, fd = call(A, "GET", f"/api/peers/folders?id={ib['id']}", token=ta)
    check("A melihat folder B", any(f["name"] == "TCKU 6177329" for f in fd["folders"]))
    _, fl = call(A, "GET", f"/api/peers/files?id={ib['id']}&folder=TCKU%206177329", token=ta)
    check("A melihat isi folder B", [f["name"] for f in fl["files"]] == ["foto.jpg"])
    st, raw = call(A, "GET", f"/api/peers/download?id={ib['id']}&folder=TCKU%206177329&name=foto.jpg", token=ta)
    check("A mengunduh file dari B", st == 200 and raw == b"J" * 70000)
    st, z = call(A, "GET", f"/api/peers/zip?id={ib['id']}&folder=TCKU%206177329", token=ta)
    check("4.3.9: Lihat isi · Unduh semua (ZIP) dari B", st == 200 and z[:2] == b"PK")
    st, d = call(A, "POST", "/api/peers/mkdir", {"id": ib["id"], "path": "Baru dari A"}, token=ta)
    check("A membuat folder di B", st == 200 and (B_dir / "Baru dari A").is_dir())

    print("Hak dicabut sebagian")
    call(B, "PATCH", f"/api/peers/{ia['id']}", {"grants": {"view": False, "choose_folder": False}}, token=tb)
    check("tanpa hak lihat: folder B ditolak", call(A, "GET", f"/api/peers/folders?id={ib['id']}", token=ta)[0] == 403)
    st, d = call(A, "POST", f"/api/peers/send?id={ib['id']}&folder=Pilihan&name=c.txt", raw=b"ccc", token=ta)
    check("tanpa hak pilih folder: masuk 'Masuk'", d["status"] == "done" and (B_dir / "Masuk" / "c.txt").exists())

    print("Antrean saat B mati")
    procs[1].terminate(); procs[1].wait(10)
    st, d = call(A, "POST", f"/api/peers/send?id={ib['id']}&folder=&name=antre.txt", raw=b"nanti", token=ta)
    check("B mati: file masuk antrean (offline)", d["queued"] and d["status"] == "offline")
    _, ov = call(A, "GET", "/api/peers", token=ta)
    check("daftar A: 1 antre untuk B", next(t for t in ov["trusted"] if t["id"] == ib["id"])["queue"] == 1)
    env = {**os.environ, "HOME": str(tmp / "B"), "LOCALAPPDATA": str(tmp / "B" / "local"), "USERPROFILE": str(tmp / "B")}
    procs[1] = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--port", str(BP), "--host", "127.0.0.1"],
                                cwd=PC, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    got = wait(lambda: (B_dir / "Masuk" / "antre.txt").exists(), 40)
    check("B hidup lagi: antrean terkirim sendiri (ke Masuk, hak pilih folder dicabut)", bool(got))

    print("Putus")
    tb = call(B, "POST", "/api/login", {"pin": "111222", "name": "B"})[1]["token"]
    st, d = call(A, "DELETE", f"/api/peers/{ib['id']}", token=ta)
    check("A memutus, B diberi tahu", st == 200 and d["told"])
    _, ovb = call(B, "GET", "/api/peers", token=tb)
    check("B: A hilang dari Tepercaya", not any(t["id"] == ia["id"] for t in ovb["trusted"]))
    st, d = call(B, "POST", "/dbp/1/offer", {"from": {"id": ia["id"], "name": "Laptop A"}, "files": [{"fid": "f1", "name": "z", "size": 1}]},
                 headers={"X-DBP-From": ia["id"], "Authorization": "Bearer salah"})
    check("rahasia salah = diperlakukan belum dikenal (pending)", st == 202)

    print("Pengaturan: tolak yang belum dikenal")
    call(B, "PATCH", "/api/peers/me", {"accept_unknown": False, "name": "Laptop Bee"}, token=tb)
    st, d = call(B, "POST", "/dbp/1/offer", {"from": who, "files": [{"fid": "f1", "name": "q", "size": 1}]})
    check("accept_unknown mati → 403 forbidden", st == 403 and d.get("error") == "forbidden")
    check("nama baru tampil di info", call(B, "GET", "/dbp/1/info")[1]["name"] == "Laptop Bee")

    print("HP 3.x naik kelas (PIN lama → Tepercaya tanpa kode)")
    def hp_login(dev, key):
        h = {"x-forwarded-for": "192.168.1.77"}
        return call(A, "POST", "/api/login", {"pin": "111222", "device": dev, "key": key}, headers=h)[1]
    def approve(role):
        pend = call(A, "GET", "/api/devices/pending", token=ta)[1]["pending"][0]
        call(A, "POST", f"/api/devices/{pend['id']}/approve", {"role": role}, token=ta)
    phone = {"id": "hp-gudang-0000000001", "name": "HONOR Gudang", "kind": "phone", "os": "android"}
    st, d = call(A, "POST", "/dbp/1/pair/upgrade", {"from": phone}, token="token-palsu")
    check("tanpa sesi sah: 401 not_paired", st == 401 and d.get("error") == "not_paired")
    x = hp_login("a5551", "")
    st, d = call(A, "POST", "/dbp/1/pair/upgrade", {"from": phone}, token=x["token"])
    check("sesi yang masih menunggu izin tidak bisa naik kelas", st == 401)
    approve("send")
    k = hp_login("a5551", x["key"])
    st, d = call(A, "POST", "/dbp/1/pair/upgrade", {"from": phone}, token=k["token"])
    g = d.get("grants", {})
    check("HP 'Hanya kirim' naik kelas: kirim, pilih folder, buat folder; tanpa lihat/kelola",
          st == 200 and d["status"] == "accepted" and d.get("secret") and g.get("auto_accept") and g.get("choose_folder")
          and g.get("mkdir") and not g.get("view") and not g.get("manage") and d["me"]["id"] == ia["id"])
    hsec = {"X-DBP-From": phone["id"], "Authorization": "Bearer " + d["secret"]}
    st, o = call(A, "POST", "/dbp/1/offer", {"from": phone, "folder": "TCKU 1234567", "files": [{"fid": "f1", "name": "Foto 01.jpg", "size": 3}]}, headers=hsec)
    check("HP langsung kirim ke folder pilihan tanpa ditanya", st == 200 and o["status"] == "accepted" and o["folder"] == "TCKU 1234567")
    st, _ = call(A, "PUT", f"/dbp/1/upload?offer={o['offer']}&fid=f1&offset=0", raw=b"jpg", headers=hsec)
    check("foto tersimpan di laptop", st == 200 and (A_dir / "TCKU 1234567" / "Foto 01.jpg").exists())
    check("HP tanpa hak lihat: folder ditolak", call(A, "GET", "/dbp/1/folders", headers=hsec)[0] == 403)
    big = {"fid": "vid-77", "name": "Video.mp4", "size": 6}
    _, o1 = call(A, "POST", "/dbp/1/offer", {"from": phone, "folder": "TCKU 1234567", "files": [big]}, headers=hsec)
    call(A, "PUT", f"/dbp/1/upload?offer={o1['offer']}&fid=vid-77&offset=0", raw=b"abc", headers=hsec)
    _, o2 = call(A, "POST", "/dbp/1/offer", {"from": phone, "folder": "TCKU 1234567", "files": [big]}, headers=hsec)
    _, pos = call(A, "GET", f"/dbp/1/upload?offer={o2['offer']}&fid=vid-77", headers=hsec)
    st, d3 = call(A, "PUT", f"/dbp/1/upload?offer={o2['offer']}&fid=vid-77&offset=3", raw=b"def", headers=hsec)
    check("putus di tengah, tawaran baru: lanjut dari byte ke-3",
          pos.get("received") == 3 and st == 200 and (A_dir / "TCKU 1234567" / "Video.mp4").read_bytes() == b"abcdef")
    check("info laptop menyebut pc_id lama", bool(call(A, "GET", "/dbp/1/info")[1].get("pc_id")))
    call(A, "PATCH", f"/api/peers/{phone['id']}", {"grants": {"view": True}}, token=ta)
    k2 = hp_login("a5551", x["key"])
    st, d2 = call(A, "POST", "/dbp/1/pair/upgrade", {"from": phone}, token=k2["token"])
    check("naik kelas ulang: hak yang diatur di laptop tetap", st == 200 and d2["grants"].get("view") is True)
    _, ova = call(A, "GET", "/api/peers", token=ta)
    check("HP tampil di Tepercaya laptop", any(t["id"] == phone["id"] and t["kind"] == "phone" for t in ova["trusted"]))

    print("HP 4.1 sambung dengan kode (meniru Peer.kt)")
    import hashlib, secrets as _s
    hp2 = {"id": "Zx9_kQ2mVb7LpR4tYw1nAa", "name": "HP Gudang 2", "kind": "phone", "os": "android", "port": 0}
    nonce = _s.token_hex(16)
    st, ps = call(A, "POST", "/dbp/1/pair/start", {"from": hp2, "nonce": nonce})
    x1, x2 = sorted([hp2["id"], ps["id"]])
    kode = "%04d" % (int(hashlib.sha256((x1 + x2 + nonce + ps["nonce"]).encode()).hexdigest()[:8], 16) % 10000)
    pr = [q for q in call(A, "GET", "/api/peers/prompts", token=ta)[1]["prompts"] if q["kind"] == "pair" and q["from"]["id"] == hp2["id"]]
    check("kode di HP (rumus Kotlin) = kode di laptop", st == 200 and pr and pr[0]["code"] == kode)
    call(A, "POST", f"/api/peers/prompts/{pr[0]['id']}", {"accept": True, "grants": {"auto_accept": True, "choose_folder": True, "view": True, "mkdir": True}}, token=ta)
    st, cf = call(A, "POST", "/dbp/1/pair/confirm", {"pair": ps["pair"]})
    h2 = {"X-DBP-From": hp2["id"], "Authorization": "Bearer " + cf.get("secret", "")}
    check("HP tersambung dengan kode, info punya pc_id untuk dicocokkan", st == 200 and cf["status"] == "accepted"
          and call(A, "GET", "/dbp/1/info")[1]["pc_id"])
    st, o = call(A, "POST", "/dbp/1/offer", {"from": hp2, "folder": "Gudang/30-23", "name_mode": "otomatis", "seq": "Foto",
                 "files": [{"fid": "q-1", "name": "IMG_9.jpg", "size": 4, "mtime": None}]}, headers=h2)
    st2, up = call(A, "PUT", f"/dbp/1/upload?offer={o['offer']}&fid=q-1&offset=0", raw=b"abcd", headers=h2)
    check("foto antrean: folder bertingkat + nama otomatis Foto 01", st == 200 and st2 == 200 and up["saved"] == "Foto 01.jpg"
          and (A_dir / "Gudang" / "30-23" / "Foto 01.jpg").exists())
    st, o = call(A, "POST", "/dbp/1/offer", {"from": hp2, "text": "TCKU 6177329 segel 55"}, headers=h2)
    check("kirim teks lewat tawaran", st == 200 and o["status"] == "accepted")
    st, cl = call(A, "GET", "/dbp/1/clips", headers=h2)
    check("4.2: riwayat Teks lewat sambungan kode", st == 200 and any("TCKU 6177329" in c["text"] for c in cl["clips"]))
    st, fl = call(A, "GET", "/dbp/1/files?folder=Gudang%2F30-23", headers=h2)
    check("tab File: daftar isi folder", st == 200 and any(f["name"] == "Foto 01.jpg" for f in fl["files"]))
    st, fo = call(A, "POST", "/dbp/1/folders", {"path": "Gudang/31-01"}, headers=h2)
    check("buat folder dari HP", st == 200 and fo["folder"] == "Gudang/31-01")
    cid = next(c["id"] for c in cl["clips"] if "TCKU 6177329" in c["text"])
    st, _ = call(A, "DELETE", f"/dbp/1/clips/{cid}", headers=h2)
    st2, back = call(A, "POST", f"/dbp/1/clips/{cid}/restore", {}, headers=h2)
    st3, _ = call(A, "DELETE", "/dbp/1/clips/tidak-ada", headers=h2)
    check("4.2.9: hapus + kembalikan Teks lewat sambungan kode", st == 200 and st2 == 200 and back.get("id") == cid and st3 == 404)
    st, wt = call(A, "GET", "/dbp/1/waiting", headers=h2)
    st2, _ = call(A, "POST", "/dbp/1/waiting/kick", {}, headers=h2)
    st3 = call(A, "GET", "/dbp/1/waiting")[0]
    check("4.3.8: HP melihat antrean komputer untuknya (Antrean · Menunggu untuk HP ini)",
          st == 200 and isinstance(wt.get("items"), list) and wt.get("from") and st2 == 200 and st3 == 401)
    import hmac
    n = _s.token_hex(16)
    inf = call(A, "GET", f"/dbp/1/info?nonce={n}", headers={"X-DBP-From": hp2["id"]})[1]
    want = hmac.new(cf["secret"].encode(), f"dbp1|{n}|{inf['id']}|{hp2['id']}".encode(), hashlib.sha256).hexdigest()
    anon = call(A, "GET", f"/dbp/1/info?nonce={n}", headers={"X-DBP-From": "orang-asing"})[1]
    check("4.2.10: laptop membuktikan diri ke HP Tepercaya (rumus HMAC Kotlin), tidak ke orang asing",
          inf.get("proof") == want and "proof" not in anon)
    st, _ = call(A, "DELETE", "/dbp/1/pair", headers=h2)
    st2, o = call(A, "POST", "/dbp/1/offer", {"from": hp2, "files": [{"fid": "z", "name": "z.jpg", "size": 1}]}, headers=h2)
    check("HP memutus: laptop lupa, kiriman berikutnya ditanya Terima/Tolak (202)", st == 200 and st2 == 202)

except Exception:
    import traceback
    traceback.print_exc()
    fail += 1
finally:
    for p in procs:
        p.terminate()
    print(f"\n{ok} lulus, {fail} gagal")
    sys.exit(1 if fail else 0)
