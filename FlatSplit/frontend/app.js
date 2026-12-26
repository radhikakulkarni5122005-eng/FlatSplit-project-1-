'use strict';
/* FlatSplit frontend: plain JS, talks to the Java REST API under /api. */

const $ = s => document.querySelector(s);
const S = { people: [], bills: [], balances: [], plan: [], payments: [] };
const F = { mode: 'EQUAL', inc: {}, w: {} };           // bill-form state (survives refreshes)
const COLORS = ['#0f766e', '#7c3aed', '#c2410c', '#2563eb', '#be185d', '#4d7c0f'];

const money = n => '₹' + Number(n).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const niceDate = d => new Date(d + 'T00:00:00').toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
const todayISO = () => { const d = new Date(); d.setMinutes(d.getMinutes() - d.getTimezoneOffset()); return d.toISOString().slice(0, 10); };

/** Safe DOM builder: text always goes in as text nodes, never as HTML. */
function h(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k === 'class') e.className = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
    else if (v !== false && v != null) e.setAttribute(k, v);
  }
  kids.flat().forEach(c => { if (c === false || c == null) return; e.append(c instanceof Node ? c : String(c)); });
  return e;
}

async function api(path, method = 'GET', body) {
  const r = await fetch('/api' + path, {
    method, headers: { 'Content-Type': 'application/json' }, body: body ? JSON.stringify(body) : undefined
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(data.error || r.statusText);
  return data;
}

let toastTimer;
function toast(msg, isErr = false) {
  const t = $('#toast');
  t.textContent = msg;
  t.className = 'show' + (isErr ? ' err' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (t.className = ''), 3000);
}
const guard = fn => async (...a) => { try { await fn(...a); } catch (e) { toast(e.message, true); } };

async function refresh() {
  const [people, bills, balances, plan, payments] = await Promise.all([
    api('/flatmates'), api('/bills'), api('/balances'), api('/settle-plan'), api('/payments')]);
  Object.assign(S, { people, bills, balances, plan, payments });
  if (F.editing != null && !bills.some(b => b.id === F.editing)) { render(); resetForm(); return; }
  render();
}

/** Understands "250", "2,50,190", "₹1,250.50", " 190 ". Returns a number, or NaN when it is not a valid rupee amount. */
function parseAmount(raw) {
  const s = String(raw).replace(/[₹\s,]/g, '');
  return /^\d+(\.\d{1,2})?$/.test(s) ? parseFloat(s) : NaN;
}

/* ------------------------------------------------------------ split maths (preview only; server is authoritative) */
function split(totalCents, items) {
  const sum = items.reduce((a, x) => a + x.w, 0), out = new Map();
  let used = 0;
  items.forEach(x => { const s = Math.floor(totalCents * x.w / sum + 1e-9); out.set(x.id, s); used += s; });
  for (let left = totalCents - used, k = 0; left > 0; left--, k++) {
    const id = items[k % items.length].id; out.set(id, out.get(id) + 1);
  }
  return out;
}

/* ------------------------------------------------------------ rendering */
function render() {
  renderStats(); renderSearch(); renderBalances(); renderPlan(); renderPayments(); renderBills(); renderPeople(); renderForm();
}

function renderStats() {
  const spent = S.bills.reduce((a, b) => a + Number(b.total), 0);
  const outstanding = S.balances.reduce((a, b) => a + Math.max(0, Number(b.net)), 0);
  const cards = [['Total spent', money(spent)], ['Bills', S.bills.length], ['Flatmates', S.people.length], ['Still to settle', money(outstanding)]];
  $('#stats').replaceChildren(...cards.map(([k, v]) => h('div', { class: 'stat' }, h('div', { class: 'k' }, k), h('div', { class: 'v' }, v))));
}

const avatar = (name, i) => h('div', { class: 'avatar', style: `background:${COLORS[i % COLORS.length]}` }, name.charAt(0).toUpperCase());

/* ------------------------------------------------------------ "paid for" lines, pay button, search */
const paidFor = id => S.bills.filter(b => b.paidById === id);

/** "Aarav paid for: Monthly rent ₹48,000.00  LPG cylinder ₹1,100.00" */
function forLine(id, lead) {
  const list = paidFor(id);
  return h('div', { class: 'for' }, lead,
    ...(list.length ? list.map(b => h('span', { class: 'chip', title: b.category }, `${b.title} ${money(b.total)}`)) : ['nothing yet']));
}

/** Records one suggested payment (used by Settle up and by the search results). */
const payTransfer = t => guard(async () => {
  await api('/payments', 'POST', { from: t.fromId, to: t.toId, amount: Number(t.amount) });
  toast(`${t.from} → ${t.to}: ${money(t.amount)} recorded`); await refresh();
});

function personResult(p) {
  const i = S.people.indexOf(p), b = S.balances.find(x => x.flatmateId === p.id), net = b ? Number(b.net) : 0;
  const owes = S.plan.filter(t => t.fromId === p.id), gets = S.plan.filter(t => t.toId === p.id);
  const made = S.payments.filter(x => x.fromId === p.id), got = S.payments.filter(x => x.toId === p.id);
  const paidBack = made.reduce((a, x) => a + Number(x.amount), 0), toPay = owes.reduce((a, t) => a + Number(t.amount), 0);
  const [label, cls] = net < 0 ? ['Still owes ' + money(-net), 'neg'] : net > 0 ? ['Is owed ' + money(net), 'pos'] : ['All settled ✓', 'okc'];
  const group = (title, rows) => rows.length ? h('div', { class: 'sgroup' }, h('div', { class: 'stitle' }, title), ...rows) : false;
  return h('div', { class: 'sres' },
    h('div', { class: 'shead' }, avatar(p.name, i),
      h('div', { class: 'info' }, h('div', { class: 'name' }, p.name),
        h('div', { class: 'sub' }, `Paid back so far ${money(paidBack)} · Still to pay ${money(toPay)}`)),
      h('span', { class: 'spill ' + cls }, label)),
    group('Needs to pay', owes.map(t => h('div', { class: 'srow' },
      h('div', { class: 'sline' }, h('span', {}, 'Pay ', h('strong', {}, money(t.amount)), ' to ', h('strong', {}, t.to)),
        h('button', { class: 'btn small go', type: 'button', onclick: payTransfer(t) }, 'Pay now')),
      forLine(t.toId, `${t.to} paid for: `)))),
    group('Waiting to receive', gets.map(t => h('div', { class: 'srow' },
      h('div', { class: 'sline' }, h('span', {}, h('strong', {}, t.from), ' still has to pay ', h('strong', {}, money(t.amount))),
        h('button', { class: 'btn small', type: 'button', onclick: payTransfer(t) }, 'Mark as received')),
      forLine(p.id, `${p.name} paid for: `)))),
    group('Already paid back', made.map(x => h('div', { class: 'srow' }, `✓ Paid ${money(x.amount)} to ${x.to} on ${niceDate(x.date)}`))),
    group('Received', got.map(x => h('div', { class: 'srow' }, `Received ${money(x.amount)} from ${x.from} on ${niceDate(x.date)}`))),
    !owes.length && !gets.length ? h('p', { class: 'empty' }, 'Nothing pending for this person.') : false);
}

function renderSearch() {
  const raw = $('#search').value.trim(), q = raw.toLowerCase(), box = $('#searchResults');
  if (!q) return box.replaceChildren(h('p', { class: 'empty' }, 'Type a flatmate’s name to see whether they have paid back, and to pay right here.'));
  const hits = S.people.filter(p => p.name.toLowerCase().includes(q));
  if (!hits.length) return box.replaceChildren(h('p', { class: 'empty' }, `No flatmate matches “${raw}”.`));
  box.replaceChildren(...hits.map(personResult));
}

function renderBalances() {
  if (!S.balances.length) return $('#balances').replaceChildren(h('p', { class: 'empty' }, 'No flatmates yet. Add some below.'));
  const max = Math.max(1, ...S.balances.map(b => Math.abs(Number(b.net))));
  $('#balances').replaceChildren(...S.balances.map((b, i) => {
    const net = Number(b.net), pos = net >= 0;
    return h('div', { class: 'person' }, avatar(b.name, i),
      h('div', { class: 'info' },
        h('div', { class: 'name' }, b.name),
        h('div', { class: 'sub' }, `Paid ${money(b.paid)} · Share ${money(b.owed)}`),
        forLine(b.flatmateId, 'Paid for: '),
        h('div', { class: 'bar' }, h('i', { style: `width:${Math.round(Math.abs(net) / max * 100)}%;background:var(${pos ? '--good' : '--bad'})` }))),
      h('div', { class: 'net ' + (net === 0 ? '' : pos ? 'pos' : 'neg') },
        net === 0 ? 'Settled' : money(Math.abs(net)), h('small', {}, net === 0 ? '' : pos ? 'gets back' : 'owes')));
  }));
}

function renderPlan() {
  if (!S.plan.length) return $('#plan').replaceChildren(h('div', { class: 'ok' }, S.bills.length ? 'Everyone is settled up.' : 'Nothing to settle yet.'));
  $('#plan').replaceChildren(...S.plan.map(t => h('div', { class: 'pay' },
    h('span', {}, h('strong', {}, t.from), ' pays ', h('span', { class: 'amt' }, money(t.amount)), ' to ', h('strong', {}, t.to)),
    h('button', { class: 'btn small', type: 'button', onclick: payTransfer(t) }, 'Mark as paid'),
    forLine(t.toId, `${t.to} paid for: `))));
}

function renderPayments() {
  if (!S.payments.length) return $('#payments').replaceChildren(h('p', { class: 'empty' }, 'No payments recorded yet.'));
  $('#payments').replaceChildren(...S.payments.map(p => h('div', { class: 'pay' },
    h('span', {}, h('strong', {}, p.from), ' → ', h('strong', {}, p.to), ' ', h('span', { class: 'amt' }, money(p.amount)),
      h('span', { class: 'tag' }, niceDate(p.date))),
    h('button', { class: 'btn small danger', type: 'button', onclick: guard(async () => {
      await api('/payments/' + p.id, 'DELETE'); toast('Payment removed'); await refresh();
    }) }, 'Undo'))));
}

function renderBills() {
  if (!S.bills.length) return $('#bills').replaceChildren(h('p', { class: 'empty' }, 'No bills yet.'));
  const list = [...S.bills].reverse();
  $('#bills').replaceChildren(...list.map(b => h('details', {},
    h('summary', {},
      h('span', {}, h('span', { class: 't' }, b.title), h('span', { class: 'tag' }, b.category), h('br'),
        h('span', { class: 's' }, `Paid by ${b.paidBy} · ${niceDate(b.date)} · ${b.splitType === 'EQUAL' ? 'equal' : 'weighted'} split`)),
      h('span', { class: 'tot' }, money(b.total))),
    h('div', { class: 'shares' },
      ...b.shares.map(s => h('div', {}, h('span', {}, s.name), h('span', {}, money(s.amount)))),
      h('div', { class: 'del' }, h('button', { class: 'btn small', type: 'button', onclick: () => startEdit(b) }, 'Edit bill'), ' ',
        h('button', { class: 'btn small danger', type: 'button', onclick: guard(async () => {
        await api('/bills/' + b.id, 'DELETE'); toast('Bill deleted'); await refresh();
      }) }, 'Delete bill'))))));
}

function renderPeople() {
  if (!S.people.length) return $('#people').replaceChildren(h('p', { class: 'empty' }, 'No flatmates yet.'));
  $('#people').replaceChildren(...S.people.map((p, i) => {
    if (F.editPerson === p.id) {                       // inline editor: name + email, Save / Cancel
      const name = h('input', { value: p.name, maxlength: '60', 'aria-label': 'Name' });
      const email = h('input', { type: 'email', value: p.email, maxlength: '120', 'aria-label': 'Email' });
      const save = guard(async () => {
        await api('/flatmates/' + p.id, 'PUT', { name: name.value.trim(), email: email.value.trim() });
        F.editPerson = null; toast('Flatmate updated'); await refresh();
      });
      const keys = e => { if (e.key === 'Enter') save(); if (e.key === 'Escape') { F.editPerson = null; renderPeople(); } };
      name.addEventListener('keydown', keys); email.addEventListener('keydown', keys);
      return h('div', { class: 'person editing' }, avatar(p.name, i), h('div', { class: 'info editfields' }, name, email),
        h('button', { class: 'btn small go', type: 'button', onclick: save }, 'Save'),
        h('button', { class: 'btn small', type: 'button', onclick: () => { F.editPerson = null; renderPeople(); } }, 'Cancel'));
    }
    return h('div', { class: 'person' }, avatar(p.name, i),
      h('div', { class: 'info' }, h('div', { class: 'name' }, p.name), h('div', { class: 'sub' }, p.email)),
      h('button', { class: 'btn small', type: 'button', onclick: () => { F.editPerson = p.id; renderPeople(); } }, 'Edit'),
      h('button', { class: 'btn small danger', type: 'button', onclick: guard(async () => {
        await api('/flatmates/' + p.id, 'DELETE'); toast(p.name + ' removed'); await refresh();
      }) }, 'Remove'));
  }));
}

function renderForm() {
  const keep = $('#payer').value;
  $('#payer').replaceChildren(...S.people.map(p => h('option', { value: p.id }, p.name)));
  if (keep && S.people.some(p => String(p.id) === keep)) $('#payer').value = keep;

  S.people.forEach(p => { if (!(p.id in F.inc)) F.inc[p.id] = true; if (!(p.id in F.w)) F.w[p.id] = 1; });
  const weighted = F.mode === 'WEIGHTED';
  $('#modeHint').textContent = weighted
    ? 'Tick who shares the bill and give each person a weight (e.g. days at home). Bigger weight = bigger share.'
    : 'Tick who shares this bill. Everyone ticked pays the same.';
  $('#splitPeople').replaceChildren(...S.people.map(p => h('label', { class: 'pick' },
    h('input', { type: 'checkbox', checked: F.inc[p.id] ? 'checked' : false, onchange: e => { F.inc[p.id] = e.target.checked; preview(); } }),
    h('span', { class: 'nm' }, p.name),
    weighted ? h('input', { type: 'number', min: '0.01', step: 'any', value: F.w[p.id], 'aria-label': 'Weight for ' + p.name,
      oninput: e => { F.w[p.id] = parseFloat(e.target.value) || 0; preview(); } }) : false)));
  preview();
}

function chosen() {
  return S.people.filter(p => F.inc[p.id]).map(p => ({ id: p.id, name: p.name, w: F.mode === 'WEIGHTED' ? F.w[p.id] : 1 })).filter(x => x.w > 0);
}

function preview() {
  const raw = $('#amount').value.trim(), value = parseAmount(raw), echo = $('#amountEcho');
  echo.className = 'echo' + (raw && !(value > 0) ? ' bad' : '');
  echo.textContent = value > 0 ? '= ' + money(value) : raw ? 'Type digits only, e.g. 250 or 2,50,190.50' : '';
  const cents = Math.round(value * 100), items = chosen(), box = $('#preview');
  if (!(cents > 0) || !items.length) return box.replaceChildren();
  const out = split(cents, items);
  box.replaceChildren(h('span', { class: 'lbl' }, `Split of ${money(value)}, each person pays:`),
    ...items.map(x => h('span', { class: 'chip' }, `${x.name} ${money(out.get(x.id) / 100)}`)));
}

/* ------------------------------------------------------------ events */
$('#amount').addEventListener('input', preview);
$('#cancelEdit').addEventListener('click', resetForm);
$('#search').addEventListener('input', renderSearch);
document.querySelectorAll('input[name=mode]').forEach(r => r.addEventListener('change', e => { F.mode = e.target.value; renderForm(); }));

/* ------------------------------------------------------------ editing a bill (UPDATE) */
function syncEditUI() {
  const e = F.editing != null;
  $('#formTitle').textContent = e ? 'Edit bill #' + F.editing : 'Add a bill';
  $('#saveBill').textContent = e ? 'Save changes' : 'Add bill';
  $('#cancelEdit').hidden = !e;
  $('#billForm').classList.toggle('editing-bill', e);
}

function resetForm() {
  F.editing = null; F.mode = 'EQUAL'; F.inc = {}; F.w = {};
  $('#title').value = ''; $('#amount').value = ''; $('#amountEcho').textContent = ''; $('#formError').textContent = '';
  $('#date').value = todayISO();
  document.querySelector('input[name=mode][value=EQUAL]').checked = true;
  syncEditUI(); renderForm();
}

/** Loads a saved bill into the form so the user can change it and press "Save changes". */
function startEdit(b) {
  const known = id => S.people.some(p => p.id === id);
  if (!known(b.paidById) || b.shares.some(s => !known(s.flatmateId)))
    return toast('This bill involves a flatmate who was removed, so it cannot be edited. Delete it and add it again.', true);
  F.editing = b.id; F.mode = b.splitType; F.inc = {}; F.w = {};
  S.people.forEach(p => { const s = b.shares.find(x => x.flatmateId === p.id); F.inc[p.id] = !!s; F.w[p.id] = s ? Number(s.weight) : 1; });
  document.querySelector(`input[name=mode][value=${b.splitType}]`).checked = true;
  $('#title').value = b.title; $('#category').value = b.category; $('#amount').value = String(Number(b.total));
  $('#date').value = b.date; $('#payer').value = String(b.paidById); $('#formError').textContent = '';
  syncEditUI(); renderForm();
  $('#billForm').scrollIntoView({ behavior: 'smooth', block: 'center' }); $('#title').focus();
}

$('#billForm').addEventListener('submit', async e => {
  e.preventDefault();
  const err = $('#formError'); err.textContent = '';
  const items = chosen();
  const total = parseAmount($('#amount').value);
  if (!(total > 0)) { err.textContent = 'Enter a valid amount in rupees, e.g. 250 or 2,50,190.50 (up to 2 decimals).'; return; }
  if (!items.length) { err.textContent = 'Pick at least one flatmate to share this bill.'; return; }
  const body = {
    title: $('#title').value.trim(), category: $('#category').value, total,
    paidBy: parseInt($('#payer').value, 10), date: $('#date').value || todayISO(), splitType: F.mode
  };
  if (F.mode === 'WEIGHTED') body.weights = Object.fromEntries(items.map(x => [x.id, x.w]));
  else body.participants = items.map(x => x.id);
  try {
    const editing = F.editing != null;
    await api(editing ? '/bills/' + F.editing : '/bills', editing ? 'PUT' : 'POST', body);
    resetForm();   // back to defaults (equal split, everyone ticked) so one bill's choices never leak into the next
    toast(editing ? 'Bill updated' : 'Bill added'); await refresh();
  } catch (ex) { err.textContent = ex.message; }
});

$('#personForm').addEventListener('submit', guard(async e => {
  e.preventDefault();
  await api('/flatmates', 'POST', { name: $('#pName').value.trim(), email: $('#pEmail').value.trim() });
  $('#pName').value = ''; $('#pEmail').value = '';
  toast('Flatmate added'); await refresh();
}));

$('#resetBtn').addEventListener('click', guard(async () => {
  if (!confirm('Delete ALL bills and payments and set Total spent back to ₹0? Flatmates are kept. This cannot be undone.')) return;
  await api('/reset', 'POST');
  toast('Everything reset. Total spent is ₹0.00'); await refresh();
}));

$('#date').value = todayISO();
refresh().catch(e => toast('Cannot reach the server: ' + e.message, true));
