// Law check for the catalyst and trickle-bed design (documentation/2026-12-11-catalyst-trickle-bed).
// Not production code. Reads the bundled cuts and assays from src/main/resources and prints five checks.
// Run from the repository root: node tools/catalyst-law/law.mjs
// Marks in comments: READ (seen on a page; the review names the source), DERIVED, RECALLED, FIT (a game fit).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const data = path.join(root, 'src', 'main', 'resources', 'data', 'icheme', 'materials');
const json = (...p) => JSON.parse(fs.readFileSync(path.join(data, ...p), 'utf8'));
const cuts = [], visc = {}, assays = {};
for (let i = 1; i <= 12; i++) {
  const id = 'crude_pc' + String(i).padStart(2, '0'), p = json('properties', id + '.json'), el = p.thermochemistry.elements;
  cuts.push({
    id, nbp: p.normal_boiling_point_kelvin, M: p.molecular_weight_kg_per_mol * 1000, sg: p.standard_liquid_density_kg_per_m3 / 999.016,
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
  const sum = raw.reduce((x, y) => x + y, 0);
  const whole = (f) => cuts.reduce((x, c) => x + a.amounts[c.id] * f(c), 0);
  const fS = (a.targets.sulfur_mass_percent / 100) / whole(c => c.corrosion.sulfur_mass_percent / 100);
  const fA = (a.targets.asphaltenes_mass_percent / 100) / whole(c => c.content.asphaltenes);
  const fR = (a.targets.resins_mass_percent / 100) / whole(c => c.content.resins);
  const w = raw.map(x => x / sum);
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

// ---------- Korsten-Hoffmann 1996 pieces (READ from an open reproduction) ----------
const lamH2 = (Tc, rho20) => -0.559729 - 0.42947e-3 * Tc + 3.07539e-3 * Tc / rho20 + 1.94593e-6 * Tc * Tc + 0.835783 / (rho20 * rho20); // Nl/(MPa kg)
const lamH2S = Tc => Math.exp(3.3670 - 0.008470 * Tc);
const henry = (lam, rhoL) => 22.414 / (lam * rhoL / 1000) * 1000; // MPa cm3/mol; rhoL kg/m3
const kKH = T => 4.266e9 * Math.exp(-131993 / (R * T)); // cm3/(g s) (cm3/mol)^0.45, lumped VGO HDS, CoMo
const KH2S = T => 41769.84 * Math.exp(2761 / (R * T)); // cm3/mol

// ---------- catalyst design -> pellet ----------
const SHAPES = { // L = V/S of a long extrudate over its diameter (DERIVED), bed void (catalyst-structure.md section 7)
  sphere: { L: 1 / 6, void: 0.38 }, cylinder: { L: 1 / 4, void: 0.36 }, trilobe: { L: 0.1416, void: 0.43 },
};
const Fh = l => l >= 1 ? 0 : Math.pow(1 - l, 4); // hindrance, Spry and Sawyer form (RECALLED, paper on the fetch list)
const TAU = 4; // tortuosity (READ as an assumed 4, "typically 2-7")
function pellet(d) {
  const rhoS = 3.2; // g/cm3, alumina skeleton (RECALLED)
  const epsP = d.Vp * rhoS / (1 + d.Vp * rhoS);
  const rhoP = rhoS * (1 - epsP) * 1000; // kg/m3 of pellet
  const S = 4000 * d.Vp * (1 - d.macro) / d.dpore; // m2/g, cylindrical pores (checked: 127 vs 120, 204 vs 182 measured)
  const support = 1 - d.MoO3 - d.prom;
  const mono = 1.0e-3 * S * support; // kg MoO3 per kg catalyst at 4.2 Mo/nm2 (READ)
  const theta = d.MoO3 / mono;
  const dispersed = Math.min(d.MoO3, mono) * (1 - 0.5 * Math.max(theta - 1, 0)); // FIT above the monolayer
  const nMo = d.MoO3 / 143.94, nP = d.prom / 74.8, r = nP / (nP + nMo);
  const g = 0.1 + 0.9 * (r / 0.3) * Math.exp(1 - r / 0.3); // promoter volcano at 0.3 (FIT; optimum not confirmed by a read)
  const sh = SHAPES[d.shape];
  return { ...d, epsP, rhoP, S, theta, r, sites: dispersed * g * (d.typeII || 1), L: sh.L * d.dp * 1e-3, void: sh.void, bulk: rhoP * (1 - sh.void) };
}
const dMol = (M, rho) => 2 * Math.cbrt(3 * M / (4 * Math.PI * rho * NA)) * 1e7; // nm, M g/mol, rho g/cm3 (DERIVED: 0.96 nm at 250 g/mol)
const stokes = (T, muPas, dnm) => KB * T / (3 * Math.PI * muPas * dnm * 1e-9); // m2/s
function Deff(D, p, dm, dmeso) { // parallel macro (100 nm) and meso paths
  return D / TAU * (p.epsP * p.macro * Fh(dm / 100) + p.epsP * (1 - p.macro) * Fh(dm / Math.max(dmeso, 1e-9)));
}
const eta = phi => phi < 1e-6 ? 1 : Math.tanh(phi) / phi;

// ---------- sulfur classes per cut (FIT anchored on the four-group data 36:8:3:1 and shares 39/20/26/15, READ) ----------
const tbC = i => cuts[i].nbp - 273.15;
const lerp = (x, x0, x1, y0, y1) => y0 + (y1 - y0) * Math.min(1, Math.max(0, (x - x0) / (x1 - x0)));
const hardShare = i => lerp(tbC(i), 270, 350, 0, 0.6);
const relEasy = i => Math.exp(lerp(tbC(i), 260, 350, Math.log(36), Math.log(8))) * Math.exp(lerp(tbC(i), 350, 700, 0, Math.log(0.5)));
const relHard = i => lerp(tbC(i), 300, 350, 3, 1.5) * Math.exp(lerp(tbC(i), 350, 700, 0, Math.log(0.5)));
const E_EASY = 120e3, E_HARD = 145e3, T0 = 643.15; // J/mol (FIT inside the read ranges: lumped 132, facile/refractory 142/170)

// reference catalyst of the kinetics: a 1990s commercial CoMo extrudate (its texture is not in the reproduction: RECALLED typical)
const REF = pellet({ name: 'reference CoMo (1996)', shape: 'cylinder', dp: 1.3, Vp: 0.5, dpore: 9, macro: 0, MoO3: 0.14, prom: 0.035 });

// one isothermal plug of HDS on a feed; returns sulfur out (kg/kg) and the classes
function hds(f, cat, o, kS0, state) {
  const T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T);
  const HH2 = henry(lamH2(T - 273.15, sg), rL), HH2S = henry(lamH2S(T - 273.15), rL);
  const gas = o.h2oil / 0.022414 / (999 * sg); // mol H2 per kg oil
  const cH2 = Math.pow(o.pH2 / HH2, 0.45);
  const tau = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL); // g s / cm3
  let e = f.w.map((w, i) => w * f.sulfur[i] * (1 - hardShare(i))), h = f.w.map((w, i) => w * f.sulfur[i] * hardShare(i));
  const s0 = e.reduce((x, y) => x + y, 0) + h.reduce((x, y) => x + y, 0);
  const steps = 400; let etaSum = 0, etaN = 0;
  for (let s = 0; s < steps; s++) {
    const sNow = e.reduce((x, y) => x + y, 0) + h.reduce((x, y) => x + y, 0);
    const nH2S = (s0 - sNow) / 0.032065; // mol per kg oil
    const pH2S = o.P * nH2S / (gas + nH2S);
    const inh = Math.pow(1 + KH2S(T) * pH2S / HH2S, 2);
    for (let i = 0; i < N; i++) {
      if (f.w[i] <= 0) continue;
      const dm = dMol(cuts[i].M, cuts[i].sg), D = stokes(T, muL, dm);
      for (const cls of [0, 1]) {
        const rel = cls ? relHard(i) : relEasy(i), E = cls ? E_HARD : E_EASY;
        const kInt = kS0 * rel * Math.exp(-E / R * (1 / T - 1 / T0)) * cat.sites / REF.sites * (state ? state.aS : 1); // cm3/(g s) units of KH's k
        const kv = kInt * cH2 / inh * cat.rhoP / 1000; // 1/s per pellet volume (cm3 liquid per cm3 pellet per s)
        const De = state ? state.De(D, dm) : Deff(D, cat, dm, cat.dpore);
        const et = eta(cat.L * Math.sqrt(kv / De));
        etaSum += et; etaN++;
        const k1 = kInt * et * cH2 / inh * (tau / steps);
        if (cls) h[i] *= Math.exp(-k1); else e[i] *= Math.exp(-k1);
      }
    }
  }
  const out = e.reduce((x, y) => x + y, 0) + h.reduce((x, y) => x + y, 0);
  return { s0, out, x: 1 - out / s0, eta: etaSum / etaN, hard: h.reduce((x, y) => x + y, 0) };
}

// calibration: the class constants reproduce KH's lumped k on VGO (pc08, pc09) at 370 C, 10 MPa at 90 % conversion, no H2S
function calibrate() {
  const f = feed('medium_crude', 8, 9), T = 643.15, sg = sgOf(f), rL = rhoT(sg, T);
  const cH2 = Math.pow(10 / henry(lamH2(370, sg), rL), 0.45);
  // LHSV at which KH's first-order k gives 90 %
  const kt = -Math.log(0.1); // k cH2 tau = 2.303
  const tau = kt / (kKH(T) * cH2); // g s/cm3
  const lhsv = REF.bulk / 1000 * 3600 / tau * rL / (999 * sg);
  let lo = 1e-6, hi = 10;
  for (let it = 0; it < 60; it++) {
    const m = Math.sqrt(lo * hi);
    const x = hds(f, REF, { T, P: 10, pH2: 10, lhsv, h2oil: 1e7 }, m).x; // huge gas: no inhibition
    if (x > 0.9) hi = m; else lo = m;
  }
  return { kS0: Math.sqrt(lo * hi), lhsv };
}
const cal = calibrate();
console.log('== calibration: class constants on KH lumped k (VGO, 370 C, 10 MPa, 90 %)');
console.log(` kS0 = ${cal.kS0.toExponential(3)} (KH units), LHSV at 90 % = ${cal.lhsv.toFixed(2)} 1/h, reference pellet: S ${REF.S.toFixed(0)} m2/g, theta ${REF.theta.toFixed(2)}, bulk ${REF.bulk.toFixed(0)} kg/m3`);

// ---------- check 1: diesel desulfurisation depth against the industrial anchor ----------
console.log('\n== check 1: diesel HDS (medium crude pc05-pc07), anchor: 0.55-0.99 wt% S -> 8-14 ppm at 335-355 C, LHSV 1.67 (READ)');
{
  const f = feed('medium_crude', 5, 7);
  // typeII: the more active sulfide phase of a catalyst made with phosphorus or a chelating agent, about twice type I (excerpt; FIT)
  const plain = pellet({ name: 'designed NiMo', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05 });
  const modern = pellet({ name: 'designed NiMo, type II', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
  console.log(` feed S ${(mix(f, f.sulfur) * 100).toFixed(3)} wt%, hard share ${(f.w.reduce((x, w, i) => x + w * f.sulfur[i] * hardShare(i), 0) / mix(f, f.sulfur)).toFixed(2)}`);
  for (const cat of [REF, plain, modern]) {
    for (const T of [618.15, 628.15, 643.15]) {
      const r = hds(f, cat, { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400 }, cal.kS0);
      console.log(` ${cat.name.padEnd(24)} ${(T - 273.15).toFixed(0)} C: S out ${(r.out * 1e6).toFixed(0).padStart(6)} mg/kg, conversion ${(r.x * 100).toFixed(2)} %, mean effectiveness ${r.eta.toFixed(2)}, sites x${(cat.sites / REF.sites).toFixed(2)}`);
    }
  }
}

// ---------- check 2: residue, small-pore active against wide-pore catalyst over a run ----------
console.log('\n== check 2: heavy crude vacuum residue (pc10-pc12), 400 C, 15 MPa, LHSV 0.8, 500 Nm3/m3');
function life(design, f, o, kS0, kM0, hours, classes) {
  const cat = pellet(design), n = 20, T = o.T, sg = sgOf(f), rL = rhoT(sg, T), muL = muOf(f, T);
  // two metal classes (READ: a facile share of 0.67 in two parallel first-order reactions): free porphyrins of 1.5 nm,
  // and metal held in asphaltene clusters of 5.0 nm (READ sizes)
  const CLS = classes || [{ share: 0.67, d: 1.5 }, { share: 0.33, d: 5.0 }];
  const VM = 0.351; // cm3 of sulfide per g of metal, V3S4 and Ni3S2 at V:Ni 2.7 (DERIVED from recalled densities)
  const RHOC = 1.4e3, CS = 1.0e-3; // coke kg/m3; equilibrium coke 1.0e-3 g/m2 on residue (FIT: 0.20 g/g at 204 m2/g; recalled 15-25 wt%)
  const feedFactor = 0.3 + 0.7 * Math.min(1, (mix(f, f.asphaltenes) + mix(f, f.resins)) / 0.3);
  const cEq = CS * cat.S * feedFactor, TAUC = 60; // h (READ: coke grows strongly to about 200 h)
  const oilPerCat = o.lhsv * 999 * sg / cat.bulk; // kg oil per kg catalyst per hour
  const metal0 = mix(f, f.nickel) + mix(f, f.vanadium);
  const sl = Array.from({ length: n }, () => ({ M: 0, C: 0, Mo: 0, fw: 0 })); // Mo: metal in the outer shell, fw: sum of dM x shell share
  const rows = []; let t = 0, next = 0, dead = null; const dt = 20, marks = [0, 100, 500, 1000, 2000, 4000, 8000];
  while (t <= hours + 1e-9) {
    const metal = CLS.map(c => metal0 * c.share);
    const tauSlice = cat.bulk / 1000 * 3600 / (o.lhsv * 999 * sg / rL) / n; // g s/cm3 per slice
    const states = [];
    for (const s of sl) {
      const tc = s.C / (cat.S * 1e3 * RHOC) * 1e9; // nm of coke on the wall
      const dc = Math.max(0.1, cat.dpore - 2 * tc);
      const vpc = cat.Vp * (1 - cat.macro) * Math.pow(dc / cat.dpore, 2);
      const fo = s.fm ?? 1; // the pore mouth layer's share of the pellet: the thinnest fresh shell of the classes
      const th = Math.min(1, s.Mo * VM / (fo * vpc));
      const ds = dc * Math.sqrt(1 - th);
      const aC = 1 - 0.4 * Math.min(1.5, s.C / (CS * cat.S)); // sites under coke (READ: activity to 60-80 % in 100 h)
      const act = kM0 * cat.sites * aC * (1 - 0.7 * th); // deposits keep 30 % of the sites' activity (FIT)
      const removed = [], fc = [];
      CLS.forEach((c, k) => {
        const De = Deff(stokes(T, muL, c.d), cat, c.d, ds);
        const et = De <= 0 ? 0 : eta(cat.L * Math.sqrt(act * cat.rhoP / 1000 / De));
        fc[k] = Math.min(1, Math.max(1e-3, et));
        removed[k] = et <= 0 ? 0 : metal[k] * (1 - Math.exp(-act * et * tauSlice));
        metal[k] -= removed[k];
      });
      states.push({ s, dc, ds, th, fo, aC, removed, fc });
    }
    const xM = 1 - (metal[0] + metal[1]) / metal0;
    const mark = next < marks.length && t >= marks[next] - 1e-9;
    if (mark || t % 200 === 0) {
      const mean = k => states.reduce((x, y) => x + y[k], 0) / n;
      const fM = mean('fo'), dsM = mean('ds'), dcM = mean('dc'), thM = mean('th');
      const st = {
        aS: mean('aC') * (1 - fM * thM),
        De: (Db, dm) => { const a = Deff(Db, cat, dm, dsM), b = Deff(Db, cat, dm, dcM); return a <= 0 ? 1e-30 : 1 / (fM / a + (1 - fM) / b); },
      };
      const s = hds(f, cat, { T, P: o.P, pH2: o.pH2, lhsv: o.lhsv, h2oil: o.h2oil }, kS0, st);
      if (dead === null && rows.length > 0 && (s.x < 0.5 * rows[0].xS || xM < 0.25 * rows[0].xM)) dead = t;
      if (mark) {
        rows.push({ t, xS: s.x, xM, Mtop: sl[0].M, Mavg: sl.reduce((x, y) => x + y.M, 0) / n, dsTop: states[0].ds, fTop: states[0].fo });
        next++;
      }
    }
    for (const q of states) {
      const s2 = q.s, k = oilPerCat * n * dt; // kg metal per kg catalyst of the slice
      if (s2.fm == null) s2.fm = Math.min(q.fc[0], q.fc[1]);
      // each class lays its deposit over its own shell; the mouth layer takes its share of every class
      const toOuter = q.removed[1] * k * Math.min(1, s2.fm / q.fc[1]) + q.removed[0] * k * Math.min(1, s2.fm / q.fc[0]);
      s2.M += (q.removed[0] + q.removed[1]) * k;
      s2.Mo += toOuter;
      s2.C += (cEq - s2.C) * (1 - Math.exp(-dt / TAUC));
    }
    t += dt;
  }
  return { cat, rows, cEq, dead };
}
{
  const f = feed('heavy_crude', 10, 12);
  console.log(` feed: S ${(mix(f, f.sulfur) * 100).toFixed(2)} wt%, Ni ${(mix(f, f.nickel) * 1e6).toFixed(0)} V ${(mix(f, f.vanadium) * 1e6).toFixed(0)} mg/kg, asphaltenes ${(mix(f, f.asphaltenes) * 100).toFixed(1)} wt%, viscosity at 400 C ${(muOf(f, 673.15) * 1e3).toFixed(2)} mPa s`);
  const o = { T: 673.15, P: 15, pH2: 13.5, lhsv: 0.8, h2oil: 500 };
  const A = { name: 'A small pore, active', shape: 'trilobe', dp: 1.3, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 };
  const B = { name: 'B wide pore', shape: 'trilobe', dp: 1.3, Vp: 0.70, dpore: 22, macro: 0, MoO3: 0.06, prom: 0.015 };
  const C = { name: 'C wide pore, bimodal', shape: 'trilobe', dp: 1.3, Vp: 0.90, dpore: 22, macro: 0.3, MoO3: 0.06, prom: 0.015 };
  const D = { name: 'D as A, 2.5 mm', shape: 'trilobe', dp: 2.5, Vp: 0.613, dpore: 12, macro: 0, MoO3: 0.15, prom: 0.035 };
  // metals constant: fitted so that the fresh wide-pore catalyst removes 60 % of the metals at these conditions (FIT)
  let lo = 1e-6, hi = 1e3;
  for (let it = 0; it < 50; it++) { const m = Math.sqrt(lo * hi); const r = life(B, f, o, cal.kS0, m, 0); if (r.rows[0].xM > 0.6) hi = m; else lo = m; }
  const kM0 = Math.sqrt(lo * hi);
  for (const d of [A, B, C, D]) {
    const r = life(d, f, o, cal.kS0, kM0, 8000);
    console.log(` ${d.name}: S ${r.cat.S.toFixed(0)} m2/g, theta ${r.cat.theta.toFixed(2)}, bulk ${r.cat.bulk.toFixed(0)} kg/m3, equilibrium coke ${(r.cEq * 100).toFixed(1)} wt%, end of life (half the fresh HDS or a quarter of the fresh HDM): ${r.dead === null ? 'beyond 8000' : r.dead} h`);
    console.log('   hours  HDS %  HDM %  metals top/mean (g per 100 g)  pore mouth nm  outer shell share');
    for (const x of r.rows) console.log(`   ${String(x.t).padStart(5)}  ${(x.xS * 100).toFixed(1).padStart(5)}  ${(x.xM * 100).toFixed(1).padStart(5)}  ${(x.Mtop * 100).toFixed(1).padStart(6)} / ${(x.Mavg * 100).toFixed(1).padStart(5)}             ${x.dsTop.toFixed(1).padStart(5)}        ${x.fTop.toFixed(2)}`);
  }
  // sensitivity: which assumption about the metals' carriers the order of A and B rests on
  console.log(' sensitivity of the order of A and B to the metals\' classes (the metals constant fitted again for each):');
  const variants = [
    ['clusters 0.33 at 5 nm (the check above)', [{ share: 0.67, d: 1.5 }, { share: 0.33, d: 5.0 }]],
    ['clusters 0.15 at 5 nm', [{ share: 0.85, d: 1.5 }, { share: 0.15, d: 5.0 }]],
    ['clusters 0.50 at 5 nm', [{ share: 0.50, d: 1.5 }, { share: 0.50, d: 5.0 }]],
    ['clusters 0.33 at 3 nm', [{ share: 0.67, d: 1.5 }, { share: 0.33, d: 3.0 }]],
    ['one class of 2 nm', [{ share: 0.5, d: 2.0 }, { share: 0.5, d: 2.0 }]],
    ['one class of 1.5 nm', [{ share: 0.5, d: 1.5 }, { share: 0.5, d: 1.5 }]],
  ];
  for (const [name, cls] of variants) {
    let a = 1e-6, b = 1e3;
    for (let it = 0; it < 50; it++) { const m = Math.sqrt(a * b); const r = life(B, f, o, cal.kS0, m, 0, cls); if (r.rows[0].xM > 0.6) b = m; else a = m; }
    const k = Math.sqrt(a * b), out = [];
    for (const d of [A, B]) {
      const r = life(d, f, o, cal.kS0, k, 8000, cls), last = r.rows[r.rows.length - 1], at2 = r.rows.find(x => x.t === 2000);
      out.push(`${d.name[0]}: fresh ${(r.rows[0].xS * 100).toFixed(0)}/${(r.rows[0].xM * 100).toFixed(0)} %, 2000 h ${(at2.xS * 100).toFixed(0)}/${(at2.xM * 100).toFixed(0)} %, 8000 h ${(last.xS * 100).toFixed(0)}/${(last.xM * 100).toFixed(0)} %, end ${r.dead === null ? '>8000' : r.dead} h, mouth share ${last.fTop.toFixed(2)}`);
    }
    console.log(`  ${name.padEnd(40)} ${out.join(' | ')}`);
  }
}

// ---------- check 3: hydrocracking, hydrogen by the cuts' formulas ----------
console.log('\n== check 3: hydrocracking of medium crude VGO (pc08, pc09): hydrogen taken = products\' formula hydrogen less the feed\'s');
{
  const f = feed('medium_crude', 8, 9);
  const hw = i => cuts[i].hw / 100;
  const hFeed = mix(f, cuts.map((c, i) => hw(i)));
  const gasH = 0.4 * 0.1734 + 0.2 * 0.1734 + 0.3 * 0.1829 + 0.1 * 0.2011; // isobutane, n-butane, propane, ethane mass shares (FIT slate)
  const slates = { // mass shares of the product (FIT; a full-conversion and a mild slate)
    'full conversion, 90 %': { gas: 0.05, cuts: { 0: 0.08, 1: 0.12, 2: 0.14, 3: 0.17, 4: 0.17, 5: 0.12, 6: 0.05 }, feed: 0.10 },
    'once through, 60 %': { gas: 0.025, cuts: { 0: 0.03, 1: 0.06, 2: 0.08, 3: 0.10, 4: 0.12, 5: 0.11, 6: 0.075 }, feed: 0.40 },
    'mild, 30 %': { gas: 0.01, cuts: { 2: 0.02, 3: 0.04, 4: 0.07, 5: 0.08, 6: 0.08 }, feed: 0.70 },
  };
  for (const [name, s] of Object.entries(slates)) {
    const tot = s.gas + s.feed + Object.values(s.cuts).reduce((x, y) => x + y, 0);
    // carbon balance fixes the hydrogen: products (1 + h) kg per kg feed with the slate's mass shares
    const hProd = (s.gas * gasH + s.feed * hFeed + Object.entries(s.cuts).reduce((x, [i, w]) => x + w * hw(+i), 0)) / tot;
    const h = (1 - hFeed) / (1 - hProd) - 1; // kg H2 per kg feed, carbon exact
    const nm3 = h / 0.002016 * 0.022414 * 999 * sgOf(f);
    const heat = h / 0.002016 * 49e3; // J per kg feed at 49 kJ per mol H2 (READ excerpt, Van Driesen)
    const cp = 2900 + (1200 / 0.022414 / (999 * sgOf(f))) * 29.5; // oil 2.9 kJ/kg K (RECALLED) plus 1200 Nm3/m3 of hydrogen
    console.log(` ${name.padEnd(24)} feed H ${(hFeed * 100).toFixed(2)} wt% -> products ${(hProd * 100).toFixed(2)} wt%: hydrogen ${(h * 100).toFixed(2)} wt% of feed = ${nm3.toFixed(0)} Nm3/m3, adiabatic rise ${(heat / cp).toFixed(0)} K without quench`);
  }
  // hydrotreating part of the same feed: sulfur and nitrogen
  const s = mix(f, f.sulfur), nN = mix(f, f.nitrogen);
  const hHDS = s / 0.032065 * 4 * 0.002016, hHDN = nN / 0.014007 * 6 * 0.002016;
  console.log(` the same feed's sulfur (${(s * 100).toFixed(2)} wt%) at 4 H2 per S: ${(hHDS * 100).toFixed(2)} wt%; nitrogen (${(nN * 1e6).toFixed(0)} mg/kg) at 6 H2 per N: ${(hHDN * 100).toFixed(3)} wt%`);
}

// ---------- check 4: one catalyst design at three particle sizes (the design trade the player sees) ----------
console.log('\n== check 4: particle size of the designed NiMo on diesel at 345 C (effectiveness against Ergun pressure drop)');
{
  const f = feed('medium_crude', 5, 7), T = 618.15;
  for (const dp of [0.8, 1.3, 2.5, 5]) {
    const cat = pellet({ name: 'NiMo', shape: 'trilobe', dp, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
    const r = hds(f, cat, { T, P: 6, pH2: 5, lhsv: 1.67, h2oil: 400 }, cal.kS0);
    // single-phase Ergun on the liquid alone at 5 kg/m2 s, equivalent diameter 6 L (DERIVED), as a relative measure
    const de = 6 * cat.L, e = cat.void, rho = rhoT(sgOf(f), T), m = muOf(f, T), u = 5 / rho;
    const dpdz = 150 * m * u * (1 - e) ** 2 / (e ** 3 * de * de) + 1.75 * rho * u * u * (1 - e) / (e ** 3 * de);
    console.log(` ${dp.toFixed(1)} mm trilobe: effectiveness ${r.eta.toFixed(2)}, S out ${(r.out * 1e6).toFixed(0)} mg/kg, liquid-only Ergun ${(dpdz / 1e5 * 1000).toFixed(1)} mbar/m`);
  }
}

// ---------- check 5: pilot against commercial at one space velocity (Larachi 1991 and Al-Dahhan and Dudukovic 1995, READ) ----------
console.log('\n== check 5: the designed NiMo on diesel at 345 C, 6 MPa, LHSV 1.67, 400 Nm3/m3: bed height sets the mass fluxes');
{
  const f = feed('medium_crude', 5, 7), T = 618.15, sg = sgOf(f);
  const cat = pellet({ name: 'NiMo', shape: 'trilobe', dp: 1.3, Vp: 0.55, dpore: 8.5, macro: 0, MoO3: 0.22, prom: 0.05, typeII: 2 });
  const rhoL = rhoT(sg, T), muL = muOf(f, T), sigma = 0.009, rhoG = 6e6 * 0.006 / (R * T), g = 9.81; // sigma and the gas molar mass RECALLED
  const dp = 6 * cat.L, e = cat.void;
  for (const [name, H] of [['pilot, 1 m bed', 1], ['pilot, 2 m bed', 2], ['small unit, 6 m', 6], ['commercial, 12 m', 12], ['commercial, 24 m', 24]]) {
    const L = 1.67 * 999 * sg * H / 3600, G = 400 * 0.0899 * 1.5 * 1.67 * H / 3600; // gas mass x1.5 for the vaporised oil (FIT)
    const XG = G / L * Math.sqrt(rhoL / rhoG), ReL = L * dp / muL, WeL = L * L * dp / (rhoL * sigma);
    const kap = Math.pow(XG * ReL * WeL, 0.25), fLG = (31.3 + 17.3 / Math.sqrt(kap)) / Math.pow(kap, 1.5);
    const dh = dp * Math.cbrt(16 * e ** 3 / (9 * Math.PI * (1 - e) ** 2));
    const dpdz = fLG * 2 * G * G / (dh * rhoG);
    const sat = 1 - Math.pow(10, -1.22 * Math.pow(WeL, 0.15) / (Math.pow(XG, 0.15) * Math.pow(ReL, 0.2)));
    const ReW = L * dp / (muL * (1 - e)), Ga = dp ** 3 * rhoL ** 2 * g * e ** 3 / (muL ** 2 * (1 - e) ** 3);
    const wet = Math.min(1, 1.104 * Math.cbrt(ReW) * Math.pow((1 + dpdz / (rhoL * g)) / Ga, 1 / 9));
    const r = hds(f, cat, { T, P: 6, pH2: 5, lhsv: 1.67 / wet, h2oil: 400 }, cal.kS0); // a liquid-limited rate scales with the wetted share
    console.log(` ${name.padEnd(18)} L ${L.toFixed(2)} G ${G.toFixed(3)} kg/m2 s: pressure drop ${(dpdz / 1e5 * 1000).toFixed(1)} mbar/m (${(dpdz * H / 1e5).toFixed(2)} bar), liquid saturation ${sat.toFixed(2)}, wetting ${wet.toFixed(2)}, S out ${(r.out * 1e6).toFixed(0)} mg/kg`);
  }
}
