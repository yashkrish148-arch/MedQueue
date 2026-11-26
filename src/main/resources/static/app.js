/* MedQueue web app: patient, staff desks and admin in one page. Talks to the Spring Boot REST API. */
(function () {
  'use strict';
  var app = document.getElementById('app');
  var S = loadAuth();            // { token, role, name, doctorId }
  var D = {};                    // data loaded from the server for the current view
  var F = { login: { tab: 'patient', mode: 'in', step: 'form', mobile: '', name: '', age: '', code: '', devOtp: '', loginId: '', password: '', err: '' },
            walk: { name: '', mobile: '', departmentId: '', doctorId: '' }, fam: { name: '', age: '', relation: 'Father' },
            book: { dept: null, doc: null, slot: null }, rx: null, rxFor: null, defer: {}, taken: {}, reports: {}, newTest: { name: '', sampleType: 'Blood', fastingHours: 0, price: 0, instructions: '' },
            newStaff: { loginId: '', password: '', name: '', role: 'RECEPTION', doctorId: '' } };
  var tab = null, err = '';

  /* ---------- helpers ---------- */
  function loadAuth() { try { return JSON.parse(localStorage.getItem('mq-auth')) || {}; } catch (e) { return {}; } }
  function saveAuth() { try { localStorage.setItem('mq-auth', JSON.stringify(S)); } catch (e) { /* storage blocked */ } }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function inr(n) { return '₹' + Number(n || 0).toLocaleString('en-IN'); }
  function hm(iso) { return iso ? String(iso).substring(11, 16) : ''; }
  function pill(t, c) { return '<span class="pill ' + (c || '') + '">' + esc(t) + '</span>'; }
  function initials(n) { return String(n || '?').split(/\s+/).filter(function (x) { return !/^dr\.?$/i.test(x); }).slice(0, 2).map(function (x) { return x[0]; }).join('').toUpperCase(); }
  function setPath(o, path, val) { var k = path.split('.'); for (var i = 0; i < k.length - 1; i++) o = o[k[i]]; o[k[k.length - 1]] = val; }
  var tt;
  function toast(m) { var t = document.getElementById('toast'); t.textContent = m; t.className = 'on'; clearTimeout(tt); tt = setTimeout(function () { t.className = ''; }, 3600); }
  var LOGO = '<svg viewBox="0 0 40 40" aria-hidden="true"><rect width="40" height="40" rx="11" fill="var(--accent)"/><rect class="g" x="16.5" y="8" width="7" height="24" rx="3.5" fill="var(--accent-ink)"/><rect class="g" x="8" y="16.5" width="24" height="7" rx="3.5" fill="var(--accent-ink)"/><circle class="c" cx="31" cy="31" r="6" fill="var(--accent)"/><circle class="g" cx="31" cy="31" r="3.4" fill="var(--accent-ink)"/></svg>';
  var IC = {
    visit: '<path d="M3 9a2 2 0 0 0 0 6v3a1 1 0 0 0 1 1h16a1 1 0 0 0 1-1v-3a2 2 0 0 1 0-6V6a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1z"/><path d="M13 5v14"/>',
    book: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>',
    records: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6M8 13h8M8 17h8"/>',
    pay: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M2 10h20"/>',
    family: '<circle cx="9" cy="8" r="3"/><path d="M3 20c0-3.3 2.7-6 6-6s6 2.7 6 6"/><circle cx="17" cy="9" r="2.5"/><path d="M17 14c2.5 0 4.5 2 4.5 4.5"/>',
    desk: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
    acc: '<path d="M3 3v18h18"/><path d="M7 15l4-4 3 3 5-6"/>'
  };
  function ic(k) { return '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">' + (IC[k] || IC.desk) + '</svg>'; }

  /* ---------- server calls ---------- */
  function api(method, path, body, isForm) {
    var opt = { method: method, headers: {} };
    if (S.token) opt.headers.Authorization = 'Bearer ' + S.token;
    if (body !== undefined && body !== null) {
      if (isForm) opt.body = body; else { opt.headers['Content-Type'] = 'application/json'; opt.body = JSON.stringify(body); }
    }
    return fetch(path, opt).then(function (r) {
      if (r.status === 401 && S.token) { logout(); throw new Error('Please sign in again.'); }
      return r.text().then(function (t) {
        var j = null; try { j = t ? JSON.parse(t) : null; } catch (e) { j = null; }
        if (!r.ok) throw new Error((j && j.error) || ('Request failed (' + r.status + ')'));
        return j;
      });
    });
  }
  function act(method, path, body, okMsg, after) {
    return api(method, path, body).then(function (r) {
      if (okMsg) toast(typeof okMsg === 'function' ? okMsg(r) : okMsg);
      if (after) after(r);
      return refresh();
    }).catch(function (e) { toast(e.message); });
  }
  function logout() { S = {}; D = {}; saveAuth(); tab = null; draw(); }

  /* ---------- loading data for the current view ---------- */
  function activeP() { var ps = D.patients || []; return ps.find(function (p) { return p.id === S.activeP; }) || ps[0]; }
  function refresh() {
    if (!S.token) { draw(); return Promise.resolve(); }
    var jobs;
    if (S.role === 'PATIENT') jobs = loadPatient();
    else if (S.role === 'RECEPTION') jobs = api('GET', '/api/s/reception').then(function (r) { D.rec = r; return api('GET', '/api/p/catalog').catch(function () { return null; }); }).then(function () {});
    else if (S.role === 'ADMIN') jobs = loadAdmin();
    else jobs = loadDesk();
    return jobs.then(draw).catch(function (e) { if (S.token) { toast(e.message); } });
  }
  function loadPatient() {
    tab = tab || 'visit';
    var p = Promise.resolve();
    if (!D.patients) p = api('GET', '/api/p/me').then(function (r) { D.patients = r.patients; D.account = r.account; if (!S.activeP) S.activeP = r.patients[0].id; });
    return p.then(function () {
      var ap = activeP();
      var jobs = [];
      if (tab === 'book') jobs.push(api('GET', '/api/p/catalog').then(function (r) { D.catalog = r; }));
      if (tab === 'book' && F.book.doc && F.book.doc !== 'any') jobs.push(api('GET', '/api/p/slots?doctorId=' + F.book.doc).then(function (r) { D.slots = r; }));
      if (tab === 'visit' || tab === 'records' || tab === 'pay') {
        jobs.push(api('GET', '/api/p/visits?patientId=' + ap.id).then(function (list) {
          D.visits = list;
          var n = tab === 'pay' ? 8 : 1;
          return Promise.all(list.slice(0, n).map(function (v) { return api('GET', '/api/p/visits/' + v.id); })).then(function (ds) { D.details = ds; D.detail = ds[0] || null; });
        }));
      }
      if (tab === 'visit') jobs.push(api('GET', '/api/p/notifications?patientId=' + ap.id).then(function (r) { D.notes = r; }));
      if (tab === 'records') jobs.push(api('GET', '/api/p/patients/' + ap.id + '/uploads').then(function (r) { D.uploads = r; }));
      return Promise.all(jobs);
    });
  }
  function loadDesk() {
    var jobs = [api('GET', '/api/s/desk').then(function (r) { D.desk = r; })];
    if (S.role === 'DOCTOR' && !D.cat) jobs.push(api('GET', '/api/s/catalog').then(function (r) { D.cat = r; }));
    return Promise.all(jobs);
  }
  function loadAdmin() {
    tab = tab || 'overview';
    var map = { overview: '/api/a/overview', doctors: '/api/a/doctors', departments: '/api/a/departments', tests: '/api/a/lab-tests', money: '/api/a/collections', accuracy: '/api/a/accuracy', staff: '/api/a/staff', screens: '/api/public/screens' };
    var jobs = [api('GET', map[tab]).then(function (r) { D.adm = r; })];
    if (tab === 'staff') jobs.push(api('GET', '/api/a/doctors').then(function (r) { D.docs = r; }));
    return Promise.all(jobs);
  }

  /* ---------- drawing ---------- */
  function draw() {
    var y = window.scrollY, a = document.activeElement, id = a && a.id, ss = null, se = null;
    if (a && a.selectionStart != null && a.type !== 'number' && a.type !== 'password') { ss = a.selectionStart; se = a.selectionEnd; }
    app.innerHTML = vTop() + (S.token ? vShell() : vLogin());
    if (id) { var n = document.getElementById(id); if (n) { try { n.focus({ preventScroll: true }); if (ss != null) n.setSelectionRange(ss, se); } catch (e) { /* ignore */ } } }
    window.scrollTo(0, y);
  }
  function vTop() {
    var chip = '';
    if (S.token) {
      var sel = '';
      if (S.role === 'PATIENT' && D.patients) sel = '<select id="b-prof" class="inl" data-change="profile" aria-label="Who is this visit for">' + D.patients.map(function (p) { return '<option value="' + p.id + '" ' + (activeP() && p.id === activeP().id ? 'selected' : '') + '>' + esc(p.name) + (p.relation && p.relation !== 'Self' ? ' (' + esc(p.relation) + ')' : '') + '</option>'; }).join('') + '</select>';
      chip = '<div class="userchip"><span class="avatar" aria-hidden="true">' + initials(S.name) + '</span><div class="who"><b>' + esc(S.name) + '</b><small>' + esc(S.role === 'PATIENT' ? 'Patient' : S.role.charAt(0) + S.role.slice(1).toLowerCase()) + '</small></div>' + sel + '<button class="btn sm" data-a="logout">Sign out</button></div>';
    }
    return '<header class="top"><div class="brand">' + LOGO + '<span>MedQueue</span></div>' + chip + '</header>';
  }

  /* ---------- login ---------- */
  function vLogin() {
    var L = F.login, f, e = L.err ? '<div class="err" role="alert">' + esc(L.err) + '</div>' : '';
    var panel = '<aside class="bp"><div class="brand">' + LOGO + '<span>MedQueue</span></div><h1>Know your place in line, right from home.</h1><ul><li>One token follows you through doctor, lab and pharmacy.</li><li>Live position and wait time, with the reason behind it.</li><li>One mobile number for the whole family.</li><li>Pay at each step, in the app or at the desk.</li></ul></aside>';
    if (L.tab === 'patient') {
      if (L.step === 'form') {
        f = (L.mode === 'in' ? '<h2>Sign in</h2><p class="muted" style="margin-top:4px">Use your mobile number. We send a one-time code.</p>' : '<h2>Create your account</h2><p class="muted" style="margin-top:4px">One number for the whole family. You add each person as a profile.</p>') +
          '<div class="form">' + e + (L.mode === 'reg' ? '<div class="row2"><div class="field"><label for="b-name">Your full name</label><input id="b-name" data-bind="login.name" value="' + esc(L.name) + '" autocomplete="off"></div><div class="field"><label for="b-age">Age</label><input id="b-age" data-bind="login.age" value="' + esc(L.age) + '" inputmode="numeric"></div></div>' : '') +
          '<div class="field"><label for="b-mobile">Mobile number</label><input id="b-mobile" data-bind="login.mobile" value="' + esc(L.mobile) + '" inputmode="tel" placeholder="10-digit number" autocomplete="off"></div><button class="btn pri wide" data-a="sendOtp">Send OTP</button></div>' +
          '<p class="small muted" style="margin-top:16px">' + (L.mode === 'in' ? 'New here? <button class="linkbtn" data-a="mode" data-v="reg">Create an account</button>' : 'Already registered? <button class="linkbtn" data-a="mode" data-v="in">Sign in</button>') + '</p>';
      } else {
        f = '<h2>Enter the code</h2><p class="muted" style="margin-top:4px">We sent a 6-digit code to <b>' + esc(L.mobile) + '</b>.</p><div class="form">' + e +
          (L.devOtp ? '<p class="hint">Development mode: your code is <b class="mono">' + esc(L.devOtp) + '</b>. Turn this off in application.properties when a real SMS provider is connected.</p>' : '') +
          '<div class="field"><label for="b-code">One-time code</label><input id="b-code" data-bind="login.code" value="' + esc(L.code) + '" inputmode="numeric" maxlength="6" autocomplete="one-time-code"></div><button class="btn pri wide" data-a="verifyOtp">Verify and continue</button><button class="btn ghost wide" data-a="back">Use a different number</button></div>';
      }
    } else {
      f = '<h2>Staff sign in</h2><p class="muted" style="margin-top:4px">Reception, doctors, lab, pharmacy and admin.</p><div class="form">' + e +
        '<div class="field"><label for="b-lid">Staff ID</label><input id="b-lid" data-bind="login.loginId" value="' + esc(L.loginId) + '" autocomplete="username" autocapitalize="none"></div>' +
        '<div class="field"><label for="b-pw">Password</label><input id="b-pw" type="password" data-bind="login.password" value="' + esc(L.password) + '" autocomplete="current-password"></div><button class="btn pri wide" data-a="staffLogin">Sign in</button></div>' +
        '<p class="hint" style="margin-top:16px">Sample data logins: reception, dr.iyer, dr.mehta, dr.kulkarni, lab, pharmacy (password demo123) and admin (password admin123).</p>';
    }
    return '<div class="login">' + panel + '<div class="fp"><div class="lt" role="group" aria-label="Account type"><button data-a="ltab" data-v="patient" aria-pressed="' + (L.tab === 'patient') + '">Patient</button><button data-a="ltab" data-v="staff" aria-pressed="' + (L.tab === 'staff') + '">Staff and admin</button></div>' + f + '</div></div>';
  }

  /* ---------- shell ---------- */
  function nav(items) {
    return '<nav class="side" aria-label="Sections">' + items.map(function (t) { return '<button class="nv" data-a="tab" data-v="' + t[0] + '" ' + (tab === t[0] ? 'aria-current="page"' : '') + '>' + ic(t[2] || t[0]) + t[1] + (t[3] ? '<span class="badge">' + t[3] + '</span>' : '') + '</button>'; }).join('') + '</nav>';
  }
  function page(title, sub, body, items) {
    var head = '<div class="pagehead"><h1>' + esc(title) + '</h1><p>' + esc(sub) + '</p></div>';
    return items ? '<div class="shell">' + nav(items) + '<main class="stack" style="gap:0"><div>' + head + '</div>' + body + '</main></div>' : '<main class="stack" style="gap:0">' + head + body + '</main>';
  }
  function vShell() {
    if (S.role === 'PATIENT') {
      if (!D.patients) return '<p class="muted">Loading…</p>';
      var due = 0; (D.details || []).forEach(function (d) { (d.payments || []).forEach(function (p) { if (p.status === 'DUE') due++; }); });
      var items = [['visit', 'My visit'], ['book', 'Book'], ['records', 'Records'], ['pay', 'Payments', null, due || ''], ['family', 'Family']];
      var T = { visit: ['My visit', 'Your token, live position and next steps.'], book: ['Book an appointment', 'Choose a department, doctor and time.'], records: ['Records', 'Prescription, lab preparation, reports and uploads.'], pay: ['Payments', 'Pay at each step and keep your receipts.'], family: ['Family profiles', 'One mobile number, one profile for each person.'] }[tab || 'visit'];
      var body = { visit: vVisit, book: vBook, records: vRecords, pay: vPay, family: vFamily }[tab || 'visit']();
      return page(T[0], T[1], body, items);
    }
    if (S.role === 'RECEPTION') return page('Reception', 'Fees, walk-ins and where every patient is.', vReception());
    if (S.role === 'ADMIN') {
      var ai = [['overview', 'Overview', 'desk'], ['doctors', 'Doctors', 'family'], ['departments', 'Capacity', 'desk'], ['tests', 'Lab tests', 'records'], ['money', 'Collections', 'pay'], ['accuracy', 'Accuracy', 'acc'], ['staff', 'Staff', 'family'], ['screens', 'Screens', 'desk']];
      return page('Admin', 'Queues, limits, leave, prices and analysis.', vAdmin(), ai);
    }
    return page((D.desk ? D.desk.name : 'Desk') + ' desk', 'Signed in as ' + S.name + '. The queue refreshes every 5 seconds.', vDesk());
  }

  /* ---------- patient pages ---------- */
  function payBox(v, p) {
    var out = '<section class="card warn"><div class="row between"><div><div class="small muted">Payment due</div><h3 style="margin-top:2px">' + esc(p.label) + '</h3></div><div class="amt">' + inr(p.amount) + '</div></div>';
    if (p.stage === 'DOCTOR') out += '<p class="small muted" style="margin-top:8px">Once paid, you join the queue and can follow your position from home. Unpaid tokens are released after ' + v.payTimeoutMinutes + ' minutes.</p>';
    if (p.stage === 'LAB') {
      var os = (v.labOrders || []).filter(function (o) { return o.status === 'ORDERED'; });
      out += '<div class="paylist" role="group" aria-label="Lab tests to do now">' + os.map(function (o) { return '<label><input type="checkbox" data-a="labSel" data-id="' + v.id + '" data-o="' + o.id + '" ' + (o.selected ? 'checked' : '') + '><span>' + esc(o.test) + '</span><span class="p">' + inr(o.price) + '</span></label>'; }).join('') + '</div><p class="small muted" style="margin-top:8px">Untick any test you do not want now. You only pay for ticked tests.</p>';
    }
    if (p.stage === 'LAB' && p.amount === 0) out += '<div class="actions"><button class="btn" data-a="labSkip" data-id="' + v.id + '">Skip lab tests for now</button></div>';
    else out += '<div class="actions"><button class="btn pri" data-a="pay" data-id="' + p.id + '">Pay ' + inr(p.amount) + ' with UPI</button></div><p class="hint" style="margin-top:12px">Or pay cash or card at the desk and give token <b class="mono">' + esc(v.token) + '</b>. This page updates as soon as the desk records it, with a receipt.</p>';
    if (p.stage === 'LAB') out += '<div class="actions"><button class="btn sm ghost" data-a="labSkip" data-id="' + v.id + '">Skip lab tests for now</button></div>';
    return out + '</section>';
  }
  function vVisit() {
    var v = D.detail;
    if (!v) return '<section class="card"><div class="empty"><p>No visit yet for ' + esc((activeP() || {}).name) + '.</p><p style="margin:10px 0 14px">Book an appointment to get a token.</p><button class="btn pri" data-a="tab" data-v="book">Book an appointment</button></div></section>';
    var head = '<div class="row between"><div><div class="small muted">Your token</div><div class="token bigtoken">' + esc(v.token) + '</div></div><div style="text-align:right">' + pill(v.bookingType === 'WALKIN' ? 'Walk-in' : 'Appointment', 'acc') + '<div class="small muted" style="margin-top:6px">' + esc(v.doctor.name) + ' · ' + esc(v.department.name) + '</div></div></div><hr class="sep">';
    var banners = (v.payments || []).filter(function (p) { return p.status === 'DUE'; }).map(function (p) { return payBox(v, p); }).join('');
    var c = v.current, main;
    if (v.status === 'BOOKED') main = '<section class="card">' + head + '<p><b>Almost there.</b> Pay the consultation fee above to join the queue' + (v.slot ? ' for your ' + esc(v.slot) + ' appointment' : '') + '.</p><div class="actions"><button class="btn" data-a="cancel" data-id="' + v.id + '">Cancel visit</button></div></section>';
    else if (v.status === 'CANCELLED' || v.status === 'EXPIRED') main = '<section class="card">' + head + '<p><b>This token is ' + v.status.toLowerCase() + '.</b></p><div class="actions"><button class="btn pri" data-a="tab" data-v="book">Book again</button></div></section>';
    else if (v.status === 'COMPLETED') main = '<section class="card">' + head + '<p><b>Visit complete.</b> Your prescription and any lab reports are in Records.</p><div class="actions"><button class="btn pri" data-a="tab" data-v="records">Open records</button><button class="btn" data-a="tab" data-v="book">Book another</button></div></section>';
    else if (!c) main = '<section class="card">' + head + '<p><b>On hold.</b> Your place in the next queue opens as soon as the payment above is done.</p></section>';
    else if (c.status === 'CALLED' || c.status === 'IN_SERVICE') main = '<section class="card accent">' + head + '<div class="bigcall">Your turn</div><p style="margin-top:8px">Go to <b>' + esc(c.room) + '</b> (' + esc(c.queueName) + ').</p></section>';
    else if (c.status === 'SKIPPED') main = '<section class="card warn">' + head + '<p><b>You were skipped because you were not there.</b> Please go to ' + esc(c.room) + ' and tell the desk. Staff can put your token back in line.</p></section>';
    else if (c.status === 'WAITING') {
      var pr = c.pred;
      main = '<section class="card">' + head + '<div class="statgrid"><div class="stat main"><div class="k">Your position</div><div class="v">' + c.position + '<small>of ' + c.waitingCount + '</small></div></div><div class="stat"><div class="k">Estimated wait</div><div class="v">' + pr.minutes + '<small>min</small></div></div><div class="stat"><div class="k">Expected call</div><div class="v">' + esc(c.expectedAt) + '</div></div></div>' +
        '<div class="eq" aria-label="How the wait is calculated"><span class="chip">' + pr.ahead + '<i>ahead of you</i></span><span class="op">÷</span><span class="chip">' + pr.staff + '<i>staff</i></span><span class="op">×</span><span class="chip">' + pr.avg + ' min<i>per patient</i></span><span class="op">+</span><span class="chip">' + pr.delay + ' min<i>current delay</i></span><span class="op">=</span><span class="chip" style="background:var(--accent-soft);color:var(--accent)">' + pr.minutes + ' min<i>your wait</i></span></div>' +
        '<p class="why"><b>Why this wait:</b> ' + esc(pr.why.join(', ')) + '.</p>';
      if (c.stage === 'DOCTOR') {
        main += '<hr class="sep"><div class="row between"><div><b>Where are you?</b><div class="small muted">Staff see this. Your place stays safe while you travel.</div></div><div class="row">' +
          (v.presence === 'REACHED' ? pill('Reached', 'ok') : v.presence === 'ON_THE_WAY' ? pill('On the way', 'info') : pill('At home')) +
          (v.presence === 'HOME' ? '<button class="btn sm" data-a="presence" data-id="' + v.id + '" data-v="ON_THE_WAY">I am on my way</button>' : '') +
          (v.presence !== 'REACHED' ? '<button class="btn sm pri" data-a="presence" data-id="' + v.id + '" data-v="REACHED">I have reached</button>' : '') + '</div></div><div class="actions"><button class="btn sm ghost" data-a="cancel" data-id="' + v.id + '">Cancel visit</button></div>';
      }
      main += '</section>';
    } else main = '';
    var nd = (v.nextDay || []).map(function (e) {
      return '<section class="card accent"><div class="row between"><div><div class="small muted">Next-day lab token · no new fee</div><div class="token bigtoken">' + esc(e.tokenLabel) + '</div></div>' + pill('Deferred test, already paid', 'warn') + '</div>' +
        (e.status === 'WAITING' ? '<div class="statgrid" style="margin-top:14px"><div class="stat main"><div class="k">Position</div><div class="v">' + e.position + '<small>in lab</small></div></div><div class="stat"><div class="k">Wait</div><div class="v">' + e.pred.minutes + '<small>min</small></div></div></div>' : '<p style="margin-top:10px"><b>Your turn.</b> Go to ' + esc(e.room) + '.</p>') + '</section>';
    }).join('');
    var tl = '<section class="card"><h3>Your journey</h3><p class="small muted" style="margin-top:4px">One token, every department.</p><ol class="tl">' + (v.journey || []).map(function (s, i) {
      return '<li class="' + s.state + '"><span class="mk">' + (s.state === 'done' ? '✓' : i + 1) + '</span><div><b>' + esc(s.label) + '</b><div class="small muted">' + esc(s.note) + '</div></div></li>';
    }).join('') + '</ol></section>';
    var feed = '<section class="card"><h3>Updates</h3>' + ((D.notes || []).length ? '<ul class="feed">' + D.notes.slice(0, 8).map(function (n) { return '<li><span class="mono muted">' + hm(n.createdAt) + '</span><span>' + esc(n.message) + '</span></li>'; }).join('') + '</ul>' : '<p class="muted small" style="margin-top:8px">Alerts such as "you are next", "payment received" and "report ready" appear here. Connect an SMS provider to send them by SMS too.</p>') + '</section>';
    return '<div class="cols"><div class="stack">' + banners + nd + main + tl + '</div><div class="stack">' + feed + '</div></div>';
  }
  function vBook() {
    var ap = activeP(), b = F.book, cat = D.catalog;
    if (!cat) return '<p class="muted">Loading…</p>';
    var out = '<section class="card"><div class="hint">Booking for <b>' + esc(ap.name) + '</b>' + (ap.relation && ap.relation !== 'Self' ? ' (' + esc(ap.relation) + ')' : '') + '. <button class="linkbtn" data-a="tab" data-v="family">Change</button></div><div class="step"><span>1</span><h3>Choose a department</h3></div><div class="opts">';
    cat.forEach(function (d) { out += '<button class="opt" data-a="selDept" data-v="' + d.id + '" aria-pressed="' + (b.dept === d.id) + '"><b>' + esc(d.name) + '</b><span class="small muted">Fee ' + inr(d.fee) + ' · ' + (d.fastest ? 'shortest line about ' + d.fastest.minutes + ' min' : 'no doctor free today') + '</span></button>'; });
    out += '</div>';
    var dept = cat.find(function (d) { return d.id === b.dept; });
    if (dept) {
      out += '<div class="step"><span>2</span><h3>Choose a doctor</h3></div><div class="opts"><button class="opt" data-a="selDoc" data-v="any" aria-pressed="' + (b.doc === 'any') + '" ' + (dept.fastest ? '' : 'disabled') + '><b>Any available doctor</b><span class="small muted">' + (dept.fastest ? 'Fastest now: ' + esc(dept.fastest.name) + ', about ' + dept.fastest.minutes + ' min' : 'All doctors are on leave or full today') + '</span></button>';
      dept.doctors.forEach(function (d) {
        var dis = d.onLeave || d.left <= 0;
        out += '<button class="opt" data-a="selDoc" data-v="' + d.id + '" aria-pressed="' + (b.doc === d.id) + '" ' + (dis ? 'disabled' : '') + '><b>' + esc(d.name) + '</b><span class="small muted">' + esc(d.specialization) + ' · ' + esc(d.room) + (d.onLeave ? ' · on leave today' : d.left <= 0 ? ' · full for today' : ' · about ' + d.minutes + ' min · ' + d.left + ' of ' + d.maxPerDay + ' tokens left') + '</span></button>';
      });
      out += '</div>';
    }
    if (b.doc && b.doc !== 'any') {
      out += '<div class="step"><span>3</span><h3>Pick a time (optional)</h3></div><div class="slots" role="group" aria-label="Available times">' + (D.slots || []).map(function (s) { return '<button class="slot" data-a="selSlot" data-v="' + s + '" aria-pressed="' + (b.slot === s) + '">' + s + '</button>'; }).join('') + '</div><p class="small muted" style="margin-top:8px">Your place in line is decided when you pay, so the time is a guide.</p>';
    }
    if (b.doc) out += '<hr class="sep"><p>' + (b.doc === 'any' ? 'Any available doctor: the doctor with the shortest line is fixed when you confirm.' : 'Booking with the chosen doctor' + (b.slot ? ' at <b>' + esc(b.slot) + '</b>' : '') + '.') + '</p><p class="small muted" style="margin-top:4px">You pay the consultation fee next and join that doctor\'s own queue as soon as it is paid.</p><div class="actions"><button class="btn pri" data-a="book">Confirm and continue to payment</button></div>';
    return out + '</section>';
  }
  function vRecords() {
    var v = D.detail, ap = activeP();
    if (!v) return '<section class="card"><div class="empty">Nothing here yet. Records appear after your first consultation.</div></section>';
    var out = '<div class="stack">', rx = v.prescription;
    if (rx) {
      out += '<section class="card"><div class="rxhead"><div><h3>Digital prescription</h3><div class="small muted">Token <span class="token">' + esc(v.token) + '</span> · ' + esc(v.date) + ' · ' + esc(v.patient.name) + (v.patient.age ? ', ' + v.patient.age + ' y' : '') + '</div></div><div style="text-align:right"><b>' + esc(rx.doctor) + '</b><div class="small muted">' + esc(v.department.name) + '</div></div></div>';
      out += rx.items.length ? '<div class="scroll"><table class="tbl"><thead><tr><th>Medicine</th><th>Dose</th><th>How often</th><th>Days</th></tr></thead><tbody>' + rx.items.map(function (m) { return '<tr><td><b>' + esc(m.name) + '</b></td><td>' + esc(m.dose) + '</td><td>' + esc(m.frequency) + '</td><td>' + esc(m.days) + '</td></tr>'; }).join('') + '</tbody></table></div>' : '<p class="muted">No medicines prescribed.</p>';
      if (rx.advice) out += '<p style="margin-top:14px"><b>Advice:</b> ' + esc(rx.advice) + '</p>';
      if (rx.followUp && rx.followUp !== 'none') out += '<p style="margin-top:6px"><b>Follow-up:</b> ' + esc(rx.followUp) + '</p>';
      out += '<p class="small muted" style="margin-top:10px">Show your token at the pharmacy.</p></section>';
    } else out += '<section class="card"><h3>Digital prescription</h3><p class="muted" style="margin-top:6px">Your prescription appears here as soon as the doctor finishes the consultation.</p></section>';
    out += '<section class="card"><h3>Lab tests and preparation</h3>';
    if (!(v.labOrders || []).length) out += '<p class="muted" style="margin-top:6px">No lab tests ordered.</p>';
    (v.labOrders || []).forEach(function (o) {
      var st = { DONE: pill('Report ready', 'ok'), COLLECTED: pill('Sample collected, report processing', 'info'), PAID: pill('Paid, go to the lab', 'acc'), SKIPPED: pill('Not taken'), DEFERRED: pill('Deferred, already paid', 'warn'), ORDERED: pill('Waiting for payment', 'warn'), EXPIRED: pill('Expired', 'crit') }[o.status] || pill(o.status);
      out += '<div style="margin-top:16px"><div class="row between"><b>' + esc(o.test) + '</b>' + st + '</div><div class="small muted">' + esc(o.sample) + ' · ' + inr(o.price) + '</div>';
      if (o.status === 'ORDERED' || o.status === 'PAID' || o.status === 'DEFERRED') out += '<div class="prep" style="margin-top:8px"><b class="small">Before you come</b><p class="small" style="margin-top:4px">' + esc(o.prepRules) + '</p></div>';
      if (o.status === 'DEFERRED') out += '<div class="why"><b>Moved to another day.</b> The preparation was not met. This test is already paid, so there is no new fee. Valid until ' + esc(o.validUntil) + '.</div><div class="actions" style="margin-top:10px"><button class="btn sm pri" data-a="rebook" data-o="' + o.id + '">Join the lab queue again</button></div>';
      if (o.report) out += '<details style="margin-top:8px" open><summary>Report · ' + hm(o.report.at) + '</summary><pre style="white-space:pre-wrap;margin:8px 0 0;font-family:var(--f-mono);font-size:13px">' + esc(o.report.text) + '</pre></details>';
      out += '</div>';
    });
    out += '</section><section class="card"><h3>Your uploads</h3>';
    var ups = D.uploads || [];
    out += ups.length ? '<ul class="feed">' + ups.map(function (u) { return '<li style="grid-template-columns:minmax(0,1fr) auto"><span><button class="linkbtn" data-a="openFile" data-id="' + u.id + '">' + esc(u.fileName) + '</button></span><span class="small muted">' + Math.max(1, Math.round(u.sizeBytes / 1024)) + ' KB · ' + esc(String(u.uploadedAt).substring(0, 10)) + '</span></li>'; }).join('') + '</ul>' : '<p class="muted small" style="margin:8px 0 10px">Upload outside reports, old prescriptions or scans (PDF, JPG or PNG, up to 5 MB).</p>';
    out += '<div class="field" style="margin-top:14px"><label for="up">Choose a file to upload for ' + esc(ap.name) + '</label><input type="file" id="up" accept=".pdf,image/jpeg,image/png" data-change="upload"></div></section></div>';
    return out;
  }
  function vPay() {
    var rows = [];
    (D.details || []).forEach(function (d) { (d.payments || []).forEach(function (p) { rows.push({ d: d, p: p }); }); });
    if (!rows.length) return '<section class="card"><div class="empty">No payments yet. You pay the consultation fee after booking, lab tests before you join the lab queue, and medicines at the pharmacy.</div></section>';
    var paid = 0, due = 0; rows.forEach(function (r) { if (r.p.status === 'PAID') paid += r.p.amount; if (r.p.status === 'DUE') due += r.p.amount; });
    return '<div class="stack"><div class="tiles"><div class="tile"><div class="v">' + inr(paid) + '</div><div class="l">Paid</div></div><div class="tile"><div class="v">' + inr(due) + '</div><div class="l">Due</div></div></div><section class="card"><h3>Payment history</h3><div class="scroll"><table class="tbl" style="margin-top:8px"><thead><tr><th>For</th><th>Status</th><th>Details</th><th class="num">Amount</th></tr></thead><tbody>' +
      rows.slice().reverse().map(function (r) { var p = r.p; return '<tr><td><b>' + esc(p.label) + '</b><div class="small muted token">' + esc(r.d.token) + '</div></td><td>' + (p.status === 'PAID' ? pill('Paid', 'ok') : p.status === 'REFUNDED' ? pill('Refunded') : pill('Due', 'warn')) + '</td><td class="small">' + (p.status === 'PAID' ? esc(p.method) + (p.channel === 'DESK' ? ' at the desk' : ' in the app') + ' · ' + hm(p.paidAt) + '<div class="mono muted">Receipt ' + esc(p.receiptNo) + '</div>' : '') + '</td><td class="num">' + inr(p.amount) + (p.status === 'DUE' ? '<div style="margin-top:6px"><button class="btn sm pri" data-a="pay" data-id="' + p.id + '">Pay</button></div>' : '') + '</td></tr>'; }).join('') +
      '</tbody></table></div><p class="small muted" style="margin-top:10px">Cash and card payments taken at a desk show up here as soon as staff record them.</p></section></div>';
  }
  function vFamily() {
    var ap = activeP(), f = F.fam;
    return '<div class="cols even"><section class="card"><h3>Profiles on +91 ' + esc(D.account.mobile) + '</h3><p class="small muted" style="margin:4px 0 12px">Your OTP always goes to this one number. Each person gets their own token, queue place, prescription and reports.</p><div class="paylist">' + D.patients.map(function (x) {
      return '<div class="row between" style="padding:10px 12px;border:1px solid ' + (x.id === ap.id ? 'var(--accent)' : 'var(--line)') + ';border-radius:8px"><div><b>' + esc(x.name) + '</b><div class="small muted">' + esc(x.relation || 'Self') + (x.age ? ' · ' + x.age + ' y' : '') + '</div></div>' + (x.id === ap.id ? pill('Selected', 'acc') : '<button class="btn sm" data-a="useProfile" data-id="' + x.id + '">Use this profile</button>') + '</div>';
    }).join('') + '</div></section><section class="card"><h3>Add a family member</h3><div class="form" style="margin-top:6px"><div class="field"><label for="b-fn">Full name</label><input id="b-fn" data-bind="fam.name" value="' + esc(f.name) + '" autocomplete="off"></div><div class="row2"><div class="field"><label for="b-fa">Age</label><input id="b-fa" data-bind="fam.age" value="' + esc(f.age) + '" inputmode="numeric"></div><div class="field"><label for="b-fr">Relation</label><select id="b-fr" data-bind="fam.relation">' + ['Father', 'Mother', 'Spouse', 'Child', 'Other'].map(function (o) { return '<option ' + (f.relation === o ? 'selected' : '') + '>' + o + '</option>'; }).join('') + '</select></div></div><button class="btn pri" data-a="addProfile">Add profile</button></div></section></div>';
  }

  /* ---------- reception ---------- */
  function recvBtns(id) { return '<div class="recv"><span class="small muted">Received:</span>' + ['CASH', 'CARD', 'UPI'].map(function (m) { return '<button class="btn sm" data-a="record" data-id="' + id + '" data-m="' + m + '">' + m.charAt(0) + m.slice(1).toLowerCase() + '</button>'; }).join('') + '</div>'; }
  function vReception() {
    var r = D.rec; if (!r) return '<p class="muted">Loading…</p>';
    var w = F.walk, depts = {}; r.doctors.forEach(function (d) { depts[d.departmentId] = d.department; });
    var deptOpts = Object.keys(depts).map(function (k) { return '<option value="' + k + '" ' + (String(w.departmentId) === k ? 'selected' : '') + '>' + esc(depts[k]) + '</option>'; }).join('');
    var docOpts = r.doctors.filter(function (d) { return String(d.departmentId) === String(w.departmentId); }).map(function (d) { return '<option value="' + d.id + '" ' + (String(w.doctorId) === String(d.id) ? 'selected' : '') + '>' + esc(d.name) + (d.onLeave ? ' (on leave)' : d.left <= 0 ? ' (full)' : ' · about ' + d.minutes + ' min') + '</option>'; }).join('');
    return '<div class="stack"><section class="card"><h3>Consultation fees to collect</h3><p class="small muted" style="margin:4px 0 8px">Patients join the queue the moment the fee is recorded, and see the receipt in their app.</p>' +
      (r.fees.length ? '<div class="scroll"><table class="tbl"><tbody>' + r.fees.map(function (f) { return '<tr><td><span class="token">' + esc(f.token) + '</span><div>' + esc(f.patient) + '</div></td><td>' + esc(f.label) + '</td><td class="num">' + inr(f.amount) + '</td><td>' + recvBtns(f.paymentId) + '</td></tr>'; }).join('') + '</tbody></table></div>' : '<p class="empty">No fees waiting.</p>') + '</section>' +
      '<div class="cols even"><section class="card"><h3>Create a walk-in token</h3><div class="form" style="margin-top:6px"><div class="field"><label for="b-wn">Patient name</label><input id="b-wn" data-bind="walk.name" value="' + esc(w.name) + '" autocomplete="off"></div><div class="field"><label for="b-wm">Mobile number</label><input id="b-wm" data-bind="walk.mobile" value="' + esc(w.mobile) + '" inputmode="tel" placeholder="So they can follow in the app"></div><div class="row2"><div class="field"><label for="b-wd">Department</label><select id="b-wd" data-bind="walk.departmentId"><option value="">Choose</option>' + deptOpts + '</select></div><div class="field"><label for="b-wc">Doctor</label><select id="b-wc" data-bind="walk.doctorId"><option value="">Any available</option>' + docOpts + '</select></div></div><button class="btn pri" data-a="walkin">Create token</button></div></section>' +
      '<section class="card"><h3>Doctors today</h3><div class="scroll"><table class="tbl" style="margin-top:8px"><thead><tr><th>Doctor</th><th class="num">Waiting</th><th class="num">Left</th></tr></thead><tbody>' + r.doctors.map(function (d) { return '<tr><td><b>' + esc(d.name) + '</b><div class="small muted">' + esc(d.room) + '</div></td><td class="num">' + (d.onLeave ? 'leave' : d.waiting) + '</td><td class="num">' + d.left + '</td></tr>'; }).join('') + '</tbody></table></div></section></div>' +
      '<section class="card"><h3>Patients today</h3><p class="small muted" style="margin:4px 0 8px">Where each patient is. Shift a waiting patient to another doctor of the same department if needed. The token stays the same.</p>' +
      (r.active.length ? '<div class="scroll"><table class="tbl"><thead><tr><th>Token</th><th>Doctor</th><th>Stage</th><th>Presence</th><th></th></tr></thead><tbody>' + r.active.map(function (a) {
        var opts = r.doctors.filter(function (d) { return d.departmentId === a.departmentId && d.id !== a.doctorId && !d.onLeave; }).map(function (d) { return '<option value="' + d.id + '">' + esc(d.name) + '</option>'; }).join('');
        var canShift = a.stage === 'DOCTOR' && (a.status === 'WAITING' || a.status === 'PAYMENT_DUE') && opts;
        return '<tr><td><span class="token">' + esc(a.token) + '</span><div>' + esc(a.patient) + '</div></td><td>' + esc(a.doctor) + '</td><td>' + pill((a.stage || 'Booked') + ' · ' + a.status) + '</td><td>' + pill(a.presence === 'REACHED' ? 'Reached' : a.presence === 'ON_THE_WAY' ? 'On the way' : 'At home', a.presence === 'REACHED' ? 'ok' : a.presence === 'ON_THE_WAY' ? 'info' : '') + '</td><td>' + (a.presence !== 'REACHED' ? '<button class="btn sm" data-a="reached" data-id="' + a.visitId + '">Mark reached</button> ' : '') + (canShift ? '<select id="sh-' + a.entryId + '" class="inl" aria-label="Shift to"><option value="">Shift to…</option>' + opts + '</select> <button class="btn sm" data-a="shift" data-id="' + a.entryId + '">Shift</button>' : '') + '</td></tr>';
      }).join('') + '</tbody></table></div>' : '<p class="empty">Nobody yet.</p>') + '</section></div>';
  }

  /* ---------- doctor, lab, pharmacy desk ---------- */
  function vDesk() {
    var d = D.desk; if (!d) return '<p class="muted">Loading…</p>';
    var out = '<div class="stack"><section class="card"><div class="row between"><div><h3>Queue controls</h3><div class="small muted" style="margin-top:2px">' + esc(d.room) + ' · ' + d.staff + ' staff · ' + d.avg + ' min average · delay ' + d.delay + ' min' + (d.maxPerDay ? ' · ' + d.issued + ' of ' + d.maxPerDay + ' tokens today' : '') + (d.onLeave ? ' · ON LEAVE' : '') + '</div></div>' +
      '<div class="actions" style="margin-top:0"><button class="btn pri" data-a="callNext" ' + (d.waiting.length && d.serving.length < d.staff ? '' : 'disabled') + '>Call next patient</button><button class="btn" data-a="delay" data-n="5">Running late +5 min</button><button class="btn" data-a="delay" data-n="-5" ' + (d.delay ? '' : 'disabled') + '>−5 min</button></div></div><div class="hint" style="margin-top:14px">A patient joining now would wait about <b>' + d.newArrivalMinutes + ' min</b>. Patients see the same calculation.</div></section>';
    d.serving.forEach(function (s) { out += vServing(d, s); });
    if (d.role === 'LAB') out += vLabExtras(d);
    if (d.role === 'PHARMACY') out += vPharmExtras(d);
    out += '<section class="card"><h3>Live queue</h3><div class="scroll"><table class="tbl" style="margin-top:8px"><thead><tr><th>#</th><th>Token</th><th>Patient</th><th>Presence</th><th class="num">Waiting · est.</th></tr></thead><tbody>' +
      (d.waiting.length ? d.waiting.map(function (e, i) { return '<tr><td class="mono">' + (i + 1) + '</td><td class="token">' + esc(e.token) + '</td><td>' + esc(e.patient) + (e.age ? ', ' + e.age + ' y' : '') + (e.nextDay ? ' ' + pill('next day', 'warn') : '') + '</td><td>' + pill(e.presence === 'REACHED' ? 'Reached' : e.presence === 'ON_THE_WAY' ? 'On the way' : 'At home', e.presence === 'REACHED' ? 'ok' : e.presence === 'ON_THE_WAY' ? 'info' : '') + '</td><td class="num">' + e.waitingMinutes + ' · ' + e.estimate + ' min</td></tr>'; }).join('') : '<tr><td colspan="5" class="empty">Queue is empty.</td></tr>') + '</tbody></table></div>' +
      (d.skipped.length ? '<h4 style="margin-top:18px">Skipped (not present when called)</h4><div class="scroll"><table class="tbl"><tbody>' + d.skipped.map(function (e) { return '<tr><td class="token">' + esc(e.token) + '</td><td>' + esc(e.patient) + '</td><td><button class="btn sm" data-a="requeue" data-id="' + e.entryId + '">Put back in line</button></td></tr>'; }).join('') + '</tbody></table></div>' : '') + '</section></div>';
    return out;
  }
  function vServing(d, s) {
    var out = '<section class="card accent"><div class="row between"><div><span class="small muted">' + (s.status === 'CALLED' ? 'Called, waiting at the door' : 'Now serving') + '</span><div><span class="token" style="font-size:20px">' + esc(s.token) + '</span> · <b>' + esc(s.patient) + '</b>' + (s.age ? ', ' + s.age + ' y' : '') + '</div></div><div class="row">' + (s.status === 'CALLED' ? '<button class="btn pri" data-a="start" data-id="' + s.entryId + '">Patient has entered</button>' : '') + '<button class="btn sm" data-a="skip" data-id="' + s.entryId + '">Not here, skip</button></div></div>';
    if (s.status === 'IN_SERVICE') {
      out += '<hr class="sep">';
      if (d.role === 'DOCTOR') out += rxForm(s);
      else if (d.role === 'LAB') {
        out += '<h4>Tests paid and ready to collect</h4>' + ((s.orders || []).length ? s.orders.map(function (o) { return '<div class="prep" style="margin-top:8px"><b>' + esc(o.test) + '</b> <span class="small muted">(' + esc(o.sample) + ')</span><p class="small" style="margin-top:4px">' + esc(o.prepRules) + '</p>' + (o.status === 'PAID' ? '<label class="small" style="display:flex;gap:6px;align-items:center;margin-top:6px"><input type="checkbox" data-a="deferSel" data-o="' + o.id + '" ' + (F.defer[o.id] ? 'checked' : '') + '> Preparation not met: defer to another day, no new fee</label>' : '') + '</div>'; }).join('') : '<p class="muted">No paid tests on this token.</p>') + '<div class="actions"><button class="btn pri" data-a="labFinish" data-id="' + s.entryId + '">Samples collected, finish</button></div>';
      } else out += pharmPanel(s);
    }
    return out + '</section>';
  }
  function rxForm(s) {
    if (F.rxFor !== s.entryId) { F.rx = { meds: [{ name: '', dose: '', frequency: '', days: '' }], advice: '', follow: 'none', tests: {} }; F.rxFor = s.entryId; }
    var rx = F.rx, cat = D.cat || { labTests: [], medicines: [] };
    var out = '<datalist id="medlist">' + cat.medicines.map(function (m) { return '<option value="' + esc(m.name) + '"></option>'; }).join('') + '</datalist><h4>Prescription</h4><div style="margin-top:10px">';
    rx.meds.forEach(function (m, i) {
      out += '<div class="medrow"><input id="m' + i + 'n" list="medlist" data-bind="rx.meds.' + i + '.name" value="' + esc(m.name) + '" placeholder="Medicine" aria-label="Medicine"><input id="m' + i + 'd" data-bind="rx.meds.' + i + '.dose" value="' + esc(m.dose) + '" placeholder="Dose" aria-label="Dose"><input id="m' + i + 'f" data-bind="rx.meds.' + i + '.frequency" value="' + esc(m.frequency) + '" placeholder="How often" aria-label="How often"><input id="m' + i + 'y" data-bind="rx.meds.' + i + '.days" value="' + esc(m.days) + '" placeholder="Days" aria-label="Days"><button class="btn sm ghost" data-a="rxDel" data-n="' + i + '" aria-label="Remove medicine">×</button></div>';
    });
    out += '<div class="actions" style="margin-top:4px"><button class="btn sm" data-a="rxAdd">Add medicine</button></div></div>' +
      '<div class="row2" style="margin-top:16px"><div class="field"><label for="rx-adv">Advice</label><textarea id="rx-adv" data-bind="rx.advice">' + esc(rx.advice) + '</textarea></div><div class="field"><label for="rx-fu">Follow-up</label><select id="rx-fu" data-bind="rx.follow">' + ['none', 'in 1 week', 'in 2 weeks', 'in 1 month'].map(function (o) { return '<option ' + (rx.follow === o ? 'selected' : '') + '>' + o + '</option>'; }).join('') + '</select></div></div>' +
      '<h4 style="margin-top:18px">Order lab tests</h4><p class="small muted" style="margin-top:2px">The patient picks which tests to do now and pays before joining the lab queue.</p><div class="row" style="margin-top:8px;gap:8px 18px">' + cat.labTests.map(function (t) { return '<label class="small" style="display:flex;gap:6px;align-items:center"><input type="checkbox" data-a="rxTest" data-t="' + t.id + '" ' + (rx.tests[t.id] ? 'checked' : '') + '>' + esc(t.name) + (t.fastingHours ? ' <span class="muted">(fasting ' + t.fastingHours + ' h)</span>' : '') + '</label>'; }).join('') + '</div>' +
      '<div class="actions"><button class="btn pri" data-a="consultDone" data-id="' + s.entryId + '">Finish consultation</button></div>';
    return out;
  }
  function pharmPanel(s) {
    var items = s.items || [], bill = s.bill, paid = s.paid;
    var out = '<h4>Medicines the patient is taking now</h4><p class="small muted" style="margin:4px 0 0">Tick only what the patient takes. They pay for those items only.</p><div class="paylist">' + items.map(function (m) {
      var on = F.taken[m.id] === undefined ? m.taken : F.taken[m.id];
      return '<label><input type="checkbox" data-a="takenSel" data-m="' + m.id + '" ' + (on ? 'checked' : '') + ' ' + (bill || paid ? 'disabled' : '') + '><span><b>' + esc(m.name) + '</b> <span class="small muted">' + esc(m.dose) + ' · ' + esc(m.frequency) + ' · ' + esc(m.days) + ' days</span></span><span class="p">' + inr(m.price) + '</span></label>';
    }).join('') + '</div>';
    if (paid) out += '<hr class="sep"><p>' + pill('Paid', 'ok') + ' ' + inr(paid.amount) + ' ' + (paid.channel === 'DESK' ? 'at the desk' : 'in the app') + ' · Receipt ' + esc(paid.receiptNo) + '</p><div class="actions"><button class="btn pri" data-a="pharmFinish" data-id="' + s.entryId + '">Dispense and finish</button></div>';
    else if (bill) out += '<hr class="sep"><div class="row between"><div><b>Bill ' + inr(bill.amount) + '</b><div class="small muted">Sent to the patient app. They can pay there, or you can record a desk payment.</div></div>' + recvBtns(bill.paymentId) + '</div><div class="actions"><button class="btn" data-a="medBill" data-id="' + s.entryId + '">Change medicines</button></div>';
    else out += '<div class="actions"><button class="btn pri" data-a="medBill" data-id="' + s.entryId + '">Create bill</button><button class="btn" data-a="medNone" data-id="' + s.entryId + '">Not taking any medicines, finish</button></div>';
    return out;
  }
  function vLabExtras(d) {
    var out = '<section class="card"><h3>Lab tests to collect payment for</h3><p class="small muted" style="margin:4px 0 8px">Patients join the lab queue only after paying for the tests they choose. Recorded payments appear in the patient app.</p>';
    out += (d.labDue || []).length ? '<div class="scroll"><table class="tbl"><tbody>' + d.labDue.map(function (x) { return '<tr><td><span class="token">' + esc(x.token) + '</span><div>' + esc(x.patient) + '</div></td><td>' + x.orders.map(function (o) { return '<label class="small" style="display:flex;gap:6px;align-items:center"><input type="checkbox" data-a="deskLabSel" data-v="' + x.visitId + '" data-o="' + o.id + '" ' + (o.selected ? 'checked' : '') + '>' + esc(o.test) + ' · ' + inr(o.price) + '</label>'; }).join('') + '</td><td class="num">' + inr(x.amount) + '</td><td>' + (x.amount > 0 ? recvBtns(x.paymentId) : '') + '</td></tr>'; }).join('') + '</tbody></table></div>' : '<p class="empty">No one is waiting to pay for lab tests.</p>';
    out += '</section><section class="card"><h3>Samples waiting for a report</h3>';
    out += (d.pendingReports || []).length ? d.pendingReports.map(function (r) { return '<div style="margin-top:12px"><b>' + esc(r.test) + '</b> <span class="small muted">· ' + esc(r.token) + ' · ' + esc(r.patient) + '</span><textarea id="rep-' + r.orderId + '" data-bind="reports.r' + r.orderId + '" placeholder="Result, for example: Glucose, fasting 112 mg/dL (reference 70-100)">' + esc(F.reports['r' + r.orderId] || '') + '</textarea><div class="actions" style="margin-top:8px"><button class="btn sm pri" data-a="publish" data-id="' + r.orderId + '">Publish report</button></div></div>'; }).join('') : '<p class="empty">No samples are waiting.</p>';
    return out + '</section>';
  }
  function vPharmExtras(d) {
    return '<section class="card"><h3>Medicine bills waiting for payment</h3>' + ((d.pharmacyDue || []).length ? '<div class="scroll"><table class="tbl"><tbody>' + d.pharmacyDue.map(function (x) { return '<tr><td><span class="token">' + esc(x.token) + '</span><div>' + esc(x.patient) + '</div></td><td>' + esc(x.label) + '</td><td class="num">' + inr(x.amount) + '</td><td>' + recvBtns(x.paymentId) + '</td></tr>'; }).join('') + '</tbody></table></div>' : '<p class="empty">No open bills.</p>') + '</section>';
  }

  /* ---------- admin ---------- */
  function vAdmin() {
    var a = D.adm; if (a == null) return '<p class="muted">Loading…</p>';
    var out = '<div class="stack">';
    if (tab === 'overview') {
      out += '<div class="tiles"><div class="tile"><div class="v">' + a.tokensToday + '</div><div class="l">Tokens issued today</div></div><div class="tile"><div class="v">' + a.waiting + '</div><div class="l">Waiting across all queues</div></div><div class="tile"><div class="v">' + (a.mae == null ? '–' : a.mae) + '<span class="small muted"> min</span></div><div class="l">Prediction error (MAE), baseline ' + (a.maeBaseline == null ? '–' : a.maeBaseline) + '</div></div><div class="tile"><div class="v">' + inr(a.collectedToday) + '</div><div class="l">Collected today</div></div></div>' +
        '<section class="card"><h3>Queues now</h3><div class="scroll"><table class="tbl" style="margin-top:8px"><thead><tr><th>Queue</th><th>Room</th><th class="num">Waiting</th><th class="num">In room</th><th class="num">New-arrival wait</th></tr></thead><tbody>' + a.queues.map(function (q) { return '<tr><td><b>' + esc(q.name) + '</b></td><td>' + esc(q.room) + '</td><td class="num">' + q.waiting + '</td><td class="num">' + q.serving + '</td><td class="num">' + q.minutes + ' min</td></tr>'; }).join('') + '</tbody></table></div></section>';
    } else if (tab === 'doctors') {
      out += '<section class="card"><h3>Doctors, daily limits and leave</h3><p class="small muted" style="margin:4px 0 10px">When a doctor goes on leave, waiting patients move to another doctor of the same department and keep their token. If nobody else is free, the token is cancelled and refunded.</p><div class="scroll"><table class="tbl"><thead><tr><th>Doctor</th><th>Fee</th><th>Daily limit</th><th>Today</th><th></th></tr></thead><tbody>' + a.map(function (d) {
        return '<tr><td><b>' + esc(d.name) + '</b><div class="small muted">' + esc(d.specialization) + ' · ' + esc(d.department) + '</div></td><td class="num">' + inr(d.fee) + '</td><td><span class="stepper"><button class="btn sm" data-a="limit" data-id="' + d.id + '" data-n="-2" aria-label="Lower limit">−</button><b>' + d.maxPerDay + '</b><button class="btn sm" data-a="limit" data-id="' + d.id + '" data-n="2" aria-label="Raise limit">+</button></span></td><td class="small">' + (d.onLeave ? pill('On leave', 'warn') : pill('Available', 'ok')) + '<div class="muted">' + d.issued + ' issued · ' + d.waiting + ' waiting</div></td><td><button class="btn sm" data-a="leave" data-id="' + d.id + '" data-on="' + (!d.onLeave) + '">' + (d.onLeave ? 'Mark available' : 'Mark on leave') + '</button></td></tr>'; }).join('') + '</tbody></table></div></section>';
    } else if (tab === 'departments') {
      out += '<section class="card"><h3>Departments and capacity</h3><p class="small muted" style="margin:4px 0 10px">Change staffing, service time or delay and every patient\'s predicted wait updates.</p><div class="scroll"><table class="tbl"><thead><tr><th>Department</th><th>Staff on duty</th><th>Minutes per patient</th><th>Delay (min)</th></tr></thead><tbody>' + a.map(function (d) {
        function st(field, val, step) { return '<span class="stepper"><button class="btn sm" data-a="dept" data-id="' + d.id + '" data-f="' + field + '" data-v="' + Math.max(field === 'currentDelayMinutes' ? 0 : 1, val - step) + '">−</button><b>' + val + '</b><button class="btn sm" data-a="dept" data-id="' + d.id + '" data-f="' + field + '" data-v="' + (val + step) + '">+</button></span>'; }
        return '<tr><td><b>' + esc(d.name) + '</b><div class="small muted">' + esc(d.type) + '</div></td><td>' + (d.type === 'CLINIC' ? '<span class="small muted">One doctor, own queue</span>' : st('staffAvailable', d.staffAvailable, 1) + ' <span class="small muted">of ' + d.staffNormal + '</span>') + '</td><td>' + st('avgServiceMinutes', d.avgServiceMinutes, 1) + '</td><td>' + st('currentDelayMinutes', d.currentDelayMinutes, 5) + '</td></tr>'; }).join('') + '</tbody></table></div></section>';
    } else if (tab === 'tests') {
      var n = F.newTest;
      out += '<section class="card"><p class="small muted" style="margin-bottom:10px">Patients see these rules the moment a doctor orders the test. Each order keeps its own copy, so changing a rule later does not change old orders.</p><div class="scroll"><table class="tbl"><thead><tr><th>Test</th><th>Fasting (h)</th><th>Water ok</th><th>Price (₹)</th><th>Extra instruction</th><th></th></tr></thead><tbody>' + a.map(function (t) {
        return '<tr><td><b>' + esc(t.name) + '</b><div class="small muted">' + esc(t.sampleType) + '</div></td><td><input type="number" min="0" max="24" id="t-f-' + t.id + '" value="' + t.fastingHours + '" aria-label="Fasting hours"></td><td><input type="checkbox" id="t-w-' + t.id + '" ' + (t.waterAllowed ? 'checked' : '') + ' aria-label="Water allowed"></td><td><input type="number" min="0" id="t-p-' + t.id + '" value="' + t.price + '" aria-label="Price"></td><td style="min-width:240px"><input id="t-n-' + t.id + '" value="' + esc(t.instructions) + '" aria-label="Instruction"></td><td><button class="btn sm" data-a="saveTest" data-id="' + t.id + '">Save</button></td></tr>'; }).join('') + '</tbody></table></div></section>' +
        '<section class="card"><h3>Add a test</h3><div class="form"><div class="row2"><div class="field"><label for="nt-n">Name</label><input id="nt-n" data-bind="newTest.name" value="' + esc(n.name) + '"></div><div class="field"><label for="nt-s">Sample</label><input id="nt-s" data-bind="newTest.sampleType" value="' + esc(n.sampleType) + '"></div></div><div class="row2"><div class="field"><label for="nt-f">Fasting hours</label><input id="nt-f" type="number" data-bind="newTest.fastingHours" data-num="1" value="' + n.fastingHours + '"></div><div class="field"><label for="nt-p">Price (₹)</label><input id="nt-p" type="number" data-bind="newTest.price" data-num="1" value="' + n.price + '"></div></div><div class="field"><label for="nt-i">Instruction</label><input id="nt-i" data-bind="newTest.instructions" value="' + esc(n.instructions) + '"></div><button class="btn pri" data-a="addTest">Add test</button></div></section>';
    } else if (tab === 'money') {
      out += '<section class="card"><p class="small muted" style="margin-bottom:10px">Every service is paid at its own stage, so unpaid amounts stay small and always have a name next to them. Paid figures are for today.</p><div class="scroll"><table class="tbl"><thead><tr><th>Stage</th><th class="num">Paid in app</th><th class="num">Paid at desk</th><th class="num">Waiting for payment</th></tr></thead><tbody>' + a.stages.map(function (s) { return '<tr><td><b>' + ({ DOCTOR: 'Consultation', LAB: 'Lab tests', PHARMACY: 'Medicines' }[s.stage]) + '</b></td><td class="num">' + inr(s.app) + '</td><td class="num">' + inr(s.desk) + '</td><td class="num">' + inr(s.due) + '</td></tr>'; }).join('') + '<tr><td><b>Total paid today</b></td><td class="num" colspan="3"><b>' + inr(a.totalPaid) + '</b></td></tr></tbody></table></div></section><section class="card"><h3>Recent receipts</h3>' + (a.recent.length ? '<div class="scroll"><table class="tbl" style="margin-top:8px"><tbody>' + a.recent.map(function (r) { return '<tr><td class="mono">' + esc(r.receiptNo) + '</td><td class="token">' + esc(r.token) + '</td><td>' + esc(r.label) + '</td><td>' + esc(r.method) + (r.channel === 'DESK' ? ' at desk' : ' in app') + '</td><td class="mono small">' + hm(r.paidAt) + '</td><td class="num">' + inr(r.amount) + '</td></tr>'; }).join('') + '</tbody></table></div>' : '<p class="empty">No payments yet today.</p>') + '</section>';
    } else if (tab === 'accuracy') {
      out += '<section class="card"><h3>Predicted wait versus actual wait</h3><p class="small muted" style="margin:4px 0 10px">Samples: ' + a.samples + '. Model error ' + (a.mae == null ? '–' : a.mae) + ' min, simple baseline ' + (a.maeBaseline == null ? '–' : a.maeBaseline) + ' min (the baseline ignores staffing and delays). Lower is better.</p><div class="scroll"><table class="tbl"><thead><tr><th>Token</th><th>Queue</th><th class="num">Predicted</th><th class="num">Baseline</th><th class="num">Actual</th><th>Factors</th></tr></thead><tbody>' + (a.rows.length ? a.rows.map(function (r) { return '<tr><td class="token">' + esc(r.token) + '</td><td>' + esc(r.queue) + '</td><td class="num">' + r.predicted + '</td><td class="num">' + r.baseline + '</td><td class="num">' + r.actual + '</td><td class="small">' + esc(r.factors) + '</td></tr>'; }).join('') : '<tr><td colspan="6" class="empty">No calls yet.</td></tr>') + '</tbody></table></div></section>';
    } else if (tab === 'staff') {
      var s = F.newStaff;
      out += '<section class="card"><h3>Staff logins</h3><div class="scroll"><table class="tbl" style="margin-top:8px"><thead><tr><th>Login</th><th>Name</th><th>Role</th></tr></thead><tbody>' + a.map(function (u) { return '<tr><td class="mono">' + esc(u.loginId) + '</td><td>' + esc(u.name) + '</td><td>' + esc(u.role) + '</td></tr>'; }).join('') + '</tbody></table></div></section>' +
        '<section class="card"><h3>Add a staff login</h3><div class="form"><div class="row2"><div class="field"><label for="ns-l">Login ID</label><input id="ns-l" data-bind="newStaff.loginId" value="' + esc(s.loginId) + '" autocapitalize="none"></div><div class="field"><label for="ns-p">Password (6+ characters)</label><input id="ns-p" type="password" data-bind="newStaff.password" value="' + esc(s.password) + '"></div></div><div class="row2"><div class="field"><label for="ns-n">Name</label><input id="ns-n" data-bind="newStaff.name" value="' + esc(s.name) + '"></div><div class="field"><label for="ns-r">Role</label><select id="ns-r" data-bind="newStaff.role">' + ['RECEPTION', 'DOCTOR', 'LAB', 'PHARMACY', 'ADMIN'].map(function (r) { return '<option ' + (s.role === r ? 'selected' : '') + '>' + r + '</option>'; }).join('') + '</select></div></div>' +
        (s.role === 'DOCTOR' ? '<div class="field"><label for="ns-d">Doctor</label><select id="ns-d" data-bind="newStaff.doctorId"><option value="">Choose</option>' + (D.docs || []).map(function (d) { return '<option value="' + d.id + '" ' + (String(s.doctorId) === String(d.id) ? 'selected' : '') + '>' + esc(d.name) + '</option>'; }).join('') + '</select></div>' : '') + '<button class="btn pri" data-a="addStaff">Create login</button></div></section>';
    } else if (tab === 'screens') {
      out += '<section class="card"><h3>Hospital screens</h3><p class="small muted" style="margin:4px 0 10px">Open one of these on the TV outside each room, lab or pharmacy. It refreshes every 5 seconds and shows tokens only.</p><div class="row">' + a.map(function (s) { return '<a class="btn sm" target="_blank" rel="noopener" href="/screen.html?key=' + encodeURIComponent(s.key) + '">' + esc(s.room) + ' · ' + esc(s.name) + '</a>'; }).join('') + '</div></section>';
    }
    return out + '</div>';
  }

  /* ---------- actions ---------- */
  function checkedOrders(visitId, flipId) {
    var v = D.detail, ids = [];
    (v.labOrders || []).forEach(function (o) { if (o.status !== 'ORDERED') return; var on = o.selected; if (String(o.id) === String(flipId)) on = !on; if (on) ids.push(o.id); });
    return ids;
  }
  function onClick(ev) {
    var el = ev.target.closest('[data-a]'); if (!el || el.disabled) return;
    var a = el.dataset.a, d = el.dataset, L = F.login;
    switch (a) {
      case 'ltab': L.tab = d.v; L.err = ''; L.step = 'form'; return draw();
      case 'mode': L.mode = d.v; L.err = ''; return draw();
      case 'back': L.step = 'form'; L.code = ''; L.err = ''; return draw();
      case 'sendOtp': L.err = ''; return api('POST', '/api/auth/otp/request', { mobile: L.mobile, register: L.mode === 'reg', name: L.name }).then(function (r) { L.step = 'otp'; L.devOtp = r.devOtp || ''; L.code = ''; draw(); }).catch(function (e) { L.err = e.message; draw(); });
      case 'verifyOtp': return api('POST', '/api/auth/otp/verify', { mobile: L.mobile, code: L.code, register: L.mode === 'reg', name: L.name, age: L.age }).then(function (r) { S = { token: r.token, role: r.role, name: r.name, activeP: r.patients[0] && r.patients[0].id }; saveAuth(); D = { patients: r.patients, account: r.account }; tab = 'visit'; F.login.step = 'form'; F.login.code = ''; refresh(); }).catch(function (e) { L.err = e.message; draw(); });
      case 'staffLogin': return api('POST', '/api/auth/staff/login', { loginId: L.loginId, password: L.password }).then(function (r) { S = { token: r.token, role: r.role, name: r.name, doctorId: r.doctorId }; saveAuth(); D = {}; tab = null; F.login.password = ''; refresh(); }).catch(function (e) { L.err = e.message; draw(); });
      case 'logout': return logout();
      case 'tab': tab = d.v; D.detail = null; return refresh();
      case 'useProfile': S.activeP = +d.id; saveAuth(); tab = 'visit'; return refresh();
      case 'addProfile': return api('POST', '/api/p/patients', { name: F.fam.name, age: F.fam.age ? +F.fam.age : null, relation: F.fam.relation }).then(function (p) { D.patients.push(p); S.activeP = p.id; saveAuth(); F.fam = { name: '', age: '', relation: 'Father' }; tab = 'book'; toast(p.name + ' added. Booking for them now.'); return refresh(); }).catch(function (e) { toast(e.message); });
      // booking
      case 'selDept': F.book = { dept: +d.v, doc: null, slot: null }; return refresh();
      case 'selDoc': F.book.doc = d.v === 'any' ? 'any' : +d.v; F.book.slot = null; return refresh();
      case 'selSlot': F.book.slot = d.v; return draw();
      case 'book': return api('POST', '/api/p/visits', { patientId: activeP().id, departmentId: F.book.dept, doctorId: F.book.doc === 'any' ? null : F.book.doc, slot: F.book.slot }).then(function (v) { F.book = { dept: null, doc: null, slot: null }; tab = 'visit'; toast('Token ' + v.token + ' booked with ' + v.doctor.name + '. Pay the fee to join the queue.'); return refresh(); }).catch(function (e) { toast(e.message); });
      case 'cancel': return act('POST', '/api/p/visits/' + d.id + '/cancel', {}, function (r) { return r.message; });
      case 'presence': return act('POST', '/api/p/visits/' + d.id + '/presence', { presence: d.v }, d.v === 'ON_THE_WAY' ? 'Thanks. The desk can see you are on your way.' : 'Thanks. The desk can see you have reached.');
      case 'pay': return act('POST', '/api/p/payments/' + d.id + '/pay', { method: 'UPI' }, function (r) { return 'Payment received. Receipt ' + r.receiptNo + '.'; });
      case 'labSel': return act('POST', '/api/p/visits/' + d.id + '/lab-select', { orderIds: checkedOrders(d.id, d.o) });
      case 'labSkip': return act('POST', '/api/p/visits/' + d.id + '/lab-skip', {}, 'Lab tests skipped for now.');
      case 'rebook': return act('POST', '/api/p/lab-orders/' + d.o + '/rebook', {}, function (r) { return 'Lab token ' + r.token + ' issued. No new fee.'; }, function () { tab = 'visit'; });
      case 'openFile': return fetch('/api/p/uploads/' + d.id + '/file', { headers: { Authorization: 'Bearer ' + S.token } }).then(function (r) { return r.blob(); }).then(function (b) { window.open(URL.createObjectURL(b), '_blank'); }).catch(function () { toast('Could not open the file.'); });
      // reception
      case 'record': return act('POST', '/api/s/payments/' + d.id + '/record', { method: d.m }, function (r) { return d.m + ' recorded. Receipt ' + r.receiptNo + '. The patient sees it in the app.'; });
      case 'walkin': return api('POST', '/api/s/reception/walkin', { name: F.walk.name, mobile: F.walk.mobile, departmentId: F.walk.departmentId ? +F.walk.departmentId : null, doctorId: F.walk.doctorId ? +F.walk.doctorId : null }).then(function (v) { toast('Token ' + v.token + ' created with ' + v.doctor.name + '. Collect the fee below.'); F.walk.name = ''; F.walk.mobile = ''; return refresh(); }).catch(function (e) { toast(e.message); });
      case 'reached': return act('POST', '/api/s/visits/' + d.id + '/presence', { presence: 'REACHED' }, 'Marked as reached.');
      case 'shift': { var sel = document.getElementById('sh-' + d.id); if (!sel || !sel.value) return toast('Choose a doctor first.'); return act('POST', '/api/s/reception/shift', { entryId: +d.id, doctorId: +sel.value }, 'Patient shifted. The token stays the same.'); }
      // desks
      case 'callNext': return act('POST', '/api/s/queue/call-next', {}, function (r) { return 'Called ' + r.token + '.'; });
      case 'start': return act('POST', '/api/s/queue/start', { entryId: +d.id });
      case 'skip': return act('POST', '/api/s/queue/skip', { entryId: +d.id }, 'Skipped. You can put the token back in line later.');
      case 'requeue': return act('POST', '/api/s/queue/requeue', { entryId: +d.id }, 'Put back at the end of the line.');
      case 'delay': return act('POST', '/api/s/delay', { minutes: Math.max(0, D.desk.delay + (+d.n)) });
      case 'rxAdd': F.rx.meds.push({ name: '', dose: '', frequency: '', days: '' }); return draw();
      case 'rxDel': F.rx.meds.splice(+d.n, 1); if (!F.rx.meds.length) F.rx.meds.push({ name: '', dose: '', frequency: '', days: '' }); return draw();
      case 'rxTest': F.rx.tests[d.t] = !F.rx.tests[d.t]; return;
      case 'consultDone': return act('POST', '/api/s/doctor/finish', { entryId: +d.id, advice: F.rx.advice, followUp: F.rx.follow, meds: F.rx.meds.filter(function (m) { return m.name.trim(); }), labTestIds: Object.keys(F.rx.tests).filter(function (k) { return F.rx.tests[k]; }).map(Number) }, 'Consultation finished. The token moves on.', function () { F.rxFor = null; });
      case 'deferSel': F.defer[d.o] = !F.defer[d.o]; return;
      case 'labFinish': return act('POST', '/api/s/lab/finish', { entryId: +d.id, deferOrderIds: Object.keys(F.defer).filter(function (k) { return F.defer[k]; }).map(Number) }, 'Samples collected.', function () { F.defer = {}; });
      case 'deskLabSel': { var vis = (D.desk.labDue || []).find(function (x) { return String(x.visitId) === d.v; }); var ids = vis.orders.filter(function (o) { return String(o.id) === d.o ? !o.selected : o.selected; }).map(function (o) { return o.id; }); return act('POST', '/api/s/lab/select', { visitId: +d.v, orderIds: ids }); }
      case 'publish': return act('POST', '/api/s/lab/report', { orderId: +d.id, resultText: F.reports['r' + d.id] || '' }, 'Report published.');
      case 'takenSel': F.taken[d.m] = !(F.taken[d.m] === undefined ? !!((D.desk.serving[0].items.find(function (i) { return String(i.id) === d.m; }) || {}).taken) : F.taken[d.m]); return;
      case 'medBill': { var s0 = D.desk.serving.find(function (x) { return String(x.entryId) === d.id; }); var taken = s0.items.filter(function (m) { return F.taken[m.id] === undefined ? m.taken : F.taken[m.id]; }).map(function (m) { return m.id; }); if (s0.bill) { /* reopen: void bill by sending the same list unchanged */ } return act('POST', '/api/s/pharmacy/bill', { entryId: +d.id, takenItemIds: taken }, function (r) { return r.amount ? 'Bill of ' + inr(r.amount) + ' sent to the patient.' : 'No medicines taken.'; }); }
      case 'medNone': return act('POST', '/api/s/pharmacy/bill', { entryId: +d.id, takenItemIds: [] }, 'No medicines taken.', function () { return api('POST', '/api/s/pharmacy/finish', { entryId: +d.id }).then(function () { F.taken = {}; }); });
      case 'pharmFinish': return act('POST', '/api/s/pharmacy/finish', { entryId: +d.id }, 'Medicines dispensed. Visit complete.', function () { F.taken = {}; });
      // admin
      case 'limit': { var doc = D.adm.find(function (x) { return String(x.id) === d.id; }); return act('PUT', '/api/a/doctors/' + d.id, { maxPerDay: doc.maxPerDay + (+d.n) }); }
      case 'leave': return act('POST', '/api/a/doctors/' + d.id + '/leave', { on: d.on === 'true' }, function (r) { return r.message; });
      case 'dept': { var body = {}; body[d.f] = +d.v; return act('PUT', '/api/a/departments/' + d.id, body); }
      case 'saveTest': return act('PUT', '/api/a/lab-tests/' + d.id, { fastingHours: +document.getElementById('t-f-' + d.id).value, waterAllowed: document.getElementById('t-w-' + d.id).checked, price: +document.getElementById('t-p-' + d.id).value, instructions: document.getElementById('t-n-' + d.id).value }, 'Saved.');
      case 'addTest': return act('POST', '/api/a/lab-tests', F.newTest, 'Test added.', function () { F.newTest = { name: '', sampleType: 'Blood', fastingHours: 0, price: 0, instructions: '' }; });
      case 'addStaff': return act('POST', '/api/a/staff', { loginId: F.newStaff.loginId, password: F.newStaff.password, name: F.newStaff.name, role: F.newStaff.role, doctorId: F.newStaff.doctorId ? +F.newStaff.doctorId : null }, 'Login created.', function () { F.newStaff = { loginId: '', password: '', name: '', role: 'RECEPTION', doctorId: '' }; });
    }
  }
  function onInput(ev) { var el = ev.target; if (el.dataset && el.dataset.bind) setPath(F, el.dataset.bind, el.type === 'checkbox' ? el.checked : (el.dataset.num ? Number(el.value) || 0 : el.value)); }
  function onChange(ev) {
    var el = ev.target, d = el.dataset || {};
    if (d.bind) { onInput(ev); if (el.tagName === 'SELECT') draw(); return; }
    if (d.change === 'profile') { S.activeP = +el.value; saveAuth(); return refresh(); }
    if (d.change === 'upload') {
      var f = el.files && el.files[0]; if (!f) return;
      var fd = new FormData(); fd.append('file', f);
      api('POST', '/api/p/patients/' + activeP().id + '/uploads', fd, true).then(function () { toast('Uploaded ' + f.name); return refresh(); }).catch(function (e) { toast(e.message); });
    }
  }
  document.addEventListener('click', onClick);
  document.addEventListener('input', onInput);
  document.addEventListener('change', onChange);
  document.addEventListener('keydown', function (e) {
    if (e.key !== 'Enter' || S.token) return; var b = e.target && e.target.dataset && e.target.dataset.bind;
    var m = { 'login.mobile': 'sendOtp', 'login.name': 'sendOtp', 'login.age': 'sendOtp', 'login.code': 'verifyOtp', 'login.loginId': 'staffLogin', 'login.password': 'staffLogin' }[b];
    if (m) { e.preventDefault(); var fake = document.createElement('button'); fake.dataset.a = m; document.body.appendChild(fake); fake.click(); fake.remove(); }
  });

  /* ---------- start and live refresh (every 5 seconds, not while someone is typing) ---------- */
  function typing() { var a = document.activeElement; return a && (a.tagName === 'TEXTAREA' || (a.tagName === 'INPUT' && a.type !== 'checkbox' && a.type !== 'file') || a.tagName === 'SELECT') && app.contains(a); }
  setInterval(function () { if (!S.token || document.hidden || typing()) return; refresh(); }, 5000);
  if (S.token && S.role === 'PATIENT') { /* patients list is reloaded on start */ }
  refresh();
})();
