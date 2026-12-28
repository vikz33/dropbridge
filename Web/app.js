(() => {
  'use strict';

  const $ = (s, root = document) => root.querySelector(s);
  const $$ = (s, root = document) => Array.from(root.querySelectorAll(s));

  // Pembuat elemen kecil: el('div', {class:'x', onclick: fn}, anak1, anak2)
  const el = (tag, props = {}, ...kids) => {
    const n = document.createElement(tag);
    for (const [k, v] of Object.entries(props)) {
      if (v === false || v == null) continue;
      if (k === 'class') n.className = v;
      else if (k === 'text') n.textContent = v;
      else if (k.startsWith('on')) n.addEventListener(k.slice(2), v);
      else n.setAttribute(k, v === true ? '' : v);
    }
    for (const kid of kids.flat()) if (kid !== false && kid != null) n.append(kid);
    return n;
  };

  const JSON_HEADERS = { 'Content-Type': 'application/json' };
  const deviceKind = /Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent) ? 'hp' : 'pc';
  let isOnPc = ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname);
  const enc = encodeURIComponent;
  const osName = (os) => ({ windows: 'Windows', linux: 'Linux', android: 'Android', mac: 'Mac' }[String(os || '').toLowerCase()] || os || '');

  let loggedIn = false;
  let timer = null;
  let maxMB = 2048;
  let urls = [];
  let folders = [];
  let rootInfo = { count: 0, size: 0, modified: 0 };
  let files = [];
  let clips = [];
  let route = { type: 'home', name: '' };
  let foldersSig = '';
  let filesSig = '';
  let clipsSig = '';
  let pcName = '';
  let remoteUrls = [];
  let storageDir = '';
  let android = { available: false, version: '' };
  let welcomeDue = false;
  let remoteName = '';
  let via = 'lan';
  let online = true;
  let devInfo = { online: 0, devices: [] };
  // Tujuan kirim di laptop: { t: 'self' } | { t: 'peer', id, name, os } | { t: 'phone', key, name, app }
  let tgt = { t: 'self' };
  try { const x = JSON.parse(store.get('db_tgt') || 'null'); if (x && x.t) tgt = x; } catch { /* bawaan */ }
  let pcInfo = { version: '', os: '', name: '', url: '' };
  let upd = null; // status pembaruan dari /api/update (hanya di laptop ini)
  let updTimer = 0;
  let updLater = ''; // diisi dari store di bawah; versi yang ditunda dengan "Nanti" (sampai ada versi berikutnya)

  // ---------- Util ----------
  const fmtSize = (b) => {
    if (b < 1024) return b + ' B';
    const units = ['KB', 'MB', 'GB', 'TB'];
    let i = -1;
    do { b /= 1024; i++; } while (b >= 1024 && i < units.length - 1);
    return b.toFixed(b >= 100 ? 0 : 1) + ' ' + units[i];
  };

  const fmtTime = (ts) => {
    const d = Date.now() / 1000 - ts;
    if (d < 45) return t('baru saja');
    if (d < 3600) return Math.round(d / 60) + t(' mnt lalu');
    if (d < 86400) return Math.round(d / 3600) + t(' jam lalu');
    return new Date(ts * 1000).toLocaleString((window.DB_LANG === 'en' ? 'en-GB' : 'id-ID'), { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  };

  const extOf = (name) => {
    const m = /\.([A-Za-z0-9]{1,5})$/.exec(name);
    return m ? m[1].toUpperCase() : 'FILE';
  };

  const stamp = () => {
    const d = new Date();
    const p = (n) => String(n).padStart(2, '0');
    return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
  };

  const store = {
    get(k) { try { return localStorage.getItem(k) || ''; } catch { return ''; } },
    set(k, v) { try { localStorage.setItem(k, v); } catch { /* abaikan */ } },
  };
  updLater = store.get('db_updLater');

  // Perkiraan pembersihan nama folder di sisi HP. Server tetap yang menentukan.
  // Satu nama folder (tanpa /), sama dengan aturan server
  const cleanPart = (s) => s
    .replace(/[<>:"/\\|?*\u0000-\u001f]/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^[. ]+|[. ]+$/g, '')
    .slice(0, 100);
  // Jalur folder bertingkat: "A/B/C" (boleh pakai \), bagian kosong dibuang
  const cleanFolder = (s) => s.split(/[\/\\]/).map(cleanPart).filter(Boolean).join('/');
  const MAX_DEPTH = 3;
  const depthOf = (p) => (p ? p.split('/').length : 0);
  const labelOf = (p) => p.split('/').pop();
  const parentOf = (p) => (p.includes('/') ? p.slice(0, p.lastIndexOf('/')) : '');
  const pathLabel = (p) => (p ? p.split('/').join(' › ') : t('Tanpa folder'));
  const encPath = (p) => p.split('/').map(encodeURIComponent).join('/');

  // Apakah a dan b hanya berbeda satu huruf (tambah/kurang/ganti)?
  function withinOneEdit(a, b) {
    a = a.toLowerCase();
    b = b.toLowerCase();
    if (a === b) return false;
    if (Math.abs(a.length - b.length) > 1) return false;
    let i = 0;
    while (i < a.length && i < b.length && a[i] === b[i]) i++;
    if (a.length === b.length) return a.slice(i + 1) === b.slice(i + 1);
    const [s, l] = a.length < b.length ? [a, b] : [b, a];
    return s.slice(i) === l.slice(i + 1);
  }

  // Tujuan "Tanpa folder" (langsung di folder penyimpanan) ditulis apa adanya di kotak folder
  const ROOT_LABEL = t('Tanpa folder');
  const isRootLabel = (s) => { const v = s.trim().toLowerCase(); return v === ROOT_LABEL.toLowerCase() || v === 'tanpa folder' || v === 'no folder'; };
  const findFolder = (name) => folders.find((f) => f.name.toLowerCase() === name.toLowerCase());

  // action: { label, onclick } mis. "Urungkan" setelah menghapus; tampil 4 detik
  function toast(msg, type = '', action = null) {
    const tw = el('div', { class: 'toast ' + type }, el('span', { text: t(msg) }));
    const ms = action ? 4000 : 2600;
    if (action) {
      tw.classList.add('has-act');
      tw.append(el('button', { type: 'button', class: 'toast-act', text: action.label, onclick: () => { tw.remove(); action.onclick(); } }));
    }
    // Saat lembar/dialog terbuka, toast harus di dalamnya supaya tampil dan bisa diketuk (lapisan atas)
    const box = $('#toasts');
    const top = $$('dialog[open]').pop() || document.body;
    if (box.parentElement !== top) top.append(box);
    box.append(tw);
    setTimeout(() => tw.classList.add('out'), ms);
    setTimeout(() => tw.remove(), ms + 400);
  }

  // Clipboard API butuh HTTPS; di http://192.168.x.x harus pakai cara lama.
  async function copyText(text) {
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(text);
        return true;
      }
    } catch { /* lanjut ke cara lama */ }
    const ta = el('textarea', { readonly: true, style: 'position:fixed;top:0;left:0;opacity:0' });
    ta.value = text;
    (document.querySelector('dialog[open]') || document.body).append(ta); // di dalam dialog terbuka: di luar itu tidak bisa difokus
    ta.focus();
    ta.select();
    ta.setSelectionRange(0, text.length);
    let ok = false;
    try { ok = document.execCommand('copy'); } catch { /* abaikan */ }
    ta.remove();
    return ok;
  }

  function linkify(text) {
    const frag = document.createDocumentFragment();
    const re = /https?:\/\/[^\s<>"']+/g;
    let last = 0;
    let m;
    while ((m = re.exec(text))) {
      if (m.index > last) frag.append(text.slice(last, m.index));
      frag.append(el('a', { href: m[0], target: '_blank', rel: 'noopener noreferrer', text: m[0] }));
      last = m.index + m[0].length;
    }
    if (last < text.length) frag.append(text.slice(last));
    return frag;
  }

  // ---------- API ----------
  async function api(path, opts = {}) {
    const r = await fetch(path, { credentials: 'same-origin', ...opts });
    if (r.status === 401 && path !== '/api/login') {
      showLogin();
      const e = new Error(t('Sesi berakhir, masukkan PIN lagi.'));
      e.status = 401;
      throw e;
    }
    if (!r.ok) {
      let msg = t('Terjadi kesalahan (') + r.status + ')';
      let data = {};
      try {
        data = await r.json();
        if (typeof data.detail === 'string') msg = t(data.detail);
      } catch { /* abaikan */ }
      const e = new Error(msg);
      e.status = r.status;
      e.data = data;
      throw e;
    }
    return r.json();
  }

  function setOnline(ok) {
    online = ok;
    $('#dot').classList.toggle('off', !ok);
    renderStatus();
    renderRouteRow();
  }

  let myName = '';  // nama perangkat browser ini (dari /api/session)
  const pcLabel = () => (isOnPc ? t('Komputer ini') : (pcName || t('Komputer')));

  // Baris status di bawah judul: koneksi + jumlah perangkat
  function renderStatus() {
    const st = $('#statusText');
    if (!online) { st.textContent = t('Terputus dari ') + pcLabel() + t(' · cek Wi-Fi'); return; }
    const n = devInfo.phones != null ? devInfo.phones : (devInfo.online || 0);
    // Jalur sambungan: Wi-Fi/hotspot yang sama (tanpa internet) atau Tailscale (lewat internet)
    // 4.3.8 (papan 89): di komputer ini = status perangkat ini ("Nama · siap menerima"), sama dengan HP
    st.textContent = isOnPc ? (pcName ? pcName + ' · ' : '') + t('siap menerima') + (n ? ' · ' + T`${n} HP terhubung` : '') : T`Terhubung ke ${pcLabel()}` + (via === 'tailscale' ? t(' · lewat internet (Tailscale)') : t(' · Wi-Fi lokal, tanpa internet'));
  }

  function setTitle() {
    const where = isOnPc ? t('Komputer ini') : pcLabel();
    const page = route.type === 'recv' ? t('Terima') : route.type === 'kirim' ? t('Kirim') : route.type === 'send' ? t('Kirim ke ') + where : route.type === 'more' ? (route.name === 'kelola' ? t('Kelola perangkat') : t('Perangkat')) : route.type === 'welcome' ? t('Selamat datang') : t('File di ') + where;
    $('#pageTitle').textContent = page;
    document.title = page + ' · DropBridge';
  }

  // ---------- Layar ----------
  function showLogin() {
    loggedIn = false;
    clearInterval(timer);
    $('#app').hidden = true;
    $('#login').hidden = false;
    $('#pin').focus();
  }

  function showApp() {
    loggedIn = true;
    if (queue.length) setTimeout(runQueue, 0);
    $('#login').hidden = true;
    $('#app').hidden = false;
    $('#loginError').textContent = '';
    foldersSig = filesSig = clipsSig = '';
    applyRoute();
    refresh();
    checkName();
    clearInterval(timer);
    timer = setInterval(() => { if (!document.hidden) refresh(); }, 4000);
  }

  let qrIdx = 0;
  let photoMaxKB = 512;

  function renderAddr() {
    for (const box of $$('[data-addr]')) {
      box.replaceChildren();
      if (!urls.length || (!isOnPc && box.closest('#login'))) { box.hidden = true; continue; }
      box.hidden = false;
      const img = el('img', {
        class: 'addr-qr', width: 168, height: 168,
        alt: t('Kode QR untuk membuka DropBridge dari HP'),
        src: '/api/qr?pin=1&i=' + qrIdx + '&t=' + Date.now(),
      });
      const qrBox = el('div', { class: 'addr-qrbox' }, img,
        el('div', { class: 'addr-qrcap', text: isOnPc ? t('Scan dengan kamera HP: langsung terbuka dan masuk, tanpa mengetik PIN.') : t('Teman scan QR ini, lalu masukkan PIN dari layar komputer.') }));
      img.addEventListener('error', () => { qrBox.hidden = true; });
      box.append(
        el('div', { class: 'addr-wrap' },
          qrBox,
          el('div', { class: 'addr-side' },
            el('div', { class: 'addr-title', text: t('Atau ketik alamat ini di browser HP (ketuk untuk menyalin dan memilih QR):') }),
            el('div', { class: 'addr-list' },
              urls.map((u, idx) => el('button', {
                type: 'button', text: u, 'aria-pressed': idx === qrIdx ? 'true' : 'false',
                onclick: async () => { qrIdx = idx; renderAddr(); toast((await copyText(u)) ? t('Alamat disalin') : t('Gagal menyalin')); },
              }))))));
    }
  }

  // Kartu "Dari luar jaringan" (Tailscale): QR alamat 100.x, atau langkah memasang
  function renderRemote() {
    const has = remoteUrls.length > 0;
    $('#remoteCard').hidden = !has && !isOnPc;
    $('#tabLuar').hidden = $('#remoteCard').hidden;
    setAddTab(addTab);
    $('#remoteOn').hidden = !has;
    $('#remoteOff').hidden = has;
    if (!has) return;
    $('#remoteQr').src = '/api/qr?remote=1&pin=1&t=' + Date.now();
    const list = remoteName ? [...remoteUrls, `http://${remoteName}:${location.port || 8000}`] : remoteUrls;
    $('#remoteList').replaceChildren(...list.map((u) => el('button', {
      type: 'button', text: u,
      onclick: async () => toast((await copyText(u)) ? t('Alamat disalin') : t('Gagal menyalin')),
    })));
  }

  async function loadInfo() {
    try {
      const r = await fetch('/api/info');
      const d = await r.json();
      urls = d.urls || [];
      remoteUrls = d.remote_urls || [];
      remoteName = d.remote_name || '';
      via = d.via || 'lan';
      storageDir = d.storage_dir || '';
      android = d.android || android;
      welcomeDue = !!d.welcome;
      if (d.updated && !updToastShown) showUpdatedToast(d.version || '');
      if (d.notify != null) $('#notifyChk').checked = !!d.notify;
      // 4.2.14: di laptop sendiri, bahasa yang tersimpan di server dipakai bila browser ini belum memilih
      if (d.lang && !store.get('db_lang') && d.lang !== (window.DB_LANG_PREF || 'system')) { store.set('db_lang', d.lang); location.reload(); return; }
      pcInfo = { version: d.version || '', os: d.os || '', name: d.pc_name || '', url: (d.urls || [])[0] || '' };
      renderStore();
      renderApk();
      // Versi terpasang yang baru dipasang/diperbarui: tampilkan Selamat datang sekali
      if (welcomeDue && isOnPc && !location.hash) location.hash = '#/selamat-datang';
      if (d.this_pc) isOnPc = true;
      if (d.pc_name) pcName = d.pc_name;
      maxMB = d.max_upload_mb || maxMB;
      if (typeof d.photo_max_kb === 'number' && !store.get('db_photo_kb') && d.photo_max_kb <= 0) store.set('db_photo_kb', '0');  // config lama "0 = nonaktif" tetap dihormati
      renderShrink();
      renderRouteRow();
      renderSettings();
      renderAddr();
      renderRemote();
      setTitle();
      renderStatus();
    } catch { /* tidak kritis */ }
  }

  // ---------- Kotak nama folder (saran + petunjuk) ----------
  function makeCombo(input, list, hintEl, { onInput, tagEl } = {}) {
    let active = -1;
    let items = [];

    function close() { list.hidden = true; active = -1; }

    function choose(name) {
      input.value = name;
      close();
      updateHint();
      if (onInput) onInput();
      input.focus();
    }

    function openList() {
      const q = input.value.trim().toLowerCase();
      items = folders.filter((f) => !q || f.name.toLowerCase().includes(q)).slice(0, 8);
      if (isRootLabel(input.value)) items = [];
      if (!items.length || (items.length === 1 && items[0].name.toLowerCase() === q)) { close(); return; }
      list.replaceChildren(...items.map((f, i) => el('li', {},
        el('button', {
          type: 'button',
          tabindex: '-1',
          onmousedown: (e) => e.preventDefault(), // jangan hilangkan fokus dari input
          onclick: () => choose(f.name),
        }, el('span', { text: pathLabel(f.name) }), el('span', { class: 'cnt', text: T`${f.count} file` })))));
      active = -1;
      list.hidden = false;
    }

    function mark() {
      $$('button', list).forEach((b, i) => { b.style.background = i === active ? 'var(--bg)' : ''; });
    }

    // Petunjuk singkat di kanan atas (tagEl: "Sudah ada", "Subfolder baru") + catatan di bawah kotak (hintEl)
    function updateHint() {
      hintEl.replaceChildren();
      hintEl.className = 'hint';
      if (tagEl) { tagEl.textContent = ''; tagEl.className = 'folder-tag'; }
      const tag = (short, long, cls) => {
        if (tagEl) { tagEl.textContent = short; if (cls) tagEl.classList.add(cls); return; }
        hintEl.prepend(el('div', { text: long }));
        if (cls === 'ok') hintEl.classList.add('ok');
      };
      const raw = input.value;
      if (!raw.trim()) return;
      if (tagEl && isRootLabel(raw)) { tag(t('Langsung di penyimpanan'), '', 'ok'); return; }
      const cleaned = cleanFolder(raw);
      if (!cleaned) { hintEl.classList.add('warn'); hintEl.textContent = t('Nama folder tidak valid.'); return; }
      if (depthOf(cleaned) > MAX_DEPTH) {
        tag(T`Maks. ${MAX_DEPTH} tingkat`, '', 'bad');
        hintEl.classList.add('warn');
        hintEl.textContent = T`Paling banyak ${MAX_DEPTH} tingkat folder, mis. Kontainer/Pos/Tanggal.`;
        return;
      }
      const exist = findFolder(cleaned);
      if (cleaned !== raw.trim() && cleaned !== raw.trim().replace(/\s*[\/\\]\s*/g, '/')) hintEl.append(el('div', { class: 'sub', text: t('Nama disesuaikan menjadi: ') + pathLabel(cleaned) }));
      if (exist) {
        tag(t('Sudah ada'), T`Folder sudah ada · ${exist.count} file`, 'ok');
        return;
      }
      const par = parentOf(cleaned);
      tag(par ? t('Subfolder baru') : t('Folder baru'), par
        ? T`Subfolder baru di ${pathLabel(findFolder(par) ? findFolder(par).name : par)}, dibuat saat file dikirim.`
        : t('Folder baru, dibuat saat file dikirim.'));
      if (cleaned.length >= 4) {
        const sim = folders.filter((f) => withinOneEdit(f.name, cleaned)).slice(0, 3);
        if (sim.length) {
          hintEl.classList.add('warn', 'similar');
          hintEl.append(el('div', {},
            t('Mirip dengan '),
            sim.map((f) => el('button', { type: 'button', class: 'link', text: pathLabel(f.name), onclick: () => choose(f.name) })),
            t('. Salah ketik?')));
        }
      }
    }

    input.addEventListener('input', () => { openList(); updateHint(); if (onInput) onInput(); });
    input.addEventListener('focus', openList);
    input.addEventListener('blur', () => setTimeout(close, 120));
    input.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowDown' && !list.hidden) { e.preventDefault(); active = Math.min(items.length - 1, active + 1); mark(); }
      else if (e.key === 'ArrowUp' && !list.hidden) { e.preventDefault(); active = Math.max(0, active - 1); mark(); }
      else if (e.key === 'Enter' && !list.hidden && active >= 0) { e.preventDefault(); choose(items[active].name); }
      else if (e.key === 'Escape' && !list.hidden) { e.stopPropagation(); close(); }
    });
    return { updateHint, close };
  }

  const sendCombo = makeCombo($('#folderInput'), $('#suggest'), $('#folderHint'), { tagEl: $('#folderTag') });
  const moveCombo = makeCombo($('#moveInput'), $('#moveSuggest'), $('#moveHint'));

  function setTarget(name) {
    $('#folderInput').value = name;
    sendCombo.updateHint();
  }

  // ---------- Rute ----------
  function parseHash() {
    const h = location.hash;
    if (h === '#/root') return { type: 'root', name: '' };
    if (h.startsWith('#/f/')) {
      try { return { type: 'folder', name: decodeURIComponent(h.slice(4)) }; } catch { /* jatuh ke beranda */ }
    }
    if (h === '#/folders') return { type: 'home', name: '' };
    if (h === '#/perangkat/kelola') return { type: 'more', name: 'kelola' };
    if (h === '#/perangkat' || h === '#/ekosistem' || h === '#/hubungkan' || h === '#/lainnya' || h === '#/home') return { type: 'more', name: '' };
    if (h === '#/selamat-datang') return { type: 'welcome', name: '' };
    if (h === '#/terima') return { type: 'recv', name: '' };
    if (h === '#/kirim') return { type: lapMode() ? 'kirim' : 'send', name: '' };
    return { type: lapMode() ? 'more' : 'send', name: '' }; // 4.2.5: laptop ini dibuka di Perangkat
  }

  const inFolder = () => route.type === 'folder' || route.type === 'root';

  function applyRoute() {
    if (location.hash === '#/pengaturan') { // dari menu tray: buka Pengaturan
      history.replaceState(null, '', '#/');
      renderSettings();
      if (!$('#setDlg').open) $('#setDlg').showModal();
    }
    route = parseHash();
    if ((route.type === 'recv' || route.type === 'kirim') && !lapMode()) route = { type: 'send' };
    if (myRole !== 'full' && route.type !== 'send' && route.type !== 'more' && route.type !== 'welcome') {
      route = { type: 'send' };
      if (location.hash && location.hash !== '#/') history.replaceState(null, '', '#/');
    }
    files = [];
    filesSig = '';
    const home = route.type === 'home';
    const page = ['send', 'more', 'welcome', 'recv', 'kirim'].includes(route.type) ? route.type : 'folders';
    $('#pageRecv').hidden = page !== 'recv';
    $('#pageKirim').hidden = page !== 'kirim';
    placeUploads(page);
    applyLapNav();
    if (page === 'recv') { $('#qrOff').hidden = !!urls.length; renderAddr(); recvSig = ''; loadRecv().catch(() => {}); shareSig = ''; loadShare().catch(() => {}); renderRecvMe(); lapPeers().then(renderRecvMe).catch(() => {}); }
    if (page === 'kirim') { renderKirim(); lapPeers().then(renderKirim).catch(() => {}); }
    $('#pageWelcome').hidden = page !== 'welcome';
    if (page === 'welcome') loadStorage();
    $('#pageSend').hidden = page !== 'send';
    $('#pageFolders').hidden = page !== 'folders';
    $('#pageMore').hidden = page !== 'more';
    for (const a of $$('.mainnav a')) {
      const nav = page === 'kirim' ? 'send' : page;
      if (a.dataset.nav === nav) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current');
    }
    $('#homeView').hidden = !home;
    $('#folderView').hidden = !inFolder();
    closeMenu();
    setTitle();
    renderUpdated();
    window.scrollTo(0, 0);
    if (route.type === 'folder') {
      setTarget(route.name);
      store.set('db_target', route.name);
    }
    if (inFolder()) {
      const root = route.type === 'root';
      $('#fvTitle').textContent = root ? t('Tanpa folder') : labelOf(route.name);
      $('#fvMeta').textContent = '';
      $('#fvMenu').hidden = root;
      $('#gNew').hidden = root || depthOf(route.name) >= MAX_DEPTH;
      $('.back', $('#folderView')).href = root || !parentOf(route.name) ? '#/folders' : '#/f/' + enc(parentOf(route.name));
      renderCrumbs();
      renderSubs();
      $('#grid').replaceChildren();
      loadFiles().catch(() => {});
    } else if (home) {
      renderHome();
    } else if (route.type === 'more') {
      loadHub(true).catch(() => {});
      loadInfo();
    } else if (route.type === 'send') {
      if (isOnPc && myRole === 'full') loadIncoming().catch(() => {});
    }
  }

  window.addEventListener('hashchange', () => { if (loggedIn) applyRoute(); });

  const curFolder = () => (route.type === 'folder' ? route.name : '');

  // ---------- Daftar folder ----------
  async function loadFolders() {
    // Di halaman Kirim dengan tujuan laptop lain: saran dan Pilih folder memakai folder laptop itu
    const remote = isOnPc && tgt.t === 'peer' && route.type === 'send';
    let d;
    try { d = await api(remote ? '/api/peers/folders?id=' + enc(tgt.id) : '/api/folders'); }
    catch (e) { if (!remote) throw e; d = { folders: [], root: { count: 0 } }; }
    const sig = (remote ? 'r' + tgt.id : 'l') + JSON.stringify(d) + Math.floor(Date.now() / 60000);
    folders = d.folders;
    rootInfo = d.root || rootInfo;
    if (sig !== foldersSig) {
      foldersSig = sig;
      sendCombo.updateHint();
      if (route.type === 'home') renderHome();
      if (route.type === 'folder') { renderSubs(); renderMeta(); }
      if ($('#pickDlg').open) renderPick();
    }
  }


  // Folder yang terakhir dipakai HP/laptop ini (paling baru di depan), untuk panel Pilih folder
  const recentTargets = () => { try { return JSON.parse(store.get('db_recent') || '[]').filter((x) => typeof x === 'string'); } catch { return []; } };
  function rememberTarget(p) {
    if (!p) return;
    const list = [p, ...recentTargets().filter((x) => x.toLowerCase() !== p.toLowerCase())].slice(0, 8);
    store.set('db_recent', JSON.stringify(list));
  }

  // ---------- Ikon kecil ----------
  const svg = (html) => { const t = document.createElement('template'); t.innerHTML = html.trim(); return t.content.firstChild; };
  const IC = {
    dots: '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="12" cy="5" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="12" cy="19" r="2"/></svg>',
    folder: '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>',
    up: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 19V5"/><path d="M5 12l7-7 7 7"/></svg>',
    down: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 4v12"/><path d="M6 11l6 6 6-6"/><path d="M4 20h16"/></svg>',
    move: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><path d="M10 13h6M13 10l3 3-3 3"/></svg>',
    edit: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 20h4L19 9l-4-4L4 16z"/></svg>',
    trash: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/></svg>',
    share: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="18" cy="5" r="2.5"/><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="19" r="2.5"/><path d="M8.2 10.8l7.6-4.4M8.2 13.2l7.6 4.4"/></svg>',
    check: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12l5 5 9-10"/></svg>',
    newf: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><path d="M12 10.5v5M9.5 13h5"/></svg>',
    chev: '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 6l6 6-6 6"/></svg>',
    play: '<svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>',
  };

  // ---------- Menu titik tiga ----------
  let menuFrom = null;
  function closeMenu() {
    const m = $('#menu');
    if (m.hidden) return;
    m.hidden = true;
    m.replaceChildren();
    if (menuFrom) { menuFrom.setAttribute('aria-expanded', 'false'); menuFrom.focus({ preventScroll: true }); }
    menuFrom = null;
  }
  // items: [{ label, icon, onclick, danger, href, download }]
  function openMenu(btn, items) {
    if (menuFrom === btn) { closeMenu(); return; }
    closeMenu();
    const m = $('#menu');
    // Menu dari dalam dialog (mis. lembar Teks) harus ikut di dalam dialog supaya tampil di atasnya
    const host = btn.closest('dialog') || document.body;
    if (m.parentElement !== host) host.append(m);
    for (const it of items) {
      const node = el(it.href ? 'a' : 'button', {
        role: 'menuitem', class: 'mi' + (it.danger ? ' danger' : ''),
        type: it.href ? null : 'button', href: it.href || null, download: it.download || null,
        onclick: () => { closeMenu(); if (it.onclick) it.onclick(); },
      }, svg(it.icon), el('span', { text: it.label }));
      m.append(node);
    }
    m.hidden = false;
    menuFrom = btn;
    btn.setAttribute('aria-expanded', 'true');
    const r = btn.getBoundingClientRect();
    const w = m.offsetWidth, h = m.offsetHeight;
    let left = Math.min(window.innerWidth - w - 8, r.right - w);
    let top = r.bottom + 4;
    if (top + h > window.innerHeight - 8) top = Math.max(8, r.top - h - 4);
    m.style.left = Math.max(8, left) + 'px';
    m.style.top = top + 'px';
    const first = $('.mi', m);
    if (first) first.focus({ preventScroll: true });
  }
  document.addEventListener('pointerdown', (e) => {
    if (!$('#menu').hidden && !e.target.closest('#menu') && !(menuFrom && menuFrom.contains(e.target))) closeMenu();
  });
  document.addEventListener('keydown', (e) => {
    if ($('#menu').hidden) return;
    if (e.key === 'Escape') { e.preventDefault(); closeMenu(); return; }
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      const all = $$('.mi', $('#menu'));
      const i = all.indexOf(document.activeElement);
      all[(i + (e.key === 'ArrowDown' ? 1 : all.length - 1)) % all.length].focus();
    }
  });
  window.addEventListener('resize', closeMenu);
  window.addEventListener('scroll', closeMenu, { passive: true });

  // ---------- Urutkan ----------
  const SORTS = {
    folder: [['new', t('Terbaru diubah')], ['old', t('Terlama diubah')], ['az', t('Nama A–Z')], ['za', t('Nama Z–A')], ['big', t('Ukuran terbesar')]],
    file: [['new', t('Terbaru diambil')], ['old', t('Terlama diambil')], ['az', t('Nama A–Z')], ['za', t('Nama Z–A')], ['big', t('Ukuran terbesar')]],
  };
  const pref = {
    folderSort: store.get('db_fsort') || 'new',
    fileSort: store.get('db_gsort') || 'new',
    folderView: store.get('db_allview') === 'grid' ? 'grid' : 'list',
    fileView: store.get('db_gview') === 'list' ? 'list' : 'grid', // isi folder: foto paling enak dilihat sebagai kotak
  };
  const coll = new Intl.Collator('id', { numeric: true, sensitivity: 'base' });
  function sortBy(arr, how) {
    const a = arr.slice();
    if (how === 'az') a.sort((x, y) => coll.compare(x.name, y.name));
    else if (how === 'za') a.sort((x, y) => coll.compare(y.name, x.name));
    else if (how === 'big') a.sort((x, y) => y.size - x.size);
    else if (how === 'old') a.sort((x, y) => x.modified - y.modified || coll.compare(x.name, y.name));
    else a.sort((x, y) => y.modified - x.modified || coll.compare(x.name, y.name));
    return a;
  }
  const sortName = (kind, key) => (SORTS[kind].find((o) => o[0] === key) || SORTS[kind][0])[1];

  let sortKind = 'folder';
  function openSort(kind) {
    sortKind = kind;
    const cur = kind === 'folder' ? pref.folderSort : pref.fileSort;
    $('#sortOpts').replaceChildren(...SORTS[kind].map(([key, label]) => el('button', {
      type: 'button', role: 'radio', class: 'sort-opt', 'aria-checked': key === cur ? 'true' : 'false',
      onclick: () => {
        if (sortKind === 'folder') { pref.folderSort = key; store.set('db_fsort', key); renderHome(); renderSubs(); }
        else { pref.fileSort = key; store.set('db_gsort', key); renderGrid(); }
        syncTools();
        $('#sortDlg').close();
      },
    }, el('span', { text: label }), key === cur ? svg(IC.check) : '')));
    $('#sortDlg').showModal();
    const on = $('.sort-opt[aria-checked="true"]', $('#sortOpts'));
    if (on) on.focus();
  }
  $('#sortDlg').addEventListener('click', (e) => { if (e.target.id === 'sortDlg') e.target.close(); });
  $('#fSort').addEventListener('click', () => openSort('folder'));
  $('#gSort').addEventListener('click', () => openSort('file'));

  function syncTools() {
    $('.sort-label', $('#fSort')).textContent = sortName('folder', pref.folderSort);
    $('.sort-label', $('#gSort')).textContent = sortName('file', pref.fileSort);
    $('#fgList').setAttribute('aria-pressed', pref.folderView === 'list');
    $('#fgGrid').setAttribute('aria-pressed', pref.folderView === 'grid');
    $('#gvList').setAttribute('aria-pressed', pref.fileView === 'list');
    $('#gvGrid').setAttribute('aria-pressed', pref.fileView === 'grid');
    $('#folderList').classList.toggle('grid-view', pref.folderView === 'grid');
    $('#grid').classList.toggle('list-view', pref.fileView === 'list');
  }
  const setFolderView = (v) => { pref.folderView = v; store.set('db_allview', v); syncTools(); renderHome(); renderSubs(); };
  const setFileView = (v) => { pref.fileView = v; store.set('db_gview', v); syncTools(); renderGrid(); };
  $('#fgList').addEventListener('click', () => setFolderView('list'));
  $('#fgGrid').addEventListener('click', () => setFolderView('grid'));
  $('#gvList').addEventListener('click', () => setFileView('list'));
  $('#gvGrid').addEventListener('click', () => setFileView('grid'));
  syncTools();

  // ---------- Daftar folder ----------
  // Kirim langsung ke folder tertentu: pilih file, lalu lihat kemajuannya di halaman Kirim.
  let pickFor = null;
  function sendTo(folder) {
    pickFor = folder;
    pickInto($('#picker2'), sendPicked);
  }
  $('#picker2').addEventListener('change', (e) => {
    const list = Array.from(e.target.files || []);
    e.target.value = '';
    sendPicked(list);
  });
  function sendPicked(list) {
    if (!list.length || pickFor === null) return;
    const folder = pickFor;
    pickFor = null;
    if (folder) { setTarget(folder); store.set('db_target', folder); }
    location.hash = '#/';
    enqueue(list, folder);
  }

  function folderMenu(f, btn) {
    const items = [{ label: t('Kirim ke sini'), icon: IC.up, onclick: () => sendTo(f.name) }];
    if (!f.root && depthOf(f.name) < MAX_DEPTH) items.push({ label: t('Folder baru di dalamnya'), icon: IC.newf, onclick: () => openNew(f.name) });
    if (!f.root) items.push({ label: t('Unduh semua (ZIP)'), icon: IC.down, href: '/api/folders/' + encPath(f.name) + '/zip', download: labelOf(f.name) + '.zip' });
    openMenu(btn, items);
  }

  function folderItem(f, fullPath = false) {
    const href = f.root ? '#/root' : '#/f/' + enc(f.name);
    const sub = (f.subs ? T`${f.subs} folder · ` : '') + T`${f.count} file · ${fmtSize(f.size)}` + (f.modified && !f.root ? ' · ' + fmtTime(f.modified) : '');
    const shown = f.root ? f.name : fullPath ? pathLabel(f.name) : labelOf(f.name);
    const dots = el('button', {
      type: 'button', class: 'dots', 'aria-label': t('Pilihan untuk ') + f.name, 'aria-haspopup': 'menu', 'aria-expanded': 'false',
      onclick: (e) => folderMenu(f, e.currentTarget),
    }, svg(IC.dots));
    return el('li', { class: 'frow' + (f.root ? ' root' : '') },
      el('a', { class: 'frow-main', href },
        el('span', { class: 'fic' }, svg(IC.folder)),
        el('span', { class: 'meta' },
          el('span', { class: 'name' + (!f.root && /\d{3}/.test(shown) ? ' code' : ''), text: shown, title: pathLabel(f.name) }),
          el('span', { class: 'sub', text: sub }))),
      dots);
  }

  function renderHome() {
    const list = $('#folderList');
    const q = $('#fSearch').value.trim().toLowerCase();
    list.replaceChildren();
    // Tanpa pencarian: folder tingkat atas saja. Dengan pencarian: semua tingkat, tampil jalur lengkap.
    const shown = sortBy(folders.filter((x) => (q ? x.name.toLowerCase().includes(q) : !x.parent)), pref.folderSort);
    // "Tanpa folder" selalu paling atas, apa pun urutannya
    if (rootInfo.count > 0 && (!q || ROOT_LABEL.toLowerCase().includes(q) || 'tanpa folder'.includes(q))) {
      list.append(folderItem({ name: t('Tanpa folder'), root: true, count: rootInfo.count, size: rootInfo.size, modified: rootInfo.modified }));
    }
    for (const f of shown) list.append(folderItem(f, !!q));
    if (!list.children.length) {
      list.append(el('li', { class: 'empty', text: q ? t('Tidak ada folder yang cocok.') : t('Belum ada folder. Kirim file ke sebuah nama folder dan folder itu akan dibuat otomatis.') }));
    }
  }
  $('#fSearch').addEventListener('input', renderHome);

  // ---------- Isi folder ----------
  async function loadFiles() {
    if (!inFolder()) return;
    const asked = route;
    let d;
    try {
      d = await api('/api/files?folder=' + enc(curFolder()));
    } catch (e) {
      if (e.status === 404 && asked === route) {
        toast('Folder tidak ditemukan', 'err');
        location.hash = '#/folders';
        return;
      }
      throw e;
    }
    if (asked !== route) return; // pengguna sudah pindah halaman
    const sig = JSON.stringify(d.files) + Math.floor(Date.now() / 60000);
    files = d.files;
    if (sig !== filesSig) { filesSig = sig; renderGrid(); }
  }

  const childrenOf = (p) => folders.filter((f) => (f.parent || '') === p);

  function renderCrumbs() {
    const nav = $('#fvCrumbs');
    nav.replaceChildren();
    if (route.type !== 'folder') return;
    const parts = route.name.split('/');
    nav.append(el('a', { href: '#/folders', text: t('File') }));
    parts.forEach((x, i) => {
      nav.append(el('span', { 'aria-hidden': 'true', text: '›' }));
      const p = parts.slice(0, i + 1).join('/');
      nav.append(i === parts.length - 1 ? el('span', { class: 'here', text: x, 'aria-current': 'page' }) : el('a', { href: '#/f/' + enc(p), text: x }));
    });
  }

  function renderSubs() {
    const subs = route.type === 'folder' ? sortBy(childrenOf(route.name), pref.folderSort) : [];
    $('#subWrap').hidden = !subs.length;
    $('#subList').classList.toggle('grid-view', pref.folderView === 'grid');
    $('#subList').replaceChildren(...subs.map((f) => folderItem(f)));
  }

  function renderMeta() {
    const subs = route.type === 'folder' ? childrenOf(route.name).length : 0;
    const total = files.reduce((n, f) => n + f.size, 0);
    $('#fvMeta').textContent = (subs ? T`${subs} folder · ` : '') + T`${files.length} file · ${fmtSize(total)}`;
  }

  const fileUrl = (f, folder) => '/api/files/' + enc(f.name) + '?folder=' + enc(folder);

  function fileMenu(f, btn) {
    const folder = curFolder();
    const items = [{ label: t('Unduh'), icon: IC.down, href: fileUrl(f, folder), download: f.name }];
    if (navigator.canShare && window.isSecureContext) {
      items.push({ label: t('Bagikan'), icon: IC.share, onclick: () => shareFile(f) });
    }
    items.push({ label: t('Pindah ke folder lain'), icon: IC.move, onclick: () => openMove(f) });
    items.push({ label: t('Hapus'), icon: IC.trash, danger: true, onclick: () => removeFile(f) });
    openMenu(btn, items);
  }

  async function shareFile(f) {
    try {
      const r = await fetch(fileUrl(f, curFolder()), { credentials: 'same-origin' });
      const file = new File([await r.blob()], f.name, { type: f.mime || 'application/octet-stream' });
      if (navigator.canShare({ files: [file] })) await navigator.share({ files: [file] });
      else toast('HP ini tidak bisa membagikan file dari browser', 'err');
    } catch (e) { if (e && e.name !== 'AbortError') toast('Gagal membagikan', 'err'); }
  }

  function renderGrid() {
    const grid = $('#grid');
    grid.replaceChildren();
    renderMeta();
    $('#fileLabel').hidden = !files.length;
    if (!files.length) {
      if ($('#subWrap').hidden) grid.append(el('div', { class: 'empty', text: t('Folder ini kosong. Ketuk Kirim ke folder ini, atau buat subfolder dengan ikon folder+.') }));
      return;
    }
    const folder = curFolder();
    const asList = pref.fileView === 'list';
    for (const f of sortBy(files, pref.fileSort)) {
      const url = fileUrl(f, folder);
      const badge = () => el('span', { class: 'ext big', 'data-kind': f.kind, text: extOf(f.name) });
      const pic = el('span', { class: 'pic' });
      if (f.thumb) {
        const img = el('img', { class: 'thumb', loading: 'lazy', alt: '', src: `/api/files/${enc(f.name)}/thumb?folder=${enc(folder)}` });
        img.addEventListener('error', () => img.replaceWith(badge()), { once: true });
        pic.append(img);
      } else {
        pic.append(badge());
      }
      if (f.kind === 'video') pic.append(el('span', { class: 'play' }, svg(IC.play)));
      const open = () => (f.previewable ? openPreview(f) : (location.href = url));
      const main = el('button', { type: 'button', class: 'tile-main', title: f.name, 'aria-label': f.name, onclick: open }, pic);
      if (asList) {
        main.append(el('span', { class: 'meta' },
          el('span', { class: 'name', text: f.name }),
          el('span', { class: 'sub', text: fmtSize(f.size) + ' · ' + fmtTime(f.modified) })));
      } else if (!f.thumb) {
        main.append(el('span', { class: 'tile-name', text: f.name }));
      }
      const dots = el('button', {
        type: 'button', class: 'dots', 'aria-label': t('Pilihan untuk ') + f.name, 'aria-haspopup': 'menu', 'aria-expanded': 'false',
        onclick: (e) => fileMenu(f, e.currentTarget),
      }, svg(IC.dots));
      grid.append(el('div', { class: 'tile' + (f.thumb ? ' has-thumb' : '') }, main, dots));
    }
  }

  async function removeFile(f) {
    if (!confirm(T`Hapus "${f.name}" dari komputer?\n\nFile dipindah ke Recycle Bin / Tempat Sampah di komputer, jadi masih bisa dikembalikan dari sana.`)) return;
    try {
      const r = await api('/api/files/' + enc(f.name) + '?folder=' + enc(curFolder()), { method: 'DELETE' });
      toast('File dipindah ke ' + (r.trash || t('Tempat Sampah')));
      await Promise.all([loadFiles(), loadFolders()]);
    } catch (e) { toast(e.message, 'err'); }
  }

  // ---------- Aksi folder ----------
  $('#fvSend').addEventListener('click', () => sendTo(curFolder()));
  $('#fvMenu').addEventListener('click', (e) => {
    if (route.type !== 'folder') return;
    openMenu(e.currentTarget, [
      ...(storageDir ? [{ label: t('Buka di File Explorer'), icon: IC.folder, onclick: () => openExplorer(route.name) }] : []),
      { label: t('Unduh semua (ZIP)'), icon: IC.down, href: '/api/folders/' + encPath(route.name) + '/zip', download: labelOf(route.name) + '.zip' },
      { label: t('Ganti nama'), icon: IC.edit, onclick: renameFolder },
      { label: t('Hapus folder'), icon: IC.trash, danger: true, onclick: deleteFolder },
    ]);
  });

  async function renameFolder() {
    const old = route.name;
    const next = prompt('Nama baru untuk folder ini:', labelOf(old));
    if (next == null || !next.trim() || next.trim() === labelOf(old)) return;
    try {
      const d = await api('/api/folders/' + encPath(old), { method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({ name: next }) });
      if ($('#folderInput').value === old) { setTarget(d.name); store.set('db_target', d.name); }
      toast('Nama folder diganti');
      location.hash = '#/f/' + enc(d.name);
      loadFolders().catch(() => {});
    } catch (e) { toast(e.message, 'err'); }
  }

  async function deleteFolder() {
    const name = route.name;
    if (childrenOf(name).length) { toast('Folder ini berisi subfolder. Hapus subfoldernya dulu.', 'err'); return; }
    let count = files.length;
    for (let attempt = 0; attempt < 3; attempt++) {
      const ok = confirm(T`Hapus folder "${pathLabel(name)}" beserta ${count} file di dalamnya dari komputer?\n\nFolder dipindah ke Recycle Bin / Tempat Sampah di komputer, jadi masih bisa dikembalikan dari sana.`);
      if (!ok) return;
      try {
        const r = await api('/api/folders/' + encPath(name) + '?expect=' + count, { method: 'DELETE' });
        if ($('#folderInput').value === name) setTarget('');
        if (store.get('db_target') === name) store.set('db_target', '');
        toast('Folder dipindah ke ' + (r.trash || t('Tempat Sampah')));
        location.hash = parentOf(name) ? '#/f/' + enc(parentOf(name)) : '#/folders';
        loadFolders().catch(() => {});
        return;
      } catch (e) {
        if (e.status === 409 && e.data && typeof e.data.count === 'number') {
          count = e.data.count; // isi folder berubah sejak dibuka; minta konfirmasi lagi
          toast('Isi folder berubah, cek lagi jumlah filenya', 'err');
          continue;
        }
        toast(e.message, 'err');
        return;
      }
    }
  }

  // ---------- Pratinjau ----------
  let pvList = [];
  let pvIndex = 0;

  function openPreview(f) {
    pvList = files.filter((x) => x.previewable);
    pvIndex = Math.max(0, pvList.findIndex((x) => x.name === f.name));
    showPreview();
    if (!$('#preview').open) $('#preview').showModal();
  }

  function showPreview() {
    const f = pvList[pvIndex];
    if (!f) return;
    const src = `/api/files/${enc(f.name)}?folder=${enc(curFolder())}&inline=1`;
    let node;
    if (f.kind === 'image') node = el('img', { src, alt: f.name });
    else if (f.kind === 'video') node = el('video', { src, controls: true, playsinline: true });
    else if (f.kind === 'audio') node = el('audio', { src, controls: true });
    else node = el('iframe', { src, title: f.name });
    $('#previewTitle').textContent = `${f.name}  (${pvIndex + 1}/${pvList.length})`;
    $('#pvDl').href = fileUrl(f, curFolder());
    $('#pvDl').setAttribute('download', f.name);
    $('#previewBody').replaceChildren(node);
    $('#pvPrev').disabled = pvIndex === 0;
    $('#pvNext').disabled = pvIndex >= pvList.length - 1;
  }

  function stepPreview(d) {
    const n = pvIndex + d;
    if (n < 0 || n >= pvList.length) return;
    pvIndex = n;
    showPreview();
  }

  $('#pvPrev').addEventListener('click', () => stepPreview(-1));
  $('#pvNext').addEventListener('click', () => stepPreview(1));
  $('#previewClose').addEventListener('click', () => $('#preview').close());
  $('#preview').addEventListener('click', (e) => { if (e.target.id === 'preview') e.target.close(); });
  $('#preview').addEventListener('close', () => $('#previewBody').replaceChildren()); // hentikan video/audio
  $('#preview').addEventListener('keydown', (e) => {
    if (e.key === 'ArrowLeft') stepPreview(-1);
    else if (e.key === 'ArrowRight') stepPreview(1);
  });
  let touchX = null;
  $('#previewBody').addEventListener('touchstart', (e) => { touchX = e.touches.length === 1 ? e.touches[0].clientX : null; }, { passive: true });
  $('#previewBody').addEventListener('touchend', (e) => {
    if (touchX == null) return;
    const dx = e.changedTouches[0].clientX - touchX;
    touchX = null;
    if (Math.abs(dx) > 60) stepPreview(dx < 0 ? 1 : -1);
  });

  // ---------- Pindahkan file ----------
  let moving = null;

  function openMove(f) {
    moving = f;
    $('#moveName').textContent = f.name;
    $('#moveInput').value = '';
    moveCombo.updateHint();
    $('#moveDlg').showModal();
    $('#moveInput').focus();
  }

  $('#moveCancel').addEventListener('click', () => $('#moveDlg').close());
  $('#moveDlg').addEventListener('click', (e) => { if (e.target.id === 'moveDlg') e.target.close(); });
  $('#moveForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const to = $('#moveInput').value.trim();
    if (!to || !moving) { toast('Isi nama folder tujuan', 'err'); return; }
    if (cleanFolder(to).toLowerCase() === curFolder().toLowerCase()) { toast('File sudah ada di folder itu', 'err'); return; }
    try {
      const d = await api('/api/files/move', {
        method: 'POST', headers: JSON_HEADERS,
        body: JSON.stringify({ folder: curFolder(), name: moving.name, to }),
      });
      $('#moveDlg').close();
      toast('Dipindahkan ke ' + (d.folder || to));
      await Promise.all([loadFiles(), loadFolders()]);
    } catch (err) { toast(err.message, 'err'); }
  });

  // ---------- Unggah ----------
  const queue = [];
  let uploading = false;
  // Ringkasan kiriman yang sedang berjalan ("Mengirim 3 dari 8 ke ...")
  const batch = { total: 0, done: 0, folder: '' };

  function targetFolder() {
    const raw = $('#folderInput').value;
    if (!raw.trim()) return null;
    if (isRootLabel(raw)) return '';
    return cleanFolder(raw) || null;
  }

  // Mengembalikan false bila nama folder belum diisi.
  let pendingRoot = null;
  $('#rootFill').addEventListener('click', () => { pendingRoot = null; $('#rootDlg').close(); $('#folderInput').focus(); });
  $('#rootGo').addEventListener('click', () => {
    const arr = pendingRoot;
    pendingRoot = null;
    $('#rootDlg').close();
    if (arr) enqueue(arr, '');
  });

  // folderOverride: '' = tanpa folder (langsung di folder shared).
  function enqueue(list, folderOverride) {
    const arr = Array.from(list);
    if (!arr.length) return false;
    const toPhone = isOnPc && tgt.t === 'phone';
    const folder = toPhone ? '' : folderOverride === undefined ? targetFolder() : folderOverride;
    if (folder === null) {
      pendingRoot = arr;
      $('#rootDlg').showModal();
      return false;
    }
    const where = toPhone ? tgt.name : (isOnPc && tgt.t === 'peer' ? tgt.name + ' › ' : '') + pathLabel(folder);
    for (const file of arr) {
      // Folder tujuan selalu terlihat di baris, juga saat mengirim atau gagal
      const dest = el('span', { class: 'up-dest', title: t('Folder tujuan: ') + where });
      dest.innerHTML = '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>';
      dest.append(document.createTextNode(where));
      const row = el('li', { class: 'up' },
        el('div', { class: 'up-name', text: file.name, title: file.name }),
        dest,
        el('div', { class: 'up-state', text: t('Menunggu giliran') }),
        el('div', { class: 'bar' }, el('i')));
      $('#uploads').prepend(row);
      $('#upCard').hidden = false;
      if (file.size > maxMB * 1024 * 1024) {
        fail(row, T`Terlalu besar (maks ${maxMB} MB)`);
        continue;
      }
      queue.push({ file, row, folder, shrink: shrinkOn(), tgt: isOnPc ? { ...tgt } : { t: 'self' } });
      batch.total++;
    }
    syncUpCard();
    runQueue();
    return true;
  }

  // ---------- Kecilkan foto > batas (default 512 KB) ----------
  const SHRINKABLE = /^image\/(jpeg|png|webp)$/;

  async function shrinkImage(file, maxBytes) {
    let bmp;
    try { bmp = await createImageBitmap(file, { imageOrientation: 'from-image' }); }
    catch { return file; } // format tidak bisa dibaca browser: kirim apa adanya
    const encode = (w, h, q) => new Promise((res) => {
      const c = document.createElement('canvas');
      c.width = w; c.height = h;
      const g = c.getContext('2d');
      g.fillStyle = '#fff'; g.fillRect(0, 0, w, h); // PNG transparan -> latar putih
      g.drawImage(bmp, 0, 0, w, h);
      c.toBlob((b) => res(b), 'image/jpeg', q);
    });
    let scale = Math.min(1, 2048 / Math.max(bmp.width, bmp.height));
    let best = null;
    for (let round = 0; round < 12; round++) {
      const w = Math.max(1, Math.round(bmp.width * scale));
      const h = Math.max(1, Math.round(bmp.height * scale));
      for (const q of [0.85, 0.75, 0.65]) {
        const b = await encode(w, h, q);
        if (!b) continue;
        best = b;
        if (b.size <= maxBytes) { round = 99; break; }
      }
      if (round === 99) break;
      if (Math.max(w, h) <= 640) break;
      scale *= 0.85;
    }
    bmp.close && bmp.close();
    if (!best || best.size >= file.size) return file;
    const name = /\.jpe?g$/i.test(file.name) ? file.name : file.name.replace(/\.[^.]+$/, '') + '.jpg';
    return new File([best], name, { type: 'image/jpeg', lastModified: file.lastModified || Date.now() });
  }

  function fail(row, msg, retry) {
    row.classList.add('err');
    const close = () => { row.remove(); syncUpCard(); };
    if (!retry) {
      $('.up-state', row).textContent = msg + t(' (ketuk untuk menutup)');
      row.addEventListener('click', close, { once: true });
      return;
    }
    $('.up-state', row).textContent = msg;
    const actions = el('div', { class: 'up-actions' },
      el('button', {
        type: 'button', class: 'btn small primary', text: t('Coba lagi'),
        onclick: (e) => {
          e.stopPropagation();
          actions.remove();
          row.classList.remove('err');
          $('.bar i', row).style.width = '0%';
          $('.up-state', row).textContent = t('Menunggu giliran...');
          retry();
        },
      }),
      el('button', { type: 'button', class: 'btn ghost small', text: t('Tutup'), onclick: (e) => { e.stopPropagation(); close(); } }));
    row.append(actions);
  }

  async function runQueue() {
    if (uploading || !loggedIn) return;
    uploading = true;
    $('#upNote').hidden = false;
    while (queue.length) {
      const job = queue.shift();
      batch.folder = job.folder;
      renderSum();
      const r = await uploadOne(job);
      if (r === 'ok') batch.ok = (batch.ok || 0) + 1;
      if (r === 'ok' || r === 'fail') { batch.done++; renderSum(); }
      if (r === 'auth') {
        // Sesi habis: simpan sisa antrean, minta login, lalu lanjut sendiri setelah masuk.
        queue.unshift(job);
        for (const j of queue) $('.up-state', j.row).textContent = t('Menunggu login ulang, lalu lanjut sendiri');
        uploading = false;
        $('#upNote').hidden = true;
        showLogin();
        $('#loginError').textContent = t('Sesi berakhir. Masuk lagi, pengiriman yang tertunda lanjut sendiri.');
        return;
      }
      if (r && r.retry) fail(job.row, r.retry, () => { queue.push(job); runQueue(); });
    }
    uploading = false;
    $('#upNote').hidden = true;
    renderSum();
    // 4.3.8 (papan 89): berhasil = toast pendek satu pola, sama dengan HP
    if (batch.ok) { toast('✓ ' + T`${batch.ok} file terkirim`, 'ok'); batch.ok = 0; }
    if (!queue.length) { batch.total = batch.done = 0; }
    if (loggedIn) refresh();
  }

  function renderSum() {
    const busy = uploading || queue.length;
    const n = Math.min(batch.total, batch.done + (busy ? 1 : 0));
    $('#upSum').textContent = busy && batch.total ? T`Mengirim ${n} dari ${batch.total}` : (batch.total ? T`${batch.done} file selesai` : t('Pengiriman'));
    $('#upCount').textContent = !batch.total ? '' : isOnPc && tgt.t === 'phone' ? 'ke ' + tgt.name
      : 'ke ' + (isOnPc && tgt.t === 'peer' ? tgt.name + ' › ' : '') + pathLabel(batch.folder || '');
    $('#upSumBar').style.width = batch.total ? Math.round((batch.done / batch.total) * 100) + '%' : '0%';
    $('.sum-bar').hidden = !batch.total || batch.total < 2;
  }

  // Peringatan bila halaman ditutup saat masih mengirim.
  window.addEventListener('beforeunload', (e) => {
    if (uploading || queue.length) { e.preventDefault(); e.returnValue = ''; }
  });

  function fmtSpeed(bps) {
    return bps >= 1048576 ? (bps / 1048576).toFixed(1).replace('.', ',') + ' MB/s' : Math.round(bps / 1024) + ' KB/s';
  }
  function fmtDur(sec) {
    sec = Math.max(0, Math.round(sec));
    return sec < 60 ? sec + ' dtk' : Math.floor(sec / 60) + ' mnt ' + (sec % 60) + ' dtk';
  }

  async function uploadOne(job) {
    let { file } = job;
    const { row } = job;
    if (photoMaxKB > 0 && job.shrink && SHRINKABLE.test(file.type) && file.size > photoMaxKB * 1024) {
      $('.up-state', row).textContent = T`Mengecilkan foto (${fmtSize(file.size)}) agar di bawah ${photoMaxKB} KB...`;
      try {
        const small = await shrinkImage(file, photoMaxKB * 1024);
        if (small !== file) { file = small; $('.up-name', row).textContent = small.name; }
      } catch { /* kirim asli */ }
      job.file = file; // kalau perlu dikirim ulang, tidak dikecilkan dua kali
      job.shrink = false;
    }
    return sendFile(file, row, job.folder, job.tgt);
  }

  function sendFile(file, row, folder, to = { t: 'self' }) {
    return new Promise((resolve) => {
      const state = $('.up-state', row);
      const bar = $('.bar i', row);
      const xhr = new XMLHttpRequest();
      // Jalur cepat: isi file dikirim mentah (tanpa multipart), langsung ditulis ke disk oleh server.
      let q = '/api/files/upload-raw?folder=' + enc(folder) + '&name=' + enc(file.name);
      if (to.t === 'peer') q = '/api/peers/send?id=' + enc(to.id) + '&folder=' + enc(folder) + '&name=' + enc(file.name);
      if (to.t === 'phone') q = '/api/outbox/upload?dev=' + enc(to.key) + '&name=' + enc(file.name);
      if (file.lastModified && to.t !== 'phone') q += '&last_modified=' + file.lastModified;
      xhr.open('POST', q);
      xhr.setRequestHeader('Content-Type', 'application/octet-stream');
      const t0 = performance.now();
      let tSent = 0, lastT = 0, lastB = 0, speed = 0;
      xhr.upload.onload = () => { tSent = performance.now(); state.textContent = to.t === 'peer' ? T`Mengirim ke ${to.name}...` : t('Terkirim, menunggu komputer menyimpan...'); };
      xhr.upload.onprogress = (e) => {
        if (!e.lengthComputable || tSent) return;
        const pct = Math.round((e.loaded / e.total) * 100);
        bar.style.width = pct + '%';
        const nowT = performance.now();
        if (lastT && nowT - lastT >= 500) {
          const inst = ((e.loaded - lastB) * 1000) / (nowT - lastT);
          speed = speed ? speed * 0.6 + inst * 0.4 : inst;
          lastT = nowT; lastB = e.loaded;
        } else if (!lastT) { lastT = nowT; lastB = e.loaded; }
        const eta = speed > 1024 ? T` · sisa ${fmtDur((e.total - e.loaded) / speed)}` : '';
        state.textContent = `${pct}% · ${fmtSize(e.loaded)} / ${fmtSize(e.total)}` + (speed ? ` · ${fmtSpeed(speed)}` : '') + eta;
      };
      xhr.onload = () => {
        let result = 'ok';
        if (xhr.status >= 200 && xhr.status < 300) {
          let d = {};
          try { d = JSON.parse(xhr.responseText); } catch { /* abaikan */ }
          const real = d.folder || folder;
          if (d.errors && d.errors.length && !(d.saved && d.saved.length)) {
            fail(row, String(d.errors[0]));
            result = 'fail';
          } else {
            row.classList.add('done');
            const now = performance.now();
            const sec = (ms) => (ms / 1000).toFixed(1) + ' dtk';
            const dupe = d.saved && d.saved[0] && d.saved[0].duplicate;
            if (to.t === 'phone') state.textContent = T`Menunggu diambil ${to.name} · ${fmtSize(file.size)}`;
            else if (dupe) state.textContent = T`Sudah ada di ${real || ROOT_LABEL} (${d.saved[0].name}), tidak disimpan ulang`;
            else state.textContent = T`Selesai · ${fmtSize(file.size)} · ${sec(now - t0)}` + (tSent && tSent - t0 > 300 ? ' · ' + fmtSpeed(file.size * 1000 / (tSent - t0)) : '');
            setTimeout(() => { row.remove(); syncUpCard(); }, 15000);
            if (to.t === 'peer') state.textContent = d.queued ? T`Masuk antrean ke ${to.name}: ${d.note || 'dikirim otomatis saat terjangkau'}` : T`Terkirim ke ${to.name} · ` + state.textContent;
            if (to.t === 'phone') loadSent().catch(() => {});
            if (real && to.t === 'self') { store.set('db_target', real); rememberTarget(real); }
            if (real && $('#folderInput').value.trim() && cleanFolder($('#folderInput').value).toLowerCase() === folder.toLowerCase()) {
              $('#folderInput').value = real; // pakai nama final dari server
            }
          }
          if (loggedIn) loadFolders().then(() => { sendCombo.updateHint(); }).catch(() => {});
          if (loggedIn && inFolder()) loadFiles().catch(() => {});
        } else if (xhr.status === 401) {
          result = 'auth';
        } else {
          let msg = t('Gagal (') + xhr.status + ')';
          try { const dt = JSON.parse(xhr.responseText).detail; if (typeof dt === 'string') msg = t(dt); } catch { /* abaikan */ }
          if (xhr.status >= 500) result = { retry: msg };
          else { fail(row, msg); result = 'fail'; }
        }
        resolve(result);
      };
      xhr.onerror = () => resolve({ retry: t('Gagal terhubung (koneksi putus?)') });
      xhr.send(file);
    });
  }

  // Jendela DropBridge di laptop: pakai pemilih file milik jendela (pemilih bawaan WebView2 kadang terbuka
  // diperkecil di pojok layar). null = tidak tersedia, pakai <input type=file> biasa.
  async function nativePick() {
    const api = window.pywebview && window.pywebview.api;
    if (!api || !api.pick_files) return null;
    let items;
    try { items = await api.pick_files(); } catch { return null; }
    if (items === null || items === undefined) return null;
    const files = [];
    for (const it of items) {
      try {
        const r = await fetch('/api/localpick/' + encodeURIComponent(it.token));
        if (!r.ok) throw new Error();
        files.push(new File([await r.blob()], it.name, { lastModified: it.mtime }));
      } catch { toast('Gagal membaca ' + it.name, 'err'); }
    }
    return files;
  }
  async function pickInto(input, done) {
    if (input.id === 'picker' || input.id === 'picker2') {
      const files = await nativePick();
      if (files !== null) { if (files.length) done(files); return; }
    }
    input.click();
  }
  function pickWith(input) {
    if (targetFolder() === null) {
      toast('Isi nama folder tujuan dulu', 'err');
      $('#folderInput').focus();
      return;
    }
    pickInto(input, (files) => enqueue(files));
  }
  $('#pick').addEventListener('click', () => pickWith($('#picker')));
  $('#pick2').addEventListener('click', () => pickWith($('#picker')));
  // Foto langsung: kamera HP terbuka lewat browser, hasilnya langsung dikirim.
  $('#snap').addEventListener('click', () => pickWith($('#camera')));
  $('#picker').addEventListener('change', (e) => { enqueue(e.target.files); e.target.value = ''; });
  $('#camera').addEventListener('change', (e) => {
    const f = e.target.files && e.target.files[0];
    e.target.value = '';
    if (!f) return;
    const ext = (f.type.split('/')[1] || 'jpg').replace('jpeg', 'jpg');
    enqueue([/^image\.(jpe?g|png)$/i.test(f.name) || !f.name ? new File([f], `foto-${stamp()}.${ext}`, { type: f.type, lastModified: f.lastModified }) : f]);
  });
  $('#folderInput').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && $('#suggest').hidden) { e.preventDefault(); $('#pick').click(); }
  });

  // Seret dan lepas ke seluruh halaman; tujuannya folder yang tertulis di kotak
  let dragDepth = 0;
  const hasFiles = (e) => e.dataTransfer && Array.from(e.dataTransfer.types || []).includes('Files');
  window.addEventListener('dragenter', (e) => { if (!hasFiles(e)) return; e.preventDefault(); dragDepth++; $('#overlay').hidden = !loggedIn || route.type === 'kirim'; });
  window.addEventListener('dragover', (e) => { if (hasFiles(e)) e.preventDefault(); });
  window.addEventListener('dragleave', (e) => {
    if (!hasFiles(e)) return;
    dragDepth = Math.max(0, dragDepth - 1);
    if (!dragDepth) $('#overlay').hidden = true;
  });
  window.addEventListener('drop', (e) => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    dragDepth = 0;
    $('#overlay').hidden = true;
    if (!loggedIn) return;
    if (route.type === 'kirim') { stage(e.dataTransfer.files); return; }
    if (lapMode() && (route.type === 'home' || inFolder())) { // tab File: simpan ke folder laptop ini sendiri
      if (tgt.t !== 'self') setTgt({ t: 'self' });
      enqueue(e.dataTransfer.files, route.type === 'folder' ? route.name : route.type === 'root' ? '' : undefined);
      return;
    }
    if (route.type === 'recv') { toast('Untuk mengirim, buka tab Kirim. Untuk menyimpan di komputer ini, buka tab File.'); return; }
    enqueue(e.dataTransfer.files);
  });

  // Tempel gambar/file dari clipboard (Ctrl+V)
  window.addEventListener('paste', (e) => {
    if (!loggedIn) return;
    const pasted = Array.from((e.clipboardData && e.clipboardData.files) || []);
    if (!pasted.length) return;
    e.preventDefault();
    (route.type === 'kirim' ? stage : enqueue)(pasted.map((f) => {
      if (f.name && f.name !== 'image.png') return f;
      const ext = (f.type.split('/')[1] || 'bin').replace('jpeg', 'jpg');
      return new File([f], `tempel-${stamp()}.${ext}`, { type: f.type });
    }));
  });

  // ---------- Teks (lembar dari ikon Teks) ----------
  // Semua teks tersimpan di laptop. HP berakses Penuh dan laptop melihat daftarnya; HP "Hanya kirim" hanya bisa mengirim.
  async function loadClips() {
    const d = await api('/api/clips');
    const sig = JSON.stringify(d.clips) + Math.floor(Date.now() / 60000);
    clips = d.clips;
    if (sig !== clipsSig) { clipsSig = sig; renderClips(); }
  }

  const IC_COPY = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"/></svg>';
  const IC_SEL = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M5 6h14M5 12h14M5 18h9"/></svg>';
  const IC_LAP = '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="4" y="5" width="16" height="11" rx="1.5"/><path d="M2 19h20"/></svg>';
  const IC_HP = '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="7" y="3" width="10" height="18" rx="2"/><path d="M11 18h2"/></svg>';

  async function copyClip(c) {
    toast((await copyText(c.text)) ? t('Disalin. Tempel di aplikasi lain.') : t('Gagal menyalin, tahan lalu pilih teksnya'), '');
  }

  function renderClips() {
    const list = $('#clipList');
    list.replaceChildren();
    $('#clipCount').textContent = t('SEMUA TEKS · ') + clips.length;
    if (!clips.length) {
      list.append(el('li', { class: 'empty', text: t('Belum ada teks. Tulis di atas, lalu salin di perangkat lain.') }));
      return;
    }
    for (const c of clips) {
      const fromPc = c.source === 'pc';
      const who = c.from || (fromPc ? 'Laptop' : c.source === 'hp' ? t('HP') : t('Perangkat'));
      const body = el('div', { class: 'clip-text' }, linkify(c.text));
      const item = el('li', { class: 'clip' },
        el('div', { class: 'clip-main' },
          body,
          el('span', { class: 'clip-from ' + (fromPc ? 'pc' : 'hp') }, svg(fromPc ? IC_LAP : IC_HP), el('span', { text: who }), el('span', { class: 'muted', text: '· ' + fmtTime(c.ts) }))),
        el('div', { class: 'clip-acts' },
          el('button', { type: 'button', class: 'btn soft small', onclick: () => copyClip(c) }, svg(IC_COPY), t('Salin')),
          el('button', {
            type: 'button', class: 'dots', 'aria-label': t('Pilihan teks'), 'aria-haspopup': 'menu', 'aria-expanded': 'false',
            onclick: (e) => openMenu(e.currentTarget, [
              { label: t('Salin'), icon: IC_COPY, onclick: () => copyClip(c) },
              { label: t('Pilih sebagian'), icon: IC_SEL, onclick: () => selectPart(item, body) },
              { label: t('Hapus'), icon: IC.trash, danger: true, onclick: () => removeClip(c) },
            ]),
          }, svg(IC.dots))));
      list.append(item);
    }
  }

  // Tampilkan teks lengkap lalu pilih semuanya; pengguna bisa mempersempit pilihan sendiri
  function selectPart(item, body) {
    item.classList.add('open');
    const r = document.createRange();
    r.selectNodeContents(body);
    const sel = window.getSelection();
    sel.removeAllRanges();
    sel.addRange(r);
  }

  async function removeClip(c) {
    try {
      await api('/api/clips/' + c.id, { method: 'DELETE' });
      await loadClips();
      toast('Teks dihapus', '', {
        label: t('Urungkan'),
        onclick: async () => {
          try { await api('/api/clips/' + c.id + '/restore', { method: 'POST' }); await loadClips(); }
          catch (e) { toast(e.message, 'err'); }
        },
      });
    } catch (e) { toast(e.message, 'err'); }
  }

  // 4.2.11: dari tab Kirim laptop, lembar Teks juga dipakai untuk mengirim teks ke perangkat yang diketuk
  // (dulu hanya kotak prompt, sehingga riwayat Teks dari HP tidak bisa dilihat di laptop).
  let textStage = false;
  function openText(toDevice = false) {
    textStage = toDevice === true;
    const full = myRole === 'full';
    $('#clipHead').hidden = !full;
    $('#clipList').hidden = !full;
    $('#clipLocked').hidden = full;
    $('#clipSendLabel').textContent = textStage ? t('Pilih tujuan') : isOnPc ? t('Kirim') : t('Kirim ke komputer');
    $('#clipPaste').hidden = !(navigator.clipboard && navigator.clipboard.readText && window.isSecureContext);
    $('#textDlg').showModal();
    if (full) loadClips().catch(() => {});
    if (deviceKind === 'pc') $('#clipText').focus();
  }
  $('#textClose').addEventListener('click', () => $('#textDlg').close());
  $('#textDlg').addEventListener('click', (e) => { if (e.target.id === 'textDlg') e.target.close(); });
  $('#clipPaste').addEventListener('click', async () => {
    try { const t = await navigator.clipboard.readText(); if (t) $('#clipText').value = t; } catch { toast(t('Tidak bisa membaca papan klip'), 'err'); }
  });

  $('#clipForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const ta = $('#clipText');
    const text = ta.value.trim();
    if (!text) { ta.focus(); return; }
    if (textStage) {
      stage([new File([text], `teks-${stamp()}.txt`, { type: 'text/plain' })]);
      ta.value = '';
      $('#textDlg').close();
      toast('Ketuk perangkat tujuan');
      return;
    }
    try {
      await api('/api/clips', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ text, source: deviceKind }) });
      ta.value = '';
      toast(isOnPc ? t('Teks tersimpan, bisa disalin dari HP') : t('Teks terkirim ke komputer'));
      if (myRole === 'full') await loadClips();
    } catch (err) { toast(err.message, 'err'); }
  });
  $('#clipText').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); $('#clipSend').click(); }
  });

  function syncUpCard() {
    const has = !!$('#uploads').children.length;
    $('#upCard').hidden = !has;
    if (!has && !uploading && !queue.length) { batch.total = batch.done = 0; }
    renderSum();
  }

  // ---------- Folder baru (ikon folder+) ----------
  let newParent = '';
  let newDone = null;
  // after(path): dipanggil setelah folder dibuat; bawaan = buka folder baru itu
  function openNew(parent, after) {
    newParent = parent || '';
    newDone = after || ((p) => { location.hash = '#/f/' + enc(p); });
    $('#newWhere').textContent = 'di ' + (newParent ? t('File › ') + pathLabel(newParent) : t('File (tingkat atas)'));
    $('#newName').value = '';
    $('#newErr').textContent = '';
    $('#newDlg').showModal();
    $('#newName').focus();
  }
  $('#fNew').addEventListener('click', () => openNew(''));
  $('#gNew').addEventListener('click', () => openNew(curFolder()));
  $('#newCancel').addEventListener('click', () => $('#newDlg').close());
  $('#newForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const nm = cleanPart($('#newName').value);
    if (!nm) { $('#newErr').textContent = t('Isi nama folder.'); return; }
    if ($('#newName').value.includes('/') || $('#newName').value.includes('\\')) { $('#newErr').textContent = t('Nama folder tidak boleh berisi / atau \\.'); return; }
    const full = newParent ? newParent + '/' + nm : nm;
    try {
      const d = await api('/api/folders', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ name: full }) });
      $('#newDlg').close();
      toast(d.created ? t('Folder dibuat: ') + pathLabel(d.name) : t('Folder sudah ada: ') + pathLabel(d.name));
      await loadFolders().catch(() => {});
      if (newDone) newDone(d.name);
    } catch (err) { $('#newErr').textContent = err.message; }
  });

  // ---------- Panel Pilih folder (halaman Kirim) ----------
  // Tingkat atas: "Terakhir dipakai" (langsung terpilih saat diketuk), lalu "Semua folder" dengan "Tanpa folder" paling atas.
  let pickPath = '';
  function chooseTarget(p) {
    setTarget(p);
    store.set('db_target', p);
    $('#pickDlg').close();
  }
  function pickRow(f, { onclick, chev = true, sel = false, root = false, meta } = {}) {
    return el('li', {},
      el('button', { type: 'button', class: 'pick-row' + (sel ? ' sel' : ''), onclick },
        el('span', { class: 'fic' + (root ? ' root' : '') }, svg(IC.folder)),
        el('span', { class: 'meta' },
          el('span', { class: 'name' + (root ? '' : ' code'), text: root ? ROOT_LABEL : (meta === undefined ? labelOf(f.name) : pathLabel(f.name)) }),
          el('span', { class: 'sub', text: meta !== undefined ? meta : (f.subs ? T`${f.subs} folder · ` : '') + T`${f.count} file` })),
        chev ? svg(IC.chev) : ''));
  }
  function renderPick() {
    const nav = $('#pickCrumbs');
    nav.replaceChildren();
    if (pickPath) {
      nav.append(el('button', { type: 'button', class: 'link', text: t('Semua folder'), onclick: () => { pickPath = ''; renderPick(); } }));
      const parts = pickPath.split('/');
      parts.forEach((x, i) => {
        nav.append(el('span', { 'aria-hidden': 'true', text: ' › ' }));
        const p = parts.slice(0, i + 1).join('/');
        nav.append(i === parts.length - 1 ? el('b', { text: x }) : el('button', { type: 'button', class: 'link', text: x, onclick: () => { pickPath = p; renderPick(); } }));
      });
    }
    const cur = targetFolder();
    // Terakhir dipakai: hanya di tingkat atas, hanya folder yang masih ada
    const recent = pickPath ? [] : recentTargets().map((p) => findFolder(p)).filter(Boolean).slice(0, 3);
    $('#pickRecentCap').hidden = !recent.length;
    $('#pickRecent').replaceChildren(...recent.map((f) => pickRow(f, {
      onclick: () => chooseTarget(f.name), chev: false, sel: cur !== null && cur.toLowerCase() === f.name.toLowerCase(),
      meta: (f.subs ? T`${f.subs} folder · ` : '') + T`${f.count} file · ${fmtTime(f.modified)}`,
    })));
    $('#pickAllCap').hidden = !!pickPath;
    const kids = sortBy(childrenOf(pickPath), 'az');
    const rows = kids.map((f) => pickRow(f, { onclick: () => { pickPath = f.name; renderPick(); } }));
    if (!pickPath) {
      rows.unshift(pickRow({ name: '' }, {
        onclick: () => chooseTarget(ROOT_LABEL), chev: false, root: true, sel: cur === '',
        meta: t('Langsung di folder penyimpanan') + (rootInfo.count ? T` · ${rootInfo.count} file` : ''),
      }));
    }
    if (!kids.length && pickPath) rows.push(el('li', { class: 'empty', text: t('Belum ada subfolder di sini.') }));
    $('#pickList').replaceChildren(...rows);
    $('#pickUp').hidden = !pickPath;
    $('#pickOk').hidden = !pickPath;
    $('#pickOk').textContent = t('Pilih ') + (pickPath ? labelOf(pickPath) : '');
    $('#pickNew').hidden = depthOf(pickPath) >= MAX_DEPTH;
    $('.pick-foot').classList.toggle('one', !pickPath || depthOf(pickPath) >= MAX_DEPTH);
  }
  function openPick() {
    const cur = cleanFolder($('#folderInput').value || '');
    // Di dalam folder tujuan sekarang bila folder itu punya subfolder; selain itu mulai dari atas
    const f = cur && !isRootLabel($('#folderInput').value) ? findFolder(cur) : null;
    pickPath = f && childrenOf(f.name).length ? f.name : '';
    renderPick();
    $('#pickDlg').showModal();
  }
  $('#pickBtn').addEventListener('click', openPick);
  $('#pickUp').addEventListener('click', () => { pickPath = parentOf(pickPath); renderPick(); });
  $('#pickClose').addEventListener('click', () => $('#pickDlg').close());
  $('#pickDlg').addEventListener('click', (e) => { if (e.target.id === 'pickDlg') e.target.close(); });
  $('#pickOk').addEventListener('click', () => { if (pickPath) chooseTarget(pickPath); });
  $('#pickNew').addEventListener('click', () => {
    openNew(pickPath, (p) => chooseTarget(p));
  });

  // ---------- Khusus laptop/PC ini: folder penyimpanan, Explorer, Selamat datang ----------
  // Ringkas jalur panjang: "C:\Users\x\OneDrive - Kantor\DropBridge" -> "OneDrive - Kantor › DropBridge"
  function shortPath(p) {
    const parts = p.split(/[\\/]/).filter(Boolean);
    const od = parts.findIndex((x) => /^OneDrive/i.test(x));
    return (od >= 0 ? parts.slice(od) : parts.slice(-2)).join(' › ');
  }
  const isCloud = (p) => /OneDrive|Google Drive|Dropbox/i.test(p);
  const ICON_CLOUD = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M7 18h10a4 4 0 0 0 .5-7.97A6 6 0 0 0 6.1 9.5 4.25 4.25 0 0 0 7 18z"/></svg>';

  // Lokasi simpan hanya terlihat dari laptop ini: ikon "Folder penyimpanan" di Home dan baris di Pengaturan
  function renderStore() {
    $('#tStore').hidden = !storageDir;
    $('#storeNow').textContent = storageDir ? shortPath(storageDir) : '';
    $('#storeNow').title = storageDir;
  }

  async function loadStorage() {
    try {
      const d = await api('/api/storage');
      $('#welStore').textContent = shortPath(d.path);
      $('#welStore').title = d.path;
      $('#welStoreIc').replaceChildren(svg(isCloud(d.path) ? ICON_CLOUD : IC.folder));
      $('#welStoreIc').classList.toggle('cloud', isCloud(d.path));
      $('#welStoreSub').textContent = (d.imported_from ? t('Diimpor dari pengaturan lama · ') : '') + T`${d.files} file` + (isCloud(d.path) ? t(' · tersinkron ke cloud') : '');
    } catch { /* bukan dari PC ini */ }
  }

  let storeTarget = '';
  async function changeStorage() {
    toast('Pilih folder di jendela yang terbuka…');
    let r;
    try { r = await api('/api/storage/pick', { method: 'POST' }); } catch (err) { toast(err.message, 'err'); return; }
    if (!r.path) return;
    if (r.error) { toast(r.error, 'err'); return; }
    storeTarget = r.path;
    if (r.files > 0) {
      $('#storeAsk').textContent = T`Simpan kiriman baru di ${shortPath(r.path)}. Pindahkan juga ${r.files} file yang sudah ada ke sana? File yang sudah ada di tujuan tidak ditimpa.`;
      $('#storeDlg').showModal();
    } else {
      doSwitch(false);
    }
  }
  async function doSwitch(move) {
    $('#storeDlg').close();
    try {
      const rep = await api('/api/storage', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ path: storeTarget, move }) });
      let msg = t('Disimpan di ') + shortPath(rep.path);
      if (move) msg += T` · ${rep.moved} file dipindah` + (rep.same ? T`, ${rep.same} kembar dilewati` : '') + (rep.clash ? T`, ${rep.clash} dibiarkan (nama sama, isi beda)` : '');
      toast(msg);
      await loadInfo();
      loadFolders().catch(() => {});
      if (route.type === 'welcome') loadStorage();
    } catch (err) { toast(err.message, 'err'); }
  }
  for (const b of $$('.store-change')) b.addEventListener('click', changeStorage);
  $('#storeMove').addEventListener('click', () => doSwitch(true));
  $('#storeNew').addEventListener('click', () => doSwitch(false));
  $('#storeCancel').addEventListener('click', () => $('#storeDlg').close());
  window.addEventListener('db-storage-changed', async () => { await loadInfo(); loadFolders().catch(() => {}); });

  async function openExplorer(folder) {
    try { await api('/api/storage/open', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ folder }) }); }
    catch (err) { toast(err.message, 'err'); }
  }

  $('#notifyChk').addEventListener('change', async (e) => {
    try { await api('/api/settings/notify', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ on: e.target.checked }) }); }
    catch (err) { toast(err.message, 'err'); e.target.checked = !e.target.checked; }
  });

  // Setelah update: langsung ke Terima + pesan kecil sekali (4.2.1)
  var updToastShown = false;
  function showUpdatedToast(v) {
    updToastShown = true;
    api('/api/welcomed', { method: 'POST' }).catch(() => {});
    const box = el('div', { class: 'upd-toast', role: 'status' },
      el('span', { class: 'ok', text: '✓' }),
      el('span', {}, el('b', { text: t('Diperbarui ke ') + v })),
      el('a', { href: 'https://github.com/vikz33/dropbridge/releases/tag/v' + v, target: '_blank', rel: 'noopener', text: t('Yang baru') }),
      el('button', { type: 'button', 'aria-label': t('Tutup'), text: '✕', onclick: () => box.remove() }));
    document.body.append(box);
    setTimeout(() => box.remove(), 9000);
  }
  $('#welQrBtn').addEventListener('click', (e) => {
    const box = $('#welQr');
    box.hidden = !box.hidden;
    e.currentTarget.setAttribute('aria-expanded', String(!box.hidden));
    e.currentTarget.textContent = box.hidden ? t('Tampilkan QR') : t('Sembunyikan QR');
  });

  $('#welDone').addEventListener('click', async () => {
    try { await api('/api/welcomed', { method: 'POST' }); } catch { /* tetap lanjut */ }
    welcomeDue = false;
    location.hash = '#/';
  });

  // ---------- Aplikasi Android: QR unduh dari PC ini (atau tombol langsung di HP Android) ----------
  const mm = (v) => (v || '0.0').split('.').slice(0, 2).map(Number);
  const appOld = (v) => {
    if (!v || !android.version) return false;
    const [a1, a2] = mm(v); const [b1, b2] = mm(android.version);
    return a1 < b1 || (a1 === b1 && a2 < b2);
  };
  function renderApk() {
    const isAndroidPhone = /Android/i.test(navigator.userAgent) && !isOnPc;
    $('#apkCard').hidden = !android.available || (!isOnPc && !isAndroidPhone);
    $('#tabApk').hidden = $('#apkCard').hidden;
    setAddTab(addTab);
    $('#apkTag').textContent = android.version || '';
    for (const box of $$('[data-apk]')) {
      box.replaceChildren();
      if (!android.available) {
        box.append(el('p', { class: 'muted small', text: t('APK belum ada di komputer ini. Bangun dengan build_apk.bat, atau pakai DropBridge lewat browser HP.') }));
        continue;
      }
      const name = `DropBridge-${android.version}.apk`;
      const dl = el('a', { class: 'btn primary', href: '/api/app/android', download: name }, svg(IC.down), el('span', { text: isOnPc ? t('Unduh ') + name : t('Pasang aplikasi Android ') + android.version }));
      if (isOnPc && urls.length) {
        const img = el('img', { class: 'addr-qr', width: 168, height: 168, alt: t('Kode QR untuk mengunduh aplikasi Android'), src: '/api/qr?apk=1&i=' + qrIdx + '&t=' + Date.now() });
        box.append(el('div', { class: 'addr-wrap' },
          el('div', { class: 'addr-qrbox' }, img, el('div', { class: 'addr-qrcap', text: t('Scan dengan kamera HP untuk mengunduh APK dari komputer ini, tanpa Play Store.') })),
          el('div', { class: 'addr-side' },
            el('b', { text: T`DropBridge ${android.version} untuk Android` }),
            el('p', { class: 'muted small', text: t('Versinya selalu cocok dengan DropBridge di komputer ini. Di HP, izinkan "Instal aplikasi tak dikenal" untuk browser, sekali saja.') }),
            dl)));
      } else {
        box.append(el('p', { class: 'muted small', text: t('Untuk Foto langsung, antrean saat komputer tak terjangkau, dan kirim di latar belakang.') }), dl);
      }
    }
  }

  // ---------- Tampilan terang / gelap ----------
  function applyTheme(t) {
    if (t === 'light' || t === 'dark') document.documentElement.dataset.theme = t;
    else delete document.documentElement.dataset.theme;
    for (const b of $$('[data-theme-set]')) b.setAttribute('aria-pressed', b.dataset.themeSet === (t || 'system') ? 'true' : 'false');
    const dark = t === 'dark' || (t !== 'light' && window.matchMedia('(prefers-color-scheme: dark)').matches);
    const meta = $('meta[name="theme-color"]');
    if (meta) meta.content = dark ? '#0a1a18' : '#0f766e';
  }
  for (const b of $$('[data-theme-set]')) {
    b.addEventListener('click', () => { store.set('db_theme', b.dataset.themeSet); applyTheme(b.dataset.themeSet); });
  }
  window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => applyTheme(store.get('db_theme')));
  applyTheme(store.get('db_theme'));

  // 4.2.14 (papan 57–59): letak tab di layar lebar: dock melayang di tengah bawah (bawaan) atau di kanan atas
  function applyNav(n) {
    n = n === 'top' ? 'top' : 'dock';
    document.documentElement.dataset.nav = n;
    for (const b of $$('[data-nav-set]')) b.setAttribute('aria-pressed', b.dataset.navSet === n ? 'true' : 'false');
  }
  for (const b of $$('[data-nav-set]')) {
    b.addEventListener('click', () => { store.set('db_nav', b.dataset.navSet); applyNav(b.dataset.navSet); });
  }
  applyNav(store.get('db_nav'));

  // 4.2.14: bahasa tampilan (Ikuti sistem / Indonesia / English). Ganti = muat ulang halaman.
  // Di laptop sendiri ikut disimpan di server, supaya menu tray dan notifikasi memakai bahasa yang sama.
  for (const b of $$('[data-lang-set]')) {
    b.setAttribute('aria-pressed', b.dataset.langSet === (window.DB_LANG_PREF || 'system') ? 'true' : 'false');
    b.addEventListener('click', async () => {
      if (b.dataset.langSet === (window.DB_LANG_PREF || 'system')) return;
      store.set('db_lang', b.dataset.langSet);
      if (myLocal) { try { await api('/api/settings/lang', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ lang: b.dataset.langSet }) }); } catch (e) { /* abaikan */ } }
      location.reload();
    });
  }

  // ---------- Pengaturan (ikon di kanan atas) ----------
  // Urutan sama di semua tempat: Perangkat ini, Laptop ini + Bagikan (hanya di laptop), Tentang, Keluar (tidak di laptop).
  function renderSettings() {
    const onPc = isOnPc;
    $('#setSub').textContent = onPc ? (pcInfo.name || t('Komputer ini')) : (myName || (deviceKind === 'hp' ? t('HP ini') : t('Perangkat ini')));
    $('#nameLabel').textContent = onPc ? t('Nama komputer') : t('Nama perangkat');
    $('#nameSub').textContent = onPc ? t('Terlihat di HP saat memilih tujuan') : t('Terlihat di komputer saat minta izin');
    $('#renameBtn').hidden = onPc; // nama laptop = nama komputer; diubah dari pengaturan sistem
    $('#myName').textContent = myName || t('Belum diberi nama');
    $('#themeSys').textContent = deviceKind === 'hp' ? t('Ikuti HP') : t('Ikuti sistem');
    $('#langSys').textContent = deviceKind === 'hp' ? t('Ikuti HP') : t('Ikuti sistem');
    $('#pcSet').hidden = !myLocal;
    $('#verName').textContent = onPc ? 'DropBridge komputer' : t('Komputer · ') + (pcInfo.name || pcLabel());
    const addr = pcInfo.url ? pcInfo.url.replace(/^https?:\/\//, '') : '';
    $('#verSub').textContent = [pcInfo.os, addr].filter(Boolean).join(' · ');
    $('#verNum').textContent = pcInfo.version;
    $('#dataRow').hidden = !myLocal;
    $('#diagRow').hidden = !myLocal;
    $('#guideRow').hidden = !myLocal;
    // 4.2.12: Bagikan › Aplikasi Android (QR yang sudah ada di Perangkat › Pasang aplikasi)
    $('#shareSet').hidden = !(myLocal && onPc && android.available);
    $('#shareApkSub').textContent = T`DropBridge ${android.version || ''} · QR untuk dipasang di HP teman, tanpa internet`;
    renderUpdate();
    if (myLocal) loadUpdate(false);
    $('#logout').hidden = onPc;
    $('#logout').textContent = t('Keluar dari ') + (pcInfo.name || t('komputer'));
  }
  $('#setBtn').addEventListener('click', () => { renderSettings(); $('#setDlg').showModal(); if (myLocal && !updBusy()) loadUpdate('quiet'); });
  $('#setClose').addEventListener('click', () => $('#setDlg').close());
  $('#shareApk').addEventListener('click', () => {
    $('#setDlg').close();
    const show = () => { setAddTab('apk'); $('#apkCard').scrollIntoView({ behavior: 'smooth', block: 'center' }); };
    if (location.hash === '#/perangkat') show();
    else { location.hash = '#/perangkat'; setTimeout(show, 150); }
  });
  $('#setDlg').addEventListener('click', (e) => { if (e.target.id === 'setDlg') e.target.close(); });
  $('#diagBtn').addEventListener('click', async () => { // 4.2.6
    try { const d = await api('/api/diag'); if (await copyText(d.text)) toast('Info masalah tersalin. Tempel di WhatsApp atau email.'); else toast('Gagal menyalin', 'err'); }
    catch (err) { toast(err.message, 'err'); }
  });
  $('#dataBtn').addEventListener('click', async () => {
    try { await api('/api/storage/open-data', { method: 'POST' }); toast('Folder data dibuka di komputer'); }
    catch (err) { toast(err.message, 'err'); }
  });

  // ---------- Pembaruan dari GitHub (hanya di laptop ini) ----------
  const updBusy = () => !!upd && ['downloading', 'verifying', 'waiting', 'installing'].includes(upd.state);
  const mb = (b) => (b / 1048576).toFixed(1).replace('.', ',');
  async function loadUpdate(check) {
    if (!myLocal) return;
    try {
      const quiet = check === 'quiet';
      upd = await api(check ? '/api/update/check' + (quiet ? '?quiet=1' : '') : '/api/update', check ? { method: 'POST' } : {});
    } catch (err) { if (check === true) toast(err.message, 'err'); return; }
    renderUpdate();
    clearTimeout(updTimer);
    if (updBusy()) updTimer = setTimeout(() => loadUpdate(false), 1000);
  }
  function renderBanner() {
    const b = $('#updBanner');
    const busy = updBusy();
    const avail = !!upd && myLocal && ((upd.state === 'available' && upd.newer) || busy);
    const show = avail && (busy || updLater !== upd.latest);
    b.hidden = !show;
    $('#setBtn').classList.toggle('has-dot', avail);
    if (!show) return;
    const wait = upd.state === 'waiting';
    b.classList.toggle('wait', wait);
    $('#ubTitle').textContent = wait ? t('Menunggu kiriman selesai') : busy ? t('Memperbarui ke ') + upd.latest + '…' : 'DropBridge ' + upd.latest + ' tersedia';
    $('#ubSub').textContent = wait ? t('Pembaruan ') + upd.latest + t(' mulai sendiri setelahnya, supaya kiriman tidak terputus.')
      : busy ? t('Lihat kemajuannya di Pengaturan › Tentang.')
      : [(upd.notes || []).slice(0, 2).join(' · '), upd.size ? mb(upd.size) + t(' MB dari GitHub') : ''].filter(Boolean).join(' · ');
    $('#ubLater').hidden = busy;
    $('#ubGo').textContent = wait ? t('Batalkan') : busy ? t('Lihat') : t('Perbarui sekarang');
    $('#ubGo').classList.toggle('primary', !busy);
  }
  function renderUpdate() {
    renderBanner();
    const row = $('#updRow'), card = $('#updCard');
    row.hidden = !myLocal;
    if (!myLocal || !upd) { card.hidden = true; return; }
    const busy = updBusy();
    const avail = upd.state === 'available' || busy;
    const hm = (t) => new Date(t * 1000).toLocaleTimeString((window.DB_LANG === 'en' ? 'en-GB' : 'id-ID'), { hour: '2-digit', minute: '2-digit' });
    $('#updSub').textContent = busy ? t('Sedang memperbarui…')
      : upd.check_error ? upd.check_error
      : avail ? t('Versi ') + upd.latest + ' tersedia'
      : upd.checked_at ? t('Sudah versi terbaru · dicek ') + hm(upd.checked_at) : t('Belum dicek');
    $('#updCheck').disabled = busy || upd.state === 'checking';
    const later = updLater === upd.latest && !busy && !upd.error;
    card.hidden = !avail || later;
    if (card.hidden) return;
    const canGo = upd.ready && upd.can_install;
    const note = upd.error ? upd.error : (!upd.ready ? upd.missing : (!upd.can_install ? upd.blocked : ''));
    card.classList.toggle('err', !!upd.error);
    card.classList.toggle('warn', !upd.error && !!note);
    $('#updTitle').textContent = t('Versi ') + upd.latest + ' tersedia';
    $('#updMeta').textContent = [upd.size ? '±' + mb(upd.size) + ' MB' : '', t('dari GitHub')].filter(Boolean).join(' · ');
    const ul = $('#updNotes');
    ul.replaceChildren(...(upd.notes || []).map((t) => el('li', { text: t })));
    let msg = note;
    if (upd.state === 'downloading') msg = t('Mengunduh ') + mb(upd.done) + (upd.total ? t(' dari ') + mb(upd.total) : '') + ' MB';
    else if (upd.state === 'verifying') msg = t('Memeriksa keutuhan file (SHA-256)…');
    else if (upd.state === 'waiting') msg = t('Menunggu kiriman yang sedang berjalan selesai. Pembaruan mulai sendiri setelahnya.');
    else if (upd.state === 'installing') msg = upd.platform === 'linux'
      ? t('Memasang… masukkan kata sandi komputer bila diminta. DropBridge akan tertutup lalu terbuka lagi.')
      : t('Memasang… izinkan administrator bila diminta. DropBridge akan tertutup lalu terbuka lagi.');
    $('#updMsg').textContent = msg;
    $('#updMsg').hidden = !msg;
    $('#updBar').hidden = !(upd.state === 'downloading' || upd.state === 'verifying');
    $('#updBar i').style.width = (upd.state === 'verifying' ? 100 : upd.total ? Math.min(100, Math.round((upd.done / upd.total) * 100)) : 0) + '%';
    $('#updGo').hidden = !canGo || upd.state === 'installing';
    $('#updGo').disabled = busy;
    $('#updGo').textContent = upd.error ? t('Coba lagi') : t('Perbarui sekarang');
    $('#updCancel').hidden = !['downloading', 'waiting'].includes(upd.state);
    $('#updLater').hidden = busy;
    $('#updPage').hidden = canGo && !upd.error;
    if ((upd.page || '').startsWith('https://github.com/')) $('#updPage').href = upd.page;
    $('#updFoot').hidden = !canGo;
  }
  $('#updCheck').addEventListener('click', () => loadUpdate(true));
  const updSkip = () => { if (upd) { updLater = upd.latest; store.set('db_updLater', updLater); } renderUpdate(); };
  $('#updLater').addEventListener('click', updSkip);
  $('#ubLater').addEventListener('click', updSkip);
  $('#ubGo').addEventListener('click', async () => {
    if (upd && upd.state === 'waiting') { $('#updCancel').click(); return; }
    renderSettings(); $('#setDlg').showModal();
    if (upd && upd.state === 'available' && upd.ready && upd.can_install) $('#updGo').click();
  });
  setInterval(() => { if (myLocal && !updBusy()) loadUpdate(false); }, 10 * 60 * 1000); // hasil cek berkala di server
  $('#updCancel').addEventListener('click', async () => {
    try { upd = await api('/api/update/cancel', { method: 'POST' }); renderUpdate(); } catch (err) { toast(err.message, 'err'); }
  });
  $('#updGo').addEventListener('click', async () => {
    try {
      upd = await api('/api/update/install', { method: 'POST' });
      renderUpdate();
      loadUpdate(false);
    } catch (err) { toast(err.message, 'err'); loadUpdate(false); }
  });
  $('#setDlg').addEventListener('close', () => clearTimeout(updTimer));

  // ---------- Login / sesi ----------
  let lastRefresh = 0;
  async function refresh() {
    try {
      const jobs = [loadFolders()];
      if (myRole === 'full' && $('#textDlg').open) jobs.push(loadClips());
      if (inFolder() && myRole === 'full') jobs.push(loadFiles());
      if (route.type === 'more') jobs.push(loadHub());
      if (isOnPc && myRole === 'full') jobs.push(loadIncoming());
      if (route.type === 'send') jobs.push(isOnPc ? loadSent() : loadOutbox());
      if (route.type === 'recv') jobs.push(loadRecv());
      if (route.type === 'kirim' && Date.now() - lapPeersAt > 15000) jobs.push(lapPeers().then(renderKirim));
      await Promise.all(jobs);
      setOnline(true);
      lastRefresh = Date.now();
      renderUpdated();
    } catch (e) {
      if (e instanceof TypeError) setOnline(false); // jaringan putus
    }
  }

  // 4.2.9 (papan 50): ikon muat ulang di kepala SEMUA tab (dulu hanya File), berputar saat memuat
  function renderUpdated() {
    $('#refreshBtn').hidden = ['welcome', 'modehome'].includes(route.type);
    $('#refreshBtn').title = lastRefresh
      ? t('Muat ulang · diperbarui ') + new Date(lastRefresh).toLocaleTimeString((window.DB_LANG === 'en' ? 'en-GB' : 'id-ID'), { hour: '2-digit', minute: '2-digit' })
      : t('Muat ulang');
  }
  $('#refreshBtn').addEventListener('click', async () => {
    const b = $('#refreshBtn');
    if (b.classList.contains('spin')) return;
    b.classList.add('spin');
    const now = () => new Date().toLocaleTimeString((window.DB_LANG === 'en' ? 'en-GB' : 'id-ID'), { hour: '2-digit', minute: '2-digit' });
    try {
      if (route.type === 'more') { peerSig = ''; await loadPeers(true); renderHub(); }          // Perangkat: cari ulang
      else if (route.type === 'kirim') { await lapPeers(true); renderKirim(); }                 // Kirim (laptop): perangkat
      else if (route.type === 'recv') { recvSig = ''; await loadRecv(); renderRecvMe(); }       // Terima: Baru masuk
      else if (route.type === 'send') { foldersSig = ''; await refresh(); await loadInfo(); }  // Kirim (HP browser): sambungan + folder
      else { foldersSig = filesSig = ''; await refresh(); }                                     // File
      toast(route.type === 'send' && !online ? t('Komputer tidak terjangkau') : t('Diperbarui ') + now(), route.type === 'send' && !online ? 'err' : '');
    } catch (err) { toast(err.message, 'err'); }
    finally { setTimeout(() => b.classList.remove('spin'), 400); }
  });

  // ---------- Baris ikon di Home ----------
  // Foto kecil: hidup = foto dikecilkan ke bawah batas (bawaan 512 KB) sebelum dikirim. Hanya di Home, tidak di Pengaturan.
  // 4.3.10 (papan 101–103): Kompres foto dengan batas Mati · 300 · 500 · 1 MB · 2 MB, disimpan per browser.
  const PHOTO_LIMITS = [0, 300, 500, 1024, 2048];
  const photoLabel = (kb) => kb <= 0 ? t('Mati') : kb >= 1024 ? (kb / 1024) + ' MB' : String(kb);
  const photoLimit = () => { const v = store.get('db_photo_kb'); if (v !== null && v !== undefined && v !== '') return +v || 0; return store.get('db_shrink') === '0' ? 0 : 500; };
  const shrinkOn = () => photoLimit() > 0;
  function renderShrink() {
    const b = $('#tShrink'), kb = photoLimit();
    photoMaxKB = kb;
    b.classList.toggle('off', kb <= 0);
    $('#tShrinkVal').textContent = photoLabel(kb);
    b.setAttribute('aria-label', t('Kompres foto') + ': ' + photoLabel(kb));
    b.title = kb > 0 ? T`Foto lebih besar dari ${photoLabel(kb)} dikecilkan. Ketuk untuk ganti.` : t('Foto dikirim resolusi penuh. Ketuk untuk ganti.');
    $('#cmpVal').textContent = photoLabel(kb);
    $('#cmpSub').textContent = kb > 0 ? T`Foto di atas ${photoLabel(kb) + (kb < 1024 ? ' KB' : '')} dikecilkan · JPG, PNG, WebP` : t('Mati: foto dikirim resolusi penuh');
  }
  function openCompress() {
    const box = $('#cmpChips'), cur = photoLimit();
    box.replaceChildren(...PHOTO_LIMITS.map((kb) => el('button', { type: 'button', role: 'radio', class: 'cmp-chip', 'aria-checked': String(kb === cur), text: photoLabel(kb),
      onclick: () => { store.set('db_photo_kb', String(kb)); renderShrink(); $('#cmpDlg').close(); toast(kb > 0 ? T`Foto dikecilkan sampai ${photoLabel(kb) + (kb < 1024 ? ' KB' : '')} per foto` : t('Foto dikirim resolusi penuh'), 'ok'); } })));
    $('#cmpDlg').showModal();
  }
  $('#tShrink').addEventListener('click', openCompress);
  $('#cmpBtn').addEventListener('click', openCompress);
  $('#cmpClose').addEventListener('click', () => $('#cmpDlg').close());
  $('#cmpDlg').addEventListener('click', (e) => { if (e.target.id === 'cmpDlg') e.target.close(); });
  renderShrink();
  $('#tAll').addEventListener('click', () => { location.hash = '#/folders'; });
  $('#tText').addEventListener('click', () => openText());
  $('#tStore').addEventListener('click', changeStorage);
  $('#tAdd').addEventListener('click', () => { location.hash = '#/ekosistem'; });

  // Kartu tujuan di HP: laptop yang dituju + titik status
  function renderRouteRow() {
    const lap = isOnPc;
    $('#routeRow').hidden = false;
    $('#routeBtn').hidden = !lap;
    const phone = lap && tgt.t === 'phone';
    $('#routeCap').textContent = !lap ? t('KE KOMPUTER') : phone ? t('KE HP') : t('KE');
    $('#routeName').textContent = !lap ? (pcInfo.name || pcLabel()) : tgt.t === 'self' ? t('Komputer ini') : tgt.name;
    $('#routeOs').textContent = !lap ? (pcInfo.os ? ' · ' + pcInfo.os : '') : tgt.t === 'self' ? (pcInfo.os ? ' · ' + pcInfo.os : '') : tgt.t === 'peer' ? (tgt.os ? ' · ' + osName(tgt.os) : '') : (tgt.app ? t(' · aplikasi') : t(' · browser'));
    $('#routeSub').textContent = !lap ? '' : tgt.t === 'self' ? shortPath(storageDir || '') : tgt.t === 'peer' ? t('File disimpan di ') + tgt.name : (tgt.app ? t('Tersimpan di Download/DropBridge di HP') : t('Muncul kartu Unduh di browser HP itu'));
    $('#routeSub').hidden = !lap;
    $('#routeIc').classList.toggle('phone', phone);
    const ic = $('#routeIc svg');
    if (ic) ic.innerHTML = phone ? '<rect x="7" y="3" width="10" height="18" rx="2"/><path d="M11 18h2"/>' : '<rect x="4" y="5" width="16" height="11" rx="1.5"/><path d="M2 19h20"/>';
    $('#routeDot').classList.toggle('off', !online);
    $('#folderBlock').hidden = phone;
    $('.dz-title').textContent = !lap || tgt.t === 'self' ? t('Seret file ke sini') : t('Seret file untuk ') + tgt.name;
    $('.dz-sub').textContent = !lap || tgt.t === 'self' ? t('atau tempel gambar dengan Ctrl+V') : phone ? t('Folder tidak perlu: file masuk ke Download/DropBridge di HP') : t('Folder di atas adalah folder di ') + tgt.name;
    $('#sentCard').hidden = !phone || !sentItems.length;
  }

  // ---------- Tujuan kirim di laptop: Laptop ini, laptop lain, atau HP ----------
  let tgtPhones = [];
  let sentItems = [];
  const LAP_IC = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="4" y="5" width="16" height="11" rx="1.5"/><path d="M2 19h20"/></svg>';
  const HP_IC = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="7" y="3" width="10" height="18" rx="2"/><path d="M11 18h2"/></svg>';

  function setTgt(t) {
    tgt = t;
    store.set('db_tgt', JSON.stringify(t));
    foldersSig = '';
    sentItems = [];
    renderRouteRow();
    loadFolders().catch(() => {});
    if (t.t === 'phone') loadSent().catch(() => {});
    if (t.t === 'self') setTarget(store.get('db_target') || '');
    else if (t.t === 'peer') setTarget('');
  }

  function tgtRow({ icon, phone, app, title, sub, warn, sel, action, onclick }) {
    const ic = el('span', { class: 'tgt-ic' + (phone ? ' phone' + (app ? '' : ' web') : '') + (sel ? ' sel' : '') });
    ic.innerHTML = icon;
    return el('li', {}, el('div', { class: 'tgt-row' + (sel ? ' sel' : '') },
      el('button', { type: 'button', class: 'tgt-main', onclick }, ic,
        el('span', { class: 'tgt-tx' }, el('b', { text: title }), el('small', { class: warn ? 'warn' : 'muted', text: sub }))),
      sel ? svg(IC.check) : action || ''));
  }

  async function openTargets() {
    renderTargets();
    $('#tgtDlg').showModal();
    try {
      const [, h] = await Promise.all([loadPeers(true), api('/api/outbox/phones')]);
      tgtPhones = h.phones || [];
    } catch (e) { toast(e.message, 'err'); }
    renderTargets();
  }

  function renderTargets() {
    const laps = [tgtRow({ icon: LAP_IC, title: t('Komputer ini') + (pcInfo.os ? ' · ' + pcInfo.os : ''), sub: t('Simpan di ') + (shortPath(storageDir || '') || 'Documents › DropBridge'), sel: tgt.t === 'self', onclick: () => { setTgt({ t: 'self' }); $('#tgtDlg').close(); } })];
    for (const p of hubPeers.filter((x) => x.kind !== 'phone')) {
      const name = p.name;
      const sel = tgt.t === 'peer' && tgt.id === p.id;
      const go = () => { setTgt({ t: 'peer', id: p.id, name, os: p.os || '', paired: !!p.paired }); $('#tgtDlg').close(); };
      const sub = p.paired ? t('Tepercaya · ') + (p.here ? devStatus(true) : t('Tidak terjangkau · masuk antrean')) + (p.queue ? T` · ${p.queue} antre` : '')
        : t('Belum dikenal · penerima ditanya Terima/Tolak');
      laps.push(tgtRow({ icon: p.kind === 'phone' ? HP_IC : LAP_IC, phone: p.kind === 'phone', app: true, title: name + (p.os ? ' · ' + osName(p.os) : ''), sub, warn: !p.paired, sel, onclick: go,
        action: p.paired ? '' : el('button', { type: 'button', class: 'btn small', text: t('Sambungkan'), onclick: () => startPair(p) }) }));
    }
    if (!hubPeers.some((x) => x.kind !== 'phone')) laps.push(el('li', { class: 'muted small tgt-empty', text: t('Belum ada komputer lain dengan DropBridge di Wi-Fi ini.') }));
    $('#tgtLaps').replaceChildren(...laps);
    const phones = tgtPhones.map((h) => tgtRow({
      icon: HP_IC, phone: true, app: !!h.app, title: h.name,
      sub: (h.app ? t('Aplikasi') : t('Browser')) + ' · ' + devStatus(h.online, h.last_seen) + ' · ' + (h.app ? (h.online ? t('langsung tersimpan di HP') : t('diambil saat aplikasi dibuka')) : t('muncul kartu Unduh')),
      sel: tgt.t === 'phone' && tgt.key === h.key,
      onclick: () => { setTgt({ t: 'phone', key: h.key, name: h.name, app: h.app }); $('#tgtDlg').close(); },
    }));
    $('#tgtPhonesCap').hidden = !phones.length;
    $('#tgtPhones').replaceChildren(...phones);
  }
  $('#routeBtn').addEventListener('click', openTargets);
  $('#tgtClose').addEventListener('click', () => $('#tgtDlg').close());
  $('#tgtDlg').addEventListener('click', (e) => { if (e.target.id === 'tgtDlg') e.target.close(); });

  // ---------- Sambung (4.0): kode 4 angka yang sama di dua layar ----------
  let pairing = null;
  let pairBusy = false;
  async function startPair(p) {
    const name = p.name || p.addr || t('perangkat');
    const fromTgt = $('#tgtDlg').open;
    pairing = null;
    $('#peerTitle').textContent = t('Sambung ke ') + name;
    $('#peerHelp').textContent = t('Menghubungi ') + name + '…';
    $('#peerCode').replaceChildren();
    $('#peerWait').hidden = true;
    $('#peerErr').hidden = true;
    $('#peerOk').hidden = true;
    if (!$('#peerDlg').open) $('#peerDlg').showModal();
    try {
      const r = await api('/api/peers/pair', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ id: p.manual ? '' : (p.id || ''), addr: p.manual ? p.addr : '' }) });
      pairing = { pair: r.pair, name: r.name, os: p.os || '', fromTgt };
      $('#peerTitle').textContent = t('Sambung ke ') + r.name;
      $('#peerHelp').textContent = T`Pastikan kode yang sama tampil di ${r.name}, lalu tekan Kode cocok. Di ${r.name} tekan Sambung.`;
      $('#peerCode').replaceChildren(...r.code.split('').map((c) => el('span', { text: c })));
      $('#peerOk').hidden = false;
    } catch (err) {
      $('#peerHelp').textContent = '';
      $('#peerErr').textContent = err.message;
      $('#peerErr').hidden = false;
    }
  }
  $('#peerCancel').addEventListener('click', () => { pairing = null; $('#peerDlg').close(); });
  $('#peerForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!pairing || pairBusy) return;
    pairBusy = true;
    const cur = pairing;
    $('#peerOk').hidden = true;
    $('#peerErr').hidden = true;
    $('#peerWait').hidden = false;
    $('#peerWait').textContent = T`Menunggu ${cur.name} menekan Sambung…`;
    const end = Date.now() + 130000;
    try {
      while (pairing === cur && Date.now() < end) {
        const r = await api('/api/peers/pair/confirm', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ pair: cur.pair }) });
        if (r.status === 'accepted') {
          pairing = null;
          $('#peerDlg').close();
          toast('Tersambung dengan ' + cur.name);
          if (cur.fromTgt) { setTgt({ t: 'peer', id: r.id, name: r.name, os: cur.os, paired: true }); if ($('#tgtDlg').open) $('#tgtDlg').close(); }
          loadPeers(false).then(() => { if (route.type === 'more') { renderHub(); } }).catch(() => {});
          return;
        }
        if (r.status !== 'pending') throw new Error(r.status === 'rejected' ? T`${cur.name} menolak permintaan sambung.` : (r.message || t('Waktu sambung habis. Coba lagi.')));
      }
      if (pairing === cur) throw new Error(t('Waktu sambung habis. Coba lagi.'));
    } catch (err) {
      $('#peerWait').hidden = true;
      $('#peerErr').textContent = err.message;
      $('#peerErr').hidden = false;
    } finally { pairBusy = false; }
  });

  // Status kiriman ke HP (menunggu diambil / diterima)
  async function loadSent() {
    if (!isOnPc || tgt.t !== 'phone') return;
    const d = await api('/api/outbox/sent?dev=' + enc(tgt.key));
    sentItems = d.items || [];
    const got = sentItems.filter((i) => i.status === 'received').length;
    $('#sentTitle').textContent = T`${sentItems.length} file untuk ${tgt.name}`;
    $('#sentSum').textContent = T`${got} diterima · ${sentItems.length - got} menunggu`;
    $('#sentList').replaceChildren(...sentItems.slice(0, 8).map((i) => el('li', {},
      el('span', { class: 'sent-name', text: i.name }),
      i.status === 'received' ? el('span', { class: 'sent-ok', text: t('✓ Diterima ') + fmtClock(i.done) })
        : el('span', { class: 'sent-wait' }, t('Menunggu diambil HP '), el('button', { type: 'button', class: 'linkbtn', text: t('Batal'), onclick: async () => { await api('/api/outbox/' + i.id, { method: 'DELETE' }); loadSent(); } })))));
    $('#sentCard').hidden = !sentItems.length;
  }
  const fmtClock = (ts) => new Date(ts * 1000).toLocaleTimeString((window.DB_LANG === 'en' ? 'en-GB' : 'id-ID'), { hour: '2-digit', minute: '2-digit' });

  // HP lewat browser: kiriman dari laptop untuk HP ini
  let obSig = '';
  async function loadOutbox() {
    if (isOnPc) return;
    const d = await api('/api/outbox');
    const items = d.items || [];
    const sig = items.map((i) => i.id).join();
    if (sig === obSig) return;
    obSig = sig;
    $('#obCard').hidden = !items.length;
    if (!items.length) return;
    $('#obTitle').textContent = T`Ada ${items.length} file dari ${items[0].from || 'komputer'}`;
    $('#obList').replaceChildren(...items.map((i) => el('li', {},
      el('span', { class: 'sent-name' }, i.name, el('span', { class: 'muted', text: ' · ' + fmtSize(i.size) })),
      el('a', { class: 'btn soft small', href: '/api/outbox/' + i.id + '/file?mark=1', download: i.name, text: t('Unduh'), onclick: () => setTimeout(() => { obSig = ''; loadOutbox(); }, 4000) }))));
  }

  // ---------- Kabar file masuk (Home laptop) ----------
  let inSeq = -1;
  let inShown = null;
  async function loadIncoming() {
    if (route.type !== 'send') return;
    const d = await api('/api/files/incoming?since=' + inSeq);
    const first = inSeq < 0;
    inSeq = d.seq;
    if (first || !d.batches.length) return;
    const b = d.batches[d.batches.length - 1];
    inShown = b;
    const what = b.images === b.count ? (b.count > 1 ? T`${b.count} foto` : '1 foto') : T`${b.count} file`;
    $('#inTitle').textContent = T`${what} masuk` + (b.from && b.dev !== 'pc' ? ' ' + t('dari ') + b.from : '');
    $('#inSub').replaceChildren('ke ', el('span', { class: 'code', text: pathLabel(b.folder) }), t(' · baru saja'));
    $('#inBanner').hidden = false;
  }
  $('#inOpen').addEventListener('click', () => { if (inShown) location.hash = inShown.folder ? '#/f/' + enc(inShown.folder) : '#/root'; $('#inBanner').hidden = true; });
  $('#inClose').addEventListener('click', () => { $('#inBanner').hidden = true; });

  // ---------- Identitas perangkat ----------
  let myLocal = false;
  let myRole = 'full';

  function applyRole(role) {
    const changed = role !== myRole;
    myRole = role || 'full';
    document.body.classList.toggle('role-send', myRole !== 'full');
    if (changed && loggedIn) applyRoute();
  }

  async function checkName() {
    try {
      const s = await api('/api/session');
      myName = s.name || '';
      const wasLap = lapMode();
      myLocal = !!s.local;
      applyRole(s.role);
      if (lapMode() !== wasLap && loggedIn) applyRoute();
      if (s.pin) { $('#pinNow').textContent = s.pin.replace(/^(\d{3})(\d{3})$/, '$1 $2'); $('#pinHub').textContent = $('#pinNow').textContent; }
      $('#pinRow').hidden = !(myLocal && s.pin);
      if (myLocal) startPendingWatch();
      renderSettings();
      $('#devOthers').hidden = !myLocal;
      if (myLocal) api('/api/devices/pending').then((d) => { $('#approveChk').checked = !!d.approve_new; }).catch(() => {});
      $('#devNote').hidden = myLocal;
      if (!myName) {
        const saved = store.get('db_devname');
        if (saved) { await api('/api/device', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ name: saved }) }); myName = saved; }
        // tanpa nama pun boleh: perangkat tampil sebagai jenisnya (mis. Android). Nama bisa diisi dari Lainnya.
      }
      updateDevCount();
    } catch { /* abaikan */ }
  }

  function openName() {
    $('#nameInput').value = myName;
    if (!$('#nameDlg').open) $('#nameDlg').showModal();
    $('#nameInput').focus();
  }

  $('#nameForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = $('#nameInput').value.trim();
    if (!name) return;
    try {
      const r = await api('/api/device', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ name }) });
      myName = r.name;
      store.set('db_devname', r.name);
      $('#nameDlg').close();
      renderSettings();
      if (route.type === 'more') renderDevices();
    } catch (err) { toast(err.message, 'err'); }
  });

  const ago = (ts) => {
    const s = Math.max(0, Math.round(Date.now() / 1000 - ts));
    if (s < 60) return t('baru saja');
    if (s < 3600) return Math.floor(s / 60) + t(' menit lalu');
    if (s < 86400) return Math.floor(s / 3600) + t(' jam lalu');
    return Math.floor(s / 86400) + t(' hari lalu');
  };

  async function updateDevCount() {
    try {
      devInfo = await api('/api/devices');
      renderStatus();
    } catch { /* abaikan */ }
  }

  const ROLE_NAMES = { full: t('Penuh'), get: t('Lihat dan unduh'), view: t('Lihat'), send: t('Hanya kirim') };
  const roleName = (r) => ROLE_NAMES[r] || t('Hanya kirim');
  const GUEST_ROLES = ['send', 'view', 'get'];
  async function setRole(v, to, done) {
    try { await api('/api/devices/' + v.id + '/role', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ role: to }) }); toast('Hak diubah: ' + roleName(to)); done(); }
    catch (err) { toast(err.message, 'err'); }
  }
  // Laptop tamu: tiga tingkat hak dalam satu pilihan
  const rolePicker = (v, done) => el('div', { class: 'seg seg-text role-pick', role: 'group', 'aria-label': t('Hak komputer tamu') },
    ...GUEST_ROLES.map((r) => el('button', { type: 'button', text: roleName(r), 'aria-pressed': String(v.role === r), onclick: () => { if (v.role !== r) setRole(v, r, done); } })));

  // 4.2.4: satu daftar Perangkat (Tepercaya lewat aplikasi + HP/browser lewat PIN). Ambil data lalu gambar ulang.
  async function renderDevices() {
    try { const d = await api('/api/devices'); devInfo = d; hubDevs = d.devices || []; } catch (err) { toast(err.message, 'err'); }
    peerSig = '';
    renderPeers();
  }

  /** Satu-satunya teks status perangkat (Perangkat, Kirim, Pilih tujuan). */
  function devStatus(here, seen, ts, until) {
    // 4.3.2: HP yang memilih "Terima 10 menit" mengumumkan sampai kapan ia menerima
    if (here && until && until * 1000 > Date.now()) return (ts ? t('Lewat internet (Tailscale)') : t('Wi-Fi ini')) + T` · menerima sampai ${new Date(until * 1000).toLocaleTimeString(document.documentElement.lang || 'id', { hour: '2-digit', minute: '2-digit' })}`;
    if (here) return (ts ? t('Lewat internet (Tailscale)') : t('Wi-Fi ini')) + t(' · siap');
    return t('Tidak terjangkau') + (seen ? t(' · terlihat ') + ago(seen) : '');
  }

  // ---------- Halaman Perangkat ----------
  let hubDevs = [];
  let hubPeers = [];
  let peersAt = 0;
  let addTab = 'hp';
  async function loadHub(force = false) {
    const d = await api('/api/devices');
    devInfo = d;
    hubDevs = d.devices || [];
    if (force || Date.now() - peersAt > 15000) {
      peersAt = Date.now();
      try { await loadPeers(force); } catch { /* tanpa laptop lain */ }
    }
    renderHub();
    peerSig = '';
    renderPeers();
  }

  // 4.2.4: peta tata surya dihapus (HP juga tanpa peta); di sini tinggal ringkasan + kartu izin
  function renderHub() {
    const act = hubDevs.filter((v) => !v.local && !v.pending && v.online).length + hubPeers.filter((p) => p.paired && p.here).length;
    const pend = hubDevs.filter((v) => v.pending).length;
    // 4.3.8 (papan 88): tanpa baris "Belum ada perangkat terjangkau" yang mengambang; kosong = pola kosong di daftar
    $('#hubSum').textContent = [
      act ? T`${act} perangkat terjangkau` : '',
      pend ? T`${pend} menunggu izin` : '',
    ].filter(Boolean).join(' · ');
    $('#hubSum').hidden = !$('#hubSum').textContent;
    renderPendingCards();
  }

  function setAddTab(t) {
    const ok = { hp: true, luar: !$('#tabLuar').hidden, apk: !$('#tabApk').hidden };
    addTab = ok[t] ? t : 'hp';
    for (const b of $$('.add-tabs button')) b.setAttribute('aria-pressed', String(b.dataset.tab === addTab));
    $('[data-pane="hp"]').hidden = addTab !== 'hp';
    $('#remoteCard').classList.toggle('tab-off', addTab !== 'luar');
    $('#apkCard').classList.toggle('tab-off', addTab !== 'apk');
  }
  for (const b of $$('.add-tabs button')) b.addEventListener('click', () => setAddTab(b.dataset.tab));

  // ---------- Laptop ini ala LocalSend (4.1.1): Terima · Kirim · File ----------
  function lapMode() { return isOnPc && myLocal; }
  var lapShown = null; // var: dipakai applyRoute yang bisa jalan sebelum baris ini
  function applyLapNav() {
    const on = lapMode();
    if (on === lapShown) return;
    lapShown = on;
    $('.mainnav a[data-nav="recv"]').hidden = !on;
    $('.mainnav a[data-nav="more"]').hidden = false; // 4.2.1: tab Perangkat kembali di laptop, sama dengan HP
    $('.mainnav a[data-nav="send"]').setAttribute('href', on ? '#/kirim' : '#/');
    $('#devBtn').setAttribute('href', '#/perangkat');
  }
  var upHome = { parent: null, next: null };
  function placeUploads(page) {
    const card = $('#upCard');
    if (!upHome.parent) { upHome.parent = card.parentNode; upHome.next = card.nextSibling; }
    if (page === 'kirim') { if (card.parentNode !== $('#kUpSlot')) $('#kUpSlot').append(card); }
    else if (card.parentNode !== upHome.parent) upHome.parent.insertBefore(card, upHome.next);
  }

  // Terima
  var recvSig = '';
  var recvAsks = [];
  var lapPeersAt = 0;
  async function loadRecv() {
    if (!lapMode()) return;
    const d = await api('/api/receiving');
    const sig = JSON.stringify(d) + Math.floor(Date.now() / 60000);
    if (sig === recvSig) return;
    recvSig = sig;
    const last = d.last;
    $('#recvRing').classList.toggle('busy', !!d.busy);
    $('#recvState').textContent = d.busy && last ? T`Menerima dari ${last.from || 'perangkat'} · ${last.count} masuk` : d.busy ? t('Menerima…') : t('Siap menerima di Wi-Fi ini');
    $('#recvState').classList.toggle('on', !!d.busy);
    recvData = d.recent || [];
    renderInbox();
  }
  // 4.3.3 (papan 73): Kotak masuk = kotak per pengirim (kiriman langsung + yang sedang dibagikan); kanan = daftar pengirim terpilih.
  var recvData = [], inSel = '', inPicked = false;
  const lsJ = (k) => { try { return JSON.parse(localStorage.getItem(k) || '{}'); } catch { return {}; } };
  const inSeen = () => lsJ('dbInboxSeen');
  const DAY = 86400000;
  // 4.3.4 (papan 74–77): pudar ✓ = sudah dilihat (hilang 24 jam); Bersihkan hanya bila yang dibagikan sudah diunduh semua
  const canClear = (g) => !g.share || (g.share.got || 0) >= (g.share.files || 0);
  function inboxClear(gs) {
    const c = lsJ('dbInboxClear'), cs = lsJ('dbInboxClearSid');
    for (const g of gs) { if (!canClear(g)) continue; c[g.name] = Date.now(); if (g.share) cs[g.name] = g.share.sid || ''; }
    localStorage.setItem('dbInboxClear', JSON.stringify(c)); localStorage.setItem('dbInboxClearSid', JSON.stringify(cs));
    if (gs.some((g) => g.name === inSel)) inSel = '';
    renderInbox();
  }
  function renderInbox() {
    const shares = shareNear.shares || [];
    const jobs = shareNear.jobs || [];
    const seen = inSeen(), clr = lsJ('dbInboxClear'), clrSid = lsJ('dbInboxClearSid');
    const by = new Map();
    const get = (name) => { if (!by.has(name)) by.set(name, { name, share: null, got: [], jobs: [], fresh: 0, web: false, phone: false }); return by.get(name); };
    for (const sh of shares) { if (clrSid[sh.name] && clrSid[sh.name] === sh.sid) continue; const g = get(sh.name); g.share = sh; g.phone = sh.kind === 'phone'; }
    for (const j of jobs) get(j.name).jobs.push(j);
    for (const b of recvData) {
      const nm = b.from || t('Perangkat');
      if (b.ts * 1000 <= (clr[nm] || 0)) continue;
      const g = get(nm);
      g.got.push(b);
      if (b.dev === 'hp') g.phone = true;
      if (b.ts * 1000 > (seen[g.name] || 0) && b.via !== 'bagi') g.fresh += b.count || 1;
    }
    const peerKind = (n) => (hubPeers.find((p) => p.name === n) || {}).kind;
    const now = Date.now();
    const list = [...by.values()].filter((g) => g.share || g.jobs.length || g.fresh || !seen[g.name] || now - seen[g.name] < DAY)
      .map((g) => ({ ...g, phone: g.phone || peerKind(g.name) === 'phone' }))
      .sort((a, b) => (!!b.share - !!a.share) || ((b.fresh > 0) - (a.fresh > 0)) || ((b.got[0] || {}).ts || 0) - ((a.got[0] || {}).ts || 0));
    if (inSel && !list.some((g) => g.name === inSel)) inSel = '';
    if (!inSel && list.length && matchMedia('(min-width: 760px)').matches) inSel = list[0].name;
    if (inSel && inPicked) { const sv = inSeen(); sv[inSel] = Date.now(); localStorage.setItem('dbInboxSeen', JSON.stringify(sv)); const g = list.find((x) => x.name === inSel); if (g) g.fresh = 0; }
    const clearable = list.filter((g) => !g.fresh && canClear(g) && !g.jobs.some((j) => j.state === 'run'));
    $('#recvClear').hidden = !clearable.length;
    $('#recvClear').onclick = () => { inboxClear(clearable); toast(T`${clearable.length} kotak dibersihkan. File tetap ada.`); };
    const tiles = list.map((g) => {
      const ic = el('span', { class: 'tgt-ic' + (g.phone ? ' phone' : '') + (g.web ? ' web' : '') + (g.share && g.share.need_code ? ' code' : '') });
      ic.innerHTML = g.phone || g.web ? HP_IC : LAP_IC;
      const b0 = g.got[0];
      const faded = !g.fresh && !g.share;
      const sub = g.share ? (g.share.need_code ? '🔒 ' + t('perlu kode') : t('Membagikan') + ' · ' + (g.share.got ? T`${g.share.got} dari ${g.share.files} ✓` : leftWords(g.share.left)))
        : b0 ? (b0.count === 1 ? b0.name : (b0.images === b0.count ? T`${b0.count} foto` : T`${b0.count} file`)) + ' · ' + (faded ? t('✓ dilihat') : ago(b0.ts)) : '';
      const b = el('button', { type: 'button', class: 'ktile' + (g.name === inSel ? ' sel' : '') + (g.share ? ' live' : '') + (faded ? ' seen' : ''), onclick: () => { inSel = g.name; inPicked = true; renderInbox(); } },
        ic, el('b', { text: g.name }), el('small', { text: sub }));
      if (g.share && g.share.need_code) b.append(el('span', { class: 'kbadge code', text: t('Kode') }));
      else if (g.fresh) b.append(el('span', { class: 'kbadge', text: '● ' + g.fresh }));
      else if (faded) b.append(el('span', { class: 'kbadge ok', text: '✓' }));
      return b;
    });
    $('#recvTiles').replaceChildren(...tiles);
    $('#recvTiles').hidden = !list.length;
    const g = list.find((x) => x.name === inSel);
    if (!list.length) {
      $('#recvList').replaceChildren(el('div', { class: 'inbox-empty' }, el('b', { text: t('Belum ada kiriman') }),
        el('p', { class: 'muted small', text: T`Yang dikirim ke komputer ini dan yang dibagikan di sekitar akan muncul di sini. Pengirim cukup buka Kirim lalu ketuk ${pcInfo.name || t('komputer ini')}.` })));
      return;
    }
    if (!g) { $('#recvList').replaceChildren(el('p', { class: 'muted small', text: t('Ketuk kotak = lihat kiriman dari perangkat itu. ● = baru.') })); return; }
    const out = [el('div', { class: 'dev-head' }, el('h3', { text: g.name }), el('small', { class: 'muted', text: g.web ? t('Browser tamu') : '' }))];
    if (g.share) {
      const sh = g.share;
      out.push(el('span', { class: 'cap', text: t('DIBAGIKAN SEKARANG') }));
      const run = g.jobs.find((j) => j.state === 'run');
      const sub = run ? T`Mengunduh ${run.done} dari ${run.count} · ${run.total ? Math.floor(run.bytes * 100 / run.total) : 0}%`
        : [countWords(sh.files, sh.texts), sh.total ? fmtSize(sh.total) : '', sh.need_code ? t('perlu kode') : leftWords(sh.left),
          sh.got ? (canClear(g) ? t('✓ Sudah diunduh semua') : T`✓ ${sh.got} dari ${sh.files} sudah diunduh`) : ''].filter(Boolean).join(' · ');
      const btns = [el('button', { class: 'btn small primary', type: 'button', text: sh.need_code && !shareCodes[sh.id] ? t('Masukkan kode') : t('Lihat'), onclick: () => openShareView(sh) })];
      if (!run && sh.files && !canClear(g) && (!sh.need_code || shareCodes[sh.id])) btns.push(el('button', { class: 'btn small', type: 'button', text: sh.got ? T`Unduh sisanya (${sh.files - sh.got})` : t('Unduh semua'), onclick: () => shareFetch(sh.id, []) }));
      out.push(el('div', { class: 'dev-row share-row' }, el('span', { class: 'hd-tx' }, el('b', { text: t('Lihat dan unduh') }), el('small', { class: 'muted', text: sub })), el('span', { class: 'dev-btns' }, ...btns)));
    }
    out.push(el('span', { class: 'cap', text: t('SUDAH MASUK') }));
    const rows = g.got.map((b) => {
      const what = b.count === 1 ? b.name : (b.images === b.count ? T`${b.count} foto` : T`${b.count} file`);
      return el('a', { class: 'dev-row recv-row', href: b.folder ? '#/f/' + enc(b.folder) : '#/root' },
        el('span', { class: 'hd-tx' }, el('b', { text: what }), el('small', { class: 'muted', text: [pathLabel(b.folder || ''), ago(b.ts)].filter(Boolean).join(' · ') })),
        el('span', { class: 'ok small', text: t('✓ Tersimpan') }));
    });
    for (const j of g.jobs) {
      if (j.state === 'run') continue;
      rows.push(el('a', { class: 'dev-row share-row recv-row', href: '#/f/' + enc(j.folder) },
        el('span', { class: 'hd-tx' }, el('b', { class: j.state === 'done' ? 'ok' : '', text: j.state === 'done' ? T`✓ ${j.done} file dari ${j.name}` : T`${j.done} dari ${j.count} file dari ${j.name}` }),
          el('small', { class: j.state === 'done' ? 'muted' : 'error', text: j.state === 'done' ? pathLabel(j.folder) : t(j.error || 'Sebagian gagal diunduh.') })),
        el('span', { class: 'btn small', text: t('Buka') })));
    }
    out.push(...(rows.length ? rows : [el('p', { class: 'muted small', text: t('Belum ada kiriman langsung dari perangkat ini.') })]));
    const ok = canClear(g) && !g.jobs.some((j) => j.state === 'run');
    out.push(el('div', { class: 'inbox-clear' }, el('button', { class: 'btn small', type: 'button', disabled: !ok, text: t('Bersihkan dari tampilan'), onclick: () => inboxClear([g]) }),
      el('small', { class: 'muted', text: ok ? t('File tidak dihapus; riwayatnya di Semua di File.') : T`Unduh dulu yang dibagikan (${g.share.got || 0} dari ${g.share.files} sudah diunduh).` })));
    $('#recvList').replaceChildren(...out);
  }
  async function lapPeers(fresh) {
    await loadPeers(fresh);
    if (hubPeers.length || lapMode()) lapPeersAt = Date.now();
    // 4.2.4: HP lama / browser (jalur PIN) ikut tampil di Kirim; laptop memilih jalurnya sendiri
    if (lapMode()) { try { tgtPhones = (await api('/api/outbox/phones')).phones || []; } catch { /* tanpa HP PIN */ } }
  }
  function renderRecvMe() {
    $('#recvName').textContent = (peerData.me && peerData.me.name) || pcInfo.name || t('Komputer ini');
    $('#recvHintName').textContent = $('#recvName').textContent;
    $('#recvAddr').textContent = [pcInfo.os, pcInfo.url ? pcInfo.url.replace(/^https?:\/\//, '') : ''].filter(Boolean).join(' · ');
    $('#recvDir').textContent = storageDir ? shortPath(storageDir) : 'Documents › DropBridge';
    const unk = !!(peerData.me && peerData.me.accept_unknown);
    for (const b of $$('.recv-unk button')) b.setAttribute('aria-pressed', String((b.dataset.unk === '1') === unk));
  }
  function renderRecvAsks() {
    const cards = recvAsks.map((a) => {
      const pair = a.kind === 'pair';
      const sub = pair ? t('Ingin tersambung · cocokkan kode ') + a.code
        : a.text && !a.count ? t('Teks · belum dikenal') : T`${a.count} file · ${fmtSize(a.total)} · belum dikenal · masuk ${pathLabel(a.folder)}`;
      return el('div', { class: 'card recv-ask' },
        el('b', { text: pair ? T`${a.from.name} ingin tersambung` : T`${a.from.name} ingin mengirim` }),
        el('small', { text: sub }),
        el('span', { class: 'recv-ask-acts' },
          el('button', { class: 'btn small', type: 'button', text: t('Tolak'), onclick: () => { askNow = a; answerAsk(false); } }),
          el('button', { class: 'btn small primary', type: 'button', text: pair ? t('Lihat kode') : t('Terima'), onclick: () => { if (pair) { askSeen.add(a.id); openAsk(a); } else { askNow = a; answerAsk(true); } } })));
    });
    $('#recvAsks').replaceChildren(...cards);
  }

  // ---------- 4.3 Bagikan ke sekitar (papan 61–65) ----------
  const IC_FILE = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"><path d="M6 3h8l4 4v14H6z"/><path d="M14 3v4h4"/></svg>';
  const IC_TXT = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M5 6h14M5 11h14M5 16h9"/></svg>';
  const IC_DL = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg>';
  const IC_X = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M6 6l12 12M18 6L6 18"/></svg>';
  const svgEl = (html) => { const s = el('span', { class: 'si-ic', 'aria-hidden': 'true' }); s.innerHTML = html; return s; };
  const iconBtn = (html, label, onclick) => { const b = el('button', { class: 'iconbtn plain', type: 'button', 'aria-label': label, title: label, onclick }); b.innerHTML = html; return b; };
  const MODE_LABEL = { trusted: 'Tepercaya saja', all: 'Semua di Wi-Fi ini', code: 'Dengan kode' };
  let shareMine = { state: 'none' };
  let shareNear = { shares: [], jobs: [] };
  let shareEnd = 0;          // waktu berakhir (ms, jam browser) untuk hitung mundur
  let shareSig = '';
  let shareMin = 10;
  const shareCodes = {};     // kode yang sudah dimasukkan per perangkat
  let svPid = '';
  let svData = null;

  const mmss2 = (s) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  const leftWords = (s) => (s == null ? t('sampai dihentikan') : T`sisa ${Math.max(1, Math.ceil(s / 60))} mnt`);
  const countWords = (files, texts) => [files ? T`${files} file` : '', texts ? T`${texts} teks` : ''].filter(Boolean).join(' + ');

  async function loadShare() {
    if (!lapMode()) return;
    const [mine, near] = await Promise.all([api('/api/share'), api('/api/share/nearby')]);
    shareMine = mine;
    shareNear = near;
    shareEnd = mine.left == null ? 0 : Date.now() + mine.left * 1000;
    // sisa waktu berubah tiap detik: dibulatkan per menit supaya daftar tidak digambar ulang terus (hitung mundur lewat tickShare)
    const sig = JSON.stringify([mine, near], (k, v) => (k === 'left' && typeof v === 'number' ? Math.ceil(v / 60) : v));
    if (sig === shareSig) return;
    shareSig = sig;
    renderShareMine();
    renderShareNear();
    if ($('#shareDlg').open) renderShareDraft();
  }
  function tickShare() {
    if (shareMine.state !== 'active') return;
    if (!shareEnd) { $('#shareLeft').textContent = t('Sampai dihentikan'); return; }
    const s = Math.max(0, Math.round((shareEnd - Date.now()) / 1000));
    $('#shareLeft').textContent = T`sisa ${mmss2(s)}`;
    if (s === 0) loadShare().catch(() => {});
  }
  setInterval(tickShare, 1000);

  function itemRow(it, right) {
    const sub = it.kind === 'text' ? t('Teks') : fmtSize(it.size) + (it.taken ? ' · ' + T`diambil ${it.taken}×` : '');
    return el('div', { class: 'share-item' }, svgEl(it.kind === 'text' ? IC_TXT : IC_FILE),
      el('span', { class: 'hd-tx' }, el('b', { text: it.name }), el('small', { class: 'muted', text: sub })), right || null);
  }
  function renderShareMine() {
    const m = shareMine;
    const on = m.state === 'active';
    $('#shareMine').hidden = !on;
    if (!on) return;
    $('#shareSub').textContent = [t(MODE_LABEL[m.mode]), countWords(m.files, m.texts), m.total ? fmtSize(m.total) : ''].filter(Boolean).join(' · ');
    $('#shareMore').hidden = m.left == null;
    $('#shareItems').replaceChildren(...m.items.map((it) => itemRow(it)));
    $('#shareTakers').replaceChildren(...(m.takers.length ? [el('span', { class: 'cap', text: T`YANG MENGAMBIL · ${m.takers.length}` })] : []),
      ...m.takers.map((tk) => el('div', { class: 'share-taker' }, el('b', { text: tk.name }),
        el('small', { text: tk.got ? (tk.got >= m.files ? T`Semua (${m.files} file) · selesai` : T`${tk.got} dari ${m.files} file`) : t('Melihat daftar') }))));
    const url = (urls[0] || location.origin).replace(/\/$/, '') + '/bagi';
    $('#shareQr').src = '/api/qr?share=1&v=' + enc(m.id + (m.code || ''));
    $('#shareCodeTx').replaceChildren(...(m.code ? [el('span', { class: 'cap', text: t('KODE') }), el('b', { class: 'share-code-big', text: m.code })] : []));
    $('#shareUrlTx').replaceChildren(t('Teman tanpa aplikasi: scan QR ini, atau buka '), el('b', { text: url.replace(/^https?:\/\//, '') }),
      m.mode === 'trusted' ? t(' (hanya HP yang sudah diizinkan masuk).') : '.');
    tickShare();
  }
  function renderShareNear() { renderInbox(); }

  // Pemilik: susun lalu mulai
  function renderShareDraft() {
    const m = shareMine;
    const active = m.state === 'active';
    $('#shareTitle').textContent = active ? t('Tambah ke yang dibagikan') : t('Bagikan ke sekitar');
    $('#shareSetup').hidden = active;
    const items = m.state === 'none' ? [] : m.items;
    $('#shareDraft').replaceChildren(...items.map((it) => itemRow(it, iconBtn(IC_X, t('Hapus'), async () => {
      shareMine = await api('/api/share/items/' + enc(it.id), { method: 'DELETE' });
      shareSig = ''; renderShareDraft(); renderShareMine();
    }))));
    $('#shareGo').disabled = !items.length;
  }
  function openShareDlg() {
    $('#shareTextForm').hidden = true;
    renderShareDraft();
    $('#shareDlg').showModal();
  }
  async function sharePick() {
    const pw = window.pywebview && window.pywebview.api;
    if (pw && pw.pick_files) {
      let items = null;
      try { items = await pw.pick_files(); } catch { items = null; }
      if (items) {
        if (items.length) shareMine = await api('/api/share/local', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ tokens: items.map((x) => x.token) }) });
        shareSig = ''; renderShareDraft(); renderShareMine();
        return;
      }
    }
    $('#sharePicker').click();
  }
  $('#sharePicker').addEventListener('change', async (e) => {
    const list = Array.from(e.target.files || []);
    e.target.value = '';
    for (let i = 0; i < list.length; i++) {
      if (list.length > 1) toast(T`Menyiapkan ${i + 1} dari ${list.length}…`);
      try {
        shareMine = await api('/api/share/upload', { method: 'POST', headers: { 'x-name': enc(list[i].name) }, body: list[i] });
      } catch (err) { toast(err.message, 'err'); break; }
    }
    shareSig = ''; renderShareDraft(); renderShareMine();
  });
  $('#shareAdd').addEventListener('click', openShareDlg);
  $('#shareClose').addEventListener('click', () => $('#shareDlg').close());
  $('#shareAddF').addEventListener('click', () => sharePick().catch((err) => toast(err.message, 'err')));
  $('#shareAddT').addEventListener('click', () => { $('#shareTextForm').hidden = false; $('#shareText').focus(); });
  $('#shareTextForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const text = $('#shareText').value.trim();
    if (!text) return;
    try {
      shareMine = await api('/api/share/text', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ text }) });
      $('#shareText').value = '';
      $('#shareTextForm').hidden = true;
      shareSig = ''; renderShareDraft(); renderShareMine();
    } catch (err) { toast(err.message, 'err'); }
  });
  for (const b of $$('.share-dur button')) b.addEventListener('click', () => {
    shareMin = +b.dataset.min;
    for (const x of $$('.share-dur button')) x.setAttribute('aria-pressed', String(x === b));
  });
  $('#shareGo').addEventListener('click', async () => {
    const mode = ($('input[name="shareMode"]:checked') || {}).value || 'trusted';
    try {
      shareMine = await api('/api/share/start', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ mode, minutes: shareMin }) });
      shareEnd = shareMine.left == null ? 0 : Date.now() + shareMine.left * 1000;
      $('#shareDlg').close();
      shareSig = ''; renderShareMine();
      toast(mode === 'code' ? T`Dibagikan · kode ${shareMine.code}` : 'Dibagikan ke sekitar');
    } catch (err) { toast(err.message, 'err'); }
  });
  $('#shareMore').addEventListener('click', async () => {
    try { shareMine = await api('/api/share/extend', { method: 'POST', headers: JSON_HEADERS, body: '{"minutes":10}' }); shareEnd = Date.now() + shareMine.left * 1000; shareSig = ''; renderShareMine(); } catch (err) { toast(err.message, 'err'); }
  });
  $('#shareStop').addEventListener('click', async () => {
    try { shareMine = await api('/api/share/stop', { method: 'POST' }); shareSig = ''; renderShareMine(); toast('Berhenti dibagikan'); } catch (err) { toast(err.message, 'err'); }
  });

  // Penerima: lihat isi, salin teks, unduh
  async function openShareView(s) {
    svPid = s.id;
    svData = null;
    $('#svTitle').textContent = s.name;
    $('#svSub').textContent = [t(MODE_LABEL[s.mode]), leftWords(s.left)].join(' · ');
    $('#svErr').hidden = true;
    $('#svList').replaceChildren();
    $('#svAll').hidden = true;
    $('#svCodeForm').hidden = !(s.need_code && !shareCodes[s.id]);
    if (!$('#shareView').open) $('#shareView').showModal();
    if ($('#svCodeForm').hidden) await loadShareView();
    else { $('#svCode').value = ''; $('#svCode').focus(); }
  }
  async function loadShareView() {
    try {
      svData = await api(`/api/share/peer/${enc(svPid)}?code=${enc(shareCodes[svPid] || '')}`);
    } catch (err) {
      if (err.status === 401 || err.status === 403 || err.status === 429) { delete shareCodes[svPid]; $('#svCodeForm').hidden = false; }
      $('#svErr').textContent = err.message;
      $('#svErr').hidden = false;
      return;
    }
    $('#svCodeForm').hidden = true;
    $('#svErr').hidden = true;
    const files = svData.items.filter((i) => i.kind === 'file');
    $('#svList').replaceChildren(...svData.items.map((it) => it.kind === 'text'
      ? el('div', { class: 'share-txt' }, el('div', { class: 'st-head' }, svgEl(IC_TXT), el('b', { text: t('Teks') }),
        el('button', { class: 'btn small primary', type: 'button', text: t('Salin'), onclick: async () => toast((await copyText(it.text)) ? 'Teks disalin' : 'Gagal menyalin', '') })),
        el('pre', {}, linkify(it.text)))
      : itemRow(it, (svData.have || []).includes(it.id) ? el('span', { class: 'ok small', text: t('✓ Sudah diunduh') }) : iconBtn(IC_DL, t('Unduh'), () => shareFetch(svPid, [it.id])))));
    const left = files.filter((f) => !(svData.have || []).includes(f.id));
    $('#svAll').hidden = !left.length;
    $('#svAll').textContent = left.length === files.length ? T`Unduh semua (${files.length} file)` : T`Unduh sisanya (${left.length} file)`;
    $('#svAll').dataset.ids = left.length === files.length ? '' : left.map((f) => f.id).join(',');
  }
  async function shareFetch(pid, ids) {
    try {
      const j = await api(`/api/share/peer/${enc(pid)}/fetch`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ ids, code: shareCodes[pid] || '' }) });
      toast(T`Mengunduh ke ${pathLabel(j.folder)}`);
      shareSig = '';
      loadShare().catch(() => {});
    } catch (err) { toast(err.message, 'err'); }
  }
  $('#svCodeForm').addEventListener('submit', (e) => {
    e.preventDefault();
    const c = $('#svCode').value.trim();
    if (!/^\d{4}$/.test(c)) { $('#svErr').textContent = t('Kode berisi 4 angka.'); $('#svErr').hidden = false; return; }
    shareCodes[svPid] = c;
    loadShareView();
  });
  $('#svAll').addEventListener('click', () => shareFetch(svPid, ($('#svAll').dataset.ids || '').split(',').filter(Boolean)));
  $('#svClose').addEventListener('click', () => $('#shareView').close());
  $('#recvOpen').addEventListener('click', () => openExplorer(''));
  for (const b of $$('.recv-unk button')) b.addEventListener('click', async () => {
    const on = b.dataset.unk === '1';
    try {
      await api('/api/peers/me', { method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({ accept_unknown: on }) });
      peerData.me.accept_unknown = on; peerSig = ''; renderRecvMe();
      toast(on ? t('Kiriman dari yang belum dikenal akan ditanyakan') : t('Kiriman dari yang belum dikenal ditolak'));
    } catch (err) { toast(err.message, 'err'); }
  });
  setInterval(() => { if (route.type === 'recv' && !document.hidden) { loadRecv().catch(() => {}); loadShare().catch(() => {}); checkPrompts().catch(() => {}); } }, 2000);

  // Kirim: pilih dulu, lalu ketuk (atau tarik ke) perangkat
  var staged = [];
  const kInput = el('input', { type: 'file', multiple: true, hidden: true });
  document.body.append(kInput);
  kInput.addEventListener('change', (e) => { stage(e.target.files); e.target.value = ''; });
  function stage(list) {
    const arr = Array.from(list || []);
    if (!arr.length) return;
    staged = staged.concat(arr);
    renderKirim();
  }
  function renderKirim() {
    if (route.type !== 'kirim') return;
    const total = staged.reduce((n, f) => n + f.size, 0);
    $('#kStaged').classList.toggle('on', staged.length > 0);
    $('#kStagedTx').textContent = staged.length ? T`${staged.length} file dipilih · ${fmtSize(total)}` : t('Pilih file, tarik file ke halaman ini, atau Ctrl+V');
    $('#kClear').hidden = !staged.length;
    // 4.2.4: satu baris per perangkat. HP Tepercaya yang terjangkau dikirimi langsung; yang tidak terjangkau
    // atau HP lama / browser lewat PIN dititipkan (diambil sendiri saat aplikasi / halaman dibuka).
    const sameName = (a, b) => (a || '').trim().toLowerCase() === (b || '').trim().toLowerCase();
    const items = [];
    const usedPins = new Set();
    for (const p of hubPeers) {
      const phone = p.kind === 'phone';
      const pin = phone ? (tgtPhones.find((h) => !h.pc && h.peer && h.peer === p.id) || tgtPhones.find((h) => !h.pc && !h.peer && sameName(h.name, p.name))) : null;
      if (pin) usedPins.add(pin.key);
      const direct = !phone || p.here || p.reach;
      if (phone && !p.paired && !p.here) continue;
      let sub, to, here = !!p.here;
      if (!p.paired) { sub = [osName(p.os), t('belum dikenal · ditanya dulu')].filter(Boolean).join(' · '); to = { peer: p }; }
      else if (direct) { sub = [here ? devStatus(true, 0, false, p.until) : t('Tidak terjangkau · masuk antrean'), phone ? t('masuk Download › DropBridge') : osName(p.os)].filter(Boolean).join(' · '); to = { peer: p }; }
      else if (pin) { here = !!pin.online; sub = devStatus(here, pin.last_seen) + t(' · diambil saat aplikasi HP dibuka'); to = { pin }; }
      else { sub = devStatus(false, p.last_seen) + t(' · kirim saat satu Wi-Fi'); to = null; }
      items.push({ key: 'p:' + p.id, name: p.name, phone, here, seen: p.last_seen || 0, paired: !!p.paired, sub, to });
    }
    for (const h of tgtPhones) {
      if (h.pc || usedPins.has(h.key)) continue;
      items.push({ key: 'h:' + h.key, name: h.name, phone: true, here: !!h.online, seen: h.last_seen || 0, paired: true,
        sub: devStatus(h.online, h.last_seen) + (h.app ? t(' · Aplikasi ') + h.app + t(' · diambil saat aplikasi dibuka') : t(' · Browser · muncul kartu Unduh')), to: { pin: h } });
    }
    items.sort((a, b) => (b.paired - a.paired) || (b.here - a.here) || (b.seen - a.seen));
    // 4.3.3 (papan 71): kotak perangkat; ketuk = jadi tujuan (belum mengirim). Yang terjangkau dulu, "Lainnya…" = semua.
    if (kSel && !items.some((it) => it.key === kSel)) kSel = '';
    if (!kSel) { const first = items.find((it) => it.paired && it.here && it.to) || items.find((it) => it.to); kSel = first ? first.key : ''; }
    const sel = items.find((it) => it.key === kSel);
    const shown = kAll ? items : items.filter((it) => it.here || it.key === kSel);
    const tile = (it, ic, name, sub, onclick, cls) => {
      const b = el('button', { type: 'button', class: 'ktile' + (cls ? ' ' + cls : ''), onclick, title: name + ' · ' + sub }, ic,
        el('b', { text: name }), el('small', { text: sub }));
      if (it && it.key === kSel) b.append(el('span', { class: 'kcheck', text: '✓' }));
      return b;
    };
    const tiles = shown.map((it) => {
      const ic = el('span', { class: 'tgt-ic' + (it.phone ? ' phone' : '') + (it.paired ? '' : ' unk') + (it.here ? '' : ' far') });
      ic.innerHTML = it.phone ? HP_IC : LAP_IC;
      const row = tile(it, ic, it.name, it.paired ? (it.here ? t('siap') : t('Tidak terjangkau · antre')) : t('Belum dikenal · ditanya dulu'),
        () => { kSel = it.key; renderKirim(); }, (it.key === kSel ? 'sel' : '') + (it.paired ? '' : ' unk'));
      row.addEventListener('dragover', (e) => { if (hasFiles(e)) { e.preventDefault(); row.classList.add('drop'); } });
      row.addEventListener('dragleave', () => row.classList.remove('drop'));
      row.addEventListener('drop', (e) => {
        if (!hasFiles(e)) return;
        e.preventDefault(); e.stopPropagation(); row.classList.remove('drop'); dragDepth = 0;
        if (!it.to) { toast(T`${it.name} tidak terjangkau. Kirim saat satu Wi-Fi, atau nyalakan Tailscale.`); return; }
        kSel = it.key; sendFilesTo(it.to, Array.from(e.dataTransfer.files)); renderKirim();
      });
      return row;
    });
    const qi = el('span', { class: 'tgt-ic' }); qi.innerHTML = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/><path d="M14 14h3v3M21 14v7h-7"/></svg>';
    tiles.push(tile(null, qi, t('HP tanpa aplikasi'), t('Teman scan QR'), openShareDlg, 'dash'));
    const mi = el('span', { class: 'tgt-ic' }); mi.textContent = '•••';
    tiles.push(tile(null, mi, kAll ? t('Lebih sedikit') : t('Lainnya…'), kAll ? t('Hanya yang terjangkau') : t('Semua, juga yang tidak terjangkau'), () => { kAll = !kAll; renderKirim(); }, 'dash'));
    $('#kDevs').replaceChildren(...tiles);
    // Kartu tujuan: hanya yang dipilih
    const tIc = el('span', { class: 'tgt-ic' + (sel && sel.phone ? ' phone' : '') }); tIc.innerHTML = sel && sel.phone ? HP_IC : LAP_IC;
    $('#kTgt').replaceChildren(sel
      ? el('div', { class: 'k-tgt-row' }, tIc, el('span', { class: 'hd-tx' }, el('span', { class: 'cap', text: sel.phone ? t('KE HP') : t('KE KOMPUTER') }),
          el('b', { text: sel.name }), el('small', { class: 'muted', text: sel.sub })),
          el('span', { class: 'kchip ' + (sel.paired ? 'ok' : 'warn'), text: sel.paired ? t('Tepercaya') : t('Ditanya dulu') }))
      : el('p', { class: 'muted small', text: t('Tidak ada perangkat DropBridge lain di Wi-Fi ini. Tekan ↻, atau sambungkan lewat tab Perangkat.') }));
    $('#kFolder').hidden = !!(sel && sel.phone);
    if (sel && sel.phone) $('#kTgt').append(el('p', { class: 'muted small', text: t('Masuk Galeri (foto) dan Download › DropBridge di HP itu.') }));
    $('#kGo').hidden = !staged.length || !sel;
    if (sel) $('#kGo').textContent = T`Kirim ${staged.length} file ke ${sel.name}`;
    kItems = items;
  }
  var kSel = '', kAll = false, kItems = [];
  $('#kGo').addEventListener('click', () => {
    const it = kItems.find((x) => x.key === kSel);
    if (!it || !staged.length) return;
    if (!it.to) { toast(T`${it.name} tidak terjangkau. Kirim saat satu Wi-Fi, atau nyalakan Tailscale.`); return; }
    sendFilesTo(it.to, staged); staged = []; renderKirim();
  });
  $('#kShare').addEventListener('click', () => openShareDlg());
  function sendFilesTo(to, files) {
    if (!files.length) return;
    const folder = cleanFolder($('#kFolder').value || '') || '';
    if (to.pin) {
      const h = to.pin;
      setTgt({ t: 'phone', key: h.key, name: h.name, app: h.app });
      enqueue(files, folder);
      toast(T`${files.length} file dititipkan untuk ${h.name}`);
      return;
    }
    const p = to.peer;
    setTgt({ t: 'peer', id: p.id, name: p.name, os: p.os || '', paired: !!p.paired });
    enqueue(files, folder);
    toast(T`${files.length} file ke ${p.name}` + (p.paired ? '' : t(' (penerima ditanya Terima/Tolak)')));
  }
  $('#kPickFile').addEventListener('click', () => pickInto(kInput, stage));
  $('#kPickText').addEventListener('click', () => openText(true));
  $('#kPickPaste').addEventListener('click', async () => {
    try {
      const items = await navigator.clipboard.read();
      const got = [];
      for (const it of items) {
        const type = it.types.find((x) => x.startsWith('image/')) || (it.types.includes('text/plain') ? 'text/plain' : '');
        if (!type) continue;
        const blob = await it.getType(type);
        got.push(new File([blob], type === 'text/plain' ? `teks-${stamp()}.txt` : `tempel-${stamp()}.${(type.split('/')[1] || 'png').replace('jpeg', 'jpg')}`, { type }));
      }
      if (got.length) stage(got); else toast('Papan klip kosong');
    } catch { toast('Tekan Ctrl+V di halaman ini untuk menempel'); }
  });
  $('#kClear').addEventListener('click', () => { staged = []; renderKirim(); });
  // 4.3.5 (papan 81): cari ulang perangkat
  $('#kScan').addEventListener('click', async () => {
    const b = $('#kScan'); if (b.disabled) return;
    b.disabled = true; $('#kScanTx').textContent = t('Mencari perangkat…');
    try { await lapPeers(true); } catch { /* tetap tampilkan yang lama */ }
    b.disabled = false; $('#kScanTx').textContent = ''; renderKirim();
  });

  // ---------- Laptop & aplikasi (4.0): Tepercaya dan Sekitar ----------
  let peerData = { me: {}, trusted: [], nearby: [], prompts: [] };
  let peerSig = '';
  async function loadPeers(fresh) {
    if (!isOnPc || !myLocal) { hubPeers = []; peersAt = 0; return; } // belum tahu sesi: coba lagi di putaran berikut
    peerData = await api('/api/peers' + (fresh ? '?fresh=1' : ''));
    hubPeers = [...peerData.trusted.map((t) => ({ ...t, paired: true })), ...peerData.nearby.map((n) => ({ ...n, paired: false, here: true }))];
    renderPcPick();
    if (route.type === 'more') renderPeers();
  }

  const GRANT_LABEL = [['auto_accept', t('Kirim tanpa ditanya')], ['choose_folder', t('Pilih folder tujuan')], ['view', t('Lihat isi folder')],
    ['download', t('Unduh file')], ['mkdir', t('Buat folder')], ['manage', t('Kelola (pindah, ganti nama, hapus)')]];
  const openGrants = new Set();

  // HP lewat PIN yang sama dengan HP Tepercaya (nama sama, lewat aplikasi): satu baris saja
  // 4.2.7: dicocokkan lewat id aplikasi HP; nama hanya untuk aplikasi lama yang belum mengirim id
  const pinFor = (p) => p.kind === 'phone' ? (hubDevs.find((v) => !v.local && !v.pending && !v.pc && v.peer && v.peer === p.id)
    || hubDevs.find((v) => !v.local && !v.pending && !v.pc && v.app && !v.peer && (v.name || '').trim().toLowerCase() === (p.name || '').trim().toLowerCase())) : null;

  function roleChip(v) {
    if (!myLocal) return el('span', { class: 'role-chip ' + v.role, text: roleName(v.role) });
    return el('button', {
      class: 'role-chip ' + v.role, type: 'button', text: roleName(v.role),
      title: t('Ketuk untuk mengubah hak'), 'aria-label': t('Hak: ') + roleName(v.role) + t('. Ketuk untuk mengubah.'),
      onclick: async () => {
        if (v.guest) { setRole(v, GUEST_ROLES[(GUEST_ROLES.indexOf(v.role) + 1) % 3], renderDevices); return; }
        const to = v.role === 'full' ? 'send' : 'full';
        if (!confirm(T`Ubah hak ${v.name} menjadi "${roleName(to)}"?`)) return;
        setRole(v, to, renderDevices);
      },
    });
  }

  async function dropPin(v, quiet) {
    try { await api('/api/devices/' + v.id, { method: 'DELETE' }); if (!quiet) toast('Perangkat diputuskan'); updateDevCount(); }
    catch (err) { toast(err.message, 'err'); }
  }

  /** Baris perangkat Tepercaya / Sekitar (lewat aplikasi), digabung dengan sesi PIN-nya bila ada. */
  function peerRow(p) {
    const phone = p.kind === 'phone';
    const v = p.paired ? pinFor(p) : null;
    const here = !!p.here || !!(v && v.online);
    const seen = Math.max(p.last_seen || 0, v ? v.last_seen || 0 : 0);
    const ic = el('span', { class: 'tgt-ic' + (phone ? ' phone' : '') + (p.paired ? '' : ' unk') });
    ic.innerHTML = phone ? HP_IC : LAP_IC;
    const sub = p.paired
      ? [devStatus(here, seen, v && v.tailscale, p.here && p.until), phone ? (v ? t('Aplikasi ') + v.app : t('Aplikasi HP')) : osName(p.os)].filter(Boolean).join(' · ')
      : [osName(p.os), p.addr, p.app ? 'versi ' + p.app : ''].filter(Boolean).join(' · ');
    const acts = el('span', { class: 'peer-acts' },
      p.queue ? el('span', { class: 'q-chip', text: p.queue + t(' antre') }) : '',
      v ? roleChip(v) : '',
      el('button', { class: 'btn small primary', type: 'button', text: t('Kirim'), onclick: () => sendToPeer(p, p.name) }),
      p.paired && !phone ? el('button', { class: 'btn small', type: 'button', text: t('Lihat isi'), onclick: () => openPeerView(p) }) : '',
      p.paired
        ? el('button', { class: 'btn small ghost', type: 'button', text: t('Hak'), 'aria-expanded': String(openGrants.has(p.id)), onclick: () => { if (openGrants.has(p.id)) openGrants.delete(p.id); else openGrants.add(p.id); peerSig = ''; renderPeers(); } })
        : el('button', { class: 'btn small', type: 'button', text: t('Sambung'), onclick: () => startPair(p) }),
      p.paired ? el('button', { class: 'btn small danger', type: 'button', text: t('Putus'), onclick: async () => { if (await forgetPeer(p) && v) await dropPin(v, true); } }) : '');
    const row = el('div', { class: 'dev-row peer-row' + (p.paired && !here ? ' far' : '') }, ic,
      el('span', { class: 'hd-tx' }, el('b', { text: p.name }), el('small', { class: 'muted', text: sub })), acts);
    if (!p.paired || !openGrants.has(p.id)) return row;
    const box = el('div', { class: 'peer-grants' },
      el('p', { class: 'muted small', text: T`Yang boleh dilakukan ${p.name} di komputer ini:` }),
      ...GRANT_LABEL.map(([k, label]) => el('label', {}, el('input', { type: 'checkbox', checked: !!p.grants[k], onchange: (e) => setGrant(p, k, e.target.checked) }), ' ' + label)));
    return el('div', { class: 'peer-wrap' }, row, box);
  }

  /** Baris HP / browser / laptop tamu yang masuk lewat PIN dan belum punya baris Tepercaya. */
  function pinRow(v) {
    const ic = el('span', { class: 'tgt-ic' + (v.pc ? '' : ' phone') });
    ic.innerHTML = v.pc ? LAP_IC : HP_IC;
    const sub = [devStatus(v.online, v.last_seen, v.tailscale), v.app ? t('Aplikasi ') + v.app + t(' · lewat PIN') : v.pc ? t('Komputer tamu') : t('Browser · lewat PIN')].join(' · ');
    const acts = el('span', { class: 'peer-acts' }, roleChip(v),
      myLocal && !v.current ? el('button', { class: 'btn small danger', type: 'button', text: t('Putus'), onclick: async () => {
        if (!confirm(T`Putuskan ${v.name}? Untuk terhubung lagi, HP itu perlu PIN dan izin dari komputer ini.`)) return;
        await dropPin(v); renderDevices();
      } }) : '');
    return el('div', { class: 'dev-row peer-row' + (v.online ? '' : ' far') + (appOld(v.app) ? ' dev-old' : '') }, ic,
      el('span', { class: 'hd-tx' }, el('b', { text: v.name + (v.current ? t(' (perangkat ini)') : '') }), el('small', { class: 'muted', text: sub }),
        appOld(v.app) ? el('small', { class: 'dev-old-note', text: T`Versi lama. Perbarui ke ${android.version} lewat kartu Aplikasi Android.` }) : ''), acts);
  }

  // 4.2.5: Perangkat = hanya yang terjangkau; Kelola perangkat (#/perangkat/kelola) = semua tepercaya + HP lewat PIN
  function renderPeers() {
    const kelola = route.type === 'more' && route.name === 'kelola';
    const sig = JSON.stringify([kelola, peerData.me, peerData.trusted, peerData.nearby, [...openGrants], hubDevs.map((v) => [v.id, v.online, v.role, v.name])]);
    if (sig === peerSig) return;
    peerSig = sig;
    $('#devNote').hidden = myLocal;
    $('#devOthers').hidden = !myLocal || !kelola;
    for (const [id, on] of [['#peerTitle', true], ['#kelolaBack', kelola], ['#peerHint', !kelola], ['#kelolaHint', kelola], ['#nearPart', !kelola], ['#kelolaLink', !kelola], ['#peerAddrForm', !kelola]]) $(id).hidden = !on;
    $('#peerTitle').textContent = kelola ? t('Kelola perangkat') : t('Di sekitar');
    const tr = hubPeers.filter((p) => p.paired);
    const nb = hubPeers.filter((p) => !p.paired);
    const used = new Set(tr.map(pinFor).filter(Boolean).map((v) => v.id));
    const items = [
      ...tr.map((p) => { const v = pinFor(p); return { here: !!p.here || !!(v && v.online), seen: Math.max(p.last_seen || 0, v ? v.last_seen || 0 : 0), node: peerRow(p) }; }),
      ...hubDevs.filter((v) => !v.local && !v.pending && !used.has(v.id)).map((v) => ({ here: !!v.online, seen: v.last_seen || 0, node: pinRow(v) })),
    ].sort((a, b) => (b.here - a.here) || (b.seen - a.seen));
    const shown = kelola ? items : items.filter((x) => x.here);
    $('#kelolaCount').textContent = T`Kelola perangkat (${items.length})`;
    $('#trustedCap').textContent = kelola ? T`TEPERCAYA · ${items.length}` : t('TEPERCAYA');
    const empty = kelola ? t('Belum ada. Sambungkan komputer atau HP di halaman Perangkat.')
      : items.length ? t('Tidak ada perangkat tepercaya yang terjangkau sekarang. Semuanya ada di Kelola perangkat.') : t('Belum ada. Sambungkan komputer atau HP di bawah supaya kiriman langsung diterima.');
    $('#peerTrusted').replaceChildren(...(shown.length ? shown.map((x) => x.node) : [el('p', { class: 'muted small', text: empty })]));
    $('#peerNearby').replaceChildren(...(nb.length ? nb.map(peerRow) : [el('p', { class: 'muted small', text: isOnPc && myLocal ? t('Tidak ada DropBridge lain di Wi-Fi ini. Tekan ↻, atau isi alamatnya.') : t('Hanya terlihat di komputer itu sendiri.') })]));
  }

  async function setGrant(p, k, on) {
    try {
      const r = await api('/api/peers/' + enc(p.id), { method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({ grants: { [k]: on } }) });
      p.grants = r.grants;
      toast('Hak ' + p.name + ' diperbarui');
      await loadPeers(false);
    } catch (err) { toast(err.message, 'err'); }
  }

  async function forgetPeer(p) {
    if (!confirm(T`Putus dengan ${p.name}? Antrean ke sana dibatalkan. Untuk tersambung lagi perlu kode sambung baru.`)) return false;
    try {
      const r = await api('/api/peers/' + enc(p.id), { method: 'DELETE' });
      toast(r.told ? t('Diputus di kedua sisi') : T`Diputus di sini. ${p.name} sedang tidak terjangkau.`);
      if (tgt.t === 'peer' && tgt.id === p.id) setTgt({ t: 'self' });
      peerSig = '';
      await loadPeers(false);
      renderHub();
      return true;
    } catch (err) { toast(err.message, 'err'); return false; }
  }

  // 4.2.3: nama laptop hanya diganti di halaman Terima
  $('#recvRename').addEventListener('click', async () => {
    const name = prompt('Nama komputer ini bagi perangkat lain:', peerData.me.name || '');
    if (name == null) return;
    try { await api('/api/peers/me', { method: 'PATCH', headers: JSON_HEADERS, body: JSON.stringify({ name }) }); peerSig = ''; await loadPeers(false); renderRecvMe(); }
    catch (err) { toast(err.message, 'err'); }
  });
  $('#peerAddrForm').addEventListener('submit', (e) => {
    e.preventDefault();
    const addr = $('#peerAddr').value.trim();
    if (!addr) { $('#peerAddr').focus(); return; }
    startPair({ manual: true, addr, name: addr });
  });


  // Lihat isi perangkat Tepercaya. 4.3.9 (papan 96–97): pola tab File — kotak folder, kotak file, cari, urutkan, kotak/daftar
  const gv = { p: null, folder: '', folders: [], files: [] };
  const gvUrl = (f, thumb) => '/api/peers/download?id=' + enc(gv.p.id) + '&folder=' + enc(gv.folder) + '&name=' + enc(f.name) + (thumb ? '&thumb=1' : '');
  // 4.3.10 (papan 100): tab File — buka file dari komputer lain (hanya yang terjangkau). Tujuan Kirim tidak berubah.
  const viewablePcs = () => hubPeers.filter((p) => p.paired && p.here && p.kind !== 'phone');
  function renderPcPick() {
    const b = $('#fPc');
    if (b) b.hidden = !myLocal || !viewablePcs().length;
  }
  function openPcPick() {
    const list = viewablePcs();
    const row = (name, sub, sel, onclick) => el('li', {}, el('button', { type: 'button', class: 'pc-row' + (sel ? ' sel' : ''), 'aria-current': sel ? 'true' : null, onclick },
      Object.assign(el('span', { class: 'tgt-ic' }), { innerHTML: LAP_IC }), el('span', { class: 'stx' }, el('b', { text: name }), el('small', { class: 'muted', text: sub })), sel ? el('span', { class: 'pc-check', text: '✓' }) : ''));
    $('#pcList').replaceChildren(row(pcName || t('Komputer ini'), t('Komputer ini'), true, () => $('#pcDlg').close()),
      ...list.map((p) => row(p.name, osName(p.os) || t('Wi-Fi ini'), false, () => { $('#pcDlg').close(); openPeerView(p); })));
    $('#pcDlg').showModal();
  }
  $('#fPc').addEventListener('click', openPcPick);
  $('#pcClose').addEventListener('click', () => $('#pcDlg').close());
  $('#pcDlg').addEventListener('click', (e) => { if (e.target.id === 'pcDlg') e.target.close(); });

  async function openPeerView(p, folder = '') {
    if (gv.p && gv.p.id !== p.id) $('#gViewSearch').value = '';
    gv.p = p; gv.folder = folder;
    $('#gViewTitle').textContent = t('Isi ') + p.name;
    $('#gViewSub').textContent = '';
    const msg = $('#gViewMsg');
    msg.hidden = true;
    $('#gViewFolders').replaceChildren();
    $('#gViewList').replaceChildren(el('p', { class: 'muted small', text: t('Memuat…') }));
    $('#gViewFolderCap').hidden = $('#gViewFileCap').hidden = true;
    renderGvCrumbs();
    if (!$('#gView').open) $('#gView').showModal();
    try {
      const [fd, fs] = await Promise.all([api('/api/peers/folders?id=' + enc(p.id)), api('/api/peers/files?id=' + enc(p.id) + '&folder=' + enc(folder))]);
      if (gv.p !== p || gv.folder !== folder) return; // sudah pindah folder
      gv.folders = fd.folders || []; gv.files = fs.files || [];
      renderGv();
    } catch (e) { $('#gViewList').replaceChildren(); msg.textContent = e.message; msg.hidden = false; }
  }
  function renderGvCrumbs() {
    const nav = $('#gViewCrumbs');
    nav.replaceChildren(el('a', { href: '#', text: gv.p.name, onclick: (e) => { e.preventDefault(); openPeerView(gv.p, ''); } }));
    if (!gv.folder) { nav.firstChild.className = 'here'; return; }
    const parts = gv.folder.split('/');
    parts.forEach((x, i) => {
      nav.append(el('span', { 'aria-hidden': 'true', text: '›' }));
      const path = parts.slice(0, i + 1).join('/');
      nav.append(i === parts.length - 1 ? el('span', { class: 'here', text: x }) : el('a', { href: '#', text: x, onclick: (e) => { e.preventDefault(); openPeerView(gv.p, path); } }));
    });
  }
  function renderGv() {
    const q = $('#gViewSearch').value.trim().toLowerCase();
    const subs = sortBy(gv.folders.filter((x) => (x.parent || '') === gv.folder && (!q || x.name.toLowerCase().includes(q))), pref.folderSort);
    const files = sortBy(gv.files.filter((f) => !q || f.name.toLowerCase().includes(q)), pref.fileSort);
    const total = gv.files.reduce((n, f) => n + (f.size || 0), 0);
    $('#gViewSub').textContent = (subs.length ? T`${subs.length} folder · ` : '') + T`${gv.files.length} file · ${fmtSize(total)}`;
    const fl = $('#gViewFolders');
    fl.classList.toggle('grid-view', pref.fileView === 'grid');  // lembar ini: satu pilihan kotak/daftar untuk folder dan file
    fl.replaceChildren(...subs.map((f) => {
      const sub = (f.subs ? T`${f.subs} folder · ` : '') + T`${f.count} file · ${fmtSize(f.size)}` + (f.modified ? ' · ' + fmtTime(f.modified) : '');
      return el('li', { class: 'frow' }, el('a', { class: 'frow-main', href: '#', onclick: (e) => { e.preventDefault(); openPeerView(gv.p, f.name); } },
        el('span', { class: 'fic' }, svg(IC.folder)),
        el('span', { class: 'meta' }, el('span', { class: 'name', text: f.label || labelOf(f.name) }), el('span', { class: 'sub', text: sub }))));
    }));
    fl.hidden = !subs.length;
    $('#gViewFolderCap').hidden = !subs.length;
    $('#gViewFolderN').textContent = T`FOLDER · ${subs.length}`;
    $('#gViewFileCap').hidden = !files.length;
    $('#gViewFileN').textContent = T`FILE · ${files.length}`;
    const zip = $('#gViewZip');
    zip.hidden = !gv.folder || !gv.files.length;
    if (gv.folder) { zip.href = '/api/peers/zip?id=' + enc(gv.p.id) + '&folder=' + enc(gv.folder); zip.download = labelOf(gv.folder) + '.zip'; }
    const grid = $('#gViewList');
    const asList = pref.fileView === 'list';
    grid.classList.toggle('list-view', asList);
    grid.replaceChildren(...files.map((f) => {
      const badge = () => el('span', { class: 'ext big', 'data-kind': f.kind, text: extOf(f.name) });
      const pic = el('span', { class: 'pic' });
      if (f.thumb) {
        const img = el('img', { class: 'thumb', loading: 'lazy', alt: '', src: gvUrl(f, true) });
        img.addEventListener('error', () => img.replaceWith(badge()), { once: true });
        pic.append(img);
      } else pic.append(badge());
      const main = el('a', { class: 'tile-main', href: gvUrl(f), download: f.name, title: t('Unduh') + ' ' + f.name, 'aria-label': t('Unduh') + ' ' + f.name }, pic);
      if (asList) main.append(el('span', { class: 'meta' }, el('span', { class: 'name', text: f.name }), el('span', { class: 'sub', text: fmtSize(f.size) + (f.modified ? ' · ' + fmtTime(f.modified) : '') })));
      else main.append(el('span', { class: 'tile-name', text: f.name }));
      const dl = el('a', { class: 'dots gv-dl', href: gvUrl(f), download: f.name, 'aria-label': t('Unduh') + ' ' + f.name, title: t('Unduh') }, svg(IC.down));
      return el('div', { class: 'tile' + (f.thumb && !asList ? ' has-thumb' : '') }, main, dl);
    }));
    if (!subs.length && !files.length) {
      grid.replaceChildren(el('div', { class: 'empty', text: q ? t('Tidak ada yang cocok.') : t('Folder ini kosong.') }));
    }
    $('#gViewAsList').setAttribute('aria-pressed', asList);
    $('#gViewAsGrid').setAttribute('aria-pressed', !asList);
  }
  $('#gViewSort').replaceChildren(...SORTS.folder.map(([k, label]) => el('option', { value: k, text: label })));
  $('#gViewSort').value = pref.fileSort;
  $('#gViewSort').addEventListener('change', (e) => { pref.fileSort = pref.folderSort = e.target.value; store.set('db_gsort', pref.fileSort); store.set('db_fsort', pref.folderSort); renderGv(); });
  $('#gViewSearch').addEventListener('input', () => gv.p && renderGv());
  const gvView = (v) => { pref.fileView = pref.folderView = v; store.set('db_gview', v); store.set('db_allview', v); renderGv(); };
  $('#gViewAsList').addEventListener('click', () => gvView('list'));
  $('#gViewAsGrid').addEventListener('click', () => gvView('grid'));
  $('#gViewClose').addEventListener('click', () => $('#gView').close());

  // Permintaan dari perangkat lain: sambung (kode) atau kiriman dari yang belum dikenal (Terima/Tolak)
  let askNow = null;
  const askSeen = new Set();
  async function checkPrompts() {
    if (!isOnPc || !myLocal) return;
    const d = await api('/api/peers/prompts');
    const list = d.prompts || [];
    if (askNow && !list.some((x) => x.id === askNow.id)) { askNow = null; if ($('#askDlg').open) $('#askDlg').close(); }
    recvAsks = list;
    if (route.type === 'recv') { renderRecvAsks(); return; } // di halaman Terima: tampil sebagai kartu
    const next = list.find((x) => !askSeen.has(x.id));
    if (!next || $('#askDlg').open || $('#approveDlg').open) return;
    askSeen.add(next.id);
    openAsk(next);
  }
  function openAsk(a) {
    askNow = a;
    const pair = a.kind === 'pair';
    const who = a.from.name + (a.from.os ? ' · ' + osName(a.from.os) : '');
    $('#askTitle').textContent = pair ? T`${a.from.name} ingin tersambung` : T`${a.from.name} ingin mengirim`;
    $('#askSub').textContent = pair ? T`Cocokkan kode ini dengan yang tampil di ${who}.` : a.text && !a.count ? t('Teks') + t(' · belum dikenal')
      : T`${a.count} file · ${fmtSize(a.total)} · belum dikenal · disimpan ke ${pathLabel(a.folder)}`;
    $('#askCode').hidden = !pair;
    $('#askCode').replaceChildren(...(pair ? a.code.split('').map((c) => el('span', { text: c })) : []));
    $('#askFiles').replaceChildren(...(pair ? [] : [...(a.files || []).map((f) => el('li', {}, el('span', { text: f.name }), el('span', { class: 'muted', text: fmtSize(f.size) }))),
      ...(a.count > (a.files || []).length ? [el('li', { class: 'muted', text: T`+ ${a.count - a.files.length} file lain` })] : []),
      ...(a.text ? [el('li', { class: 'ask-text', text: a.text })] : [])]));
    $('#askGrants').hidden = !pair;
    $('#askGrants').replaceChildren(...(pair ? [el('p', { class: 'muted small', text: T`Yang boleh dilakukan ${a.from.name} di komputer ini (bisa diubah nanti):` }),
      ...GRANT_LABEL.map(([k, label]) => el('label', {}, el('input', { type: 'checkbox', 'data-g': k, checked: k !== 'manage' }), ' ' + label))] : []));
    $('#askYes').textContent = pair ? t('Sambung') : t('Terima');
    $('#askDlg').showModal();
  }
  async function answerAsk(accept) {
    const a = askNow;
    if (!a) return;
    const grants = {};
    for (const c of $$('#askGrants input[data-g]')) grants[c.dataset.g] = c.checked;
    try {
      await api('/api/peers/prompts/' + enc(a.id), { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ accept, grants }) });
      toast(accept ? (a.kind === 'pair' ? t('Tersambung dengan ') + a.from.name : t('Diterima')) : t('Ditolak'));
      if (a.kind === 'pair' && accept) { peerSig = ''; loadPeers(false).catch(() => {}); }
    } catch (err) { toast(err.message, 'err'); }
    askNow = null;
    $('#askDlg').close();
    checkPrompts().catch(() => {});
  }
  $('#askForm').addEventListener('submit', (e) => { e.preventDefault(); answerAsk(true); });
  $('#askNo').addEventListener('click', () => answerAsk(false));

  // Jadikan perangkat itu tujuan kirim, lalu ke halaman Kirim
  async function sendToPeer(x, name) {
    setTgt({ t: 'peer', id: x.id, name, os: x.os || '', paired: !!x.paired });
    location.hash = lapMode() ? '#/kirim' : '#/';
    toast('Tujuan: ' + name + (x.paired ? '' : t(' (penerima akan ditanya Terima/Tolak)')));
  }

  // Kartu "ingin terhubung" di samping peta (hanya laptop ini yang bisa menjawab)
  function renderPendingCards() {
    const box = $('#hubPending');
    const list = myLocal ? hubDevs.filter((v) => v.pending) : [];
    box.replaceChildren(...list.map((v) => el('section', { class: 'card pend-card' },
      (() => { const b = el('span', { class: 'tgt-ic phone' }); b.innerHTML = HP_IC; return b; })(),
      el('span', { class: 'hd-tx' }, el('b', { text: T`${v.name} ingin tersambung` }), el('small', { class: 'muted', text: t('PIN benar · otomatis ditolak ') + mmss(v.wait || 0) })),
      el('button', { class: 'btn small', type: 'button', text: t('Tolak'), onclick: () => answer(v, false) }),
      el('button', { class: 'btn small primary', type: 'button', text: t('Izinkan…'), onclick: () => openApprove(v) }))));
  }

  // ---------- Izin HP baru (hanya di PC ini) ----------
  let apDev = null;
  let apRole = 'send';
  let apTimer = 0;
  let pendingTimer = 0;
  const apShown = new Set();
  const mmss = (n) => Math.floor(n / 60) + ':' + String(n % 60).padStart(2, '0');

  function startPendingWatch() {
    if (pendingTimer) return;
    const tick = async () => {
      if (!loggedIn || !myLocal) return;
      try {
        const d = await api('/api/devices/pending');
        const next = (d.pending || [])[0];
        // Munculkan sekali per permintaan; kalau ditutup, jawab lewat kartu di Ekosistem
        if (next && !$('#approveDlg').open && !apShown.has(next.id)) { apShown.add(next.id); openApprove(next); }
        if (!next && $('#approveDlg').open) $('#approveDlg').close();
        if (route.type === 'more') loadHub().catch(() => {});
      } catch { /* abaikan */ }
      checkPrompts().catch(() => {});
    };
    tick();
    pendingTimer = setInterval(tick, 2500);
  }

  function setApRole(r) {
    apRole = r;
    for (const b of $$('.ap-roles button')) b.setAttribute('aria-checked', String(b.dataset.role === r));
  }
  for (const b of $$('.ap-roles button')) b.addEventListener('click', () => setApRole(b.dataset.role));

  function openApprove(v) {
    apDev = v;
    setApRole('send');
    $('#apSub').textContent = [v.name, v.name === v.kind ? '' : v.kind, v.ip, t('PIN benar')].filter(Boolean).join(' · ');
    let left = v.wait || 120;
    $('#apLeft').textContent = mmss(left);
    clearInterval(apTimer);
    apTimer = setInterval(() => {
      left = Math.max(0, left - 1);
      $('#apLeft').textContent = mmss(left);
      if (!left) { clearInterval(apTimer); if ($('#approveDlg').open) $('#approveDlg').close(); }
    }, 1000);
    if (!$('#approveDlg').open) $('#approveDlg').showModal();
    $('#apAllow').focus();
  }

  async function answer(v, allow) {
    try {
      if (allow) await api('/api/devices/' + v.id + '/approve', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ role: apRole }) });
      else await api('/api/devices/' + v.id + '/reject', { method: 'POST' });
      toast(allow ? T`${v.name} diizinkan (${roleName(apRole)})` : T`${v.name} ditolak`);
    } catch (err) { toast(err.message, 'err'); }
    clearInterval(apTimer);
    if ($('#approveDlg').open) $('#approveDlg').close();
    apDev = null;
    updateDevCount();
    if (route.type === 'more') loadHub().catch(() => {});
  }
  $('#apAllow').addEventListener('click', () => { if (apDev) answer(apDev, true); });
  $('#apReject').addEventListener('click', () => { if (apDev) answer(apDev, false); });
  $('#approveDlg').addEventListener('cancel', (e) => { e.preventDefault(); if (apDev) answer(apDev, false); });

  $('#approveChk').addEventListener('change', async (e) => {
    try { await api('/api/settings/approve', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ on: e.target.checked }) }); }
    catch (err) { toast(err.message, 'err'); e.target.checked = !e.target.checked; }
  });

  $('#pinBtn').addEventListener('click', async () => {
    if (!confirm(t('Ganti PIN dengan angka acak baru?\n\nHP yang sudah terhubung tetap terhubung. HP baru memakai PIN baru.'))) return;
    try {
      const r = await api('/api/pin', { method: 'POST', headers: JSON_HEADERS, body: '{}' });
      toast('PIN baru: ' + r.pin);
      $('#pinNow').textContent = String(r.pin).replace(/^(\d{3})(\d{3})$/, '$1 $2');
      $('#pinHub').textContent = $('#pinNow').textContent;
      renderAddr();
    } catch (err) { toast(err.message, 'err'); }
  });

  $('#renameBtn').addEventListener('click', openName);
  $('#devOthers').addEventListener('click', async () => {
    if (!confirm(t('Putuskan semua HP? Untuk terhubung lagi, mereka perlu PIN dan izin dari komputer ini.'))) return;
    try { const r = await api('/api/devices/revoke-others', { method: 'POST' }); toast(r.revoked + t(' perangkat diputuskan')); loadHub().catch(() => {}); updateDevCount(); }
    catch (err) { toast(err.message, 'err'); }
  });
  setInterval(() => { if (loggedIn && !document.hidden) updateDevCount(); }, 15000);

  $('#loginForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const pin = $('#pin').value.trim();
    if (!pin) return;
    try {
      $('#pin').value = '';
      await doLogin(pin);
    } catch (err) {
      $('#loginError').textContent = err.message;
      $('#pin').select();
    }
  });

  // Kode perangkat tetap: PC mengingat izin perangkat ini, jadi login ulang tidak perlu izin lagi
  function deviceId() {
    let id = store.get('db_devid');
    if (!id) { id = 'w' + Math.random().toString(36).slice(2) + Date.now().toString(36); store.set('db_devid', id); }
    return id;
  }

  async function doLogin(pin) {
    const r = await api('/api/login', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ pin, name: store.get('db_devname'), device: deviceId(), key: store.get('db_key') || '' }) });
    if (r.key) store.set('db_key', r.key);
    if (r.pending) waitApproval(); else showApp();
  }

  let waitTimer = 0;
  function waitApproval() {
    loggedIn = false;
    $('#app').hidden = true;
    $('#login').hidden = false;
    $('#loginForm').hidden = true;
    $('#waitBox').hidden = false;
    clearInterval(waitTimer);
    const stop = (msg) => {
      clearInterval(waitTimer);
      $('#waitBox').hidden = true;
      $('#loginForm').hidden = false;
      showLogin();
      if (msg) $('#loginError').textContent = msg;
    };
    const poll = async () => {
      try {
        const r = await fetch('/api/session', { credentials: 'same-origin' });
        if (r.status === 401) {
          let d = {}; try { d = await r.json(); } catch { /* abaikan */ }
          stop(typeof d.detail === 'string' && d.detail !== 'Belum login.' ? t(d.detail) : t('Waktu tunggu habis. Masukkan PIN lagi.'));
          return;
        }
        const d = await r.json();
        if (!d.pending) { clearInterval(waitTimer); $('#waitBox').hidden = true; $('#loginForm').hidden = false; showApp(); return; }
        $('#waitLeft').textContent = mmss(d.wait || 0);
      } catch { /* jaringan: coba lagi */ }
    };
    poll();
    waitTimer = setInterval(poll, 2000);
    $('#waitCancel').onclick = async () => {
      try { await fetch('/api/logout', { method: 'POST', credentials: 'same-origin' }); } catch { /* abaikan */ }
      stop('');
    };
  }

  $('#logout').addEventListener('click', async () => {
    try { await fetch('/api/logout', { method: 'POST', credentials: 'same-origin' }); } catch { /* abaikan */ }
    showLogin();
  });

  document.addEventListener('visibilitychange', () => { if (!document.hidden && loggedIn) refresh(); });

  (async function init() {
    const last = store.get('db_target');
    if (last) $('#folderInput').value = last;
    await loadInfo();
    const qpin = new URLSearchParams(location.search).get('pin');
    if (qpin) {
      // Dibuka dari kode QR di PC: hapus PIN dari alamat, lalu masuk otomatis.
      history.replaceState(null, '', location.pathname + location.hash);
      try {
        await doLogin(qpin.trim());
        return;
      } catch { /* lanjut ke login biasa */ }
    }
    try {
      const r = await fetch('/api/session', { credentials: 'same-origin' });
      if (r.ok) { const d = await r.json(); if (d.pending) waitApproval(); else showApp(); } else showLogin();
    } catch {
      showLogin();
      $('#loginError').textContent = t('Tidak bisa terhubung ke komputer. Cek Wi-Fi dan alamatnya.');
    }
  })();
})();
