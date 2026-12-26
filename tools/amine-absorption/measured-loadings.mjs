// Turns the measured points of documentation/2026-12-25-amine-absorption/MEASURED_LOADINGS_DATA.md into the CSV that
// `dm-law.mjs check` reads: source_key,amine,basis,concentration,T_C,loading_CO2,loading_H2S,gas,pressure_Pa,use
//
// - A molarity (kmol/m3 of the unloaded solution) becomes a molality with the density of Weiland 1998 (equations 1
//   to 3, Table 6) at 25 C; the sources give no reference temperature.
// - A mixed-gas row gives one line per gas. A row with a residual CO2 loading carries it into the model.
// - `use` is `weak` for rows the data document's cautions take out of a fit: Mshewa's computed pressures, the
//   three total-pressure rows of Sadegh, pressures at a method's detection limit.
//
// Use: node measured-loadings.mjs <data document> > measured-loadings.csv
import { readFileSync } from 'node:fs';

const UNIT = { Pa: 1, kPa: 1e3, bar: 1e5, psia: 6894.757 };
const DENSITY = {
  MEA: { a: -5.35162e-7, b: -4.51417e-4, c: 1.19451, M: 61.09, star: -1.8218 },
  DEA: { a: -6.9129e-7, b: -2.0663e-4, c: 1.21708, M: 105.14, star: -2.9657 },
  MDEA: { a: -4.86099e-7, b: -4.24935e-4, c: 1.20528, M: 119.17, star: -6.65 },
};
const WATER_MOLAR_MASS = 18.015;
const WATER_VOLUME_25 = 18.0683; // mL/mol

// Molality of an unloaded solution of the given molarity at 25 C.
function molalityOf(amine, molarity) {
  const p = DENSITY[amine];
  const T = 298.15;
  const amineVolume = p.M / (p.a * T * T + p.b * T + p.c);
  const molarityAt = (molal) => {
    const nA = molal;
    const nW = 1000 / WATER_MOLAR_MASS;
    const xA = nA / (nA + nW);
    const xW = 1 - xA;
    const volume = xA * amineVolume + xW * WATER_VOLUME_25 + xA * xW * p.star; // mL per mol of mixture
    return (xA / volume) * 1000;
  };
  let low = 0;
  let high = 60;
  for (let i = 0; i < 80; i++) {
    const mid = 0.5 * (low + high);
    if (molarityAt(mid) < molarity) low = mid;
    else high = mid;
  }
  return 0.5 * (low + high);
}

function concentration(amine, basis, value) {
  if (basis === 'molal') return ['molal', String(value)];
  if (basis === 'wt%') return ['wt', (Number(value) / 100).toPrecision(4)];
  if (basis === 'kmol/m3') return ['molal', molalityOf(amine, Number(value)).toPrecision(5)];
  throw new Error(`basis ${basis}`);
}

const WEAK_SOURCE = /^(MSHEWA95|SADEGH13\/T7)/;
const text = readFileSync(process.argv[2], 'utf8');
const out = ['source_key,amine,basis,concentration,T_C,loading_CO2,loading_H2S,gas,pressure_Pa,use'];
let section = '';
let header = null;
for (const raw of text.split(/\r?\n/)) {
  const line = raw.trim();
  if (line.startsWith('## ')) { section = line; header = null; continue; }
  if (line.startsWith('```')) { if (!line.startsWith('```csv')) header = null; continue; }
  if (line.startsWith('source_key,')) { header = line.split(','); continue; }
  if (!header || !line || !line.includes(',') || /^7b|Heats/.test(section.slice(3))) continue;
  const row = Object.fromEntries(header.map((name, i) => [name, line.split(',')[i]]));
  if (!DENSITY[row.amine]) continue;
  const [basis, conc] = concentration(row.amine, row.basis, row.concentration);
  const head = `${row.source_key},${row.amine},${basis},${conc},${row.T_C}`;
  const scale = UNIT[row.pressure_unit];
  const weakSource = WEAK_SOURCE.test(row.source_key) || row.partial_or_total !== 'partial';
  if (row.loading_H2S !== undefined) {
    // Mixed gas: one line per gas. A CO2 pressure of one significant digit (at most 0.05 kPa) is weak.
    const pS = Number(row.p_H2S) * scale;
    const pC = Number(row.p_CO2) * scale;
    out.push(`${head},${row.loading_CO2},${row.loading_H2S},H2S,${pS.toPrecision(5)},${weakSource ? 'weak' : 'yes'}`);
    out.push(`${head},${row.loading_CO2},${row.loading_H2S},CO2,${pC.toPrecision(5)},${weakSource || pC <= 50 ? 'weak' : 'yes'}`);
    continue;
  }
  const pressure = Number(row.pressure_value) * scale;
  const sulfide = /H2S/.test(section);
  const residual = row.residual_CO2_loading ?? '0';
  // Bullin and Rogers: H2S below 0.001 psia and CO2 below 0.0001 psia stand at the method's precision.
  const atLimit = row.pressure_unit === 'psia' && pressure < (sulfide ? 0.001 : 0.0001) * UNIT.psia;
  const use = weakSource || atLimit ? 'weak' : 'yes';
  out.push(sulfide
    ? `${head},${residual},${row.loading_mol_per_mol},H2S,${pressure.toPrecision(5)},${use}`
    : `${head},${row.loading_mol_per_mol},0,CO2,${pressure.toPrecision(5)},${use}`);
}
console.log(out.join('\n'));
