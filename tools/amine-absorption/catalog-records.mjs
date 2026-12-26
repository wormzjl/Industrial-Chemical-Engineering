// The bundled material records of the amines and their bound-gas compounds (batch 2026-12-25-amine-absorption, K1), from the
// measured forms in records/ (bound-records.mjs): the three amines with their anchors, the six bound compounds of form H with
// their enthalpy offsets, and the pair library.
//
// Usage (repository root, after bound-records.mjs): node tools/amine-absorption/catalog-records.mjs
// Writes components/, properties/ and interactions/amine_water_pr78.json under src/main/resources/data/icheme/materials/ and adds
// the files to materials-index.json. The package, the method and the lang file are edited by hand. Needs tmp/dwsim-data
// (tools/compound-import/Extract-DwsimData.ps1) for the amines' critical volumes.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { readChemSep } from '../compound-import/chemsep.mjs';

const HERE = dirname(fileURLToPath(import.meta.url)), ROOT = join(HERE, '..', '..');
const MAIN = join(ROOT, 'src/main/resources/data/icheme/materials');
const read = (p) => JSON.parse(readFileSync(p, 'utf8'));
const write = (p, o) => { mkdirSync(dirname(p), { recursive: true }); writeFileSync(p, JSON.stringify(o, null, 2) + '\n'); };
const spec = read(join(HERE, 'bound-candidates.json')), chemsep = readChemSep(join(ROOT, 'tmp/dwsim-data'));
const CREDIT = 'ChemSep v8.3 pure component data (Copyright (c) Harry Kooijman and Ross Taylor; Artistic License 2.0), as embedded in DWSIM 10.2.5 (DWSIM.Thermodynamics.dll resource ';
const BATCH = 'batch 2026-12-25-amine-absorption, BOUND_GAS_COMPOUNDS_REVIEW.md';
const products = { C: ['chemsep_carbon_dioxide', 1], H: ['water', 0.5], S: ['chemsep_sulfur_dioxide', 1] };
const formation = (name) => read(join(MAIN, name === 'water' ? 'water/water.json' : `properties/${name}.json`)).thermochemistry.formation_enthalpy_j_per_mol;
/** Hess's law, as tools/heating-values. */
const heating = (t) => Object.entries(t.elements).reduce((sum, [e, n]) => sum - (products[e] ? n * products[e][1] * formation(products[e][0]) : 0), t.formation_enthalpy_j_per_mol);
const combustion = (t, note) => ({ lower_heating_value_j_per_mol: heating(t), estimated: t.estimated,
  source: `Hess's law on this record's thermochemistry (${t.revision}): the formula burnt to CO2, H2O (gas), SO2 and N2 on the ideal-gas heats of formation at 298.15 K of the bundled product records.`
    + `${note} Computed by tools/amine-absorption/catalog-records.mjs as tools/heating-values does. Read by a fired heater's burners.`, revision: 'hess-lhv-r1' });
const files = [];

const cas = { Monoethanolamine: '141-43-5', Diethanolamine: '111-42-2', Methyldiethanolamine: '105-59-9' };
const hazard = { Monoethanolamine: { channel: 'toxic', reference_ppm: 30, estimated: false,
  source: 'NIOSH Pocket Guide to Chemical Hazards, Ethanolamine (npgd0256, https://www.cdc.gov/niosh/npg/npgd0256.html, read 2026-12-25): IDLH 30 ppm. CDC material, in the public domain.', revision: 'npg-idlh-r1' } };
for (const [id, amine] of Object.entries(spec.amines)) {
  const name = amine.file.replace('chemsep_', ''), record = read(join(HERE, 'records/amines-anchored/properties', amine.file));
  const c = chemsep.filter((x) => x.cas === cas[id]);
  if (c.length !== 1 || !(c[0].vc > 0)) throw new Error(id + ': critical volume');
  const cp = spec.amine_cp_add_j_per_mol_k?.[id];
  record.source += ` Anchored to its aqueous solution at 25 C (Weiland, Dingman and Cronin 1998; ${BATCH}): the standard density's molar volume moved by ${spec.amine_volume_correction_ml_per_mol[id]} mL/mol`
    + `${cp ? `, and ${cp} J/(mol K) added to the ideal-gas Cp, because the corrected acentric factor leaves the liquid's heat capacity that much low` : ''}.`;
  const out = {};
  for (const [key, value] of Object.entries(record)) {
    if (key === 'viscosity') {
      Object.assign(out, { thermochemistry: record.thermochemistry });
      if (record.flammability) out.flammability = record.flammability;
      if (hazard[id]) out.hazard = hazard[id];
      out.combustion = combustion(record.thermochemistry, '');
      out.critical_volume = { volume_m3_per_mol: c[0].vc / 1000, estimated: false,
        source: `Critical volume ${c[0].vc} m3/kmol of ${CREDIT}${c[0].file}), compound "${c[0].name}" (ChemSep index ${c[0].index}, CAS ${c[0].cas}). Read by the dense-fluid residual viscosity.`, revision: 'chemsep-8.3-vc-r1' };
    }
    if (!(key in out)) out[key] = value;
  }
  write(join(MAIN, 'properties', amine.file), out);
  write(join(MAIN, 'components', name), read(join(HERE, 'records/amines-anchored/components', name)));
  files.push(`components/${name}`, `properties/${amine.file}`);
  for (const [gasId, gas] of Object.entries(spec.gases)) {
    const base = name.replace('.json', '') + gas.file_suffix + '.json', bound = read(join(HERE, 'records/bound-H/properties', 'bound_' + base));
    const g = read(join(MAIN, 'properties', gas.file)), elements = { ...record.thermochemistry.elements };
    for (const [e, n] of Object.entries(g.thermochemistry.elements)) elements[e] = (elements[e] ?? 0) + n;
    const heat = spec.heat_of_absorption_j_per_mol[id][gasId];
    bound.revision = 'bound-gas-r1';
    bound.source = `One mole of ${id} with one mole of ${gasId}, standing for the ion pair in water (${BATCH}, form H). Not a measured substance: Tc, acentric factor and volume set so that it stays in the aqueous liquid`
      + ` and the solution keeps Weiland's measured densities and heat capacities. Its enthalpy offset puts it ${-heat / 1000} kJ/mol below its amine in solution and its gas at 80 C and a loading of 0.3, the heat of absorption.`;
    const t = { formation_enthalpy_j_per_mol: record.thermochemistry.formation_enthalpy_j_per_mol + g.thermochemistry.formation_enthalpy_j_per_mol, elements, estimated: true,
      source: `The sum of ${id}'s and ${gasId}'s formula and ideal-gas heat of formation: the heat that binds them is in the enthalpy offset, so a flame gives what the two give apart.`, revision: 'bound-gas-hf-r1' };
    const whole = {};
    for (const [key, value] of Object.entries(bound)) {
      if (key === 'viscosity') Object.assign(whole, { thermochemistry: t, combustion: { ...combustion(t, ''), revision: 'bound-gas-lhv-r1' },
        critical_volume: { volume_m3_per_mol: c[0].vc / 1000 + g.critical_volume.volume_m3_per_mol, estimated: true,
          source: `The sum of ${id}'s and ${gasId}'s. Read by the dense-fluid residual viscosity.`, revision: 'bound-gas-vc-r1' } });
      whole[key] = value;
    }
    if (whole.group_counts) whole.group_counts['modified-unifac-dortmund'].revision = 'bound-gas-r1';
    write(join(MAIN, 'properties', 'bound_' + base), whole);
    write(join(MAIN, 'components', base), read(join(HERE, 'records/bound-H/components', base)));
    files.push(`components/${base}`, `properties/bound_${base}`);
  }
}
const pairs = read(join(HERE, 'records/pairs/H.json'));
pairs.revision = 'amine-water-r1';
pairs.source = `Constant k_ij of water with each amine and each bound compound, and of the bound compounds with hydrocarbons, chosen by scan for one aqueous liquid, Weiland's heat capacities and no bound compound in an oil (${BATCH}). Not fitted to vapour-liquid data.`;
write(join(MAIN, 'interactions/amine_water_pr78.json'), pairs);
files.push('interactions/amine_water_pr78.json');
const indexFile = join(ROOT, 'src/main/resources/materials-index.json'), index = read(indexFile);
for (const f of files) if (!index.includes('data/icheme/materials/' + f)) index.push('data/icheme/materials/' + f);
writeFileSync(indexFile, JSON.stringify(index, null, 2) + '\n');
console.log(files.length + ' records');
