// Check M4 of the amine absorption plan: the sour water law (ammonia with hydrogen sulfide and carbon dioxide in
// water) on the measured points Edwards, Maurer, Newman and Prausnitz print (AIChE J. 24 (1978) 966, Tables 7 and 8).
//
// Constants: Edwards' Tables 1 and 3 and equation 20 (the carbamate). Activity: three forms, to see what the game's
// law needs: `ideal`, `dh` (extended Debye-Hueckel, ion size 4 angstrom, the amine law's form), `bromley` (the game's
// present `Speciation`: Bromley with A = 0.511 and B = 0 for the ions, molecules ideal).
//
// Use:
//   node sour-water-law.mjs                             the measured points and a refinery's strength, three forms
//   node sour-water-law.mjs point <C> <N> <S> <CO2>     one state with full digits: totals in mol/kg water
//   node sour-water-law.mjs constants <C>               the constants with full digits (Henry in Pa kg/mol)
// Options of `point`: --form=ideal|dh|bromley (bromley), --anion=<x> --cation=<x> a strong acid's anion and a strong
// base's cation, mol of charge per kg of water, in the charge balance and the ionic strength alone. Its pH is on the
// hydrogen ion's activity.

export const ATM = 101325;
export const K = {
  water: [-13445.9, -22.4773, 0, 140.932],
  carbonic: [-12092.1, -36.7816, 0, 235.482],
  bicarbonate: [-12431.7, -35.4819, 0, 220.067],
  sulfide: [-12995.4, -33.5471, 0, 218.599],
  ammonia: [-3335.7, 1.4971, -0.0370566, 2.76],
};
export const H = {
  ammonia: [-157.552, 28.1001, -0.049227, -149.006],
  carbonDioxide: [-6789.04, -11.4519, -0.010454, 94.4914],
  sulfide: [-13236.8, -55.0551, 0.0595651, 342.595],
};
export const of = (row, T) => Math.exp(row[0] / T + row[1] * Math.log(T) + row[2] * T + row[3]);
export const carbamate = (T) => Math.exp(-8.6 + 2900 / T);
// Water's saturation pressure, Pa (Antoine, 1 to 100 C), a stand-in for the engine's water module.
export const saturation = (T) => 133.322 * 10 ** (8.07131 - 1730.63 / (233.426 + (T - 273.15)));

function gammaIon(form, charge, ionic) {
  const root = Math.sqrt(ionic);
  if (form === 'ideal') return 1;
  if (form === 'dh') return Math.exp((-2.303 * 0.52 * charge * charge * root) / (1 + 0.33 * 4.0 * root));
  // Bromley's form at B = 0 (`SourWaterLaw`), times z^2 in the logarithm:
  // log10 gamma = z^2 (-A sqrt(I) / (1 + sqrt(I)) + 0.06 I / (1 + 1.5 I)^2).
  return 10 ** (charge * charge * ((-0.511 * root) / (1 + root) + (0.06 * ionic) / (1 + 1.5 * ionic) ** 2));
}

export function speciate(T, N, S, C, form, anion = 0, cation = 0) {
  const Kw = of(K.water, T);
  const Kb = of(K.ammonia, T);
  const K1 = of(K.carbonic, T);
  const K2 = of(K.bicarbonate, T);
  const KS = of(K.sulfide, T);
  const Kc = carbamate(T);
  let ionic = 0;
  let state;
  for (let pass = 0; pass < 60; pass++) {
    const g1 = gammaIon(form, 1, ionic);
    const g2 = gammaIon(form, 2, ionic);
    // Concentration constants: ions of charge 1 carry g1, the carbonate g2.
    const ka = Kw / Kb; // NH4+ = NH3 + H+, a ratio of two ions of charge 1: no activity term
    const k1 = K1 / (g1 * g1);
    const k2 = K2 / g2; // HCO3- = H+ + CO3--: g1 / (g1 g2)
    const ks = KS / (g1 * g1);
    const kw = Kw / (g1 * g1);
    const kc = Kc; // NH3 + HCO3- = NH2COO- + H2O: ion for ion
    const at = (h) => {
      const a1 = 1 + h / ka;
      const c1 = 1 + k1 / h + (k1 * k2) / (h * h);
      const q = (kc * k1) / h; // carbamate = q NH3 CO2
      let free;
      if (C === 0) free = N / a1;
      else {
        const b = a1 * c1 + q * (C - N);
        free = (-b + Math.sqrt(b * b + 4 * a1 * q * N * c1)) / (2 * a1 * q);
      }
      const co2 = C / (c1 + q * free);
      const h2s = S / (1 + ks / h);
      const s = {
        NH3: free, NH4: (free * h) / ka, carbamate: q * free * co2, CO2: co2, HCO3: (co2 * k1) / h,
        CO3: (co2 * k1 * k2) / (h * h), H2S: h2s, HS: (h2s * ks) / h, H: h, OH: kw / h,
      };
      return { s, charge: s.NH4 + s.H - s.HCO3 - 2 * s.CO3 - s.carbamate - s.HS - s.OH + cation - anion };
    };
    let low = -15 * Math.LN10;
    let high = Math.log(1 + anion);
    for (let i = 0; i < 80; i++) {
      const mid = 0.5 * (low + high);
      if (at(Math.exp(mid)).charge > 0) high = mid;
      else low = mid;
    }
    state = at(Math.exp(0.5 * (low + high))).s;
    const next = 0.5 * (state.NH4 + state.H + state.HCO3 + 4 * state.CO3 + state.carbamate + state.HS + state.OH + anion + cation);
    if (Math.abs(next - ionic) < 1e-12) break;
    ionic = 0.5 * (ionic + next);
  }
  const solutes = Object.values(state).reduce((a, b) => a + b, 0);
  const water = 55.508 / (55.508 + solutes);
  const p = {
    NH3: state.NH3 * of(H.ammonia, T) * ATM,
    H2S: state.H2S * of(H.sulfide, T) * ATM,
    CO2: state.CO2 * of(H.carbonDioxide, T) * ATM,
    H2O: water * saturation(T),
  };
  const pH = -Math.log10(gammaIon(form, 1, ionic) * state.H);
  return { state, ionic, water, pH, p, total: p.NH3 + p.H2S + p.CO2 + p.H2O };
}

// T C, total NH3, total H2S, total CO2 (mol/kg water), measured: pressure atm, y NH3, y acid gas;
// Edwards' own prediction I: molecular NH3, molecular acid gas, pressure atm.
export const POINTS = [
  ['Table 8', 80, 5.11, 1.14, 0, 1.30, 0.58, 0.095, 3.97, 0.0028, 1.08],
  ['Table 8', 80, 5.56, 5.30, 0, 16.50, 0.0058, 0.970, 0.48, 0.22, 12.91],
  ['Table 8', 80, 9.24, 7.93, 0, 13.20, 0.021, 0.950, 1.45, 0.14, 12.64],
  ['Table 7', 100, 2.90, 0, 1.45, 3.15, 0.066, 0.506, 1.245, 0.014, 2.51],
  ['Table 7', 100, 3.71, 0, 1.14, 2.08, 0.274, 0.202, 2.279, 0.0056, 1.98],
  ['Table 7', 100, 4.30, 0, 0.907, 2.00, 0.355, 0.095, 3.087, 0.0030, 1.97],
];

function report() {
  const f = (x, d = 3) => x.toPrecision(d).padEnd(9);
  for (const form of ['ideal', 'dh', 'bromley']) {
    console.log(`\nactivity: ${form}`);
    console.log('table    T C  NH3    acid   | measured: P atm   pNH3 atm  pAcid atm | law: P atm   pNH3      pAcid     | law/measured: P     pNH3   pAcid | molecular NH3, acid: law (Edwards)');
    for (const [table, celsius, N, S, C, P, yN, yA, mN, mA] of POINTS) {
      const r = speciate(celsius + 273.15, N, S, C, form);
      const acid = S > 0 ? r.p.H2S : r.p.CO2;
      const molecular = S > 0 ? r.state.H2S : r.state.CO2;
      console.log(`${table}  ${celsius}   ${f(N)}${f(S + C)}| ${f(P)}${f(P * yN)}${f(P * yA)}| ${f(r.total / ATM)}${f(r.p.NH3 / ATM)}${f(acid / ATM)}| ${f(r.total / ATM / P)}${f(r.p.NH3 / ATM / (P * yN))}${f(acid / ATM / (P * yA))}| ${f(r.state.NH3)}(${mN})  ${f(molecular)}(${mA})`);
    }
  }

  // A refinery's sour water is far weaker: what the three forms give there.
  console.log('\nrefinery strength, 40 C and 110 C: NH3 and H2S each at the molality given');
  console.log('mol/kg   T C   pH2S Pa: ideal    dh       bromley  | ionic share of the H2S (dh)');
  for (const m of [0.05, 0.3, 1.0]) {
    for (const celsius of [40, 110]) {
      const r = ['ideal', 'dh', 'bromley'].map((form) => speciate(celsius + 273.15, m, m, 0, form));
      console.log(`${f(m)}${String(celsius).padEnd(6)}${f(r[0].p.H2S)}${f(r[1].p.H2S)}${f(r[2].p.H2S)}| ${f(r[1].state.HS / m)}`);
    }
  }
}

function constants(celsius) {
  const T = celsius + 273.15;
  for (const [name, row] of Object.entries(K)) console.log(`K ${name} ${of(row, T)}`);
  console.log(`K carbamate ${carbamate(T)}`);
  for (const [name, row] of Object.entries(H)) console.log(`H ${name} ${of(row, T) * ATM}`);
}

const options = {};
const rest = [];
for (const arg of process.argv.slice(2)) {
  const match = /^--(form|anion|cation)=(.+)$/.exec(arg);
  if (match) options[match[1]] = match[1] === 'form' ? match[2] : Number(match[2]);
  else rest.push(arg);
}
if (rest.length === 0) report();
else if (rest[0] === 'point' && rest.length === 5) {
  const [celsius, N, S, C] = rest.slice(1).map(Number);
  console.log(JSON.stringify(speciate(celsius + 273.15, N, S, C, options.form ?? 'bromley', options.anion, options.cation), null, 1));
} else if (rest[0] === 'constants' && rest.length === 2) constants(Number(rest[1]));
else console.log('commands: (none) | point <C> <N> <S> <CO2> [--form= --anion= --cation=] | constants <C>');
