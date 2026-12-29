// The amine equilibrium law of batch 2026-12-25-amine-absorption, as a script.
//
// Law: Deshmukh and Mather's model as fitted by Weiland, Chakravarty and Mather,
// Ind. Eng. Chem. Res. 32 (1993) 1419-1430 (equations 1-17, Tables I, II, IV, VII, XIII).
// Cross-check of the water constants: Edwards, Maurer, Newman and Prausnitz,
// AIChE J. 24 (1978) 966-976 (Tables 1 and 3).
//
// Units inside: mol per kg of water, Pa, K. The paper's constants are on kmol per kg
// (checked: its amine constants are the acid constants of Bates and Pinching and of
// Bower and others less ln 1000); they are converted once, in `constant`.
//
// Use:
//   node dm-law.mjs constants                 the constants at 25 and 100 C against Edwards
//   node dm-law.mjs curve MEA 0.30 40         pressures over loading, single gases
//   node dm-law.mjs point MEA 0.30 40 0.4 0.1 one state: CO2 loading 0.4, H2S loading 0.1
//   node dm-law.mjs check <file.csv>          measured points against the law
//   node dm-law.mjs heat MDEA 0.50            heats of absorption by Gibbs-Helmholtz

import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

const LN1000 = Math.log(1000);

// ln K = a/T + b ln T + c + d T + e T^2, as decoded from Table I. `shift` is the power of
// 1000 that takes the kmol basis to mol.
// The scan prints the hydrogen sulfide row's ln T coefficient in the d column and drops the
// minus sign of `a` on the two carbonic rows; both are fixed by the Edwards cross-check.
// The Henry rows' d is printed times 1000.
export const TABLE_I = {
  acid: {
    MEA: { a: -6166.11565, b: 0, c: -7.7986250, d: -0.0009848156, e: 0, shift: 1 },
    DEA: { a: -4214.07610, b: 0, c: -16.1876337, d: 0.0099612100, e: 0, shift: 1 },
    MDEA: { a: 0, b: 0, c: -39.16697, d: 0.04236757, e: 0, shift: 1 },
  },
  carbamate: {
    MEA: { a: 9124.36, b: 0, c: -34.2088, d: 0.1314939, e: -1.99991e-4, shift: -1 },
    DEA: { a: 6801.72909, b: 0, c: -8.5022397, d: 0, e: 0, shift: -1 },
  },
  sulfide: { a: -13919.6, b: -37.744, c: 238.709, d: 0, e: 0, shift: 1 },
  carbonic: { a: -17262.0, b: -67.3414, c: 406.8207, d: 0.04431786, e: 0, shift: 1 },
  bicarbonate: { a: -6433.628, b: -2.245836, c: 16.961285, d: -0.04458435, e: 0, shift: 1 },
  henryCarbonDioxide: { a: -4379.847741, b: 0, c: 43.643503, d: -0.0238734888, e: 0, shift: -1 },
  henrySulfide: { a: -4778.603386, b: 0, c: 45.353452, d: -0.028978205, e: 0, shift: -1 },
};

// Edwards 1978, Table 1 (mol/kg) and Table 3 (kg atm/mol): ln K = A1/T + A2 ln T + A3 T + A4.
export const EDWARDS = {
  water: [-13445.9, -22.4773, 0, 140.932],
  carbonic: [-12092.1, -36.7816, 0, 235.482],
  bicarbonate: [-12431.7, -35.4819, 0, 220.067],
  sulfide: [-12995.4, -33.5471, 0, 218.599],
  ammonia: [-3335.7, 1.4971, -0.0370566, 2.76],
  henryCarbonDioxide: [-6789.04, -11.4519, -0.010454, 94.4914],
  henrySulfide: [-13236.8, -55.0551, 0.0595651, 342.595],
  henryAmmonia: [-157.552, 28.1001, -0.049227, -149.006],
};
const ATM = 101325;

export function constant(row, T) {
  return Math.exp(row.a / T + row.b * Math.log(T) + row.c + row.d * T + row.e * T * T + row.shift * LN1000);
}

export function edwards(row, T) {
  return Math.exp(row[0] / T + row[1] * Math.log(T) + row[2] * T + row[3]);
}

// Interaction parameters, kg/kmol as printed (Tables IV, VII, XIII); used times 1e-3 kg/mol.
export const BETA = {
  MEA: {
    'AmH,HS': 26.6175, 'AmH,HCO3': 7.9786, 'AmH,CO3': 0.2238, 'AmH,AmCOO': -5.7057,
    'Am,HS': -18.4323, 'Am,HCO3': -0.9027, 'Am,AmCOO': -1.7020, 'Am,Am': 13.7760,
  },
  DEA: {
    'AmH,HS': 27.1859, 'AmH,HCO3': 7.0973, 'AmH,CO3': 0.4542, 'AmH,AmCOO': 2.7478,
    'Am,HS': -21.2732, 'Am,HCO3': 0.6493, 'Am,AmCOO': -1.6789, 'Am,Am': 4.3115,
  },
  MDEA: {
    'AmH,H2S': -26.1265, 'AmH,HS': -58.6444, 'AmH,CO2': 67.8732, 'AmH,HCO3': -98.1594,
    'Am,HS': -76.6213, 'Am,HCO3': -1.4492, 'Am,CO3': 185.5448, 'Am,Am': -82.8487,
  },
};

// Ion sizes in angstrom (Table II). The table prints no size for a protonated amine; the
// carbamate's is taken (MDEA: 6.0). `--amh=<size>` overrides it for the sensitivity run.
export const SIZE = { H: 9.0, OH: 3.0, HS: 3.0, HCO3: 4.0, CO3: 5.0 };
export const CARBAMATE_SIZE = { MEA: 4.5, DEA: 6.0, MDEA: 6.0 };
const CHARGE = { Am: 0, AmH: 1, AmCOO: -1, CO2: 0, HCO3: -1, CO3: -2, H2S: 0, HS: -1, H: 1, OH: -1 };
const SPECIES = Object.keys(CHARGE);
const MOLAR_MASS = { MEA: 0.06108, DEA: 0.10514, MDEA: 0.11916 };
export const WATER = 0.0180153;

// Water's density (g/cm3, Thiesen's form) and dielectric constant (Akerlof and Oshry 1950,
// the source Edwards names), stand-ins for the engine's water module.
function waterDensity(T) {
  const t = T - 273.15;
  return 1 - ((t - 3.9863) ** 2 * (t + 288.9414)) / (508929.2 * (t + 68.12963));
}
function dielectric(T) {
  return 5321 / T + 233.76 - 0.9297 * T + 0.1417e-2 * T * T - 0.8292e-6 * T * T * T;
}
export function debyeHueckel(T, density = waterDensity(T)) {
  const eT = dielectric(T) * T;
  const root = Math.sqrt(density);
  return { A: (1.8248e6 * root) / eT ** 1.5, B: (50.29 * root) / Math.sqrt(eT) };
}

function beta(amine, i, j, options) {
  const table = BETA[amine];
  const replaced = options.beta?.[`${i},${j}`] ?? options.beta?.[`${j},${i}`];
  const value = replaced ?? table[`${i},${j}`] ?? table[`${j},${i}`];
  return value === undefined ? 0 : value * 1e-3;
}

function activity(amine, T, m, options) {
  const { A, B } = debyeHueckel(T);
  let ionic = 0;
  for (const s of SPECIES) ionic += 0.5 * m[s] * CHARGE[s] ** 2;
  ionic += 0.5 * (options.strong ?? 0);
  const root = Math.sqrt(ionic);
  const sizeOf = (s) => {
    if (s === 'AmH') return options.amh ?? CARBAMATE_SIZE[amine];
    if (s === 'AmCOO') return CARBAMATE_SIZE[amine];
    return SIZE[s];
  };
  const gamma = {};
  for (const s of SPECIES) {
    let ln = 0;
    if (CHARGE[s] !== 0) ln -= (2.303 * A * CHARGE[s] ** 2 * root) / (1 + B * sizeOf(s) * root);
    if (!options.ideal) for (const j of SPECIES) ln += 2 * beta(amine, s, j, options) * m[j];
    gamma[s] = Math.exp(ln);
  }
  let solutes = 0;
  for (const s of SPECIES) solutes += m[s];
  return { gamma, water: (1 / WATER) / (1 / WATER + solutes), ionic };
}

// One state: amine total A, carbon dioxide total C, hydrogen sulfide total S, mol/kg water.
export function speciate(amine, T, A, C, S, options = {}) {
  const Ka = constant(TABLE_I.acid[amine], T);
  const K1 = constant(TABLE_I.carbonic, T);
  const K2 = constant(TABLE_I.bicarbonate, T);
  const KS = constant(TABLE_I.sulfide, T);
  const Kw = edwards(EDWARDS.water, T);
  const Kc = TABLE_I.carbamate[amine] ? constant(TABLE_I.carbamate[amine], T) * Math.exp(options.lnKc ?? 0) : 0;
  const HC = constant(TABLE_I.henryCarbonDioxide, T);
  const HS = constant(TABLE_I.henrySulfide, T);

  let m = Object.fromEntries(SPECIES.map((s) => [s, 0]));
  m.Am = A;
  let act = { gamma: Object.fromEntries(SPECIES.map((s) => [s, 1])), water: 1, ionic: 0 };
  let passes = 0;
  for (; passes < 200; passes++) {
    const g = act.gamma;
    const ka = (Ka * g.AmH) / (g.Am * g.H);
    const k1 = (K1 * act.water * g.CO2) / (g.H * g.HCO3);
    const k2 = (K2 * g.HCO3) / (g.H * g.CO3);
    const ks = (KS * g.H2S) / (g.H * g.HS);
    const kw = (Kw * act.water) / (g.H * g.OH);
    const kc = (Kc * g.Am * g.Am * g.CO2) / (g.AmH * g.AmCOO);
    const at = (h) => {
      const a1 = 1 + h / ka;
      const c1 = 1 + k1 / h + (k1 * k2) / (h * h);
      const q = (kc * ka) / h;
      let free;
      if (q === 0 || C === 0) free = A / a1;
      else {
        const b = a1 * c1 + q * (C - A);
        free = (-b + Math.sqrt(b * b + 4 * a1 * q * A * c1)) / (2 * a1 * q);
      }
      const co2 = C / (c1 + q * free);
      const h2s = S / (1 + ks / h);
      const s = {
        Am: free, AmH: (free * h) / ka, AmCOO: q * free * co2, CO2: co2, HCO3: (co2 * k1) / h,
        CO3: (co2 * k1 * k2) / (h * h), H2S: h2s, HS: (h2s * ks) / h, H: h, OH: kw / h,
      };
      const charge = s.AmH + s.H - s.HCO3 - 2 * s.CO3 - s.AmCOO - s.HS - s.OH - (options.strong ?? 0);
      return { s, charge };
    };
    let low = -15 * Math.LN10;
    let high = 2 * Math.LN10;
    for (let i = 0; i < 80; i++) {
      const mid = 0.5 * (low + high);
      if (at(Math.exp(mid)).charge > 0) high = mid;
      else low = mid;
    }
    const next = at(Math.exp(0.5 * (low + high))).s;
    let moved = 0;
    for (const s of SPECIES) {
      moved = Math.max(moved, Math.abs(next[s] - m[s]) / (Math.abs(next[s]) + 1e-12));
      m[s] = 0.5 * (m[s] + next[s]);
    }
    act = activity(amine, T, m, options);
    if (moved < 1e-10) break;
  }
  return {
    m, gamma: act.gamma, water: act.water, ionic: act.ionic, passes,
    pH: -Math.log10(act.gamma.H * m.H),
    carbonDioxidePa: act.gamma.CO2 * m.CO2 * HC,
    sulfidePa: act.gamma.H2S * m.H2S * HS,
  };
}

export function molality(amine, massFraction) {
  return massFraction / (1 - massFraction) / MOLAR_MASS[amine];
}

function parseOptions(args) {
  const options = {};
  const rest = [];
  for (const arg of args) {
    if (arg === '--ideal') options.ideal = true;
    else if (arg === '--summary') options.summary = true;
    else if (arg.startsWith('--amh=')) options.amh = Number(arg.slice(6));
    else if (arg.startsWith('--strong=')) options.strong = Number(arg.slice(9));
    else rest.push(arg);
  }
  return { options, rest };
}

function fmt(x, digits = 4) {
  return Number.isFinite(x) ? x.toPrecision(digits) : String(x);
}

function constants() {
  console.log('constant                 25 C        Edwards      ratio    100 C       Edwards      ratio');
  const rows = [
    ['K carbonic, mol/kg', (T) => constant(TABLE_I.carbonic, T), (T) => edwards(EDWARDS.carbonic, T)],
    ['K bicarbonate, mol/kg', (T) => constant(TABLE_I.bicarbonate, T), (T) => edwards(EDWARDS.bicarbonate, T)],
    ['K sulfide, mol/kg', (T) => constant(TABLE_I.sulfide, T), (T) => edwards(EDWARDS.sulfide, T)],
    ['H CO2, Pa kg/mol', (T) => constant(TABLE_I.henryCarbonDioxide, T), (T) => edwards(EDWARDS.henryCarbonDioxide, T) * ATM],
    ['H H2S, Pa kg/mol', (T) => constant(TABLE_I.henrySulfide, T), (T) => edwards(EDWARDS.henrySulfide, T) * ATM],
  ];
  for (const [name, ours, theirs] of rows) {
    const cells = [298.15, 373.15].map((T) => `${fmt(ours(T)).padEnd(11)} ${fmt(theirs(T)).padEnd(12)} ${fmt(ours(T) / theirs(T), 3).padEnd(8)}`);
    console.log(`${name.padEnd(24)} ${cells.join(' ')}`);
  }
  for (const amine of ['MEA', 'DEA', 'MDEA']) {
    const pKa = (T) => -Math.log10(constant(TABLE_I.acid[amine], T));
    console.log(`pKa ${amine.padEnd(20)} ${fmt(pKa(298.15))}   at 100 C ${fmt(pKa(373.15))}`);
  }
  for (const amine of ['MEA', 'DEA']) {
    const reversion = (T) => constant(TABLE_I.carbonic, T) / (constant(TABLE_I.acid[amine], T) * constant(TABLE_I.carbamate[amine], T));
    console.log(`carbamate ${amine}: formation ${fmt(constant(TABLE_I.carbamate[amine], 298.15))} kg/mol; reversion to bicarbonate ${fmt(reversion(298.15))} mol/kg at 25 C, ${fmt(reversion(373.15))} at 100 C`);
  }
  console.log(`Kw Edwards 25 C ${fmt(edwards(EDWARDS.water, 298.15))}, 100 C ${fmt(edwards(EDWARDS.water, 373.15))}`);
  const dh = debyeHueckel(298.15);
  const hot = debyeHueckel(393.15);
  console.log(`Debye-Hueckel A, B at 25 C ${fmt(dh.A)} ${fmt(dh.B)}; at 120 C ${fmt(hot.A)} ${fmt(hot.B)}`);
}

function curve(amine, w, celsius, options) {
  const T = celsius + 273.15;
  const A = molality(amine, w);
  console.log(`${amine} ${w * 100} wt%, ${celsius} C, ${fmt(A)} mol/kg water`);
  console.log('loading   p CO2, Pa    pH     carbamate share   p H2S, Pa    pH');
  for (const loading of [0.001, 0.003, 0.01, 0.03, 0.05, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 1.0]) {
    const c = speciate(amine, T, A, loading * A, 0, options);
    const s = speciate(amine, T, A, 0, loading * A, options);
    console.log(`${String(loading).padEnd(9)} ${fmt(c.carbonDioxidePa).padEnd(12)} ${fmt(c.pH, 3).padEnd(6)} ${fmt(c.m.AmCOO / (loading * A), 3).padEnd(17)} ${fmt(s.sulfidePa).padEnd(12)} ${fmt(s.pH, 3)}`);
  }
}

function heat(amine, w, options) {
  const A = molality(amine, w);
  const R = 8.314462618;
  console.log(`${amine} ${w * 100} wt%: heat of absorption, kJ/mol (negative: heat released), from d ln p / d(1/T) at constant loading`);
  console.log('loading   CO2 40 C   CO2 80 C   CO2 120 C   H2S 40 C   H2S 80 C   H2S 120 C');
  for (const loading of [0.01, 0.1, 0.2, 0.3, 0.4, 0.5, 0.7]) {
    const cells = [];
    for (const gas of ['CO2', 'H2S']) {
      for (const celsius of [40, 80, 120]) {
        const T = celsius + 273.15;
        const p = (t) => {
          const state = gas === 'CO2' ? speciate(amine, t, A, loading * A, 0, options) : speciate(amine, t, A, 0, loading * A, options);
          return gas === 'CO2' ? state.carbonDioxidePa : state.sulfidePa;
        };
        const slope = (Math.log(p(T + 0.5)) - Math.log(p(T - 0.5))) / (1 / (T + 0.5) - 1 / (T - 0.5));
        cells.push(fmt((R * slope) / 1000, 3).padEnd(10));
      }
    }
    console.log(`${String(loading).padEnd(9)} ${cells.join(' ')}`);
  }
}

// CSV columns: source_key,amine,basis,concentration,T_C,loading_CO2,loading_H2S,gas,pressure_Pa,use
// basis: wt (mass fraction of the unloaded solution) or molal (mol per kg of water). use: yes or weak (a weak row is
// printed and stays out of the summaries). The file comes from measured-loadings.mjs.
export function check(path, options) {
  const lines = readFileSync(path, 'utf8').split(/\r?\n/).filter((l) => l && !l.startsWith('#') && !l.startsWith('source_key'));
  const byPair = new Map();
  const bySeries = new Map();
  const add = (map, key, value) => {
    if (!map.has(key)) map.set(key, []);
    map.get(key).push(value);
  };
  if (!options.summary) console.log('source              amine  conc    T C    aCO2     aH2S     gas  measured Pa  law Pa       measured/law');
  for (const line of lines) {
    const [key, amine, basis, conc, celsius, aC, aS, gas, pressure, use] = line.split(',').map((x) => x.trim());
    if (options.only && amine !== options.only) continue;
    const A = basis === 'molal' ? Number(conc) : molality(amine, Number(conc));
    const state = speciate(amine, Number(celsius) + 273.15, A, Number(aC) * A, Number(aS) * A, options);
    const law = gas === 'CO2' ? state.carbonDioxidePa : state.sulfidePa;
    const ratio = Number(pressure) / law;
    const weak = use === 'weak';
    if (!options.summary) console.log(`${key.padEnd(19)} ${amine.padEnd(6)} ${conc.padEnd(7)} ${celsius.padEnd(6)} ${aC.padEnd(8)} ${aS.padEnd(8)} ${gas.padEnd(4)} ${fmt(Number(pressure)).padEnd(12)} ${fmt(law).padEnd(12)} ${fmt(ratio, 3)}${weak ? '  weak' : ''}`);
    if (weak) continue;
    const mixed = Number(aC) > 0.02 && Number(aS) > 0.02 ? ' mixed' : '';
    add(byPair, `${amine} ${gas}${mixed}`, Math.log(ratio));
    add(bySeries, `${amine} ${gas} ${key.split('/')[0]} ${basis === 'wt' ? (Number(conc) * 100).toFixed(0) + ' wt%' : Number(conc).toFixed(1) + ' m'} ${Number(celsius).toFixed(0)} C${mixed}`, Math.log(ratio));
  }
  const table = (title, map) => {
    console.log(`\n${title.padEnd(44)} points  mean of measured/law  scatter factor  lowest  highest`);
    for (const [group, logs] of [...map].sort((a, b) => a[0].localeCompare(b[0]))) {
      const mean = logs.reduce((a, b) => a + b, 0) / logs.length;
      const sd = Math.sqrt(logs.reduce((a, b) => a + (b - mean) ** 2, 0) / Math.max(1, logs.length - 1));
      console.log(`${group.padEnd(44)} ${String(logs.length).padEnd(7)} ${fmt(Math.exp(mean), 3).padEnd(21)} ${fmt(Math.exp(sd), 3).padEnd(15)} ${fmt(Math.exp(Math.min(...logs)), 3).padEnd(7)} ${fmt(Math.exp(Math.max(...logs)), 3)}`);
    }
  };
  table('amine and gas (geometric)', byPair);
  table('series', bySeries);
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const { options, rest } = parseOptions(process.argv.slice(2));
  const [command, ...args] = rest;
  if (command === 'constants') constants();
  else if (command === 'curve') curve(args[0], Number(args[1]), Number(args[2]), options);
  else if (command === 'point') {
    const A = molality(args[0], Number(args[1]));
    const state = speciate(args[0], Number(args[2]) + 273.15, A, Number(args[3]) * A, Number(args[4] ?? 0) * A, options);
    console.log(JSON.stringify(state, null, 1));
  } else if (command === 'heat') heat(args[0], Number(args[1]), options);
  else if (command === 'check') check(args[0], options);
  else if (command !== undefined) console.log('commands: constants | curve <amine> <mass fraction> <C> | point ... | heat <amine> <mass fraction> | check <csv>   options: --ideal --amh=<angstrom> --strong=<mol of strong anion per kg water> --summary');
}
