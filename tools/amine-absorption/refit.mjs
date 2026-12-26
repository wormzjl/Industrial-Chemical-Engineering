// Refit of interaction parameters of the amine law on the measured points of measured-loadings.csv.
// Objective: the mean square of ln(measured / law) over the rows marked `yes` of one amine, plus a ridge that
// holds each parameter near the published value (in units of 100 kg/kmol; ln Kc in units of 1).
//
// Use: node refit.mjs <amine> <csv> "--params=AmH,HCO3;Am,Am;lnKc" [--ridge=0.01] [--start=published|zero]
import { readFileSync } from 'node:fs';
import { speciate, molality, BETA, check } from './dm-law.mjs';

const args = process.argv.slice(2);
const amine = args[0];
const path = args[1];
const option = (name, fallback) => (args.find((a) => a.startsWith(`--${name}=`)) ?? `--${name}=${fallback}`).split('=').slice(1).join('=');
const names = option('params', '').split(';').filter(Boolean);
const ridge = Number(option('ridge', '0.01'));

const rows = readFileSync(path, 'utf8').split(/\r?\n/).filter((l) => l && !l.startsWith('source_key')).map((l) => l.split(','))
  .filter((r) => r[1] === amine && r[9] === 'yes')
  .map(([, , basis, conc, celsius, aC, aS, gas, pressure]) => {
    const A = basis === 'molal' ? Number(conc) : molality(amine, Number(conc));
    return { T: Number(celsius) + 273.15, A, C: Number(aC) * A, S: Number(aS) * A, gas, ln: Math.log(Number(pressure)) };
  });

const published = (name) => (name === 'lnKc' ? 0 : BETA[amine][name] ?? 0);
const toOptions = (x) => {
  const options = { beta: {} };
  names.forEach((name, i) => { if (name === 'lnKc') options.lnKc = x[i]; else options.beta[name] = x[i]; });
  return options;
};
const misfit = (x) => {
  const options = toOptions(x);
  let sum = 0;
  for (const r of rows) {
    const state = speciate(amine, r.T, r.A, r.C, r.S, options);
    const law = r.gas === 'CO2' ? state.carbonDioxidePa : state.sulfidePa;
    const d = r.ln - Math.log(law);
    sum += Number.isFinite(d) ? d * d : 100;
  }
  return sum / rows.length;
};
const objective = (x) => misfit(x) + ridge * names.reduce((a, name, i) => a + ((x[i] - published(name)) / (name === 'lnKc' ? 1 : 100)) ** 2, 0);

// Nelder-Mead.
function minimise(f, start, steps) {
  const n = start.length;
  let simplex = [start, ...start.map((_, i) => start.map((v, j) => (i === j ? v + steps[j] : v)))].map((x) => ({ x, f: f(x) }));
  for (let iteration = 0; iteration < 4000; iteration++) {
    simplex.sort((a, b) => a.f - b.f);
    if (Math.abs(simplex[n].f - simplex[0].f) < 1e-10) break;
    const centre = start.map((_, j) => simplex.slice(0, n).reduce((a, v) => a + v.x[j], 0) / n);
    const along = (t) => centre.map((c, j) => c + t * (simplex[n].x[j] - c));
    const reflected = along(-1);
    const fr = f(reflected);
    if (fr < simplex[0].f) {
      const expanded = along(-2);
      const fe = f(expanded);
      simplex[n] = fe < fr ? { x: expanded, f: fe } : { x: reflected, f: fr };
    } else if (fr < simplex[n - 1].f) simplex[n] = { x: reflected, f: fr };
    else {
      const contracted = along(fr < simplex[n].f ? -0.5 : 0.5);
      const fc = f(contracted);
      if (fc < Math.min(fr, simplex[n].f)) simplex[n] = { x: contracted, f: fc };
      else simplex = simplex.map((v, i) => (i === 0 ? v : (() => { const x = v.x.map((c, j) => simplex[0].x[j] + 0.5 * (c - simplex[0].x[j])); return { x, f: f(x) }; })()));
    }
  }
  simplex.sort((a, b) => a.f - b.f);
  return simplex[0].x;
}

const start = names.map((name) => (option('start', 'published') === 'zero' && name !== 'lnKc' ? 0 : published(name)));
const best = minimise(objective, start, names.map((name) => (name === 'lnKc' ? 0.3 : 10)));
console.log(`${amine}: ${rows.length} points, ridge ${ridge}`);
console.log(`root mean square factor: published ${Math.exp(Math.sqrt(misfit(names.map(published)))).toFixed(3)}, refitted ${Math.exp(Math.sqrt(misfit(best))).toFixed(3)}`);
names.forEach((name, i) => console.log(`  ${name.padEnd(12)} ${String(published(name)).padEnd(10)} -> ${best[i].toFixed(4)}`));
console.log(`options: ${JSON.stringify(toOptions(best.map((v) => Number(v.toFixed(4)))))}`);
check(path, { ...toOptions(best), summary: true, only: amine });
