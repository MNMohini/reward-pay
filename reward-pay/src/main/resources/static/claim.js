const $ = id => document.getElementById(id);
const views = ['startForm', 'otpForm', 'upiForm', 'result', 'statusForm'];
const rupees = p => '₹' + (p / 100).toLocaleString('en-IN', {maximumFractionDigits: 2});
let challengeId, claimToken, timer;

function show(view, focus) {
  views.forEach(v => $(v).hidden = v !== view);
  $('error').hidden = true;
  $('toggle').textContent = view === 'statusForm' ? 'Claim a reward' : 'Check claim status';
  if (focus) $(focus).focus();
}
function stub(amount, note) {
  $('amount').textContent = amount ? rupees(amount) : '₹ ? ? ?';
  $('stubNote').textContent = note || 'Enter your code to see the amount';
}
async function api(path, body) {
  let res;
  try {
    res = await fetch('api/public/' + path, body
      ? {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)} : {});
  } catch { throw new Error('No connection. Check your internet and try again.'); }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error && res.status < 500 ? data.error : 'Something went wrong. Try again in a minute.');
  return data;
}
async function run(button, work) {
  button.disabled = true;
  $('error').hidden = true;
  try { await work(); }
  catch (e) { $('error').textContent = e.message; $('error').hidden = false; }
  finally { button.disabled = false; }
}
function onSubmit(id, work) {
  $(id).addEventListener('submit', e => { e.preventDefault(); run(e.submitter || $(id).querySelector('.primary'), work); });
}
function countdown(seconds) {
  clearInterval(timer);
  const end = Date.now() + seconds * 1000;
  const tick = () => {
    const left = Math.ceil((end - Date.now()) / 1000);
    $('resend').disabled = left > 0;
    $('resend').textContent = left > 0 ? `Resend OTP in ${left}s` : 'Resend OTP';
    if (left <= 0) clearInterval(timer);
  };
  tick();
  timer = setInterval(tick, 500);
}
async function sendOtp() {
  const r = await api('start', {code: $('code').value, mobile: $('mobile').value});
  challengeId = r.challengeId;
  $('otpTo').textContent = $('mobile').value;
  $('otp').value = '';
  show('otpForm', 'otp');
  countdown(r.resendAfterSeconds);
}
const TEXT = {
  PENDING: ['Claim received', 'We are checking your claim. The money goes to your UPI ID once it is approved.'],
  PROCESSING: ['Payment on its way', 'Your bank is processing the payment. Check again in a little while.'],
  PAID: ['Reward paid', 'The money has been sent to your UPI ID.'],
  FAILED: ['Payment did not go through', 'We will try again. Contact support if your UPI ID was wrong.'],
  REJECTED: ['Claim not approved', '']
};
function showResult(c) {
  const [title, text] = TEXT[c.status];
  $('resTitle').textContent = title;
  $('resText').textContent = c.reason || text;
  $('resList').replaceChildren(...[['Reference', c.reference], ['UPI ID', c.upiId], ['Bank UTR', c.utr]]
    .filter(r => r[1]).map(([k, v]) => {
      const row = document.createElement('div'), dt = document.createElement('dt'), dd = document.createElement('dd');
      dt.textContent = k; dd.textContent = v; row.append(dt, dd); return row;
    }));
  stub(c.amountPaise, c.campaign);
  show('result', 'result');
}

$('code').addEventListener('input', e => {
  if (e.target.selectionStart !== e.target.value.length) return;
  const raw = e.target.value.replace(/[^a-z0-9]/gi, '').toUpperCase().slice(0, 12);
  e.target.value = raw.replace(/(.{4})(?=.)/g, '$1-');
});
onSubmit('startForm', sendOtp);
$('resend').onclick = async () => {
  try { await sendOtp(); } catch (e) { $('error').textContent = e.message; $('error').hidden = false; }
};
$('back').onclick = () => show('startForm', 'mobile');
onSubmit('otpForm', async () => {
  const r = await api('verify', {challengeId, otp: $('otp').value});
  claimToken = r.claimToken;
  stub(r.amountPaise, r.campaign);
  show('upiForm', 'name');
});
onSubmit('upiForm', async () => {
  showResult(await api('claim', {claimToken, name: $('name').value, upiId: $('upi').value}));
});
onSubmit('statusForm', async () => showResult(await api('status', {reference: $('ref').value, mobile: $('refMobile').value})));
function restart() { $('startForm').reset(); $('upiForm').reset(); stub(); show('startForm', 'code'); }
$('again').onclick = restart;
$('toggle').onclick = () => {
  if ($('statusForm').hidden) { stub(null, 'Enter your reference to see the amount'); show('statusForm', 'ref'); } else restart();
};

api('config').then(c => {
  $('brand').textContent = c.brand;
  document.title = 'Claim your reward | ' + c.brand;
  $('test').hidden = !c.testMode;
  if (c.support) $('support').textContent = 'Help: ' + c.support;
}).catch(() => {});
const linked = new URLSearchParams(location.search).get('code');   // QR code link: /?code=XXXX
if (linked) { $('code').value = linked.toUpperCase(); $('mobile').focus(); }
