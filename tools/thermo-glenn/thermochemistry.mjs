// Writes the ideal-gas thermochemistry sub-records (batch 2026-11-16-solute-reaction-system, CK-0) from the NASA Glenn
// nine-coefficient data copied in glenn-coefficients.txt (NASA/TP-2002-211556, via the CEA program's thermo.inp page).
//
// Usage: node tools/thermo-glenn/thermochemistry.mjs <materials dir> <scratch dir> [--replace] [--only=<name>;<name>...]
// (--only: the source's species names to write, separated by ';' (a name may hold a comma), e.g. T4's eight hydrocarbons; every other block is left as it is.)
//
// Per species: its ranges up to 6 000 K, ascending and touching; the form checked (cp at 298.15 K and cp, H and S from both
// sides of every joint, printed); the standard entropy at 298.15 K and 1 bar from the first range's polynomial, also where
// that range starts at 300 K (the reference point IdealGasThermo uses; the value by the held cp is printed beside it). The
// source text names the report, the page and the data the block's comment line names. The nine gases' blocks are
// written as ideal_gas_thermochemistry through tools/compound-import/insert-subrecord.mjs (wrappers in <scratch dir>);
// graphite's as carbon_thermochemistry on solids/coke.json, which has no viscosity line for that tool: this script inserts
// it before the record's closing brace with the same checks (the block reads back equal, nothing else moves, one kind of
// line end). Nothing else in a record changes: a sub-record carries its own revision.
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';

const here = dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const replace = args.includes('--replace');
const onlyArg = args.find((a) => a.startsWith('--only='));
const only = onlyArg ? new Set(onlyArg.slice('--only='.length).split(';')) : null;
const [materials, scratch] = args.filter((a) => a !== '--replace' && !a.startsWith('--only='));
if (!materials || !scratch) { console.error('usage: node thermochemistry.mjs <materials dir> <scratch dir> [--replace]'); process.exit(2); }

const R = 8.31446261815324; // J/mol K, as the source's form uses it
const SOURCE = (data, read = '2026-11-17') => 'NASA Glenn coefficients: B. J. McBride, M. J. Zehe, S. Gordon, "NASA Glenn Coefficients for Calculating Thermodynamic Properties of Individual Species", NASA/TP-2002-211556 (a United States government work, redistributable), nine-coefficient form, as distributed with the CEA program: page https://github.com/nasa/cea/blob/main/data/thermo.inp, read ' + read + ', nothing downloaded; the data its comment line names: ' + data + '. Copied in tools/thermo-glenn/glenn-coefficients.txt and written by tools/thermo-glenn/thermochemistry.mjs. Gives the shape of H and S (H(T) - H(298.15), S(T) at 1 bar); the heat of formation stays this record\'s thermochemistry.';
// The source's species name, the record and its key.
const TARGETS = {
  CH4: { path: 'properties/tjl20_methane.json', component: 'Methane' },
  O2: { path: 'properties/chemsep_oxygen.json', component: 'Oxygen' },
  N2: { path: 'properties/nitrogen.json', component: 'Nitrogen' },
  CO: { path: 'properties/chemsep_carbon_monoxide.json', component: 'CarbonMonoxide' },
  CO2: { path: 'properties/chemsep_carbon_dioxide.json', component: 'CarbonDioxide' },
  H2: { path: 'properties/chemsep_hydrogen.json', component: 'Hydrogen' },
  H2O: { path: 'water/water.json' },
  SO2: { path: 'properties/chemsep_sulfur_dioxide.json', component: 'SulfurDioxide' },
  HCL: { path: 'properties/chemsep_hydrogen_chloride.json', component: 'HydrogenChloride' },
  'C(gr)': { path: 'solids/coke.json', key: 'carbon_thermochemistry' },
  // T4 (batch 2026-11-16-solute-reaction-system): the light compounds of the thermal cracking steps, read 2026-11-18.
  C2H6: { path: 'properties/tjl19_ethane.json', component: 'Ethane', read: '2026-11-18' },
  C2H4: { path: 'properties/chemsep_ethylene.json', component: 'Ethylene', read: '2026-11-18' },
  C3H8: { path: 'properties/tjl19_propane.json', component: 'Propane', read: '2026-11-18' },
  'C3H6,propylene': { path: 'properties/chemsep_propylene.json', component: 'Propylene', read: '2026-11-18' },
  'C4H10,n-butane': { path: 'properties/tjl19_n_butane.json', component: 'N-butane', read: '2026-11-18' },
  'C4H10,isobutane': { path: 'properties/tjl19_isobutane.json', component: 'Isobutane', read: '2026-11-18' },
  'C4H8,1-butene': { path: 'properties/chemsep_butene_1.json', component: 'Butene-1', read: '2026-11-18' },
  'C4H8,isobutene': { path: 'properties/chemsep_isobutene.json', component: 'Isobutene', read: '2026-11-18' },
};
const TOP = 6000;

const num = (s) => Number(s.trim().replace('D', 'E'));
const lines = readFileSync(join(here, 'glenn-coefficients.txt'), 'utf8').replace(/\r/g, '').split('\n');
const species = {};
for (let i = 0; i < lines.length; i++) {
  if (!lines[i].startsWith('@ ')) continue;
  const page = Number(lines[i].slice(2)), name = lines[i + 1].slice(0, 18).trim(), data = lines[i + 1].slice(18).trim().replace(/\.$/, ''), head = lines[i + 2];
  const count = Number(head.slice(0, 2)), hf = num(head.slice(65, 80));
  const ranges = [];
  for (let k = 0; k < count; k++) {
    const a = lines[i + 3 + 3 * k], b = lines[i + 4 + 3 * k], c = lines[i + 5 + 3 * k];
    const from = num(a.slice(0, 11)), to = num(a.slice(11, 21));
    const f = (s, j) => num(s.slice(16 * j, 16 * j + 16));
    const coefficients = [f(b, 0), f(b, 1), f(b, 2), f(b, 3), f(b, 4), f(c, 0), f(c, 1), f(c, 3), f(c, 4)];
    if (to <= TOP) ranges.push({ from_kelvin: from, to_kelvin: to, coefficients });
  }
  species[name] = { page, hf, ranges, data };
}

const cp = (a, T) => R * (a[0] / T ** 2 + a[1] / T + a[2] + a[3] * T + a[4] * T ** 2 + a[5] * T ** 3 + a[6] * T ** 4);
const h = (a, T) => R * T * (-a[0] / T ** 2 + a[1] * Math.log(T) / T + a[2] + a[3] * T / 2 + a[4] * T ** 2 / 3 + a[5] * T ** 3 / 4 + a[6] * T ** 4 / 5 + a[7] / T);
const s = (a, T) => R * (-a[0] / T ** 2 / 2 - a[1] / T + a[2] * Math.log(T) + a[3] * T + a[4] * T ** 2 / 2 + a[5] * T ** 3 / 3 + a[6] * T ** 4 / 4 + a[8]);
const rel = (x, y) => Math.abs(x - y) / Math.max(Math.abs(x), Math.abs(y), 1e-300);

mkdirSync(join(scratch, 'wrappers'), { recursive: true });
const report = [];
for (const [name, target] of Object.entries(TARGETS)) {
  if (only && !only.has(name)) continue;
  const sp = species[name];
  if (!sp) throw new Error(name + ': not in glenn-coefficients.txt');
  const r = sp.ranges;
  for (let k = 1; k < r.length; k++) if (r[k].from_kelvin !== r[k - 1].to_kelvin) throw new Error(name + ': ranges do not touch');
  const first = r[0].coefficients, T0 = 298.15;
  // The standard entropy at 298.15 K by the first range's polynomial; where that range starts above 298.15 K, the values by
  // the held cp from its start are printed beside it (the size of the choice).
  const inside = r[0].from_kelvin <= T0, t1 = r[0].from_kelvin;
  const s298 = s(first, T0);
  const held = inside ? '' : `; by the held cp from ${t1} K: H(298.15) ${(h(first, t1) - cp(first, t1) * (t1 - T0)).toFixed(3)} against ${h(first, T0).toFixed(3)} J/mol, S(298.15) ${(s(first, t1) - cp(first, t1) * Math.log(t1 / T0)).toFixed(6)} against ${s298.toFixed(6)} J/mol K`;
  const joints = [];
  for (let k = 1; k < r.length; k++) {
    const T = r[k].from_kelvin, lo = r[k - 1].coefficients, hi = r[k].coefficients;
    joints.push(`${T} K: cp ${cp(lo, T).toFixed(4)}/${cp(hi, T).toFixed(4)} (${(100 * rel(cp(lo, T), cp(hi, T))).toFixed(3)} %), H ${(100 * rel(h(lo, T), h(hi, T))).toFixed(3)} %, S ${(100 * rel(s(lo, T), s(hi, T))).toFixed(3)} %`);
  }
  const block = { source: SOURCE(sp.data, target.read), revision: 'nasa-glenn-r1', standard_entropy_j_per_mol_kelvin: Number(s298.toPrecision(10)), ranges: r };
  const key = target.key ?? 'ideal_gas_thermochemistry';
  report.push(`${name} (page line ${sp.page}): ranges ${r.map((x) => x.from_kelvin + '-' + x.to_kelvin).join(', ')}; cp(298.15) ${cp(first, T0).toFixed(4)}${inside ? '' : ' (polynomial below its range)'}; S(298.15) ${s298.toFixed(4)}; source Hf ${sp.hf}; ${joints.join('; ')}${held}`);
  if (key === 'ideal_gas_thermochemistry') {
    const id = JSON.parse(readFileSync(join(materials, target.path), 'utf8')).id;
    writeFileSync(join(scratch, 'wrappers', name.toLowerCase().replace(/[^a-z0-9]+/g, '_') + '.json'), JSON.stringify({ id, path: target.path, component: target.component, [key]: block }, null, 2));
  } else insertAtEnd(join(materials, target.path), key, block);
}
console.log(report.join('\n'));
const tool = join(here, '..', 'compound-import', 'insert-subrecord.mjs');
console.log(execFileSync(process.execPath, [tool, 'ideal_gas_thermochemistry', join(scratch, 'wrappers'), materials, ...(replace ? ['--replace'] : [])], { encoding: 'utf8' }).trim());

/** {@code key: block} as the record's last key, with insert-subrecord.mjs's checks; the text before it is kept byte for byte. */
function insertAtEnd(path, key, block) {
  const text = readFileSync(path, 'utf8'), record = JSON.parse(text);
  const crlf = String.fromCharCode(13, 10), lf = String.fromCharCode(10), cr = String.fromCharCode(13);
  const eol = text.includes(crlf) ? crlf : lf;
  const mixed = (t) => (eol === crlf ? t.split(crlf).join('').includes(lf) : t.includes(cr));
  if (mixed(text)) throw new Error(path + ': mixed line ends');
  if (key in record) throw new Error(path + ': already has ' + key);
  const end = text.lastIndexOf('}'), body = text.slice(0, end).trimEnd();
  const inner = JSON.stringify(block, null, 2).split(lf).map((l, i) => (i === 0 ? l : '  ' + l)).join(eol);
  const out = body + ',' + eol + '  "' + key + '": ' + inner + eol + '}' + text.slice(end + 1);
  const check = JSON.parse(out);
  if (JSON.stringify(check[key]) !== JSON.stringify(block)) throw new Error(path + ': round trip');
  const others = (o) => JSON.stringify(Object.fromEntries(Object.entries(o).filter(([k]) => k !== key)));
  if (others(check) !== others(record)) throw new Error(path + ': other content moved');
  if (mixed(out)) throw new Error(path + ': line ends changed');
  writeFileSync(path, out);
  console.log('inserted 1 ' + key + ' sub-record');
}
