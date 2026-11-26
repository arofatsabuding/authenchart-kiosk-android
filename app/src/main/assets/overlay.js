// overlay.js (ฉบับ Android) — ดัดแปลงจาก py-kiosk-windows/overlay.js (ข้อความอัปเดตเป็นแบบ Android)
// - แตะด้านบนกลางจอ -> เมนู: ตั้งค่า / ยกเลิกเต็มจอ / ย่อโปรแกรม / กลับหน้าแรก / ปิดโปรแกรม
// - Ctrl+Shift+Q -> เปิดเมนูเหมือนกัน
// - กันซูม (ถ้าเปิด zoom_disabled)
// ใช้ Shadow DOM + constructable stylesheet: CSS ของหน้าเว็บไม่ตีกับเมนู และไม่โดน CSP ของหน้าเว็บบล็อก
(function kioskOverlay() {
  'use strict';
  var OPTS = __KIOSK_OPTS__;
  if (document.getElementById('__kiosk_host')) return;
  if (!document.body) { document.addEventListener('DOMContentLoaded', kioskOverlay); return; }

  function api() { return (window.pywebview && window.pywebview.api) || null; }
  function goHome() {
    var a = api(); if (!a) return;
    a.get_home_url().then(function (u) { if (u) window.location.href = u; });
  }

  // ---------------------------------------------------------------- กันซูม
  if (OPTS.zoom_disabled && !window.__kioskZoomGuard) {
    window.__kioskZoomGuard = true;
    window.addEventListener('wheel', function (e) { if (e.ctrlKey) e.preventDefault(); }, { passive: false });
    window.addEventListener('keydown', function (e) {
      if (e.ctrlKey && ['+', '-', '=', '0'].indexOf(e.key) >= 0) e.preventDefault();
    }, true);
    document.addEventListener('gesturestart', function (e) { e.preventDefault(); });
  }

  // ---------------------------------------------------------------- DOM
  var host = document.createElement('div');
  host.id = '__kiosk_host';
  host.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:2147483647;';
  document.documentElement.appendChild(host);
  var root = host.attachShadow({ mode: 'closed' });

  var css = new CSSStyleSheet();
  css.replaceSync([
    ':host{all:initial}',
    '*{box-sizing:border-box;font-family:"Segoe UI","Leelawadee UI",Tahoma,sans-serif}',
    '.hot{position:fixed;top:0;left:50%;transform:translateX(-50%);width:120px;height:48px;pointer-events:auto;cursor:default;',
    '  background:transparent;-webkit-tap-highlight-color:transparent}',
    '.backdrop{position:fixed;inset:0;background:rgba(15,23,42,.45);pointer-events:auto;display:none}',
    '.backdrop.show{display:block}',
    '.panel{position:fixed;top:16px;left:50%;transform:translateX(-50%);width:min(380px,calc(100vw - 32px));background:#fff;color:#0f172a;',
    '  border-radius:14px;box-shadow:0 20px 50px rgba(0,0,0,.3);padding:18px;pointer-events:auto;display:none}',
    '.panel.show{display:block}',
    '.panel.center{top:50%;left:50%;right:auto;transform:translate(-50%,-50%);width:min(520px,calc(100vw - 32px))}',
    'h2{margin:0 0 12px;font-size:18px;font-weight:600}',
    '.btn{display:flex;align-items:center;gap:10px;width:100%;min-height:52px;margin:6px 0;padding:0 16px;',
    '  border:1px solid #e2e8f0;border-radius:10px;background:#f8fafc;color:#0f172a;font-size:17px;cursor:pointer;text-align:left}',
    '.btn:active{background:#e2e8f0}',
    '.btn.update{background:#ecfdf5;border-color:#6ee7b7;color:#047857;font-weight:600}',
    '.info{font-size:15px;color:#334155;line-height:1.5;margin:4px 0 8px}',
    '.btn.danger{background:#fef2f2;border-color:#fecaca;color:#b91c1c}',
    '.btn.primary{background:#0f766e;border-color:#0f766e;color:#fff;justify-content:center}',
    '.btn.ghost{background:#fff;justify-content:center}',
    '.row{display:flex;gap:8px}.row .btn{flex:1}',
    'label{display:block;font-size:14px;color:#475569;margin:12px 0 4px}',
    'input[type=text],input[type=password]{width:100%;height:46px;padding:0 12px;border:1px solid #cbd5e1;',
    '  border-radius:8px;font-size:16px;color:#0f172a;background:#fff}',
    '.check{display:flex;align-items:center;gap:10px;margin:12px 0 0;font-size:15px;color:#0f172a}',
    '.check input{width:22px;height:22px}',
    '.msg{min-height:20px;margin-top:8px;font-size:14px;color:#b91c1c}',
    '.ver{margin-top:10px;font-size:12px;color:#94a3b8;text-align:right}'
  ].join('\n'));
  root.adoptedStyleSheets = [css];

  function el(tag, attrs, children) {
    var e = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') e.textContent = attrs[k];
      else if (k === 'onclick') e.addEventListener('click', attrs[k]);
      else e.setAttribute(k, attrs[k]);
    });
    (children || []).forEach(function (c) { e.appendChild(c); });
    return e;
  }

  var hot = el('div', { 'class': 'hot', title: '' });
  var backdrop = el('div', { 'class': 'backdrop' });
  var panel = el('div', { 'class': 'panel' });
  root.appendChild(hot);
  root.appendChild(backdrop);
  root.appendChild(panel);

  function close() {
    panel.className = 'panel';
    backdrop.className = 'backdrop';
    panel.textContent = '';
  }
  function open(center) {
    panel.className = 'panel show' + (center ? ' center' : '');
    backdrop.className = 'backdrop show';
  }
  backdrop.addEventListener('click', close);

  var unlocked = false;  // ใส่ PIN ถูกแล้วในรอบนี้ (ปิดเมนูแล้วต้องใส่ใหม่)

  // ---------------------------------------------------------------- PIN
  function showPin(next) {
    panel.textContent = '';
    var input = el('input', { type: 'password', inputmode: 'numeric', autocomplete: 'off' });
    var msg = el('div', { 'class': 'msg' });
    function submit() {
      var a = api(); if (!a) return;
      a.check_pin(input.value).then(function (ok) {
        if (ok) { unlocked = true; next(); }
        else { msg.textContent = 'PIN ไม่ถูกต้อง'; input.value = ''; input.focus(); }
      });
    }
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter') submit(); });
    panel.appendChild(el('h2', { text: 'ใส่ PIN ผู้ดูแล' }));
    panel.appendChild(input);
    panel.appendChild(msg);
    panel.appendChild(el('div', { 'class': 'row' }, [
      el('button', { 'class': 'btn ghost', text: 'ยกเลิก', onclick: close }),
      el('button', { 'class': 'btn primary', text: 'ตกลง', onclick: submit })
    ]));
    open(false);
    setTimeout(function () { input.focus(); }, 50);
  }

  // ---------------------------------------------------------------- เมนู
  function showMenu() {
    var a = api(); if (!a) return;
    a.get_state().then(function (st) {
      if (st.pin_set && !unlocked) { showPin(showMenu); return; }
      panel.textContent = '';
      panel.appendChild(el('h2', { text: 'เมนู Kiosk' }));
      panel.appendChild(el('button', { 'class': 'btn', text: '⚙️  ตั้งค่า', onclick: showSettings }));
      panel.appendChild(el('button', {
        'class': 'btn',
        text: st.fullscreen ? '🗗  ยกเลิกเต็มจอ' : '⛶  เต็มจอ',
        onclick: function () { a.toggle_fullscreen().then(close); }
      }));
      panel.appendChild(el('button', {
        'class': 'btn', text: '🗕  ย่อโปรแกรม',
        onclick: function () { close(); a.minimize(); }
      }));
      panel.appendChild(el('button', {
        'class': 'btn', text: '🏠  กลับหน้าแรก',
        onclick: function () { close(); goHome(); }
      }));
      var up = st.update;
      if (up && up.has_update) {
        panel.appendChild(el('button', {
          'class': 'btn update', text: '⬆️  อัปเดตเป็น ' + up.latest, onclick: showUpdate
        }));
      } else {
        panel.appendChild(el('button', { 'class': 'btn', text: '🔄  ตรวจสอบอัปเดต', onclick: showUpdate }));
      }
      panel.appendChild(el('button', {
        'class': 'btn danger', text: '⏻  ปิดโปรแกรม',
        onclick: function () { a.exit_app(); }
      }));
      panel.appendChild(el('button', { 'class': 'btn ghost', text: 'ปิดเมนู', onclick: close }));
      panel.appendChild(el('div', { 'class': 'ver', text: st.app + ' ' + st.version }));
      open(false);
    });
  }

  // ---------------------------------------------------------------- อัปเดต
  function showUpdate() {
    var a = api(); if (!a) return;
    panel.textContent = '';
    panel.appendChild(el('h2', { text: 'อัปเดตโปรแกรม' }));
    var info = el('div', { 'class': 'info', text: 'กำลังตรวจสอบเวอร์ชันล่าสุด...' });
    panel.appendChild(info);
    var row = el('div', { 'class': 'row' });
    panel.appendChild(row);
    open(false);
    Promise.all([a.get_state(), a.check_update()]).then(function (r) {
      var st = r[0], up = r[1];
      row.textContent = '';
      row.appendChild(el('button', { 'class': 'btn ghost', text: 'กลับ', onclick: showMenu }));
      if (up.error) { info.textContent = up.error; return; }
      if (!up.has_update) { info.textContent = 'ใช้เวอร์ชันล่าสุดอยู่แล้ว (' + st.version + ')'; return; }
      info.textContent = 'มีเวอร์ชันใหม่ ' + up.latest + ' (ตอนนี้ ' + st.version + ')\n' +
        'กดอัปเดตแล้วเครื่องจะถามยืนยันการติดตั้ง ให้กด "ติดตั้ง" — แอปจะเปิดใหม่เองเมื่อติดตั้งเสร็จ';
      info.style.whiteSpace = 'pre-line';
      row.appendChild(el('button', {
        'class': 'btn primary', text: 'อัปเดตเลย',
        onclick: function () {
          info.textContent = 'กำลังดาวน์โหลด ' + up.latest + ' ...';
          row.textContent = '';
          a.apply_update().then(function (res) {
            if (res && res.ok) { info.textContent = 'กด "ติดตั้ง" ในหน้าต่างที่ขึ้นมา — แอปจะเปิดใหม่เอง'; return; }
            info.textContent = (res && res.error) || 'อัปเดตไม่สำเร็จ';
            row.appendChild(el('button', { 'class': 'btn ghost', text: 'กลับ', onclick: showMenu }));
          });
        }
      }));
    });
  }

  // ---------------------------------------------------------------- ตั้งค่า
  function showSettings() {
    var a = api(); if (!a) return;
    a.get_config().then(function (cfg) {
      panel.textContent = '';
      var url = el('input', { type: 'text', value: cfg.url || '', spellcheck: 'false', autocomplete: 'off' });
      var pin = el('input', { type: 'text', value: cfg.exit_pin || '', inputmode: 'numeric', autocomplete: 'off' });
      var fs = el('input', { type: 'checkbox' }); fs.checked = !!cfg.fullscreen;
      var zoom = el('input', { type: 'checkbox' }); zoom.checked = !!cfg.zoom_disabled;
      var auto = el('input', { type: 'checkbox' }); auto.checked = cfg.autostart !== false;
      var msg = el('div', { 'class': 'msg' });
      function save() {
        var u = url.value.trim();
        if (!/^https?:\/\//i.test(u)) { msg.textContent = 'URL ต้องขึ้นต้นด้วย http:// หรือ https://'; return; }
        a.save_config({ url: u, exit_pin: pin.value.trim(), fullscreen: fs.checked, zoom_disabled: zoom.checked, autostart: auto.checked })
          .then(function (res) {
            if (res && res.ok) { close(); goHome(); }
            else msg.textContent = (res && res.error) || 'บันทึกไม่สำเร็จ';
          });
      }
      panel.appendChild(el('h2', { text: 'ตั้งค่า Kiosk' }));
      panel.appendChild(el('label', { text: 'URL ของ webapp' }));
      panel.appendChild(url);
      panel.appendChild(el('label', { text: 'PIN ผู้ดูแล สำหรับเปิดเมนูนี้ (เว้นว่าง = ไม่ใช้ PIN)' }));
      panel.appendChild(pin);
      panel.appendChild(el('label', { 'class': 'check' }, [fs, document.createTextNode('เปิดโปรแกรมแบบเต็มจอ')]));
      panel.appendChild(el('label', { 'class': 'check' }, [zoom, document.createTextNode('ปิดการซูมหน้าเว็บ')]));
      panel.appendChild(el('label', { 'class': 'check' }, [auto, document.createTextNode('เปิด Kiosk อัตโนมัติเมื่อเปิดเครื่อง')]));
      panel.appendChild(msg);
      panel.appendChild(el('div', { 'class': 'row' }, [
        el('button', { 'class': 'btn ghost', text: 'ยกเลิก', onclick: showMenu }),
        el('button', { 'class': 'btn primary', text: 'บันทึก', onclick: save })
      ]));
      open(true);
    });
  }

  hot.addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); unlocked = false; showMenu(); });
  window.addEventListener('keydown', function (e) {
    if (e.ctrlKey && e.shiftKey && (e.key === 'Q' || e.key === 'q')) { e.preventDefault(); unlocked = false; showMenu(); }
    if (e.key === 'Escape' && panel.className.indexOf('show') >= 0) close();
  }, true);
})();
