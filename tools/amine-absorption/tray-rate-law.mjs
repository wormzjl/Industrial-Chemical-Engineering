// The rate law of an amine absorber's sieve tray, batch 2026-12-25-amine-absorption, plan decision D6: a Murphree
// vapour efficiency for hydrogen sulfide and one for carbon dioxide from one tray's state. The reference of
// `science/masstransfer/TrayRateLaw`. Sources as read: `TRAY_MASS_TRANSFER_DATA.md`, `VERSTEEG_KINETICS_DATA.md`,
// `WEILAND_PROPERTIES_DATA.md` in the batch folder.
//
// Use:
//   node tray-rate-law.mjs worked                 D6's worked numbers: the note's assumptions, then D6's properties
//   node tray-rate-law.mjs point --amine=MDEA ... one tray with full digits; the inputs are the keys of `BASE`, SI
// The note's assumptions differ from D6 in three properties, which `point` takes as overrides:
//   --surfaceTension=<N/m>  --henryHydrogenSulfide=<Pa m3/mol>  --viscosityRatio=<solution over water>

const R = 8.314462618;
// k2 = rate exp(-activation / T), m3/(mol s); nu: moles of amine per mole of CO2; D = exp(d0 + d1/T + d2 C) (Snijder 1993);
// viscosity: a to g of Weiland 1998, equation 5; M: kg/mol (the equilibrium law's).
const AMINES = {
  MEA: { rate: 4.4e8, activation: 5400, nu: 2, d: [-13.275, -2198.3, -7.8142e-5], M: 0.06108, viscosity: [0, 0, 21.186, 2373, 0.01015, 0.0093, -2.2589] },
  DEA: { zwitterion: [3.24, 0.71e-3, 1.7e-6], activation: 5400, nu: 2, d: [-13.268, -2287.7, -19.699e-5], M: 0.10514, viscosity: [-0.0724, -3.4363, 54.319, 3628, -0.0015, 0, 0.2104] },
  MDEA: { rate: 1.62e5, activation: 5134, nu: 1, d: [-13.088, -2360.7, -24.727e-5], M: 0.11916, viscosity: [-0.1944, 0.4315, 80.684, 2889.1, 0.0106, 0, -0.2141] },
};
const GASES = { carbonDioxide: { M: 0.04401, V: 26.9 }, hydrogenSulfide: { M: 0.03408, V: 27.52 } };
const WATER = 0.0180153;

// IF97 Region 1: water's density at (T, p), kg/m3, the terms with I > 0.
const I = [1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 8, 8, 21, 23, 29, 30, 31, 32];
const J = [-9, -7, -1, 0, 1, 3, -3, 0, 1, 3, 17, -4, 0, 6, -5, -2, 10, -8, -11, -6, -29, -31, -38, -39, -40, -41];
const N = [-0.00028319080123804, 0.00060706301565874, 0.018990068218419, 0.032529748770505, 0.021841717175414, 0.00005283835796993,
  -0.00047184321073267, -0.00030001780793026, 0.000047661393906987, -4.4141845330846e-6, -7.2694996297594e-16, 0.000031679644845054,
  2.8270797985312e-6, 8.5205128120103e-10, -0.0000022425281908, -6.5171222895601e-7, -1.4341729937924e-13, 4.0516996860117e-7,
  -1.2734301741641e-9, -1.7424871230634e-10, 6.8762131295531e-19, -1.4478307828521e-20, -2.6335781662795e-23, -1.1947622640071e-23,
  -1.8228094581404e-24, -9.3537087292458e-26];
function waterDensity(T, p) {
  const x = p / 16.53e6 - 7.1;
  const y = 1386 / T - 1.222;
  let sum = 0;
  for (let k = 0; k < N.length; k++) sum += N[k] * I[k] * x ** (I[k] - 1) * y ** J[k];
  return 16.53e6 / (461.526 * T * sum);
}
// IAPWS R1-76(2014), N/m.
function waterSurfaceTension(T) {
  const t = 1 - T / 647.096;
  return 0.2358 * t ** 1.256 * (1 - 0.625 * t);
}

// Hatta over its hyperbolic tangent, less 1.
function film(ha) {
  if (ha < 0.05) return ha * ha * (1 / 3 - ha * ha * (1 / 45 - (2 * ha * ha) / 945));
  return ha / Math.tanh(ha) - 1;
}

export function tray(t) {
  const { temperature: T, pressure: p } = t;
  const amine = AMINES[t.amine];
  const w = t.amineMassFraction;
  // Weiland's viscosity ratio; the loading is the acid gas of both kinds.
  const [a, b, c, d, e, f, g] = amine.viscosity;
  const W = 100 * w;
  const loading = t.carbonDioxideLoading + t.hydrogenSulfideLoading;
  const ratio = t.viscosityRatio ?? Math.exp((((a * W + b) * T + c * W + d) * (loading * (e * W + f * T + g) + 1) * W) / (T * T));
  const diffusivity = 2.35e-6 * Math.exp(-2119 / T) * ratio ** -0.8;
  // Totals per m3 of solution: the mass fraction is without the gas.
  const solvent = t.liquidDensity / (1 + (w / amine.M) * (t.carbonDioxideLoading * GASES.carbonDioxide.M + t.hydrogenSulfideLoading * GASES.hydrogenSulfide.M));
  const total = (solvent * w) / amine.M;
  const water = (solvent * (1 - w)) / WATER;
  const amineDiffusivity = Math.exp(amine.d[0] + amine.d[1] / T + amine.d[2] * total);
  const free = t.freeAmine;
  const k2 = amine.zwitterion
    ? Math.exp(-amine.activation * (1 / T - 1 / 298.15)) / (1 / amine.zwitterion[0] + 1 / (amine.zwitterion[1] * free + amine.zwitterion[2] * water))
    : amine.rate * Math.exp(-amine.activation / T);

  const us = t.gasFlow / t.bubblingArea;
  const ul = t.liquidFlow / t.bubblingArea;
  const fs = us * Math.sqrt(t.gasDensity);
  const sigma = t.surfaceTension ?? waterSurfaceTension(T);
  // X = us^2 rhoG hL FP / sigma with FP = (QL/QG) sqrt(rhoL/rhoG).
  const x = (us * ul * Math.sqrt(t.gasDensity * t.liquidDensity) * t.clearLiquid) / sigma;
  // The flow parameter over its value at the spray and froth switch, 3 Wl hL / Ab. The two fits do not meet there: between
  // half and twice the switch the logarithm of the area goes from one to the other by a smoothstep in ln r.
  const denominator = ((3 * t.weirLength * t.clearLiquid) / t.bubblingArea) * t.gasFlow * Math.sqrt(t.gasDensity);
  const switchRatio = denominator === 0 ? Infinity : (t.liquidFlow * Math.sqrt(t.liquidDensity)) / denominator;
  const u = Math.min(1, Math.max(0, 0.5 + Math.log(switchRatio) / Math.log(4)));
  const frothShare = u * u * (3 - 2 * u);
  const area = ((40 * (43 / 40) ** frothShare) / t.freeArea ** 0.3) * x ** (0.37 + 0.16 * frothShare);
  const kLa = 19700 * Math.sqrt(diffusivity) * (0.4 * fs + 0.17); // per second, on the clear liquid
  const time = t.clearLiquid === 0 ? 0 : (t.clearLiquid * t.bubblingArea) / t.liquidFlow;
  const NL = kLa * time;
  const kL = area === 0 ? Infinity : (kLa * t.clearLiquid) / area;
  const bracket = Math.max(0, 0.776 + 4.57 * t.weirHeight - 0.238 * fs + (104.8 * t.liquidFlow) / t.weirLength);

  const result = { switchRatio, frothShare, area, liquidTime: time, viscosityRatio: ratio, diffusivity, amineDiffusivity, k2, NL, kL };
  for (const [name, gas] of Object.entries(GASES)) {
    const reactive = name === 'carbonDioxide';
    // Pa m3/mol: CO2 in water by Versteeg 1996; hydrogen sulfide by the equilibrium law's constant (Pa kg/mol).
    const henry = reactive
      ? 2.82e6 * Math.exp(-2044 / T)
      : (t.henryHydrogenSulfide ?? Math.exp(-4778.603386 / T + 45.353452 - 0.028978205 * T - Math.log(1000)) / waterDensity(T, p));
    const root = Math.cbrt(gas.V) + Math.cbrt(t.gasDiffusionVolume);
    const gasDiffusivity = (1.013e-2 * T ** 1.75 * Math.sqrt(1e-3 / gas.M + 1e-3 / t.gasMolarMass)) / (p * root * root);
    const NG = bracket / Math.sqrt(t.gasViscosity / (t.gasDensity * gasDiffusivity));
    const interfaceGas = t[`${name}Pressure`] / henry;
    const limit = free === 0 ? 1 : 1 + (amineDiffusivity * free) / ((reactive ? amine.nu : 1) * diffusivity * interfaceGas);
    const hatta = !reactive ? Infinity : area === 0 ? 0 : (Math.sqrt(k2 * free * diffusivity) * area) / (kLa * t.clearLiquid);
    const first = reactive ? film(hatta) : Infinity;
    const enhancement = !reactive ? limit : first === 0 || limit === 1 ? 1 : 1 + first / (1 + (first / (limit - 1)) ** 1.35) ** (1 / 1.35);
    const stripping = t.gasFlow === 0 ? 0 : ((henry / (R * T)) * t.gasFlow) / t.liquidFlow;
    const liquidResistance = ((henry / (R * T)) * us) / (enhancement * kLa * t.clearLiquid);
    const NOG = bracket === 0 || t.clearLiquid === 0 ? 0 : 1 / (1 / NG + liquidResistance);
    result[name] = { NG, henry, gasDiffusivity, hatta, limit, enhancement, stripping, NOG, efficiency: -Math.expm1(-NOG) };
  }
  return result;
}

// A 2 m tray with a 50 mm weir at 45 C.
const BASE = {
  amine: 'MDEA', temperature: 318.15, pressure: 50e5, bubblingArea: 2.59, weirLength: 1.4, weirHeight: 0.05, freeArea: 0.1,
  clearLiquid: 0.0735, liquidFlow: 0.02922, gasFlow: 0.529, gasDensity: 4.417, gasMolarMass: 2.016e-3, gasDiffusionVolume: 6.12,
  gasViscosity: 9.2e-6, liquidDensity: 1026.8, amineMassFraction: 0.45, carbonDioxideLoading: 0, hydrogenSulfideLoading: 0,
  freeAmine: 3877, carbonDioxidePressure: 0.5e5, hydrogenSulfidePressure: 0.5e5,
};
const MEA = {
  ...BASE, amine: 'MEA', pressure: 2e5, clearLiquid: 0.0519, liquidFlow: 0.03, gasFlow: 3.307, gasDensity: 1.424, gasMolarMass: 16.043e-3,
  gasDiffusionVolume: 25.14, gasViscosity: 1.2e-5, liquidDensity: 1000, amineMassFraction: 0.3, freeAmine: 4911, carbonDioxidePressure: 0.2e5,
  hydrogenSulfidePressure: 0,
};

function worked() {
  const f = (x, digits = 4) => x.toPrecision(digits).padEnd(10);
  const row = (name, stated, value) => console.log(`  ${name.padEnd(30)} D6 ${String(stated).padEnd(7)} here ${f(value)} ${(100 * (value / stated - 1)).toFixed(1)} %`);
  for (const [title, mdea, mea] of [
    ["the note's surface tension and Henry constant", { surfaceTension: 0.05, henryHydrogenSulfide: 1557 }, { surfaceTension: 0.06 }],
    ["D6's properties", {}, {}],
  ]) {
    console.log(title);
    const one = tray({ ...BASE, ...mdea });
    const two = tray({ ...MEA, ...mea });
    row('MDEA, H2S: NG', 2.62, one.hydrogenSulfide.NG);
    row('MDEA, H2S: NL', 1.21, one.NL);
    row('MDEA, H2S: E', 75, one.hydrogenSulfide.enhancement);
    row('MDEA, H2S: efficiency', 0.87, one.hydrogenSulfide.efficiency);
    row('MDEA, CO2: Ha', 0.62, one.carbonDioxide.hatta);
    row('MDEA, CO2: E', 1.13, one.carbonDioxide.enhancement);
    row('MDEA, CO2: efficiency', 0.042, one.carbonDioxide.efficiency);
    row('MEA, CO2: Ha', 22, two.carbonDioxide.hatta);
    row('MEA, CO2: E', 22, two.carbonDioxide.enhancement);
    row('MEA, CO2: efficiency', 0.24, two.carbonDioxide.efficiency);
    for (const [free, stated] of [[0.6, 0.2], [0.3, 0.14], [0.2, 0.12]]) row(`MEA, CO2: ${100 * free} % free`, stated, tray({ ...MEA, ...mea, freeAmine: free * MEA.freeAmine }).carbonDioxide.efficiency);
    console.log(`  switch ratios ${f(one.switchRatio)} ${f(two.switchRatio)} areas ${f(one.area)} ${f(two.area)} viscosity ratios ${f(one.viscosityRatio)} ${f(two.viscosityRatio)} Henry H2S ${f(one.hydrogenSulfide.henry)} CO2 ${f(one.carbonDioxide.henry)}`);
  }
}

if (process.argv[1]?.replace(/\\/g, '/').endsWith('tray-rate-law.mjs')) {
  const [command, ...args] = process.argv.slice(2);
  if (command === 'worked') worked();
  else if (command === 'point') {
    const input = { ...BASE };
    for (const arg of args) {
      const match = /^--(\w+)=(.+)$/.exec(arg);
      if (!match) throw new Error(`not an option: ${arg}`);
      input[match[1]] = match[1] === 'amine' ? match[2] : Number(match[2]);
    }
    console.log(JSON.stringify(tray(input), (key, value) => (value === Infinity ? 'Infinity' : value), 1));
  } else console.log('commands: worked | point --<input>=<value> ...');
}
