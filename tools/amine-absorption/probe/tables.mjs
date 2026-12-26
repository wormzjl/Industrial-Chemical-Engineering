// The review's T2 tables from the probe's own output.
// Usage (repository root): node tools/amine-absorption/probe/tables.mjs failures|worst <output of "run.sh t2 <candidate> all">
//   failures: every state of cases i to iv that breaks P1, P2 or P3, one row per solution, line, case and point, its loadings with their values.
//   worst: the worst case of each solution and loading over cases i to iv.
import { readFileSync } from 'node:fs';
const [mode, file] = process.argv.slice(2);
const rows = [], text = readFileSync(file, 'utf8').split(/\r?\n/), rises = [];
let amine = '';
for (const line of text) {
  const head = /^## (\w+): boiling/.exec(line);
  if (head) amine = head[1];
  const rise = /^CO2 (\S+) H2S (\S+): (\S+) K/.exec(line);
  if (rise) rises.push({ amine, load: `${rise[1]}+${rise[2]}`, rise: rise[3] });
  const m = /^(ok|FAIL [P\d ]+?) \| (\w+) \| (.+?) \| CO2 (\S+) H2S (\S+) \| (\S+) C (\S+) bar \| (\w+) \|(.*)\| flash/.exec(line);
  if (!m || m[3].startsWith('v ')) continue;
  const phases = [...m[9].matchAll(/\[(\w+) (\w+) (\S+) mol: water (\S+) amine (\S+) bCO2 (\S+) bH2S (\S+) cut (\S+?)\]/g)]
    .map((p) => ({ kind: p[2], total: +p[3], bound: [+p[6], +p[7]] }));
  const whole = [0, 1].map((b) => phases.reduce((s, p) => s + p.total * p.bound[b], 0));
  const vapour = Math.max(0, ...phases.filter((p) => p.kind === 'gas').flatMap((p) => p.bound));
  const oil = Math.max(0, ...phases.filter((p) => p.kind === 'oil').flatMap((p) => p.bound.map((x, b) => (whole[b] > 0 ? (p.total * x) / whole[b] : 0))));
  const count = (kind) => phases.filter((p) => p.kind === kind).length;
  rows.push({ tags: m[1].replace('FAIL', '').trim().split(' ').filter((t) => t !== 'ok'), amine: m[2], what: m[3].split(' ')[0], load: `${m[4]}+${m[5]}`, point: `${m[6]} °C ${m[7]} bar`,
    set: `${count('gas')} gas, ${count('aqueous')} aqueous, ${count('oil')} oil`, vapour, oil });
}
const e = (v) => (v === 0 ? '0' : v.toExponential(1));
if (mode === 'failures') {
  const groups = new Map();
  for (const r of rows) for (const tag of r.tags) {
    const key = [r.amine, tag, r.what, r.point].join(' | ');
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(`${r.load}: ${tag === 'P1' ? r.set : e(tag === 'P2' ? r.vapour : r.oil)}`);
  }
  // Points with the same loadings and values within a group of cases stay apart: the table is the record.
  console.log('| Solution | Line | Case | Point | Loading CO2+H2S: value |\n|---|---|---|---|---|');
  for (const [key, list] of [...groups].sort((a, b) => (a[0] < b[0] ? -1 : 1))) console.log(`| ${key} | ${list.join('; ')} |`);
} else {
  console.log('| Solution | Loading CO2+H2S | States | Lines broken | Largest bound fraction in a vapour | Largest share of a bound compound in the oil | Boiling point at 2 bar, rise |\n|---|---|---|---|---|---|---|');
  const keys = [...new Set(rows.map((r) => r.amine + '|' + r.load))];
  for (const key of keys) {
    const [a, load] = key.split('|'), own = rows.filter((r) => r.amine === a && r.load === load);
    const v = own.reduce((x, y) => (y.vapour > x.vapour ? y : x)), o = own.reduce((x, y) => (y.oil > x.oil ? y : x));
    console.log(`| ${a} | ${load} | ${own.length} | ${own.filter((r) => r.tags.length).length} | ${e(v.vapour)}${v.vapour ? ` (${v.what}, ${v.point})` : ''} | ${e(o.oil)}${o.oil ? ` (${o.point})` : ''} | ${rises.find((r) => r.amine === a && r.load === load)?.rise ?? '-'} K |`);
  }
}
