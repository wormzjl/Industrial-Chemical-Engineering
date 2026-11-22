// The per-cut sulfur (wt%) and acid number (mg KOH/g) of the `corrosion` sub-record of crude_pc01..12, as smooth forms of
// the cut's mid boiling point theta (K) (batch 2026-11-16-solute-reaction-system, tag spread; it replaces the fit of
// batch 2026-11-16-fouling-corrosion, corrosion-fit-r1). The corrosion block is the one home of these values: the catalog
// reads the sulfur and acid tags' default profile from it (MaterialCatalog.contentProfile), and each assay states its own
// whole-crude sulfur and acid number in its content block's targets, which one factor per tag meets.
//
//   sulfur       a_S * (max(0, (theta - 455) / (1100 - 455)) + 0.035 * (theta - 200) / (1100 - 200))   wt%: the first
//                term carries the sulfur of the kerosene and heavier cuts, the small second term gives the naphtha its
//                mercaptans and sulfides (above 0 on every cut, never falling). r3: fitted by least squares on the log of
//                cut over whole-crude sulfur, one free factor per crude, checked against the TotalEnergies assay sheets of
//                Upper Zakum, Al Shaheen, Oman and Murban (a residue cut against the form's mean over the model cuts in its
//                range, on the medium crude's shares); the naphtha scatters by a factor of 60 between them
//   acid number  a_A * exp(-((theta - 740) / 150) ^ 2)                mg KOH/g: the naphthenic acids peak in the vacuum gas oil
//
// Each a is scaled so that the medium crude (assays/medium_crude.json, basis mass) has 1.5 wt% sulfur and acid number 0.3.
// theta as tools/crude-grades/content-profile.mjs takes it: crude_pc01 has no lower bound (upper - 25), crude_pc12 no upper
// bound (lower + 50). The light ends carry neither.
//
// Usage, from the repository root: node tools/fouling-corrosion/cut-forms.mjs [--write]
// Without --write it prints the constants, the values, the checks and each assay's factor. With --write it replaces the
// sulfur_mass_percent, acid_number, source and revision lines of each record's corrosion block, keeping the file's line
// ends and everything else (fouling and estimated stay). Deterministic.
import fs from 'node:fs';
import path from 'node:path';
import {MATERIALS, CUTS, readJson} from '../crude-grades/lib/materials.mjs';

const write = process.argv.includes('--write');
const REVISION = 'corrosion-form-r3';
const SULFUR = {theta0: 455, theta1: 1100, floorFrom: 200, floor: 0.035, medium: 1.5};
const ACID = {thetaM: 740, s: 150, medium: 0.3};
const FORMS = {
  sulfur: theta => Math.max(0, (theta - SULFUR.theta0) / (SULFUR.theta1 - SULFUR.theta0))
    + SULFUR.floor * (theta - SULFUR.floorFrom) / (SULFUR.theta1 - SULFUR.floorFrom),
  acid: theta => Math.exp(-(((theta - ACID.thetaM) / ACID.s) ** 2)),
};
// Each assay's whole-crude sulfur (its specification) and acid number (its content block's target).
const ASSAYS = {light_crude: [0.2, 0.1], medium_crude: [1.5, 0.3], heavy_crude: [3, 1.5], oil_sand_dilbit: [3.74, 2.5]};
// The readers' bounds after a crude's factor: the tags' maximum_per_kg_carrier (sulfur 0.08 = 8 wt%, acid 0.02 = 20 mg KOH/g).
const CAPS = {sulfur: readJson(path.join(MATERIALS, 'solutes', 'sulfur.json')).maximum_per_kg_carrier * 100,
  acid: readJson(path.join(MATERIALS, 'solutes', 'acid.json')).maximum_per_kg_carrier * 1000};

const theta = CUTS.map(cut => {
  const c = readJson(path.join(MATERIALS, 'components', cut + '.json')).cut;
  const lo = c.lower_kelvin, hi = c.upper_kelvin;
  return lo === undefined ? hi - 25 : hi === undefined ? lo + 50 : (lo + hi) / 2;
});
const shares = name => {
  const a = readJson(path.join(MATERIALS, 'assays', name + '.json'));
  if (a.basis !== 'mass') throw new Error(name + ': expected basis mass');
  const total = Object.values(a.amounts_by_component).reduce((s, v) => s + v, 0);
  return CUTS.map(cut => (a.amounts_by_component[cut] ?? 0) / total);
};
const w = shares('medium_crude');
const whole = (shares, values) => shares.reduce((s, x, i) => s + x * values[i], 0);
const sig6 = v => Number(v.toPrecision(6));
const constants = {}, values = {};
for (const [tag, medium] of [['sulfur', SULFUR.medium], ['acid', ACID.medium]]) {
  const f = theta.map(FORMS[tag]);
  constants[tag] = medium / whole(w, f);
  values[tag] = f.map(x => sig6(constants[tag] * x));
}
const SOURCE = 'Estimated. Sulfur a*(max(0,(theta-455)/(1100-455)) + 0.035*(theta-200)/(1100-200)) wt% (a ' + constants.sulfur.toPrecision(6)
  + ') and acid number a*exp(-((theta-740)/150)^2) mg KOH/g (a ' + constants.acid.toPrecision(6)
  + '), theta the cut\'s mid boiling point in K, written by tools/fouling-corrosion/cut-forms.mjs: sulfur rises with the boiling '
  + 'range from a trace in the light naphtha (its mercaptans and sulfides: the linear term) to the most in the residue, the naphthenic '
  + 'acids peak in the vacuum gas oil; the sulfur form fitted to the cut over whole-crude sulfur of public assays, checked against '
  + 'the TotalEnergies sheets of Upper Zakum, Al Shaheen, Oman and Murban; each a scaled '
  + 'so that the medium crude has 1.5 wt% sulfur and acid number 0.3. Each assay states its own whole-crude sulfur and acid number, '
  + 'met by one factor on these values. Fouling number from the TEMA rows: light cuts 0, crude and heavy cuts 0.0005, residue '
  + '0.0018 m2K/W. Data for the integrity laws and the sulfur and acid tags; in no identity.';

console.log(`constants: sulfur a ${constants.sulfur.toPrecision(6)} wt%, acid a ${constants.acid.toPrecision(6)} mg KOH/g`);
console.log('cut          theta K    sulfur wt%   acid mg KOH/g');
CUTS.forEach((cut, i) => console.log(cut.padEnd(12) + theta[i].toFixed(2).padStart(9) + String(values.sulfur[i]).padStart(13) + String(values.acid[i]).padStart(16)));
console.log(`medium crude from the 6-digit values: sulfur ${whole(w, values.sulfur).toPrecision(6)} wt%, acid ${whole(w, values.acid).toPrecision(6)}`);
// A loose sanity check on the medium crude (printed, not enforced: the form is fitted to the sheets, not to these bands).
const band = (i, lo, hi) => values.sulfur[i] >= lo && values.sulfur[i] <= hi;
for (const [label, ok] of [
  ['naphtha (pc01-03) 0.001 to 0.05', [0, 1, 2].every(i => band(i, 0.001, 0.05))],
  ['kerosene (pc04) 0.05 to 0.3', band(3, 0.05, 0.3)],
  ['diesel (pc05-07) 0.3 to 1.5', [4, 5, 6].every(i => band(i, 0.3, 1.5))],
  ['vacuum gas oil (pc08-09) 1.4 to 2.5', [7, 8].every(i => band(i, 1.4, 2.5))],
  ['residue (pc10-12) 2.5 to 6', [9, 10, 11].every(i => band(i, 2.5, 6))],
]) console.log((ok ? 'near ' : 'off  ') + 'sulfur sanity band: ' + label);
const checks = [
  ['sulfur: above 0 on every cut and never falling', values.sulfur.every((x, i) => x > 0 && (i === 0 || x >= values.sulfur[i - 1]))],
  ['acid: naphtha (pc01-03) under 0.02', [0, 1, 2].every(i => values.acid[i] < 0.02)],
  ['acid: the peak on pc08 or pc09', [7, 8].includes(values.acid.indexOf(Math.max(...values.acid)))],
  ['acid: pc12 under the whole crude', values.acid[11] < ACID.medium],
];
for (const [label, ok] of checks) console.log((ok ? 'ok   ' : 'MISS ') + label);
console.log('assay            sulfur: whole at factor 1, factor, largest cut after it (cap)   acid: the same');
for (const [name, [s, a]] of Object.entries(ASSAYS)) {
  const ws = shares(name), fs_ = s / whole(ws, values.sulfur), fa = a / whole(ws, values.acid);
  const ms = Math.max(...values.sulfur) * fs_, ma = Math.max(...values.acid) * fa;
  console.log(name.padEnd(16), whole(ws, values.sulfur).toFixed(3), fs_.toFixed(3), ms.toFixed(2) + (ms > CAPS.sulfur ? ' (above ' + CAPS.sulfur + ': the fit caps it)' : ''),
    '  ', whole(ws, values.acid).toFixed(3), fa.toFixed(3), ma.toFixed(2) + (ma > CAPS.acid ? ' (above ' + CAPS.acid + ': refused)' : ''));
  if (ma > CAPS.acid) throw new Error(name + ': the acid number after its factor leaves the reader\'s range');
}
if (!checks.every(c => c[1])) throw new Error('a criterion is missed; change the forms');

let written = 0;
for (let i = 0; i < CUTS.length; i++) {
  const cut = CUTS[i], file = path.join(MATERIALS, 'properties', cut + '.json'), text = fs.readFileSync(file, 'utf8'), record = JSON.parse(text);
  const c = record.corrosion;
  if (c === undefined) throw new Error(cut + ': no corrosion block');
  const wanted = {...c, sulfur_mass_percent: values.sulfur[i], acid_number: values.acid[i], source: SOURCE, revision: REVISION};
  if (JSON.stringify(c) === JSON.stringify(wanted)) continue;
  if (c.revision === REVISION) {
    if (write) throw new Error(cut + ': holds a different corrosion block of the same revision; bump REVISION');
    console.log(cut + ': the bundled corrosion block differs from the computed one');
    continue;
  }
  if (!write) { console.log(cut + ': the bundled corrosion block is ' + c.revision + ', the computed one ' + REVISION); continue; }
  const eol = text.includes('\r\n') ? '\r\n' : '\n';
  const start = text.indexOf(eol + '  "corrosion": {'), end = text.indexOf(eol + '  }', start + 1);
  if (start < 0 || end < 0 || text.indexOf(eol + '  "corrosion": {', start + 1) >= 0) throw new Error(cut + ': expected one top-level corrosion block');
  const close = end + eol.length; // the block's lines through the line end before its closing brace
  let block = text.slice(start, close);
  for (const [key, value] of Object.entries({sulfur_mass_percent: wanted.sulfur_mass_percent, acid_number: wanted.acid_number, source: SOURCE, revision: REVISION})) {
    const line = new RegExp('(' + eol + '    "' + key + '": )([^\\r\\n]*?)(,?)(?=' + eol + ')');
    if (!line.test(block)) throw new Error(cut + ': no ' + key + ' line in its corrosion block');
    block = block.replace(line, (_, head, __, comma) => head + JSON.stringify(value) + comma);
  }
  const out = text.slice(0, start) + block + text.slice(close);
  const check = JSON.parse(out);
  if (JSON.stringify(check.corrosion) !== JSON.stringify(wanted)) throw new Error(cut + ': round trip');
  const others = o => JSON.stringify(Object.fromEntries(Object.entries(o).filter(([k]) => k !== 'corrosion')));
  if (others(check) !== others(record)) throw new Error(cut + ': other content moved');
  fs.writeFileSync(file, out);
  written++;
}
if (write) console.log('wrote ' + written + ' corrosion blocks');
