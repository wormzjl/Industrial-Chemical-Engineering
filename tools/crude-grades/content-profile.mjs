// The default content profile of the twelve shared cuts (batch 2026-11-16-solute-reaction-system, WP1, plan 5.1 and 5.6):
// a `content` sub-record on properties/crude_pc01.json to crude_pc12.json for the tags nitrogen, resins, asphaltenes,
// nickel and vanadium, kg of tag per kg of cut. Each tag has one form over the cut's mid boiling point theta (K) and one
// constant a, fitted so that the medium crude (assays/medium_crude.json, basis mass) has the stated whole-crude value.
// sulfur and acid are not written: the catalog reads them from each cut's corrosion block (one source).
// r3 (the holdup weight, CONTENTS_DISPLAY_REVIEW.md): each block also holds `holdup_weight`, the cut's share of a crude's
// salt and hydrolysable chloride per kg relative to crude_pc12's (a construction from named pieces, not a measurement):
// h = ln(1 + mu_cut / mu_water) / sigma_ow^1.2 at 393.15 K, mu_cut the record's liquid viscosity table (evalTable, as the
// game evaluates it), sigma_ow = sigma_water - sigma_cut (Antonoff), sigma_cut by Brock and Bird (1955) from the record's
// pr78 Tc, Pc and its Tb; water 0.2321 mPa s (IAPWS 2008) and 54.96 mN/m (IAPWS 2014) at 393.15 K.
//
// r4 (batch 2026-12-12-catalyst-records, K1; CATALYST_WORK_PLAN.md 2.1 and 3.1, CATALYST_REACTOR_PLAN.md 4.2): the part tags
// as shares of their parent on the cut, and saturable_hydrogen. hindered_sulfur and refractory_sulfur: together h = 0 at a normal
// boiling point of 270 C rising linearly to 0.6 from 350 C (a fit on Ma 1994's 41 % of a diesel's sulfur in groups 3 and 4), split 26
// to 15 (Ma's groups 3 and 4), as tools/catalyst-law/law.mjs hardShare. asphaltene_nickel and asphaltene_vanadium: 1.26 a / (1.26 a + r),
// a and r the cut's own asphaltenes and resins above, 0 where both are 0 (the enrichment fitted on Alvarez and Ancheyta's pilot, K0).
// saturable_hydrogen, kg of H2 per kg of cut: half a mole per mole of aromatic carbon, the aromatic share 0.4 (2.2 - H/C) of the cut's
// thermochemistry formula clamped to [0, 1] (a fit, K0.6), as law.mjs satCapacity.
//
// Usage, from the repository root: node tools/crude-grades/content-profile.mjs [--write]
// Without --write it prints the blocks, the constants and the checks, and the medium crude's whole values from the bundled
// files. With --write it inserts the blocks after each record's corrosion block, keeping the file's line ends and its
// two-space indentation and changing nothing else (a record that already holds an equal block is left alone; one of another
// revision is replaced in place; one of the same revision that differs only in its source text is replaced in place too, a
// source text being no value; any other difference at the same revision is refused: bump REVISION).
import fs from 'node:fs';
import path from 'node:path';
import {MATERIALS, CUTS, readJson, loadComponents, evalTable} from './lib/materials.mjs';

const write = process.argv.includes('--write');
const REVISION = 'content-profile-r4';
/**
 * The medium crude's whole-crude anchors, kg per kg of crude: resins and asphaltenes those of Alaska North Slope [2015]
 * (ECCC 2713.1; r2, batch 2026-11-16-solute-reaction-system WP3b; r1 had 0.09 and 0.03).
 */
const ANCHORS = {nitrogen: 0.0015, resins: 0.06, asphaltenes: 0.04, nickel: 15e-6, vanadium: 40e-6};
/** The residue share r of the asphaltene, nickel and vanadium forms (r2: spread wider; r1 had 0.1, 0.3, 1). */
const R = {crude_pc10: 0.2, crude_pc11: 0.5, crude_pc12: 1};
const FORMS = {
  nitrogen: theta => Math.max(0, (theta - 450) / 500) ** 2,
  resins: theta => Math.min(1, Math.max(0, (theta - 650) / 350)) ** 1.5,
};
const form = (tag, cut, theta) => FORMS[tag] ? FORMS[tag](theta) : (R[cut] ?? 0);
const SOURCE = 'Estimated default profile, written by tools/crude-grades/content-profile.mjs: nitrogen a*max(0,(theta-450)/500)^2, '
  + 'resins a*clamp((theta-650)/350,0,1)^1.5, asphaltenes, nickel and vanadium a*r with r 0.2, 0.5 and 1 on crude_pc10 to crude_pc12 '
  + 'and 0 below, theta the cut\'s mid boiling point in K; each a fitted so that the medium crude has 0.15 wt% nitrogen, 6 wt% resins, '
  + '4 wt% asphaltenes (Alaska North Slope [2015], ECCC 2713.1: Environment and Climate Change Canada, Crude Oil and Petroleum '
  + 'Product Database 2021-01-22, Open Government Licence - Canada), 15 mg/kg nickel and 40 mg/kg vanadium. Data for the solute tags '
  + '(batch 2026-11-16-solute-reaction-system); in no identity. holdup_weight (r3): a construction, not a measurement (no data of '
  + 'salt per cut exists): h = ln(1 + mu_cut/mu_water)/sigma_ow^1.2 at 393.15 K over crude_pc12\'s, mu_cut the liquid viscosity '
  + 'table, sigma_ow = sigma_water - sigma_cut (Antonoff\'s rule), sigma_cut by Brock and Bird (1955) from the pr78 critical point '
  + 'and the normal boiling point, water 0.2321 mPa s (IAPWS 2008) and 54.96 mN/m (IAPWS 2014); the shape from Stokes settling '
  + '(d^2/mu) with a Hinze (1955) drop d ~ sigma^0.6, the viscosity by its logarithm as an oil\'s blends. r4 (batch 2026-12-12-catalyst-records, K1): '
  + 'hindered_sulfur and refractory_sulfur are shares of the cut\'s sulfur, together 0 at a normal boiling point of 270 C rising linearly to 0.6 '
  + 'from 350 C, split 26 to 15 (a fit on S. Ma, K. Sakanishi and I. Mochida, Ind. Eng. Chem. Res. 33 (1994) 218, groups 3 and 4); '
  + 'asphaltene_nickel and asphaltene_vanadium are shares of the cut\'s nickel and vanadium, 1.26 a / (1.26 a + r) of its asphaltenes a and '
  + 'resins r (the enrichment fitted on Alvarez and Ancheyta\'s pilot vanadium points, tools/catalyst-law); saturable_hydrogen, kg of '
  + 'hydrogen per kg, is half a mole per mole of aromatic carbon, the aromatic share 0.4 (2.2 - H/C) of the cut\'s formula (a fit).';

// The holdup weight (r3): at the desalter's design point, where every cut's viscosity table holds a real value.
const T_REF = 393.15, MU_WATER = 0.2321e-3, SIGMA_WATER = 54.96;
const brockBird = c => {
  const Pc = c.Pc / 1e5, Tbr = c.Tb / c.Tc, Q = 0.1196 * (1 + Tbr * Math.log(Pc / 1.01325) / (1 - Tbr)) - 0.279;
  return Pc ** (2 / 3) * c.Tc ** (1 / 3) * Q * Math.max(0, 1 - T_REF / c.Tc) ** (11 / 9);
};
const cutRecords = Object.fromEntries(loadComponents().filter(c => CUTS.includes(c.name)).map(c => [c.name, c]));
const holdupRaw = Object.fromEntries(CUTS.map(cut => {
  const c = cutRecords[cut];
  if (!c) throw new Error(cut + ': no record');
  const mu = evalTable(c.liq, T_REF), sigma = brockBird(c), sigmaOw = SIGMA_WATER - sigma;
  if (!(mu > 0 && sigmaOw > 0)) throw new Error(`${cut}: viscosity ${mu}, oil-water tension ${sigmaOw}`);
  return [cut, {mu, sigma, sigmaOw, h: Math.log(1 + mu / MU_WATER) / sigmaOw ** 1.2}];
}));

// The cuts' mid boiling points: crude_pc01 has no lower bound (upper - 25), crude_pc12 no upper bound (lower + 50).
const theta = {};
for (const cut of CUTS) {
  const c = readJson(path.join(MATERIALS, 'components', cut + '.json')).cut;
  const lo = c.lower_kelvin, hi = c.upper_kelvin;
  theta[cut] = lo === undefined ? hi - 25 : hi === undefined ? lo + 50 : (lo + hi) / 2;
}
// The medium crude's mass shares (basis mass: its amounts, normalised).
const assay = readJson(path.join(MATERIALS, 'assays', 'medium_crude.json'));
if (assay.basis !== 'mass') throw new Error('medium_crude: expected basis mass');
const amounts = assay.amounts_by_component;
const total = Object.values(amounts).reduce((s, v) => s + v, 0);
const w = Object.fromEntries(CUTS.map(cut => [cut, (amounts[cut] ?? 0) / total]));

const caps = Object.fromEntries(Object.keys(ANCHORS).map(tag => [tag, readJson(path.join(MATERIALS, 'solutes', tag + '.json')).maximum_per_kg_carrier]));
const constants = {}, blocks = Object.fromEntries(CUTS.map(cut => [cut, {}]));
const sig6 = v => Number(v.toPrecision(6));
for (const [tag, anchor] of Object.entries(ANCHORS)) {
  let s = 0;
  for (const cut of CUTS) s += w[cut] * form(tag, cut, theta[cut]);
  constants[tag] = anchor / s;
  for (const cut of CUTS) {
    const value = sig6(constants[tag] * form(tag, cut, theta[cut]));
    if (!(value >= 0 && value <= caps[tag])) throw new Error(`${cut} ${tag}: ${value} outside [0, ${caps[tag]}]`);
    blocks[cut][tag] = value;
  }
}
// r4: the part tags as shares of their parent, and the hydrogen a cut's aromatics can take.
const lerp = (x, x0, x1, y0, y1) => y0 + (y1 - y0) * Math.min(1, Math.max(0, (x - x0) / (x1 - x0)));
const ENRICHMENT = 1.26, HARD = {low: 270, high: 350, share: 0.6, hindered: 26, refractory: 15};
for (const cut of CUTS) {
  const p = readJson(path.join(MATERIALS, 'properties', cut + '.json')), b = blocks[cut];
  const h = lerp(p.normal_boiling_point_kelvin - 273.15, HARD.low, HARD.high, 0, HARD.share), split = HARD.hindered + HARD.refractory;
  b.hindered_sulfur = sig6(h * HARD.hindered / split);
  b.refractory_sulfur = sig6(h * HARD.refractory / split);
  const a = ENRICHMENT * b.asphaltenes, held = a + b.resins > 0 ? sig6(a / (a + b.resins)) : 0;
  b.asphaltene_nickel = held; b.asphaltene_vanadium = held;
  const el = p.thermochemistry.elements, aromatic = Math.min(1, Math.max(0, 0.4 * (2.2 - el.H / el.C)));
  b.saturable_hydrogen = sig6(0.5 * aromatic * el.C / p.molecular_weight_kg_per_mol * 0.002016);
  for (const k of ['hindered_sulfur', 'refractory_sulfur', 'asphaltene_nickel', 'asphaltene_vanadium', 'saturable_hydrogen'])
    if (!(b[k] >= 0 && b[k] <= 1)) throw new Error(`${cut} ${k}: ${b[k]} outside [0, 1]`);
}
for (const cut of CUTS) {
  const sum = blocks[cut].asphaltenes + blocks[cut].resins;
  if (!(sum < 0.9)) throw new Error(`${cut}: asphaltenes plus resins ${sum} reach 0.9; stop and report (the forms are the owner's)`);
  blocks[cut].holdup_weight = sig6(holdupRaw[cut].h / holdupRaw.crude_pc12.h);
  Object.assign(blocks[cut], {estimated: true, source: SOURCE, revision: REVISION});
}
console.log('holdup weight at ' + T_REF + ' K (mu mPa s, sigma mN/m, sigma_ow mN/m, weight):');
for (const cut of CUTS) {
  const r = holdupRaw[cut];
  console.log('  ' + cut + ' ' + (r.mu * 1e3).toPrecision(4).padStart(10) + r.sigma.toPrecision(4).padStart(8) + r.sigmaOw.toPrecision(4).padStart(8) + String(blocks[cut].holdup_weight).padStart(11));
}
{
  let hw = 0, ww = 0;
  for (const cut of CUTS) { hw += w[cut] * blocks[cut].holdup_weight; ww += w[cut]; }
  console.log('medium crude, content over the even content: ' + CUTS.map(cut => (blocks[cut].holdup_weight * ww / hw).toFixed(2)).join(' '));
}

console.log('constants a:', Object.entries(constants).map(([t, a]) => `${t} ${a.toPrecision(6)}`).join(', '));
console.log('cut          theta K   ' + Object.keys(ANCHORS).map(t => t.padStart(14)).join(''));
for (const cut of CUTS) console.log(cut.padEnd(12) + theta[cut].toFixed(2).padStart(9) + '   ' + Object.keys(ANCHORS).map(t => String(blocks[cut][t]).padStart(14)).join(''));
const whole = tag => CUTS.reduce((s, cut) => s + w[cut] * blocks[cut][tag], 0);
console.log('checks: every value within its cap; asphaltenes + resins below 0.9 on every cut (largest '
  + Math.max(...CUTS.map(c => blocks[c].asphaltenes + blocks[c].resins)).toPrecision(4) + ')');
console.log('r4 shares and saturable hydrogen (kg/kg):');
for (const cut of CUTS) console.log('  ' + cut.padEnd(12) + ['hindered_sulfur', 'refractory_sulfur', 'asphaltene_nickel', 'saturable_hydrogen'].map(k => String(blocks[cut][k]).padStart(12)).join(''));
console.log('medium crude, from the 6-digit blocks: ' + Object.keys(ANCHORS).map(t => `${t} ${whole(t).toPrecision(6)}`).join(', '));

let written = 0;
for (const cut of CUTS) {
  const file = path.join(MATERIALS, 'properties', cut + '.json'), text = fs.readFileSync(file, 'utf8'), record = JSON.parse(text);
  const same = record.content !== undefined && JSON.stringify(record.content) === JSON.stringify(blocks[cut]);
  if (same) continue;
  if (record.content !== undefined) {
    const sourceOnly = JSON.stringify({...record.content, source: ''}) === JSON.stringify({...blocks[cut], source: ''});
    if (record.content.revision === REVISION && !sourceOnly) {
      if (write) throw new Error(cut + ': holds a different content block of the same revision; bump REVISION');
      console.log(cut + ': the bundled content block differs from the computed one');
      continue;
    }
    if (!write) { console.log(cut + ': the bundled content block is ' + record.content.revision + ', the computed one ' + REVISION); continue; }
  }
  if (!write) continue;
  const eol = text.includes('\r\n') ? '\r\n' : '\n';
  if (eol === '\r\n' ? /[^\r]\n/.test(text) : text.includes('\r')) throw new Error(cut + ': mixed line ends');
  const block = JSON.stringify(blocks[cut], null, 2).split('\n').map((l, i) => i === 0 ? l : '  ' + l).join(eol);
  const marker = eol + '  "combustion": {';
  if (!('corrosion' in record) || text.split(marker).length !== 2) throw new Error(cut + ': expected a corrosion block and one top-level combustion line');
  let out;
  if (record.content === undefined) out = text.replace(marker, eol + '  "content": ' + block + ',' + marker);
  else {
    // A block of an older revision is replaced in place: from its key to the line that closes it, before the combustion line.
    const start = text.indexOf(eol + '  "content": {'), end = text.indexOf(eol + '  },' + marker, start);
    if (start < 0 || end < 0 || text.indexOf(eol + '  "content": {', start + 1) >= 0) throw new Error(cut + ': expected one top-level content block before the combustion line');
    out = text.slice(0, start) + eol + '  "content": ' + block + ',' + text.slice(end + (eol + '  },').length);
  }
  const check = JSON.parse(out);
  if (JSON.stringify(check.content) !== JSON.stringify(blocks[cut])) throw new Error(cut + ': round trip');
  const others = o => JSON.stringify(Object.fromEntries(Object.entries(o).filter(([k]) => k !== 'content')));
  if (others(check) !== others(record)) throw new Error(cut + ': other content moved');
  fs.writeFileSync(file, out);
  written++;
}
if (write) console.log('wrote ' + written + ' content blocks');
// The medium crude from the bundled files, as the catalog reads them.
const bundled = CUTS.map(cut => readJson(path.join(MATERIALS, 'properties', cut + '.json')).content);
if (bundled.every(c => c !== undefined))
  console.log('medium crude, bundled: ' + Object.entries(ANCHORS).map(([t, a]) => {
    const v = CUTS.reduce((s, cut, i) => s + w[cut] * bundled[i][t], 0);
    return `${t} ${v.toPrecision(6)} (anchor ${a}, ${((v / a - 1) * 1e6).toFixed(2)} ppm)`;
  }).join(', '));
