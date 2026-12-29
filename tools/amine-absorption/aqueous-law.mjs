// One water chemistry for every column (batch 2026-12-25-amine-absorption): the compounds, their ions and their constants
// are records, one solver reads them, and what a system needs is worked out once from the compounds it holds (its plan).
// The records below hold MEA, DEA, MDEA and ammonia with carbon dioxide, hydrogen sulfide and strong ions; they join
// dm-law.mjs and sour-water-law.mjs. `hardWired` is the same chemistry written out by hand, the reference of the solver.
//
// Units: mol per kg of water, Pa, K. A master is a neutral compound with a total; water and the hydrogen ion are implicit.
// A species of K, nu (masters), p (protons released) and w (water taken up) has the molality
//   m = K a_w^w prod(a_master^nu) a_H^-p / g,   a = g m,   a_w = water's mole fraction.
// Activity: ln g_i = -2.303 A z^2 sqrt(I) / (1 + B size_i sqrt(I)) + 2 sum_j beta_ij m_j.
//
// Use:
//   node aqueous-law.mjs check1 ... check5       the checks (1 and 2 against dm-law.mjs, 3 against sour-water-law.mjs, 4 mixtures, 5 random states)
//   node aqueous-law.mjs proof records|carbamate|general|made-up|cost|plans    the solver against the reference and itself
//   node aqueous-law.mjs plan <master> ...       a system's plan and its matrix
//   node aqueous-law.mjs point <C> [--MEA= --DEA= --MDEA= --NH3= --CO2= --H2S= --anion= --cation=]   one state, full digits
// Options: --nocap (no cap on the interactions), --general (the general solve in place of the star), --hardwired (the
// reference), --dmroot (the reference with dm-law.mjs's form of the root), --oldcarbamate (water's activity in the
// ammonia carbamate, the form before its correction), --density=<g/cm3> (water's, in place of Thiesen's form: AqueousLawTest's
// states take the engine's).

import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import * as dm from './dm-law.mjs';

// sour-water-law.mjs runs its command line when it is loaded: load it on a short command with the output off.
const sour = await (async () => {
  const { argv } = process;
  const { log } = console;
  process.argv = [argv[0], argv[1], 'constants', '25'];
  console.log = () => {};
  try {
    return await import('./sour-water-law.mjs');
  } finally {
    process.argv = argv;
    console.log = log;
  }
})();

// ---------------------------------------------------------------------------------------------------------------------
// The records.

const WEILAND = 'Weiland, Chakravarty and Mather, Ind. Eng. Chem. Res. 32 (1993) 1419';
const EDWARDS = 'Edwards, Maurer, Newman and Prausnitz, AIChE J. 24 (1978) 966';
const KIELLAND = 'Kielland, J. Am. Chem. Soc. 59 (1937) 1675';
const r1 = { revision: 'r1' };

export const RECORDS = {
  /** The neutral compounds that have a total, in the order a plan keeps. */
  masters: ['MEA', 'DEA', 'MDEA', 'NH3', 'CO2', 'H2S'],

  /** ln K = a/T + b ln T + c + d T + e T^2 + ln scale; a coefficient left out is 0. */
  constants: {
    'acid.MEA': { a: -6166.11565, c: -7.7986250, d: -0.0009848156, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    'acid.DEA': { a: -4214.07610, c: -16.1876337, d: 0.0099612100, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    'acid.MDEA': { c: -39.16697, d: 0.04236757, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    'carbamate.MEA': { a: 9124.36, c: -34.2088, d: 0.1314939, e: -1.99991e-4, scale: 0.001, source: `${WEILAND}, Table I`, ...r1 },
    'carbamate.DEA': { a: 6801.72909, c: -8.5022397, scale: 0.001, source: `${WEILAND}, Table I`, ...r1 },
    'carbamate.NH3': { a: 2900, c: -8.6, scale: 1, source: `${EDWARDS}, equation 20`, ...r1 },
    'base.NH3': { a: -3335.7, b: 1.4971, c: 2.76, d: -0.0370566, scale: 1, source: `${EDWARDS}, Table 1`, ...r1 },
    carbonic: { a: -17262.0, b: -67.3414, c: 406.8207, d: 0.04431786, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    bicarbonate: { a: -6433.628, b: -2.245836, c: 16.961285, d: -0.04458435, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    sulfide: { a: -13919.6, b: -37.744, c: 238.709, scale: 1000, source: `${WEILAND}, Table I`, ...r1 },
    water: { a: -13445.9, b: -22.4773, c: 140.932, scale: 1, source: `${EDWARDS}, Table 1`, ...r1 },
    'henry.CO2': { a: -4379.847741, c: 43.643503, d: -0.0238734888, scale: 0.001, source: `${WEILAND}, Table I`, ...r1 },
    'henry.H2S': { a: -4778.603386, c: 45.353452, d: -0.028978205, scale: 0.001, source: `${WEILAND}, Table I`, ...r1 },
    'henry.NH3': { a: -157.552, b: 28.1001, c: -149.006, d: -0.049227, scale: 101325, source: `${EDWARDS}, Table 3`, ...r1 },
  },

  /** masters: counts; p: protons released; w: water taken up; size: ion size, angstrom; K: named constants with exponents. */
  species: [
    { id: 'MEAH+', masters: { MEA: 1 }, p: -1, w: 0, charge: 1, size: 4.5, K: { 'acid.MEA': -1 }, source: WEILAND, ...r1 },
    { id: 'MEACOO-', masters: { MEA: 1, CO2: 1 }, p: 1, w: 0, charge: -1, size: 4.5, K: { 'carbamate.MEA': 1, 'acid.MEA': 1 }, source: WEILAND, ...r1 },
    { id: 'DEAH+', masters: { DEA: 1 }, p: -1, w: 0, charge: 1, size: 6, K: { 'acid.DEA': -1 }, source: WEILAND, ...r1 },
    { id: 'DEACOO-', masters: { DEA: 1, CO2: 1 }, p: 1, w: 0, charge: -1, size: 6, K: { 'carbamate.DEA': 1, 'acid.DEA': 1 }, source: WEILAND, ...r1 },
    { id: 'MDEAH+', masters: { MDEA: 1 }, p: -1, w: 0, charge: 1, size: 6, K: { 'acid.MDEA': -1 }, source: WEILAND, ...r1 },
    { id: 'NH4+', masters: { NH3: 1 }, p: -1, w: 0, charge: 1, size: 2.5, K: { 'base.NH3': 1, water: -1 }, source: `${EDWARDS}; size ${KIELLAND}`, ...r1 },
    { id: 'NH2COO-', masters: { NH3: 1, CO2: 1 }, p: 1, w: 0, charge: -1, size: 4.5, K: { 'carbamate.NH3': 1, carbonic: 1 }, source: `${EDWARDS}; size ${KIELLAND}`, ...r1 },
    { id: 'HCO3-', masters: { CO2: 1 }, p: 1, w: 1, charge: -1, size: 4, K: { carbonic: 1 }, source: WEILAND, ...r1 },
    { id: 'CO3--', masters: { CO2: 1 }, p: 2, w: 1, charge: -2, size: 5, K: { carbonic: 1, bicarbonate: 1 }, source: WEILAND, ...r1 },
    { id: 'HS-', masters: { H2S: 1 }, p: 1, w: 0, charge: -1, size: 3, K: { sulfide: 1 }, source: WEILAND, ...r1 },
    { id: 'H+', masters: {}, p: -1, w: 0, charge: 1, size: 9, K: {}, source: WEILAND, ...r1 },
    { id: 'OH-', masters: {}, p: 1, w: 1, charge: -1, size: 3, K: { water: 1 }, source: WEILAND, ...r1 },
  ],

  /** A master's Henry constant, Pa kg/mol; a master without one stays in the water. */
  gases: [
    { master: 'CO2', henry: 'henry.CO2' },
    { master: 'H2S', henry: 'henry.H2S' },
    { master: 'NH3', henry: 'henry.NH3' },
  ],

  /** Ions with a given total (mol per kg) and no reaction: they enter the charge balance and the ionic strength alone. */
  strong: [
    { id: 'anion', charge: -1 },
    { id: 'cation', charge: 1 },
  ],

  /**
   * One set per amine: symmetric beta by pair of species, kg/kmol as printed. Above the cap (the master's total, mol/kg)
   * the set's sums take the molalities times cap / total.
   */
  interactions: [
    {
      id: 'MEA', cap: { master: 'MEA', molality: 9 }, source: `${WEILAND}, Tables IV, VII, XIII`, ...r1,
      pairs: [['MEAH+', 'HS-', 26.6175], ['MEAH+', 'HCO3-', 7.9786], ['MEAH+', 'CO3--', 0.2238], ['MEAH+', 'MEACOO-', -5.7057],
        ['MEA', 'HS-', -18.4323], ['MEA', 'HCO3-', -0.9027], ['MEA', 'MEACOO-', -1.7020], ['MEA', 'MEA', 13.7760]],
    },
    {
      id: 'DEA', cap: { master: 'DEA', molality: 6.35 }, source: `${WEILAND}, Tables IV, VII, XIII`, ...r1,
      pairs: [['DEAH+', 'HS-', 27.1859], ['DEAH+', 'HCO3-', 7.0973], ['DEAH+', 'CO3--', 0.4542], ['DEAH+', 'DEACOO-', 2.7478],
        ['DEA', 'HS-', -21.2732], ['DEA', 'HCO3-', 0.6493], ['DEA', 'DEACOO-', -1.6789], ['DEA', 'DEA', 4.3115]],
    },
    {
      id: 'MDEA', cap: { master: 'MDEA', molality: 8.4 }, source: `${WEILAND}, Tables IV, VII, XIII`, ...r1,
      pairs: [['MDEAH+', 'H2S', -26.1265], ['MDEAH+', 'HS-', -58.6444], ['MDEAH+', 'CO2', 67.8732], ['MDEAH+', 'HCO3-', -98.1594],
        ['MDEA', 'HS-', -76.6213], ['MDEA', 'HCO3-', -1.4492], ['MDEA', 'CO3--', 185.5448], ['MDEA', 'MDEA', -82.8487]],
    },
  ],
};

const changed = (records, id, change) => ({ ...records, species: records.species.map((s) => (s.id === id ? { ...s, ...change } : s)) });
/** The ammonia carbamate with water's activity left in, as it stood before its correction. */
const OLD_CARBAMATE = changed(RECORDS, 'NH2COO-', { w: 1 });

// ---------------------------------------------------------------------------------------------------------------------
// The plan: what one system needs, worked out once from the masters it holds.

const plans = new WeakMap();

/** Faults a record set can hold that the solver would not see. */
function validate(records) {
  const known = new Set([...records.masters, ...records.species.map((s) => s.id)]);
  if (known.size !== records.masters.length + records.species.length) throw new Error('an id is stated twice');
  for (const s of records.species) {
    if (s.charge !== -s.p) throw new Error(`${s.id}: masters and water are neutral, so its charge is -p`);
    for (const [b, nu] of Object.entries(s.masters)) if (!records.masters.includes(b) || !(Number.isInteger(nu) && nu > 0)) throw new Error(`${s.id}: master ${b} ${nu}`);
    for (const c of Object.keys(s.K)) if (!records.constants[c]) throw new Error(`${s.id}: no constant ${c}`);
  }
  for (const set of records.interactions) for (const [a, b] of set.pairs) if (!known.has(a) || !known.has(b)) throw new Error(`${set.id}: no species ${a} or ${b}`);
}

/** The structure of one connected part: its masters and the species that hold only them, by index. */
function structure(members, species, masters) {
  const inside = species.map((_, i) => i).filter((i) => species[i].terms.length > 0 && members.includes(species[i].terms[0][0]));
  const own = members.map((j) => inside.filter((i) => species[i].terms.length === 1 && species[i].terms[0][0] === j));
  const coupled = inside.filter((i) => species[i].terms.length > 1);
  const simple = inside.every((i) => species[i].terms.length <= 2 && species[i].terms.every(([, nu]) => nu === 1));
  const part = { members, inside, own, names: members.map((j) => masters[j]) };
  if (simple && members.length === 1) return { ...part, kind: 'linear' };
  // The hub is in every coupling; of two masters it is the later one.
  const hub = members.findLast((j) => coupled.every((i) => species[i].terms.some(([k]) => k === j)));
  if (simple && hub !== undefined) {
    const leaves = members.filter((j) => j !== hub);
    return {
      ...part, kind: leaves.length === 1 ? 'pair' : 'star', hub, ownHub: own[members.indexOf(hub)], leaves,
      ownLeaf: leaves.map((j) => own[members.indexOf(j)]),
      links: leaves.map((j) => coupled.filter((i) => species[i].terms.some(([k]) => k === j))),
    };
  }
  return { ...part, kind: 'general' };
}

/** The plan of a system by its masters. general: the general solve wherever masters are coupled. */
export function plan(present, records = RECORDS, general = false) {
  for (const b of present) if (!records.masters.includes(b)) throw new Error(`no master ${b}`);
  if (!plans.has(records)) {
    validate(records);
    plans.set(records, new Map());
  }
  const cache = plans.get(records);
  const masters = records.masters.filter((b) => present.includes(b));
  const key = `${masters.join(',')}${general ? ' general' : ''}`;
  if (cache.has(key)) return cache.get(key);

  const n = masters.length;
  const constants = [];
  const indexOfConstant = (id) => {
    if (!constants.includes(id)) constants.push(id);
    return constants.indexOf(id);
  };
  const species = records.species.filter((s) => Object.keys(s.masters).every((b) => masters.includes(b))).map((s) => ({
    id: s.id, p: s.p, w: s.w, charge: s.charge, size: s.size,
    terms: Object.entries(s.masters).map(([b, nu]) => [masters.indexOf(b), nu]).sort((a, b) => a[0] - b[0]),
    K: Object.entries(s.K).map(([c, power]) => [indexOfConstant(c), power]),
  }));
  const ids = [...masters, ...species.map((s) => s.id)];
  const sets = records.interactions.filter((set) => masters.includes(set.cap.master));
  const pairs = sets.flatMap((set, k) => set.pairs.filter(([a, b]) => ids.includes(a) && ids.includes(b))
    .map(([a, b, beta]) => [ids.indexOf(a), ids.indexOf(b), 2 * (beta * 1e-3), k]));

  // The connected parts of the graph whose edges are the species of two or more masters.
  const root = masters.map((_, j) => j);
  const find = (j) => (root[j] === j ? j : find(root[j]));
  for (const s of species) for (const [j] of s.terms) root[find(j)] = find(s.terms[0][0]);
  const parts = [...new Set(masters.map((_, j) => find(j)))].map((top) => structure(masters.map((_, j) => j).filter((j) => find(j) === top), species, masters))
    .map((part) => (general && (part.kind === 'pair' || part.kind === 'star') ? { ...part, kind: 'general' } : part));

  const result = {
    masters, species, ids, constants, parts, pairs, n,
    caps: sets.map((set) => [masters.indexOf(set.cap.master), set.cap.molality]),
    gases: records.gases.filter((gas) => masters.includes(gas.master)).map((gas) => ({ master: gas.master, index: masters.indexOf(gas.master), henry: gas.henry })),
    charge: [...masters.map(() => 0), ...species.map((s) => s.charge)], size: [...masters.map(() => 0), ...species.map((s) => s.size)],
    proton: ids.indexOf('H+'),
    text: parts.map((part) => (part.kind === 'pair' || part.kind === 'star' ? `${part.kind} ${masters[part.hub]}(${part.leaves.map((j) => masters[j]).join(' ')})` : `${part.kind} ${part.names.join(' ')}`)).join(', ') || 'no master',
    kinds: parts.map((part) => part.kind).filter((kind) => kind !== 'linear').join(' + ') || (n ? 'linear' : 'no master'),
  };
  cache.set(key, result);
  return result;
}

// ---------------------------------------------------------------------------------------------------------------------
// The solver. It knows masters, species and structures, and no compound's name.

/** One leaf on a hub: the leaf's free molality f from a q f^2 + (a c + q (hub - leaf)) f - c leaf = 0, no digits lost. */
function pair(a, q, c, leaf, hub) {
  const b = a * c + q * (hub - leaf);
  const root = Math.sqrt(b * b + 4 * a * q * leaf * c);
  return b >= 0 ? (2 * leaf * c) / (b + root) : (root - b) / (2 * a * q);
}

/**
 * Several leaves on a hub: x c + sum q x T / (a + q x) = hub for the hub's free molality x. The left side is concave and
 * rises, so a tangent's root never lies above the root: Newton's steps rise to it, and one that does not rise has met
 * rounding. The start is the better of the tangents at the two ends, 0 and hub / c.
 */
function star(hub, c, a, q, T, stats) {
  const high = hub / c;
  const newton = (x) => {
    stats.inner++;
    let f = x * c - hub;
    let slope = c;
    for (let i = 0; i < T.length; i++) {
      const s = a[i] + q[i] * x;
      f += (q[i] * x * T[i]) / s;
      slope += (q[i] * T[i] * a[i]) / (s * s);
    }
    return x - f / slope;
  };
  let x = Math.min(high, Math.max(newton(0), newton(high)));
  for (let i = 1; i <= 100; i++) {
    stats.newton = Math.max(stats.newton, i);
    const next = newton(x);
    if (!(next > x * (1 + 4e-16))) return x;
    x = next < high ? next : 0.5 * (x + high);
  }
  stats.stopped++;
  return x;
}

/**
 * Any part at a given h: Newton in the logarithms y of the masters' free molalities x. The balances
 * x_j + sum_i nu_ij m_i - T_j are the gradient of the convex sum(x) + sum(m) - sum(T y), and its second derivative is
 * diag(x) + sum_i m_i nu_i nu_i^T: a step always descends, and it is halved until the slope along it is no longer clearly
 * upward. x holds the start (0: from the totals) and takes the result.
 */
function generalPart(part, species, r, T, x, stats) {
  const { members, inside } = part;
  const n = members.length;
  const local = new Map(members.map((j, a) => [j, a]));
  const evaluate = (at) => {
    stats.inner++;
    const g = at.map((v, a) => v - T[members[a]]);
    const H = at.map((v, a) => at.map((_, b) => (a === b ? (v > 0 ? v : 1) : 0)));
    for (const i of inside) {
      let m = r[i];
      for (const [j, nu] of species[i].terms) for (let k = 0; k < nu; k++) m *= at[local.get(j)];
      for (const [j, nu] of species[i].terms) {
        const a = local.get(j);
        g[a] += nu * m;
        for (const [k, other] of species[i].terms) H[a][local.get(k)] += nu * other * m;
      }
    }
    return { g, H };
  };
  /** The step: symmetric elimination; a pivot cannot lie below the master's own free molality. */
  const step = ({ g, H }, at) => {
    const s = g.map((v) => -v);
    for (let a = 0; a < n; a++) {
      H[a][a] = Math.max(H[a][a], at[a]);
      for (let b = a + 1; b < n; b++) {
        const f = H[b][a] / H[a][a];
        if (f === 0) continue;
        for (let k = a + 1; k < n; k++) H[b][k] -= f * H[a][k];
        s[b] -= f * s[a];
      }
    }
    for (let a = n - 1; a >= 0; a--) {
      for (let k = a + 1; k < n; k++) s[a] -= H[a][k] * s[k];
      s[a] /= H[a][a];
    }
    return s;
  };
  let at = members.map((j, a) => {
    if (T[j] === 0) return 0;
    return x[j] > 0 ? x[j] : T[j] / part.own[a].reduce((sum, i) => sum + (species[i].terms[0][1] === 1 ? r[i] : 0), 1);
  });
  const moved = (s, t) => at.map((v, a) => {
    if (v === 0) return 0;
    stats.exp++;
    return v * Math.exp(t * s[a]);
  });
  let state = evaluate(at);
  let before = Infinity;
  let i = 1;
  for (; i <= 200; i++) {
    const { g } = state;
    const s = step(state, at);
    const longest = Math.max(...s.map(Math.abs));
    // The error falls as the step's square; a small step that no longer falls has met rounding.
    if (longest < 1e-9 || (longest < 1e-5 && longest > 0.5 * before)) {
      at = moved(s, 1);
      break;
    }
    before = longest;
    const slope = g.reduce((sum, v, a) => sum + v * s[a], 0);
    let t = Math.min(1, 8 / longest);
    for (let halvings = 0; ; halvings++) {
      const trial = moved(s, t);
      const next = evaluate(trial);
      const there = next.g.reduce((sum, v, a) => sum + v * s[a], 0);
      if (there <= 0.5 * Math.abs(slope) || halvings === 60) {
        if (halvings === 60) stats.stopped++;
        at = trial;
        state = next;
        break;
      }
      stats.halvings++;
      t *= 0.5;
    }
  }
  stats.newton = Math.max(stats.newton, Math.min(i, 200));
  if (i > 200) stats.stopped++;
  members.forEach((j, a) => { x[j] = at[a]; });
}

/**
 * One state of a system. totals: mol/kg of water by master. options: strong (mol/kg by strong ion), records, masters (the
 * plan's list; by default those with a total), general (the general solve wherever masters are coupled), cap: false, start
 * (free molalities to begin the passes from; by default every master at its total, so that each pass keeps the balances).
 */
export function solve(T, totals, options = {}) {
  const records = options.records ?? RECORDS;
  const system = plan(options.masters ?? Object.keys(totals).filter((b) => totals[b] > 0), records, options.general);
  for (const b of Object.keys(totals)) if (totals[b] > 0 && !system.masters.includes(b)) throw new Error(`the plan holds no ${b}`);
  const { species, parts, pairs, n, charge, size, proton } = system;
  const total = system.masters.map((b) => totals[b] ?? 0);
  const count = n + species.length;
  const stats = { passes: 0, charge: 0, inner: 0, exp: 0, log: 0, newton: 0, halvings: 0, stopped: 0 };
  const exp = (v) => { stats.exp++; return Math.exp(v); };
  const log = (v) => { stats.log++; return Math.log(v); };

  const lnT = log(T);
  const lnConstant = (id) => {
    const { a = 0, b = 0, c = 0, d = 0, e = 0, scale } = records.constants[id];
    return a / T + b * lnT + c + d * T + e * T * T + Math.log(scale);
  };
  const lnConstants = system.constants.map(lnConstant);
  const lnK = species.map((s) => s.K.reduce((sum, [c, power]) => sum + power * lnConstants[c], 0));
  const { A, B } = dm.debyeHueckel(T, options.density);
  const scale = system.caps.map(([j, cap]) => (options.cap !== false && total[j] > cap ? cap / total[j] : 1));
  let strongCharge = 0;
  let strongIonic = 0;
  let strongSolutes = 0;
  for (const ion of records.strong) {
    const m = options.strong?.[ion.id] ?? 0;
    strongCharge += ion.charge * m;
    strongIonic += 0.5 * m * ion.charge ** 2;
    strongSolutes += m;
  }

  const m = [...system.masters.map((b, j) => options.start?.[b] ?? total[j]), ...species.map(() => 0)];
  const next = new Array(count).fill(0);
  const lnG = new Array(count).fill(0);
  let water = 1;
  let lnWater = 0;
  let ionic = 0;
  const activity = () => {
    ionic = strongIonic;
    let solutes = strongSolutes;
    for (let s = 0; s < count; s++) {
      ionic += 0.5 * m[s] * charge[s] ** 2;
      solutes += m[s];
    }
    const root = Math.sqrt(ionic);
    for (let s = 0; s < count; s++) lnG[s] = charge[s] === 0 ? 0 : (-2.303 * A * charge[s] ** 2 * root) / (1 + B * size[s] * root);
    for (const [i, j, twice, set] of pairs) {
      lnG[i] += twice * (scale[set] * m[j]);
      if (i !== j) lnG[j] += twice * (scale[set] * m[i]);
    }
    water = (1 / dm.WATER) / (1 / dm.WATER + solutes);
    lnWater = log(water);
  };

  const free = new Array(n).fill(0);
  const c = new Array(species.length);
  const r = new Array(species.length);
  const sum = (list) => list.reduce((s, i) => s + r[i], 0);
  /** The molalities at h into `next`; returns the net charge. r: a species' molality over its masters' free molalities. */
  const at = (h) => {
    stats.charge++;
    for (let i = 0; i < species.length; i++) {
      const { p } = species[i];
      r[i] = p === 1 ? c[i] / h : p === -1 ? c[i] * h : p === 0 ? c[i] : p === 2 ? c[i] / (h * h) : c[i] * h ** -p;
    }
    for (const part of parts) {
      if (part.kind === 'general') {
        generalPart(part, species, r, total, free, stats);
        continue;
      }
      if (part.kind === 'linear') {
        stats.inner++;
        free[part.members[0]] = total[part.members[0]] / (1 + sum(part.own[0]));
        continue;
      }
      const hub = total[part.hub];
      const cHub = 1 + sum(part.ownHub);
      const a = part.ownLeaf.map((list) => 1 + sum(list));
      const q = part.links.map(sum);
      if (part.kind === 'pair') {
        stats.inner++;
        const leaf = part.leaves[0];
        free[leaf] = hub === 0 ? total[leaf] / a[0] : pair(a[0], q[0], cHub, total[leaf], hub);
        free[part.hub] = hub / (cHub + q[0] * free[leaf]);
      } else {
        const x = hub === 0 ? 0 : star(hub, cHub, a, q, part.leaves.map((j) => total[j]), stats);
        free[part.hub] = x;
        part.leaves.forEach((j, k) => { free[j] = total[j] / (a[k] + q[k] * x); });
      }
    }
    let net = strongCharge;
    for (let j = 0; j < n; j++) next[j] = free[j];
    for (let i = 0; i < species.length; i++) {
      let v = r[i];
      for (const [j, nu] of species[i].terms) for (let k = 0; k < nu; k++) v *= free[j];
      next[n + i] = v;
      net += charge[n + i] * v;
    }
    return net;
  };

  let converged = false;
  for (; stats.passes < 200; stats.passes++) {
    for (let i = 0; i < species.length; i++) {
      const s = species[i];
      let ln = lnK[i] + s.w * lnWater - s.p * lnG[proton] - lnG[n + i];
      for (const [j, nu] of s.terms) ln += nu * lnG[j];
      c[i] = exp(ln);
    }
    let low = -15 * Math.LN10;
    let high = 2 * Math.LN10;
    for (let i = 0; i < 80; i++) {
      const mid = 0.5 * (low + high);
      if (at(exp(mid)) > 0) high = mid;
      else low = mid;
    }
    at(exp(0.5 * (low + high)));
    let moved = 0;
    for (let s = 0; s < count; s++) {
      moved = Math.max(moved, Math.abs(next[s] - m[s]) / (Math.abs(next[s]) + 1e-12));
      m[s] = 0.5 * (m[s] + next[s]);
    }
    activity();
    if (moved < 1e-10) {
      converged = true;
      break;
    }
  }

  const pressures = Object.fromEntries(system.gases.map((gas) => [gas.master, m[gas.index] * exp(lnG[gas.index] + lnConstant(gas.henry))]));
  // Balances on the molalities given back, each relative to its total.
  const held = system.masters.map((_, j) => m[j]);
  let positive = 0;
  let negative = 0;
  for (const ion of records.strong) {
    const z = ion.charge * (options.strong?.[ion.id] ?? 0);
    if (z > 0) positive += z;
    else negative -= z;
  }
  species.forEach((s, i) => {
    for (const [j, nu] of s.terms) held[j] += nu * m[n + i];
    if (s.charge > 0) positive += s.charge * m[n + i];
    else negative -= s.charge * m[n + i];
  });
  const residual = Object.fromEntries(system.masters.map((b, j) => [b, total[j] > 0 ? Math.abs(held[j] / total[j] - 1) : Math.abs(held[j])]));
  residual.charge = Math.abs(positive - negative) / Math.max(positive, negative);
  return {
    m: Object.fromEntries(system.ids.map((id, s) => [id, m[s]])), gamma: Object.fromEntries(system.ids.map((id, s) => [id, Math.exp(lnG[s])])),
    pressures, water, ionic, pH: -(lnG[proton] + log(m[proton])) / Math.LN10, converged, residual, stats, plan: system,
  };
}

// ---------------------------------------------------------------------------------------------------------------------
// The same chemistry by hand: the reference. Constants from the two scripts, one star with its hub, carbon dioxide.

export const BASES = ['MEA', 'DEA', 'MDEA', 'NH3'];
// The amine molality up to which its interactions are used as published (AqueousRecords.Master.pairCap; dm-law.mjs has no cap): above it
// the interaction sum takes the molalities times cap / total.
export const CAP = { MEA: 9, DEA: 6.35, MDEA: 8.4 };
const AMMONIUM_SIZE = 2.5;
const AMMONIA_CARBAMATE_SIZE = 4.5;

const BASE_FORMS = ['Am', 'AmH', 'AmCOO'];
const BASE_CHARGE = [0, 1, -1];
const SHARED = ['CO2', 'HCO3', 'CO3', 'H2S', 'HS', 'H', 'OH'];
const SHARED_CHARGE = [0, -1, -2, 0, -1, 1, -1];

/** The shared species' and each base's constants at T. */
function constantsAt(T, names) {
  const Kw = dm.edwards(dm.EDWARDS.water, T);
  return {
    Kw,
    K1: dm.constant(dm.TABLE_I.carbonic, T),
    K2: dm.constant(dm.TABLE_I.bicarbonate, T),
    KS: dm.constant(dm.TABLE_I.sulfide, T),
    henryCO2: dm.constant(dm.TABLE_I.henryCarbonDioxide, T),
    henryH2S: dm.constant(dm.TABLE_I.henrySulfide, T),
    henryNH3: sour.of(sour.H.ammonia, T) * sour.ATM,
    Ka: names.map((b) => (b === 'NH3' ? Kw / sour.of(sour.K.ammonia, T) : dm.constant(dm.TABLE_I.acid[b], T))),
    Kc: names.map((b) => {
      if (b === 'NH3') return sour.carbamate(T);
      return dm.TABLE_I.carbamate[b] ? dm.constant(dm.TABLE_I.carbamate[b], T) : 0;
    }),
  };
}

/** Species of a set of bases: each base's three forms, then the shared ones (dm-law.mjs's order with one amine). */
function layout(names, totals, options) {
  const form = [];
  const charge = [];
  const size = [];
  const owner = [];
  names.forEach((b, i) => {
    const sizes = b === 'NH3' ? [0, AMMONIUM_SIZE, AMMONIA_CARBAMATE_SIZE] : [0, dm.CARBAMATE_SIZE[b], dm.CARBAMATE_SIZE[b]];
    BASE_FORMS.forEach((f, k) => {
      form.push(f);
      charge.push(BASE_CHARGE[k]);
      size.push(sizes[k]);
      owner.push(i);
    });
  });
  SHARED.forEach((f, k) => {
    form.push(f);
    charge.push(SHARED_CHARGE[k]);
    size.push(dm.SIZE[f] ?? 0);
    owner.push(-1);
  });
  // Interactions: only inside one amine's table. Each entry: 2 beta, the other species, the amine's scale at its cap.
  const pairs = form.map((f, s) => {
    const list = [];
    form.forEach((other, j) => {
      if (owner[s] >= 0 && owner[j] >= 0 && owner[s] !== owner[j]) return;
      const base = owner[s] >= 0 ? owner[s] : owner[j];
      const table = base < 0 ? undefined : dm.BETA[names[base]];
      const value = table?.[`${f},${other}`] ?? table?.[`${other},${f}`];
      if (value === undefined) return;
      const cap = CAP[names[base]];
      const scale = options.cap !== false && totals[base] > cap ? cap / totals[base] : 1;
      list.push([2 * (value * 1e-3), j, scale]);
    });
    return list;
  });
  return { form, charge, size, owner, pairs };
}

/** The free carbon dioxide with two or more carbamates, by d, k and T of each; see `star`. */
function freeCarbonDioxide(C, c1, d, k, T, stats) {
  const high = C / c1;
  const newton = (x) => {
    let f = x * c1 - C;
    let slope = c1;
    for (let i = 0; i < T.length; i++) {
      const s = d[i] + k[i] * x;
      f += (k[i] * x * T[i]) / s;
      slope += (k[i] * T[i] * d[i]) / (s * s);
    }
    return x - f / slope;
  };
  let x = Math.min(high, Math.max(newton(0), newton(high)));
  for (let i = 1; i <= 100; i++) {
    stats.newton = Math.max(stats.newton, i);
    const next = newton(x);
    if (!(next > x * (1 + 4e-16))) return x;
    x = next < high ? next : 0.5 * (x + high);
  }
  stats.newtonStopped++;
  return x;
}

/**
 * One state of the reference. options: anion, cation (mol of charge per kg); cap: false drops the interaction cap;
 * dmRoot: the quadratic's root in dm-law.mjs's form, which loses the digits of a small free base; oldCarbamate: water's
 * activity left in the ammonia carbamate.
 */
export function hardWired(T, bases, C, S, options = {}) {
  for (const b of Object.keys(bases)) if (!BASES.includes(b)) throw new Error(`unknown base ${b}`);
  const names = BASES.filter((b) => bases[b] > 0);
  const totals = names.map((b) => bases[b]);
  const n = names.length;
  const anion = options.anion ?? 0;
  const cation = options.cation ?? 0;
  const k = constantsAt(T, names);
  const { form, charge, size, pairs } = layout(names, totals, options);
  const count = form.length;
  const [CO2, HCO3, CO3, H2S, HS, H, OH] = SHARED.map((_, i) => 3 * n + i);
  const formers = names.map((_, i) => i).filter((i) => k.Kc[i] > 0);
  const dmRoot = options.dmRoot === true;
  const { A, B } = dm.debyeHueckel(T, options.density);
  const stats = { newton: 0, newtonStopped: 0 };

  const m = new Array(count).fill(0);
  totals.forEach((t, i) => { m[3 * i] = t; });
  let g = new Array(count).fill(1);
  let water = 1;
  let ionic = 0;
  const activity = () => {
    ionic = 0;
    for (let s = 0; s < count; s++) ionic += 0.5 * m[s] * charge[s] ** 2;
    ionic += 0.5 * anion;
    ionic += 0.5 * cation;
    const root = Math.sqrt(ionic);
    g = form.map((_, s) => {
      let ln = 0;
      if (charge[s] !== 0) ln -= (2.303 * A * charge[s] ** 2 * root) / (1 + B * size[s] * root);
      for (const [twice, j, scale] of pairs[s]) ln += twice * (scale * m[j]);
      return Math.exp(ln);
    });
    let solutes = anion + cation;
    for (let s = 0; s < count; s++) solutes += m[s];
    water = (1 / dm.WATER) / (1 / dm.WATER + solutes);
  };

  let passes = 0;
  let converged = false;
  for (; passes < 200; passes++) {
    const ka = names.map((_, i) => (k.Ka[i] * g[3 * i + 1]) / (g[3 * i] * g[H]));
    const k1 = (k.K1 * water * g[CO2]) / (g[H] * g[HCO3]);
    const k2 = (k.K2 * g[HCO3]) / (g[H] * g[CO3]);
    const ks = (k.KS * g[H2S]) / (g[H] * g[HS]);
    const kw = (k.Kw * water) / (g[H] * g[OH]);
    // The carbamate's coefficient is top / h: carbamate = (top / h) B CO2.
    const top = names.map((b, i) => {
      if (b === 'NH3') {
        // Kc = NH2COO w / (NH3 HCO3), and k1 holds w: it cancels.
        const withWater = ((k.Kc[i] * g[3 * i] * g[HCO3]) / g[3 * i + 2]) * k1;
        return options.oldCarbamate ? withWater : withWater / water;
      }
      return ((k.Kc[i] * g[3 * i] * g[3 * i] * g[CO2]) / (g[3 * i + 1] * g[3 * i + 2])) * ka[i];
    });
    const at = (h) => {
      const s = new Array(count);
      const c1 = 1 + k1 / h + (k1 * k2) / (h * h);
      const a = ka.map((x) => 1 + h / x);
      const q = top.map((x) => x / h);
      const free = totals.map((t, i) => t / a[i]);
      let co2;
      if (C === 0 || formers.length === 0) co2 = C / c1;
      else if (formers.length === 1) {
        const i = formers[0];
        const total = totals[i];
        const b = a[i] * c1 + q[i] * (C - total);
        const root = Math.sqrt(b * b + 4 * a[i] * q[i] * total * c1);
        free[i] = dmRoot || b < 0 ? (-b + root) / (2 * a[i] * q[i]) : (2 * total * c1) / (b + root);
        co2 = C / (c1 + q[i] * free[i]);
      } else {
        co2 = freeCarbonDioxide(C, c1, formers.map((i) => a[i]), formers.map((i) => q[i]), formers.map((i) => totals[i]), stats);
        for (const i of formers) free[i] = totals[i] / (a[i] + q[i] * co2);
      }
      const h2s = S / (1 + ks / h);
      for (let i = 0; i < n; i++) {
        s[3 * i] = free[i];
        s[3 * i + 1] = (free[i] * h) / ka[i];
        s[3 * i + 2] = q[i] * free[i] * co2;
      }
      s[CO2] = co2;
      s[HCO3] = (co2 * k1) / h;
      s[CO3] = (co2 * k1 * k2) / (h * h);
      s[H2S] = h2s;
      s[HS] = (h2s * ks) / h;
      s[H] = h;
      s[OH] = kw / h;
      let net = 0;
      for (let i = 0; i < n; i++) net += s[3 * i + 1];
      net = net + h - s[HCO3] - 2 * s[CO3];
      for (let i = 0; i < n; i++) net -= s[3 * i + 2];
      net = net - s[HS] - s[OH] - anion + cation;
      return { s, net };
    };
    let low = -15 * Math.LN10;
    let high = 2 * Math.LN10;
    for (let i = 0; i < 80; i++) {
      const mid = 0.5 * (low + high);
      if (at(Math.exp(mid)).net > 0) high = mid;
      else low = mid;
    }
    const next = at(Math.exp(0.5 * (low + high))).s;
    let moved = 0;
    for (let s = 0; s < count; s++) {
      moved = Math.max(moved, Math.abs(next[s] - m[s]) / (Math.abs(next[s]) + 1e-12));
      m[s] = 0.5 * (m[s] + next[s]);
    }
    activity();
    if (moved < 1e-10) {
      converged = true;
      break;
    }
  }


  return describe({
    names, totals, C, S, anion, cation, passes, converged, newton: stats.newton, stopped: stats.newtonStopped, water, ionic,
    forms: names.map((_, i) => [m[3 * i], m[3 * i + 1], m[3 * i + 2]]), shared: SHARED.map((_, i) => m[3 * n + i]),
    gamma: Object.fromEntries(form.map((f, s) => [s < 3 * n ? `${names[Math.floor(s / 3)]}.${f}` : f, g[s]])),
    pH: -Math.log10(g[H] * m[H]), carbonDioxidePa: g[CO2] * m[CO2] * k.henryCO2, sulfidePa: g[H2S] * m[H2S] * k.henryH2S,
    ammoniaPa: names.includes('NH3') ? g[3 * n - 3] * m[3 * n - 3] * k.henryNH3 : 0, structure: 'by hand',
  });
}

// ---------------------------------------------------------------------------------------------------------------------
// A state as the checks read it: by base, with each base's bound gases.

function describe({ names, totals, C, S, anion, cation, forms, shared, stopped, ...rest }) {
  const base = {};
  names.forEach((b, i) => { base[b] = { total: totals[i], free: forms[i][0], protonated: forms[i][1], carbamate: forms[i][2] }; });
  const m = Object.fromEntries(SHARED.map((f, i) => [f, shared[i]]));
  // Each anion shared among the cations in proportion to their charge. Without a cation the anions stay unpaired.
  const cations = names.reduce((sum, b) => sum + base[b].protonated, 0) + cation;
  const pairing = {};
  const share = (x) => ({ HS: m.HS * x, HCO3: m.HCO3 * x, CO3: m.CO3 * x });
  for (const b of names) {
    const p = share(cations > 0 ? base[b].protonated / cations : 0);
    pairing[b] = { ...p, sulfide: p.HS, carbonDioxide: p.HCO3 + p.CO3 + base[b].carbamate };
  }
  if (cation > 0) {
    const p = share(cation / cations);
    pairing.strong = { ...p, sulfide: p.HS, carbonDioxide: p.HCO3 + p.CO3 };
  }
  // Balances on the molalities given back, each relative to its total.
  const relative = (sum, total) => (total > 0 ? Math.abs(sum / total - 1) : Math.abs(sum));
  const carbamates = names.reduce((sum, b) => sum + base[b].carbamate, 0);
  const positive = cations + m.H;
  const negative = m.HCO3 + 2 * m.CO3 + m.HS + m.OH + anion + carbamates;
  const residual = {
    carbon: relative(m.CO2 + m.HCO3 + m.CO3 + carbamates, C), sulfur: relative(m.H2S + m.HS, S),
    charge: Math.abs(positive - negative) / Math.max(positive, negative),
  };
  for (const b of names) residual[b] = relative(base[b].free + base[b].protonated + base[b].carbamate, base[b].total);
  return { bases: base, m, newtonStopped: stopped, ...rest, pairing, residual };
}

const FORMS = { MEA: ['MEA', 'MEAH+', 'MEACOO-'], DEA: ['DEA', 'DEAH+', 'DEACOO-'], MDEA: ['MDEA', 'MDEAH+', ''], NH3: ['NH3', 'NH4+', 'NH2COO-'] };
const SHARED_IDS = ['CO2', 'HCO3-', 'CO3--', 'H2S', 'HS-', 'H+', 'OH-'];
/** What every check adds to its own options (the command line's), and a listener on every state a check asks for. */
let mode = {};
let listener;

/** One state through the records and the plan, or with `hardWired` through the reference; bases, C, S, anion, cation as there. */
export function speciate(T, bases, C, S, given = {}) {
  const options = { ...mode, ...given };
  if (options.hardWired) return hardWired(T, bases, C, S, options);
  const { anion = 0, cation = 0 } = options;
  const names = BASES.filter((b) => bases[b] > 0);
  const records = options.records ?? (options.oldCarbamate ? OLD_CARBAMATE : RECORDS);
  const s = solve(T, { ...bases, CO2: C, H2S: S }, { ...options, records, strong: { anion, cation } });
  const state = describe({
    names, totals: names.map((b) => bases[b]), C, S, anion, cation, passes: s.stats.passes, converged: s.converged, newton: s.stats.newton,
    stopped: s.stats.stopped, water: s.water, ionic: s.ionic, forms: names.map((b) => FORMS[b].map((id) => s.m[id] ?? 0)), shared: SHARED_IDS.map((id) => s.m[id] ?? 0),
    gamma: s.gamma, pH: s.pH, carbonDioxidePa: s.pressures.CO2 ?? 0, sulfidePa: s.pressures.H2S ?? 0, ammoniaPa: s.pressures.NH3 ?? 0,
    structure: s.plan.text, kinds: s.plan.kinds, stats: s.stats,
  });
  listener?.(state, T, bases, C, S, options);
  return state;
}

// ---------------------------------------------------------------------------------------------------------------------
// The checks.

const AMINES = ['MEA', 'DEA', 'MDEA'];
const fmt = (x, digits = 4) => (Number.isFinite(x) ? x.toPrecision(digits) : String(x));
const row = (cells, widths) => console.log(cells.map((c, i) => String(typeof c === 'number' ? fmt(c) : c).padEnd(Array.isArray(widths) ? widths[i] : widths)).join(' '));

/** The largest relative difference of one state of this law against dm-law.mjs's, and where it is. */
function difference(amine, ours, theirs) {
  const pairs = [
    ['free amine', ours.bases[amine].free, theirs.m.Am], ['protonated', ours.bases[amine].protonated, theirs.m.AmH],
    ['carbamate', ours.bases[amine].carbamate, theirs.m.AmCOO], ...SHARED.map((s) => [s, ours.m[s], theirs.m[s]]),
    ['p CO2', ours.carbonDioxidePa, theirs.carbonDioxidePa], ['p H2S', ours.sulfidePa, theirs.sulfidePa],
  ];
  let worst = 0;
  let where = '';
  let equal = true;
  for (const [name, x, y] of pairs) {
    if (Object.is(x, y) || x === y) continue;
    equal = false;
    const d = Math.abs(x - y) / Math.max(Math.abs(x), Math.abs(y));
    if (!(d <= worst)) [worst, where] = [d, name];
  }
  return { equal, worst, where };
}

function check1() {
  for (const [title, law, cap] of [['the reference in dm-law.mjs\'s form, no cap', (...a) => hardWired(...a), false], ['this law, no cap', speciate, false], ['this law', speciate, true]]) {
    console.log(`\none amine alone against dm-law.mjs: ${title}`);
    row(['amine', 'wt%', 'mol/kg', 'states', 'equal', 'dm-law not converged', 'largest rel. difference', 'where'], 24);
    for (const amine of AMINES) {
      for (const w of [0.15, 0.3, 0.5]) {
        const total = dm.molality(amine, w);
        let states = 0;
        let equal = 0;
        let stuck = 0;
        let worst = { worst: 0, text: '' };
        for (const celsius of [40, 80, 120]) for (let c = 0; c <= 8; c++) for (let s = 0; s <= 6; s++) for (const strong of [0, 0.05]) {
          const C = (c / 10) * total;
          const S = (s / 10) * total;
          const theirs = dm.speciate(amine, celsius + 273.15, total, C, S, { strong });
          const ours = law(celsius + 273.15, { [amine]: total }, C, S, { anion: strong, cap, dmRoot: law !== speciate });
          const d = difference(amine, ours, theirs);
          states++;
          if (d.equal) equal++;
          if (theirs.passes >= 200) stuck++;
          if (d.worst > worst.worst) worst = { worst: d.worst, text: `${d.where}, ${celsius} C, CO2 ${c / 10}, H2S ${s / 10}, anion ${strong}` };
        }
        row([amine, String(w * 100), total, String(states), String(equal), String(stuck), worst.worst, worst.text], 24);
      }
    }
  }
}

function check2(path = new URL('./measured-loadings.csv', import.meta.url), cap = false) {
  const lines = readFileSync(path, 'utf8').split(/\r?\n/).filter((l) => l && !l.startsWith('#') && !l.startsWith('source_key'));
  const groups = new Map();
  let points = 0;
  let equal = 0;
  let above = 0;
  let largest = 0;
  for (const line of lines) {
    const [, amine, basis, conc, celsius, aC, aS, gas, pressure, use] = line.split(',').map((x) => x.trim());
    const total = basis === 'molal' ? Number(conc) : dm.molality(amine, Number(conc));
    const T = Number(celsius) + 273.15;
    const ours = speciate(T, { [amine]: total }, Number(aC) * total, Number(aS) * total, { cap });
    const theirs = dm.speciate(amine, T, total, Number(aC) * total, Number(aS) * total, {});
    points++;
    const d = difference(amine, ours, theirs);
    if (d.equal) equal++;
    largest = Math.max(largest, d.worst);
    if (total > CAP[amine]) above++;
    if (use === 'weak') continue;
    const key = `${amine} ${gas}${Number(aC) > 0.02 && Number(aS) > 0.02 ? ' mixed' : ''}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push([ours, theirs].map((s) => Math.log(Number(pressure) / (gas === 'CO2' ? s.carbonDioxidePa : s.sulfidePa))));
  }
  console.log(`\nmeasured points, the interaction cap ${cap ? 'on' : 'off'}: ${points} points, ${equal} equal to dm-law.mjs in every number, largest relative difference ${largest.toExponential(1)}, ${above} above their amine's cap`);
  console.log('measured/law: geometric mean, scatter factor, lowest, highest; this law, then dm-law.mjs');
  for (const [key, logs] of [...groups].sort((a, b) => a[0].localeCompare(b[0]))) {
    const cells = [0, 1].map((side) => {
      const v = logs.map((l) => l[side]);
      const mean = v.reduce((a, b) => a + b, 0) / v.length;
      const sd = Math.sqrt(v.reduce((a, b) => a + (b - mean) ** 2, 0) / Math.max(1, v.length - 1));
      return [mean, sd, Math.min(...v), Math.max(...v)].map((x) => fmt(Math.exp(x), 3).padEnd(8)).join(' ');
    });
    console.log(`${key.padEnd(16)} ${String(logs.length).padEnd(4)} ${cells.join('  |  ')}`);
  }
}

function check3() {
  const old = (celsius, N, S, C, anion = 0) => sour.speciate(celsius + 273.15, N, S, C, 'bromley', anion, 0);
  const both = (celsius, N, S, C, anion = 0) => [old(celsius, N, S, C, anion), speciate(celsius + 273.15, { NH3: N }, C, S, { anion })];

  console.log('(a) Edwards\' measured points, law / measured: today\'s law, then this law');
  row(['table', 'T C', 'NH3', 'H2S', 'CO2', 'P today', 'P new', 'pNH3 today', 'pNH3 new', 'pAcid today', 'pAcid new', 'ionic new'], 11);
  for (const [table, celsius, N, S, C, P, yN, yA] of sour.POINTS) {
    const [a, b] = both(celsius, N, S, C);
    const steam = b.water * sour.saturation(celsius + 273.15);
    const total = (b.ammoniaPa + b.sulfidePa + b.carbonDioxidePa + steam) / sour.ATM;
    const acid = S > 0 ? [a.p.H2S, b.sulfidePa] : [a.p.CO2, b.carbonDioxidePa];
    row([table, String(celsius), N, S, C, a.total / sour.ATM / P, total / P, a.p.NH3 / sour.ATM / (P * yN), b.ammoniaPa / sour.ATM / (P * yN),
      acid[0] / sour.ATM / (P * yA), acid[1] / sour.ATM / (P * yA), b.ionic], 11);
  }

  console.log('\n(b) refinery strength, Pa');
  row(['NH3=H2S', 'T C', 'pH2S today', 'pH2S new', 'new/today', 'pNH3 today', 'pNH3 new', 'new/today'], 11);
  for (const x of [0.05, 0.3, 1.0]) for (const celsius of [40, 110]) {
    const [a, b] = both(celsius, x, x, 0);
    row([x, String(celsius), a.p.H2S, b.sulfidePa, b.sulfidePa / a.p.H2S, a.p.NH3, b.ammoniaPa, b.ammoniaPa / a.p.NH3], 11);
  }

  for (const C of [0, 0.05]) {
    console.log(`\n(${C ? 'd' : 'c'}) stripper reference: NH3 0.30, H2S 0.20, CO2 ${C} mol/kg; pressures in Pa, molecular shares`);
    row(['T C', 'anion', 'pNH3 today', 'new', 'ratio', 'pH2S today', 'new', 'ratio', 'NH3 share', 'new', 'H2S share', 'new', ...(C ? ['pCO2 today', 'new', 'ratio'] : [])], 10);
    for (const celsius of [95, 110, 120, 125]) for (const anion of [0, 0.01, 0.1]) {
      const [a, b] = both(celsius, 0.3, 0.2, C, anion);
      row([String(celsius), String(anion), a.p.NH3, b.ammoniaPa, b.ammoniaPa / a.p.NH3, a.p.H2S, b.sulfidePa, b.sulfidePa / a.p.H2S, a.state.NH3 / 0.3, b.bases.NH3.free / 0.3,
        a.state.H2S / 0.2, b.m.H2S / 0.2, ...(C ? [a.p.CO2, b.carbonDioxidePa, b.carbonDioxidePa / a.p.CO2] : [])], 10);
    }
  }

  console.log('\nthe constants, this law / today\'s (Weiland\'s rows over Edwards\')');
  row(['T C', 'K1', 'K2', 'KS', 'H H2S', 'H CO2', 'Ka NH3'], 10);
  for (const celsius of [40, 80, 95, 110, 125]) {
    const T = celsius + 273.15;
    const k = constantsAt(T, ['NH3']);
    row([String(celsius), k.K1 / sour.of(sour.K.carbonic, T), k.K2 / sour.of(sour.K.bicarbonate, T), k.KS / sour.of(sour.K.sulfide, T),
      k.henryH2S / (sour.of(sour.H.sulfide, T) * sour.ATM), k.henryCO2 / (sour.of(sour.H.carbonDioxide, T) * sour.ATM), k.Ka[0] / (sour.of(sour.K.water, T) / sour.of(sour.K.ammonia, T))], 10);
  }
}

function printState(title, state) {
  console.log(`\n${title}`);
  console.log(`  pCO2 ${fmt(state.carbonDioxidePa)} Pa, pH2S ${fmt(state.sulfidePa)} Pa, pNH3 ${fmt(state.ammoniaPa)} Pa, pH ${fmt(state.pH)}, ionic strength ${fmt(state.ionic)}, passes ${state.passes}, Newton at most ${state.newton}`);
  for (const [b, x] of Object.entries(state.bases)) {
    const p = state.pairing[b];
    console.log(`  ${b.padEnd(6)} free ${fmt(x.free)}  protonated ${fmt(x.protonated)}  carbamate ${fmt(x.carbamate)}  | bound hydrogen sulfide ${fmt(p.sulfide)}  bound carbon dioxide ${fmt(p.carbonDioxide)}`);
  }
  if (state.pairing.strong) console.log(`  strong cation  | bound hydrogen sulfide ${fmt(state.pairing.strong.sulfide)}  bound carbon dioxide ${fmt(state.pairing.strong.carbonDioxide)}`);
  console.log(`  shared ${SHARED.map((s) => `${s} ${fmt(state.m[s])}`).join('  ')}`);
}

function check4() {
  const M = dm.molality('MDEA', 0.45);
  console.log(`(a) 45 wt% MDEA (${fmt(M)} mol/kg), CO2 loading 0.10, with ammonia`);
  row(['T C', 'aH2S', 'NH3', 'pH2S Pa', 'pCO2 Pa', 'pNH3 Pa', 'NH4+ share', 'carb. share', 'MDEA: H2S', 'MDEA: CO2', 'NH3: H2S', 'NH3: CO2', 'both fall'], 11);
  let allFall = true;
  for (const celsius of [40, 120]) for (const aS of [0.05, 0.15, 0.3]) {
    let before;
    for (const N of [0, 0.05, 0.2, 0.5]) {
      const r = speciate(celsius + 273.15, { MDEA: M, NH3: N }, 0.1 * M, aS * M);
      const a = r.bases.NH3 ?? { protonated: 0, carbamate: 0 };
      const p = r.pairing.NH3 ?? { sulfide: 0, carbonDioxide: 0 };
      const falls = !before || (r.sulfidePa < before.sulfidePa && r.carbonDioxidePa < before.carbonDioxidePa);
      allFall &&= falls;
      row([String(celsius), String(aS), String(N), r.sulfidePa, r.carbonDioxidePa, r.ammoniaPa, N ? a.protonated / N : '-', N ? a.carbamate / N : '-',
        r.pairing.MDEA.sulfide, r.pairing.MDEA.carbonDioxide, p.sulfide, p.carbonDioxide, before ? (falls ? 'yes' : 'NO') : '-'], 11);
      before = r;
    }
  }
  console.log(`more ammonia lowers both acid gases at every row: ${allFall ? 'yes' : 'NO'}`);

  // Weight fractions of a blend are of the whole solution: water is the rest.
  const blend = { MEA: (0.05 / 0.55) * dm.molality('MEA', 0.5), MDEA: (0.4 / 0.55) * dm.molality('MDEA', 0.5) };
  const sum = blend.MEA + blend.MDEA;
  console.log(`\n(b) 5 wt% MEA with 40 wt% MDEA: ${fmt(blend.MEA)} and ${fmt(blend.MDEA)} mol/kg; loadings per mol of both`);
  for (const celsius of [40, 120]) for (const [c, s] of [[0.05, 0.05], [0.2, 0.1], [0.4, 0.2]])
    printState(`${celsius} C, CO2 ${c}, H2S ${s}`, speciate(celsius + 273.15, blend, c * sum, s * sum));

  console.log('\n(c) MEA 2, DEA 2, NH3 1 mol/kg, strong anion 0.05');
  for (const celsius of [40, 120]) printState(`${celsius} C, CO2 1.0, H2S 0.5 mol/kg`, speciate(celsius + 273.15, { MEA: 2, DEA: 2, NH3: 1 }, 1, 0.5, { anion: 0.05 }));

  console.log('\n(d) continuity: 45 wt% MDEA, loadings 0.1 and 0.1, 40 C; pressures over those without ammonia, pNH3 per mol/kg');
  const T = 313.15;
  const none = speciate(T, { MDEA: M }, 0.1 * M, 0.1 * M);
  for (const [law, title] of [[speciate, 'this law'], [(...a) => hardWired(...a, { ...mode, dmRoot: true }), 'the reference with dm-law.mjs\'s root, -b + sqrt(...)']]) {
    console.log(title);
    row(['NH3', 'pCO2 - 1', 'pH2S - 1', 'pNH3/NH3', 'NH3 balance', 'carbon balance', 'passes', 'converged'], 14);
    for (const N of [1e-12, 1e-9, 1e-6, 1e-3]) {
      const r = law(T, { MDEA: M, NH3: N }, 0.1 * M, 0.1 * M);
      row([N.toExponential(0), (r.carbonDioxidePa / none.carbonDioxidePa - 1).toExponential(2), (r.sulfidePa / none.sulfidePa - 1).toExponential(2), r.ammoniaPa / N,
        r.residual.NH3.toExponential(1), r.residual.carbon.toExponential(1), String(r.passes), String(r.converged)], 14);
    }
  }
  console.log('two carbamates: the same with MEA 1e-12 beside DEA 4 mol/kg, loadings 0.2 and 0.1, 40 C');
  const alone = speciate(T, { DEA: 4 }, 0.8, 0.4);
  for (const x of [1e-12, 1e-9, 1e-6, 1e-3]) {
    const r = speciate(T, { DEA: 4, MEA: x }, 0.8, 0.4);
    row([x.toExponential(0), (r.carbonDioxidePa / alone.carbonDioxidePa - 1).toExponential(2), (r.sulfidePa / alone.sulfidePa - 1).toExponential(2)], 14);
  }
}

/** The mulberry32 generator. */
function generator(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Random states of any bases, gases and strong ions. */
function* randomStates(count, seed) {
  const random = generator(seed);
  for (let i = 0; i < count; i++) {
    const celsius = 150 * random();
    const bases = {};
    let total = 0;
    for (const b of BASES) {
      const present = random() < 0.5;
      const x = random() * (b === 'NH3' ? 6 : 10);
      if (present) total += bases[b] = x;
    }
    const C = 1.2 * total * random();
    const S = 1.2 * total * random();
    const [hasAnion, anionSize, hasCation, cationSize] = [random(), random(), random(), random()];
    yield { index: i, celsius, bases, C, S, anion: hasAnion < 0.25 ? anionSize : 0, cation: hasCation < 0.25 ? cationSize : 0 };
  }
}

function check5(count = 20000, seed = 20261226) {
  console.log(`${count} random states, seed ${seed}`);
  const failures = { 'no convergence in 200 passes': 0, 'not a number': 0, 'negative molality': 0, 'charge balance off by more than 1e-6': 0 };
  const worst = {};
  const list = [];
  const passes = [];
  let newton = 0;
  let stopped = 0;
  const kindsSeen = {};
  for (const input of randomStates(count, seed)) {
    const { index: i, celsius, bases, C, S, anion, cation } = input;
    const r = speciate(celsius + 273.15, bases, C, S, { anion, cation });
    if (r.kinds) kindsSeen[r.kinds] = (kindsSeen[r.kinds] ?? 0) + 1;
    const all = [...Object.values(r.m), ...Object.values(r.bases).flatMap((x) => [x.free, x.protonated, x.carbamate])];
    const numbers = [...all, r.carbonDioxidePa, r.sulfidePa, r.ammoniaPa, r.pH];
    const why = [];
    if (!r.converged) why.push('no convergence in 200 passes');
    if (numbers.some((x) => !Number.isFinite(x))) why.push('not a number');
    if (all.some((x) => x < 0)) why.push('negative molality');
    if (r.residual.charge > 1e-6) why.push('charge balance off by more than 1e-6');
    for (const w of why) failures[w]++;
    passes.push(r.passes);
    newton = Math.max(newton, r.newton);
    stopped += r.newtonStopped;
    let largest = 0;
    for (const [name, x] of Object.entries(r.residual)) {
      const value = Number.isNaN(x) ? Infinity : x;
      largest = Math.max(largest, value);
      if (!(worst[name]?.value >= value)) worst[name] = { value, index: i };
    }
    list.push({ rank: why.length ? 1e6 + largest : largest, why, input, r });
  }
  if (Object.keys(kindsSeen).length) console.log('structures (states):', Object.entries(kindsSeen).map(([k, v]) => `${k} ${v}`).join(', '));
  const failed = list.filter((x) => x.why.length);
  console.log('failures', JSON.stringify(failures), ' states with any:', failed.length);
  const kinds = {};
  for (const { input } of failed) {
    const kind = `${Object.keys(input.bases).join('+') || 'no base'}${input.anion > Object.values(input.bases).reduce((a, b) => a + b, 0) ? ', anion above the bases' : ''}`;
    kinds[kind] = (kinds[kind] ?? 0) + 1;
  }
  if (failed.length) console.log('failed states by kind:', JSON.stringify(kinds));
  passes.sort((a, b) => a - b);
  console.log(`passes: median ${passes[count >> 1]}, 99 % ${passes[Math.floor(0.99 * count)]}, most ${passes[count - 1]}; Newton steps at most ${newton}, stopped at its cap ${stopped} times`);
  console.log('largest residual of each balance over its total:', Object.entries(worst).map(([name, x]) => `${name} ${x.value.toExponential(2)} (#${x.index})`).join(', '));
  list.sort((a, b) => b.rank - a.rank);
  console.log('\nthe five worst states');
  for (const { why, input, r } of list.slice(0, 5)) {
    console.log(JSON.stringify(input));
    console.log(`  ${why.join(', ') || 'no failure'}; residuals ${Object.entries(r.residual).map(([n, x]) => `${n} ${x.toExponential(1)}`).join(', ')}`);
    printState(`  state #${input.index}`, r);
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// The proofs of the solver.

/** Largest relative difference of two states over every molality, pressure and the pH, and where. */
function apart(x, y) {
  let worst = 0;
  let where = '';
  const see = (name, a, b) => {
    if (a === b) return;
    const d = Math.abs(a - b) / Math.max(Math.abs(a), Math.abs(b));
    if (!(d <= worst)) [worst, where] = [d, name];
  };
  for (const b of Object.keys(x.bases)) for (const f of ['free', 'protonated', 'carbamate']) see(`${b} ${f}`, x.bases[b][f], y.bases[b][f]);
  for (const s of SHARED) see(s, x.m[s], y.m[s]);
  for (const p of ['carbonDioxidePa', 'sulfidePa', 'ammoniaPa', 'pH']) see(p, x[p], y[p]);
  return { worst, where };
}

const muted = (work) => {
  const { log } = console;
  console.log = () => {};
  try {
    work();
  } finally {
    console.log = log;
  }
};

/**
 * Every state of the five checks, through the records and through the reference: from the reference's own start of the passes
 * (both gases at 0), where only rounding is left between them, and from the solver's (each gas at its total).
 */
function proofRecords(count) {
  const widths = [22, 7, 7, 8, 13, 20, 20];
  for (const oldCarbamate of [false, true]) {
    console.log(`\nrecords against the reference, the ammonia carbamate ${oldCarbamate ? 'as it was (water\'s activity in it)' : 'corrected'}`);
    row(['start of the passes', 'check', 'states', 'equal', 'same passes', 'largest difference', 'where'], widths);
    const kinds = [];
    [() => check1(), () => { check2(undefined, false); check2(undefined, true); }, () => check3(), () => check4(), () => check5(count)].forEach((check, i) => {
      const seen = {};
      const sides = ['the reference\'s', 'the solver\'s'].map((title) => ({ title, equal: 0, same: 0, worst: 0, where: '' }));
      let states = 0;
      mode = { oldCarbamate };
      const listen = (own, T, bases, C, S, options) => {
        const theirs = hardWired(T, bases, C, S, options);
        listener = undefined;
        const shared = speciate(T, bases, C, S, { ...options, start: { CO2: 0, H2S: 0 } });
        listener = listen;
        states++;
        seen[own.kinds] = (seen[own.kinds] ?? 0) + 1;
        [shared, own].forEach((ours, k) => {
          const d = apart(ours, theirs);
          const side = sides[k];
          if (d.worst === 0) side.equal++;
          if (ours.passes === theirs.passes) side.same++;
          if (!(d.worst <= side.worst)) Object.assign(side, d);
        });
      };
      listener = listen;
      muted(check);
      listener = undefined;
      mode = {};
      for (const side of sides) row([side.title, String(i + 1), String(states), String(side.equal), String(side.same), side.worst.toExponential(2), side.where], widths);
      kinds.push(`check ${i + 1}: ${Object.entries(seen).map(([kind, times]) => `${kind} ${times}`).join(', ')}`);
    });
    if (!oldCarbamate) console.log(`structures chosen (states):\n  ${kinds.join('\n  ')}`);
  }
}

/** How far the corrected ammonia carbamate moves checks 3 and 4: corrected over old. */
function proofCarbamate() {
  row(['state', 'water act.', 'pCO2', 'pH2S', 'pNH3', 'NH2COO-', 'NH4+'], [46, 11, 11, 11, 11, 11, 11]);
  const line = (title, celsius, bases, C, S, options = {}) => {
    const [x, y] = [false, true].map((oldCarbamate) => speciate(celsius + 273.15, bases, C, S, { ...options, oldCarbamate }));
    const over = (a, b) => (b === 0 ? '-' : (a / b).toFixed(5));
    row([title, x.water.toFixed(4), over(x.carbonDioxidePa, y.carbonDioxidePa), over(x.sulfidePa, y.sulfidePa), over(x.ammoniaPa, y.ammoniaPa),
      over(x.bases.NH3.carbamate, y.bases.NH3.carbamate), over(x.bases.NH3.protonated, y.bases.NH3.protonated)], [46, 11, 11, 11, 11, 11, 11]);
  };
  for (const [table, celsius, N, S, C] of sour.POINTS) line(`3a ${table}, ${celsius} C, NH3 ${N}, H2S ${S}, CO2 ${C}`, celsius, { NH3: N }, C, S);
  line('3b, c: no carbon dioxide, 110 C, NH3 0.3, H2S 0.2', 110, { NH3: 0.3 }, 0, 0.2);
  for (const celsius of [95, 125]) for (const anion of [0, 0.1]) line(`3d ${celsius} C, anion ${anion}`, celsius, { NH3: 0.3 }, 0.05, 0.2, { anion });
  const M = dm.molality('MDEA', 0.45);
  for (const celsius of [40, 120]) for (const aS of [0.05, 0.15, 0.3]) for (const N of [0.05, 0.5]) line(`4a ${celsius} C, H2S loading ${aS}, NH3 ${N}`, celsius, { MDEA: M, NH3: N }, 0.1 * M, aS * M);
  for (const celsius of [40, 120]) line(`4c ${celsius} C`, celsius, { MEA: 2, DEA: 2, NH3: 1 }, 1, 0.5, { anion: 0.05 });
}

/** The general solve in place of the star and the pair, over check 5's states. */
function proofGeneral(count) {
  let [states, failures, stopped, newton, halvings, inner, outer] = [0, 0, 0, 0, 0, 0, 0];
  const worst = {};
  const residuals = {};
  let slower = 0;
  for (const { index, celsius, bases, C, S, anion, cation } of randomStates(count, 20261226)) {
    const x = speciate(celsius + 273.15, bases, C, S, { anion, cation });
    if (!/pair|star/.test(x.kinds)) continue;
    const y = speciate(celsius + 273.15, bases, C, S, { anion, cation, general: true });
    const d = apart(x, y);
    states++;
    if (!y.converged || !Number.isFinite(d.worst)) failures++;
    if (x.passes !== y.passes) slower++;
    stopped += y.stats.stopped;
    newton = Math.max(newton, y.stats.newton);
    halvings += y.stats.halvings;
    inner += y.stats.inner;
    outer += y.stats.charge;
    if (!(d.worst <= (worst[x.kinds]?.worst ?? -1))) worst[x.kinds] = { ...d, index };
    for (const [name, v] of Object.entries(y.residual)) if (!(v <= (residuals[name] ?? -1))) residuals[name] = v;
  }
  console.log(`the general solve forced on ${states} of ${count} states (those with a pair or a star), against the star's algebra`);
  console.log(`failures ${failures}; inner solves stopped at a cap ${stopped}; states with another number of passes ${slower}`);
  console.log(`Newton steps of one inner solve at most ${newton}; halvings ${halvings}; ${fmt(inner / outer, 3)} balance evaluations per value of h (all parts)`);
  for (const [kind, d] of Object.entries(worst)) console.log(`largest difference, ${kind}: ${d.worst.toExponential(2)}, ${d.where} (#${d.index})`);
  console.log('largest residuals:', Object.entries(residuals).map(([n, v]) => `${n} ${v.toExponential(1)}`).join(', '));
}

/** A set that is no star: MEA also binds hydrogen sulfide. The constant is made up. */
const MADE_UP = {
  ...RECORDS,
  constants: { ...RECORDS.constants, 'made-up.MEA.H2S': { c: Math.log(1e-7), scale: 1, source: 'made up', ...r1 } },
  species: [...RECORDS.species, { id: 'MEAHS-', masters: { MEA: 1, H2S: 1 }, p: 1, w: 0, charge: -1, size: 4.5, K: { 'made-up.MEA.H2S': 1 }, source: 'made up', ...r1 }],
};
/** A harder one: a species of two carbon dioxides, a neutral one of three masters, and a ring of couplings. */
const MADE_UP_RING = {
  ...MADE_UP,
  constants: { ...MADE_UP.constants, 'made-up.dimer': { c: Math.log(1e-13), scale: 1, source: 'made up', ...r1 }, 'made-up.three': { c: Math.log(1e3), scale: 1, source: 'made up', ...r1 }, 'made-up.salt': { c: 0, scale: 1, source: 'made up', ...r1 } },
  species: [...MADE_UP.species,
    { id: '(HCO3)2--', masters: { CO2: 2 }, p: 2, w: 2, charge: -2, size: 5, K: { 'made-up.dimer': 1 }, source: 'made up', ...r1 },
    { id: 'MEA.DEA.CO2', masters: { MEA: 1, DEA: 1, CO2: 1 }, p: 0, w: 0, charge: 0, size: 0, K: { 'made-up.three': 1 }, source: 'made up', ...r1 },
    { id: 'NH3.H2S', masters: { NH3: 1, H2S: 1 }, p: 0, w: 0, charge: 0, size: 0, K: { 'made-up.salt': 1 }, source: 'made up', ...r1 }],
};

function proofMadeUp(count) {
  for (const [title, records, watched] of [['MEA also binds hydrogen sulfide', MADE_UP, ['MEAHS-']], ['with a dimer, a species of three masters and a ring', MADE_UP_RING, ['MEAHS-', '(HCO3)2--', 'MEA.DEA.CO2', 'NH3.H2S']]]) {
    console.log(`\n${title}: ${count} random states`);
    const all = plan(records.masters, records);
    console.log(`plan of all six masters: ${all.text}`);
    const kinds = {};
    const residuals = {};
    const largest = {};
    let [failures, stopped, newton, passes, halvings] = [0, 0, 0, 0, 0];
    for (const { celsius, bases, C, S, anion, cation } of randomStates(count, 7)) {
      const s = solve(celsius + 273.15, { ...bases, CO2: C, H2S: S }, { records, strong: { anion, cation } });
      const numbers = [...Object.values(s.m), ...Object.values(s.pressures), s.pH];
      if (!s.converged || numbers.some((v) => !Number.isFinite(v)) || Object.values(s.m).some((v) => v < 0)) failures++;
      kinds[s.plan.kinds] = (kinds[s.plan.kinds] ?? 0) + 1;
      stopped += s.stats.stopped;
      newton = Math.max(newton, s.stats.newton);
      passes = Math.max(passes, s.stats.passes);
      halvings += s.stats.halvings;
      for (const [name, v] of Object.entries(s.residual)) if (!(v <= (residuals[name] ?? -1))) residuals[name] = v;
      for (const id of watched) largest[id] = Math.max(largest[id] ?? 0, s.m[id] ?? 0);
    }
    console.log(`failures ${failures}; inner solves stopped at a cap ${stopped}; most passes ${passes}; Newton steps of one inner solve at most ${newton}; halvings ${halvings}`);
    console.log('structures (states):', Object.entries(kinds).map(([k, v]) => `${k} ${v}`).join(', '));
    console.log('largest residuals:', Object.entries(residuals).map(([n, v]) => `${n} ${v.toExponential(1)}`).join(', '));
    console.log('largest molality of the made-up species, mol/kg:', Object.entries(largest).map(([n, v]) => `${n} ${fmt(v, 3)}`).join(', '));
  }
}

function proofCost(count) {
  console.log(`mean per state over ${count} random states each (0 to 150 C, bases 0 to 10 and ammonia 0 to 6 mol/kg, each gas 0 to 1.2 of the bases)`);
  const widths = [26, 34, 8, 12, 12, 14, 12, 8, 14];
  row(['system', 'plan', 'passes', 'values of h', 'inner eval.', 'inner per h', 'exp', 'log', 'exp per pass'], widths);
  const systems = [['MDEA', ['MDEA']], ['MEA', ['MEA']], ['sour water', ['NH3']], ['MDEA, NH3', ['MDEA', 'NH3']], ['MEA, DEA, NH3', ['MEA', 'DEA', 'NH3']],
    ['the same, general', ['MEA', 'DEA', 'NH3'], { general: true }], ['made-up, MEA DEA NH3', ['MEA', 'DEA', 'NH3'], { records: MADE_UP }]];
  for (const [title, names, options = {}] of systems) {
    const random = generator(1);
    const sum = { passes: 0, charge: 0, inner: 0, exp: 0, log: 0 };
    let text;
    for (let i = 0; i < count; i++) {
      const T = 273.15 + 150 * random();
      const totals = {};
      let all = 0;
      for (const b of names) all += totals[b] = random() * (b === 'NH3' ? 6 : 10);
      totals.CO2 = 1.2 * all * random();
      totals.H2S = 1.2 * all * random();
      const s = solve(T, totals, options);
      text = s.plan.text;
      for (const key of Object.keys(sum)) sum[key] += s.stats[key] / count;
    }
    // A pass that converges is not counted by `passes`: it is the last one.
    const passes = sum.passes + 1;
    row([title, text, passes.toFixed(1), sum.charge.toFixed(0), sum.inner.toFixed(0), (sum.inner / sum.charge).toFixed(2), sum.exp.toFixed(0), sum.log.toFixed(0), (sum.exp / passes).toFixed(1)], widths);
  }
}

/** A plan in words and its matrix: species by masters, with p, w and the charge. */
function printPlan(names, records = RECORDS) {
  const s = plan(names, records);
  console.log(`\nmasters: ${s.masters.join(', ') || 'none'}; parts: ${s.text}; ${s.constants.length} constants, ${s.pairs.length} interactions`);
  const widths = [10, ...s.masters.map(() => 5), 4, 4, 7, 30];
  row(['species', ...s.masters, 'p', 'w', 'charge', 'K'], widths);
  for (const x of s.species) {
    const K = x.K.map(([c, power]) => s.constants[c] + (power === 1 ? '' : `^${power}`)).join(' x ') || '1';
    row([x.id, ...s.masters.map((_, j) => String(x.terms.find(([k]) => k === j)?.[1] ?? 0)), String(x.p), String(x.w), String(x.charge), K], widths);
  }
}

function proofPlans() {
  printPlan(['MDEA', 'NH3', 'CO2', 'H2S']);
  for (const [title, totals, strong] of [['pure water', {}, {}], ['water with a strong cation 0.1', {}, { cation: 0.1 }], ['water with a strong anion 0.1', {}, { anion: 0.1 }],
    ['MDEA 1 alone', { MDEA: 1 }, {}], ['CO2 0.01 alone', { CO2: 0.01 }, {}], ['NH3 0.1 alone', { NH3: 0.1 }, {}]]) {
    const s = solve(298.15, totals, { strong });
    console.log(`\n${title}, 25 C: plan ${s.plan.text}; pH ${fmt(s.pH, 5)}, ionic strength ${fmt(s.ionic)}, passes ${s.stats.passes}, converged ${s.converged}, charge residual ${s.residual.charge.toExponential(1)}`);
    console.log(`  ${Object.entries(s.m).map(([id, v]) => `${id} ${fmt(v)}`).join('  ')}`);
  }
  // A tray may hold none of a master that its column's plan names.
  let states = 0;
  let worst = 0;
  for (const { celsius, bases, C, S, anion, cation } of randomStates(2000, 11)) for (const [general, records] of [[false, RECORDS], [true, RECORDS], [false, MADE_UP]]) {
    const totals = { ...bases, CO2: C, H2S: S };
    if (states % 4 === 0) totals.CO2 = 0;
    const own = solve(celsius + 273.15, totals, { strong: { anion, cation }, general, records });
    const wide = solve(celsius + 273.15, totals, { strong: { anion, cation }, general, records, masters: records.masters });
    states++;
    for (const [id, v] of Object.entries(wide.m)) {
      const x = own.m[id] ?? 0;
      if (x !== v) worst = Math.max(worst, Math.abs(x - v) / Math.max(x, v));
    }
  }
  console.log(`\nthe plan of all six masters with some totals at 0, against the plan of those present: ${states} states, largest relative difference ${worst.toExponential(2)}`);
}

// ---------------------------------------------------------------------------------------------------------------------

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [command, ...args] = process.argv.slice(2);
  const values = {};
  const rest = [];
  for (const arg of args) {
    const match = /^--(\w+)(?:=(.+))?$/.exec(arg);
    if (match) values[match[1]] = match[2] === undefined ? true : Number(match[2]);
    else rest.push(arg);
  }
  if (values.nocap) mode.cap = false;
  if (values.general) mode.general = true;
  if (values.hardwired || values.dmroot) mode.hardWired = true;
  if (values.dmroot) mode.dmRoot = true;
  if (values.oldcarbamate) mode.oldCarbamate = true;
  if (values.density) mode.density = values.density;
  const proofs = {
    records: () => proofRecords(Number(rest[1] ?? 20000)), carbamate: proofCarbamate, general: () => proofGeneral(Number(rest[1] ?? 20000)),
    'made-up': () => proofMadeUp(Number(rest[1] ?? 5000)), cost: () => proofCost(Number(rest[1] ?? 1000)), plans: proofPlans,
  };
  if (command === 'check1') check1();
  else if (command === 'check2') {
    check2(rest[0], false);
    check2(rest[0], true);
  } else if (command === 'check3') check3();
  else if (command === 'check4') check4();
  else if (command === 'check5') check5(Number(rest[0] ?? 20000), Number(rest[1] ?? 20261226));
  else if (command === 'proof' && proofs[rest[0]]) proofs[rest[0]]();
  else if (command === 'plan') printPlan(rest);
  else if (command === 'point' && rest.length === 1) {
    const bases = Object.fromEntries(BASES.filter((b) => values[b] > 0).map((b) => [b, values[b]]));
    console.log(JSON.stringify(speciate(Number(rest[0]) + 273.15, bases, values.CO2 ?? 0, values.H2S ?? 0, { anion: values.anion ?? 0, cation: values.cation ?? 0 }), null, 1));
  } else console.log('commands: check1 to check5 | proof records|carbamate|general|made-up|cost|plans [states] | plan <master> ... | point <C> --<master>=<mol/kg> --anion= --cation=   options: --nocap --general --hardwired --dmroot --oldcarbamate --density=');
}
