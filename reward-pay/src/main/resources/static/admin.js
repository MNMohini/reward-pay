const $ = id => document.getElementById(id);
const rupees = p => '₹' + (p / 100).toLocaleString('en-IN', {maximumFractionDigits: 2});
const LABEL = {PENDING: 'Waiting', PROCESSING: 'Processing', PAID: 'Paid', FAILED: 'Failed', REJECTED: 'Rejected'};
let status = 'PENDING', page = 0, listCall = 0;

function el(tag, props, ...kids) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...kids.filter(k => k !== null && k !== undefined));
  return node;
}
async function api(path, body) {
  let res;
  try {
    res = await fetch('api/admin/' + path, body === undefined ? {} : {
      method: 'POST', headers: {'Content-Type': 'application/json', 'X-Reward-Admin': '1'}, body: JSON.stringify(body)});
  } catch { throw new Error('No connection to the server.'); }
  const data = await res.json().catch(() => ({}));
  if (res.status === 401 && path !== 'login') showLogin();
  if (!res.ok) throw new Error(data.error && res.status < 500 ? data.error : 'Something went wrong. Check the server log.');
  return data;
}
function say(text, bad) {
  $('msg').textContent = text;
  $('msg').className = bad ? 'msg bad' : 'msg';
  $('msg').hidden = !text;
}
const guard = work => work().catch(e => say(e.message, true));

/* One dialog for every confirm and small form. */
function ask({title, text = '', ok, fields = [], work}) {
  $('dlgTitle').textContent = title;
  $('dlgText').textContent = text;
  $('dlgText').hidden = !text;
  $('dlgOk').textContent = ok;
  $('dlgError').hidden = true;
  $('dlgFields').replaceChildren(...fields.map(f => el('div', {},
    el('label', {htmlFor: 'f_' + f.id, textContent: f.label}),
    el('input', {id: 'f_' + f.id, type: f.type || 'text', value: f.value || '', maxLength: 200}))));
  $('dlgForm').onsubmit = async e => {
    e.preventDefault();
    $('dlgOk').disabled = true;
    $('dlgError').hidden = true;
    try {
      await work(Object.fromEntries(fields.map(f => [f.id, $('f_' + f.id).value])));
      $('dlg').close();
    } catch (err) {
      $('dlgError').textContent = err.message;
      $('dlgError').hidden = false;
    } finally { $('dlgOk').disabled = false; }
  };
  $('dlg').showModal();
}
$('dlgCancel').onclick = () => $('dlg').close();

/* ---- claims ---- */
async function act(c, path, body = {}) {
  const r = await api(`claims/${c.id}/${path}`, body);
  say(`${r.reference}: ${LABEL[r.status]}${r.note ? '. ' + r.note : ''}`, r.status === 'FAILED');
  await loadClaims();
}
function actions(c) {
  const btn = (text, cls, onclick) => el('button', {textContent: text, className: cls, onclick});
  const approve = label => btn(label, 'primary', () => ask({title: `Pay ${rupees(c.amountPaise)} to ${c.name}?`,
    text: `UPI ID: ${c.upiId}. A completed payment cannot be undone from here.`, ok: `Pay ${rupees(c.amountPaise)}`,
    work: () => act(c, 'approve')}));
  const reject = btn('Reject', 'link', () => ask({title: `Reject ${c.reference}?`, text: 'The customer sees this reason.',
    ok: 'Reject claim', fields: [{id: 'note', label: 'Reason'}], work: v => act(c, 'reject', v)}));
  const upi = btn('Change UPI', 'link', () => ask({title: `Change UPI ID for ${c.reference}`, ok: 'Save UPI ID',
    fields: [{id: 'upiId', label: 'UPI ID', value: c.upiId}], work: v => act(c, 'upi', v)}));
  if (c.status === 'PENDING') return [approve('Approve and pay'), upi, reject];
  if (c.status === 'FAILED') return [approve('Pay again'), upi, reject];
  if (c.status === 'PROCESSING') return [btn('Check status', '', () => guard(() => act(c, 'refresh'))),
    btn('Mark failed', 'link', () => ask({title: `Mark ${c.reference} as failed?`,
      text: 'Do this only after the gateway dashboard shows that no money was sent. Otherwise the customer could be paid twice.',
      ok: 'Mark failed', fields: [{id: 'note', label: 'What did the dashboard show?'}], work: v => act(c, 'mark-failed', v)}))];
  return [];
}
async function loadClaims() {
  const call = ++listCall;
  const d = await api('claims?' + new URLSearchParams({status, q: $('q').value, page}));
  if (call !== listCall) return;
  const all = Object.values(d.totals).reduce((a, t) => ({count: a.count + t.count, amountPaise: a.amountPaise + t.amountPaise}), {count: 0, amountPaise: 0});
  $('filters').replaceChildren(...[...Object.entries(LABEL), ['', 'All']].map(([key, label]) => {
    const t = key ? d.totals[key] : all;
    const b = el('button', {onclick: () => { status = key; page = 0; guard(loadClaims); }},
      label, el('b', {textContent: t.count}), el('small', {textContent: rupees(t.amountPaise)}));
    b.setAttribute('aria-pressed', key === status);
    return b;
  }));
  $('rows').replaceChildren(...d.rows.map(c => el('tr', {},
    el('td', {}, c.reference, el('small', {textContent: c.campaign}), el('small', {textContent: c.createdAt})),
    el('td', {}, c.name, el('small', {textContent: c.mobile})),
    el('td', {textContent: c.upiId}),
    el('td', {className: 'num', textContent: rupees(c.amountPaise)}),
    el('td', {}, el('span', {className: 'st ' + c.status, textContent: LABEL[c.status]}),
      c.utr && c.status === 'PAID' ? el('small', {textContent: 'UTR ' + c.utr}) : null,
      c.note ? el('small', {textContent: c.note}) : null),
    el('td', {}, el('div', {className: 'acts'}, ...actions(c))))));
  $('noClaims').hidden = d.rows.length > 0;
  $('pageInfo').textContent = d.total ? `${page * d.pageSize + 1} to ${page * d.pageSize + d.rows.length} of ${d.total}` : '';
  $('prev').disabled = page === 0;
  $('next').disabled = (page + 1) * d.pageSize >= d.total;
  $('export').href = 'api/admin/claims-export?status=' + status;
}
let typing;
$('q').oninput = () => { clearTimeout(typing); typing = setTimeout(() => { page = 0; guard(loadClaims); }, 250); };
$('prev').onclick = () => { page--; guard(loadClaims); };
$('next').onclick = () => { page++; guard(loadClaims); };

/* ---- campaigns ---- */
async function loadCampaigns() {
  const list = await api('campaigns');
  $('campRows').replaceChildren(...list.map(c => el('tr', {},
    el('td', {}, c.name, el('small', {textContent: `${c.maxPerMobile} per mobile`})),
    el('td', {}, `${c.startsOn} to ${c.endsOn}`),
    el('td', {className: 'num', textContent: `${c.usedCodes} of ${c.codes}`}),
    el('td', {className: 'num', textContent: rupees(c.budgetPaise)}),
    el('td', {}, el('span', {className: c.active ? 'st on' : 'st', textContent: c.active ? 'Active' : 'Paused'})),
    el('td', {}, el('div', {className: 'acts'},
      el('button', {textContent: 'Add codes', onclick: () => ask({title: `Add codes to ${c.name}`, ok: 'Create codes',
        fields: [{id: 'count', label: 'How many codes', type: 'number', value: '100'}, {id: 'amountRupees', label: 'Amount per code (₹)', type: 'number', value: '50'}],
        work: async v => { await api(`campaigns/${c.id}/codes`, {count: +v.count, amountRupees: +v.amountRupees}); say(`${v.count} codes added to ${c.name}.`); await loadCampaigns(); }})}),
      c.codes ? el('a', {className: 'link', textContent: 'Download codes', href: `api/admin/campaigns/${c.id}/codes-export`}) : null,
      el('button', {className: 'link', textContent: c.active ? 'Pause' : 'Resume',
        onclick: () => guard(async () => { await api(`campaigns/${c.id}/active`, {active: !c.active}); await loadCampaigns(); })}))))));
  $('noCampaigns').hidden = list.length > 0;
}
$('newCampaign').onsubmit = e => {
  e.preventDefault();
  guard(async () => {
    await api('campaigns', {name: $('cName').value, startsOn: $('cFrom').value, endsOn: $('cTo').value, maxPerMobile: +$('cMax').value});
    say(`${$('cName').value} created. Now add codes to it.`);
    e.target.reset();
    await loadCampaigns();
  });
};

/* ---- session and tabs ---- */
function tab(name) {
  say('');
  for (const [id, btn] of [['claims', 'tabClaims'], ['campaigns', 'tabCampaigns']]) {
    $(id).hidden = id !== name;
    id === name ? $(btn).setAttribute('aria-current', 'page') : $(btn).removeAttribute('aria-current');
  }
  guard(name === 'claims' ? loadClaims : loadCampaigns);
}
$('tabClaims').onclick = () => tab('claims');
$('tabCampaigns').onclick = () => tab('campaigns');
function showLogin() { if ($('dlg').open) $('dlg').close(); $('app').hidden = true; $('login').hidden = false; $('user').focus(); }
function showApp() { $('login').hidden = true; $('app').hidden = false; tab('claims'); }
$('login').onsubmit = async e => {
  e.preventDefault();
  $('loginError').hidden = true;
  try {
    await api('login', {username: $('user').value, password: $('pass').value});
    $('pass').value = '';
    showApp();
  } catch (err) { $('loginError').textContent = err.message; $('loginError').hidden = false; }
};
$('logout').onclick = () => guard(async () => { await api('logout', {}); showLogin(); });

fetch('api/public/config').then(r => r.json()).then(c => { $('brand').textContent = c.brand; $('test').hidden = !c.testMode; }).catch(() => {});
api('me').then(showApp).catch(showLogin);
