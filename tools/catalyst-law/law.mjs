// Law check for the catalyst and trickle-bed design (documentation/2026-12-11-catalyst-trickle-bed).
// Not production code. Reads the bundled cuts and assays from src/main/resources and prints the checks of the review's section 6.
// Run from the repository root: node tools/catalyst-law/law.mjs
// Marks in comments: READ (seen on the paper's own page; the review names the page), DERIVED, RECALLED, FIT (a game fit).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const data = path.join(root, 'src', 'main', 'resources', 'data', 'icheme', 'materials');
const json = (...p) => JSON.parse(fs.readFileSync(path.join(data, ...p), 'utf8'));
const cuts = [], visc = {}, assays = {};
for (let i = 1; i <= 12; i++) {
  const id = 'crude_pc' + String(i).padStart(2, '0'), p = json('properties', id + '.json'), el = p.thermochemistry.elements;
  const cut = json('components', id + '.json').cut; // pc01 is open below: 309.22 K, n-pentane's boiling point and the assays' first edge
  cuts.push({
    id, nbp: p.normal_boiling_point_kelvin, lo: cut.lower_kelvin ?? 309.22, hi: cut.upper_kelvin ?? null, M: p.molecular_weight_kg_per_mol * 1000, sg: p.standard_liquid_density_kg_per_m3 / 999.016,
    hw: el.H * 1.008 / (el.C * 12.011 + el.H * 1.008) * 100, content: p.content, corrosion: p.corrosion,
  });
  visc[id] = { t: p.viscosity.liquid.temperatures_kelvin, c: p.viscosity.liquid.coefficients };
}
for (const a of ['light_crude', 'medium_crude', 'heavy_crude', 'oil_sand_dilbit']) {
  const j = json('assays', a + '.json');
  assays[a] = { amounts: j.amounts_by_component, targets: j.content.targets };
}

const R = 8.314462, KB = 1.380649e-23, NA = 6.02214e23;
const N = cuts.length;
const must = (ok, what) => { if (!ok) throw new Error('law check: ' + what); };
// --fixture (K0.9): at the end of the whole run, write catalyst-law.json beside this script: the constants and cases for the build's tests
const FIXTURE = process.argv.includes('--fixture');
const sum = a => a.reduce((x, y) => x + y, 0);

// ---------- the mod's own inputs ----------
function mu(i, T) { // Pa s, the cut's liquid viscosity table
  const v = visc[cuts[i].id], t = v.t, c = v.c;
  let k = Math.min(t.length - 2, Math.max(0, Math.floor(T - t[0])));
  while (k > 0 && t[k] > T) k--;
  while (k < t.length - 2 && t[k + 1] < T) k++;
  const f = (T - t[k]) / (t[k + 1] - t[k]);
  return Math.exp(Math.log(c[k]) * (1 - f) + Math.log(c[k + 1]) * f);
}
function feed(assay, lo, hi) { // cuts lo..hi (1-based) of an assay; tags per kg of each cut
  const a = assays[assay];
  const raw = cuts.map((c, i) => (i + 1 >= lo && i + 1 <= hi) ? a.amounts[c.id] : 0);
  const whole = (f) => cuts.reduce((x, c) => x + a.amounts[c.id] * f(c), 0);
  const fS = (a.targets.sulfur_mass_percent / 100) / whole(c => c.corrosion.sulfur_mass_percent / 100);
  const fA = (a.targets.asphaltenes_mass_percent / 100) / whole(c => c.content.asphaltenes);
  const fR = (a.targets.resins_mass_percent / 100) / whole(c => c.content.resins);
  const w = raw.map(x => x / sum(raw));
  return {
    name: `${assay} pc${lo}-pc${hi}`, w,
    sulfur: cuts.map(c => fS * c.corrosion.sulfur_mass_percent / 100),
    nitrogen: cuts.map(c => c.content.nitrogen),
    nickel: cuts.map(c => c.content.nickel), vanadium: cuts.map(c => c.content.vanadium),
    asphaltenes: cuts.map(c => Math.min(0.9, fA * c.content.asphaltenes)),
    resins: cuts.map(c => Math.min(0.9, fR * c.content.resins)),
  };
}
const mix = (f, per) => f.w.reduce((x, w, i) => x + w * per[i], 0);
const sgOf = f => 1 / f.w.reduce((x, w, i) => x + w / cuts[i].sg, 0);
const muOf = (f, T) => Math.exp(f.w.reduce((x, w, i) => x + (w > 0 ? w * Math.log(mu(i, T)) : 0), 0));
const rhoT = (sg, T) => 999 * sg * (1 - 0.00065 * (T - 288.7)); // kg/m3, linear expansion (FIT, Standing-Katz in the build)
// a distillate given by its distillation: rows of [from K, to K, mass share], laid on the cuts by boiling range; sulfur scaled to a total
function distillate(name, rows, sulfurTotal) {
  const f = feed('medium_crude', 1, 12), w = cuts.map(() => 0);
  for (const [a, b, m] of rows) cuts.forEach((c, i) => { const hi = c.hi ?? 1200; w[i] += m * Math.max(0, Math.min(b, hi) - Math.max(a, c.lo)) / (b - a); });
  const tot = sum(w); f.w = w.map(x => x / tot); f.name = name; f.distillate = true;
  const s = mix(f, f.sulfur); f.sulfur = f.sulfur.map(x => x * sulfurTotal / s);
  return f;
}

// ---------- Korsten and Hoffmann 1996 (READ on the paper's pages 1354 to 1359) ----------
const lamH2 = (Tc, rho20) => -0.559729 - 0.42947e-3 * Tc + 3.07539e-3 * Tc / rho20 + 1.94593e-6 * Tc * Tc + 0.835783 / (rho20 * rho20); // eq. 28, Nl/(kg MPa)
const lamH2S = Tc => Math.exp(3.3670 - 0.008470 * Tc); // eq. 29
const henry = (lam, rhoL) => 22.414 / (lam * rhoL / 1000) * 1000; // eq. 27, MPa cm3/mol; rhoL kg/m3
// eq. 39: r = k c_S c_H2^0.45 / (1 + K c_H2S)^2 per mass of catalyst, concentrations in mol/cm3.
// K4 = 70 000 cm3/mol at 370 C was fitted with 0.69 mol of hydrogen sulfide per mol of sulfur (nu4 = 9 on a molar mass of 420, eq. 23).
// The mod makes one per sulfur, so K = 70 000 x 9 x 32.065 / 420 = 48 100. Heat of adsorption 2761 J/mol (eq. 42).
// The paper's k_in = 0.67 at 370 C, its eq. 41 and E = 72.5 kJ/mol belong to its three-phase model, where the hydrogen sulfide leaves the
// liquid through a slow gas-liquid transfer. A bed slice of the mod is at gas-liquid equilibrium, so its constants are fitted below on the
// paper's measured points and on Ma's batch constants, not copied.
// The sulfur law's hydrogen terms are in dissolved concentrations (the owner, 2026-12-11): rate ~ C_H2^ORDER_H2 / (1 + K C_H2S (C_H2 of Ma / C_H2))^2.
// The order in dissolved hydrogen: FIT on Korsten and Hoffmann's pressure row (check 1). The hydrogen sulfide term acts on its ratio to the
// dissolved hydrogen (the form of Van Parys and Froment's thiophene and benzothiophene equations, READ in Girgis and Gates 1991, Tables X and XI);
// K is the constant below times Ma's dissolved hydrogen, so that Ma's rows with hydrogen sulfide added hold as measured.
// K0.1 (2026-12-12): the order on the dissolved hydrogen is Korsten and Hoffmann's 0.45 (READ, their eq. 39); the hydrogen sulfide term acts on
// C_H2S (C_H2 of Ma / C_H2)^RATIO_POWER, the power 0.2 a FIT on the pilot's pressure row and gas-rate points (check 1). Before: 0.25 and 1.
const ORDER_H2 = 0.45, RATIO_POWER = 0.2;
const KH2S = T => 70000 * 9 * 32.065 / 420 * Math.exp(2761 / R * (1 / T - 1 / 643.15)); // cm3/mol

// ---------- trickle-bed hydrodynamics (READ: Larachi and others 1991, eqs. 3 and 5; Al-Dahhan and Dudukovic 1995, eq. 9) ----------
function hydro(L, G, rhoL, muL, rhoG, sigma, dp, e) { // mass fluxes kg/m2 s; SI
  const g = 9.81;
  const XG = G / L * Math.sqrt(rhoL / rhoG), ReL = L * dp / muL, WeL = L * L * dp / (rhoL * sigma);
  const kap = XG * Math.pow(ReL * WeL, 0.25), f = (31.3 + 17.3 / Math.sqrt(kap)) / Math.pow(kap, 1.5); // X_G stands outside the quarter power
  const dh = dp * Math.cbrt(16 * e ** 3 / (9 * Math.PI * (1 - e) ** 2));
  const dpdz = f * 2 * G * G / (dh * rhoG);
  const sat = 1 - Math.pow(10, -1.22 * Math.pow(WeL, 0.15) / (Math.pow(XG, 0.15) * Math.pow(ReL, 0.2))); // total liquid saturation of the void
  const Re = L * dp / (muL * (1 - e)), Ga = dp ** 3 * rhoL ** 2 * g * e ** 3 / (muL ** 2 * (1 - e) ** 3); // both groups carry the bed void
  const wet = Math.min(1, 1.104 * Math.cbrt(Re) * Math.pow((1 + dpdz / (rhoL * g)) / Ga, 1 / 9));
  return { dpdz, sat, wet };
}

// ---------- catalyst design -> pellet ----------
const SHAPES = { // L = V/S of a long extrudate over its diameter (DERIVED), bed void (catalyst-structure.md section 7)
  sphere: { L: 1 / 6, void: 0.38 }, cylinder: { L: 1 / 4, void: 0.36 }, trilobe: { L: 0.1416, void: 0.43 },
  // four touching lobes with their centres on a square, as the trilobe's three on a triangle: area (3 pi / 4 + 1) d2, perimeter 3 pi d, across (1 + sqrt 2) d (DERIVED);
  // its bed void is taken as the trilobe's (no value read)
  quadrilobe: { L: (3 * Math.PI / 4 + 1) / (3 * Math.PI) / (1 + Math.SQRT2), void: 0.43 },
  // a long ring with a bore of half its diameter: L = (D - d) / 4; the cylinder's bed with the bores open: 1 - (1 - 0.36) (1 - 1/4) (DERIVED)
  ring: { L: 1 / 8, void: 1 - (1 - 0.36) * 0.75 },
};
const Fh = l => l >= 1 ? 0 : Math.pow(1 - l, 3.5); // hindrance (READ: Chantong and Massoth 1983, eq. 12; measured for lambda 0.045 to 0.39, pores of 4.9 to 15.4 nm)
const TAU = 1.4; // tortuosity (READ: the same fit's value)
// the two functions of a sulfided pair, per dispersed site, against nickel-molybdenum: the direct route (the sulfur atom is cut out) and the
// hydrogenation route (a ring is saturated first), and the pair's hydrogen sulfide constant against nickel's.
// Cobalt: hydrogenation 0.5 (FIT on READ: Ma's ratios, calibration 1; Nakamura 2005: nickel twice cobalt on 4,6-dimethyldibenzothiophene, equal on
// dibenzothiophene); hydrogen sulfide 0.6 (FIT on READ: with 1 % of it in the feed nickel keeps 0.30 to 0.36 of its rate and cobalt 0.52 to 0.71).
// Nickel-tungsten: hydrogenation 2 (READ, US 4,940,530: polyaromatic saturation 2.0 against 1.0); direct 0.7 RECALLED.
// The share of a class's rate that runs by the direct route on the reference: RECALLED trend, FIT.
const PAIRS = { Ni: { dds: 1, hyd: 1, kH2S: 1 }, Co: { dds: 1, hyd: 0.5, kH2S: 0.6 }, NiW: { dds: 0.7, hyd: 2, kH2S: 1 } };
// a chelated preparation (the type II phase), per site (READ: Hensen: 1.5 times on thiophene and 3 on toluene hydrogenation; Rinaldi 2010: 2.5 on
// dibenzothiophene with citric acid). It also keeps more than a monolayer dispersed: 1.6 layers is a FIT, the cap that gives Rinaldi's 2.5 on a
// catalyst at 2.7 layers with Hensen's 1.5 per site. Commercial diesel catalysts hold 5.2 to 6.8 Mo per nm2 of carrier (DERIVED on READ,
// US 11,420,193), 1.2 to 1.6 layers; their preparation was not read. Without it activity per molybdenum is flat above the monolayer (READ, Hensen).
// The per-site factors are Hensen's (catalysts under the monolayer); with the cap they give Rinaldi's 2.5 on a catalyst far above it (check 7e).
const CHELATED = { dds: 1.5, hyd: 3, layers: 1.6 };
// phosphorus by its atomic ratio to molybdenum (FIT on READ, Zhao 2020: nitrogen removal 1.68 times at 0.43 and 1.39 at 0.53; sulfur 1.43 at 0.53, still rising)
const phosphorus = x => ({ hyd: x <= 1 ? 1 + 0.68 * x : Math.max(1.39, 1.68 - 1.26 * (x - 1)) /* held at the last read point */, dds: 1 + 0.35 * Math.min(x, 1.25) });
// the direct route's share by class. READ on nickel (Egorova and Prins 2004): 0.68 to 0.88 on dibenzothiophene, 0.25 to 0.40 on the
// 4,6-dimethyl compound; the hindered class between them and the bound class are FITS. Before K0.1: 0.9, 0.5, 0.2.
const DIRECT = { easy: 0.85, hindered: 0.55, refractory: 0.3, bound: 0.5 };
// the unpromoted sulfide against the promoted one at its best ratio, by route. READ: 7 to 18 times lower on alumina (the direct route);
// the promoter lifts dibenzothiophene 6 to 10 times and the dimethyl compound about 2 (Egorova and Prins 2004). FIT on those two lifts
// with the shares above: 0.07 on the direct route, 0.68 on the hydrogenation route.
const PROM_D0 = 0.07, PROM_H0 = 0.68;
// K0.2: mol of hydrogen per sulfur atom. Stoichiometry: a dibenzothiophene gives biphenyl on the direct route (2) and cyclohexylbenzene on the
// hydrogenation route (5); the hindered, refractory and bound classes take the two by the rates of their routes. The easy class is thiols,
// sulfides, thiophenes and benzothiophenes (1 to 4): 3 on both routes (FIT). Before K0.2: 3 and 5 by class, recalled.
const H2_PER_S = { easy: 3, direct: 2, hyd: 5 };
// K0.6, saturation. A cut's capacity for hydrogen is half a mole per mole of aromatic carbon (stoichiometry: benzene 3 on 6, naphthalene 5 on 10);
// the aromatic share of a cut's carbon from its formula, 0.4 x (2.2 - H/C) (FIT: 0.15 on a diesel cut, 0.21 on a vacuum gas oil, 0.34 on the
// heaviest cut; no measured types are bundled). The share that can be saturated at equilibrium, y / (1 - y) = K f^n, f the hydrogen's fugacity
// from its dissolved concentration (MPa): n = 2 (FIT: a first ring takes 2, a last ring 3), heat 62 kJ per mol of hydrogen (READ as cited by the
// DTU model, its Table 7, two-ring aromatics; benzene to cyclohexane from the mod's own formation enthalpies gives 68.7), a half at 390 C and
// 4 MPa (FIT on a RECALLED trend: saturation passes a maximum near 360 to 380 C at diesel pressures). Rate: first order to the equilibrium on
// the hydrogenation function, first order in the dissolved hydrogen (FIT), 50.5 kJ/mol (READ: Petras 2025's plant fit). Since 2026-12-29:
// - through the pellet's pores, each cut as its own molecule, as sulfur and nitrogen;
// - on the sites that aromatics, organic nitrogen and ammonia leave: 1 / (1 + 2.7 C_HC + 1000 C_N + 400 C_NH3), C in L/mol of liquid (READ: Girgis and
//   Gates 1991, p. 2046, after Lo 1981: naphthalene on nickel-molybdenum, 350 C, 35 atm). C_HC: naphthalene's equivalents, five of hydrogen each. All the
//   ammonia counts, the gas's too, as it does against cracking: its split is not in the source. Counted per kg of oil at the density satRho;
// - in two steps: the first SAT.first of the capacity (naphthalene to tetralin, 2 of its 5 of hydrogen: stoichiometry) at the whole rate, what follows at
//   SAT.later of it (READ: the same, p. 2025, after Sapre and Gates 1981: tetralin on 1.8e-6 against naphthalene 5.78e-5 L/(g s), cobalt-molybdenum, 325 C, 75 atm).
// The constant k is a FIT, solved in check 2b with the nitrogen leaving beside it:
// the reference catalyst saturates 13 % of a diesel's aromatic carbon at 345 C, 5 MPa of hydrogen and LHSV 1.67. The one READ anchor is a plant bed
// 14 K hotter near its exit than near its entrance (Petras 2025, Sec. 3.1, read through a fetch that returned under half the page verbatim;
// catalyst, pressure and gas rate not printed). Sulfur and nitrogen alone give 13 to 17 K; with this constant a cobalt catalyst gives 18 K at
// the top of the gas rates the paper lists and 24 K at the bottom (check 2b): the anchor bounds the constant from above and is missed by 29 %.
const SAT = { n: 2, dH: 62e3, Thalf: 663.15, pHalf: 4, E: 50.5e3, T0: 618.15, p0: 5, share: 0.13, lhsv0: 1.67, k: 0 /* 1/h on standard volumes, free sites, no diffusion */, first: 0.4, later: 1.8e-6 / 5.78e-5, KHC: 2.7, KN: 1000, KNH3: 400 };
const aromatic = i => { const el = json('properties', cuts[i].id + '.json').thermochemistry.elements; return { fa: Math.min(1, Math.max(0, 0.4 * (2.2 - el.H / el.C))), carbon: el.C / (cuts[i].M / 1000) }; };
const satCapacity = i => { const a = aromatic(i); return 0.5 * a.fa * a.carbon; }; // mol of hydrogen per kg of the cut
const satEq = (T, pH2) => { const k = Math.exp(SAT.n * SAT.dH / R * (1 / T - 1 / SAT.Thalf)) * Math.pow(pH2 / SAT.pHalf, SAT.n); return k / (1 + k); };
const satRho = () => rhoT(sgOf(feed('medium_crude', 5, 7)), 623.15) / 1000; // kg/L, the density the site constants are carried to mass shares at: the light oil of the fit, at Lo's 350 C
const satHeld = (nitrogen, ammonia, cap) => satRho() * (SAT.KHC * cap / 5 + (SAT.KN * nitrogen + SAT.KNH3 * ammonia) / 0.014007); // kg of nitrogen per kg of oil, organic and as ammonia; mol of hydrogen per kg
// the share's rate, 1/h, at the share held q: k 1/h on standard volumes with the sites and the hydrogen in, tau g s/cm3 of the bed at LHSV 1
const satRate = (k, eq, q, cat, tau, De) => {
  const act = x => x * eta(cat.L * Math.sqrt(x / tau * cat.rhoP / 1000 / De));
  return act(k) * Math.max(0, Math.min(eq, SAT.first) - q) + act(k * SAT.later) * Math.max(0, eq - q);
};
function saturation(f, cat, o, steps = 400) { // an isothermal plug; mol of hydrogen per kg of oil taken, and the share of the capacity
  const T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T), CH2 = o.pH2 / henry(lamH2(T - 273.15, sg), rL), cRel = CH2 / (SAT.p0 / henry(lamH2(SAT.T0 - 273.15, sg), rhoT(sg, SAT.T0)));
  const act = cat.sites / REF.sites * cat.fn.hyd, k = SAT.k * Math.exp(-SAT.E / R * (1 / T - 1 / SAT.T0)) * cRel * act * (o.wet ?? 1);
  const tau = cat.bulk / 1000 * 3600 / (999 * sg / rL), eq = satEq(T, o.pH2), cap = f.w.reduce((x, w, i) => x + w * satCapacity(i), 0);
  const kn = Math.exp(-E_N / R * (1 / T - 1 / MA.T)) * Math.pow(CH2 / MA_REF.cH2, ORDER_N) * act, rows = []; // hdn's classes, which free the sites as they leave
  for (let i = 0; i < N; i++) {
    if (f.w[i] <= 0 || !(f.nitrogen[i] > 0)) continue;
    const held = boundNitrogen(f, i);
    for (const [share, dm, k0] of [[1 - held, dMol(cuts[i].M, cuts[i].sg), K_NF], [held, D_RESID_S, K_NB]]) if (share > 0) {
      const x = k0 * kn;
      rows.push({ n: f.w[i] * f.nitrogen[i] * share, k: x * eta(cat.L * Math.sqrt(x * cat.rhoP / 1000 / Deff(stokes(T, muL, dm), cat, dm, cat.dpore))) * (o.wet ?? 1) * tau / o.lhsv });
    }
  }
  const n0 = sum(rows.map(r => r.n)), De = cuts.map(c => { const dm = dMol(c.M, c.sg); return Deff(stokes(T, muL, dm), cat, dm, cat.dpore); }), y = cuts.map(() => 0);
  const left = s => rows.reduce((x, r) => x + r.n * Math.exp(-r.k * s), 0); let free = 0;
  for (let st = 0; st < steps; st++) { // the sites at the step's middle, the steps' shares by the midpoint rule
    const n = left((st + 0.5) / steps); free = 1 / (1 + satHeld(n, n0 - n, cap));
    for (let i = 0; i < N; i++) { if (f.w[i] <= 0) continue; const h = 1 / (o.lhsv * steps), a = satRate(k * free, eq, y[i], cat, tau, De[i]); y[i] += h * satRate(k * free, eq, y[i] + h / 2 * a, cat, tau, De[i]); }
  }
  const h2 = f.w.reduce((x, w, i) => x + w * satCapacity(i) * y[i], 0);
  return { h2, y: h2 / cap, cap, eq, cRel, k, free: [1 / (1 + satHeld(n0, 0, cap)), free], nitrogenLeft: left(1), shares: y };
}
const RHO_OXIDE = { MoO3: 4.69, WO3: 7.16, prom: 6.6, P2O5: 2.39 }; // g/cm3 (RECALLED handbook values)
const PROM_M = { Ni: 74.69, Co: 74.93, NiW: 74.69 }; // g/mol of NiO and CoO (DERIVED: atomic masses; one lumped 74.8 before 2026-12-12, found by K2 against the phase records)
// a finished catalyst from a support (its own pore volume cm3/g, pore diameter nm, macropore share) and oxides as mass shares of the finished catalyst:
// the support's surface is kept per g of support, and the oxides take their own volume out of the pores (DERIVED: mass and volume)
function onSupport(sup, ox) {
  const w = (ox.MoO3 || 0) + (ox.WO3 || 0) + (ox.prom || 0) + (ox.P2O5 || 0);
  const S = 4000 * sup.Vp * (1 - sup.macro) / sup.dpore * (1 - w);
  const Vp = sup.Vp * (1 - w) - Object.entries(RHO_OXIDE).reduce((x, [k, rho]) => x + (ox[k] || 0) / rho, 0);
  return { ...ox, Vp, macro: sup.macro, dpore: 4000 * Vp * (1 - sup.macro) / S };
}
function pellet(d) {
  const rhoS = 3.2; // g/cm3, alumina skeleton (RECALLED; Newson's eq. 37 with his table gives 3.0)
  const epsP = d.Vp * rhoS / (1 + d.Vp * rhoS);
  const rhoP = rhoS * (1 - epsP) * 1000; // kg/m3 of pellet
  const S = 4000 * d.Vp * (1 - d.macro) / d.dpore; // m2/g of finished catalyst, cylindrical pores (checked: 127 vs 120, 204 vs 182 measured)
  const base = d.WO3 ? { w: d.WO3, M: 231.84 } : { w: d.MoO3, M: 143.94 };
  const mono = 4.2e18 * S / NA * base.M; // kg of oxide per kg of catalyst at 4.2 atoms per nm2 of its surface (READ for molybdenum; taken for tungsten)
  const theta = base.w / mono;
  const dispersed = Math.min(base.w, (d.typeII ? CHELATED.layers : 1) * mono) * 143.94 / base.M; // as MoO3 of equal atoms; flat above the cap
  const nMo = base.w / base.M, nP = d.prom / PROM_M[d.pair || 'Ni'], r = nP / (nP + nMo);
  // promoter volcano at 0.3 (FIT on READ: best at Ni/(Ni+Mo) 0.23, Hensen, and Co/(Co+Mo) 0.33, Rinaldi; unpromoted 7 to 18 times lower on alumina)
  const volcano = (r / 0.3) * Math.exp(1 - r / 0.3), g = PROM_D0 + (1 - PROM_D0) * volcano, gH = PROM_H0 + (1 - PROM_H0) * volcano;
  const sh = SHAPES[d.shape], pair = PAIRS[d.pair || 'Ni'], prep = d.typeII ? CHELATED : { dds: 1, hyd: 1 }, ph = phosphorus((d.P2O5 || 0) / 141.94 * 2 / nMo / 0.43);
  // preparation and phosphorus act on one thing, the bond of the sulfide to the support: the larger of the two counts, not their product (FIT)
  // sites are the direct route's; the hydrogenation route carries its own promoter curve through fn.hyd
  // K0.8: the layers a chelated preparation keeps above the first add sites of the direct route only (edges of the stacked slabs); the
  // hydrogenation route's sites are on the top slab (READ, Topsoe's group: "only the top layer of multi-stacks will expose the special brim sites"), so its factor stays the per-site 3
  const top = Math.min(base.w, mono) / Math.min(base.w, (d.typeII ? CHELATED.layers : 1) * mono);
  const fn = { dds: pair.dds * Math.max(prep.dds, ph.dds), hyd: pair.hyd * Math.max(prep.hyd, ph.hyd) * gH / g * top, kH2S: pair.kH2S };
  return { ...d, epsP, rhoP, S, theta, r, sites: dispersed * g, fn, L: sh.L * d.dp * 1e-3, void: sh.void, bulk: rhoP * (1 - sh.void) };
}
const dMol = (M, rho) => 2 * Math.cbrt(3 * M / (4 * Math.PI * rho * NA)) * 1e7; // nm, M g/mol, rho g/cm3 (DERIVED: 0.96 nm at 250 g/mol)
const stokes = (T, muPas, dnm) => KB * T / (3 * Math.PI * muPas * dnm * 1e-9); // m2/s
function Deff(D, p, dm, dmeso) { // parallel macro (100 nm) and meso paths
  return D / TAU * (p.epsP * p.macro * Fh(dm / 100) + p.epsP * (1 - p.macro) * Fh(dm / Math.max(dmeso, 1e-9)));
}
const eta = phi => phi < 1e-6 ? 1 : Math.tanh(phi) / phi;
// the metals' carriers in a residue: free molecules of 1.5 nm and asphaltene clusters of 5 nm (sizes READ, Pham and others 2025, who put a third in the
// clusters). The free share is fitted in check 3 on the one measured life.
const METALS = [{ share: 0.67, d: 1.5 }, { share: 0.33, d: 5.0 }];
let D_RESID_S = 2.6; // nm, the sulfur bound in resins: solved in check 3 so that Newson's effective diffusivity holds on his catalyst

// ---------- sulfur classes (READ: Ma, Sakanishi, Mochida 1994, Tables 2 to 4 and p. 221) ----------
// Four groups of a 232 to 350 C diesel: shares of its sulfur and pseudo-first-order constants at 360 C, 2.9 MPa, 0.1 g of catalyst per g of oil.
const MA = { k: [0.25, 0.058, 0.020, 0.007], share: [39, 20, 26, 15], T: 633.15, P: 2.9, ratio: 0.1, sg: 0.84 };
const MA_PH2S = 0.05, MA_VAPOUR = 0.4; // MPa: 0.043 within 5 min, then 0.055 to 0.06 (READ); the oil's own vapour pressure at 360 C (FIT)
// the catalyst of both papers' rates: Ma's commercial NiMo (READ: 14.9 % MoO3, 3.1 % NiO, 273 m2/g, 0.52 ml/g; four leaves of 1.2 mm taken as a trilobe)
const TEXTURE = { Vp: 0.52, dpore: 4000 * 0.52 / 273, macro: 0, MoO3: 0.149, prom: 0.031 };
const MA_CAT = pellet({ name: 'Ma NiMo (1994)', shape: 'trilobe', dp: 1.2, ...TEXTURE });
// Korsten and Hoffmann's catalyst: a commercial NiMo trilobe of 1.72 mm (READ); its texture is not printed, Ma's is used
const REF = pellet({ name: 'reference NiMo (1990s)', shape: 'trilobe', dp: 1.72, ...TEXTURE });
const tbC = i => cuts[i].nbp - 273.15;
const lerp = (x, x0, x1, y0, y1) => y0 + (y1 - y0) * Math.min(1, Math.max(0, (x - x0) / (x1 - x0)));
const hardShare = i => lerp(tbC(i), 270, 350, 0, 0.6); // FIT: groups 3 and 4 hold 41 % of Ma's diesel sulfur; the medium crude's pc05-pc07 get 37 %; 0.6 above 350 C
const E_S = 95e3; // J/mol, every class (FIT: 62 to 91 DERIVED below from Ma's 20 min rows, which the heating time lowers; lumped 72.5 and 104 fitted by Korsten and Hoffmann and by Alvarez and Ancheyta)
// sulfur bound in resins and asphaltenes: their mass share of the cut holds the same share of its sulfur (FIT: sulfur spread evenly over the cut),
// one slow class that diffuses as a resin (fitted below on Alvarez and Ancheyta's residue points). A distillate holds none.
let K_BOUND = 0;
// K0.7, the capacity form: the resins and asphaltenes of a cut hold BOUND_CAP kg of sulfur per kg of themselves (0.2, a stated FIT: calibration 2's points
// do not tell the values from 0.15 up apart; K_BOUND is fitted there), at most the cut's sulfur. LAW_BOUND=share is the rule before it: four times their mass share of the cut's sulfur.
let BOUND_CAP = 0.2;
const SHARE_RULE = process.env.LAW_BOUND === 'share';
const boundShare = (f, i) => (f.distillate || !(f.sulfur[i] > 0) ? 0 : SHARE_RULE ? Math.min(1, 4 * (f.asphaltenes[i] + f.resins[i])) : Math.min(1, BOUND_CAP * (f.asphaltenes[i] + f.resins[i]) / f.sulfur[i]));
const KG = [], LUMP = {}; // intrinsic constants at 360 C on the reference sites, (cm3/(g s)) (cm3/mol)^ORDER_H2
function lump(ks, ws, depth) { // one constant with the same time to the stated conversion
  const left = t => ks.reduce((x, k, i) => x + ws[i] * Math.exp(-k * t), 0) / sum(ws);
  let lo = 0, hi = 1e9;
  for (let it = 0; it < 200; it++) { const m = (lo + hi) / 2; if (left(m) > 1 - depth) lo = m; else hi = m; }
  return -Math.log(1 - depth) / hi;
}
function classes(f, i, mode) { // rows of [share of the cut's sulfur, constant, size nm, direct-route share]; mode 'two' (easy, hindered), 'three' (easy, groups 3 and 4) or 'four' (Ma's groups)
  const h = hardShare(i), b = boundShare(f, i), free = 1 - b, dm = dMol(cuts[i].M, cuts[i].sg), D = DIRECT;
  const rows = mode === 'four' ? [[(1 - h) * 39 / 59, KG[0], D.easy], [(1 - h) * 20 / 59, KG[1], D.easy], [h * 26 / 41, KG[2], D.hindered], [h * 15 / 41, KG[3], D.refractory]]
    : mode === 'two' ? [[1 - h, LUMP.easy, D.easy], [h, LUMP.hard, (26 * D.hindered + 15 * D.refractory) / 41]] : [[1 - h, LUMP.easy, D.easy], [h * 26 / 41, KG[2], D.hindered], [h * 15 / 41, KG[3], D.refractory]];
  return [...rows.map(([sh, k, a]) => [sh * free, k, dm, a]), [b, K_BOUND, D_RESID_S, D.bound]];
}

// one isothermal plug of HDS on a feed at gas-liquid equilibrium; returns sulfur out (kg/kg)
// o: T K, P and pH2 MPa, lhsv 1/h, h2oil Nm3/m3, wet (share of the rate a partly wetted bed keeps), mode (the sulfur classes)
// The hydrogen and hydrogen sulfide terms of a route, [direct, hydrogenation]. 'law' is the law. The others are tests that check 1 prints;
// LAW_FORM=<name> runs the whole script on one of them:
// 'law10': the law with its hydrogen sulfide term anchored at 10 MPa of hydrogen (the pilot's) in place of Ma's 2.5 MPa: four times stronger,
// which Ma's own rows do not allow (calibration 1 prints it);
// 'earlier': Korsten and Hoffmann's form, C_H2^0.45 / (1 + K C_H2S)^2, the law of this script before 2026-12-11;
// 'ratio45': the law with the order 0.45; 'ratio10': the same anchored at 10 MPa of hydrogen (the pilot's own pressure);
// 'blend': the earlier form with a fitted bridge to the ratio, C_H2S (C_H2 of Ma / C_H2)^BLEND;
// 'route': the earlier form with hydrogen sulfide weaker on the hydrogenation route (HYD_S; DERIVED from Egorova and Prins 2004, Tables 1 and 2,
// READ on the page: 0.3 on dibenzothiophene and 0.5 on the dimethyl compound between 10 and 100 kPa), the two routes equal at Ma's level;
// 'froment': the hydrogen and hydrogen sulfide terms of Vanrysselberghe and Froment 1996 (READ on the page, p. 3315; m3/kmol, kJ/kmol): direct sites
// K_H 3.36312e-11 exp(113232 / RT), K_H2S 1.47118e-8 exp(105670 / RT); hydrogenation sites K_H 1.40255e-15 exp(142693 / RT) and no hydrogen
// sulfide term; rate ~ K_H C_H2 / (1 + sqrt(K_H C_H2) + K_H2S C_H2S)^3; anchored on Ma's conditions. It is not the paper's model: the paper's
// range is 513 to 573 K and 5 to 8 MPa, and its rate coefficients' energies are not taken.
const DEFAULT_FORM = process.env.LAW_FORM || 'law';
let H2FORM = DEFAULT_FORM, MA_REF = null, BLEND = 0.2, HYD_S = 0.35;
// 'fit': the two powers free (K0.1): the order on the dissolved hydrogen and the power of the hydrogen ratio in the hydrogen sulfide term
const FIT = { n: +(process.env.LAW_N ?? 0.45), m: +(process.env.LAW_M ?? 0.2) };
function press(T, CH2, CS, kS, C10) {
  const cM = MA_REF.cH2, hyd = n => Math.pow(cM, ORDER_H2) * Math.pow(CH2 / cM, n), K = KH2S(T) * kS;
  if (H2FORM === 'froment') {
    const g = (t, h, c) => { const a = 3.36312e-8 * Math.exp(113232 / (R * t)), b = 1.40255e-12 * Math.exp(142693 / (R * t)), k = 1.47118e-5 * Math.exp(105670 / (R * t)); return [a * h / Math.pow(1 + Math.sqrt(a * h) + k * kS * c, 3), b * h / Math.pow(1 + Math.sqrt(b * h), 3)]; };
    const x = g(T, CH2, CS), y = g(MA_REF.T, cM, MA_REF.cS);
    return [MA_REF.base * x[0] / y[0], MA_REF.base * x[1] / y[1]];
  }
  if (H2FORM === 'route') {
    const h = hyd(0.45), K0 = KH2S(MA_REF.T) * kS;
    return [h / Math.pow(1 + K * CS, 2), h / Math.pow(1 + HYD_S * K * CS, 2) * Math.pow((1 + HYD_S * K0 * MA_REF.cS) / (1 + K0 * MA_REF.cS), 2)];
  }
  const [n, on] = H2FORM === 'law' ? [ORDER_H2, Math.pow(cM / CH2, RATIO_POWER)] : H2FORM === 'earlier' ? [0.45, 1] : H2FORM === 'ratio45' ? [0.45, cM / CH2] : H2FORM === 'ratio10' ? [0.45, C10 / CH2] : H2FORM === 'blend' ? [0.45, Math.pow(cM / CH2, BLEND)] : H2FORM === 'fit' ? [FIT.n, Math.pow(cM / CH2, FIT.m)] : [NaN, NaN];
  must(n === n, 'no such form of the hydrogen terms: ' + H2FORM);
  const v = hyd(n) / Math.pow(1 + K * CS * on, 2);
  return [v, v];
}
function hds(f, cat, o, state) {
  const T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T);
  const HH2 = henry(lamH2(T - 273.15, sg), rL), HH2S = henry(lamH2S(T - 273.15), rL);
  const gas = o.h2oil / 0.022414 / (999 * sg); // mol H2 per kg oil
  const CH2 = o.pH2 / HH2;
  const tau = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL); // g s / cm3
  const s = f.w.map((w, i) => classes(f, i, o.mode).map(([share]) => w * f.sulfur[i] * share));
  const total = () => s.reduce((x, c) => x + sum(c), 0);
  const s0 = total(), steps = 400, arr = Math.exp(-E_S / R * (1 / T - 1 / MA.T)); let etaSum = 0, etaN = 0, h2 = 0;
  for (let st = 0; st < steps; st++) {
    if (o.memory && st === steps / 2) for (let i = 0; i < N; i++) { // K0.7: a second reactor knows the stream's tags only (default classes: easy, hindered, refractory, bound)
      if (f.w[i] <= 0) continue;
      const tot = sum(s[i]), sh = classes(f, i, o.mode).map(c => c[0]);
      if (o.memory === 'fresh') s[i] = sh.map(x => x * tot); // every class by the fresh shares of what is left
      else { const pool = s[i][0] + s[i][3], bound = Math.min(pool, f.w[i] * f.sulfur[i] * sh[3]); s[i][0] = pool - bound; s[i][3] = bound; } // the part tags stay; the capacity fills first
    }
    const nH2S = (s0 - total()) / 0.032065; // mol per kg oil: one hydrogen sulfide per sulfur
    const [pS, pT] = press(T, CH2, (o.P * nH2S / (gas + nH2S)) / HH2S, cat.fn.kH2S, 10 / HH2);
    for (let i = 0; i < N; i++) {
      if (f.w[i] <= 0) continue;
      classes(f, i, o.mode).forEach(([share, k360, dm, direct], c) => {
        if (!(share > 0)) return;
        const De = state ? state.De(stokes(T, muL, dm), dm) : Deff(stokes(T, muL, dm), cat, dm, cat.dpore);
        const kInt = k360 * arr * cat.sites / REF.sites * (direct * cat.fn.dds * pS + (1 - direct) * cat.fn.hyd * pT) * (state ? state.aS : 1);
        const et = eta(cat.L * Math.sqrt(kInt * cat.rhoP / 1000 / De)); // 1/s per pellet volume over m2/s
        etaSum += et; etaN++;
        const before = s[i][c];
        s[i][c] *= Math.exp(-kInt * et * (o.wet ?? 1) * (tau / steps));
        const rD = direct * cat.fn.dds * pS, rH = (1 - direct) * cat.fn.hyd * pT; // K0.2: hydrogen per sulfur atom by the route the atom left on
        h2 += (before - s[i][c]) / 0.032065 * (direct === DIRECT.easy ? H2_PER_S.easy : (H2_PER_S.direct * rD + H2_PER_S.hyd * rH) / (rD + rH));
      });
    }
  }
  const out = total();
  return { s0, out, x: 1 - out / s0, eta: etaSum / etaN, h2 }; // h2: mol of hydrogen per kg of oil taken by the sulfur
}
// ---------- nitrogen removal (K0 addendum, 2026-12-12: the records package found no constant for it) ----------
// First order in a cut's organic nitrogen on the hydrogenation function. Energy 105 kJ/mol (READ: the DTU model's carbazole constant, Ramirez-Castelan
// 2019, Table 6; read elsewhere 94 to 113). First order in the dissolved hydrogen against Ma's reference concentration (a stated FIT, the order of the
// saturation law on the same function; Girgis and Gates read a strong hydrogen effect). No hydrogen sulfide, ammonia or self-inhibition term (a stated FIT).
// Two classes, as the sulfur has (one constant fitted on a residue leaves a diesel's nitrogen in: 7 to 13 % removed where its sulfur goes to 10 mg/kg):
// the nitrogen bound in a cut's resins and asphaltenes, N_CAP kg per kg of them and at most the cut's nitrogen (a stated FIT, the form of the bound sulfur),
// which diffuses as a resin (D_RESID_S), constant K_NB fitted in calibration 2 on Alvarez and Ancheyta's twelve nitrogen points; and the rest, free, the cut's
// own molecule, constant K_NF set in calibration 2 on Yao's light cycle oil (READ: nitrogen and sulfur left on three catalysts). cm3/(g s) at 360 C on the reference sites.
let K_NF = 0, K_NB = 0, N_CAP = 0.02; const E_N = 105e3, ORDER_N = 1; // N_CAP is pinned: calibration 2 prints the scan and never picks by the least error
const boundNitrogen = (f, i) => (f.distillate || !(f.nitrogen[i] > 0) ? 0 : Math.min(1, N_CAP * (f.asphaltenes[i] + f.resins[i]) / f.nitrogen[i]));
function hdn(f, cat, o, state) {
  const T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T);
  const CH2 = o.pH2 / henry(lamH2(T - 273.15, sg), rL);
  const tau = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL); // g s / cm3
  const rel = Math.exp(-E_N / R * (1 / T - 1 / MA.T)) * Math.pow(CH2 / MA_REF.cH2, ORDER_N) * cat.sites / REF.sites * cat.fn.hyd * (state ? state.aS : 1);
  let n0 = 0, out = 0;
  for (let i = 0; i < N; i++) {
    if (f.w[i] <= 0 || !(f.nitrogen[i] > 0)) continue;
    const held = boundNitrogen(f, i);
    for (const [share, dm, k0] of [[1 - held, dMol(cuts[i].M, cuts[i].sg), K_NF], [held, D_RESID_S, K_NB]]) {
      if (!(share > 0)) continue;
      const k = k0 * rel;
      const De = state ? state.De(stokes(T, muL, dm), dm) : Deff(stokes(T, muL, dm), cat, dm, cat.dpore);
      const et = eta(cat.L * Math.sqrt(k * cat.rhoP / 1000 / De)), a = f.w[i] * f.nitrogen[i] * share;
      n0 += a; out += a * Math.exp(-k * et * (o.wet ?? 1) * tau);
    }
  }
  return { n0, out, x: n0 > 0 ? 1 - out / n0 : 0 };
}

// ---------- acid removal (batch 2026-12-25-acid-removal) ----------
// A naphthenic acid's group to a methyl and two waters: RCOOH + 3 H2 -> RCH3 + 2 H2O. Decarboxylation (carbon dioxide or monoxide, one hydrogen or none) is
// left out: the share of it falls as the hydrogen's pressure rises (READ, Chalmers thesis 503400: 38 to 23 % from 40 to 70 bar on stearic acid).
// First order in a cut's acids, on the hydrogenation function (the acid's first step hydrogenates its carbonyl). FIT on READ: a search result quotes nickel at about
// twice cobalt on decanoic acid (Brillouet 2014, the paper not read), the pair's own 0.5; calibration 5 checks it on a cobalt point and on a low-metals catalyst.
// The dissolved hydrogen to the power 0.2 (FIT on READ: no effect from 20 to 50 bar, US 6,063,266, nor from 40 to 70 bar on the time stearic acid takes to go,
// the thesis's Fig. 17; 0.2 and 0.6 on the hydrogen's share at 5 to 12 bar, US 9,127,215, Tables 8 and 5). The cut's own molecule. Energy and constant: calibration 5.
// Left out: hydrogen sulfide lifts the constant (READ, US 5,910,242: 1.3 to 1.9 times at 4 % of it), so the law is on the slow side; the acids' own cover of the
// sites (READ, the thesis: an order under one at 2 to 8 wt% of acid; a crude of acid number 2.5 holds under 1.3 wt%); their water on the sulfide (0.1 mol per kg of oil
// at the most). Heat 45 kJ per mole of hydrogen (DERIVED: acetic acid to ethane and two waters, gases at 25 C; ethane and water READ in tools/thermo-glenn, the acid RECALLED).
// cm3/(g s) at 360 C on the reference sites and at Ma's dissolved hydrogen.
let K_ACID = 0, E_ACID = 65e3; const ORDER_ACID = 0.2;
const acids = (f, whole) => { const a = cuts.map(c => c.corrosion.acid_number), s = whole / f.w.reduce((x, w, i) => x + w * a[i], 0); return a.map(x => x * s); }; // mg of KOH per g of each cut
function hda(f, cat, o, state) { // the acid number out over in; f.acid by cut
  const T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T);
  const CH2 = o.pH2 / henry(lamH2(T - 273.15, sg), rL), tau = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL);
  const k = K_ACID * Math.exp(-E_ACID / R * (1 / T - 1 / MA.T)) * Math.pow(CH2 / MA_REF.cH2, ORDER_ACID) * cat.sites / REF.sites * cat.fn.hyd * (state ? state.aS : 1);
  let a0 = 0, out = 0;
  for (let i = 0; i < N; i++) {
    if (f.w[i] <= 0 || !(f.acid[i] > 0)) continue;
    const dm = dMol(cuts[i].M, cuts[i].sg), De = state ? state.De(stokes(T, muL, dm), dm) : Deff(stokes(T, muL, dm), cat, dm, cat.dpore);
    const a = f.w[i] * f.acid[i];
    a0 += a; out += a * Math.exp(-k * eta(cat.L * Math.sqrt(k * cat.rhoP / 1000 / De)) * (o.wet ?? 1) * tau);
  }
  return { a0, out, x: a0 > 0 ? 1 - out / a0 : 0 };
}

// ---------- calibration 1: the class constants from Ma's batch constants ----------
console.log('== calibration 1: sulfur classes from Ma, Sakanishi, Mochida 1994 (READ: 360 C, 2.9 MPa, 0.1 g catalyst per g oil)');
{
  const f = feed('medium_crude', 5, 7), T = MA.T, rL = rhoT(MA.sg, T), muL = muOf(f, T);
  const HH2 = henry(lamH2(T - 273.15, MA.sg), rL), HH2S = henry(lamH2S(T - 273.15), rL);
  const cH2 = Math.pow((MA.P - MA_VAPOUR) / HH2, ORDER_H2), inh = Math.pow(1 + KH2S(T) * MA_PH2S / HH2S, 2);
  MA_REF = { T, cH2: (MA.P - MA_VAPOUR) / HH2, cS: MA_PH2S / HH2S, base: cH2 / inh };
  const dm = dMol(212, 1.0), De = Deff(stokes(T, muL, dm), MA_CAT, dm, MA_CAT.dpore); // a methyldibenzothiophene
  const etas = [];
  MA.k.forEach((k, g) => {
    const app = k / 60 / MA.ratio / (rL / 1000) * inh / cH2; // on Ma's pellet; the intrinsic constant has app = k eta(k)
    let lo = app, hi = app * 100;
    for (let it = 0; it < 80; it++) { const m = Math.sqrt(lo * hi); if (m * eta(MA_CAT.L * Math.sqrt(m * cH2 / inh * MA_CAT.rhoP / 1000 / De)) > app) hi = m; else lo = m; }
    KG[g] = hi; etas[g] = app / hi;
  });
  LUMP.easy = lump(KG.slice(0, 2), MA.share.slice(0, 2), 0.9); LUMP.hard = lump(KG.slice(2), MA.share.slice(2), 0.99);
  console.log(` groups 1 to 4: 1/min ${MA.k.join(', ')}; intrinsic ${KG.map(k => k.toFixed(3)).join(', ')} (cm3/(g s))(cm3/mol)^${ORDER_H2}; effectiveness on Ma's pellet ${etas.map(e => e.toFixed(2)).join(', ')}`);
  console.log(` two classes: easy ${LUMP.easy.toFixed(3)} (groups 1 and 2, the same time to 90 %), hindered ${LUMP.hard.toFixed(3)} (groups 3 and 4, the same time to 99 %)`);
  // Table 4, mg/kg left after 20 min: [feed, 300, 320, 340, 360, 360 with 0.145 MPa of hydrogen sulfide at the start] (the doubtful 320 C cell of 4-MDBT on CoMo left out)
  const T4 = {
    'DBT, CoMo': [169, 118, 89, 54, 24, 45], 'DBT, NiMo': [169, 118, 93, 55, 30, 55],
    '4-MDBT, CoMo': [209, 188, null, 136, 112, 144], '4-MDBT, NiMo': [209, 182, 157, 131, 109, 150],
    '4,6-DMDBT, CoMo': [146, 129, 116, 96, 89, 109], '4,6-DMDBT, NiMo': [146, 122, 110, 89, 82, 108],
  };
  const temps = [573.15, 593.15, 613.15, 633.15], es = [], ks = [];
  const c1 = MA_PH2S / HH2S, c2 = (0.145 + MA_PH2S) / HH2S;
  for (const [name, r] of Object.entries(T4)) {
    const pts = temps.map((t, n) => r[n + 1] == null ? null : [1 / t, Math.log(Math.log(r[0] / r[n + 1]) / 20)]).filter(Boolean);
    const mx = sum(pts.map(p => p[0])) / pts.length, my = sum(pts.map(p => p[1])) / pts.length;
    const slope = sum(pts.map(p => (p[0] - mx) * (p[1] - my))) / sum(pts.map(p => (p[0] - mx) ** 2));
    es.push(-slope * R / 1000);
    const q = Math.sqrt(Math.log(r[0] / r[5]) / Math.log(r[0] / r[4])); // (1 + K c1) / (1 + K c2)
    ks.push((1 - q) / (q * c2 - c1));
  }
  console.log(` DERIVED from Table 4 (20 min rows, 300 to 360 C, the heating time inside): energies ${es.map(e => e.toFixed(0)).join(', ')} kJ/mol (${Object.keys(T4).join('; ')})`);
  {
    const lift = a => 1 / (a * PROM_D0 + (1 - a) * PROM_H0);
    console.log(` the promoter's lift by class (the best ratio over none): easy ${lift(DIRECT.easy).toFixed(1)} (READ 6 to 10 on dibenzothiophene), hindered ${lift(DIRECT.hindered).toFixed(1)}, refractory ${lift(DIRECT.refractory).toFixed(1)} (READ about 2 on the dimethyl compound)`);
    const lowS = (co, ni) => Math.log(1 - co) / Math.log(1 - ni), v = a => a * PAIRS.Co.dds + (1 - a) * PAIRS.Co.hyd;
    console.log(` cobalt against nickel (READ: Table 3 at 0.06 MPa of hydrogen sulfide; DERIVED from the second-stage conversions at 0.006 MPa): dibenzothiophene ${(0.058 / 0.057).toFixed(2)}; 4-methyl ${(0.018 / 0.020).toFixed(2)} and ${lowS(0.48, 0.72).toFixed(2)}; 4,6-dimethyl ${(0.006 / 0.008).toFixed(2)} and ${lowS(0.25, 0.38).toFixed(2)}. The pair's functions give ${v(DIRECT.easy).toFixed(2)}, ${v(DIRECT.hindered).toFixed(2)}, ${v(DIRECT.refractory).toFixed(2)}`);
  }
  {
    // the one test of the forms in Ma's own data: the rate kept with 0.145 MPa of hydrogen sulfide added, by compound, on nickel
    const K = KH2S(T), keep = hs => Math.pow((1 + hs * K * c1) / (1 + hs * K * c2), 2);
    const rows = [['DBT, NiMo', DIRECT.easy], ['4-MDBT, NiMo', DIRECT.hindered], ['4,6-DMDBT, NiMo', DIRECT.refractory]];
    console.log(` the rate kept on nickel when 0.145 MPa of hydrogen sulfide is added (DERIVED from Table 4's last two columns): ${rows.map(([n]) => (Math.log(T4[n][0] / T4[n][5]) / Math.log(T4[n][0] / T4[n][4])).toFixed(2)).join(', ')} (dibenzothiophene, 4-methyl, 4,6-dimethyl); the law ${keep(1).toFixed(2)} for each (neither power acts at his own hydrogen); the form of 2026-12-11 anchored at the pilot's 10 MPa ${keep(10 / (MA.P - MA_VAPOUR)).toFixed(2)}; by route at 0.35: ${rows.map(([, d]) => (d * keep(1) + (1 - d) * keep(0.35)).toFixed(2)).join(', ')}`);
  }
  console.log(` DERIVED from the rows with hydrogen sulfide added: K = ${ks.map(k => (k / 1000).toFixed(0)).join(', ')} thousand cm3/mol; used ${(KH2S(T) / 1000).toFixed(1)} (Korsten and Hoffmann's on one H2S per sulfur); E used ${(E_S / 1000).toFixed(0)} kJ/mol`);
}

// ---------- check 1: Korsten and Hoffmann's measured points, with nothing fitted ----------
console.log('\n== check 1: Korsten and Hoffmann 1996 pilot, a prediction (READ: NiMo trilobe 1.72 mm, gas oil of 2.00 wt% S boiling 245 to 617 C; points read off Figs. 7, 8, 9, 11, 12 by eye)');
{
  const dist = [[518.15, 626.15, 0.10], [626.15, 738.15, 0.20], [738.15, 797.15, 0.20], [797.15, 824.15, 0.20], [824.15, 856.15, 0.20], [856.15, 890.15, 0.10]];
  const f = distillate('KH gas oil', dist, 0.0200), f2 = distillate('KH second gas oil', dist, 0.023559);
  const pilot = (whsv, phi, T, P, ff) => { // their tube: 0.0572 kg/m2 s at a space velocity of 0.85 (Table 2); bed void and surface tension not printed (FIT)
    const sg = sgOf(ff), rL = rhoT(sg, T), L = whsv * 0.0572 / 0.85, G = L * phi * 0.0899e-3;
    const h = hydro(L, G, rL, muOf(ff, T), P * 1e6 * 0.003 / (R * T), 0.010, 1.72e-3, 0.40);
    const r = hds(ff, REF, { T, P, pH2: P, lhsv: whsv * REF.bulk / (999 * sg), h2oil: phi * 999 * sg / 1000, wet: h.wet });
    return { out: r.out * 1e6, wet: h.wet, eta: r.eta, L };
  };
  const fit = [[4.58, 215, 4600], [4.58, 410, 4000], [4.58, 1090, 3000], [4.58, 2190, 2200], [0.85, 865, 800], [0.85, 1135, 500], [0.85, 2305, 230], [0.9, 1100, 400], [2.3, 1100, 1600], [4.6, 1100, 3200]];
  const err = Math.sqrt(sum(fit.map(([w, p, s]) => Math.log(pilot(w, p, 643.15, 10, f).out / s) ** 2)) / fit.length);
  console.log(` feed on the cuts: ${f.w.map((w, i) => w > 0.005 ? `${cuts[i].id.slice(6)} ${(w * 100).toFixed(0)} %` : null).filter(Boolean).join(', ')}; density ${(sgOf(f) * 999).toFixed(0)} kg/m3 (paper 915)`);
  console.log(` the classes of calibration 1 as they are; wetting by Al-Dahhan and Dudukovic; error of the ten points at 370 C, 10 MPa: a factor ${Math.exp(err).toFixed(2)} in the sulfur left`);
  for (const [w, p, s] of fit) { const r = pilot(w, p, 643.15, 10, f); console.log(`   space velocity ${w.toFixed(2)}, ${String(p).padStart(4)} Nl/kg: model ${r.out.toFixed(0).padStart(5)} mg/kg, paper ${String(s).padStart(4)}; wetting ${r.wet.toFixed(2)} (the paper's eq. 41: ${(1 / (1 + 0.67 * 0.21 / Math.pow(r.L, 1.4))).toFixed(2)})`); }
  {
    // the paper's own constants (k 0.67 with eq. 41, K 70 000 on 0.69 H2S per sulfur) in one first-order lump with gas and liquid at equilibrium
    const own = (whsv, phi) => {
      const T = 643.15, sg = 0.9146, rL = rhoT(sg, T), kapp = 1 / (1 / 0.67 + 0.21 / Math.pow(whsv * 0.0572 / 0.85, 1.4));
      const cH2 = Math.pow(10 / henry(lamH2(370, sg), rL), 0.45), HH2S = henry(lamH2S(370), rL), gas = phi / 22.414, tau = 3.6 * rL / whsv, s0 = 0.02 / 0.032065;
      let x = s0; const n = 2000;
      for (let i = 0; i < n; i++) { const h2s = 0.69 * (s0 - x); x *= Math.exp(-kapp * cH2 / (1 + 70000 * (10 * h2s / (gas + h2s)) / HH2S) ** 2 * tau / n); }
      return x / s0 * 20000;
    };
    console.log(` the paper's own constants in one lump at equilibrium: ${own(4.58, 2190).toFixed(0)} mg/kg where it measures 2200 (space velocity 4.58), ${own(0.85, 1135).toFixed(0)} where it measures 500 (0.85)`);
    // the same feed carrying its cuts' resins and asphaltenes: run after calibration 2, which fits the bound class's constant
    globalThis.khWithResins = () => { const g = distillate('KH gas oil with its cuts\' resins', dist, 0.0200); g.distillate = false; return Math.exp(Math.sqrt(sum(fit.map(([w, q, x]) => Math.log(pilot(w, q, 643.15, 10, g).out / x) ** 2)) / fit.length)); };
  }
  console.log(' pressure (Fig. 7: space velocity 0.90, 1075 Nl/kg)');
  for (const [P, s] of [[5, 650], [10, 480], [20, 300], [30, 275]]) console.log(`   ${String(P).padStart(2)} MPa: model ${pilot(0.9, 1075, 643.15, P, f).out.toFixed(0).padStart(5)} mg/kg, paper ${s}`);
  {
    const sg = sgOf(f), rL = rhoT(sg, 643.15), HH2 = henry(lamH2(370, sg), rL), HH2S = henry(lamH2S(370), rL), nS = 0.02 / 0.032065, y = nS / (1075 / 22.414 + nS);
    console.log(`   the law's variables at these pressures (gas and liquid at equilibrium, the paper's solubilities, eqs. 27 to 29, linear in pressure): dissolved hydrogen ${[5, 10, 20, 30].map(P => (P / HH2 * 1000).toFixed(2)).join(', ')} kmol/m3; dissolved hydrogen sulfide at the outlet ${[5, 10, 20, 30].map(P => (P * y / HH2S * 1000).toFixed(3)).join(', ')} kmol/m3`);
  }
  console.log(' temperature (Fig. 12: a second gas oil of 23 559 mg/kg, space velocity 0.90, 1090 Nl/kg)');
  const tr = [[345, 2900], [365, 1100], [390, 200]].map(([t, s]) => [t, s, pilot(0.9, 1090, t + 273.15, 10, f2).out]);
  for (const [t, s, m] of tr) console.log(`   ${t} C: model ${m.toFixed(0).padStart(5)} mg/kg, paper ${s}`);
  const app = (a, b, k) => Math.log(Math.log(23559 / a[k]) / Math.log(23559 / b[k])) * R / (1 / (b[0] + 273.15) - 1 / (a[0] + 273.15)) / 1000;
  {
    // tests of other forms of the hydrogen and hydrogen sulfide terms; the law is not changed by them
    const fac = v => Math.exp(Math.sqrt(sum(v.map(([m, x]) => Math.log(m / x) ** 2)) / v.length));
    const score = () => {
      const ten = fit.map(([w, q, x]) => [pilot(w, q, 643.15, 10, f).out, x]);
      const pr = [[5, 650], [10, 480], [20, 300], [30, 275]].map(([P, x]) => [pilot(0.9, 1075, 643.15, P, f).out, x]);
      const tt = [[345, 2900], [365, 1100], [390, 200]].map(([t, x]) => [pilot(0.9, 1090, t + 273.15, 10, f2).out, x]);
      return `${fac(ten).toFixed(2)} | ${pr.map(v => v[0].toFixed(0)).join(', ')} | ${tt.map(v => v[0].toFixed(0)).join(', ')} | ${fac([...ten, pr[0], pr[2], pr[3], ...tt]).toFixed(2)} | ${(ten[0][0] / ten[3][0]).toFixed(1)}, ${(ten[4][0] / ten[6][0]).toFixed(1)}`;
    };
    console.log(' the law (first row) and tests of other forms of the hydrogen and hydrogen sulfide terms. Each: the ten points\' factor | 5, 10, 20, 30 MPa (paper 650, 480, 300, 275) | 345, 365, 390 C (paper 2900, 1100, 200) | all sixteen points\' factor | the gas rate\'s effect: sulfur left at the least over the most gas, at space velocity 4.58 and 0.85 (paper 2.1, 3.5)');
    const run = (name, form, set) => { H2FORM = form; if (set) set(); console.log(`   ${name.padEnd(62)} ${score()}`); };
    const fit0 = { ...FIT }; // the rows below move the test form's powers; LAW_N and LAW_M come back after them
    run(`the law: C_H2^${ORDER_H2} / (1 + K C_H2S (C_H2 of Ma / C_H2)^${RATIO_POWER})^2`, 'law');
    run('the form of 2026-12-11: the order 0.25, the ratio\'s power 1', 'fit', () => { FIT.n = 0.25; FIT.m = 1; });
    run('the earlier form: C_H2^0.45 / (1 + K C_H2S)^2', 'earlier');
    run('the order 0.45 with the ratio\'s power 1', 'ratio45');
    run('the same anchored at 10 MPa of hydrogen', 'ratio10');
    for (const hs of [0.5, 0.35, 0]) run(`the earlier form by route: the hydrogenation route at ${hs} of the constant`, 'route', () => { HYD_S = hs; });
    run('the 1996 terms with the law\'s energy, 70 K above their range', 'froment');
    {
      // K0.1, the two powers: n on the dissolved hydrogen, m on the hydrogen ratio in the hydrogen sulfide term (the law has 0.25 and 1, the
      // earlier form 0.45 and 0). Fitted on the pressure row and the seven gas-rate points; the three space-velocity points and the temperature
      // row are held out. Ma's rows with hydrogen sulfide added do not see either power: they are at his own hydrogen.
      const keepN = FIT.n, keepM = FIT.m, rows = [];
      for (const n of [0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.55]) for (const m of [0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.7, 1]) {
        H2FORM = 'fit'; FIT.n = n; FIT.m = m;
        const gs = fit.slice(0, 7).map(([w, q, x]) => [pilot(w, q, 643.15, 10, f).out, x]);
        const pr = [[5, 650], [10, 480], [20, 300], [30, 275]].map(([P, x]) => [pilot(0.9, 1075, 643.15, P, f).out, x]);
        const sv = fit.slice(7).map(([w, q, x]) => [pilot(w, q, 643.15, 10, f).out, x]);
        const tt = [[345, 2900], [365, 1100], [390, 200]].map(([t, x]) => [pilot(0.9, 1090, t + 273.15, 10, f2).out, x]);
        rows.push({ n, m, fitted: fac([...gs, ...pr]), g1: gs[0][0] / gs[3][0], g2: gs[4][0] / gs[6][0], worst: Math.max(...pr.map(([a, x]) => Math.abs(a / x - 1))), pr, sv: fac(sv), tt: fac(tt) });
      }
      const ok = r => r.g1 >= 1.6 && r.g2 >= 1.6 && r.worst <= 0.25;
      rows.sort((a, b) => a.fitted - b.fitted);
      console.log(' K0.1, the two powers (n on the dissolved hydrogen, m on the hydrogen ratio in the hydrogen sulfide term), fitted on the pressure row and the seven gas-rate points; limits: the gas rate\'s effect at least 1.6 twice, the pressure row within 25 %');
      console.log('   n, m | fitted points\' factor | gas rate\'s effect (paper 2.1, 3.5) | pressure row (paper 650, 480, 300, 275), worst miss | held out: space velocity factor, temperature row factor | inside the limits');
      for (const r of rows.filter(ok).slice(0, 8).concat(rows.filter(r => !ok(r)).slice(0, 4))) console.log(`   ${r.n.toFixed(2)}, ${r.m.toFixed(1)} | ${r.fitted.toFixed(3)} | ${r.g1.toFixed(2)}, ${r.g2.toFixed(2)} | ${r.pr.map(v => v[0].toFixed(0)).join(', ')}, ${(r.worst * 100).toFixed(0)} % | ${r.sv.toFixed(2)}, ${r.tt.toFixed(2)} | ${ok(r) ? 'yes' : 'no'}`);
      FIT.n = keepN; FIT.m = keepM;
    }
    H2FORM = DEFAULT_FORM; HYD_S = 0.35; Object.assign(FIT, fit0);
    {
      // K0.4, a cover by function. Gualda 1996, Table 5 (READ): after one hour of coking on a residue in a closed batch, toluene hydrogenation
      // keeps 0.31 to 0.09 of its rate (0.07 after 6 h of a continuous run), thiophene desulfurisation 0.65 to 0.79, cyclohexane isomerisation
      // nothing. This pilot ran lined out on a gas oil; the class constants are Ma's, measured in 20 minutes on a fresh catalyst.
      const keep = REF.fn.hyd, rows = [];
      for (const h of [1, 0.3, 0.07]) { REF.fn.hyd = keep * h; rows.push(`${h}: ${fac(fit.map(([w, q, x]) => [pilot(w, q, 643.15, 10, f).out, x])).toFixed(2)}`); }
      REF.fn.hyd = keep;
      console.log(` K0.4: the ten points' factor with the hydrogenation function at a share of its fresh value: ${rows.join('; ')} (Gualda's table gives 0.31 to 0.07 once the first coke is on)`);
    }
    console.log('   (the last row is not the paper\'s model: its rate coefficients\' own energies are left out, so its temperature column means nothing)');
  }
  console.log(` apparent energy 345 to 390 C: model ${app(tr[2], tr[0], 2).toFixed(0)} kJ/mol, the paper's points ${app(tr[2], tr[0], 1).toFixed(0)} (its own fit 72.5)`);
}

// ---------- check 2: diesel desulfurisation depth against the industrial anchor ----------
console.log('\n== check 2: diesel HDS (medium crude pc05-pc07), a prediction; anchor: 0.55-0.99 wt% S -> 8-14 mg/kg at 335-355 C, LHSV 1.67 (READ)');
{
  const f = feed('medium_crude', 5, 7);
  // typeII: a chelated preparation (CHELATED above)
  const old = pellet({ name: 'reference NiMo, 1.3 mm', shape: 'trilobe', dp: 1.3, ...TEXTURE });
  const plain = pellet({ name: 'designed NiMo', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05 });
  const modern = pellet({ name: 'designed NiMo, type II', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
  console.log(` feed S ${(mix(f, f.sulfur) * 100).toFixed(3)} wt%, hindered share ${(f.w.reduce((x, w, i) => x + w * f.sulfur[i] * hardShare(i), 0) / mix(f, f.sulfur)).toFixed(2)}; 6 MPa, 400 Nm3/m3, fully wetted`);
  for (const cat of [old, plain, modern]) {
    for (const T of [608.15, 618.15, 628.15]) {
      const o = { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400 }, out = m => (hds(f, cat, { ...o, mode: m }).out * 1e6).toFixed(0).padStart(5);
      console.log(` ${cat.name.padEnd(24)} ${(T - 273.15).toFixed(0)} C: S out ${out('two')} mg/kg with two classes, ${out('three')} with three, ${out('four')} with the four groups; sites x${(cat.sites / REF.sites).toFixed(2)}, direct x${cat.fn.dds.toFixed(1)}, hydrogenation x${cat.fn.hyd.toFixed(1)} per site`);
    }
  }
  const o = { T: 618.15, P: 6, pH2: 5, h2oil: 400 };
  console.log(' two and three classes against the four groups at 345 C on the reference catalyst, by depth:');
  for (const l of [8, 4, 1.67, 0.8, 0.4]) console.log(`   LHSV ${l}: ${['two', 'three', 'four'].map(m => (hds(f, old, { ...o, lhsv: l, mode: m }).out * 1e6).toFixed(0)).join(', ')} mg/kg`);
}

// ---------- catalyst life: metals and coke in the pellet over a run ----------
const VM = 0.615; // cm3 of sulfide per g of metal: V2S3 and NiS at 3 g/cm3 (READ, Newson), V:Ni 3:1
const RHOC = 1.0; // g/cm3 of coke (READ: Newson 1.0; 0.75 cited by Richardson 1996; 1.15 +/- 0.2 measured by Gualda 1996)
// The coke (the owner, 2026-12-11: "Higher H2 pressure leads to less coking"; "I'd assume coking is highly relevant to asphaltene"; 2026-12-25:
// "presence of hydrogen should suppress coking, that's the whole point of hydrocracking").
// The held coke, g per g of fresh catalyst = whole layer x (surface / 200)^0.5 x precursors / (1 + r^2); precursors 1 for a residue at 380 C.
// - surface: the square root is a FIT: the measured levels do not tell the power between 0 and 0.5; per surface alone is the worst.
// - feed: saturating in the precursors, the asphaltenes and a share of the resins. READ: Richardson 1996, flat from 8 to 32 % residue in the liquid;
//   Marafi 2001, a vacuum gas oil without asphaltenes 0.71 of a residue; Jiang 2025, a diesel 4.42 wt% of carbon after 12 days at 6.4 MPa: a fifth.
//   The floor is fitted on the diesel, the resins' share on the gas oil, the half point is a FIT: nothing is measured between none and 1.3 wt%.
// - hydrogen (2026-12-25): hydrogen split on the metal sulfide spills over and keeps the ground around it clear, the coke holds the rest:
//   held = whole layer / (1 + r^2), r the dissolved hydrogen times the catalyst's sulfide sites (dispersed and promoted) against COKE_H0. The square is READ
//   (Richardson 1996, eqs. 3 to 6: the cleared area about a crystallite goes with the hydrogen pressure squared); the form with the 1 below it
//   keeps the share above 0. COKE_H0 is fitted in calibration 3 with the two pressure series in. A support alone (no sites) carries the
//   whole layer. The sites' count and not their hydrogenation function: with the function cobalt would clear half of what nickel does, and
//   Toulhoat's cobalt catalyst would carry twice its measured carbon (21 against 9.7; with the sites 11). The fit does not tell the two apart. Before: the hydrogen to the power 0.5, with no bound as it goes to 0, and a term of its own for a weak catalyst.
// - temperature: fitted in calibration 3 on the same points; it stands on the layer, the precursors' condensation.
// - no gain is taken for more sites than the reference catalyst's: none was measured.
// The held coke comes and goes with the conditions. With time on stream coke hardens where it stands and takes sites that hydrogen does not
// give back, only a burn (READ, Laveille 2018: a regeneration gives a type II catalyst back 90 % of its activity after a 53 months' cycle):
//   d(aged)/dt = (1 - aged) COKE_AGE p / (r + COKE_AGE_R0), p the precursors' term at the temperature, r as above.
// COKE_AGE is fitted in calibration 3 on the one read plant rate (0.9 C a month at 5.57 MPa of hydrogen, the same paper); the inverse of the
// hydrogen is taken from the cycles of a design study (20 to 22 months at 700 psig, 33 to 35 at 1100, a power of 1.1: SEARCH EXTRACT, OGJ).
// COKE_AGE_R0 bounds the rate as the hydrogen goes: r at 0.69 MPa, under which a hydrotreating catalyst "cokes too rapidly" (READ, US 4,776,945);
// nothing is measured with none.
const COKE_C = 0.85; // carbon in coke by mass (READ, Gualda: H/C about 1, S/C 0.035 and N/C 0.02 atomic)
const COKE_REF = { T: 653.15, pH2: 12 }, COKE_AHALF = 0.002, COKE_SURFACE = 0.5, COKE_AGE_R0 = 0.06;
let COKE_LAYER = 0.31, COKE_DH = 19e3, COKE_H0 = 0.94, COKE_F0 = 0.22, COKE_RESIN = 0.06, COKE_AGE = 8e-5; // set in calibration 3
// the precursors: the asphaltenes and a share of the resins (a gas oil has resins and no asphaltenes, a diesel neither)
const cokeFeed = (asph, resins) => { const c = asph + COKE_RESIN * resins; return COKE_F0 + (1 - COKE_F0) * c / (c + COKE_AHALF); };
// the coke at which its cover costs COVER of the sites: per surface, whatever the oil (the residue level the law had at 380 C and 12 MPa)
const COKE_COVERED = 0.179, cokeCovered = cat => COKE_COVERED * Math.pow(cat.S / 200, COKE_SURFACE);
function cokeLevel(cat, asph, resins, sg, T, pH2) {
  const hydrogen = (pH2 / henry(lamH2(T - 273.15, sg), rhoT(sg, T))) / (COKE_REF.pH2 / henry(lamH2(COKE_REF.T - 273.15, sg), rhoT(sg, COKE_REF.T))); // dissolved, against the reference
  const clear = Math.min(1, cat.sites / REF.sites) * hydrogen / COKE_H0; // r
  const precursors = cokeFeed(asph, resins) * Math.exp(-COKE_DH / R * (1 / T - 1 / COKE_REF.T));
  return { cEq: COKE_LAYER * Math.pow(cat.S / 200, COKE_SURFACE) * precursors / (1 + clear * clear), aging: COKE_AGE * precursors / (clear + COKE_AGE_R0), clear, precursors, hydrogen };
}
// READ: 0.83 of the 240 h level at 6 h and the rest in 25 to 60 h (Gualda); 0.78 at 6 h (Marafi 2001); 0.65 at 1 h and 0.75 at 12 h (Matsushita 2004)
const FAST = 0.75, TAUSLOW = 60;
// K0.3, the metals' classes. A metal is free (carried by resins, 1.5 nm) or in the asphaltenes (clusters of 5 nm). An asphaltene metal leaves
// only as its asphaltene converts (the reaction asphaltene_conversion: its own constant and energy, fitted in calibration 2 on Alvarez and
// Ancheyta's asphaltene points); it is laid down where the asphaltene converted. The asphaltenes' share of a feed's metals follows the
// feed: ENRICH a / (ENRICH a + r), a and r the mass shares of asphaltenes and resins (FIT; a third of the metals in the clusters is READ on one feed, Pham 2025;
// life). ENRICH is a FIT on that pilot's vanadium points; free nickel reacts R_NI times as fast as free vanadium, a FIT on its nickel points
// (0.06; READ: vanadium 3 to 5 times more reactive, Sato as cited by Tamm: the fit is four to seven times under that); free vanadium's
// constant is a FIT on the one measured life (check 3). LAW_KM, LAW_ENRICH and LAW_RNI pin them for a quick run.
let ENRICH = +(process.env.LAW_ENRICH || 1.26), R_NI = +(process.env.LAW_RNI || 0.05), KA0 = 1e-3, E_A = 150e3;
const GATE = process.env.LAW_GATE !== '0'; // LAW_GATE=0, a test: the asphaltene metals on the free metals' constant (the form before K0.3)
function metalClasses(f) {
  const a = mix(f, f.asphaltenes), r = mix(f, f.resins), inA = a + r > 0 ? ENRICH * a / (ENRICH * a + r) : 0;
  const ni = mix(f, f.nickel), v = mix(f, f.vanadium), xV = v / (ni + v);
  return [{ metal: 'V', share: xV * (1 - inA), d: D_FREE, k: 1 }, { metal: 'Ni', share: (1 - xV) * (1 - inA), d: D_FREE, k: R_NI },
    { metal: 'V', share: xV * inA, d: D_ASPH, k: 1, asph: true }, { metal: 'Ni', share: (1 - xV) * inA, d: D_ASPH, k: R_NI, asph: true }];
}
// the life law's other constants: coke's cover (1 - COVER x coke over its reference level, the ratio at most COVER_CAP), the share of a
// site's activity the metals' deposit takes in the mouth layer (FIT), the least effectiveness a class's shell is counted with, the carriers'
// sizes (READ, Pham 2025), and the temperature limit of a run at one product sulfur (FIT: 420 C, the top of Alvarez and Ancheyta's tests)
const COVER = 0.4, COVER_CAP = 1.5, DEPOSIT_LOSS = 0.7, SHELL_FLOOR = 1e-3, D_FREE = 1.5, D_ASPH = 5.0, LIFE_LIMIT = 693.15;
const E_M = 30 * 4184, T_M = 653.15; // J/mol, the metals' intrinsic energy (READ, Newson: 30 kcal/mol; Alvarez and Ancheyta fit 85 and 99 kJ/mol apparent); kM0 is at 380 C
// LAW_SLICES: the slices a bed's wear is kept in. 1 since 2026-12-12 (the owner: "keep a bed section as bulk when doing simulation"): one state for the bed, as a zone has
// in the game; 20 before. Another value is a test: no fixture is written.
const SLICES = +(process.env.LAW_SLICES || 1);
function life(design, f, o, kM0, hours, classes) {
  // o.hold (K0.3): the sulfur removal to hold; the temperature is raised every 100 h to hold it, to o.Tlimit; the run ends when it cannot
  const cat = pellet(design), n = SLICES, sg = sgOf(f);
  const CLS = classes || metalClasses(f);
  must(o.pH2 > 0, 'a catalyst life needs the hydrogen partial pressure');
  const cRef = cokeCovered(cat);
  let T, rL, muL, cEq, aging, eorT = null;
  const setT = temp => { T = temp; rL = rhoT(sg, T); muL = muOf(f, T); ({ cEq, aging } = cokeLevel(cat, mix(f, f.asphaltenes), mix(f, f.resins), sg, T, o.pH2)); };
  setT(o.T); const cEq0 = cEq, aging0 = aging;
  const oilPerCat = o.lhsv * 999 * sg / cat.bulk; // kg oil per kg catalyst per hour
  const metal0 = mix(f, f.nickel) + mix(f, f.vanadium);
  const vp0 = cat.Vp * (1 - cat.macro);
  const sl = Array.from({ length: n }, () => ({ M: 0, C: FAST * cEq, Mo: 0, fm: null, aged: 0 }));
  const free = s => cat.Vp - s.M * VM - s.C / RHOC; // cm3/g of pores still open: never below zero
  const rows = []; let t = 0, next = 0, eor = null, ref = null, eorS = null, refS = null, eorD = null, aSD = null; const dt = 20, marks = [0, 100, 500, 1000, 2000, 4000, 8000];
  while (t <= hours + 1e-9) {
    const metal = CLS.map(c => metal0 * c.share), k = oilPerCat * n * dt; // k: kg metal per kg catalyst of the slice per kg/kg removed
    const tauSlice = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL) / n; // g s/cm3 per slice
    const states = []; let aLeft = 1;
    for (const s of sl) {
      const vpc = Math.max(1e-6, vp0 - s.C / RHOC); // cm3/g of mesopores left by the coke
      const dc = cat.dpore * Math.sqrt(vpc / vp0);
      const fo = s.fm ?? 1; // the pore mouth layer's share of the pellet: the thinnest shell a class reaches at the start
      const th = Math.min(1, s.Mo * VM / (fo * vpc));
      const ds = dc * Math.sqrt(1 - th);
      const aC = (1 - COVER * Math.min(COVER_CAP, s.C / cRef)) * (1 - s.aged); // sites under the held coke (READ: activity to 60-80 % in 100 h on a residue), and under what has hardened
      const sites = cat.sites * aC * (1 - DEPOSIT_LOSS * th); // deposits keep 30 % of the sites' activity (FIT)
      const kA = KA0 * Math.exp(-E_A / R * (1 / T - 1 / T_M)) * sites;
      const kOf = c => GATE && c.asph ? kA : kM0 * (c.k ?? 1) * Math.exp(-E_M / R * (1 / T - 1 / T_M)) * sites;
      { const DeA = Deff(stokes(T, muL, D_ASPH), cat, D_ASPH, ds), etA = DeA <= 0 ? 0 : eta(cat.L * Math.sqrt(kA * cat.rhoP / 1000 / DeA)); aLeft *= Math.exp(-kA * etA * (o.wet ?? 1) * tauSlice); } // asphaltene conversion: clusters of 5 nm
      const removed = [], fc = [], des = [];
      CLS.forEach((c, q) => {
        const De = Deff(stokes(T, muL, c.d), cat, c.d, ds), act = kOf(c);
        const et = De <= 0 ? 0 : eta(cat.L * Math.sqrt(act * cat.rhoP / 1000 / De));
        fc[q] = Math.min(1, Math.max(SHELL_FLOOR, et)); des[q] = De;
        removed[q] = et <= 0 ? 0 : metal[q] * (1 - Math.exp(-act * et * (o.wet ?? 1) * tauSlice));
      });
      const room = Math.max(0, free(s)) / (VM * k), want = sum(removed); // a deposit needs an open pore volume
      if (want > room) removed.forEach((r, q) => { removed[q] = r * room / want; });
      removed.forEach((r, q) => { metal[q] -= r; });
      // the sulfur's sites under the metals' deposit: the share of the open pore volume the deposit fills, in the whole pellet, and at least the
      // mouth layer's (before 2026-12-12 the mouth layer alone: a catalyst with macropores kept its sulfur removal with its pores full)
      const cov = Math.min(1, Math.max(fo * th, s.M * VM / Math.max(1e-6, cat.Vp - s.C / RHOC)));
      states.push({ s, dc, ds, th, fo, aC, removed, fc, des, aSite: aC * (1 - cov) });
    }
    const xM = 1 - sum(metal) / metal0;
    const part = pick => { const tot = sum(CLS.map(c => pick(c) ? c.share : 0)); return tot > 0 ? 1 - sum(CLS.map((c, q) => pick(c) ? metal[q] : 0)) / (metal0 * tot) : 0; };
    if (ref === null) ref = xM; // the start: the fast coke is in, no metal yet (Newson's 50 h)
    if (eor === null && xM < 0.38 * ref) eor = t; // Newson's end of run: Z = 7, the flux at 1 / sqrt(7) of its start
    const mark = next < marks.length && t >= marks[next] - 1e-9;
    if (mark || Math.round(t) % 100 === 0) {
      const mean = q => states.reduce((x, y) => x + y[q], 0) / n;
      const fM = mean('fo'), dsM = mean('ds'), dcM = mean('dc'), thM = mean('th');
      const st = {
        aS: mean('aSite'),
        De: (Db, dm) => { const a = Deff(Db, cat, dm, dsM), b = Deff(Db, cat, dm, dcM); return a <= 0 ? 1e-30 : 1 / (fM / a + (1 - fM) / b); },
      };
      const at = temp => hds(f, cat, { T: temp, P: o.P, pH2: o.pH2, lhsv: o.lhsv, h2oil: o.h2oil, wet: o.wet }, st);
      let s = at(T);
      if (o.hold) {
        for (let it = 0; it < 12 && s.x < o.hold - 5e-4 && T < o.Tlimit - 1e-9; it++) { // a step from the last temperature, on an apparent 70 kJ/mol
          const need = Math.log(1 - o.hold) / Math.log(1 - Math.max(s.x, 1e-6));
          setT(Math.min(o.Tlimit, 1 / (1 / T - R * Math.log(need) / 70e3))); s = at(T);
        }
        if (eorT === null && s.x < o.hold - 5e-3) { must(T >= o.Tlimit - 1e-6, 'a run ended under its temperature limit'); eorT = t; }
      }
      if (refS === null) refS = s.x;
      if (eorS === null && s.x < 0.5 * refS) eorS = t; // the sulfur's end: its removal at half its start
      // Dautzenberg's point B (READ): the metals' first-order activity at half its start; the sulfur's activity then
      if (eorD === null && Math.log(1 - Math.min(xM, 1 - 1e-12)) > 0.5 * Math.log(1 - Math.min(ref, 1 - 1e-12))) { eorD = t; aSD = Math.log(1 - s.x) / Math.log(1 - refS); }
      if (mark) {
        rows.push({
          t, T, st, xS: s.x, etaS: s.eta, xM, xNi: part(c => c.metal === 'Ni'), xV: part(c => c.metal === 'V'), xA: 1 - aLeft, shares: CLS.map(c => c.share), Mtop: sl[0].M, Mavg: sl.reduce((x, y) => x + y.M, 0) / n, Cavg: sl.reduce((x, y) => x + y.C, 0) / n, aged: sl.reduce((x, y) => x + y.aged, 0) / n,
          dsTop: states[0].ds, fTop: states[0].fo, etaM: states[0].fc.slice(), DeM: states[0].des.slice(), DeS: Deff(stokes(T, muL, D_RESID_S), cat, D_RESID_S, states[0].ds),
        });
        next++;
      }
    }
    for (const q of states) {
      const s2 = q.s;
      if (s2.fm == null) s2.fm = Math.min(...q.fc);
      // each class lays its deposit over its own shell; the mouth layer takes its share of every class
      s2.Mo += q.removed.reduce((x, r, c) => x + r * k * Math.min(1, s2.fm / q.fc[c]), 0);
      s2.M += sum(q.removed) * k;
      s2.C += (Math.min(cEq, s2.C + Math.max(0, free(s2)) * RHOC) - s2.C) * (1 - Math.exp(-dt / TAUSLOW)); // toward the level, or full pores
      s2.aged = 1 - (1 - s2.aged) * Math.exp(-aging * dt);
      must(free(s2) > -1e-9, `deposit and coke exceed the pore volume in ${design.name}`);
    }
    if (o.trace) o.trace.push({ hours: t + dt, metal: sl[0].M, coke: sl[0].C, mouthMetal: sl[0].Mo, aged: sl[0].aged, mouthShare: sl[0].fm, mouthFill: states[0].th, mouthPore: states[0].ds, sitesLeft: states[0].aSite, removed: states[0].removed.slice(), effectiveness: states[0].fc.slice() });
    t += dt;
  }
  return { cat, rows, cEq: cEq0, aging: aging0, eor, eorS, eorD, aSD, eorT, Tend: T };
}
const show = (d, r, hours) => {
  console.log(` ${d.name}: S ${r.cat.S.toFixed(0)} m2/g, bulk ${r.cat.bulk.toFixed(0)} kg/m3, coke level ${(r.cEq * 100).toFixed(1)} wt%, end of run: metals removal at 38 % of its start ${r.eor === null ? 'beyond ' + hours : r.eor} h, sulfur removal at half its start ${r.eorS === null ? 'beyond ' + hours : r.eorS} h`);
  console.log('   hours  HDS %  HDM %  metals top/mean (g per 100 g)  pores filled %  pore mouth nm  mouth layer share');
  for (const x of r.rows) console.log(`   ${String(x.t).padStart(5)}  ${(x.xS * 100).toFixed(1).padStart(5)}  ${(x.xM * 100).toFixed(1).padStart(5)}  ${(x.Mtop * 100).toFixed(1).padStart(6)} / ${(x.Mavg * 100).toFixed(1).padStart(5)}             ${((x.Mavg * VM + x.Cavg / RHOC) / r.cat.Vp * 100).toFixed(0).padStart(5)}          ${x.dsTop.toFixed(1).padStart(5)}        ${x.fTop.toFixed(2)}`);
};
let kM0 = 1e-3;
const bis = (lo, hi, up) => { for (let it = 0; it < 44; it++) { const m = Math.sqrt(lo * hi); if (up(m)) hi = m; else lo = m; } return Math.sqrt(lo * hi); };

if (process.env.LAW_STOP === '2') process.exit(0); // a quick run: the sulfur law's calibration and checks 1 and 2 only
// ---------- calibration 2: the residue's sulfur on Alvarez and Ancheyta's measured points ----------
console.log('\n== calibration 2: Alvarez and Ancheyta 2008 pilot (READ: atmospheric residue of 5.74 wt% S, 9.81 MPa, 891 Nm3/m3, 3.5 m of bed; points read off Fig. 5 by eye)');
{
  // the three catalysts' properties are not printed: one balanced residue catalyst stands for the bed (FIT), with its first coke on
  const cat = { name: 'residue catalyst', shape: 'trilobe', dp: 1.3, Vp: 0.65, dpore: 14, macro: 0, MoO3: 0.10, prom: 0.025 };
  const f = feed('heavy_crude', 8, 12); { const s0 = mix(f, f.sulfur); f.sulfur = f.sulfur.map(x => x * 0.0574 / s0); }
  const pts = { 380: [3.78, 3.32, 2.62, 1.38], 400: [2.87, 2.35, 1.62, 0.60], 420: [1.92, 1.38, 0.82, 0.22] }, lhsvs = [1.0, 0.75, 0.5, 0.25];
  // READ off Fig. 5: nickel (of 102 mg/kg), vanadium (of 620) and asphaltenes (of 21.77 wt%) left at LHSV 1, 0.75, 0.5, 0.25
  const NI = { 380: [89, 89, 74, 51], 400: [80, 72, 64, 34], 420: [69, 62, 45, 12] }, VA = { 380: [372, 322, 295, 152], 400: [265, 230, 197, 82], 420: [216, 178, 101, 32] };
  const AS = { 380: [19.4, 18.3, 16.8, 12.2], 400: [16.5, 15.1, 13.2, 6.6], 420: [13.7, 10.9, 8.5, 2.2] };
  { const ni = mix(f, f.nickel), v = mix(f, f.vanadium); f.nickel = f.nickel.map(x => x * 102e-6 / ni); f.vanadium = f.vanadium.map(x => x * 620e-6 / v); } // the paper's metals on the cuts
  const run = (tc, lhsv) => {
    const T = tc + 273.15, sg = sgOf(f), pl = pellet(cat), L = lhsv * 999 * sg * 3.5 / 3600, G = L * 891 * 0.0899 / (999 * sg);
    const h = hydro(L, G, rhoT(sg, T), muOf(f, T), 9.81e6 * 0.003 / (R * T), 0.012, 6 * pl.L, pl.void);
    const r = life(cat, f, { T, P: 9.81, pH2: 9.5, lhsv, h2oil: 891, wet: h.wet }, kM0, 0).rows[0];
    return { s: 5.74 * (1 - r.xS), xM: r.xM, xNi: r.xNi, xV: r.xV, xA: r.xA, wet: h.wet };
  };
  const err = () => Math.sqrt(sum(Object.entries(pts).flatMap(([t, row]) => row.map((s, n) => Math.log(run(+t, lhsvs[n]).s / s) ** 2))) / 12);
  let best = [1e9, 0, 0]; const caps = [];
  for (const cap of SHARE_RULE ? [0] : [0.05, 0.1, 0.15, 0.2, 0.3, 0.45, 0.7]) { let b = [1e9, 0]; for (let a = Math.log(1e-4); a <= Math.log(1); a += 0.05) { BOUND_CAP = cap; K_BOUND = Math.exp(a); const e = err(); if (e < b[0]) b = [e, K_BOUND]; } caps.push(`${cap}: ${Math.exp(b[0]).toFixed(2)}`); if (SHARE_RULE || cap === 0.2) best = [b[0], b[1], cap]; }
  K_BOUND = best[1]; BOUND_CAP = best[2];
  if (!SHARE_RULE) console.log(` the capacity, kg of sulfur per kg of resins and asphaltenes: error of the twelve points by value ${caps.join("; ")}; taken ${BOUND_CAP}, a stated fit: the points do not tell the values from 0.15 up apart`);
  console.log(` feed: the heavy crude's atmospheric residue (pc08-pc12) with its sulfur set to 5.74 wt%: asphaltenes ${(mix(f, f.asphaltenes) * 100).toFixed(1)} wt% (paper 21.8), ${(sum(f.w.slice(9)) * 100).toFixed(0)} % in pc10 and heavier (paper 65 % above 538 C)`);
  console.log(` check 1's gas oil, if it carried its cuts' resins and asphaltenes (a residue's cuts, not a distillate), with this constant: a factor ${(() => { const k = K_BOUND; K_BOUND = best[1]; const v = globalThis.khWithResins(); K_BOUND = k; return v; })().toFixed(2)} on the ten points`);
  console.log(` bound in resins and asphaltenes: ${(f.w.reduce((x, w, i) => x + w * f.sulfur[i] * boundShare(f, i), 0) / mix(f, f.sulfur) * 100).toFixed(0)} % of the feed's sulfur; fitted constant ${K_BOUND.toFixed(4)} at 360 C (the refractory group ${KG[3].toFixed(3)}); error of the twelve points: a factor ${Math.exp(best[0]).toFixed(2)} in the sulfur left`);
  for (const [t, row] of Object.entries(pts)) console.log(`   ${t} C, LHSV ${lhsvs.join(', ')}: model ${row.map((s, n) => run(+t, lhsvs[n]).s.toFixed(2)).join(', ')} wt%; paper ${row.map(x => x.toFixed(2)).join(', ')}; wetting ${lhsvs.map(l => run(+t, l).wet.toFixed(2)).join(', ')}`);
  {
    // asphaltene conversion (K0.3): its constant and energy on the twelve asphaltene points (it does not depend on the metals' constants)
    const errA = () => Math.sqrt(sum(Object.entries(AS).flatMap(([t, row]) => row.map((a, n) => ((1 - run(+t, lhsvs[n]).xA) - a / 21.77) ** 2))) / 12);
    let bestA = [1e9, 0, 0];
    for (const e of [80e3, 100e3, 120e3, 140e3, 160e3, 180e3, 200e3, 230e3, 260e3]) for (let a = Math.log(1e-6); a <= Math.log(1e2); a += 0.25) { E_A = e; KA0 = Math.exp(a); const x = errA(); if (x < bestA[0]) bestA = [x, KA0, e]; }
    KA0 = bestA[1]; E_A = bestA[2];
    console.log(` asphaltene conversion fitted on the twelve asphaltene points: constant ${KA0.toExponential(2)} at 380 C, ${(E_A / 1000).toFixed(0)} kJ/mol; error ${(bestA[0] * 100).toFixed(1)} points of the share left`);
    for (const [t, row] of Object.entries(AS)) console.log(`   ${t} C, LHSV ${lhsvs.join(', ')}: asphaltenes left, model ${lhsvs.map(l => ((1 - run(+t, l).xA) * 21.77).toFixed(1)).join(', ')} wt%; paper ${row.join(', ')}`);
  }
  const errOf = (pts, feed0, key) => Math.sqrt(sum(Object.entries(pts).flatMap(([t, row]) => row.map((x, n) => ((1 - run(+t, lhsvs[n])[key]) - x / feed0) ** 2))) / 12);
  {
    // nitrogen removal (K0 addendum): its constant on the twelve nitrogen points (READ off Fig. 5: mg/kg left of 5960 at LHSV 1, 0.75, 0.5, 0.25)
    const NN = { 380: [4600, 4600, 4100, 3400], 400: [4000, 3900, 3700, 2200], 420: [3700, 3000, 2600, 1520] };
    { const n0 = mix(f, f.nitrogen); f.nitrogen = f.nitrogen.map(x => x * 5960e-6 / n0); }
    const pl = pellet(cat), sg = sgOf(f);
    const cases = Object.keys(NN).flatMap(t => lhsvs.map((lhsv, n) => { const T = +t + 273.15, L = lhsv * 999 * sg * 3.5 / 3600, G = L * 891 * 0.0899 / (999 * sg); const h = hydro(L, G, rhoT(sg, T), muOf(f, T), 9.81e6 * 0.003 / (R * T), 0.012, 6 * pl.L, pl.void); const o = { T, P: 9.81, pH2: 9.5, lhsv, h2oil: 891, wet: h.wet }; return { t, n, o, st: life(cat, f, o, kM0, 0).rows[0].st, left: NN[t][n] / 5960 }; }));
    const errN = () => Math.sqrt(sum(cases.map(c => Math.log((1 - hdn(f, pl, c.o, c.st).x) / c.left) ** 2)) / cases.length);
    {
      // the free class on a distillate (READ, Yao 2012, Table 3: a light cycle oil of 495.6 mg/kg nitrogen and 1.30 wt% sulfur, a batch at 648 K and 8.96 MPa on three
      // nickel-molybdenum catalysts: nitrogen left 2.94, 3.85, 4.79 %, sulfur left 7.58, 5.03, 6.05 %; the time is not printed, so the ratio of ln(left) is the anchor:
      // 1.37, 1.09, 1.08, mean 1.18). The stand-in: the medium crude's pc04 to pc07 as a distillate with that sulfur and nitrogen, on the reference catalyst, with the
      // autoclave's gas as the gas rate (1.25 mol of hydrogen per 0.2 kg of oil: 129 Nm3/m3); the plug's time is set so that 6.22 % of the sulfur is left.
      const lco = feed('medium_crude', 4, 7); lco.distillate = true;
      { const s0 = mix(lco, lco.sulfur), n0 = mix(lco, lco.nitrogen); lco.sulfur = lco.sulfur.map(x => x * 0.013 / s0); lco.nitrogen = lco.nitrogen.map(x => x * 495.6e-6 / n0); }
      const ref = pellet({ name: 'reference NiMo, 1.3 mm', shape: 'trilobe', dp: 1.3, ...TEXTURE }), oY = { T: 648.15, P: 8.96, pH2: 8.4, h2oil: 129, mode: 'four' };
      const lhsvY = bis(0.01, 100, l => hds(lco, ref, { ...oY, lhsv: l }).x < 1 - 0.0622), target = Math.exp(1.18 * Math.log(0.0622));
      K_NF = bis(1e-6, 100, k => { K_NF = k; return 1 - hdn(lco, ref, { ...oY, lhsv: lhsvY }).x < target; });
      console.log(` nitrogen removal, the free class set on Yao's light cycle oil (ln of nitrogen left 1.18 times that of sulfur left, at 6.2 % of the sulfur left): constant ${K_NF.toExponential(3)} cm3/(g s) at 360 C on the reference sites; the stand-in reaches that sulfur at LHSV ${lhsvY.toFixed(2)} and leaves ${(target * 100).toFixed(1)} % of the nitrogen (read 2.9, 3.9, 4.8 %)`);
    }
    let bestN = [1e9, 0, 0]; const capsN = [];
    for (const cap of [0.004, 0.006, 0.008, 0.01, 0.0125, 0.02]) { let b = [1e9, 0]; N_CAP = cap; for (let a = Math.log(1e-7); a <= Math.log(1); a += 0.02) { K_NB = Math.exp(a); const e = errN(); if (e < b[0]) b = [e, K_NB]; } capsN.push(`${cap}: ${Math.exp(b[0]).toFixed(2)}`); if (cap === 0.02) bestN = [b[0], b[1], cap]; }
    K_NB = bestN[1]; N_CAP = bestN[2];
    console.log(` the nitrogen the resins and asphaltenes hold, kg per kg of them: error of the twelve points by value ${capsN.join('; ')}; taken ${N_CAP}, a stated fit: the points say only that nearly all of this feed's nitrogen is bound`);
    console.log(` nitrogen removal, the bound class fitted on the twelve nitrogen points: constant ${K_NB.toExponential(3)} cm3/(g s) at 360 C on the reference sites (105 kJ/mol, first order in the dissolved hydrogen); error a factor ${Math.exp(bestN[0]).toFixed(2)} in the nitrogen left; ${(f.w.reduce((x, w, i) => x + w * f.nitrogen[i] * boundNitrogen(f, i), 0) / mix(f, f.nitrogen) * 100).toFixed(0)} % of the feed's nitrogen is bound`);
    for (const t of Object.keys(NN)) console.log(`   ${t} C, LHSV ${lhsvs.join(', ')}: nitrogen left, model ${cases.filter(c => c.t === t).map(c => ((1 - hdn(f, pl, c.o, c.st).x) * 5960).toFixed(0)).join(', ')} mg/kg; paper ${NN[t].join(', ')}`);
    {
      const d = feed('medium_crude', 5, 7), o = { P: 6, pH2: 5, lhsv: 1.67, h2oil: 400, mode: 'four' };
      const ref = pellet({ name: 'reference NiMo, 1.3 mm', shape: 'trilobe', dp: 1.3, ...TEXTURE }), che = pellet({ name: 'designed NiMo, type II', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 }), co = pellet({ name: 'cobalt', shape: 'trilobe', dp: 1.3, ...TEXTURE, pair: 'Co' });
      const hard = (c, T) => { const arr = Math.exp(-E_S / R * (1 / T - 1 / MA.T)), [pS, pT] = press(T, o.pH2 / henry(lamH2(T - 273.15, sgOf(d)), rhoT(sgOf(d), T)), 0, c.fn.kH2S, 0); return KG[2] * arr * c.sites / REF.sites * (DIRECT.hindered * c.fn.dds * pS + (1 - DIRECT.hindered) * c.fn.hyd * pT); };
      const kN = (c, T) => K_NF * Math.exp(-E_N / R * (1 / T - 1 / MA.T)) * Math.pow(o.pH2 / henry(lamH2(T - 273.15, sgOf(d)), rhoT(sgOf(d), T)) / MA_REF.cH2, ORDER_N) * c.sites / REF.sites * c.fn.hyd;
      console.log(` the medium crude's diesel (${(mix(d, d.nitrogen) * 1e6).toFixed(0)} mg/kg of nitrogen; 6 MPa, LHSV 1.67) with these constants, nitrogen removed at 335, 345, 355 C: ${[['reference', ref], ['chelated nickel', che], ['cobalt', co]].map(([n, c]) => `${n} ${[608.15, 618.15, 628.15].map(T => (hdn(d, c, { ...o, T }).x * 100).toFixed(0)).join(', ')} %`).join('; ')}`);
      console.log(`   the free nitrogen's constant over the hindered sulfur group's, with no hydrogen sulfide, at 345 C: reference ${(kN(ref, 618.15) / hard(ref, 618.15)).toFixed(2)}, chelated nickel ${(kN(che, 618.15) / hard(che, 618.15)).toFixed(2)}`);
    }
    { const c = cases.find(c => c.t === '400' && c.n === 2), xs = run(400, 0.5); console.log(`   nitrogen against sulfur at 400 C, LHSV 0.5, as the ratio of ln(left): model ${(Math.log(1 - hdn(f, pl, c.o, c.st).x) / Math.log(xs.s / 5.74)).toFixed(2)}, measured ${(Math.log(3700 / 5960) / Math.log(1.62 / 5.74)).toFixed(2)}; read on another residue and catalyst (Zhao 2020, autoclave, 390 C, 11 MPa, no phosphorus: 47.1 % against 56.9 %): ${(Math.log(1 - 0.471) / Math.log(1 - 0.569)).toFixed(2)}`); }
  }
  {
    // K0.7: the bed cut in two at its middle, the second half knowing the stream's tags only, against the bed in one piece
    const two = (tc, lhsv, memory) => { const T = tc + 273.15, sg = sgOf(f), pl = pellet(cat), L = lhsv * 999 * sg * 3.5 / 3600, G = L * 891 * 0.0899 / (999 * sg); const h = hydro(L, G, rhoT(sg, T), muOf(f, T), 9.81e6 * 0.003 / (R * T), 0.012, 6 * pl.L, pl.void); return hds(f, pl, { T, P: 9.81, pH2: 9.5, lhsv, h2oil: 891, wet: h.wet, memory }).out * 100; };
    const worst = m => Math.max(...[380, 400, 420].flatMap(t => lhsvs.map(l => Math.abs(Math.log(two(t, l, m) / two(t, l))))));
    console.log(` K0.7, the bed cut in two against the bed in one piece (sulfur left, wt%, at 400 C, LHSV ${lhsvs.join(', ')}): one piece ${lhsvs.map(l => two(400, l).toFixed(2)).join(', ')}; the capacity fills first ${lhsvs.map(l => two(400, l, 'capacity').toFixed(2)).join(', ')} (worst of the twelve cases a factor ${Math.exp(worst('capacity')).toFixed(2)}); every class by its fresh share ${lhsvs.map(l => two(400, l, 'fresh').toFixed(2)).join(', ')} (worst ${Math.exp(worst('fresh')).toFixed(2)})`);
    const full = (tc, lhsv) => life(cat, f, { T: tc + 273.15, P: 9.81, pH2: 9.5, lhsv, h2oil: 891, wet: 1 }, kM0, 0).rows[0];
    globalThis.alvarezPlant = () => { const a = full(380, 0.25), b = run(380, 0.25); console.log(`   their plant case (380 C, LHSV 0.25, wetted whole) against their pilot, removed %: sulfur ${(a.xS * 100).toFixed(0)} against ${((1 - b.s / 5.74) * 100).toFixed(0)} (their simulation 88 against the measured 76); nickel ${(a.xNi * 100).toFixed(0)} against ${(b.xNi * 100).toFixed(0)} (65 against 47); vanadium ${(a.xV * 100).toFixed(0)} against ${(b.xV * 100).toFixed(0)} (85 against 76); asphaltenes ${(a.xA * 100).toFixed(0)} against ${(b.xA * 100).toFixed(0)} (59 against 43)`); };
  }
  globalThis.alvarez = { errNi: () => errOf(NI, 102, 'xNi'), errV: () => errOf(VA, 620, 'xV') };
  globalThis.alvarezMetals = () => {
    for (const [t, row] of Object.entries(NI)) console.log(`   ${t} C, LHSV ${lhsvs.join(', ')}: nickel removed, model ${lhsvs.map(l => (run(+t, l).xNi * 100).toFixed(0)).join(', ')} %; paper ${row.map(x => ((1 - x / 102) * 100).toFixed(0)).join(', ')} | vanadium, model ${lhsvs.map(l => (run(+t, l).xV * 100).toFixed(0)).join(', ')} %; paper ${VA[t].map(x => ((1 - x / 620) * 100).toFixed(0)).join(', ')}`);
    console.log(`   errors: nickel ${(errOf(NI, 102, 'xNi') * 100).toFixed(0)} points of removal, vanadium ${(errOf(VA, 620, 'xV') * 100).toFixed(0)} (limit 15); the asphaltenes hold ${(sum(run(380, 0.5) && life(cat, f, { T: 653.15, P: 9.81, pH2: 9.5, lhsv: 0.5, h2oil: 891 }, kM0, 0).rows[0].shares.slice(2)) * 100).toFixed(0)} % of this feed's metals`);
  };
}

// ---------- check 2b (K0.2, K0.6): the hydrogen a diesel takes and the heat it gives ----------
console.log('\n== check 2b: the hydrogen a diesel takes (medium crude pc05-pc07, 6 MPa, 5 MPa of hydrogen, LHSV 1.67) and its adiabatic rise; anchors: a plant\'s bed 14 K hotter at its fourth ring, near the exit, than at its first, near the entrance, on feeds of 0.55 to 0.99 wt% sulfur at 335 to 355 C (READ, Petras 2025; catalyst, pressure, gas rate and hydrogen use not printed; heavy diesel in general 400 to 1100 Nm3/m3 of gas); 35 to 120 Nm3/m3 of hydrogen on a diesel (RECALLED)');
{
  const f = feed('medium_crude', 5, 7), sg = sgOf(f), nm3 = mol => mol * 0.022414 * 999 * sg;
  console.log(` aromatic share of the carbon and capacity by cut (mol of hydrogen per kg): ${cuts.map((c, i) => `${c.id.slice(6)} ${aromatic(i).fa.toFixed(2)}, ${satCapacity(i).toFixed(1)}`).join('; ')}`);
  console.log(` the share that can be saturated at equilibrium, at 2, 4, 6, 10, 15 MPa of hydrogen: ${[320, 345, 370, 390, 410, 430].map(t => `${t} C ${[2, 4, 6, 10, 15].map(q => satEq(t + 273.15, q).toFixed(2)).join(', ')}`).join('; ')}`);
  const old = pellet({ name: 'reference NiMo, 1.3 mm', shape: 'trilobe', dp: 1.3, ...TEXTURE });
  const modern = pellet({ name: 'designed NiMo, type II', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
  { // the constant: the reference catalyst goes SAT.share of the way at its point
    const at = { T: SAT.T0, P: 6, pH2: SAT.p0, lhsv: SAT.lhsv0 };
    let lo = 0, hi = 1000;
    for (let it = 0; it < 60; it++) { SAT.k = (lo + hi) / 2; const a = saturation(f, REF, at); if (a.y / a.eq < SAT.share) lo = SAT.k; else hi = SAT.k; }
    const a = saturation(f, REF, at), fine = saturation(f, REF, at, 4000);
    must(Math.abs(a.y / a.eq - SAT.share) < 1e-9 && Math.abs(fine.y / a.y - 1) < 1e-3, 'the saturation constant did not close');
    console.log(` saturation's constant ${SAT.k.toFixed(4)} 1/h on free sites, at ${satRho().toFixed(4)} kg/L; the sites free at the bed's top and bottom ${a.free.map(x => x.toFixed(4)).join(', ')}; ten times the steps moves the share by ${((fine.y / a.y - 1) * 1e6).toFixed(0)} ppm`);
  }
  const nN = mix(f, f.nitrogen) / 0.014007;
  const cobalt = pellet({ name: 'reference texture, cobalt', shape: 'trilobe', dp: 1.3, ...TEXTURE, pair: 'Co' });
  for (const cat of [cobalt, old, modern]) for (const T of cat === cobalt ? [618.15] : [618.15, 648.15, 678.15]) {
    const o = { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400, mode: 'four' }, r = hds(f, cat, o), a = saturation(f, cat, o);
    const sulfur = r.h2, removed = (r.s0 - r.out) / 0.032065, total = sulfur + 6 * nN + a.h2;
    const heat = 60.4e3 * sulfur + 64.9e3 * 6 * nN + SAT.dH * a.h2; // J per kg of oil (READ per mol of hydrogen: 60.4 sulfur, 64.85 nitrogen)
    const rise = gas => heat / (2900 + gas / 0.022414 / (999 * sg) * 29.3); // liquid 2.9 kJ/kg K (FIT; the engine's in the build), hydrogen 29.3 J/mol K
    console.log(` ${cat.name.padEnd(24)} ${(T - 273.15).toFixed(0)} C: sulfur ${nm3(sulfur).toFixed(0)} Nm3/m3 (${(sulfur / removed).toFixed(2)} per atom), nitrogen if all leaves ${nm3(6 * nN).toFixed(0)}, saturation ${nm3(a.h2).toFixed(0)} (${(a.y * 100).toFixed(0)} % of the aromatic carbon, equilibrium ${(a.eq * 100).toFixed(0)} %); total ${nm3(total).toFixed(0)} Nm3/m3 = ${(total * 0.2016).toFixed(2)} wt%; rise ${rise(400).toFixed(0)} K at 400 Nm3/m3 of gas, ${rise(1100).toFixed(0)} K at 1100`);
  }
  const v = feed('medium_crude', 8, 9), r = feed('heavy_crude', 10, 12);
  console.log(` capacity of the medium crude's diesel ${nm3(f.w.reduce((x, w, i) => x + w * satCapacity(i), 0)).toFixed(0)} Nm3/m3, of its vacuum gas oil ${(v.w.reduce((x, w, i) => x + w * satCapacity(i), 0) * 0.022414 * 999 * sgOf(v)).toFixed(0)}, of the heavy crude's vacuum residue ${(r.w.reduce((x, w, i) => x + w * satCapacity(i), 0) * 0.022414 * 999 * sgOf(r)).toFixed(0)}`);
}
if (process.env.LAW_STOP === '2b') process.exit(0);

// ---------- calibration 3: the coke level on measured levels ----------
console.log('\n== calibration 3: the coke level on measured levels (carbon on washed used catalysts, g per 100 g of fresh catalyst)');
{
  // the catalysts by their printed surface, pore volume and oxides; total pressure is taken as the hydrogen's, as at the reference
  const cat = (S, Vp, MoO3, prom) => pellet({ shape: 'trilobe', dp: 1.3, Vp, dpore: 4000 * Vp / S, macro: 0, MoO3, prom });
  const fresh = c => c / (100 - c) * 100; // from wt% of the used catalyst
  // Matsushita's Table 5 is headed C (wt%) and its Fig. 5 prints the same values as g per 100 g of fresh catalyst: the figure's basis is taken;
  // COKE_MATSUSHITA=used reads them as wt% of the used catalyst instead
  const mb = process.env.COKE_MATSUSHITA === 'used' ? fresh : c => c;
  const gualda = cat(115, 0.95, 0.126, 0.025), rich = cat(317, 0.57, 0.125, 0.035), hdm = cat(175, 0.45, 0.0375, 0), hds = cat(225, 0.65, 0.12, 0.032), marafi = cat(300, 0.68, 0.132, 0.040), jiang = pellet({ shape: 'trilobe', dp: 1.3, Vp: 0.5, dpore: 10, macro: 0, MoO3: 0.15, prom: 0.035, pair: 'Co' });
  // READ: name, catalyst, asphaltenes of the feed, specific gravity, C, MPa, carbon. Richardson prints no asphaltenes (a bitumen: taken as 10 wt%);
  // Matsushita prints no density (taken as 0.97) and gives g per 100 g of fresh catalyst; Marafi's runs are at 380 and 400 C (390 taken).
  // the resins (the last number): Gualda's READ; the gas oil's are the medium crude's vacuum gas oil's; none stated for the others (their asphaltenes set the term)
  const vgo = feed('medium_crude', 8, 9), vgoResins = mix(vgo, vgo.resins);
  const cases = [
    ['Gualda 1996, Safaniya atmospheric residue, 8 MPa, 380 C, 240 h', gualda, 0.072, 0.977, 380, 8, fresh(13.7), 0.051],
    ['Richardson 1996, Athabasca bitumen, 13.8 MPa, 430 C, stirred reactor', rich, 0.10, 1.008, 430, 13.8, fresh(13.8), 0],
    ...[[360, 19.09], [380, 21.93], [400, 24.02], [420, 28.11]].map(([t, c]) => [`Matsushita 2004b, molybdenum catalyst, 12 MPa, ${t} C, 120 h`, hdm, 0.036, 0.97, t, 12, mb(c), 0]),
    ...[[360, 14.93], [380, 18.04], [420, 22.35]].map(([t, c]) => [`Matsushita 2004b, nickel-molybdenum catalyst, 12 MPa, ${t} C, 120 h`, hds, 0.036, 0.97, t, 12, mb(c), 0]),
    ['Marafi 2001, atmospheric residue of 1.3 wt% asphaltenes, 8 MPa, 24 h', marafi, 0.013, 0.9304, 390, 8, fresh(23), 0],
    ['Marafi 2001, vacuum gas oil with no asphaltenes, 8 MPa, 24 h', marafi, 0, 0.904, 390, 8, fresh(17.5), vgoResins],
    // Jiang and others 2025, ACS Omega 10, 30501, section 6.1 (READ): a diesel with a fifth of cycle oil on cobalt-molybdenum; its surface is not printed (200 taken)
    ['Jiang 2025, diesel with cycle oil, 6.4 MPa, 355 C, 288 h', jiang, 0, 0.8626, 355, 6.4, fresh(4.42), 0],
  ];
  const at = (c, T, P) => cokeLevel(c[1], c[2], c[7], c[3], T + 273.15, P).cEq * COKE_C * 100, model = c => at(c, c[4], c[5]);
  const residues = cases.slice(0, -2), gasOil = cases[cases.length - 2], diesel = cases[cases.length - 1];
  // READ: carbon against pressure on one catalyst and feed, wt% of the used catalyst: Gualda's batch at 390 C (Table 3), Richardson's stirred reactor at 430 C (Table 3, runs 2 to 7)
  const series = [
    [cases[0], 390, [[2, 10.10], [3, 9.75], [5, 8.00], [7, 6.90], [9, 6.65], [11, 5.25], [12, 5.20], [13, 4.95], [15, 4.00]]],
    [cases[1], 430, [[6.9, 17.5], [8.3, 16.4], [10.3, 16.7], [11.7, 14.8], [13.8, 12.8], [15.2, 11.3]]],
  ];
  const spread = logs => { const m = sum(logs) / logs.length; return sum(logs.map(x => (x - m) ** 2)); };
  const bySeries = ([c, T, points]) => points.map(([P, x]) => Math.log(fresh(x) / at(c, T, P)));
  const miss = () => spread(residues.map(c => Math.log(c[6] / model(c)))) + sum(series.map(s => spread(bySeries(s))));
  // hydrogen's half point and the temperature term: least squares on the ten residue levels (one level free) and the two series (a level each free)
  const golden = (lo, hi, f) => { const g = (Math.sqrt(5) - 1) / 2; let a = lo, b = hi; for (let it = 0; it < 40; it++) { const x = b - g * (b - a), y = a + g * (b - a); if (f(x) < f(y)) b = y; else a = x; } return (a + b) / 2; };
  const fitShape = () => { for (let round = 0; round < 12; round++) { COKE_H0 = golden(0.2, 4, x => { COKE_H0 = x; return miss(); }); COKE_DH = golden(0, 80e3, x => { COKE_DH = x; return miss(); }); } };
  const fitLevels = () => {
    for (let round = 0; round < 15; round++) {
      COKE_LAYER = COKE_LAYER * Math.exp(sum(residues.map(c => Math.log(c[6] / model(c)))) / residues.length);
      COKE_F0 = COKE_F0 * diesel[6] / model(diesel);
      COKE_RESIN = bis(1e-4, 1, x => { COKE_RESIN = x; return model(gasOil) > gasOil[6]; });
    }
  };
  for (let round = 0; round < 4; round++) { fitShape(); fitLevels(); }
  globalThis.cokeCases = cases;
  const factor = (x, n) => Math.exp(Math.sqrt(x / n)).toFixed(2);
  console.log(` the held coke: a whole layer of ${(COKE_LAYER * 100).toFixed(1)} g of coke per 100 g of catalyst of 200 m2/g on a residue at 380 C, half of it cleared by ${COKE_H0.toFixed(3)} of the hydrogen dissolved at 12 MPa on the reference catalyst; temperature term ${(COKE_DH / 1000).toFixed(1)} kJ/mol (Toulhoat's model 20.9)`);
  console.log(`   errors, factors: the ten residue levels ${factor(spread(residues.map(c => Math.log(c[6] / model(c)))), residues.length)}, Gualda's nine pressures ${factor(spread(bySeries(series[0])), 9)}, Richardson's six ${factor(spread(bySeries(series[1])), 6)} (the power law before: 1.15, 1.09, 1.08 with a term more)`);
  console.log(`   precursors: ${COKE_F0.toFixed(3)} with none (the diesel), a resin counts ${COKE_RESIN.toFixed(3)} of an asphaltene (the gas oil's ${(vgoResins * 100).toFixed(1)} wt%)`);
  for (const c of cases) { const o = cokeLevel(c[1], c[2], c[7], c[3], c[4] + 273.15, c[5]); console.log(`   ${c[0].padEnd(72)} ${c[1].S.toFixed(0).padStart(3)} m2/g, cleared ${(o.clear ** 2 / (1 + o.clear ** 2)).toFixed(2)}: measured ${c[6].toFixed(1)}, model ${model(c).toFixed(1)}; per m2: ${(c[6] / c[1].S * 10).toFixed(2)} mg`); }
  { // what the held coke costs: READ, Gualda's Table 5: thiophene's first-order constant against the tested fresh catalyst's, by the carbon before the test
    const points = [[4.0, 0.759], [5.0, 0.790], [6.7, 0.675], [8.0, 0.734], [10.1, 0.654], [11.4, 0.732]], cover = c => 1 - COVER * Math.min(COVER_CAP, fresh(c) / 100 / COKE_C / cokeCovered(gualda));
    console.log(`   its cost to the desulfurisation sites (Gualda, Table 5; not fitted), carbon ${points.map(p => p[0]).join(', ')} wt%: measured ${points.map(p => p[1].toFixed(2)).join(', ')}, model ${points.map(p => cover(p[0]).toFixed(2)).join(', ')}: a factor ${factor(sum(points.map(([c, x]) => Math.log(x / cover(c)) ** 2)), points.length)}`);
  }
  { // the hardening: READ, Laveille 2018 (Oil Gas Sci. Technol. 73, 59): a gas oil to 10 mg/kg on a type II cobalt-molybdenum catalyst, 5.57 MPa of hydrogen, 0.9 C a month, 53 months
    const T = 273.15 + 365, sg = 0.86, need = 0.9 / 730 * E_S / (R * T * T), g = { ...REF, name: 'type II' };
    COKE_AGE = 1; COKE_AGE = need / cokeLevel(g, 0, 0, sg, T, 5.57).aging;
    const perMonth = (cat, resins, sgv, Tc, P) => cokeLevel(cat, 0, resins, sgv, Tc + 273.15, P).aging * 730 * R * (Tc + 273.15) ** 2 / E_S;
    console.log(` the hardening: ${COKE_AGE.toExponential(3)} an hour at the half point on a residue, from 0.9 C a month on that gas oil (365 C, a sulfur energy of ${(E_S / 1000).toFixed(0)} kJ/mol)`);
    console.log(`   not in the fit: that unit at 4.9 and 7.7 MPa ${perMonth(g, 0, sg, 365, 4.9).toFixed(2)} and ${perMonth(g, 0, sg, 365, 7.7).toFixed(2)} C a month, a life in the ratio ${(perMonth(g, 0, sg, 365, 4.9) / perMonth(g, 0, sg, 365, 7.7)).toFixed(2)} (SEARCH EXTRACT, OGJ design study: 20 to 22 months at 700 psig, 33 to 35 at 1100: 1.6); a vacuum gas oil at 385 C and 14 MPa ${perMonth(REF, vgoResins, 0.93, 385, 14).toFixed(2)} (SEARCH EXTRACT: hydrocracking 1 to 1.5 a month)`);
  }
  // reads that are not in the fit
  const bare = { ...gualda, sites: 0 };
  console.log(' not in the fit:');
  console.log(`   the support alone against its catalyst (Gualda, batch at 390 C, 12 MPa: 1.8 at 1 h, 2.5 at 2 h): model ${(cokeLevel(bare, 0.072, 0.051, 0.977, 663.15, 12).cEq / cokeLevel(gualda, 0.072, 0.051, 0.977, 663.15, 12).cEq).toFixed(2)}`);
  console.log(`   pressure, Richardson's stirred reactor at 430 C, against 13.8 MPa: 6.9 MPa measured ${(fresh(17.5) / fresh(13.8)).toFixed(2)}, model ${(at(cases[1], 430, 6.9) / at(cases[1], 430, 13.8)).toFixed(2)}; 15.2 MPa measured ${(fresh(11.3) / fresh(13.8)).toFixed(2)}, model ${(at(cases[1], 430, 15.2) / at(cases[1], 430, 13.8)).toFixed(2)}`);
  console.log(`   pressure, Gualda's batch at 390 C, 1 h, 2 against 15 MPa: measured ${(fresh(10.1) / fresh(4.0)).toFixed(2)}, model ${(at(cases[0], 390, 2) / at(cases[0], 390, 15)).toFixed(2)}`);
  console.log(`   temperature, Gualda's batch at 12 MPa, 1 h, 420 against 370 C: measured ${(fresh(4.5) / fresh(6.1)).toFixed(2)} (the closed batch cleans its liquid as it heats), model ${(at(cases[0], 420, 12) / at(cases[0], 370, 12)).toFixed(2)}`);
  { // the project's other papers (READ): carbon on used catalysts, g per 100 g of fresh catalyst
    // Toulhoat 2005, p. 146: Boscan crude, 390 C, 15 MPa; the surface and pore volume per cm3 of grain from his Table 1, the grain's solid at 3.4 g/cm3; the oxides are not printed (a metals catalyst of 6 wt% and a desulfurisation one of 15 wt% MoO3 taken)
    const a = pellet({ shape: 'sphere', dp: 2, Vp: 0.97, dpore: 4000 * 0.97 / 121, macro: 0, MoO3: 0.06, prom: 0.015 }), b = pellet({ shape: 'cylinder', dp: 1.2, Vp: 0.52, dpore: 4000 * 0.52 / 232, macro: 0, MoO3: 0.15, prom: 0.035, pair: 'Co' });
    const c = (p, asph, sg, T, P) => (cokeLevel(p, asph, 0, sg, T + 273.15, P).cEq * COKE_C * 100).toFixed(1);
    console.log(`   Toulhoat 2005, Boscan at 390 C and 15 MPa: a nickel-molybdenum metals catalyst after 700 h measured 5.6, model ${c(a, 0.13, 1.01, 390, 15)}; a cobalt-molybdenum one after 150 h measured 9.7, model ${c(b, 0.13, 1.01, 390, 15)}`);
    console.log(`   Matsushita 2004a, 4.3 wt% MoO3 without a promoter on 200 m2/g, 380 C, 12 MPa, 240 h: measured 20, model ${c(pellet({ shape: 'trilobe', dp: 1.3, Vp: 0.67, dpore: 13.4, macro: 0, MoO3: 0.043, prom: 0 }), 0.036, 0.97, 380, 12)}`);
    console.log(`   Dautzenberg 1978, Fig. 1, cobalt-molybdenum of 10.9 wt% molybdenum on a residue, conditions not printed: flat at 13; model at 380 C, 10, 12 and 15 MPa ${[10, 12, 15].map(P => c(pellet({ shape: 'cylinder', dp: 0.8, Vp: 0.5, dpore: 10, macro: 0, MoO3: 0.1635, prom: 0.0547, pair: 'Co' }), 0.05, 0.96, 380, P)).join(', ')}`);
    // Tamm 1981, Fig. 10 (READ on the page): one residue to 1.0 wt% of sulfur at 11.72 and 16.20 MPa of hydrogen; the temperature asked for rose by 28 and 14 F over the first fifth of the run. His metals are in it.
    const kelvins = (T, P) => { const o = cokeLevel(REF, 0.104, 0, 0.973, T + 273.15, P); return R * (T + 273.15) ** 2 / E_S * -Math.log(1 - COVER * Math.min(COVER_CAP, o.cEq / cokeCovered(REF))); };
    console.log(`   Tamm 1981, Fig. 10, what the first loss costs at 11.7 and 16.2 MPa of hydrogen: measured 16 and 8 K (metals in it), the held coke ${kelvins(393, 11.72).toFixed(0)} and ${kelvins(383, 16.2).toFixed(0)} K (the law before: 23 and 16)`);
    const left = T => 1 - COVER * Math.min(COVER_CAP, cokeLevel(REF, 0.10, 0, 1.0, T + 273.15, 13.5).cEq / cokeCovered(REF));
    console.log(`   Chen 2022, a vacuum residue at 15 MPa, 395 to 430 C: the activity falls to 0.6 to 0.8 within 100 h; model ${left(395).toFixed(2)} and ${left(430).toFixed(2)}`);
    console.log(`   Absi-Halabi 1991, Table 2, thermal coking constants of aromatics against the same oil's asphaltenes: 0.07 of 0.33 and 0.06 of 0.29, 0.21; the precursors' floor here ${COKE_F0.toFixed(2)}`);
  }
  console.log(`   feed: a product with no residue against the bitumen (Richardson): measured 0.53, model ${(cokeFeed(0, vgoResins) / cokeFeed(0.10, 0)).toFixed(2)} with a gas oil's resins, ${(cokeFeed(0, 0) / cokeFeed(0.10, 0)).toFixed(2)} with none`);
  { // K0.4: a distillate hydrocracker's catalyst (READ, US 6,106,695: about 10 wt% of carbon on a used one), the reference catalyst on a vacuum gas oil
    const v = vgo, c = cokeLevel(REF, 0, vgoResins, sgOf(v), 663.15, 15).cEq * COKE_C * 100;
    console.log(`   a vacuum gas oil with no asphaltenes at 390 C and 15 MPa on the reference catalyst: ${c.toFixed(1)} g of carbon per 100 g fresh = ${(c / (100 + c / COKE_C) * 100).toFixed(1)} wt% of the used catalyst (READ, US 6,106,695: about 10 wt% of carbon on a used nickel-tungsten catalyst of silica-alumina and zeolite Y in distillate hydrocracking; limit a factor 1.5; that catalyst has acid sites, the reference has none)`);
  }
  const fm = feed('medium_crude', 8, 12), fh = feed('heavy_crude', 10, 12), of = f => cokeFeed(mix(f, f.asphaltenes), mix(f, f.resins)).toFixed(2);
  console.log(`   the feed term: none ${cokeFeed(0, 0).toFixed(2)}, the medium crude's vacuum gas oil ${of(vgo)}, its atmospheric residue ${of(fm)}, the heavy crude's vacuum residue ${of(fh)}`);
}
// ---------- calibration 5: acid removal ----------
console.log('\n== calibration 5: acid removal (READ: US 6,063,266, Tables 1 to 3: a crude of acid number 2.6 on nickel-molybdenum, 200 Nm3/m3, LHSV 1)');
{
  const crude = (a, tan) => { const f = feed(a, 1, 12); f.acid = acids(f, tan); return f; };
  const ni = pellet({ name: 'the patent\'s NiMo, 11 nm', shape: 'trilobe', dp: 1.3, Vp: 0.613, dpore: 11, macro: 0, MoO3: 0.15, prom: 0.035 });
  const wide = pellet({ name: 'a residue catalyst', shape: 'trilobe', dp: 1.3, Vp: 0.70, dpore: 22, macro: 0, MoO3: 0.06, prom: 0.015 });
  const high = pellet({ name: 'high metals', shape: 'trilobe', dp: 1.3, Vp: 0.45, dpore: 9, macro: 0, MoO3: 0.19, prom: 0.045 });
  const co = pellet({ name: 'cobalt', shape: 'trilobe', dp: 1.3, ...TEXTURE, pair: 'Co' });
  const at = (tc, P, lhsv) => ({ T: tc + 273.15, P, pH2: 0.9 * P, lhsv });
  // a catalyst with its coke at `share` of its level: the sites under it and the narrowed pores (no metals: 10 mg/kg over these runs lay under 1 g per 100 g)
  const coked = (cat, f, o, share) => {
    const { cEq } = cokeLevel(cat, mix(f, f.asphaltenes), mix(f, f.resins), sgOf(f), o.T, o.pH2), cRef = cokeCovered(cat), C = share * cEq, meso = cat.Vp * (1 - cat.macro);
    return { aS: 1 - COVER * Math.min(COVER_CAP, C / cRef), De: (D, dm) => Deff(D, cat, dm, cat.dpore * Math.sqrt(Math.max(1e-6, meso - C / RHOC) / meso)) };
  };
  const out = (f, c, o, share = 1) => hda(f, c, o, coked(c, f, o, share)).out;
  // the energy: US 9,127,215, Table 2 (READ): 14, 48 and 81 % gone at 250, 300 and 350 C on an atmospheric residue catalyst at 5 bar, the constant free
  const sk = crude('heavy_crude', 2.1), pts = [[250, 0.14], [300, 0.48], [350, 0.81]];
  let best = [1e9, 0, 0];
  for (let e = 40e3; e <= 100e3; e += 1e3) for (let a = Math.log(1e-4); a <= Math.log(1e-1); a += 0.02) {
    E_ACID = e; K_ACID = Math.exp(a);
    const err = sum(pts.map(([t, x]) => Math.log(Math.log(1 - hda(sk, wide, at(t, 0.5, 1)).x) / Math.log(1 - x)) ** 2)); if (err < best[0]) best = [err, e, K_ACID];
  }
  E_ACID = best[1];
  console.log(` the energy on US 9,127,215's three temperatures: ${(E_ACID / 1000).toFixed(0)} kJ/mol (error of the constant a factor ${Math.exp(Math.sqrt(best[0] / 3)).toFixed(2)})`);
  const f = crude('medium_crude', 2.6);
  K_ACID = bis(1e-6, 1e3, k => { K_ACID = k; return out(f, ni, at(230, 2, 1)) < 0.2; });
  console.log(` the constant on its lined-out point (Table 2, 230 C, 20 bar: 0.2 left from day 10 to day 95), the coke at its level: ${K_ACID.toExponential(3)} cm3/(g s) at 360 C on the reference sites`);
  { const o = at(230, 2, 1), c = coked(ni, f, o, 1); console.log(`   day 1, its first coke laid (${FAST} of the level): model ${out(f, ni, o, FAST).toFixed(2)}, no coke ${hda(f, ni, o).out.toFixed(2)}; measured 0.1; the lined-out sites ${c.aS.toFixed(2)} of the fresh`); }
  for (const [P, row] of [[2, [0.15, 0.07, 0.06, 0.15]], [5, [0.15, 0.07, 0.06, 0.39]]]) console.log(`   ${P * 10} bar, 230, 250, 300, 350 C: acid number left, model ${[230, 250, 300, 350].map(t => out(f, ni, at(t, P, 1)).toFixed(2)).join(', ')}; measured ${row.join(', ')} (it never read under 0.06, and rises again at 350 C: not in the law)`);
  console.log(` checks, nothing fitted on them:`);
  console.log(`   the pair (an abstract as a search result quotes it, Appl. Catal. A 606 (2020) 117835: cobalt-molybdenum, 2.19 to 0.5 at 250 C, 40 bar, LHSV 3): model ${out(crude('medium_crude', 2.192), co, at(250, 4, 3), FAST).toFixed(2)}`);
  const kApp = (c, share) => -Math.log(1 - hda(crude('heavy_crude', 3.7), c, at(260, 2.17, 1), coked(c, crude('heavy_crude', 3.7), at(260, 2.17, 1), share)).x);
  console.log(`   the loading (READ, US 5,910,242, Table 2: a low-metals wide-pore catalyst at 0.30 of a high-metals one, 0.35 with hydrogen sulfide): model ${(kApp(wide, 1) / kApp(high, 1)).toFixed(2)}`);
  console.log(`   out of its range (US 9,127,215: 5 bar, 25 Nm3/m3 and less), 250, 300, 350 C, no coke: model ${pts.map(([t, m]) => (hda(sk, wide, at(t, 0.5, 1)).x * 100).toFixed(0)).join(', ')} % gone, measured 14, 48, 81: too fast where the hydrogen is that thin`);
  const D = feed('medium_crude', 5, 7), V = feed('medium_crude', 8, 9); D.acid = acids(D, 0.3); V.acid = acids(V, 0.7);
  for (const [n, g, o] of [['diesel, 340 C, 60 bar, LHSV 1.5', D, at(340, 6, 1.5)], ['vacuum gas oil, 370 C, 100 bar, LHSV 1', V, at(370, 10, 1)]])
    console.log(`   a ${n}: acids left ${[['nickel', REF], ['cobalt', co], ['low metals', wide]].map(([m, c]) => `${m} ${(100 * out(g, c, o) / mix(g, g.acid)).toExponential(1)} %`).join(', ')}`);
}

if (process.env.LAW_STOP === '3') process.exit(0); // a quick run that ends with the coke level's calibration

// ---------- check 3: residue, small-pore active against wide-pore catalyst over a run ----------
console.log('\n== check 3: catalyst life on residues: Newson\'s cases, then four designs on the heavy crude\'s vacuum residue');
{
  // (a) Newson 1975 (READ): a 1.6 mm sphere of 8 nm, 0.5 cm3/g, 250 m2/g on an atmospheric residue of 4 wt% sulfur and 100 mg/kg metals at 1500 psig.
  // Fitted on his numbers, at the start of a run: 75 % of the sulfur and 60 % of the metals removed at LHSV 1.0; the sulfur's effective diffusivity 5e-7 cm2/s.
  // Fitted on the one measured life he quotes (a plant at LHSV 0.5: 4500 to 5000 h): the share of the metals in free carriers.
  // Predictions against his model's: the metals' diffusivity 7e-8 cm2/s as one lump; effectiveness 0.6 and 0.2; life 600 h; 1300 h with a mean pore of 13 nm;
  // 1500 h at 63 % sulfur removal; 3500 h at LHSV 0.5; and on another residue 500 -> 650 h with 15 % macropores and twice the life with half the diameter.
  const f = feed('medium_crude', 8, 12);
  console.log(` (a) Newson's cases on the medium crude's atmospheric residue (pc08-pc12): S ${(mix(f, f.sulfur) * 100).toFixed(2)} wt%, Ni+V ${((mix(f, f.nickel) + mix(f, f.vanadium)) * 1e6).toFixed(0)} mg/kg`);
  const std = { name: 'standard, 8 nm, 1.6 mm sphere', shape: 'sphere', dp: 1.6, Vp: 0.5, dpore: 8, macro: 0, MoO3: 0.14, prom: 0.035 };
  const shift = { ...std, name: 'mean pore 13 nm, 0.7 cm3/g', Vp: 0.7, dpore: 13 };
  const macro = { ...std, name: '15 % macropores', macro: 0.15 };
  const half = { ...std, name: 'half the diameter, 0.8 mm', dp: 0.8 };
  const op = (T, lhsv) => ({ T, P: 10.4, pH2: 9.4, lhsv, h2oil: 800 });
  const start = (T, lhsv) => life(std, f, op(T, lhsv), kM0, 0).rows[0];
  const tempFor = (x, lhsv) => { let a = 560, b = 760; for (let it = 0; it < 18; it++) { const m = (a + b) / 2; if (start(m, lhsv).xS > x) b = m; else a = m; } must(a > 561 && b < 759, 'no temperature for the sulfur target'); return (a + b) / 2; };
  let T;
  for (let round = 0; round < 6; round++) {
    T = tempFor(0.75, 1.0);
    D_RESID_S = bis(1.0, 6.0, m => { D_RESID_S = m; return start(T, 1.0).DeS * 1e4 < 5e-7; });
  }
  const t05 = tempFor(0.75, 0.5);
  const LIMIT = LIFE_LIMIT;
  // K0.3's fits. The asphaltenes' enrichment on the pilot's twelve vanadium points and free nickel's factor on its nickel points (calibration
  // 2's residue and catalyst); free vanadium's constant on the one measured life, a plant at LHSV 0.5 held at 75 % of the sulfur to the
  // temperature limit: 4500 to 5000 h. Newson's 60 % of the metals at the start is his model's case: a check below.
  const plant = () => life(std, f, { ...op(tempFor(0.75, 0.5), 0.5), hold: 0.75, Tlimit: LIMIT }, kM0, 16000).eorT ?? 16000;
  const least = (set, err, lo, hi, n) => { let best = [1e9, lo]; for (let i = 0; i <= n; i++) { const x = lo * Math.pow(hi / lo, i / n); set(x); const e = err(); if (e < best[0]) best = [e, x]; } set(best[1]); return best[1]; };
  const refit = () => {
    const pin = process.env; kM0 = +(pin.LAW_KM || 0.05);
    for (let round = 0; round < (pin.LAW_KM ? 1 : 2); round++) {
      if (!pin.LAW_ENRICH) least(x => { ENRICH = x; }, globalThis.alvarez.errV, 0.2, 20, 40);
      if (!pin.LAW_RNI) least(x => { R_NI = x; }, globalThis.alvarez.errNi, 0.02, 1, 30);
      T = tempFor(0.75, 1.0);
      if (!pin.LAW_KM) { let lo = 0.005, hi = 0.5; for (let it = 0; it < 7; it++) { kM0 = Math.sqrt(lo * hi); if (plant() > 4750) lo = kM0; else hi = kM0; } kM0 = Math.sqrt(lo * hi); }
    }
  };
  refit();
  console.log(`   constants: free vanadium ${kM0.toExponential(2)}, nickel at ${R_NI.toFixed(2)} of it, enrichment ${ENRICH.toFixed(2)}; the pilot's nickel ${(globalThis.alvarez.errNi() * 100).toFixed(0)} and vanadium ${(globalThis.alvarez.errV() * 100).toFixed(0)} points off`);
  const r0 = start(T, 1.0);
  must(Math.abs(r0.xS - 0.75) < 0.01, 'the fit on Newson\'s start did not close');
  console.log(`   Newson's case at the start: ${(r0.xM * 100).toFixed(0)} % of the metals removed at LHSV 1.0 (his model's case: 60 %); nickel ${(r0.xNi * 100).toFixed(0)} % and vanadium ${(r0.xV * 100).toFixed(0)} %, a ratio of ${(r0.xNi / r0.xV).toFixed(2)} (Tamm measured 42 % and 58 % in one test on another residue, a ratio of 0.72; its space velocity is not printed)`);
  console.log(`   the metals' classes: enrichment in the asphaltenes ${ENRICH}, free nickel at ${R_NI} of free vanadium's constant: ${(sum(r0.shares.slice(0, 2)) * 100).toFixed(0)} % of this feed's metals free (1.5 nm), the rest in its asphaltenes (5 nm)`);
  console.log(`   fitted at the start: 75 % of the sulfur at ${(T - 273.15).toFixed(0)} C; the bound sulfur's carrier ${D_RESID_S.toFixed(1)} nm (effective diffusivity ${(r0.DeS * 1e4).toExponential(1)} cm2/s)`);
  console.log(`   predicted at the start: the metals' two classes: effective diffusivities ${r0.DeM.map(x => (x * 1e4).toExponential(1)).join(' and ')} cm2/s (Newson's one lump 7e-8), effectiveness ${r0.etaM.map(x => x.toFixed(2)).join(' and ')} (0.2 over the run); the sulfur's ${r0.etaS.toFixed(2)} (0.6)`);
  const runs = [std, shift, macro, half].map(d => [d, life(d, f, op(T, 1.0), kM0, 6000)]);
  for (const [d, r] of runs) show(d, r, 6000);
  console.log(' against measured ageing (READ on the pages: Tamm 1981, Figs. 8, 9 and 14; Dautzenberg 1978, Fig. 4); nothing fitted on them:');
  for (const [d, r] of runs) {
    const th = sum(r.rows[0].shares.map((sh, q) => sh * r.rows[0].etaM[q]));
    console.log(`   ${d.name}: the metals' deposit, mean over peak, at the start ${th.toFixed(2)}; the metals' activity at half its start at ${r.eorD ?? 'beyond 6000'} h, the sulfur's activity then ${r.aSD == null ? '-' : r.aSD.toFixed(2)} of its start; the sulfur's removal at half at ${r.eorS ?? 'beyond 6000'} h`);
  }
  console.log('   measured: vanadium\'s mean over peak 0.20 on 1.6 mm and 0.38 on 0.8 mm extrudates, 0.15 against 0.20 for pores 1.4 times wider (Tamm); the smaller particle runs 1.7 times longer at one product sulfur (Tamm)');
  console.log('   measured: the sulfur activity starts its fast fall when the vanadium activity is at 0.5 of its start, 0.38 to 0.6 in 23 runs (Dautzenberg)');
  const t63 = tempFor(0.63, 1.0), e63 = life(std, f, op(t63, 1.0), kM0, 8000), e05 = life(std, f, op(t05, 0.5), kM0, 12000);
  console.log(`   the standard catalyst (metals' end) at 63 % of the sulfur (${(t63 - 273.15).toFixed(0)} C): end ${e63.eor ?? 'beyond 8000'} h (Newson 1500); at LHSV 0.5 and 75 % (${(t05 - 273.15).toFixed(0)} C, fitted): end ${e05.eor ?? 'beyond 12000'} h, the sulfur's ${e05.eorS ?? 'beyond 12000'} h, ${(e05.rows[e05.rows.length - 1].Mavg * 100).toFixed(0)} g of metal per 100 g at the end (Newson's model 3500 h, a plant 4500 to 5000 h)`);
  { // Newson's own picture: one lump of carriers of 4.4 nm, which has his 7e-8 cm2/s on his catalyst
    const lumped = [{ share: 1, d: 4.4 }], keep = kM0;
    kM0 = bis(1e-9, 1e3, m => life(std, f, op(T, 1.0), m, 0, lumped).rows[0].xM > 0.6);
    const s0 = life(std, f, op(T, 1.0), kM0, 0, lumped).rows[0];
    const end = (d, o) => { const r = life(d, f, o, kM0, 12000, lumped); return `${r.eor ?? 'beyond 12000'} h${r.eorS === null ? '' : ' (sulfur ' + r.eorS + ' h)'}`; };
    console.log(`   with Newson's one lump of carriers (4.4 nm: ${(s0.DeM[0] * 1e4).toExponential(1)} cm2/s, effectiveness ${s0.etaM[0].toFixed(2)}), metals' ends: standard ${end(std, op(T, 1.0))}, 13 nm ${end(shift, op(T, 1.0))}, half the diameter ${end(half, op(T, 1.0))}, 15 % macropores ${end(macro, op(T, 1.0))}, LHSV 0.5 ${end(std, op(t05, 0.5))}; the sulfur's removal never falls to half`);
    kM0 = keep;
  }
  {
    // K0.3: a run at one product sulfur, the temperature raised to hold it, to the limit
    const hold = (d, lhsv, t0, hours) => life(d, f, { ...op(t0, lhsv), hold: 0.75, Tlimit: LIMIT }, kM0, hours);
    console.log(`   at one product sulfur (75 % removed, LHSV 1.0, from ${(T - 273.15).toFixed(0)} C to the limit of ${(LIMIT - 273.15).toFixed(0)} C): hours | temperature C | metals removed % | pores filled %`);
    const ends = [];
    for (const d of [std, shift, macro, half]) {
      const t0 = (() => { let a = 560, b = 760; for (let it = 0; it < 18; it++) { const m = (a + b) / 2; if (life(d, f, op(m, 1.0), kM0, 0).rows[0].xS > 0.75) b = m; else a = m; } return (a + b) / 2; })();
      const r = hold(d, 1.0, t0, 12000); ends.push(r.eorT);
      console.log(`   ${d.name.padEnd(30)} start ${(t0 - 273.15).toFixed(0)} C, end ${r.eorT ?? 'beyond 12000'} h (metals' end at this temperature course ${r.eor ?? '-'} h): ${r.rows.filter(x => r.eorT === null || x.t <= r.eorT + 1000).map(x => `${x.t} h ${(x.T - 273.15).toFixed(0)} C ${(x.xM * 100).toFixed(0)} % ${((x.Mavg * VM + x.Cavg / RHOC) / r.cat.Vp * 100).toFixed(0)} %`).join(' | ')}`);
    }
    const rr = i => ends[i] == null || ends[0] == null ? '-' : (ends[i] / ends[0]).toFixed(2);
    console.log(`   life against the standard catalyst: pores of 13 nm ${rr(1)} (practice about 2, Newson's model 2.2), 15 % macropores ${rr(2)} (Newson's model 1.3), half the diameter ${rr(3)} (Tamm measured 1.7)`);
    const p05 = hold(std, 0.5, t05, 16000);
    console.log(`   the plant's case, LHSV 0.5 from ${(t05 - 273.15).toFixed(0)} C: end ${p05.eorT ?? 'beyond 16000'} h (the plant 4500 to 5000 h), ${(p05.rows[p05.rows.length - 1].Mavg * 100).toFixed(0)} g of metals per 100 g at the last mark`);
  }
  { // Newson 1975, Table and Fig. 9: his standard case at LHSV 0.7 lives 1400 h at 1500 psig and 800 h at 800 (his model, and the pressure effect plants quote)
    const at = P => { const o = { ...op(T, 0.7), P, pH2: P }, end = (() => { let a = 560, b = 760; for (let it = 0; it < 18; it++) { const m = (a + b) / 2; if (life(std, f, { ...o, T: m }, kM0, 0).rows[0].xS > 0.75) b = m; else a = m; } return (a + b) / 2; })(); return [end, life(std, f, { ...o, T: end, hold: 0.75, Tlimit: LIMIT }, kM0, 16000).eorT ?? 16000]; };
    const [hi, lo] = [10.34, 5.52].map(at);
    console.log(`   hydrogen against life at one product sulfur, LHSV 0.7: 10.3 MPa from ${(hi[0] - 273.15).toFixed(0)} C ${hi[1]} h, 5.5 MPa from ${(lo[0] - 273.15).toFixed(0)} C ${lo[1]} h, a ratio of ${(lo[1] / hi[1]).toFixed(2)} (Newson's model 1400 and 800 h, 0.57)`);
  }
  if (process.env.LAW_STOP === '3a') process.exit(0);
  console.log(' not fitted: the metals of calibration 2\'s residue with this constant');
  globalThis.alvarezMetals();
  globalThis.alvarezPlant();
}
{
  const f = feed('heavy_crude', 10, 12);
  console.log(` (b) heavy crude vacuum residue: S ${(mix(f, f.sulfur) * 100).toFixed(2)} wt%, Ni ${(mix(f, f.nickel) * 1e6).toFixed(0)} V ${(mix(f, f.vanadium) * 1e6).toFixed(0)} mg/kg, asphaltenes ${(mix(f, f.asphaltenes) * 100).toFixed(1)} wt%, viscosity at 400 C ${(muOf(f, 673.15) * 1e3).toFixed(2)} mPa s; 400 C, 15 MPa, LHSV 0.8`);
  const o = { T: 673.15, P: 15, pH2: 13.5, lhsv: 0.8, h2oil: 500 };
  const A = { name: 'A small pore, active', shape: 'trilobe', dp: 1.3, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 };
  const B = { name: 'B wide pore', shape: 'trilobe', dp: 1.3, Vp: 0.70, dpore: 22, macro: 0, MoO3: 0.06, prom: 0.015 };
  const C = { name: 'C wide pore, 30 % macropores', shape: 'trilobe', dp: 1.3, Vp: 0.90, dpore: 22, macro: 0.3, MoO3: 0.06, prom: 0.015 };
  const D = { name: 'D as A, 2.5 mm', shape: 'trilobe', dp: 2.5, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 };
  for (const d of [A, B, C, D]) show(d, life(d, f, o, kM0, 8000), 8000);
  { // the same four held at one product sulfur (60 % removed) from each one's own start temperature to the limit
    const out = [];
    for (const d of [A, B, C, D]) {
      let a = 560, b = 760; for (let it = 0; it < 18; it++) { const m = (a + b) / 2; if (life(d, f, { ...o, T: m }, kM0, 0).rows[0].xS > 0.6) b = m; else a = m; }
      const r = life(d, f, { ...o, T: (a + b) / 2, hold: 0.6, Tlimit: LIFE_LIMIT }, kM0, 16000), last = r.rows[r.rows.length - 1];
      out.push(`${d.name[0]}: from ${((a + b) / 2 - 273.15).toFixed(0)} C, ends ${r.eorT ?? 'beyond 16000'} h with ${(last.Mavg * 100).toFixed(0)} g of metals per 100 g at the last mark`);
    }
    console.log(` held at 60 % of the sulfur removed, to ${(LIFE_LIMIT - 273.15).toFixed(0)} C: ${out.join(' | ')}`);
  }
  // sensitivity: which assumption about the metals' carriers the order of A and B rests on
  console.log(' (c) sensitivity of the order of A and B to the metals\' carriers (the same metals constant):');
  const variants = [
    ['the feed\'s classes (above)', null],
    ['0.67 at 1.5 nm, 0.33 in clusters of 5 nm (as read)', [{ share: 0.67, d: 1.5 }, { share: 0.33, d: 5.0 }]],
    ['one class of 2 nm', [{ share: 1, d: 2.0 }]],
    ['one class of 4.4 nm (Newson\'s lump: no small carrier)', [{ share: 1, d: 4.4 }]],
  ];
  for (const [name, cls] of variants) {
    const out = [];
    for (const d of [A, B]) {
      const r = life(d, f, o, kM0, 8000, cls), last = r.rows[r.rows.length - 1], at2 = r.rows.find(x => x.t === 2000);
      out.push(`${d.name[0]}: start ${(r.rows[0].xS * 100).toFixed(0)}/${(r.rows[0].xM * 100).toFixed(0)} %, 2000 h ${(at2.xS * 100).toFixed(0)}/${(at2.xM * 100).toFixed(0)} %, ends ${r.eor === null ? '>8000' : r.eor} (metals) and ${r.eorS === null ? '>8000' : r.eorS} h (sulfur), ${(last.Mavg * 100).toFixed(0)} g per 100 g`);
    }
    console.log(`  ${name.padEnd(52)} ${out.join(' | ')}`);
  }
  console.log(' (d) hydrogen against coke: A and B on the same residue at 400 C:');
  for (const pH2 of [7, 10, 13.5, 20]) {
    const out = [];
    for (const d of [A, B]) { const r = life(d, f, { ...o, P: pH2 + 1.5, pH2 }, kM0, 8000); out.push(`${d.name[0]}: coke level ${(r.cEq * 100).toFixed(1)} wt%, start ${(r.rows[0].xS * 100).toFixed(0)}/${(r.rows[0].xM * 100).toFixed(0)} %, ends ${r.eor ?? '>8000'} (metals) and ${r.eorS ?? '>8000'} h (sulfur)`); }
    console.log(`   hydrogen ${String(pH2).padStart(4)} MPa: ${out.join(' | ')}`);
  }
  { // Richardson 1996, eq. 6 with his fitted 22.8 MPa and 0.093: the share of a monolayer left at a pressure
    const eq6 = P => 1 + 0.093 - (P / 22.8) ** 2, ps = [7, 10, 13.5, 20];
    const law = P => { const s = sgOf(f), asph = mix(f, f.asphaltenes), res = mix(f, f.resins); return cokeLevel(REF, asph, res, s, 673.15, P).cEq / cokeLevel(REF, asph, res, s, 673.15, 12).cEq; };
    console.log(`   the held coke against its value at 12 MPa, at 7, 10, 13.5, 20 MPa: the law ${ps.map(P => law(P).toFixed(2)).join(', ')}; Richardson's fitted curve ${ps.map(P => (eq6(P) / eq6(12)).toFixed(2)).join(', ')} (measured to 15.2 MPa: 20 MPa is beyond both)`);
  }
}

// ---------- check 4: hydrocracking by Stangeland 1974 (READ: eqs. 1 and 4 to 8) on the twelve cuts, hydrogen by formula ----------
console.log('\n== check 4: Stangeland\'s kernel on the twelve cuts; hydrogen taken = products\' formula hydrogen less the feed\'s');
{
  const tb = cuts.map(c => c.nbp - 273.15), lo = cuts.map(c => c.lo - 273.15), hi = cuts.map(c => (c.hi ?? (2 * c.nbp - c.lo)) - 273.15); // C
  const hw = i => cuts[i].hw / 100;
  // "butanes" here is the whole light end: the hydrocracking record splits it into propane, isobutane and n-butane (kernel.light_end, READ: US 10,183,282, Table 14)
  // light products: butanes and, between the kernel's start and pc01, pentanes; hydrogen mass shares of C4H10 and C5H12
  const H_C4 = 10 * 1.008 / 58.124, H_C5 = 12 * 1.008 / 72.151;
  // the two printed forms in C. Stangeland (F): butanes C exp(-0.00693 (TBP - 250)), products from 50 F to TBP - 100 F.
  // Mohanty, Saraf, Kunzru 1991 (eqs. 4 and 5): C exp(-0.00693 (1.8 tb - 229.5)), products from 2.5 C to tb - 50 C.
  const FORM = { stangeland: { off: 218, start: 10, gap: 100 / 1.8 }, mohanty: { off: 229.5, start: 2.5, gap: 50 } };
  // rates. Stangeland eq. 4: k = T + A (T^3 - T), T = TBP / 1000 F; 0 at or below 0.25; 33 % and 78 % of it at 0.30 and 0.35.
  const rateS = A => i => { const T = (tb[i] * 1.8 + 32) / 1000; if (T <= 0.25) return 0; return (T + A * (T * T * T - T)) * (T < 0.325 ? 0.33 : T < 0.375 ? 0.78 : 1); };
  // Mohanty eq. 9 (tb in C; 1.00 at the 638 K cut): no cracking below 400 K
  const rateM = i => tb[i] < 127 ? 0 : 0.494 + 0.52e-2 * tb[i] - 2.185e-5 * tb[i] ** 2 + 0.312e-7 * tb[i] ** 3;
  function products(j, B, C, v) { // shares to butanes, pentanes and every cut; what lands on j itself is no reaction (kept)
    const top = tb[j] - v.gap;
    if (top <= v.start) return { c4: 0, c5: 0, cut: cuts.map(() => 0), kept: 1 }; // too light to have a product range: it does not crack
    const c4 = Math.min(1, C * Math.exp(-0.00693 * (1.8 * tb[j] - v.off)));
    const P = t => { const y = Math.min(1, Math.max(0, (t - v.start) / (top - v.start))); return (y * y + B * (y * y * y - y * y)) * (1 - c4); };
    const s = { c4, c5: P(lo[0]), cut: cuts.map(() => 0), kept: 0 };
    for (let i = 0; i <= j; i++) { const x = P(Math.min(hi[i], top)) - P(Math.min(lo[i], top)); must(x > -1e-12, 'the kernel gives a negative share: B outside -2 to 1'); if (i === j) s.kept = x; else s.cut[i] = x; }
    must(Math.abs(s.c4 + s.c5 + sum(s.cut) + s.kept - 1) < 1e-9, 'the kernel\'s shares do not sum to one');
    return s;
  }
  globalThis.kernel = { products, rateS, rateM, FORM, tb, lo, hi };
  function crack(w0, rate, prod, stop) { // time in units of 1 / (the rate function's unit)
    let w = w0.slice(), c4 = 0, c5 = 0, h = 0, t = 0; const dt = 0.002;
    while (!stop(w) && t < 400) {
      const d = cuts.map(() => 0);
      for (let j = 0; j < N; j++) {
        const p = prod[j], n = 1 - p.kept, k = rate(j) * n; if (!(k > 0) || w[j] <= 0) continue;
        const x = w[j] * (1 - Math.exp(-k * dt)); // mass cracked; the products' shares over 1 - kept
        // the carbon balance fixes the hydrogen: products of mass x (1 + g) hold the reactant's carbon
        const hp = (p.c4 * H_C4 + p.c5 * H_C5 + p.cut.reduce((a, v, i) => a + v * hw(i), 0)) / n, g = (1 - hw(j)) / (1 - hp) - 1;
        d[j] -= x; c4 += x * (1 + g) * p.c4 / n; c5 += x * (1 + g) * p.c5 / n; h += x * g;
        for (let i = 0; i < j; i++) d[i] += x * (1 + g) * p.cut[i] / n;
      }
      w = w.map((v, i) => v + d[i]); t += dt;
    }
    return { w, c4, c5, h, t };
  }
  const heat = 42e3; // J per mol of hydrogen taken (READ, Mohanty eq. 20)
  const report = (f, r, over) => {
    const tot = sum(r.w) + r.c4 + r.c5, grp = (a, b) => sum(r.w.slice(a - 1, b)) / tot * 100;
    const nm3 = r.h / 0.002016 * 0.022414 * 999 * sgOf(f), cp = 2900 + (1200 / 0.022414 / (999 * sgOf(f))) * 29.5; // oil 2.9 kJ/kg K (RECALLED) plus 1200 Nm3/m3 of hydrogen
    return `butanes ${(r.c4 / tot * 100).toFixed(1)}, pentanes ${(r.c5 / tot * 100).toFixed(1)}, naphtha pc01-03 ${grp(1, 3).toFixed(1)}, distillate pc04-07 ${grp(4, 7).toFixed(1)}, ${over} ${grp(8, 12).toFixed(1)} wt%; hydrogen ${(r.h * 100).toFixed(2)} wt% of feed = ${nm3.toFixed(0)} Nm3/m3; rise ${(r.h / 0.002016 * heat / cp).toFixed(0)} K without quench`;
  };
  {
    const f = feed('medium_crude', 8, 9);
    console.log(' (a) once through on the medium crude\'s vacuum gas oil (pc08, pc09). A, B, C are read off Stangeland\'s Fig. 10 by eye (the paper has no table):');
    const sets = [['A 0.6, B 0, C 0.8 (hydrocracking catalyst, a middle feed)', 0.6, 0, 0.8], ['A 0.6, B -1.5, C 1.5 (second stage, paraffinic feed)', 0.6, -1.5, 1.5], ['A 1.0, B 0.5, C 0.5 (denitrification catalyst, naphthenic feed)', 1.0, 0.5, 0.5]];
    for (const [name, A, B, C] of sets) {
      console.log(`  ${name}`);
      const prod = cuts.map((c, j) => products(j, B, C, FORM.stangeland)), heavy0 = f.w[7] + f.w[8];
      for (const target of [0.3, 0.6, 0.9]) {
        const r = crack(f.w, rateS(A), prod, w => 1 - (w[7] + w[8]) / heavy0 >= target);
        must(Math.abs(sum(r.w) + r.c4 + r.c5 - 1 - r.h) < 1e-9, 'mass of the products is not the feed plus the hydrogen');
        console.log(`   conversion ${(target * 100).toFixed(0)} %: ${report(f, r, 'feed cuts')}`);
      }
    }
  }
  {
    // (b) Mohanty's plant (READ: Tables 1 to 3): a vacuum gas oil of 563 to 838 K cracked to extinction above 643 K in two stages; B 0.7, C 0.37.
    const vol = [1.5, 3.0, 4.0, 9.5, 14.5, 15.5, 18.5, 14.0, 11.0, 5.2, 3.3], sgs = [0.86, 0.86, 0.88, 0.88, 0.90, 0.91, 0.92, 0.93, 0.94, 0.95, 0.96];
    const f = distillate('Mohanty gas oil', vol.map((v, n) => [563 + 25 * n, 588 + 25 * n, v * sgs[n]]), 0.0144);
    const prod = cuts.map((c, j) => products(j, 0.7, 0.37, FORM.mohanty)), first = 7; // pc08 and heavier go back: a cut point of 657 K (the plant 643 K)
    const over = w => sum(w.slice(first));
    console.log(` (b) Mohanty's plant, to extinction above pc07 with the printed set (B 0.7, C 0.37, eqs. 4 to 9). Feed on the cuts: ${f.w.map((w, i) => w > 0.005 ? `${cuts[i].id.slice(6)} ${(w * 100).toFixed(0)} %` : null).filter(Boolean).join(', ')}; density ${(sgOf(f) * 999).toFixed(0)} kg/m3 (plant 892), hydrogen ${mix(f, cuts.map(c => c.hw)).toFixed(2)} wt%`);
    console.log('   plant: diesel (523-643 K) 50.5, jet fuel (413-523 K) 29.4, naphtha (288-413 K) 15.8, butanes and lighter 4.5 wt%; hydrogen 2.29 wt% of feed, about 0.36 of it for sulfur and nitrogen');
    for (const pass of [0.4, 0.6, 0.8]) {
      let rec = cuts.map(() => 0), r;
      for (let it = 0; it < 300; it++) {
        const w0 = f.w.map((v, i) => v + rec[i]), h0 = over(w0);
        r = crack(w0, rateM, prod, w => over(w) <= (1 - pass) * h0);
        const nx = r.w.map((v, i) => (i >= first ? v : 0)), diff = sum(nx.map((v, i) => Math.abs(v - rec[i])));
        rec = nx; if (diff < 1e-8) break;
      }
      const p = r.w.map((v, i) => (i < first ? v : 0)), tot = sum(p) + r.c4 + r.c5;
      must(Math.abs(tot - 1 - r.h) < 1e-5, 'the plant\'s products are not the fresh feed plus the hydrogen');
      // pc05 spans 505 to 554 K: 37 % of its range is jet fuel, the rest diesel
      const diesel = 0.63 * p[4] + p[5] + p[6], jet = p[2] + p[3] + 0.37 * p[4], naphtha = r.c5 + p[0] + p[1];
      console.log(`   ${(pass * 100).toFixed(0)} % per pass (model time ${r.t.toFixed(2)}, recycle ${(sum(rec) * 100).toFixed(0)} % of fresh feed): diesel ${(diesel / tot * 100).toFixed(1)}, jet fuel ${(jet / tot * 100).toFixed(1)}, naphtha ${(naphtha / tot * 100).toFixed(1)}, butanes ${(r.c4 / tot * 100).toFixed(1)} wt%; hydrogen ${(r.h * 100).toFixed(2)} wt% of feed; reference constant 1 = ${[660, 680, 700].map(T => `${(0.9906e7 * Math.exp(-10620 / T) / r.t).toFixed(2)} at ${T} K`).join(', ')} kg oil per kg catalyst per hour`);
    }
  }
  {
    // (c) the kernel's parameters by acid support, fitted on product splits of the converted oil (READ, patents): amorphous silica-alumina
    // 88.7 % middle distillate at 60 % conversion (US 4,419,271); 50 % zeolite Y or beta with nickel-tungsten at 65 % (US 5,853,566).
    // The kernel is a distribution only for B from -2 to 1: its density is y (2 - 2 B + 3 B y), negative at one end outside that range.
    const f = feed('medium_crude', 8, 9), heavy0 = f.w[7] + f.w[8];
    const split = (A, B, C, conv) => {
      const prod = cuts.map((c, j) => products(j, B, C, FORM.stangeland)), r = crack(f.w, rateS(A), prod, w => 1 - (w[7] + w[8]) / heavy0 >= conv);
      const out = [r.c4, r.c5 + r.w[0] + r.w[1] + r.w[2], r.w[3] + r.w[4], r.w[5] + r.w[6]], tot = sum(out);
      return out.map(x => x / tot * 100); // butanes; naphtha to 183 C; kerosene to 280 C; gas oil to 384 C
    };
    const show3 = v => v.map(x => x.toFixed(0)).join(' / '), Bs = Array.from({ length: 31 }, (_, n) => -2 + 0.1 * n), As = [0, 0.3, 0.6, 1.0];
    console.log(' (c) the kernel by acid support, B inside -2 to 1; gas / naphtha / kerosene / gas oil, wt% of the converted oil:');
    let best = [1e9];
    for (const A of As) for (const B of Bs) { const v = split(A, B, 0.37, 0.60), e = Math.abs(v[2] + v[3] - 88.7); if (e < best[0]) best = [e, A, B, v]; }
    console.log(`   amorphous silica-alumina: A ${best[1].toFixed(1)}, B ${best[2].toFixed(1)} with C 0.37 (Mohanty's): ${show3(best[3])}, ${(best[3][2] + best[3][3]).toFixed(1)} % in the last two; paper 88.7 %`);
    for (const [name, target] of [['50 % zeolite Y (unit cell 24.32 A)', [3.5, 34, 36, 26.5]], ['50 % zeolite beta', [10, 57, 24, 9]]]) {
      let b2 = [1e9];
      for (const A of As) for (const B of Bs) for (let C = 0.2; C <= 3.0001; C += 0.2) { const v = split(A, B, C, 0.65), e = sum(v.map((x, n) => (x - target[n]) ** 2)); if (e < b2[0]) b2 = [e, A, B, C, v]; }
      console.log(`   ${name}: A ${b2[1].toFixed(1)}, B ${b2[2].toFixed(1)}, C ${b2[3].toFixed(1)}: ${show3(b2[4])}; paper ${show3(target)}`);
    }
  }
  { // (d) the acid function's activity by support, against the amorphous silica-alumina of Mohanty's constant (= 1). DERIVED 2026-12-12 on READ
    // series (composition plan 3.8) with the cracking energy: the temperature a catalyst needs for one conversion gives its rate, exp(E / R T).
    const E = 10620 * R, rate = (T, T0) => Math.exp(E / R * (1 / (T + 273.15) - 1 / (T0 + 273.15))), lower = (r, T0) => { const Tk = T0 + 273.15; return 1 / (1 / Tk - R / E * Math.log(r)) - Tk; };
    const z = [0.2, 0.5, 0.7], y = [390, 379.5, 375].map(t => Math.log(rate(t, 390))), x = z.map(Math.log), mx = sum(x) / 3, my = sum(y) / 3;
    const power = sum(x.map((v, q) => (v - mx) * (y[q] - my))) / sum(x.map(v => (v - mx) ** 2)), level = rate(399, 412); // US 7,192,900; US 4,419,271
    const ACID = { level: 1.35, share: 0.2, power: 0.29 }, factor = s => ACID.level * Math.pow(s / ACID.share, ACID.power);
    console.log(` (d) cracking activity by support (zeolite Y in alumina against amorphous silica-alumina = 1): ${ACID.level} x (share / ${ACID.share})^${ACID.power}; fitted power ${power.toFixed(4)}, level at 20 % ${level.toFixed(4)}`);
    console.log(`   shares 50 and 70 % against 20 %: ${[0.5, 0.7].map(s => lower(factor(s) / factor(0.2), 390).toFixed(1)).join(' and ')} K lower (read 10.5 and 15, US 7,192,900); 50 % against amorphous: ${lower(factor(0.5), 412).toFixed(1)} K lower (read 22, Ward 1993, share not printed)`);
    console.log(`   Ward's shares 50, 70, 80 % against 40 %: ${[0.5, 0.7, 0.8].map(s => lower(factor(s) / factor(0.4), 385).toFixed(1)).join(', ')} K lower (read 2.8, 5.0, 7.2). Not modelled: the metals covering the acid support (Kobayashi 2007: ${[378, 390].map(t => rate(t, 369).toFixed(2)).join(' and ')} of the rate at 1.4 and 3.3 times the metal; the oxides' dilution gives ${[0.18, 0.43].map(m => ((1 + 0.13) / (1 + m)).toFixed(2)).join(' and ')}); the unit cell`);
  }
  const f = feed('medium_crude', 8, 9), s = mix(f, f.sulfur), nN = mix(f, f.nitrogen);
  console.log(` K0.5, nitrogen on the acid function, 1 / (1 + K N) with K = 0.6 per mg/kg of organic nitrogen (FIT on READ, Kobayashi 2007, Fig. 5): ${[0.5, 2, 8, 16].map(n => (1 / (1 + 0.6 * n)).toFixed(2)).join(', ')} of the rate at 0.5, 2, 8, 16 mg/kg (read 0.63, 0.46, 0.22, 0.09); ammonia's nitrogen counts a tenth (READ there: adsorption constants 0.048 against 0.51 per kPa)`);
  console.log(` the medium crude's vacuum gas oil: sulfur (${(s * 100).toFixed(2)} wt%) at 4 H2 per S, an upper estimate (the law gives 3.0 to 3.4 on a diesel): ${(s / 0.032065 * 4 * 0.002016 * 100).toFixed(2)} wt%; nitrogen (${(nN * 1e6).toFixed(0)} mg/kg) at 6 H2 per N: ${(nN / 0.014007 * 6 * 0.002016 * 100).toFixed(3)} wt%`);
}

// ---------- check 5: one catalyst design at four particle sizes (the design trade the player sees) ----------
console.log('\n== check 5: particle size of the designed NiMo, type II, on diesel at 345 C (effectiveness against Ergun pressure drop)');
{
  const f = feed('medium_crude', 5, 7), T = 618.15;
  for (const dp of [0.8, 1.3, 2.5, 5]) {
    const cat = pellet({ name: 'NiMo', shape: 'trilobe', dp, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
    const r = hds(f, cat, { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400 });
    // single-phase Ergun on the liquid alone at 5 kg/m2 s, equivalent diameter 6 L (DERIVED), as a relative measure
    const de = 6 * cat.L, e = cat.void, rho = rhoT(sgOf(f), T), m = muOf(f, T), u = 5 / rho;
    const dpdz = 150 * m * u * (1 - e) ** 2 / (e ** 3 * de * de) + 1.75 * rho * u * u * (1 - e) / (e ** 3 * de);
    console.log(` ${dp.toFixed(1)} mm trilobe: effectiveness ${r.eta.toFixed(2)}, S out ${(r.out * 1e6).toFixed(0)} mg/kg, liquid-only Ergun ${(dpdz / 1e5 * 1000).toFixed(1)} mbar/m`);
  }
}

// ---------- check 6: pilot against commercial at one space velocity ----------
console.log('\n== check 6: the designed NiMo, type II, on diesel at 345 C, 6 MPa, LHSV 1.67, 400 Nm3/m3: bed height sets the mass fluxes');
{
  const f = feed('medium_crude', 5, 7), T = 618.15, sg = sgOf(f);
  const cat = pellet({ name: 'NiMo', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
  const rhoL = rhoT(sg, T), muL = muOf(f, T), sigma = 0.009, rhoG = 6e6 * 0.006 / (R * T); // sigma and the gas molar mass RECALLED
  for (const [name, H] of [['pilot, 1 m bed', 1], ['pilot, 2 m bed', 2], ['small unit, 6 m', 6], ['commercial, 12 m', 12], ['commercial, 24 m', 24]]) {
    const L = 1.67 * 999 * sg * H / 3600, G = 400 * 0.0899 * 1.5 * 1.67 * H / 3600; // gas mass x1.5 for the vaporised oil (FIT)
    const h = hydro(L, G, rhoL, muL, rhoG, sigma, 6 * cat.L, cat.void);
    const r = hds(f, cat, { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400, wet: h.wet }); // a liquid-limited rate scales with the wetted share
    console.log(` ${name.padEnd(18)} L ${L.toFixed(2)} G ${G.toFixed(3)} kg/m2 s: pressure drop ${(h.dpdz / 1e5 * 1000).toFixed(1)} mbar/m (${(h.dpdz * H / 1e5).toFixed(2)} bar), liquid saturation ${h.sat.toFixed(2)}, wetting ${h.wet.toFixed(2)}, S out ${(r.out * 1e6).toFixed(0)} mg/kg`);
  }
}

// ---------- check 7: what a recipe does (composition sweeps) ----------
console.log('\n== check 7: composition. A gamma alumina of 0.75 cm3/g and 10 nm (300 m2/g) unless stated; 1.3 mm trilobe, standard preparation');
{
  const f = feed('medium_crude', 5, 7), o = { T: 618.15, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400 };
  const sup = { Vp: 0.75, dpore: 10, macro: 0 };
  const promFor = (oxide, M, ratio, pair = 'Ni') => oxide / M * ratio / (1 - ratio) * PROM_M[pair]; // promoter oxide for an atomic ratio promoter / (promoter + base)
  const make = (sp, ox, more) => pellet({ name: 'recipe', shape: 'trilobe', dp: 1.3, ...onSupport(sp, ox), ...more });
  const line = c => `finished ${c.S.toFixed(0)} m2/g, ${c.Vp.toFixed(2)} cm3/g, ${c.dpore.toFixed(1)} nm; layer ${(c.theta * 100).toFixed(0)} % full; sites x${(c.sites / REF.sites).toFixed(2)}; diesel at 345 C, 6 MPa: ${(hds(f, c, o).out * 1e6).toFixed(0)} mg/kg`;
  console.log(' (a) molybdenum loading, nickel at the atomic ratio 0.3:');
  for (const m of [0.06, 0.10, 0.14, 0.18, 0.22, 0.26, 0.30, 0.34]) { const c = make(sup, { MoO3: m, prom: promFor(m, 143.94, 0.3) }); console.log(`   ${(m * 100).toFixed(0).padStart(2)} wt% MoO3, ${(c.prom * 100).toFixed(1)} wt% NiO: ${line(c)}`); }
  console.log(' (b) nickel at 18 wt% MoO3, by the atomic ratio Ni / (Ni + Mo):');
  for (const r of [0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6]) { const c = make(sup, { MoO3: 0.18, prom: promFor(0.18, 143.94, r) }); console.log(`   ${r.toFixed(1)} (${(c.prom * 100).toFixed(1)} wt% NiO): ${line(c)}`); }
  console.log(' (c) the pair, at equal atoms of base metal and the ratio 0.3; sulfur left on diesel at 345 C by hydrogen pressure, mg/kg:');
  const pairs = [['nickel-molybdenum', { MoO3: 0.18, prom: promFor(0.18, 143.94, 0.3) }, { pair: 'Ni' }], ['cobalt-molybdenum', { MoO3: 0.18, prom: promFor(0.18, 143.94, 0.3, 'Co') }, { pair: 'Co' }], ['nickel-tungsten', { WO3: 0.29, prom: promFor(0.29, 231.84, 0.3) }, { pair: 'NiW' }]];
  for (const [name, ox, more] of pairs) {
    const c = make(sup, ox, more), at = (P, m) => (hds(f, c, { ...o, P, pH2: P - 1, mode: m }).out * 1e6).toFixed(0);
    console.log(`   ${name.padEnd(18)} ${(c.S).toFixed(0)} m2/g, ${c.Vp.toFixed(2)} cm3/g; 3 MPa: ${at(3)}; 6 MPa: ${at(6)}; 10 MPa: ${at(10)}; hydrogenation function x${(c.sites / REF.sites * c.fn.hyd).toFixed(2)} (nitrogen removal, saturation, hydrogen use)`);
  }
  console.log(' (e) preparation and phosphorus on nickel-molybdenum; sulfur left on diesel at 345 C, 6 MPa, mg/kg:');
  for (const m of [0.18, 0.26]) {
    const ox = { MoO3: m, prom: promFor(m, 143.94, 0.3) }, std = make(sup, ox), che = make(sup, ox, { typeII: 1 });
    console.log(`   ${(m * 100).toFixed(0)} wt% MoO3: standard ${(hds(f, std, o).out * 1e6).toFixed(0)} (layer ${(std.theta * 100).toFixed(0)} % full), chelated ${(hds(f, che, o).out * 1e6).toFixed(0)}`);
  }
  for (const pw of [0, 0.01, 0.02, 0.04, 0.06]) {
    const c = make(sup, { MoO3: 0.18, prom: promFor(0.18, 143.94, 0.3), P2O5: pw });
    console.log(`   18 wt% MoO3 with ${(pw * 100).toFixed(0)} wt% P2O5 (P/Mo ${(pw / 141.94 * 2 / (0.18 / 143.94)).toFixed(2)}): finished ${c.S.toFixed(0)} m2/g, ${c.Vp.toFixed(2)} cm3/g; direct x${c.fn.dds.toFixed(2)}, hydrogenation x${c.fn.hyd.toFixed(2)}; ${(hds(f, c, o).out * 1e6).toFixed(0)} mg/kg`);
  }
  {
    const rin = { Vp: 1.26, dpore: 4000 * 1.26 / 180, macro: 0 }, oxr = { MoO3: 0.30, prom: 0.076 };
    const a = make(rin, oxr, { pair: 'Co' }), b = make(rin, oxr, { pair: 'Co', typeII: 1 }), F = c => DIRECT.easy * c.fn.dds + (1 - DIRECT.easy) * c.fn.hyd;
    const t0 = make(rin, { MoO3: 0.30, prom: 0 });
    console.log(`   Rinaldi 2010 (READ): 30 wt% MoO3 on 180 m2/g and 1.26 cm3/g: finished ${t0.S.toFixed(0)} m2/g and ${t0.Vp.toFixed(2)} cm3/g by the law, 116 and 0.72 measured`);
    console.log(`   the same with 7.6 wt% CoO (layer ${(a.theta * 100).toFixed(0)} % full), citric acid over none: on dibenzothiophene ${(b.sites * F(b) / (a.sites * F(a))).toFixed(1)}, measured 2.5; on a hydrogenation-route reaction ${(b.sites * b.fn.hyd / (a.sites * a.fn.hyd)).toFixed(1)}, not measured there (3 per site is the largest read; the limit of K0.8 is 2.5 +/- 0.5)`);
  }
  console.log(' (g) read recipes on the diesel at 6 MPa, LHSV 1.67 (the plant anchor: 8 to 14 mg/kg at 335 to 355 C; its catalyst is not stated; the sulfur law has no nitrogen term, a stated fit).');
  console.log('     The patent\'s preparation was not read: its two recipes run both ways.');
  for (const [name, sp, ox, more] of [
    ['nickel-molybdenum of 1994 (Ma)', { Vp: 0.679, dpore: 4000 * 0.679 / 333, macro: 0 }, { MoO3: 0.149, prom: 0.031 }, {}],
    ['nickel-molybdenum-phosphorus (US 11,420,193), standard', { Vp: 0.75, dpore: 4000 * 0.75 / 271, macro: 0 }, { MoO3: 0.25, prom: 0.047, P2O5: 0.041 }, {}],
    ['nickel-molybdenum-phosphorus (US 11,420,193), chelated', { Vp: 0.75, dpore: 4000 * 0.75 / 271, macro: 0 }, { MoO3: 0.25, prom: 0.047, P2O5: 0.041 }, { typeII: 1 }],
    ['cobalt-molybdenum-phosphorus (US 11,420,193), standard', { Vp: 0.75, dpore: 4000 * 0.75 / 271, macro: 0 }, { MoO3: 0.263, prom: 0.048, P2O5: 0.043 }, { pair: 'Co' }],
    ['cobalt-molybdenum-phosphorus (US 11,420,193), chelated', { Vp: 0.75, dpore: 4000 * 0.75 / 271, macro: 0 }, { MoO3: 0.263, prom: 0.048, P2O5: 0.043 }, { typeII: 1, pair: 'Co' }],
  ]) {
    const c = make(sp, ox, more), at = T => hds(f, c, { ...o, T }).out * 1e6;
    let a = 543.15, b = 673.15; for (let it = 0; it < 12; it++) { const m = (a + b) / 2; if (at(m) > 10) a = m; else b = m; }
    console.log(`   ${name}: finished ${c.S.toFixed(0)} m2/g, ${c.Vp.toFixed(2)} cm3/g; layer ${(c.theta * 100).toFixed(0)} % full; sites x${(c.sites / REF.sites).toFixed(2)}, direct x${c.fn.dds.toFixed(2)}, hydrogenation x${c.fn.hyd.toFixed(2)}; ${[608.15, 618.15, 628.15].map(T => at(T).toFixed(0)).join(', ')} mg/kg at 335, 345, 355 C; 10 mg/kg at ${((a + b) / 2 - 273.15).toFixed(0)} C`);
  }
  console.log(' (f) nickel against cobalt by the gas rate (less gas: more hydrogen sulfide), 18 wt% MoO3, 345 C, 4 MPa; sulfur left, mg/kg, at LHSV 4 and 1.67:');
  for (const gasRate of [100, 200, 400, 1000]) {
    const row = ['Ni', 'Co'].map(pr => { const c = make(sup, { MoO3: 0.18, prom: promFor(0.18, 143.94, 0.3, pr) }, { pair: pr }); return [4, 1.67].map(l => (hds(f, c, { ...o, P: 4, pH2: 3.5, h2oil: gasRate, lhsv: l }).out * 1e6).toFixed(0)).join(' and '); });
    console.log(`   ${String(gasRate).padStart(4)} Nm3/m3: nickel ${row[0]}; cobalt ${row[1]}`);
  }
  console.log(' (d) the support\'s pore diameter at 0.75 cm3/g and 18 wt% MoO3 with nickel: diesel, and calibration 2\'s residue at 400 C, 9.81 MPa, LHSV 0.5, at the start of a run:');
  const resid = feed('heavy_crude', 8, 12); { const s0 = mix(resid, resid.sulfur); resid.sulfur = resid.sulfur.map(x => x * 0.0574 / s0); }
  for (const dp of [6, 8, 10, 14, 20, 30]) {
    const sp = { Vp: 0.75, dpore: dp, macro: 0 }, ox = { MoO3: 0.18, prom: promFor(0.18, 143.94, 0.3) }, c = make(sp, ox);
    const r = life({ name: 'recipe', shape: 'trilobe', dp: 1.3, ...onSupport(sp, ox) }, resid, { T: 673.15, P: 9.81, pH2: 9.5, lhsv: 0.5, h2oil: 891 }, kM0, 0).rows[0];
    console.log(`   ${String(dp).padStart(2)} nm (${(3000 / dp).toFixed(0)} m2/g): finished ${c.S.toFixed(0)} m2/g, ${c.dpore.toFixed(1)} nm, layer ${(c.theta * 100).toFixed(0)} % full, sites x${(c.sites / REF.sites).toFixed(2)}; diesel ${(hds(f, c, o).out * 1e6).toFixed(0)} mg/kg; residue: ${(r.xS * 100).toFixed(0)} % of the sulfur, ${(r.xM * 100).toFixed(0)} % of the metals removed`);
  }
}

// ---------- K0.9: the fixture ----------
if (FIXTURE) {
  const plain = c => ({ S: c.S, Vp: c.Vp, dpore: c.dpore, macro: c.macro, epsP: c.epsP, rhoP: c.rhoP, bulk: c.bulk, void: c.void, L: c.L, theta: c.theta, promoterRatio: c.r, sites: c.sites, direct: c.fn.dds, hydrogenation: c.fn.hyd, kH2S: c.fn.kH2S });
  const designs = {
    reference: { shape: 'trilobe', dp: 1.72, ...TEXTURE },
    A: { shape: 'trilobe', dp: 1.3, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 },
    B: { shape: 'trilobe', dp: 1.3, Vp: 0.70, dpore: 22, macro: 0, MoO3: 0.06, prom: 0.015 },
    C: { shape: 'trilobe', dp: 1.3, Vp: 0.90, dpore: 22, macro: 0.3, MoO3: 0.06, prom: 0.015 },
    D: { shape: 'trilobe', dp: 2.5, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 },
    chelated: { shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 },
    cobalt: { shape: 'trilobe', dp: 1.3, ...TEXTURE, pair: 'Co' },
    quadrilobe: { shape: 'quadrilobe', dp: 1.2, ...TEXTURE, pair: 'Co' },
    ring: { shape: 'ring', dp: 4.8, Vp: 0.80, dpore: 18, macro: 0.2, MoO3: 0.06, prom: 0.015 },
  };
  const cats = Object.fromEntries(Object.entries(designs).map(([k, d]) => [k, pellet(d)]));
  const resid = feed('heavy_crude', 10, 12), diesel = feed('medium_crude', 5, 7);
  const tags = f => ({ w: f.w, sulfur: f.sulfur, nitrogen: f.nitrogen, nickel: f.nickel, vanadium: f.vanadium, asphaltenes: f.asphaltenes, resins: f.resins });
  const props = (f, T) => { const sg = sgOf(f), rhoL = rhoT(sg, T); return { sg, rhoL, muL: muOf(f, T), henryH2: henry(lamH2(T - 273.15, sg), rhoL), henryH2S: henry(lamH2S(T - 273.15), rhoL) }; };
  const temps = [593.15, 633.15, 663.15, 693.15], pairs = [[2e-4, 1e-6], [5e-4, 2e-5], [1.2e-3, 1e-4]]; // mol/cm3 of dissolved hydrogen and hydrogen sulfide
  const K = globalThis.kernel;
  const kernelSets = [['stangeland', 0.6, 0, 0.8], ['mohanty', null, 0.7, 0.37], ['stangeland', 1.0, -0.5, 1.0]];
  const trace = [], wearOp = { T: 673.15, P: 15, pH2: 13.5, lhsv: 0.8, h2oil: 500 };
  const wear = life(designs.A, resid, { ...wearOp, trace }, kM0, 380);
  const acidic = feed('medium_crude', 1, 12), acidOp = { T: 503.15, P: 2, pH2: 1.8, lhsv: 1, h2oil: 200 }; acidic.acid = acids(acidic, 2.6);
  const plugOp = { T: 618.15, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400, mode: 'four' }, satOp = { T: 648.15, P: 9, pH2: 8, lhsv: 1.0, h2oil: 600 };
  const zone = (({ xS, xM, xNi, xV, xA, shares }) => ({ sulfur: xS, metals: xM, nickel: xNi, vanadium: xV, asphaltenes: xA, classShares: shares }))(life(designs.B, resid, wearOp, kM0, 0).rows[0]);
  const holdStart = (() => { let a = 560, b = 760; for (let it = 0; it < 30; it++) { const m = (a + b) / 2; if (life(designs.B, resid, { ...wearOp, T: m }, kM0, 0).rows[0].xS > 0.6) b = m; else a = m; } return (a + b) / 2; })();
  const held = life(designs.B, resid, { ...wearOp, T: holdStart, hold: 0.6, Tlimit: LIFE_LIMIT }, kM0, 16000);
  const cutOp = { T: 673.15, P: 9.81, pH2: 9.5, lhsv: 0.5, h2oil: 891 };
  // the life of a setup as it stands (the owner, 2026-12-12: the reactor only simulates): no hold, one temperature, a row at each mark
  const standing = life(designs.B, resid, wearOp, kM0, 8000);
  const dieselRows = Object.fromEntries(diesel.w.map((w, i) => w > 0 ? [cuts[i].id, classes(diesel, i, 'four').map(([share, k360, size, direct]) => ({ share, k360, size, direct }))] : null).filter(Boolean));
  const bed = H => { const f = diesel, T = 618.15, sg = sgOf(f), c = cats.chelated, i = { L: 1.67 * 999 * sg * H / 3600, G: 400 * 0.0899 * 1.5 * 1.67 * H / 3600, rhoL: rhoT(sg, T), muL: muOf(f, T), rhoG: 6e6 * 0.006 / (R * T), sigma: 0.009, dp: 6 * c.L, void: c.void }; return { in: i, out: hydro(i.L, i.G, i.rhoL, i.muL, i.rhoG, i.sigma, i.dp, i.void) }; };
  const fixture = {
    written: 'node tools/catalyst-law/law.mjs --fixture',
    note: 'Constants and cases of the catalyst law check. Compare at a relative 1e-9. Units as in law.mjs: K, MPa, mol/cm3, cm3/g, nm, kg/m3, g s/cm3. Properties (density, viscosity, Henry constants) are inputs of a case: the build takes them from the engine.',
    constants: {
      R, KB, NA, E_S, ORDER_H2, RATIO_POWER, KH2S_370C: KH2S(643.15), KH2S_heat: 2761, DIRECT, PROM_D0, PROM_H0, H2_PER_S, SAT, PAIRS, CHELATED, RHO_OXIDE, promoterMolarMass: PROM_M, SHAPES, TAU,
      COVER, COVER_CAP, DEPOSIT_LOSS, SHELL_FLOOR, D_FREE, D_ASPH, macropore_nm: 100, SAT_RHO: satRho(), LIFE_LIMIT, holdStepHours: 100, holdApparentEnergy: 70e3,
      VM, RHOC, COKE_C, COKE_REF, COKE_F0, COKE_AHALF, COKE_RESIN, COKE_SURFACE, COKE_LAYER, COKE_DH, COKE_H0, COKE_COVERED, COKE_AGE, COKE_AGE_R0, FAST, TAUSLOW, E_M, T_M,
      classConstants360C: KG, lumps: LUMP, K_BOUND, BOUND_CAP, boundCarrier_nm: D_RESID_S, freeVanadium: kM0, nickelFactor: R_NI, enrichment: ENRICH, asphalteneConversion: KA0, E_A,
      maReference: MA_REF, kernelNitrogen: 0.6, K_NF, K_NB, N_CAP, E_N, ORDER_N, K_ACID, E_ACID, ORDER_ACID,
    },
    cases: {
      pellets: Object.fromEntries(Object.entries(designs).map(([k, d]) => [k, { design: d, out: plain(cats[k]) }])),
      effectiveness: [0.6, 0.96, 1.5, 2.6, 4.4, 5.0].flatMap(d => [593.15, 653.15, 693.15].map(T => { const muL = muOf(resid, T), Db = stokes(T, muL, d), De = Deff(Db, cats.A, d, cats.A.dpore), k = 1e-2; return { pellet: 'A', size: d, T, muL, k, bulkDiffusivity: Db, effectiveDiffusivity: De, effectiveness: De <= 0 ? 0 : eta(cats.A.L * Math.sqrt(k * cats.A.rhoP / 1000 / De)) }; })),
      sulfurTerms: ['reference', 'chelated', 'cobalt', 'B'].flatMap(c => temps.flatMap(T => pairs.map(([cH2, cH2S]) => { const [direct, hydrogenation] = press(T, cH2, cH2S, cats[c].fn.kH2S, 0), arr = Math.exp(-E_S / R * (1 / T - 1 / MA.T)); return { pellet: c, T, cH2, cH2S, direct, hydrogenation, arrhenius: arr, refractory: KG[3] * arr * cats[c].sites / REF.sites * (DIRECT.refractory * cats[c].fn.dds * direct + (1 - DIRECT.refractory) * cats[c].fn.hyd * hydrogenation) }; }))),
      cokeLevels: globalThis.cokeCases.map(c => { const o = cokeLevel(c[1], c[2], c[7], c[3], c[4] + 273.15, c[5]); return { name: c[0], S: c[1].S, sites: c[1].sites, hydrogenation: c[1].fn.hyd, asphaltenes: c[2], resins: c[7], sg: c[3], T: c[4] + 273.15, pH2: c[5], hydrogenAgainstReference: o.hydrogen, clear: o.clear, precursors: o.precursors, covered: cokeCovered(c[1]), level: o.cEq, aging: o.aging }; }),
      hydraulics: [1, 12].map(bed),
      kernel: { tb: K.tb, lo: K.lo, hi: K.hi, sets: kernelSets.map(([form, A, B, C]) => ({ form, A, B, C, rate: cuts.map((c, j) => (form === 'mohanty' ? K.rateM : K.rateS(A))(j)), products: cuts.map((c, j) => K.products(j, B, C, K.FORM[form])) })) },
      saturation: { capacity: cuts.map((c, i) => ({ id: c.id, ...aromatic(i), capacity: satCapacity(i) })), equilibrium: [593.15, 653.15, 693.15].flatMap(T => [2, 6, 15].map(pH2 => ({ T, pH2, share: satEq(T, pH2) }))),
        // the sites left by nitrogen, ammonia (kg/kg of oil) and aromatics (mol of hydrogen per kg), and a cut's rate at the share it holds, either side of the first step's end
        sites: [[0, 0, 6], [3e-4, 0, 6], [1e-5, 3e-4, 6], [2.5e-3, 1e-3, 9]].map(([nitrogen, ammonia, capacity]) => ({ nitrogen, ammonia, capacity, free: 1 / (1 + satHeld(nitrogen, ammonia, capacity)) })),
        rates: [['reference', diesel, 5], ['chelated', diesel, 5], ['B', resid, 11]].flatMap(([p, f, i]) => [618.15, 663.15].flatMap(T => [0, 0.2, 0.399, 0.4, 0.401, 0.7].map(held => { const c = cats[p], sg = sgOf(f), rhoL = rhoT(sg, T), muL = muOf(f, T), size = dMol(cuts[i].M, cuts[i].sg), k = 0.8, share = 0.6; return { pellet: p, T, sg, rhoL, muL, size, k, share, held, rate: satRate(k, share, held, c, c.bulk / 1000 * 3600 / (999 * sg / rhoL), Deff(stokes(T, muL, size), c, size, c.dpore)) }; }))),
        plug: { feed: tags(diesel), pellet: 'chelated', op: plugOp, properties: props(diesel, plugOp.T), out: saturation(diesel, cats.chelated, plugOp) }, plugOffReference: { feed: tags(diesel), pellet: 'reference', op: satOp, properties: props(diesel, satOp.T), referenceProperties: props(diesel, SAT.T0), out: saturation(diesel, cats.reference, satOp) } },
      sulfurPlug: { feed: tags(diesel), pellet: 'chelated', op: plugOp, steps: 400, properties: props(diesel, plugOp.T), classes: dieselRows, out: (({ s0, out, x, eta, h2 }) => ({ s0, out, x, eta, h2 }))(hds(diesel, cats.chelated, plugOp)) },
      nitrogenPlug: { diesel: { feed: tags(diesel), pellet: 'chelated', op: plugOp, properties: props(diesel, plugOp.T), out: hdn(diesel, cats.chelated, plugOp) }, residue: { feed: tags(resid), pellet: 'B', op: cutOp, properties: props(resid, cutOp.T), out: hdn(resid, cats.B, cutOp) } },
      acidPlug: { feed: { ...tags(acidic), acid: acidic.acid }, pellet: 'A', op: acidOp, properties: props(acidic, acidOp.T), out: hda(acidic, cats.A, acidOp) },
      residueZone: { feed: tags(resid), pellet: 'B', op: wearOp, properties: props(resid, wearOp.T), start: zone },
      standingRun: { feed: tags(resid), pellet: 'B', op: wearOp, slices: SLICES, stepHours: 20, properties: props(resid, wearOp.T), cokeReferenceProperties: props(resid, COKE_REF.T), classes: metalClasses(resid), cokeLevel: standing.cEq, cokeAging: standing.aging,
        course: standing.rows.map(r => ({ hours: r.t, sulfur: r.xS, nitrogen: hdn(resid, cats.B, wearOp, r.st).x, metals: r.xM, nickel: r.xNi, vanadium: r.xV, asphaltenes: r.xA, meanSiteActivity: r.st.aS, metalAverage: r.Mavg, metalTop: r.Mtop, cokeAverage: r.Cavg, aged: r.aged, mouthPoreTop: r.dsTop })) },
      heldRun: { feed: tags(resid), pellet: 'B', op: { ...wearOp, T: holdStart, hold: 0.6, Tlimit: LIFE_LIMIT }, end: held.eorT, course: held.rows.map(r => ({ hours: r.t, T: r.T, sulfur: r.xS, metals: r.xM })) },
      bedCut: { feed: tags(resid), pellet: 'B', op: cutOp, properties: props(resid, cutOp.T), onePiece: hds(resid, cats.B, cutOp).out, cutInTwoCapacityFirst: hds(resid, cats.B, { ...cutOp, memory: 'capacity' }).out },
      wear: { feed: tags(resid), pellet: 'A', op: wearOp, slices: SLICES, stepHours: 20, properties: props(resid, wearOp.T), classes: metalClasses(resid), cokeLevel: wear.cEq, cokeAging: wear.aging, firstSlice: trace },
    },
  };
  const file = path.join(root, 'tools', 'catalyst-law', 'catalyst-law.json'), text = JSON.stringify(fixture, null, 1) + '\n';
  const walk = (x, at) => { if (typeof x === 'number') must(Number.isFinite(x), 'the fixture holds a number that is not finite at ' + at); else if (x === null || x === undefined) must(at.endsWith('.A'), 'the fixture holds nothing at ' + at); else if (typeof x === 'object') for (const [k, v] of Object.entries(x)) walk(v, at + '.' + k); };
  walk(fixture, 'fixture');
  if (SLICES === 1) { fs.writeFileSync(file, text); console.log(`\n== fixture: ${file} (${(text.length / 1024).toFixed(0)} kB)`); } else console.log(`\n== no fixture written: LAW_SLICES=${SLICES}`);
}
