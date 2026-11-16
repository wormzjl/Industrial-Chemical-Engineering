// The default content profile of the twelve shared cuts (batch 2026-11-16-solute-reaction-system, WP1, plan 5.1 and 5.6):
// a `content` sub-record on properties/crude_pc01.json to crude_pc12.json for the tags nitrogen, resins, asphaltenes,
// nickel and vanadium, kg of tag per kg of cut. Each tag has one form over the cut's mid boiling point theta (K) and one
// constant a, fitted so that the medium crude (assays/medium_crude.json, basis mass) has the stated whole-crude value.
// sulfur and acid are not written: the catalog reads them from each cut's corrosion block (one source).
//
// Usage, from the repository root: node tools/crude-grades/content-profile.mjs [--write]
// Without --write it prints the blocks, the constants and the checks, and the medium crude's whole values from the bundled
// files. With --write it inserts the blocks after each record's corrosion block, keeping the file's line ends and its
// two-space indentation and changing nothing else (a record that already holds an equal block is left alone; a different
// one is refused: bump its revision by hand).
import fs from 'node:fs';
import path from 'node:path';
import {MATERIALS, CUTS, readJson} from './lib/materials.mjs';

const write = process.argv.includes('--write');
const REVISION = 'content-profile-r1';
/** The medium crude's whole-crude anchors, kg per kg of crude. */
const ANCHORS = {nitrogen: 0.0015, resins: 0.09, asphaltenes: 0.03, nickel: 15e-6, vanadium: 40e-6};
/** The residue share r of the asphaltene, nickel and vanadium forms. */
const R = {crude_pc10: 0.1, crude_pc11: 0.3, crude_pc12: 1};
const FORMS = {
  nitrogen: theta => Math.max(0, (theta - 450) / 500) ** 2,
  resins: theta => Math.min(1, Math.max(0, (theta - 650) / 350)) ** 1.5,
};
const form = (tag, cut, theta) => FORMS[tag] ? FORMS[tag](theta) : (R[cut] ?? 0);
const SOURCE = 'Estimated default profile, written by tools/crude-grades/content-profile.mjs: nitrogen a*max(0,(theta-450)/500)^2, '
  + 'resins a*clamp((theta-650)/350,0,1)^1.5, asphaltenes, nickel and vanadium a*r with r 0.1, 0.3 and 1 on crude_pc10 to crude_pc12 '
  + 'and 0 below, theta the cut\'s mid boiling point in K; each a fitted so that the medium crude has 0.15 wt% nitrogen, 9 wt% resins, '
  + '3 wt% asphaltenes, 15 mg/kg nickel and 40 mg/kg vanadium. Data for the solute tags (batch 2026-11-16-solute-reaction-system); in no identity.';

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
for (const cut of CUTS) {
  const sum = blocks[cut].asphaltenes + blocks[cut].resins;
  if (!(sum < 0.9)) throw new Error(`${cut}: asphaltenes plus resins ${sum} reach 0.9; stop and report (the forms are the owner's)`);
  Object.assign(blocks[cut], {estimated: true, source: SOURCE, revision: REVISION});
}

console.log('constants a:', Object.entries(constants).map(([t, a]) => `${t} ${a.toPrecision(6)}`).join(', '));
console.log('cut          theta K   ' + Object.keys(ANCHORS).map(t => t.padStart(14)).join(''));
for (const cut of CUTS) console.log(cut.padEnd(12) + theta[cut].toFixed(2).padStart(9) + '   ' + Object.keys(ANCHORS).map(t => String(blocks[cut][t]).padStart(14)).join(''));
const whole = tag => CUTS.reduce((s, cut) => s + w[cut] * blocks[cut][tag], 0);
console.log('checks: every value within its cap; asphaltenes + resins below 0.9 on every cut (largest '
  + Math.max(...CUTS.map(c => blocks[c].asphaltenes + blocks[c].resins)).toPrecision(4) + ')');
console.log('medium crude, from the 6-digit blocks: ' + Object.keys(ANCHORS).map(t => `${t} ${whole(t).toPrecision(6)}`).join(', '));

let written = 0;
for (const cut of CUTS) {
  const file = path.join(MATERIALS, 'properties', cut + '.json'), text = fs.readFileSync(file, 'utf8'), record = JSON.parse(text);
  if (record.content !== undefined) {
    if (JSON.stringify(record.content) !== JSON.stringify(blocks[cut])) {
      if (write) throw new Error(cut + ': holds a different content block; bump its revision by hand');
      console.log(cut + ': the bundled content block differs from the computed one');
    }
    continue;
  }
  if (!write) continue;
  const eol = text.includes('\r\n') ? '\r\n' : '\n';
  if (eol === '\r\n' ? /[^\r]\n/.test(text) : text.includes('\r')) throw new Error(cut + ': mixed line ends');
  const block = JSON.stringify(blocks[cut], null, 2).split('\n').map((l, i) => i === 0 ? l : '  ' + l).join(eol);
  const marker = eol + '  "combustion": {';
  if (!('corrosion' in record) || text.split(marker).length !== 2) throw new Error(cut + ': expected a corrosion block and one top-level combustion line');
  const out = text.replace(marker, eol + '  "content": ' + block + ',' + marker);
  const check = JSON.parse(out);
  if (JSON.stringify(check.content) !== JSON.stringify(blocks[cut])) throw new Error(cut + ': round trip');
  const others = o => JSON.stringify(Object.fromEntries(Object.entries(o).filter(([k]) => k !== 'content')));
  if (others(check) !== others(record)) throw new Error(cut + ': other content moved');
  fs.writeFileSync(file, out);
  written++;
}
if (write) console.log('inserted ' + written + ' content blocks');
// The medium crude from the bundled files, as the catalog reads them.
const bundled = CUTS.map(cut => readJson(path.join(MATERIALS, 'properties', cut + '.json')).content);
if (bundled.every(c => c !== undefined))
  console.log('medium crude, bundled: ' + Object.entries(ANCHORS).map(([t, a]) => {
    const v = CUTS.reduce((s, cut, i) => s + w[cut] * bundled[i][t], 0);
    return `${t} ${v.toPrecision(6)} (anchor ${a}, ${((v / a - 1) * 1e6).toFixed(2)} ppm)`;
  }).join(', '));
