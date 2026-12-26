// Law check for the pressure swing adsorption design (documentation/2026-12-25-pressure-swing-adsorption).
// Not production code. One bed is simulated through a whole cycle (the other beds are the same bed, shifted in time);
// the gas a bed gives another in a step is kept and received later in the same cycle.
// Run from the repository root: node tools/psa-law/law.mjs [case ...]
// Marks in adsorbents.json: READ (seen on the paper's own page), DERIVED, RECALLED (from memory, to be read before the build).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const DATA = JSON.parse(fs.readFileSync(path.join(here, 'adsorbents.json'), 'utf8'));
const R = 8.314462618, ATM = 101325, G = 9.80665;
const sum = a => { let s = 0; for (const x of a) s += x; return s; };

// ---------------- the isotherm ----------------
// Loading ratio correlation (extended Langmuir-Freundlich): q_i = qm_i B_i p_i^n_i / (1 + sum_j B_j p_j^n_j),
// qm = k1 + k2 T (mol/kg), B = k3 exp(k4 / T) (atm^-n), n = k5 + k6 / T; p in atm. Langmuir is k5 = 1, k6 = 0.
// A gas may carry a second site (k2, the same six constants): the loading is the sum of the two, each site with its own
// competition (a dual-site Langmuir is two sites with k5 = 1, k6 = 0).
function compile(adsorbent, comps, layer = {}) {
  const a = DATA.adsorbents[adsorbent];
  if (!a) throw new Error('no adsorbent ' + adsorbent);
  const C = comps.length, heat = new Float64Array(C), ldf = new Float64Array(C), has = new Uint8Array(C);
  const two = comps.some(c => a.gases[c]?.k2), sites = Array.from({ length: two ? 2 : 1 }, () => Array.from({ length: 6 }, () => new Float64Array(C)));
  comps.forEach((c, i) => {
    const g = a.gases[c];
    if (!g) return;
    has[i] = 1;
    for (let m = 0; m < 6; m++) { sites[0][m][i] = g.k[m]; if (g.k2) sites[1][m][i] = g.k2[m]; }
    heat[i] = g.heat;
    ldf[i] = g.ldf;
  });
  const epsT = a.bedVoid + (1 - a.bedVoid) * a.pelletVoid;
  return { name: adsorbent, rhoB: layer.bulkDensity ?? a.bulkDensity, eps: a.bedVoid, epsT, cps: a.heatCapacity, dp: a.pelletDiameter, rhoP: a.pelletDensity, sites, heat, ldf, has, C };
}

// ---------------- a bed ----------------
class Bed {
  constructor(diameter, layers, comps, cells) {
    this.comps = comps;
    this.C = comps.length;
    this.n = cells;
    this.area = Math.PI * diameter * diameter / 4;
    this.length = sum(layers.map(l => l.height));
    const C = this.C, dz = this.length / cells;
    this.cp = Float64Array.from(comps, c => DATA.compounds[c].cp);
    this.layerOf = [];
    const compiled = layers.map(l => compile(l.adsorbent, comps, l));
    this.layers = compiled;
    this.mass = new Float64Array(cells);
    this.vg = new Float64Array(cells);
    this.solid = new Float64Array(cells); // J/K of the adsorbent
    let z0 = 0, li = 0, top = layers[0].height;
    for (let j = 0; j < cells; j++) {
      const mid = (j + .5) * dz;
      while (mid > top && li < layers.length - 1) top += layers[++li].height;
      const L = compiled[li];
      this.layerOf.push(L);
      this.mass[j] = L.rhoB * this.area * dz;
      this.vg[j] = L.epsT * this.area * dz;
      this.solid[j] = this.mass[j] * L.cps;
    }
    this.g = new Float64Array(cells * C); // gas, mol
    this.q = new Float64Array(cells * C); // adsorbed, mol/kg
    this.T = new Float64Array(cells);
    this.P = 0;
    // work
    this.g2 = new Float64Array(cells * C);
    this.q2 = new Float64Array(cells * C);
    this.T2 = new Float64Array(cells);
    this.flow = new Float64Array(cells + 1);
    this.tot = new Float64Array(cells);
    this.steps = 0;
    this.wall = null;
  }

  /** A laboratory column's wall (a plant's bed has none in the model): w = { inner, outer (m), density, heatCapacity, inside, outside (W/(m2 K)), ambient (K) }. */
  walled(w, diameter) {
    const dz = this.length / this.n;
    this.wall = { cap: Math.PI / 4 * (w.outer ** 2 - w.inner ** 2) * dz * w.density * w.heatCapacity, inside: w.inside * Math.PI * diameter * dz, outside: w.outside * Math.PI * w.outer * dz, ambient: w.ambient, T: new Float64Array(this.n).fill(w.ambient) };
  }

  /** Fills the bed with gas of shares y at P and T, the adsorbent in equilibrium with it times `loaded` (0: clean). */
  fill(y, P, T, loaded) {
    const { C, n } = this;
    this.P = P;
    this.reference = T;
    for (let j = 0; j < n; j++) {
      this.T[j] = T;
      const tot = P * this.vg[j] / (R * T), L = this.layerOf[j];
      const qe = equilibrium(L, y, P, T);
      for (let i = 0; i < C; i++) {
        this.g[j * C + i] = tot * y[i];
        this.q[j * C + i] = loaded * qe[i];
      }
    }
  }

  inventory(out) {
    const { C, n } = this;
    out.fill(0);
    for (let j = 0; j < n; j++) for (let i = 0; i < C; i++) out[i] += this.g[j * C + i] + this.mass[j] * this.q[j * C + i];
    return out;
  }

  /**
   * What the bed stores besides its gas's own heat, J: the adsorbent's heat from the first fill's temperature, less the heat of adsorption
   * given off, less the pressure's work (flows carry enthalpy, the gas holds P V less). With the held gas's heat it is what a step conserves.
   */
  stored() {
    const { C, n } = this;
    let s = 0;
    for (let j = 0; j < n; j++) {
      const L = this.layerOf[j];
      s += this.solid[j] * (this.T[j] - this.reference) - this.P * this.vg[j];
      for (let i = 0; i < C; i++) s -= L.heat[i] * this.mass[j] * this.q[j * C + i];
    }
    return s;
  }

  /**
   * One time step. bc: { mode, a, b, P, feed: {y, T}, back: {y, T} }.
   *   a: flow into the bed at the feed end, mol/s (negative: out); b: into the bed at the product end.
   *   mode 'ab': both given, the pressure results. 'aP': a and the pressure given, b results. 'bP': b and the pressure given, a results.
   *   'back': a given; the product end is a back-pressure valve at P: shut while the bed is under P.
   * out: { feedEnd, productEnd } sinks for what leaves. Returns the time advanced, s (it halves the step to keep each cell's outflow under its gas).
   */
  step(dt, bc, out) {
    const { C, n, g, q, T, g2, q2, T2, flow, tot, cp } = this;
    for (; ;) {
      // 1. adsorption at the cell's own partial pressures, each compound implicit in its own partial pressure
      let S = 0, N = 0;
      for (let j = 0; j < n; j++) {
        const L = this.layerOf[j], Tj = T[j], m = this.mass[j], o = j * C, rtv = R * Tj / this.vg[j] / ATM; // atm per mol
        let cell = this.solid[j];
        for (let i = 0; i < C; i++) cell += (g[o + i] + m * q[o + i]) * cp[i];
        const NS = L.sites.length;
        for (let s = 0; s < NS; s++) {
          const k = L.sites[s], As = A[s], Es = EXPO[s];
          let den = 1;
          for (let i = 0; i < C; i++) {
            if (!L.has[i] || !(k[2][i] > 0)) { As[i] = 0; continue; }
            const p = g[o + i] * rtv, nn = k[4][i] + k[5][i] / Tj;
            const a = p > 0 ? k[2][i] * Math.exp(k[3][i] / Tj) * (nn === 1 ? p : Math.pow(p, nn)) : 0;
            As[i] = a;
            Es[i] = nn;
            den += a;
          }
          DEN[s] = den;
        }
        let heat = 0, total = 0;
        for (let i = 0; i < C; i++) {
          let dq = 0;
          if (L.has[i] && L.ldf[i] > 0) {
            // the loading at equilibrium and its own slope in p, mol/(kg atm), summed over the sites; a clean cell with none
            // of the gas has no slope to take
            const p = g[o + i] * rtv;
            let qe = 0, slope = 0;
            for (let s = 0; s < NS; s++) {
              const k = L.sites[s], qm = Math.max(0, k[0][i] + k[1][i] * Tj), a = A[s][i], den = DEN[s];
              qe += qm * a / den;
              if (p > 0) slope += qm * EXPO[s][i] * a / p * (den - a) / (den * den);
            }
            const kappa = 1 - Math.exp(-L.ldf[i] * dt);
            dq = kappa * (qe - q[o + i]) / (1 + kappa * m * slope * rtv);
            const most = .95 * g[o + i] / m;
            if (dq > most) dq = most;
            if (dq < -q[o + i]) dq = -q[o + i];
          }
          q2[o + i] = q[o + i] + dq;
          g2[o + i] = g[o + i] - m * dq;
          total += g2[o + i];
          heat += L.heat[i] * m * dq;
        }
        T2[j] = Tj + heat / cell;
        tot[j] = total;
        N += total;
        S += this.vg[j] / (R * T2[j]);
      }
      // 2. the pressure and the two ends
      let P = bc.at ? bc.at(dt) : bc.P, a = bc.a, b = bc.b;
      if (bc.mode === 'ab') P = (N + (a + b) * dt) / S;
      else if (bc.mode === 'aP') {
        b = (P * S - N) / dt - a;
        if (bc.only === 'out' && b > 0) { b = 0; P = (N + a * dt) / S; }
        if (bc.only === 'in' && b < 0) { b = 0; P = (N + a * dt) / S; }
      } else if (bc.mode === 'bP') {
        a = (P * S - N) / dt - b;
        if (a > 0) { a = 0; P = (N + b * dt) / S; }
      } else if (bc.mode === 'back') {
        const shut = (N + a * dt) / S;
        if (shut <= P) { P = shut; b = 0; } else b = (P * S - N) / dt - a;
      } else throw new Error(bc.mode);
      // 3. the flows between the cells, toward the product end positive
      flow[0] = a;
      let ok = true;
      for (let j = 0; j < n; j++) {
        flow[j + 1] = flow[j] + (tot[j] - P * this.vg[j] / (R * T2[j])) / dt;
        const leaves = (Math.max(flow[j + 1], 0) + Math.max(-flow[j], 0)) * dt;
        if (leaves > CFL * tot[j]) { ok = false; break; }
      }
      if (!ok) { dt /= 2; if (dt < 1e-6) throw new Error('step under 1e-6 s'); continue; }
      flow[n] = -b; // the sum's rounding stays in the last cell, not at a closed end
      // 4. transport: each face passes its upwind cell's gas, its shares drawn toward the next cell's by van Leer's limiter
      // (first order where LIMITED is off); the heat the gas carries and the work of the pressure
      const dP = P - this.P;
      HEAT.fill(0, 0, n);
      for (let f = 0; f <= n; f++) {
        const moles = Math.abs(flow[f]) * dt;
        if (moles === 0) continue;
        const up = flow[f] > 0 ? f - 1 : f, down = flow[f] > 0 ? f : f - 1, far = flow[f] > 0 ? f - 2 : f + 1;
        if (up < 0 || up >= n) { // in from outside
          const st = up < 0 ? bc.feed : bc.back, o = down * C;
          let c = 0;
          for (let i = 0; i < C; i++) { const x = st.y[i] * moles; IN[o + i] += x; c += x * cp[i]; }
          HEAT[down] += c * (st.T - T2[down]);
          continue;
        }
        const ou = up * C, courant = moles / tot[up];
        let norm = 0;
        for (let i = 0; i < C; i++) {
          const yu = g2[ou + i] / tot[up];
          let y = yu;
          if (LIMITED && down >= 0 && down < n && far >= 0 && far < n) {
            const yd = g2[down * C + i] / tot[down], yf = g2[far * C + i] / tot[far], d = yd - yu;
            if (d !== 0) {
              const r = (yu - yf) / d;
              if (r > 0) y = yu + .5 * (2 * r / (1 + r)) * (1 - courant) * d;
            }
          }
          FACE[i] = y;
          norm += y;
        }
        let c = 0;
        const sinkTo = down < 0 ? out.feedEnd : down >= n ? out.productEnd : null;
        for (let i = 0; i < C; i++) {
          const x = Math.min(FACE[i] / norm * moles, g2[ou + i] - OUT[ou + i]);
          OUT[ou + i] += x;
          c += x * cp[i];
          if (sinkTo) sinkTo.moles[i] += x; else IN[down * C + i] += x;
        }
        if (sinkTo) { sinkTo.heat += c * T2[up]; sinkTo.cap += c; } else HEAT[down] += c * (T2[up] - T2[down]);
      }
      for (let j = 0; j < n; j++) {
        const o = j * C;
        let cell = this.solid[j];
        for (let i = 0; i < C; i++) {
          cell += (g2[o + i] + this.mass[j] * q2[o + i]) * cp[i];
          g[o + i] = g2[o + i] - OUT[o + i] + IN[o + i];
          IN[o + i] = 0;
          OUT[o + i] = 0;
          q[o + i] = q2[o + i];
        }
        T[j] = T2[j] + (HEAT[j] + this.vg[j] * dP) / cell;
        if (this.wall) {
          const w = this.wall, q = w.inside * (T[j] - w.T[j]) * dt;
          T[j] -= q / cell;
          w.T[j] += (q - w.outside * (w.T[j] - w.ambient) * dt) / w.cap;
        }
      }
      this.P = P;
      this.steps++;
      this.last = { a, b };
      return dt;
    }
  }
}
const CFL = .5, START_PASCAL = 1e3;
/** The shortest and the longest time a sequencer keeps a bed on feed, s. */
const SHORTEST_STEP = 10, LONGEST_STEP = 3600;
const LIMITED = process.env.PSA_UPWIND !== '1';
const A = [new Float64Array(32), new Float64Array(32)], EXPO = [new Float64Array(32), new Float64Array(32)], DEN = new Float64Array(2);
let FACE = new Float64Array(32), IN = new Float64Array(0), OUT = new Float64Array(0), HEAT = new Float64Array(0);

function equilibrium(L, y, P, T) {
  const C = y.length, q = new Float64Array(C);
  const a = new Float64Array(C);
  for (const k of L.sites) {
    let den = 1;
    a.fill(0);
    for (let i = 0; i < C; i++) {
      if (!L.has[i] || !(y[i] > 0) || !(k[2][i] > 0)) continue;
      a[i] = k[2][i] * Math.exp(k[3][i] / T) * Math.pow(y[i] * P / ATM, k[4][i] + k[5][i] / T);
      den += a[i];
    }
    for (let i = 0; i < C; i++) q[i] += Math.max(0, k[0][i] + k[1][i] * T) * a[i] / den;
  }
  return q;
}

const sink = C => ({ moles: new Float64Array(C), heat: 0, cap: 0 });
const total = s => sum(s.moles);
const kelvin = s => s.cap > 0 ? s.heat / s.cap : NaN;
const stream = s => { const t = total(s); return { y: Array.from(s.moles, x => t > 0 ? x / t : 0), T: kelvin(s) }; };

// ---------------- the cycle ----------------
/** How many beds take feed at once. */
const adsorbing = beds => beds <= 5 ? 1 : beds <= 9 ? 2 : 3;
/** The largest time step of a cycle with adsorption time tA, s: the mod's one rule (the printed cases keep their own `dt`; the fixture and `unit` use this). */
const stepOf = tA => Math.min(1, tA / 120);
/** The most equalizations a set of `beds` can run. */
const mostEqualizations = beds => beds <= 3 ? 1 : Math.min(4, beds - adsorbing(beds) - 1);

/**
 * One cycle of one bed. set: { beds, equalizations, adsorption (s on feed), purge (volume at the tail pressure per feed volume at the feed pressure),
 * high, low (Pa) }; feed: { flow (mol/s to the whole unit, averaged over the cycle), y, T }; carry.eq: the pressures the equalizations ended at last cycle.
 * probe (the fixture's recorder, optional): before(x) is called ahead of every bed step and after(mark, dt) behind it; it changes no number.
 */
function cycle(bed, set, feed, carry, dtMax, probe) {
  const C = bed.C, E = set.equalizations, beds = set.beds, tA = set.adsorption, times = set.times ?? {};
  // The time shares of Batta's four beds (adsorption 6, equalization 1, purge gas 4, blowdown 1, purge 4, filling 5 of 24), kept for every count.
  const unit = beds >= 3 ? (beds / adsorbing(beds) - 1) * tA / (2 * E + 14) : tA / 5;
  const tE = times.equalization ?? unit, tPP = times.provide ?? 4 * unit, tBD = times.blowdown ?? unit, tPU = times.purge ?? 4 * unit, tFR = times.fill ?? 5 * unit;
  const Tc = beds >= 3 ? beds * tA / adsorbing(beds) : 2 * (tA + E * tE);
  const perBed = feed.flow * Tc / (beds * tA); // mol/s while the bed is on feed
  const fed = sink(C), product = sink(C), tail = sink(C), spare = sink(C), pp = sink(C), ed = Array.from({ length: E }, () => sink(C));
  const inv = new Float64Array(C), mean = new Float64Array(C), now = new Float64Array(C);
  let clock = 0, meanT = 0, stepped = 0, stored = 0;
  const names = new Map([[spare, 'spare'], [product, 'product'], [tail, 'tail'], [pp, 'purgeGas'], ...ed.map((s, k) => [s, 'equalization' + k])]);
  const run = (seconds, bc, out, ramp) => {
    let t = 0, given = 0, index = 0;
    const from = bed.P;
    // a ramp's pressure at the end of the step actually taken: a halved step asks half the way
    if (ramp !== undefined) bc.at = dt => from + (ramp - from) * Math.min(1, (t + dt) / seconds);
    while (t < seconds - 1e-9) {
      const ask = Math.min(dtMax, seconds - t);
      const mark = probe ? probe.before({ bed, bc, out, names, index, ask, elapsed: t, seconds, from, ramp }) : null;
      const dt = bed.step(ask, bc, out);
      if (mark) probe.after(mark, dt);
      index++;
      t += dt;
      given += Math.max(bed.last.b, 0) * dt;
      bed.inventory(now);
      for (let i = 0; i < C; i++) mean[i] += now[i] * dt;
      let tb = 0;
      for (let j = 0; j < bed.n; j++) tb += bed.T[j];
      meanT += tb / bed.n * dt;
      stored += bed.stored() * dt;
      stepped += dt;
      if (bc.fed) for (let i = 0; i < C; i++) fed.moles[i] += Math.max(bed.last.a, 0) * dt * feed.y[i];
      if (bc.stop && bc.stop(given)) break;
    }
    clock += seconds;
    return given;
  };
  const none = { feedEnd: spare, productEnd: spare };
  // adsorption: the feed first brings the bed to its pressure, then the product leaves
  run(tA, { name: 'adsorption', mode: 'back', a: perBed, P: set.high, feed, fed: true }, { feedEnd: spare, productEnd: product });
  const made = stream(product), madeMoles = total(product);
  let used = 0; // product a bed takes back
  // equalizations given from the product end; the purge gas after the first of them, by letting the bed down further
  // (three beds and more; two beds purge with product)
  const eq = carry.eq ?? Array.from({ length: E }, (_, k) => set.high - (k + 1) * (set.high - set.low) / (E + 2));
  const wanted = set.purge * perBed * tA * set.low / set.high;
  const provide = () => {
    if (beds < 3) return;
    if (set.purgeDrop) run(tPP, { name: 'provide', mode: 'aP', a: 0, only: 'out' }, { feedEnd: spare, productEnd: pp }, Math.max(set.low, bed.P - set.purgeDrop));
    else run(tPP, { name: 'provide', mode: 'ab', a: 0, b: -wanted / tPP, stop: () => bed.P <= set.low }, { feedEnd: spare, productEnd: pp });
  };
  const after = set.provideAfter ?? Math.min(E, 1);
  if (after === 0) provide();
  for (let k = 0; k < E; k++) {
    // an equalization that leaves `approach` of the two beds' first pressure difference (a test: 0, a complete one, is the law)
    const end = eq[k] + (set.approach ?? 0) * Math.max(0, bed.P - (carry.from?.[k] ?? eq[k]));
    if (end < bed.P) run(tE, { name: 'give' + k, mode: 'aP', a: 0, only: 'out' }, { feedEnd: spare, productEnd: ed[k] }, Math.max(end, set.low));
    else clock += tE;
    if (after === k + 1) provide();
  }
  // blowdown to the tail
  run(tBD, { name: 'blowdown', mode: 'bP', b: 0 }, { feedEnd: tail, productEnd: spare }, set.low);
  // purge
  let purged = 0;
  if (beds >= 3) {
    purged = total(pp);
    if (purged > 0) run(tPU, { name: 'purge', mode: 'bP', b: purged / tPU, P: set.low, back: stream(pp) }, { feedEnd: tail, productEnd: spare });
    else clock += tPU;
  } else {
    purged = Math.min(wanted, madeMoles);
    used += purged;
    if (purged > 0) run(tPU, { name: 'purge', mode: 'bP', b: purged / tPU, P: set.low, back: made }, { feedEnd: tail, productEnd: spare });
    else clock += tPU;
  }
  // equalizations received, the last given first
  const reached = new Array(E), from = new Array(E);
  for (let k = E - 1; k >= 0; k--) {
    const got = total(ed[k]);
    from[k] = bed.P;
    if (got > 0) run(tE, { name: 'take' + k, mode: 'ab', a: 0, b: got / tE, back: stream(ed[k]) }, none);
    else clock += tE;
    reached[k] = bed.P;
  }
  // the product fills the bed to its pressure, as far as the product goes (three beds and more)
  if (beds >= 3) {
    const left = madeMoles - used;
    if (left > 0 && bed.P < set.high) used += Math.min(left, run(tFR, { name: 'fill', mode: 'aP', a: 0, only: 'in', back: made, stop: given => given >= left }, none, set.high));
    else clock += tFR;
  }
  if (spare.moles.some(x => Math.abs(x) > 1e-9 * (1 + madeMoles))) throw new Error('gas left by a closed end: ' + Array.from(spare.moles));
  const net = Array.from(product.moles, (x, i) => x - used * made.y[i]);
  const scale = beds / Tc; // one bed's cycle to the unit's rates, mol/s
  bed.inventory(inv);
  const timed = sum(mean) > 0 ? clock : 1;
  // The reservoir: the beds' energy less that of the same moles as gas at the cycle's tail temperature (the feed's without tail), the time mean.
  const held = Array.from(mean, x => x / stepped * beds), leaves = Number.isNaN(kelvin(tail)) ? feed.T : kelvin(tail);
  const reservoir = stored / stepped * beds + sum(held.map((x, i) => x * bed.cp[i])) * (meanT / stepped - leaves);
  return {
    Tc, unit, perBed, fed: Array.from(fed.moles, x => x * scale), product: net.map(x => x * scale), tail: Array.from(tail.moles, x => x * scale),
    productKelvin: made.T, tailKelvin: kelvin(tail), eq: reached.map((p, k) => .5 * (p + (eq[k] ?? p))), from, reached, purged: beds >= 3 ? total(pp) : purged, wanted, used, madeMoles,
    held, bedKelvin: meanT / stepped, end: Array.from(inv), tailEnd: bed.P, reservoir,
  };
}

/**
 * The steady cycle: cycles from `bed`'s state until the cycle repeats, at most `most`.
 * - It repeats when, against the cycle before or the one before that (some set-ups settle on two cycles that alternate), the product and the
 *   tail are within `close` of the feed, the bed's temperature profile within `kelvin` (rms over the cells), and the mean of the last two
 *   cycles leaves no more than `close` of the feed in the bed. The result is the mean of the last two cycles.
 * - A small bed drifts in temperature over hundreds of cycles (its solid holds far more heat than a cycle's gas carries). Every `block`
 *   cycles the drift of the temperature profile over the last two blocks is compared; where it shrinks by a steady ratio the bed jumps along
 *   it to where the ratio says it ends (temperatures and loadings; the gas keeps its pressure and shares), at most `cap` blocks' worth.
 * Returns { r, cycles, jumps, settled }.
 */
const STEADY = { close: 1e-5, kelvin: 2e-4, block: 10, cap: 40, most: 1500 };
function steady(bed, set, feed, o = {}) {
  const dt = o.dt ?? stepOf(set.adsorption), most = o.most ?? STEADY.most, close = o.close ?? STEADY.close, kelvin = o.kelvin ?? STEADY.kelvin, K = o.block ?? STEADY.block, cap = o.cap ?? STEADY.cap;
  const n = bed.n, C = bed.C;
  const T0 = new Float64Array(n), T1 = new Float64Array(n), q1 = new Float64Array(n * C), lastT = new Float64Array(n), beforeT = new Float64Array(n);
  let carry = {}, last = null, before = null, r = null, k = 0, jumps = 0, blocks = 0, settled = false;
  const apart = (a, b, f) => { let d = 0; for (let i = 0; i < C; i++) d = Math.max(d, Math.abs(a.product[i] - b.product[i]) / f, Math.abs(a.tail[i] - b.tail[i]) / f); return d; };
  const rms = from => { let x = 0; for (let j = 0; j < n; j++) x += (bed.T[j] - from[j]) * (bed.T[j] - from[j]); return Math.sqrt(x / n); };
  while (k < most) {
    r = cycle(bed, set, feed, carry, dt);
    carry = { eq: r.eq, from: r.from };
    k++;
    if (before) {
      const f = sum(r.fed) || 1;
      let left = 0;
      for (let i = 0; i < C; i++) left = Math.max(left, Math.abs(.5 * (r.fed[i] + last.fed[i]) - .5 * (r.product[i] + last.product[i]) - .5 * (r.tail[i] + last.tail[i])) / f);
      const one = apart(r, last, f) < close && rms(lastT) < kelvin, two = apart(r, before, f) < close && rms(beforeT) < kelvin;
      if ((one || two) && left < close && k > 3) { settled = true; break; }
    }
    beforeT.set(lastT);
    lastT.set(bed.T);
    before = last;
    last = r;
    if (k % K) continue;
    blocks++;
    if (blocks >= 3) {
      // the moves of the temperature profile over the last two blocks: d0 = T1 - T0, d1 = T - T1
      let n0 = 0, n1 = 0, dot = 0;
      for (let j = 0; j < n; j++) { const a = T1[j] - T0[j], b = bed.T[j] - T1[j]; n0 += a * a; n1 += b * b; dot += a * b; }
      const ratio = dot / n0, cos = dot / Math.sqrt(n0 * n1);
      if (cos > .9 && ratio > .5 && ratio < 1) {
        const factor = Math.min(ratio / (1 - ratio), cap);
        for (let j = 0; j < n; j++) {
          const Tn = bed.T[j] + factor * (bed.T[j] - T1[j]), scale = bed.T[j] / Tn;
          for (let i = 0; i < C; i++) {
            const x = j * C + i;
            bed.q[x] = Math.max(0, bed.q[x] + factor * (bed.q[x] - q1[x]));
            bed.g[x] *= scale;
          }
          bed.T[j] = Tn;
        }
        jumps++;
        blocks = 0;
        lastT.set(bed.T);
        beforeT.set(bed.T);
        before = null;
        continue;
      }
    }
    T0.set(T1);
    T1.set(bed.T);
    q1.set(bed.q);
  }
  // the mean of the last two cycles (the same cycle twice where it repeats every cycle)
  const other = settled ? last : (last && last !== r ? last : r), mean = {};
  for (const [key, v] of Object.entries(r)) mean[key] = Array.isArray(v) ? v.map((x, i) => .5 * (x + other[key][i])) : typeof v === 'number' ? .5 * (v + other[key]) : v;
  return { r: mean, cycles: k, jumps, settled };
}

// ---------------- readings ----------------
function readings(bed, set, feed, r, light) {
  const i = bed.comps.indexOf(light), p = sum(r.product), f = sum(r.fed), t = sum(r.tail);
  const top = bed.layerOf[bed.n - 1], bottom = bed.layerOf[0];
  // gas speed on feed, the bed empty, m/s; Ergun over the layers; Wen and Yu for the pellets at the top
  const u = r.perBed * R * feed.T / (set.high * bed.area);
  let mw = 0, mu = 0;
  feed.y.forEach((y, k) => { mw += y * DATA.compounds[bed.comps[k]].mw; mu += y * DATA.compounds[bed.comps[k]].mu; });
  const rho = set.high * mw / (R * feed.T);
  let drop = 0;
  const dz = bed.length / bed.n;
  for (let j = 0; j < bed.n; j++) {
    const L = bed.layerOf[j], e = L.eps;
    drop += dz * (150 * mu * (1 - e) ** 2 * u / (e ** 3 * L.dp ** 2) + 1.75 * rho * (1 - e) * u * u / (e ** 3 * L.dp));
  }
  const ar = top.dp ** 3 * rho * (top.rhoP - rho) * G / (mu * mu), lift = (Math.sqrt(33.7 ** 2 + .0408 * ar) - 33.7) * mu / (rho * top.dp);
  return {
    purity: p > 0 ? r.product[i] / p : NaN, recovery: r.fed[i] > 0 ? r.product[i] / r.fed[i] : NaN, product: p, tail: t, feed: f,
    closure: bed.comps.map((_, k) => r.fed[k] - r.product[k] - r.tail[k]), speed: u, drop, lift, volumes: r.perBed * set.adsorption * R * feed.T / (set.high * bed.area * bed.length),
  };
}

const pct = (x, d = 2) => (100 * x).toFixed(d) + ' %';
const fix = (x, d = 3) => Number.isFinite(x) ? x.toFixed(d) : String(x);
function show(title, bed, set, feed, s, light) {
  const m = readings(bed, set, feed, s.r, light), r = s.r;
  const worst = Math.max(...m.closure.map(Math.abs)) / m.feed;
  console.log(`${title}: ${light} ${pct(m.purity, 4)} pure, ${pct(m.recovery)} recovered; cycle ${fix(r.Tc, 0)} s, ${s.cycles} cycles${s.jumps ? ' with ' + s.jumps + ' jumps' : ''}${s.settled ? '' : ', NOT SETTLED'}, ` +
    `product ${fix(m.product / m.feed, 3)} of feed, T product ${fix(r.productKelvin, 1)} K, tail ${fix(r.tailKelvin, 1)} K, bed ${fix(r.bedKelvin, 1)} K; ` +
    `${fix(m.volumes, 2)} bed volumes a step, speed ${fix(m.speed, 3)} m/s (lifts at ${fix(m.lift, 2)}), drop ${fix(m.drop / 1e5, 3)} bar; purge ${fix(r.purged / (r.wanted || 1), 2)} of asked; ` +
    `eq ${r.reached.map(p => fix(p / 1e5, 2)).join('/') || '-'} bar; left over a cycle ${worst.toExponential(1)} of feed; in the product, ppm: ` +
    bed.comps.map((k, i) => k === light ? '' : `${k} ${fix(1e6 * r.product[i] / m.product, 0)}`).filter(Boolean).join(', '));
  return m;
}

function make(c, cells) {
  const comps = Object.keys(c.feed.shares);
  const bed = new Bed(c.diameter, c.layers, comps, cells ?? c.cells ?? 20);
  if (c.wall) bed.walled(c.wall, c.diameter);
  if (IN.length < bed.n * bed.C || HEAT.length < bed.n) { IN = new Float64Array(bed.n * bed.C); OUT = new Float64Array(bed.n * bed.C); HEAT = new Float64Array(bed.n); }
  const y = comps.map(k => c.feed.shares[k]), tot = sum(y);
  const feed = { flow: c.feed.flow, y: y.map(x => x / tot), T: c.feed.kelvin };
  // a new bed: clean adsorbent in its light gas at the tail pressure
  const start = comps.map(k => k === c.light ? 1 : 0);
  bed.fill(start, c.set.low, c.feed.kelvin, 0);
  return { bed, feed, comps };
}

// ---------------- the unit on the engine's cycles ----------------
/**
 * The set of beds as the lines see it: a continuous unit. Every engine cycle it takes what its feed account took and books a product and a
 * tail; what it holds is a fact (H). One bed cycle is simulated when the sequencer starts it, on the feed of the cycle before, and gives a
 * table: the product per mole of feed, compound by compound, and what the beds hold. The tail closes the balance, so components close to the bit.
 * The energy is booked by the engine; for it the table also gives the beds'
 * reservoir and its rise over the bed cycle before's: the unit's moves by the rise times the feed per feed the cycle was solved on.
 *   mode 'time': a bed stays on feed `adsorption` seconds. mode 'feed': until it took `volumes` bed volumes of feed at the feed's pressure.
 * A cycle advances only while the unit takes feed (the sequencer holds the beds shut without it).
 */
function unit(c, scenario, engineSeconds, o = {}) {
  const comps = Object.keys(c.feed.shares), C = comps.length;
  const bed = new Bed(c.diameter, c.layers, comps, c.cells ?? 20);
  if (IN.length < bed.n * C || HEAT.length < bed.n) { IN = new Float64Array(bed.n * C); OUT = new Float64Array(bed.n * C); HEAT = new Float64Array(bed.n); }
  let filled = false; // built empty: what it holds (H) starts at nothing and nothing is minted
  const set = { ...c.set }, H = new Float64Array(C), before = new Float64Array(C), target = new Float64Array(C), sums = { fed: new Float64Array(C), product: new Float64Array(C), tail: new Float64Array(C) };
  const taken = new Float64Array(C);
  // the place in the bed cycle, 0 to 1
  let table = null, reservoir = 0, phase = 0, carry = {}, takenSeconds = 0, cycles = 0, kelvin = c.feed.kelvin, row = null;
  const rows = [], bedVolume = bed.area * bed.length;
  for (let k = 0; k < scenario.length; k++) {
    const sc = scenario[k], f = comps.map(x => (sc.shares[x] ?? 0) * sc.flow * engineSeconds), all = sum(f);
    if (all > 0) {
      // Feed is booked by the table of the bed cycle it falls in; an engine cycle that spans two is split by its share of each. The new
      // cycle's part stops at that cycle's own end.
      const step = t => set.mode === 'feed' ? all / t.perCycle : engineSeconds / t.Tc;
      const ended = table && phase + step(table) > 1 ? table : null, old = ended ? Math.min(1, (1 - phase) / step(ended)) : 0;
      if (!table || ended) { // the sequencer starts a cycle within this engine cycle: its table from the feed of the cycle before, or of this engine cycle before the first
        const est = takenSeconds > 0 ? { flow: sum(taken) / takenSeconds, y: Array.from(taken, x => x / sum(taken)), T: kelvin } : { flow: all / engineSeconds, y: f.map(x => x / all), T: sc.kelvin ?? kelvin };
        if (set.mode === 'feed') {
          const perStep = set.high * set.volumes * bedVolume / (R * est.T); // mol a bed takes in its step
          const Tc = set.beds * perStep / est.flow;
          const tA = set.beds >= 3 ? Tc * adsorbing(set.beds) / set.beds : Tc / (2 * (1 + set.equalizations / 5)); // two beds: Tc = 2 (tA + E tA / 5)
          set.adsorption = Math.max(SHORTEST_STEP, Math.min(LONGEST_STEP, tA));
        }
        if (row) rows.push(row);
        // the model's bed starts as clean adsorbent in a trace of the first feed (START_PASCAL); the booked H fills from the feed itself
        if (!filled) { bed.fill(est.y, START_PASCAL, est.T, 0); filled = true; }
        const r = cycle(bed, set, est, carry, o.dt ?? stepOf(set.adsorption));
        carry = { eq: r.eq };
        const fedAll = sum(r.fed);
        before.set(table ? table.held : H);
        table = { yield: r.product.map(x => fedAll > 0 ? Math.max(0, x) / fedAll : 0), held: Float64Array.from(r.held), Tc: r.Tc, perCycle: fedAll * r.Tc, productKelvin: r.productKelvin, reservoir: r.reservoir, rise: r.reservoir - (table ? table.reservoir : 0) };
        taken.fill(0);
        takenSeconds = 0;
        cycles++;
        row = { cycle: cycles, at: k * engineSeconds, Tc: r.Tc, fed: 0, product: new Float64Array(C), tail: new Float64Array(C), est: est.flow };
      }
      phase = Math.min(1, (ended ? 0 : phase) + (1 - old) * step(table));
      for (let i = 0; i < C; i++) {
        target[i] = before[i] + phase * (table.held[i] - before[i]);
        const have = H[i] + f[i], product = Math.min(((ended ? old * ended.yield[i] : 0) + (1 - old) * table.yield[i]) * all, have), tail = Math.max(0, have - product - target[i]);
        H[i] = have - product - tail;
        sums.fed[i] += f[i]; sums.product[i] += product; sums.tail[i] += tail;
        row.product[i] += product; row.tail[i] += tail;
        taken[i] += f[i];
      }
      row.fed += all;
      reservoir += (1 - old) * all / table.perCycle * table.rise + (ended ? old * all / ended.perCycle * ended.rise : 0);
      row.reservoir = reservoir;
      takenSeconds += engineSeconds;
      kelvin = sc.kelvin ?? kelvin;
    }
  }
  if (row) rows.push(row);
  const closure = comps.map((_, i) => sums.fed[i] - sums.product[i] - sums.tail[i] - H[i]);
  return { rows, comps, closure, H: Array.from(H), sums };
}

/** The first law on the model bed over `cycles` cycles from a new one, all beds, J: what crossed the ends in total against what the bed holds more. */
function firstLaw(c, cycles) {
  const { bed, feed } = make(c), rows = [], C = bed.C;
  bed.fill(feed.y, START_PASCAL, feed.T, 0);
  const holds = () => { let s = bed.stored(); for (let j = 0; j < bed.n; j++) for (let i = 0; i < C; i++) s += (bed.g[j * C + i] + bed.mass[j] * bed.q[j * C + i]) * bed.cp[i] * (bed.T[j] - feed.T); return s * c.set.beds; };
  const first = holds();
  let carry = {}, crossed = 0; // the feed comes at the temperature the heats are counted from
  for (let k = 0; k < cycles; k++) {
    const r = cycle(bed, c.set, feed, carry, c.dt ?? 1);
    carry = { eq: r.eq };
    const heat = (rates, T) => Number.isNaN(T) ? 0 : r.Tc * rates.reduce((s, x, i) => s + x * bed.cp[i], 0) * (T - feed.T);
    crossed -= heat(r.product, r.productKelvin) + heat(r.tail, r.tailKelvin);
    rows.push({ crossed, holds: holds() - first });
  }
  return rows;
}

// ---------------- the cases ----------------
const CASES = DATA.cases;
const FIXTURE = process.argv.includes('--fixture');
const want = process.argv.slice(2).filter(a => !a.startsWith('-'));
for (const [name, c] of Object.entries(CASES)) {
  if (FIXTURE || (want.length && !want.includes(name))) continue;
  console.log(`\n== ${name}: ${c.title}`);
  if (c.measured) console.log(`   reference: ${c.measured}`);
  const t0 = performance.now();
  const { bed, feed } = make(c);
  const s = steady(bed, c.set, feed, { dt: c.dt ?? 1 });
  const ms = performance.now() - t0;
  show('   base', bed, c.set, feed, s, c.light);
  console.log(`   ${fix(ms / s.cycles, 1)} ms a cycle, ${Math.round(bed.steps / s.cycles)} steps a cycle, state ${bed.n * (2 * bed.C + 1) + 1} doubles`);
  console.log('   held (mol): ' + bed.comps.map((k, i) => `${k} ${fix(s.r.held[i], 0)}`).join(', '));
  console.log('   tail shares: ' + bed.comps.map((k, i) => `${k} ${pct(s.r.tail[i] / sum(s.r.tail), 1)}`).join(', '));
  for (const [key, values] of Object.entries(c.sweeps ?? {})) {
    for (const v of values) {
      const set = { ...c.set }, cc = { ...c, set };
      if (key === 'cells') { const m = make(c, v); show(`   cells ${v}`, m.bed, set, m.feed, steady(m.bed, set, m.feed, { dt: c.dt ?? 1 }), c.light); continue; }
      // beds: [count, equalizations, purge gas after which equalization (optional)], at the same feed per bed on feed
      if (key === 'beds') { set.beds = v[0]; set.equalizations = v[1]; if (v[2]) set.provideAfter = v[2]; cc.feed = { ...c.feed, flow: c.feed.flow * adsorbing(v[0]) / adsorbing(c.set.beds) }; } else if (key === 'flow') cc.feed = { ...c.feed, flow: v }; else set[key] = v;
      const m = make(cc);
      show(`   ${key} ${Array.isArray(v) ? v.join('/') : v}`, m.bed, set, m.feed, steady(m.bed, set, m.feed, { dt: c.dt ?? 1 }), c.light);
    }
  }
  if (c.start) {
    const m = make(c), carry = {};
    let line = '   from a new bed, purity by cycle:';
    let cr = {};
    for (let k = 0; k < c.start; k++) {
      const r = cycle(m.bed, c.set, m.feed, cr, c.dt ?? 1);
      cr = { eq: r.eq };
      const i = m.bed.comps.indexOf(c.light), p = sum(r.product);
      if (k < 6 || k % 10 === 9) line += ` ${k + 1}: ${p > 0 ? pct(r.product[i] / p, 3) : 'no product'} (${fix(p / sum(r.fed.map(x => x || 0)) || 0, 2)})`;
    }
    console.log(line);
  }
}
for (const [name, u] of Object.entries(DATA.units ?? {})) {
  if (FIXTURE || (want.length && !want.includes(name))) continue;
  const c = { ...CASES[u.case], set: { ...CASES[u.case].set, ...u.set } };
  console.log(`\n== ${name}: ${u.title}`);
  const scenario = [];
  for (const part of u.scenario) for (let k = 0; k < part.cycles; k++) scenario.push({ flow: part.flow, shares: part.shares ?? c.feed.shares, kelvin: c.feed.kelvin });
  const t0 = performance.now(), r = unit(c, scenario, u.engineSeconds ?? 20), li = r.comps.indexOf(c.light);
  for (const row of r.rows) {
    if (!(row.cycle <= 6 || row.cycle % (u.every ?? 5) === 0)) continue;
    const p = sum(row.product), t = sum(row.tail);
    console.log(`   cycle ${String(row.cycle).padStart(3)} at ${String(Math.round(row.at)).padStart(6)} s, ${fix(row.Tc, 0).padStart(5)} s long, on ${fix(row.est, 1)} mol/s: fed ${fix(row.fed / 1e3, 1)} kmol, product ${fix(p / 1e3, 1)} (${p > 0 ? pct(row.product[li] / p, 3) : '-'}), tail ${fix(t / 1e3, 1)} kmol`);
  }
  console.log(`   held at the end, kmol: ${r.comps.map((k, i) => `${k} ${fix(r.H[i] / 1e3, 2)}`).join(', ')}`);
  console.log(`   fed less product, tail and held, mol: ${r.closure.map(x => x.toExponential(1)).join(', ')} of ${fix(sum(r.sums.fed) / 1e3, 0)} kmol fed; ${fix(performance.now() - t0, 0)} ms`);
}

// ---------------- the fixture of the Java port ----------------
// node tools/psa-law/law.mjs --fixture [file]: writes what the port's tests replay (README.md, "The fixture"). The cases and
// scenarios are those of fixture.json: one adsorbent a bed, no wall, the sequencer's own step times.
function fixture(file) {
  const F = JSON.parse(fs.readFileSync(path.join(here, 'fixture.json'), 'utf8'));
  const state = bed => ({ P: bed.P, T: Array.from(bed.T), g: Array.from(bed.g), q: Array.from(bed.q) });
  const held = s => ({ moles: Array.from(s.moles), heat: s.heat, cap: s.cap });
  const plain = r => JSON.parse(JSON.stringify(r, (k, v) => ArrayBuffer.isView(v) ? Array.from(v) : v));
  const built = (f, extra = {}) => {
    const base = CASES[f.case], set = { ...base.set, ...(f.set ?? {}), ...extra };
    for (const k of ['times', 'purgeDrop', 'approach', 'provideAfter']) delete set[k];
    if (base.wall || base.layers.length !== 1) throw new Error(f.case + ': a fixture case has one adsorbent and no wall');
    if (set.equalizations > mostEqualizations(set.beds)) throw new Error(f.case + ': too many equalizations for ' + set.beds + ' beds');
    return { ...base, set, dt: stepOf(set.adsorption), sweeps: undefined, feed: { ...base.feed, flow: (f.flow ?? base.feed.flow) * adsorbing(set.beds) / adsorbing(base.set.beds) } };
  };
  const describe = (c, comps, feed) => {
    const layer = c.layers[0], a = DATA.adsorbents[layer.adsorbent];
    return {
      compounds: comps, heatCapacity: comps.map(k => DATA.compounds[k].cp), molarMass: comps.map(k => DATA.compounds[k].mw), viscosity: comps.map(k => DATA.compounds[k].mu),
      light: c.light, diameter: c.diameter, height: layer.height, cells: c.cells ?? 20, maximumStep: feed ? c.dt : undefined,
      adsorbent: {
        name: layer.adsorbent, bulkDensity: layer.bulkDensity ?? a.bulkDensity, pelletDensity: a.pelletDensity, bedVoid: a.bedVoid, pelletVoid: a.pelletVoid, pelletDiameter: a.pelletDiameter, heatCapacity: a.heatCapacity,
        gases: Object.fromEntries(comps.filter(k => a.gases[k]).map(k => [k, { sites: a.gases[k].k2 ? [a.gases[k].k, a.gases[k].k2] : [a.gases[k].k], heat: a.gases[k].heat, ldf: a.gases[k].ldf }])),
      },
      feed: feed ? { flow: feed.flow, shares: feed.y, kelvin: feed.T } : undefined, set: c.set,
    };
  };
  // Three steps in a row at the start of every run of a cycle, and the first three after 0.8 of the adsorption (the valve open by then).
  const recorder = () => {
    const groups = [], open = new Map();
    return {
      groups,
      before(x) {
        const late = x.bc.name === 'adsorption' && x.index >= 3 && x.elapsed >= .8 * x.seconds && (open.get('adsorption late')?.steps.length ?? 0) < 3;
        if (!(x.index < 3 || late)) return null;
        const key = x.bc.name + (late ? ' late' : '');
        let g = open.get(key);
        if (!g) {
          const sinks = [...new Set([x.out.feedEnd, x.out.productEnd])];
          g = {
            run: x.bc.name, first: x.index, seconds: x.seconds, mode: x.bc.mode, a: x.bc.a ?? null, b: x.bc.b ?? null, P: x.bc.P ?? null, only: x.bc.only ?? null,
            ramp: x.ramp === undefined ? null : { from: x.from, to: x.ramp },
            feed: x.bc.feed ? { y: Array.from(x.bc.feed.y), T: x.bc.feed.T } : null, back: x.bc.back ? { y: Array.from(x.bc.back.y), T: x.bc.back.T } : null,
            feedEnd: x.names.get(x.out.feedEnd), productEnd: x.names.get(x.out.productEnd),
            sinks: Object.fromEntries(sinks.map(s => [x.names.get(s), held(s)])), states: [state(x.bed)], steps: [],
          };
          open.set(key, g);
          groups.push(g);
        }
        return { g, x, sinks: [...new Set([x.out.feedEnd, x.out.productEnd])] };
      },
      after(mark, dt) {
        const { g, x } = mark;
        g.states.push(state(x.bed));
        g.steps.push({ index: x.index, elapsed: x.elapsed, ask: x.ask, dt, a: x.bed.last.a, b: x.bed.last.b, sinks: Object.fromEntries(mark.sinks.map(s => [x.names.get(s), held(s)])) });
      },
    };
  };
  const out = {
    note: 'Written by node tools/psa-law/law.mjs --fixture; never edited by hand. Format: tools/psa-law/README.md, "The fixture". A null number is NaN (no gas left by that end).',
    constants: { gas: R, atmosphere: ATM, gravity: G, courant: CFL, startPascal: START_PASCAL, steady: STEADY, largestStep: 1, stepsInAdsorption: 120 }, chart: {}, cases: {}, units: {},
  };
  for (let beds = 2; beds <= 12; beds++) out.chart[beds] = { adsorbing: adsorbing(beds), mostEqualizations: mostEqualizations(beds) };
  for (const [name, f] of Object.entries(F.cases)) {
    const c = built(f), dt = c.dt ?? 1;
    // the first cycle of a new bed
    let m = make(c);
    const first = cycle(m.bed, c.set, m.feed, {}, dt), firstSteps = m.bed.steps;
    const entry = { ...describe(c, m.comps, m.feed), first: { steps: firstSteps, result: plain(first) } };
    // single steps, in the cycle after `warm` cycles of a new bed
    if (f.steps) {
      m = make(c);
      let carry = {};
      for (let k = 0; k < f.steps.warm; k++) { const r = cycle(m.bed, c.set, m.feed, carry, dt); carry = { eq: r.eq, from: r.from }; }
      const rec = recorder();
      cycle(m.bed, c.set, m.feed, carry, dt, rec);
      entry.steps = { warm: f.steps.warm, groups: rec.groups };
    }
    // the steady cycle
    m = make(c);
    const s = steady(m.bed, c.set, m.feed, { dt });
    entry.steady = { cycles: s.cycles, jumps: s.jumps, settled: s.settled, result: plain(s.r), readings: plain(readings(m.bed, c.set, m.feed, s.r, c.light)) };
    out.cases[name] = entry;
    const law = firstLaw(c, 8), last = law[law.length - 1];
    console.log(`${name}: the first law over 8 cycles, all beds: ${fix(last.crossed / 1e6, 2)} MJ crossed the ends, ${fix(last.holds / 1e6, 2)} MJ more held`);
    const rd = entry.steady.readings;
    console.log(`${name}: ${c.light} ${pct(rd.purity, 4)} at ${pct(rd.recovery)}, ${s.cycles} cycles, ${s.jumps} jumps${s.settled ? '' : ', NOT SETTLED'}${f.steps ? ', ' + entry.steps.groups.length + ' step groups' : ''}`);
  }
  for (const [name, u] of Object.entries(F.units)) {
    const c = built(u, u.sequencer), engineSeconds = u.engineSeconds ?? 20, comps = Object.keys(c.feed.shares), scenario = [];
    for (const part of u.scenario) for (let k = 0; k < part.cycles; k++) scenario.push({ flow: part.flow, shares: part.shares ?? c.feed.shares, kelvin: c.feed.kelvin });
    const r = unit(c, scenario, engineSeconds);
    out.units[name] = {
      ...describe(c, comps, null), set: { ...c.set, adsorption: u.sequencer.mode === 'feed' ? undefined : c.set.adsorption }, kelvin: c.feed.kelvin, engineSeconds,
      scenario: u.scenario.map(part => ({ cycles: part.cycles, flows: comps.map(k => ((part.shares ?? c.feed.shares)[k] ?? 0) * part.flow) })),
      rows: plain(r.rows), held: r.H, fed: Array.from(r.sums.fed), product: Array.from(r.sums.product), tail: Array.from(r.sums.tail), closure: r.closure,
    };
    console.log(`${name}: ${r.rows.length} bed cycles, fed less product, tail and held ${r.closure.map(x => x.toExponential(1)).join(', ')} mol`);
  }
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, JSON.stringify(out) + '\n');
  console.log(`${file}: ${(fs.statSync(file).size / 1024).toFixed(0)} kB`);
}
if (FIXTURE) fixture(want[0] ?? path.join(here, '..', '..', 'src', 'test', 'resources', 'com', 'wormzjl', 'icheme', 'science', 'adsorption', 'psa-law.json'));
export { Bed, cycle, steady, readings, make, unit, adsorbing, mostEqualizations, stepOf };
