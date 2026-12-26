// Writes weiland-rows.json from the tables of documentation/2026-12-25-amine-absorption/WEILAND_PROPERTIES_DATA.md
// (sections 4 and 6), without the rows section 5 flags as misprints. Usage (repository root): node tools/amine-absorption/weiland-rows.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const HERE = dirname(fileURLToPath(import.meta.url));
const text = readFileSync(join(HERE, '..', '..', 'documentation', '2026-12-25-amine-absorption', 'WEILAND_PROPERTIES_DATA.md'), 'utf8');
const section = (n) => text.split(/^## /m).find((s) => s.startsWith(n + '. ')).split('\n');
const rows = { density_g_per_ml: [], viscosity_mpas: [], heat_capacity_j_per_g_k: [] }, skipped = [];
const cells = (line) => line.split('|').slice(1, -1).map((c) => c.trim());
const put = (kind, amine, percent, loading, cell) => {
  if (cell === '-' || cell === '') return;
  if (cell.includes('suspect')) { skipped.push(`${kind} ${amine} ${percent}% ${loading}: ${cell}`); return; }
  rows[kind].push([amine, percent, loading, Number(cell)]);
};
for (const n of [4, 6]) {
  let amine = null, columns = null;
  for (const line of section(n)) {
    const title = line.match(/^### Table \d, (MDEA|DEA|MEA)/) ?? line.match(/^60 mass % (MDEA)/);
    if (title) { amine = title[1]; columns = null; continue; }
    if (!line.startsWith('|') || line.startsWith('|---')) continue;
    const c = cells(line);
    if (c[0] === 'loading') {
      let last = 60; // the 60 mass % MDEA table names no strength in its heads
      columns = c.slice(1).map((h) => { const p = h.match(/(\d+)%/); if (p) last = Number(p[1]); return [last, n === 6 ? 'heat_capacity_j_per_g_k' : h.includes('rho') ? 'density_g_per_ml' : 'viscosity_mpas']; });
    } else c.slice(1).forEach((v, k) => put(columns[k][1], amine, columns[k][0], Number(c[0]), v));
  }
}
writeFileSync(join(HERE, 'weiland-rows.json'), '{\n' + Object.entries({ ...rows, skipped }).map(([k, v]) => ` "${k}": [\n` + v.map((r) => '  ' + JSON.stringify(r)).join(',\n') + '\n ]').join(',\n') + '\n}\n');
console.log(Object.entries(rows).map(([k, v]) => k + ' ' + v.length).join(', '), '; skipped:', skipped.join('; '));
