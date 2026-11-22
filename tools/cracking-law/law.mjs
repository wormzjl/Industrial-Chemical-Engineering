// The thermal cracking law (batch 2026-11-16-solute-reaction-system, THERMAL_CRACKING_PLAN.md sections 5 and 6) run on the
// bundled medium crude. Every constant is read from the records: reactions/thermal_cracking.json (the law),
// asphaltene_reaction.json, resin_reaction.json and core_coking.json (Wiehe's coke path). The records are the source.
//   node tools/cracking-law/law.mjs src/main/resources/data/icheme/materials            the report
//   node tools/cracking-law/law.mjs src/main/resources/data/icheme/materials --json     the test fixture (CrackingTest)
// Args after the root other than --json: a JSON list of [gas_share, size_exponent] pairs to try instead of the record's.
import fs from 'node:fs';
const root = process.argv[2];
const json = process.argv.includes('--json');
const tries = process.argv.slice(3).filter(a => a !== '--json');
const read = f => JSON.parse(fs.readFileSync(root + '/' + f, 'utf8'));
const assay = read('assays/medium_crude.json');
const law = read('reactions/thermal_cracking.json').law;
const asphaltene = read('reactions/asphaltene_reaction.json'), resin = read('reactions/resin_reaction.json'), coking = read('reactions/core_coking.json');

// Atomic masses: the catalog has none; the same constants as science/reaction/Cracking.java.
const C_MASS = 12.011, H_MASS = 1.008;
// Species: the gas compounds of the record, its lightest liquid, then the twelve cuts. n: carbon number; h: hydrogen atoms per carbon.
const COMPONENT_FILE = { 'Methane': 'tjl20_methane', 'Ethylene': 'chemsep_ethylene', 'Propylene': 'chemsep_propylene', 'N-butane': 'tjl19_n_butane', 'N-pentane': 'tjl19_n_pentane' };
const compound = id => { const p = read('properties/' + COMPONENT_FILE[id] + '.json'), e = p.thermochemistry.elements; return { id, n: e.C, h: e.H / e.C, M: p.molecular_weight_kg_per_mol }; };
const species = [...law.gas.map(g => compound(g.compound)), compound(law.lightest_liquid)];
const GAS = law.gas.length, FIRST_CUT = GAS + 1;
const cut = [];
for (let i = 1; i <= 12; i++) {
  const id = 'crude_pc' + String(i).padStart(2, '0'), p = read('properties/' + id + '.json'), e = p.thermochemistry.elements;
  const s = { id, n: e.C, h: e.H / e.C, M: p.molecular_weight_kg_per_mol, resins: p.content.resins, asph: p.content.asphaltenes,
    hf: p.thermochemistry.formation_enthalpy_j_per_mol, x: assay.amounts_by_component[id] };
  species.push(s); cut.push(s);
}
const S = species.length;
const arr = T => Math.exp(-law.activation_kelvin * (1 / T - 1 / law.reference_kelvin));
// Voge and Good's n-paraffin correlation at 500 C, 1/s (recalled form, confirmed by a secondary source; valid from about C4).
const kVG = n => Math.max(0, (n - 1) * (law.size_rate.linear * n + law.size_rate.offset));
const slate = law.gas.map(g => g.share);
const hS = x => x.h * H_MASS / (C_MASS + x.h * H_MASS);

/** Mass yields of one cracking event of a species of carbon number n: gamma to the gas slate, the rest over C5+ by weight j^power. */
let POWER = law.size_exponent;
function kernel(n, self, gamma) {
  const y = new Array(S).fill(0); let lost = 0;
  const top = Math.max(2, Math.round(n));
  let weight = 0; const w = [];
  for (let j = 5; j <= top - 1; j++) { const wj = Math.pow(j, POWER); w.push([j, wj]); weight += wj; }
  for (const [j, wj] of w) {
    const share = (1 - gamma) * wj / weight;
    if (j <= 5) { y[GAS] += share; continue; }
    // Between the two cuts that bracket carbon number j, by the lever rule on n (mass kept).
    let k = FIRST_CUT; while (k < S - 1 && species[k + 1].n <= j) k++;
    if (j <= species[FIRST_CUT].n) { y[FIRST_CUT] += share; continue; }
    if (k >= S - 1) { y[S - 1] += share; continue; }
    const a = species[k], b = species[k + 1], f = (j - a.n) / (b.n - a.n);
    y[k] += share * (1 - f); y[k + 1] += share * f;
  }
  if (weight === 0) gamma = 1;
  for (let g = 0; g < GAS; g++) y[g] += gamma * slate[g];
  // What falls back on the reactant is no reaction: drop it and say how much of the rate is left.
  lost = y[self]; y[self] = 0; for (let s = self + 1; s < S; s++) { lost += y[s]; y[s] = 0; }
  const kept = 1 - lost; for (let s = 0; s < S; s++) y[s] /= kept;
  return { y, kept };
}
/** J per kg cracked: the heat per mole made times the moles made. */
const heatPerKg = (i, k) => { let m = -1 / species[i].M; for (let j = 0; j < S; j++) m += k.y[j] / species[j].M; return law.heat_joule_per_mole_made * m; };
/** kg of hydrogen the products hold beyond the reactant's, per kg cracked (X5 (b)). */
const hydrogenGiven = (i, k) => { let h = -hS(species[i]); for (let j = 0; j < S; j++) h += k.y[j] * hS(species[j]); return h; };

const kR = T => resin.law.rate_per_second * Math.exp(-resin.law.activation_kelvin * (1 / T - 1 / resin.law.reference_kelvin));
const kA = T => asphaltene.law.rate_per_second * Math.exp(-asphaltene.law.activation_kelvin * (1 / T - 1 / asphaltene.law.reference_kelvin));
const coresR = resin.makes[0].ratio, coresA = asphaltene.makes[0].ratio, cokeShare = coking.makes[0].ratio, limit = coking.law.limit.factor;

function run({ T, seconds, feed, phi, gamma, vapourBelow, dt = 0.25, label }) {
  // State per species: maltenes, resins, asphaltenes, cores (kg); coke; overhead by species; def: hydrogen given, carried with its cut.
  const m = new Array(S).fill(0), R = new Array(S).fill(0), A = new Array(S).fill(0), C = new Array(S).fill(0), over = new Array(S).fill(0);
  let coke = 0, feedMass = 0; const def = new Array(S).fill(0);
  for (let i = 0; i < 12; i++) { const s = FIRST_CUT + i, kg = feed[i]; feedMass += kg; R[s] = kg * cut[i].resins; A[s] = kg * cut[i].asph; m[s] = kg - R[s] - A[s]; }
  const kr = kR(T), ka = kA(T);
  const K = species.map((s, i) => i < FIRST_CUT ? null : kernel(s.n, i, gamma));
  const km = species.map((s, i) => i < FIRST_CUT ? 0 : phi * kVG(s.n) * arr(T) * K[i].kept);
  let firstCoke = -1;
  for (let t = 0; t < seconds; t += dt) {
    const add = new Array(S).fill(0), addD = new Array(S).fill(0);
    for (let s = FIRST_CUT; s < S; s++) {
      const dM = m[s] * (1 - Math.exp(-km[s] * dt)), dR = R[s] * (1 - Math.exp(-kr * dt)), dA = A[s] * (1 - Math.exp(-ka * dt));
      const goes = m[s] > 0 ? def[s] * dM / m[s] : 0; def[s] -= goes; m[s] -= dM; R[s] -= dR; A[s] -= dA; C[s] += coresR * dR + coresA * dA;
      // The share of a converted resin or asphaltene that does not become cores cracks through the reactant's row.
      const cracked = dM + (1 - coresR) * dR + (1 - coresA) * dA;
      for (let j = 0; j < S; j++) { add[j] += cracked * K[s].y[j]; addD[j] += goes * K[s].y[j] + cracked * K[s].y[j] * (hS(species[j]) - hS(species[s])); }
    }
    for (let j = 0; j < S; j++) { m[j] += add[j]; def[j] += addD[j]; }
    // Wiehe's limit: cores above the limit times the resins leave solution; the coke share of the excess is coke, the rest returns to the oil.
    const cores = C.reduce((a, b) => a + b, 0), resins = R.reduce((a, b) => a + b, 0), excess = cores - limit * resins;
    if (excess > 0) { for (let s = FIRST_CUT; s < S; s++) { const part = C[s] / cores * excess; C[s] -= part; m[s] += (1 - cokeShare) * part; coke += cokeShare * part; } if (firstCoke < 0 && coke > 1e-6 * feedMass) firstCoke = t; }
    if (vapourBelow != null) for (let j = 0; j < vapourBelow; j++) { over[j] += m[j]; m[j] = 0; }
  }
  const tot = j => m[j] + R[j] + A[j] + C[j] + over[j];
  const group = (lo, hi) => { let x = 0; for (let j = lo; j < hi; j++) x += tot(j); return 100 * x / feedMass; };
  const out = { label, T, seconds, dt, vapourBelow, gas: group(0, GAS), naphtha: group(GAS, FIRST_CUT + 3), distillate: group(FIRST_CUT + 3, FIRST_CUT + 7), gasoil: group(FIRST_CUT + 7, FIRST_CUT + 9),
    residue: group(FIRST_CUT + 9, S), coke: 100 * coke / feedMass, firstCokeMin: firstCoke < 0 ? null : firstCoke / 60 };
  // Hydrogen balance on the formulas: kg of H in the feed and in the products (coke at 4 wt% H).
  let hin = 0, hout = 0.04 * coke; for (let i = 0; i < 12; i++) hin += feed[i] * hS(cut[i]);
  for (let j = 0; j < S; j++) hout += tot(j) * hS(species[j]);
  out.hydrogen = 100 * (hout - hin) / hin; out.def = def.map(x => 100 * x / feedMass); out.made = species.map((x, j) => 100 * tot(j) / feedMass);
  out.given = def.reduce((a, b) => a + b, 0) / feedMass;
  let molIn = 0, molOut = 0; for (let i = 0; i < 12; i++) molIn += feed[i] / cut[i].M; for (let j = 0; j < S; j++) molOut += tot(j) / species[j].M;
  out.heatJ = law.heat_joule_per_mole_made * (molOut - molIn) / feedMass; out.heat = out.heatJ / 1000;
  let sum = coke; for (let j = 0; j < S; j++) sum += tot(j); out.mass = sum / feedMass - 1;
  out.yields = species.map((x, j) => tot(j) / feedMass); out.cokeShare = coke / feedMass;
  return out;
}
const fmt = o => `${o.label}: gas ${o.gas.toFixed(2)} naphtha(C5-pc03) ${o.naphtha.toFixed(2)} distillate(pc04-07) ${o.distillate.toFixed(2)} gas oil(pc08-09) ${o.gasoil.toFixed(2)} residue(pc10+) ${o.residue.toFixed(2)} coke ${o.coke.toFixed(2)} wt% | first coke ${o.firstCokeMin == null ? '-' : o.firstCokeMin.toFixed(1) + ' min'} | H ${o.hydrogen.toFixed(2)} % | heat ${o.heat.toFixed(0)} kJ/kg feed | mass ${o.mass.toExponential(1)}`;

// The vacuum residue of the medium crude: the cuts from pc10 up (565 C+ is 18 wt% of the crude; pc10 to pc12 are 20.2 wt%).
const residue = cut.map((c, i) => i >= 9 ? c.x : 0), whole = cut.map(c => c.x);
const phi = law.scale, gamma = law.gas_share;
// The scale's check: the mass-mean rate of the residue's oil that is neither resins nor asphaltenes at 400 C, per minute.
const meanRate = g => { let num = 0, den = 0; for (let i = 9; i < 12; i++) { const mal = cut[i].x * (1 - cut[i].resins - cut[i].asph); num += mal * kVG(cut[i].n) * arr(673.15) * kernel(cut[i].n, FIRST_CUT + i, g).kept; den += mal; } return num / den * 60; };
const SIX = [
  { label: 'coke drum 450 C 4 h, vapour leaves below pc09', T: 723.15, seconds: 4 * 3600, feed: residue, vapourBelow: FIRST_CUT + 8, dt: 1 },
  { label: 'visbreaker coil 460 C 120 s', T: 733.15, seconds: 120, feed: residue },
  { label: 'soaker 430 C 20 min', T: 703.15, seconds: 1200, feed: residue, dt: 1 },
  { label: 'closed tank 480 C 150 s', T: 753.15, seconds: 150, feed: residue },
  { label: 'column bottom 360 C 5 min', T: 633.15, seconds: 300, feed: residue, dt: 1 },
  { label: 'hot storage 350 C 24 h', T: 623.15, seconds: 86400, feed: residue, dt: 20 },
];
const p15 = x => Number(x.toPrecision(15));

// The engine's form (T2): CrackingEngineTest's reference for the closed tank. Steps of dt with implicit factors 1/(1 + k dt) (the tag
// pass), the cracked made in a step converted only at the next step's start (the exchange), what the last step made left
// on its cut; the coke fines a tag on the carrier until the next start. `lag` false converts at the step's end instead.
function runEngine({ T, seconds, feed, phi, gamma, dt, implicit, lag }) {
  const m = new Array(S).fill(0), R = new Array(S).fill(0), A = new Array(S).fill(0), C = new Array(S).fill(0), X = new Array(S).fill(0);
  let coke = 0, feedMass = 0;
  for (let i = 0; i < 12; i++) { const s = FIRST_CUT + i, kg = feed[i]; feedMass += kg; R[s] = kg * cut[i].resins; A[s] = kg * cut[i].asph; m[s] = kg - R[s] - A[s]; }
  const kr = kR(T), ka = kA(T);
  const K = species.map((s, i) => i < FIRST_CUT ? null : kernel(s.n, i, gamma));
  const km = species.map((s, i) => i < FIRST_CUT ? 0 : phi * kVG(s.n) * arr(T) * K[i].kept);
  const f = k => implicit ? 1 / (1 + k * dt) : Math.exp(-k * dt);
  const exchange = () => { const add = new Array(S).fill(0); for (let s = FIRST_CUT; s < S; s++) if (X[s] > 0) { m[s] -= X[s]; for (let j = 0; j < S; j++) add[j] += X[s] * K[s].y[j]; X[s] = 0; } for (let j = 0; j < S; j++) m[j] += add[j]; };
  for (let t = 0; t < seconds - 1e-9; t += dt) {
    if (lag) exchange();
    const made = new Array(S).fill(0);
    for (let s = FIRST_CUT; s < S; s++) {
      const dR = R[s] * (1 - f(kr)), dA = A[s] * (1 - f(ka));
      R[s] -= dR; A[s] -= dA; C[s] += coresR * dR + coresA * dA; made[s] = (1 - coresR) * dR + (1 - coresA) * dA; m[s] += made[s];
    }
    const cores = C.reduce((a, b) => a + b, 0), resins = R.reduce((a, b) => a + b, 0), excess = cores - limit * resins;
    if (excess > 0) for (let s = FIRST_CUT; s < S; s++) { const part = C[s] / cores * excess; C[s] -= part; m[s] += (1 - cokeShare) * part; coke += cokeShare * part; }
    // cracked: X_end = X_start + made + (1 - f) (m - X_start - made), m the maltenes with what the step made.
    for (let s = FIRST_CUT; s < S; s++) { const free = m[s] - X[s] - made[s]; X[s] = X[s] + made[s] + (1 - f(km[s])) * Math.max(0, free); }
    if (!lag) exchange();
  }
  const tot = j => m[j] + R[j] + A[j] + C[j];
  const group = (lo, hi) => { let x = 0; for (let j = lo; j < hi; j++) x += tot(j); return 100 * x / feedMass; };
  let waiting = 0; for (let s = 0; s < S; s++) waiting += X[s];
  return { label: `dt ${dt} s, ${implicit ? 'implicit' : 'exact'}, ${lag ? 'converted at the next start' : 'converted at once'}`, gas: group(0, GAS), naphtha: group(GAS, FIRST_CUT + 3), distillate: group(FIRST_CUT + 3, FIRST_CUT + 7),
    gasoil: group(FIRST_CUT + 7, FIRST_CUT + 9), residue: group(FIRST_CUT + 9, S), coke: 100 * coke / feedMass, waiting: 100 * waiting / feedMass };
}
const row = o => `${o.label.padEnd(48)} gas ${o.gas.toFixed(2)} naphtha ${o.naphtha.toFixed(2)} distillate ${o.distillate.toFixed(2)} gas oil ${o.gasoil.toFixed(2)} residue ${o.residue.toFixed(2)} coke ${o.coke.toFixed(2)}` + (o.waiting != null ? ` (cracked waiting ${o.waiting.toFixed(2)})` : '');
if (json) {
  const out = { command: 'node tools/cracking-law/law.mjs src/main/resources/data/icheme/materials --json', revision: read('reactions/thermal_cracking.json').revision,
    species: species.map(s => s.id), feed: 'the medium crude residue, crude_pc10 to crude_pc12, by the assay medium_crude',
    residue_mean_rate_per_minute: { unscaled: p15(meanRate(gamma)), scaled: p15(phi * meanRate(gamma)) },
    cuts: cut.map((c, i) => { const k = kernel(c.n, FIRST_CUT + i, gamma); return { id: c.id, carbon: p15(c.n), k_ref: p15(kVG(c.n)), kept: p15(k.kept),
      heat_joule_per_kg: p15(heatPerKg(FIRST_CUT + i, k)), hydrogen_given_per_kg: p15(hydrogenGiven(FIRST_CUT + i, k)) }; }),
    cases: SIX.map(c => { const o = run({ ...c, phi, gamma }); return { label: c.label, kelvin: c.T, seconds: c.seconds, step_seconds: c.dt ?? 0.25,
      vapour_below: c.vapourBelow == null ? null : species[c.vapourBelow].id,
      yields: Object.fromEntries(species.map((s, j) => [s.id, p15(o.yields[j])])), coke: p15(o.cokeShare), heat_joule_per_kg_feed: p15(o.heatJ),
      hydrogen_given_per_kg_feed: p15(o.given), mass_error: o.mass }; }) };
  console.log(JSON.stringify(out, null, 2));
} else {
  console.log('rates at 500 C, 1/s (Voge-Good on the cut carbon numbers):', cut.map(c => c.id.slice(-4) + ' ' + kVG(c.n).toExponential(2)).join('  '));
  const unscaled = meanRate(gamma);
  console.log('mean maltene rate of the residue at 400 C', unscaled.toFixed(4), 'per min unscaled,', (phi * unscaled).toFixed(4), 'with the scale', phi, '(fit: scale', (0.013 / unscaled).toFixed(4) + ')');
  console.log('kept:', cut.map((c, i) => c.id.slice(-4) + ' ' + kernel(c.n, FIRST_CUT + i, gamma).kept.toFixed(3)).join('  '));
  for (const [g, power] of (tries.length ? JSON.parse(tries[0]) : [[gamma, law.size_exponent]])) {
    POWER = power; console.log('gas_share', g, 'size_exponent', power);
    for (const c of SIX) console.log(fmt(run({ ...c, phi, gamma: g })));
  }
  POWER = law.size_exponent;
  console.log(fmt(run({ label: 'closed tank 480 C 150 s, whole crude', T: 753.15, seconds: 150, feed: whole, phi, gamma })));
  console.log(fmt(run({ label: 'vacuum heater 410 C 30 s, residue', T: 683.15, seconds: 30, feed: residue, phi, gamma })));
  console.log(fmt(run({ label: 'crude heater 370 C 60 s, whole crude', T: 643.15, seconds: 60, feed: whole, phi, gamma })));
  console.log(fmt(run({ label: 'gas oil cracking 550 C 30 s, whole crude', T: 823.15, seconds: 30, feed: whole, phi, gamma, dt: 0.05 })));
  console.log('half-life at 480 C:', cut.map(c => c.id.slice(-4) + ' ' + (Math.log(2) / (phi * kVG(c.n) * arr(753.15))).toFixed(0) + ' s').join('  '));
  for (const c of [SIX[0], SIX[1]]) console.log(c.label, ': hydrogen given, kg per 100 kg feed', (100 * run({ ...c, phi, gamma }).given).toFixed(3));
  const tank = { T: 753.15, seconds: 150, feed: residue, phi, gamma };
  console.log('closed tank 480 C 150 s in the engine form (CrackingEngineTest):');
  for (const [dt, implicit, lag] of [[5, false, false], [5, true, false], [5, false, true], [5, true, true]]) console.log(row(runEngine({ ...tank, dt, implicit, lag })));
}
