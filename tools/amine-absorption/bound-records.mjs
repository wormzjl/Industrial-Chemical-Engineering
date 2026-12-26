// The bound-gas compound candidates of batch 2026-12-25-amine-absorption: one compound per amine and gas (amine + CO2,
// amine + H2S, one mole of each per mole), written as component and properties records for the kernel probe.
//
// Usage (repository root): node tools/amine-absorption/bound-records.mjs [candidate ...]   (default: the "default" list of bound-candidates.json, the tracked records;
// D to G, the steps between C and H, are written only when named)
// Reads bound-candidates.json, records/amines/ and the two gases' main records; writes records/bound-<candidate>/.
// Deterministic; no dependency beyond Node.
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const MAIN = join(HERE, '..', '..', 'src', 'main', 'resources', 'data', 'icheme', 'materials');
const read = (p) => JSON.parse(readFileSync(p, 'utf8'));
const spec = read(join(HERE, 'bound-candidates.json'));
const names = process.argv.slice(2).length ? process.argv.slice(2) : spec.default;

for (const name of names) {
  const candidate = spec.candidates[name];
  if (!candidate && spec.libraries[name]) continue; // a pair library without compounds of its own
  if (!candidate) throw new Error('unknown candidate ' + name);
  const dir = join(HERE, 'records', 'bound-' + name);
  mkdirSync(join(dir, 'components'), { recursive: true });
  mkdirSync(join(dir, 'properties'), { recursive: true });
  for (const [amineId, amine] of Object.entries(spec.amines)) for (const [gasId, gas] of Object.entries(spec.gases)) {
    // A candidate's settings, then the amine's own, then the pair's own.
    const own = { ...candidate, ...(candidate.by_amine?.[amineId] ?? {}), ...(candidate.by_pair?.[amineId + gas.suffix] ?? {}) };
    const a = read(join(HERE, 'records', 'amines', 'properties', amine.file)), g = read(join(MAIN, 'properties', gas.file));
    const id = amineId + gas.suffix, file = amine.file.replace('chemsep_', '').replace('.json', '') + gas.file_suffix;
    const mass = a.molecular_weight_kg_per_mol + g.molecular_weight_kg_per_mol; // the records' own sum: binding makes no mass
    // The molar volume at 25 C: the amine's (ChemSep eq. 105) plus the volume the gas adds in solution, plus the candidate's own correction.
    const volume = (amine.molar_volume_25c_ml_per_mol + amine.added_ml_per_mol[gasId] + (own.volume_correction_ml_per_mol ?? 0)) * 1e-6;
    const counts = a.group_counts['modified-unifac-dortmund'].counts;
    const property = {
      schema_version: 1, id: 'icheme:bound_' + file, component: id, revision: 'bound-gas-' + name.toLowerCase() + '-r1',
      source: `Batch 2026-12-25-amine-absorption, bound-gas candidate ${name}: one mole of ${amineId} with one mole of ${gasId}, standing for the ion pair in water. `
        + `Not a measured substance: Tc ${own.tc_factor} x and Pc ${own.pc_factor ?? 1} x the amine's, acentric factor ${own.omega ?? 'the amine\'s + ' + own.omega_add}; ideal-gas Cp ${own.gas_cp_share === 0 ? 'the amine\'s alone' : 'the sum of the two gases\''}`
        + `${own.cp_add_j_per_mol_k ? ' + ' + own.cp_add_j_per_mol_k + ' J/mol/K' : ''}; volume at 25 C the amine's + ${amine.added_ml_per_mol[gasId]} mL/mol`
        + `${gas.estimated_volume ? ' (an estimate, no data)' : ' (Weiland 1998, measured densities)'}${own.volume_correction_ml_per_mol ? ' + ' + own.volume_correction_ml_per_mol + ' mL/mol' : ''}; viscosity the amine's.`,
      molecular_weight_kg_per_mol: mass,
      normal_boiling_point_kelvin: a.normal_boiling_point_kelvin * own.tc_factor,
      standard_liquid_density_kg_per_m3: mass / volume,
      standard_temperature_kelvin: 298.15,
      standard_pressure_pascal: 101325,
      temperature_min_kelvin: a.temperature_min_kelvin,
      temperature_max_kelvin: a.temperature_max_kelvin,
      fluid_domain: { ...a.fluid_domain, evidence: 'The amine record\'s range.' },
      estimated_heavy_residue: false,
      ideal_gas_cp: { type: 'shifted_polynomial_5', reference_kelvin: 298.15,
        coefficients: a.ideal_gas_cp.coefficients.map((c, k) => c + (own.gas_cp_share ?? 1) * g.ideal_gas_cp.coefficients[k] + (k === 0 ? own.cp_add_j_per_mol_k ?? 0 : 0)) },
      ...(own.enthalpy_offset_j_per_mol ? { enthalpy_offset_j_per_mol: own.enthalpy_offset_j_per_mol } : {}),
      models: { pr78: {
        critical_temperature_kelvin: a.models.pr78.critical_temperature_kelvin * own.tc_factor,
        critical_pressure_pascal: a.models.pr78.critical_pressure_pascal * (own.pc_factor ?? 1),
        acentric_factor: own.omega ?? a.models.pr78.acentric_factor + own.omega_add } },
      viscosity: a.viscosity,
    };
    if (own.groups) {
      const total = { ...counts };
      for (const [group, n] of Object.entries(own.groups.add ?? {})) total[group] = (total[group] ?? 0) + n;
      property.group_counts = { 'modified-unifac-dortmund': { counts: total, estimated: true,
        source: `The counts of ${amineId}${own.groups.add ? ' with ' + JSON.stringify(own.groups.add).replaceAll('"', '') + ' added' : ''}: the ion pair read as the amine's own groups.`,
        revision: 'bound-gas-' + name.toLowerCase() + '-r1' } };
      property.homomorph = { ...a.homomorph };
    }
    writeFileSync(join(dir, 'properties', 'bound_' + file + '.json'), JSON.stringify(property, null, 1) + '\n');
    writeFileSync(join(dir, 'components', file + '.json'), JSON.stringify({ schema_version: 1, id, kind: 'chemical',
      translation_key: 'material.icheme.' + file, fallback: id, properties: property.id,
      appearance: { color: '#E8E0C0', transparency: 0.8, estimated: true } }, null, 1) + '\n');
  }
  console.log('bound-' + name + ' written');
}

/** The bundled hydrocarbons (crude cuts and compounds of C and H), by id: the pairs that keep a bound compound out of an oil. */
const datasets = new Map(readdirSync(join(MAIN, 'properties')).map((f) => read(join(MAIN, 'properties', f))).map((r) => [r.id, r]));
const hydrocarbons = readdirSync(join(MAIN, 'components')).map((f) => read(join(MAIN, 'components', f))).filter((c) => {
  const atoms = datasets.get(c.properties)?.thermochemistry?.elements ?? {};
  return c.kind === 'petroleum_fraction' || Object.keys(atoms).sort().join() === 'C,H';
}).map((c) => c.id).sort();
// The pair libraries (records/pairs/<name>.json): constant k_ij of water with each amine and each bound compound, and of an
// amine with its own bound compounds where the entry gives one. An override from the command line: LIB_<key>=<number>.
for (const [name, l] of Object.entries(spec.libraries ?? {})) {
  if (!names.includes(name)) continue;
  const value = (key, amine) => process.env['LIB_' + key] !== undefined ? Number(process.env['LIB_' + key]) : l.by_amine?.[amine]?.[key] ?? l[key];
  const pairs = [];
  const add = (first, second, kij) => { if (kij !== undefined) pairs.push({ first, second, kij }); };
  for (const amine of Object.keys(spec.amines)) {
    add(...Object.values(spec.gases).map((gas) => amine + gas.suffix), value('bound_bound', amine));
    add('Water', amine, value('water_amine', amine));
    for (const gas of Object.values(spec.gases)) {
      add('Water', amine + gas.suffix, value('water_bound', amine));
      add(amine, amine + gas.suffix, value('amine_bound', amine));
      if (value('hydrocarbon_bound', amine) !== undefined) for (const h of hydrocarbons) add(h, amine + gas.suffix, value('hydrocarbon_bound', amine));
    }
  }
  // Between two amines' compounds (a blend, or solvents that met): one value, instead of an activity fit per pair.
  if (l.between_amines !== undefined) {
    const kin = Object.keys(spec.amines).map((amine) => [amine, ...Object.values(spec.gases).map((gas) => amine + gas.suffix)]);
    kin.forEach((one, i) => kin.slice(i + 1).forEach((other) => one.forEach((x) => other.forEach((y) => add(x, y, l.between_amines)))));
  }
  mkdirSync(join(HERE, 'records', 'pairs'), { recursive: true });
  writeFileSync(join(HERE, 'records', 'pairs', name + '.json'), JSON.stringify({ schema_version: 1, id: 'icheme:amine_water_pr78', model: 'pr78',
    revision: 'amine-water-' + name.toLowerCase() + '-r1', source: 'Batch 2026-12-25-amine-absorption, kernel measurement: constant k_ij chosen by scan, not fitted to vapour-liquid data.', pairs }, null, 1) + '\n');
}
// The amines with their volume anchor moved so that the unloaded main solution has its measured density at 25 C, and with a constant
// on the ideal-gas Cp where the solution's measured heat capacity asks for one (records/amines-anchored/).
for (const [amineId, shift] of Object.entries(spec.amine_volume_correction_ml_per_mol ?? {})) {
  const amine = spec.amines[amineId], dir = join(HERE, 'records', 'amines-anchored');
  mkdirSync(join(dir, 'components'), { recursive: true });
  mkdirSync(join(dir, 'properties'), { recursive: true });
  const a = read(join(HERE, 'records', 'amines', 'properties', amine.file));
  a.revision += '-anchored';
  a.standard_liquid_density_kg_per_m3 = a.molecular_weight_kg_per_mol / (a.molecular_weight_kg_per_mol / a.standard_liquid_density_kg_per_m3 + shift * 1e-6);
  const cpAdd = spec.amine_cp_add_j_per_mol_k?.[amineId] ?? 0;
  if (cpAdd) a.ideal_gas_cp.coefficients[0] += cpAdd;
  writeFileSync(join(dir, 'properties', amine.file), JSON.stringify(a, null, 1) + '\n');
  const component = amine.file.replace('chemsep_', '');
  writeFileSync(join(dir, 'components', component), readFileSync(join(HERE, 'records', 'amines', 'components', component)));
}
