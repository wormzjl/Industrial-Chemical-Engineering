// The catalytic reaction records' constants from the law check's fixture (batch 2026-12-12-catalyst-records, K2).
// Run from the worktree root after every reference run (`node tools/catalyst-law/law.mjs --fixture`):
//   node tools/catalyst-law/records.mjs           rewrites each record's "constant" whose value moved and steps its revision
//   node tools/catalyst-law/records.mjs --check   changes nothing; exits 1 if a record's constant differs from the fixture's
// Only the "constant" line and the "revision" line of a record are touched; the rest of the file (line ends included) stays.
// SI: (cm3/(g s))(cm3/mol)^n is (m3/(kg s))(m3/mol)^n times 1e-3 x 1e-6^n.
import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const fixture = JSON.parse(fs.readFileSync(path.join(root, 'tools', 'catalyst-law', 'catalyst-law.json'), 'utf8'));
const C = fixture.constants;
const dir = path.join(root, 'src', 'main', 'resources', 'data', 'icheme', 'materials', 'reactions');
const sulfur = 1e-3 * Math.pow(1e-6, C.ORDER_H2); // the sulfur classes: the dissolved hydrogen to the power ORDER_H2
const plain = 1e-3; // cm3/(g s) to m3/(kg s)
const nitrogen = 1e-3 * Math.pow(1e-6, C.ORDER_N); // the nitrogen classes: the dissolved hydrogen to the power ORDER_N, absolute

// Each record's constant, SI. The nitrogen classes: the law check writes K (C_H2 / C_H2 of Ma); the record holds K over Ma's
// dissolved hydrogen. Saturation: -ln(1 - share) x LHSV0 per hour at unit space velocity. Hydrocracking: Mohanty's eq. 22, the
// first stage, at 380 C, per second (not a fixture constant: read, written here).
const want = {
  desulfurisation_easy: C.lumps.easy * sulfur,
  desulfurisation_hindered: C.classConstants360C[2] * sulfur,
  desulfurisation_refractory: C.classConstants360C[3] * sulfur,
  desulfurisation_bound: C.K_BOUND * sulfur,
  denitrogenation: C.K_NF / C.maReference.cH2 * nitrogen,
  denitrogenation_bound: C.K_NB / C.maReference.cH2 * nitrogen,
  demetallation_vanadium: C.freeVanadium * plain,
  demetallation_nickel: C.freeVanadium * C.nickelFactor * plain,
  asphaltene_conversion: C.asphalteneConversion * plain,
  saturation: -Math.log(1 - C.SAT.share) * C.SAT.lhsv0 / 3600,
  hydrocracking: 0.9906e7 * Math.exp(-10620 / 653.15) / 3600,
};

// Two values are the same if they are within 4 ulp: Node's Math and the generator that wrote the first records
// (Python's libm) may differ in the last digit of a log or an exp.
const same = (a, b) => Math.abs(a - b) <= 4 * Number.EPSILON * Math.max(Math.abs(a), Math.abs(b));
const check = process.argv.includes('--check');
let moved = 0;
for (const [id, value] of Object.entries(want)) {
  const file = path.join(dir, id + '.json');
  const text = fs.readFileSync(file, 'utf8');
  const record = JSON.parse(text);
  if (record.law?.type !== 'catalytic') throw new Error(`${id}: not a catalytic record`);
  const now = record.law.constant;
  if (same(now, value)) { console.log(`${id}: ${now} unchanged`); continue; }
  moved++;
  if (check) { console.log(`${id}: ${now} in the record, ${value} from the fixture`); continue; }
  const m = /^(.*)-r(\d+)$/.exec(record.revision);
  const revision = `${m[1]}-r${Number(m[2]) + 1}`;
  const constantLine = /("constant":\s*)(-?[0-9.eE+-]+)/;
  const revisionLine = /("revision":\s*")([^"]+)(")/;
  if (!constantLine.test(text) || !revisionLine.test(text)) throw new Error(`${id}: no constant or revision line`);
  fs.writeFileSync(file, text.replace(constantLine, `$1${value}`).replace(revisionLine, `$1${revision}$3`));
  console.log(`${id}: ${now} -> ${value}, ${record.revision} -> ${revision}`);
}
if (check && moved) { console.log(`${moved} record(s) differ from the fixture`); process.exit(1); }
console.log(check ? 'every record holds the fixture\'s constant' : `${moved} record(s) rewritten`);
