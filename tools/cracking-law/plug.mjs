// T3 brief numbers: the cracking law marched along a coil as a plug (maltene part only), with the wall's heat even in time.
// Same constants and kernel as tools/cracking-law/law.mjs (read from the records).
import fs from 'node:fs';
const root = process.argv[2];
const read = f => JSON.parse(fs.readFileSync(root + '/' + f, 'utf8'));
const assay = read('assays/medium_crude.json');
const law = read('reactions/thermal_cracking.json').law;
const FILE = { 'Methane': 'tjl20_methane', 'Ethylene': 'chemsep_ethylene', 'Propylene': 'chemsep_propylene', 'N-butane': 'tjl19_n_butane', 'N-pentane': 'tjl19_n_pentane' };
const compound = id => { const p = read('properties/' + FILE[id] + '.json'), e = p.thermochemistry.elements; return { id, n: e.C, M: p.molecular_weight_kg_per_mol }; };
const species = [...law.gas.map(g => compound(g.compound)), compound(law.lightest_liquid)];
const GAS = law.gas.length, FIRST = GAS + 1, cut = [];
for (let i = 1; i <= 12; i++) { const id = 'crude_pc' + String(i).padStart(2, '0'), p = read('properties/' + id + '.json'), e = p.thermochemistry.elements;
  const s = { id, n: e.C, M: p.molecular_weight_kg_per_mol, resins: p.content.resins, asph: p.content.asphaltenes, x: assay.amounts_by_component[id] }; species.push(s); cut.push(s); }
const S = species.length, slate = law.gas.map(g => g.share);
const arr = T => Math.exp(-law.activation_kelvin * (1 / T - 1 / law.reference_kelvin));
const kVG = n => Math.max(0, (n - 1) * (law.size_rate.linear * n + law.size_rate.offset));
function kernel(n, self, gamma) {
  const y = new Array(S).fill(0); const top = Math.max(2, Math.round(n)); let weight = 0; const w = [];
  for (let j = 5; j <= top - 1; j++) { const wj = Math.pow(j, law.size_exponent); w.push([j, wj]); weight += wj; }
  for (const [j, wj] of w) { const share = (1 - gamma) * wj / weight;
    if (j <= 5) { y[GAS] += share; continue; }
    let k = FIRST; while (k < S - 1 && species[k + 1].n <= j) k++;
    if (j <= species[FIRST].n) { y[FIRST] += share; continue; }
    if (k >= S - 1) { y[S - 1] += share; continue; }
    const a = species[k], b = species[k + 1], f = (j - a.n) / (b.n - a.n); y[k] += share * (1 - f); y[k + 1] += share * f; }
  if (weight === 0) gamma = 1;
  for (let g = 0; g < GAS; g++) y[g] += gamma * slate[g];
  let lost = y[self]; y[self] = 0; for (let s = self + 1; s < S; s++) { lost += y[s]; y[s] = 0; }
  const kept = 1 - lost; for (let s = 0; s < S; s++) y[s] /= kept; return { y, kept };
}
const heatPerKg = (i, k) => { let m = -1 / species[i].M; for (let j = 0; j < S; j++) m += k.y[j] / species[j].M; return law.heat_joule_per_mole_made * m; };
const K = species.map((s, i) => i < FIRST ? null : kernel(s.n, i, law.gas_share));
const kc = (i, T) => law.scale * kVG(species[i].n) * arr(T) * K[i].kept;
const heat = species.map((s, i) => i < FIRST ? 0 : heatPerKg(i, K[i]));
// One plug: w[i] reacting mass share per carrier (kg per kg of stream), inlet T0, tau s, wall heat Q J/kg even in time, cp J/kg K.
function plug(w, T0, tau, Q, cp, steps = 4000) {
  const X = w.map(() => 0); let T = T0, q = 0; const dt = tau / steps;
  const f = (T, X) => { let dq = 0; const dX = X.map((x, i) => { if (!(w[i] > 0)) return 0; const r = kc(i, T) * (1 - x); dq += w[i] * heat[i] * r; return r; }); return { dX, dT: (Q / tau - dq) / cp, dq }; };
  for (let s = 0; s < steps; s++) { // RK4
    const a = f(T, X), b = f(T + .5 * dt * a.dT, X.map((x, i) => x + .5 * dt * a.dX[i])), c = f(T + .5 * dt * b.dT, X.map((x, i) => x + .5 * dt * b.dX[i])), d = f(T + dt * c.dT, X.map((x, i) => x + dt * c.dX[i]));
    for (let i = 0; i < X.length; i++) X[i] += dt / 6 * (a.dX[i] + 2 * b.dX[i] + 2 * c.dX[i] + d.dX[i]);
    T += dt / 6 * (a.dT + 2 * b.dT + 2 * c.dT + d.dT); q += dt / 6 * (a.dq + 2 * b.dq + 2 * c.dq + d.dq);
  }
  let conv = 0, tot = 0; for (let i = 0; i < w.length; i++) { conv += w[i] * X[i]; tot += w[i]; }
  return { T, q, X, conv, tot };
}
function shares(feed) { let m = 0; for (const v of feed) m += v; const w = new Array(S).fill(0); for (let i = 0; i < 12; i++) w[FIRST + i] = feed[i] * (1 - cut[i].resins - cut[i].asph) / m; return w; }
const residue = cut.map((c, i) => i >= 9 ? c.x : 0), whole = cut.map(c => c.x);
const show = (label, r) => console.log(label.padEnd(64), 'outlet', r.T.toFixed(2), 'K  reaction heat', (r.q / 1000).toFixed(2), 'kJ/kg  maltenes cracked', (100 * r.conv).toFixed(3), '% of the stream  largest X', (100 * Math.max(...r.X)).toFixed(3), '%');
function hold(w, T0, tau, Tset, cp) { let Q = cp * (Tset - T0); for (let i = 0; i < 40; i++) { const r = plug(w, T0, tau, Q, cp); Q += cp * (Tset - r.T); } return [Q, plug(w, T0, tau, Q, cp)]; }
const cp = 2900;
{ const w = shares(residue);
  show('visbreaker 673.15->733.15 K set, 120 s, duty for no reaction', plug(w, 673.15, 120, cp * 60, cp));
  const [Q, r] = hold(w, 673.15, 120, 733.15, cp); show('  same, fired to hold 733.15 K (wall heat ' + (Q / 1000).toFixed(1) + ' kJ/kg)', r);
  show('  isothermal 733.15 K, 120 s (heat removed = made)', (() => { const r = plug(w, 733.15, 120, 0, 1e30); return r; })());
  for (const [T0, Ts, tau, label] of [[613.15, 683.15, 30, 'vacuum heater 613->683 K, 30 s'], [563.15, 643.15, 60, 'crude heater 563->643 K, 60 s (residue shares)']]) { const [Q2, r2] = hold(w, T0, tau, Ts, cp); show(label + ' (wall ' + (Q2 / 1000).toFixed(1) + ' kJ/kg)', r2); }
  // The lagged fixed point's gain at the held visbreaker: d(q/cp)/dT at the outlet.
  const a = hold(w, 673.15, 120, 733.15, cp)[1], lumped = T => { let q = 0; for (let i = 0; i < S; i++) if (w[i] > 0) q += w[i] * heat[i] * (1 - Math.exp(-kc(i, T) * 120)); return q; };
  console.log('lumped X at the mean of the ends (703.15 K):', (lumped(703.15) / 1000).toFixed(2), 'kJ/kg; Simpson of in, mid, out:', ((() => { let q = 0; for (let i = 0; i < S; i++) if (w[i] > 0) { const k = (kc(i, 673.15) + 4 * kc(i, 703.15) + kc(i, 733.15)) / 6; q += w[i] * heat[i] * (1 - Math.exp(-k * 120)); } return q; })() / 1000).toFixed(2), 'kJ/kg; plug', (a.q / 1000).toFixed(2));
}
{ const w = shares(whole); const [Q, r] = hold(w, 563.15, 60, 643.15, cp); show('crude heater 563->643 K, 60 s, whole crude (wall ' + (Q / 1000).toFixed(1) + ' kJ/kg)', r); }
console.log('heat per kg cracked, kJ/kg:', cut.map((c, i) => c.id.slice(-4) + ' ' + (heat[FIRST + i] / 1000).toFixed(0)).join('  '));
console.log('k at 733.15 K, 1/s:', cut.map((c, i) => c.id.slice(-4) + ' ' + kc(FIRST + i, 733.15).toExponential(2)).join('  '));
// The column's bottom: residue held at T for tau.
for (const [T, tau] of [[633.15, 300], [620, 810], [574.73, 453], [700, 3600]]) { const w = shares(residue), r = plug(w, T, tau, 0, 1e30); console.log('bottom', T, 'K', tau, 's: maltenes cracked', (100 * r.conv).toFixed(3), '% of the bottoms; gas', (100 * r.conv * law.gas_share).toFixed(4), '%; heat', (r.q / 1000).toFixed(2), 'kJ/kg'); }
