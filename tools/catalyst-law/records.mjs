// The catalytic reaction records' numbers from the law check's fixture (batch 2026-12-12-catalyst-records, K2).
// Run from the worktree root after every reference run (`node tools/catalyst-law/law.mjs --fixture`):
//   node tools/catalyst-law/records.mjs           rewrites each record's numbers that moved and steps its revision
//   node tools/catalyst-law/records.mjs --check   changes nothing; exits 1 if a record's number differs from the fixture's
// Every number a record takes from the fixture is written and checked: the constant, the reference temperature, the energy, the
// hydrogen order, Ma's dissolved hydrogen, the ratio power, the hydrogen sulfide constant and heat, the direct share, the
// hydrogen per unit or by route, the carrier's diameter, the bound capacity, the saturation block, the kernel's nitrogen weight.
// Numbers the fixture does not hold (read values such as a heat per mole of hydrogen, 643.15 K, Mohanty's rate) are the
// records' own and are not touched. Only the lines of the numbers that move and the "revision" line are rewritten; the rest of
// the file (line ends included) stays.
// SI: (cm3/(g s))(cm3/mol)^n is (m3/(kg s))(m3/mol)^n times 1e-3 x 1e-6^n; mol/cm3 is 1e6 mol/m3; nm is 1e-9 m; MPa is 1e6 Pa.
import fs from 'node:fs';
import path from 'node:path';
// A number as JSON: shortest round trip, in exponent form below 1e-3 (as the records hold them).
const number = v => v !== 0 && Math.abs(v) < 1e-3 ? v.toExponential() : String(v);

const root = process.cwd();
const fixture = JSON.parse(fs.readFileSync(path.join(root, 'tools', 'catalyst-law', 'catalyst-law.json'), 'utf8'));
const C = fixture.constants;
const dir = path.join(root, 'src', 'main', 'resources', 'data', 'icheme', 'materials', 'reactions');
const sulfurUnit = 1e-3 * Math.pow(1e-6, C.ORDER_H2); // the sulfur classes: the dissolved hydrogen to the power ORDER_H2
const plain = 1e-3; // cm3/(g s) to m3/(kg s)
const nitrogenUnit = 1e-3 * Math.pow(1e-6, C.ORDER_N); // the nitrogen classes: the dissolved hydrogen to the power ORDER_N, absolute

// The sulfur law's hydrogen terms, shared by the four sulfur records.
const sulfurTerms = {
  'law.reference_kelvin': C.maReference.T, 'law.activation_joule_per_mole': C.E_S, 'law.hydrogen_order': C.ORDER_H2,
  'law.hydrogen_reference_concentration': C.maReference.cH2 * 1e6, 'law.ratio_power': C.RATIO_POWER,
  'law.hydrogen_sulfide_constant': C.KH2S_370C * 1e-6, 'law.hydrogen_sulfide_heat': C.KH2S_heat,
};
const byRoute = { 'law.hydrogen_direct': C.H2_PER_S.direct, 'law.hydrogen_hydrogenation': C.H2_PER_S.hyd };
// The nitrogen classes: the law check writes K (C_H2 / C_H2 of Ma); the record holds K over Ma's dissolved hydrogen.
const nitrogenTerms = { 'law.reference_kelvin': C.maReference.T, 'law.activation_joule_per_mole': C.E_N, 'law.hydrogen_order': C.ORDER_N };
// The acids: as the nitrogen classes, the dissolved hydrogen to the power ORDER_ACID.
const acidTerms = { 'law.constant': C.K_ACID / Math.pow(C.maReference.cH2, C.ORDER_ACID) * 1e-3 * Math.pow(1e-6, C.ORDER_ACID), 'law.reference_kelvin': C.maReference.T, 'law.activation_joule_per_mole': C.E_ACID, 'law.hydrogen_order': C.ORDER_ACID };
const metals = { 'law.reference_kelvin': C.T_M, 'law.activation_joule_per_mole': C.E_M, 'law.size.diameter_metres': C.D_FREE * 1e-9 };

// Each record's numbers by their path in the record. Saturation's constant: SAT.k per hour at unit space
// velocity, on free sites and before the pellet's diffusion; its site constants per kg/kg at the density SAT_RHO. Hydrocracking's constant is Mohanty's eq. 22 (read; not a fixture constant) and is not written here.
const want = {
  desulfurisation_easy: { 'law.constant': C.lumps.easy * sulfurUnit, ...sulfurTerms, 'law.direct_share': C.DIRECT.easy, 'law.hydrogen_per_unit': C.H2_PER_S.easy },
  desulfurisation_hindered: { 'law.constant': C.classConstants360C[2] * sulfurUnit, ...sulfurTerms, 'law.direct_share': C.DIRECT.hindered, ...byRoute },
  desulfurisation_refractory: { 'law.constant': C.classConstants360C[3] * sulfurUnit, ...sulfurTerms, 'law.direct_share': C.DIRECT.refractory, ...byRoute },
  desulfurisation_bound: {
    'law.constant': C.K_BOUND * sulfurUnit, ...sulfurTerms, 'law.direct_share': C.DIRECT.bound, ...byRoute,
    'law.size.diameter_metres': C.boundCarrier_nm * 1e-9, 'law.bound.capacity': C.BOUND_CAP,
  },
  denitrogenation: { 'law.constant': C.K_NF / C.maReference.cH2 * nitrogenUnit, ...nitrogenTerms },
  denitrogenation_bound: {
    'law.constant': C.K_NB / C.maReference.cH2 * nitrogenUnit, ...nitrogenTerms,
    'law.size.diameter_metres': C.boundCarrier_nm * 1e-9, 'law.bound.capacity': C.N_CAP,
  },
  deoxygenation: { ...acidTerms },
  demetallation_vanadium: { 'law.constant': C.freeVanadium * plain, ...metals },
  demetallation_nickel: { 'law.constant': C.freeVanadium * C.nickelFactor * plain, ...metals },
  asphaltene_conversion: {
    'law.constant': C.asphalteneConversion * plain, 'law.reference_kelvin': C.T_M, 'law.activation_joule_per_mole': C.E_A,
    'law.size.diameter_metres': C.D_ASPH * 1e-9,
  },
  saturation: {
    'law.constant': C.SAT.k / 3600, 'law.reference_kelvin': C.SAT.T0, 'law.activation_joule_per_mole': C.SAT.E,
    'law.heat_joule_per_mole_hydrogen': C.SAT.dH, 'law.saturation.power': C.SAT.n, 'law.saturation.heat_joule_per_mole_hydrogen': C.SAT.dH,
    'law.saturation.half_kelvin': C.SAT.Thalf, 'law.saturation.half_fugacity_pascal': C.SAT.pHalf * 1e6,
    'law.saturation.reference_hydrogen_pascal': C.SAT.p0 * 1e6,
    'law.nitrogen_constant': C.SAT.KN * C.SAT_RHO / 0.014007, 'law.saturation.ammonia_weight': C.SAT.KNH3 / C.SAT.KN,
    'law.saturation.aromatics_constant': C.SAT.KHC * C.SAT_RHO / 5 / 0.002016, 'law.saturation.first_step_share': C.SAT.first, 'law.saturation.later_steps_rate': C.SAT.later,
  },
  hydrocracking: { 'law.nitrogen_constant': C.kernelNitrogen * 1e6 },
};

// Two values are the same if they are within 4 ulp: Node's Math and the generator that wrote the first records (Python's
// libm) may differ in the last digit of a log or an exp.
const same = (a, b) => a === b || Math.abs(a - b) <= 4 * Number.EPSILON * Math.max(Math.abs(a), Math.abs(b));
const at = (o, keys) => keys.reduce((x, k) => (x == null ? undefined : x[k]), o);
// The text position of the number at keys: each key found after the one before it (a record's keys are written in order,
// a nested block after the scalar keys it shares a name with).
function locate(text, keys, id) {
  let from = 0;
  for (const k of keys.slice(0, -1)) { const i = text.indexOf(`"${k}":`, from); if (i < 0) throw new Error(`${id}: no ${k}`); from = i + k.length + 3; }
  const re = new RegExp(`"${keys[keys.length - 1]}":\\s*(-?[0-9.eE+-]+)`, 'g');
  re.lastIndex = from;
  const m = re.exec(text);
  if (!m) throw new Error(`${id}: no ${keys.join('.')}`);
  return { start: m.index + m[0].length - m[1].length, end: m.index + m[0].length };
}

const check = process.argv.includes('--check');
let moved = 0;
for (const [id, fields] of Object.entries(want)) {
  const file = path.join(dir, id + '.json');
  let text = fs.readFileSync(file, 'utf8');
  const record = JSON.parse(text);
  if (record.law?.type !== 'catalytic') throw new Error(`${id}: not a catalytic record`);
  const changes = [];
  for (const [field, value] of Object.entries(fields)) {
    const keys = field.split('.'), now = at(record, keys);
    if (typeof now !== 'number') throw new Error(`${id}: ${field} is not a number in the record`);
    if (!same(now, value)) changes.push({ field, keys, now, value });
  }
  if (!changes.length) { console.log(`${id}: ${Object.keys(fields).length} numbers unchanged`); continue; }
  moved++;
  for (const c of changes) console.log(`${id}: ${c.field} ${c.now} in the record, ${c.value} from the fixture`);
  if (check) continue;
  for (const c of changes) { const p = locate(text, c.keys, id); text = text.slice(0, p.start) + number(c.value) + text.slice(p.end); }
  const m = /^(.*)-r(\d+)$/.exec(record.revision);
  const revision = `${m[1]}-r${Number(m[2]) + 1}`;
  text = text.replace(/("revision":\s*")([^"]+)(")/, `$1${revision}$3`);
  const back = JSON.parse(text);
  for (const c of changes) if (at(back, c.keys) !== c.value) throw new Error(`${id}: ${c.field} not written`);
  fs.writeFileSync(file, text);
  console.log(`${id}: ${record.revision} -> ${revision}`);
}
if (check && moved) { console.log(`${moved} record(s) differ from the fixture`); process.exit(1); }
console.log(check ? 'every record holds the fixture\'s numbers' : `${moved} record(s) rewritten`);
