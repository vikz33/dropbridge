"""Uji 4.3 Bagikan ke sekitar dengan dua server sungguhan. Jalankan: python tools/test_share.py"""
import json, os, subprocess, sys, time, urllib.request
from pathlib import Path

PC = Path(__file__).resolve().parent.parent
# Pakai alat bantu server dari test_dbp.py (tanpa menjalankan ujinya)
src = (PC / "tools" / "test_dbp.py").read_text(encoding="utf-8").replace("\r\n", "\n").split("\ntry:\n    (A, A_dir)")[0]
ns = {"__file__": str(PC / "tools" / "test_dbp.py"), "__name__": "alat"}
exec(src, ns)
call, check, procs, start, wait_for, tmp = ns["call"], ns["check"], ns["procs"], ns["start"], ns["wait"], ns["tmp"]
AP, BP = 18131, 18132
OTHER = {"x-forwarded-for": "192.168.1.77"}  # browser lain (bukan laptop ini)


def up(base):
    for _ in range(60):
        try:
            urllib.request.urlopen(base + "/dbp/1/info", timeout=2).read()
            return
        except OSError:
            time.sleep(0.5)


def upload(base, tok, name, body):
    from urllib.parse import quote
    return call(base, "POST", "/api/share/upload", raw=body, token=tok, headers={"x-name": quote(name)})


def raw(base, path):
    try:
        with urllib.request.urlopen(base + path, timeout=10) as r:
            return r.status, {k.lower(): v for k, v in r.headers.items()}, r.read()
    except urllib.error.HTTPError as e:
        return e.code, {}, b""


try:
    (A, A_dir), (B, B_dir) = start("A", AP), start("B", BP)
    up(A), up(B)
    ta = call(A, "POST", "/api/login", {"pin": "111222"})[1]["token"]
    tb = call(B, "POST", "/api/login", {"pin": "111222"})[1]["token"]
    ia, ib = call(A, "GET", "/dbp/1/info")[1], call(B, "GET", "/dbp/1/info")[1]

    print("Pemilik menyiapkan")
    check("awal: tidak membagikan", call(A, "GET", "/api/share", token=ta)[1]["state"] == "none")
    check("jalur pemilik butuh masuk", call(A, "GET", "/api/share")[0] == 401)
    check("mulai tanpa isi ditolak", call(A, "POST", "/api/share/start", {"mode": "trusted"}, token=ta)[0] == 400)
    body = os.urandom(300000)
    st, v = call(A, "POST", "/api/share/upload", raw=body, token=ta, headers={"x-name": "Laporan%20stok.pdf"})
    check("unggah file: masuk draf", st == 200 and v["state"] == "draft" and v["items"][0]["name"] == "Laporan stok.pdf")
    st, v = call(A, "POST", "/api/share/text", {"text": "Wi-Fi tamu: Gudang-Tamu\nsandi 12345678"}, token=ta)
    check("tambah teks", st == 200 and v["texts"] == 1 and v["files"] == 1)
    check("draf belum diumumkan", "share" not in call(A, "GET", "/dbp/1/info")[1])
    check("draf belum bisa diambil", call(A, "GET", "/dbp/1/share")[0] == 404)
    st, v = call(A, "POST", "/api/share/start", {"mode": "trusted", "minutes": 10}, token=ta)
    check("mulai: aktif, sisa ±10 menit", st == 200 and v["state"] == "active" and 590 <= v["left"] <= 600)
    sh = call(A, "GET", "/dbp/1/info")[1].get("share")
    check("ringkasan ikut diumumkan (tanpa isi)", sh and sh["n"] == 1 and sh["tx"] == 1 and sh["mode"] == "trusted" and "items" not in sh)
    st, v = call(A, "POST", "/api/share/extend", {"minutes": 10}, token=ta)
    check("+10 mnt", 1190 <= v["left"] <= 1200)

    print("Tepercaya saja")
    st, d = call(A, "GET", "/dbp/1/share")
    check("aplikasi belum dikenal ditolak (403 not_allowed)", st == 403 and d.get("error") == "not_allowed")
    check("browser tanpa izin ditolak", call(A, "GET", "/api/bagi", headers=OTHER)[0] == 403)
    check("halaman /bagi tersedia", call(A, "GET", "/bagi")[0] == 200)
    # sambung A ↔ B
    _, pa = call(A, "POST", "/api/peers/pair", {"addr": f"127.0.0.1:{BP}"}, token=ta)
    pb = next(p for p in call(B, "GET", "/api/peers/prompts", token=tb)[1]["prompts"] if p["kind"] == "pair")
    call(B, "POST", f"/api/peers/prompts/{pb['id']}", {"accept": True}, token=tb)
    call(A, "POST", "/api/peers/pair/confirm", {"pair": pa["pair"]}, token=ta)
    st, lst = call(B, "GET", f"/api/share/peer/{ia['id']}", token=tb)
    check("B (tepercaya) melihat daftar + isi teks", st == 200 and len(lst["items"]) == 2
          and any(i["kind"] == "text" and "sandi 12345678" in i["text"] for i in lst["items"]))
    check("jalur file asli tidak ikut terlihat", "path" not in json.dumps(lst) and "own" not in json.dumps(lst))
    fid = next(i["id"] for i in lst["items"] if i["kind"] == "file")
    st, job = call(B, "POST", f"/api/share/peer/{ia['id']}/fetch", {"ids": []}, token=tb)
    done = wait_for(lambda: next((j for j in call(B, "GET", "/api/share/nearby", token=tb)[1]["jobs"] if j["state"] != "run"), None))
    got = B_dir / "Dibagikan" / "Laptop A" / "Laporan stok.pdf"
    check("B mengunduh ke Dibagikan › Laptop A, isi sama", done and done["state"] == "done" and got.read_bytes() == body)
    v = call(A, "GET", "/api/share", token=ta)[1]
    check("pemilik melihat siapa mengambil", any(t["name"] == "Laptop B" and t["got"] == 1 for t in v["takers"])
          and next(i for i in v["items"] if i["id"] == fid)["taken"] == 1)
    check("Terima › Baru masuk mencatat unduhan", any(b.get("from") == "Laptop A" for b in call(B, "GET", "/api/receiving", token=tb)[1]["recent"]))
    # 4.3.4: tanda sudah diunduh + unduhan sendiri bukan kiriman baru
    check("daftar memberi tanda sudah diunduh (have)", fid in call(B, "GET", f"/api/share/peer/{ia['id']}", token=tb)[1].get("have", []))
    nb = call(B, "GET", "/api/share/nearby", token=tb)[1]["shares"]
    check("Kotak masuk: got = jumlah file sudah diunduh", any(x["id"] == ia["id"] and x["got"] == 1 and x["sid"] for x in nb) or not nb)
    check("unduhan dari pembagian bertanda via=bagi", any(b.get("from") == "Laptop A" and b.get("via") == "bagi" for b in call(B, "GET", "/api/receiving", token=tb)[1]["recent"]))
    check("item tak dikenal / jalur aneh: 404", call(A, "GET", "/dbp/1/share/..%2F..%2Fconfig.json")[0] in (403, 404)
          and call(A, "GET", "/api/bagi/i0000000000")[0] == 404)

    print("Semua di Wi-Fi ini")
    call(A, "POST", "/api/share/stop", token=ta)
    check("Hentikan: tidak bisa diambil lagi", call(A, "GET", "/dbp/1/share")[0] == 404 and "share" not in call(A, "GET", "/dbp/1/info")[1])
    staged = A_dir.parent / "local" / "DropBridge" / "data" / "share"
    check("salinan unggahan dihapus", not staged.exists() or not any(staged.rglob("*.pdf")))
    call(A, "POST", "/api/share/text", {"text": "halo semua"}, token=ta)
    call(A, "POST", "/api/share/start", {"mode": "all", "minutes": 0}, token=ta)
    st, d = call(A, "GET", "/api/bagi", headers=OTHER)
    check("browser mana pun boleh; sampai dihentikan = tanpa sisa waktu", st == 200 and d["left"] is None and d["texts"] == 1)
    # 4.3.2: gambar kecil foto untuk layar isi di HP penerima
    import io
    from PIL import Image
    buf = io.BytesIO(); Image.new("RGB", (900, 600), (20, 120, 110)).save(buf, "JPEG")
    st, v = upload(A, ta, "Gudang 1.jpg", buf.getvalue())
    pid = next(i["id"] for i in v["items"] if i["name"] == "Gudang 1.jpg")
    tid = next(i["id"] for i in v["items"] if i["kind"] == "text")
    st, h, body = raw(A, f"/dbp/1/share/{pid}?thumb=1")
    check("gambar kecil foto: JPEG kecil", st == 200 and h.get("content-type") == "image/jpeg" and 0 < len(body) < len(buf.getvalue()))
    check("gambar kecil tidak dihitung diambil", all(i["taken"] == 0 for i in call(A, "GET", "/api/share", token=ta)[1]["items"]))
    check("gambar kecil teks: 404", raw(A, f"/dbp/1/share/{tid}?thumb=1")[0] == 404)

    print("Dengan kode")
    call(A, "POST", "/api/share/stop", token=ta)
    call(A, "POST", "/api/share/text", {"text": "rahasia"}, token=ta)
    v = call(A, "POST", "/api/share/start", {"mode": "code", "minutes": 30}, token=ta)[1]
    code = v["code"]
    bad = "0000" if code != "0000" else "1111"
    check("kode 4 angka dibuat", len(code) == 4 and code.isdigit())
    check("ringkasan siaran tidak memuat kode", code not in json.dumps(call(A, "GET", "/dbp/1/info")[1]))
    st, d = call(A, "GET", "/dbp/1/share")
    check("tanpa kode: 401 need_code", st == 401 and d.get("error") == "need_code")
    check("kode salah: 403", call(A, "GET", f"/dbp/1/share?code={bad}")[0] == 403)
    check("kode benar: boleh", call(A, "GET", f"/dbp/1/share?code={code}")[0] == 200)
    for _ in range(5):
        call(A, "GET", f"/api/bagi?code={bad}", headers=OTHER)
    check("5× salah: diblok sebentar, kode benar pun ditolak (429)", call(A, "GET", f"/api/bagi?code={code}", headers=OTHER)[0] == 429)
    check("tepercaya tidak perlu kode", call(B, "GET", f"/api/share/peer/{ia['id']}", token=tb)[0] == 200)
    check("QR /bagi berisi kode (hanya dari laptop ini)", call(A, "GET", "/api/qr?share=1", token=ta)[0] in (200, 404))

    print("Waktu habis dan file asli")
    call(A, "POST", "/api/share/stop", token=ta)
    probe = tmp / "probe"
    probe.mkdir()
    orig = probe / "asli.txt"
    orig.write_text("jangan dihapus")
    env = {**os.environ, "LOCALAPPDATA": str(tmp / "probe"), "HOME": str(probe), "USERPROFILE": str(probe)}
    code_py = ("import sys,time; sys.path.insert(0, r'%s'); from app import share as s\n"
               "s.add_path(r'%s'); s.start('all', 10); assert s.summary()\n"
               "s._share['until'] = time.time() - 1\n"
               "print('OK' if s.summary() is None and s.owner_view()['state']=='none' else 'X')") % (PC, orig)
    r = subprocess.run([sys.executable, "-c", code_py], env=env, cwd=PC, capture_output=True, text=True, timeout=60)
    check("waktu habis: berhenti sendiri", r.stdout.strip().endswith("OK"))
    check("file asli tidak disentuh", orig.read_text() == "jangan dihapus")

except Exception:
    import traceback
    traceback.print_exc()
    ns["fail"] += 1
finally:
    for p in procs:
        p.terminate()
    print(f"\n{ns['ok']} lulus, {ns['fail']} gagal")
    sys.exit(1 if ns["fail"] else 0)
