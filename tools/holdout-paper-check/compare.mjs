// Compares the five solid CO2 holdout tables (src/test/resources/science/thermo/solid-co2-holdouts/) with the papers' own
// tables, read from pdftotext -layout copies of the papers (not tracked; see README.md).
// node tools/holdout-paper-check/compare.mjs <text folder>   (from the worktree root)
import fs from 'node:fs';
const D = 'src/test/resources/science/thermo/solid-co2-holdouts/', P = folder(process.argv[2]);
function folder(f) { if (!f) { console.error('usage: node tools/holdout-paper-check/compare.mjs <folder of le2007.txt, zhang2011.txt, shen2012.txt, xiong2015.txt, souza2020.txt>'); process.exit(2); } return f + '/'; }
const tsv = name => { const rows = fs.readFileSync(D + name, 'utf8').split(/\r?\n/).filter(l => l && !l.startsWith('#')).map(l => l.split('\t')); const head = rows.shift(); return rows.map(r => Object.fromEntries(head.map((h, i) => [h, r[i] ?? '']))); };
const text = name => fs.readFileSync(P + name, 'utf8').split(/\r?\n/);
// numeric tokens of a line with their column and their printed decimals
const toks = line => [...line.replace(/\(\([^)]*\)/g, m => ' '.repeat(m.length)).matchAll(/\d+(?:\.\d+)?/g)].map(m => ({ s: m[0], v: +m[0], at: m.index, dec: (m[0].split('.')[1] || '').length }));
const same = (paper, value) => Math.abs(paper.v - value) <= .5 * 10 ** -paper.dec + 1e-12;      // equal at the paper's printed precision
const exact = (paper, value) => Math.abs(paper.v - value) < 1e-12;
function report(label, paperPoints, tsvPoints, match) {
  const used = new Array(paperPoints.length).fill(false), missing = []; let exactAll = 0;
  for (const t of tsvPoints) { const i = paperPoints.findIndex((p, k) => !used[k] && match(p, t, same)); if (i < 0) missing.push(t); else { used[i] = true; if (match(paperPoints[i], t, exact)) exactAll++; } }
  const extra = paperPoints.filter((p, k) => !used[k]);
  console.log(label + ': table ' + tsvPoints.length + ' points, paper ' + paperPoints.length + '; matched ' + (tsvPoints.length - missing.length) + ' (digit for digit ' + exactAll + '); in the table and not in the paper ' + missing.length + '; in the paper and not in the table ' + extra.length);
  for (const m of missing.slice(0, 12)) console.log('   table only: ' + JSON.stringify(m));
  for (const e of extra.slice(0, 12)) console.log('   paper only: ' + JSON.stringify(Object.fromEntries(Object.entries(e).map(([k, v]) => [k, v && v.s !== undefined ? v.s : v]))));
}
// 1. Le and Trebble 2007: pairs (T, P) by column
{ const L = text('le2007.txt'), pts = [];
  L.forEach((line, n) => { const t = toks(line); for (let i = 0; i + 1 < t.length; i++) if (t[i].dec === 1 && t[i].v > 160 && t[i].v < 195 && t[i + 1].dec === 1 && t[i + 1].v > 800 && t[i + 1].v < 3200) {
    const at = t[i].at; let comp;
    if (n < 150) comp = at < 80 ? ['1', .01, ''] : at < 95 ? ['1', .0191, ''] : ['1', .0293, ''];
    else comp = at < 20 ? ['2', .0195, .97053] : at < 60 ? ['2', .0196, .9605] : at < 95 ? ['3', .0194, .9706] : ['3', .0194, .9611];
    pts.push({ T: t[i], P: t[i + 1], set: comp[0], x2: comp[1], x3: comp[2], line: n + 1 }); i++; } });
  const rows = tsv('le-trebble-2007-jced-52-683.tsv').map(r => ({ set: r.set, T: +r.value, P: +r['Pressure, kPa@fluid'], x2: +(r['Mole fraction[CO2]@fluid'] || r['constraint:Mole fraction[CO2]@fluid']), x3: r['Mole fraction[C2H6]@fluid'] || r['Mole fraction[N2]@fluid'] || '' }));
  report('Le and Trebble 2007', pts, rows, (p, t, eq) => eq(p.T, t.T) && eq(p.P, t.P) && p.set === t.set && Math.abs(p.x2 - t.x2) < 1e-9 && String(p.x3) === String(t.x3 === '' ? '' : +t.x3)); }
// 2. Zhang 2011: (CO2 fraction, P, T)
{ const L = text('zhang2011.txt'), pts = []; let x = null;
  L.forEach((line, n) => { if (n < 85 || n > 147) return; const m = line.match(/CO2: (0\.\d+)/); if (m) { x = +m[1]; return; } const t = toks(line.slice(0, 62)); if (x !== null && t.length >= 2 && t[0].v > 200 && t[1].v > 180 && t[1].v < 220 && t[1].dec === 1) pts.push({ x, P: t[0], T: t[1], line: n + 1 }); });
  const rows = tsv('zhang-2011-jced-56-2971.tsv').map(r => ({ x: +r['Mole fraction[CO2]@gas'], P: +r['Pressure, kPa@gas'], T: +r.value }));
  report('Zhang 2011', pts, rows, (p, t, eq) => Math.abs(p.x - t.x) < 1e-9 && eq(p.P, t.P) && eq(p.T, t.T)); }
// 3. Shen 2012: triples (T, p in MPa, x)
{ const L = text('shen2012.txt'), pts = [];
  L.forEach((line, n) => { if (n < 190 || n > 420) return; const t = toks(line); for (let i = 0; i + 2 < t.length; i++) if (t[i].dec === 1 && t[i].v >= 110 && t[i].v <= 171 && t[i + 1].dec === 3 && t[i + 1].v < 4 && t[i + 2].v < .1 && t[i + 2].dec >= 4) { pts.push({ T: t[i], p: t[i + 1], x: t[i + 2], line: n + 1 }); i += 2; } });
  const all = tsv('shen-2012-jced-57-2296.tsv'), key = r => r['Temperature, K@liquid'] + '|' + r['Solvent: Mole fraction[CH4]@liquid'], rows = [];
  for (const [ps, xs] of [['1', '2'], ['3', '4'], ['5', '6']]) for (const r of all.filter(r => r.set === ps)) { const o = all.find(q => q.set === xs && key(q) === key(r)); rows.push({ set: ps, T: +r['Temperature, K@liquid'], solvent: r['Solvent: Mole fraction[CH4]@liquid'], p: +r.value / 1000, x: o ? +o.value : NaN }); }
  report('Shen 2012', pts, rows, (p, t, eq) => eq(p.T, t.T) && eq(p.p, t.p) && eq(p.x, t.x)); }
// 4. Xiong 2015: table 4 (binary), tables 5 and 6 (with nitrogen, with ethane)
{ const L = text('xiong2015.txt'), bin = [], n2 = [], c2 = []; let heads = [], T = null;
  L.forEach((line, n) => {
    if (n >= 199 && n < 257) { const h = [...line.matchAll(/TExp = (\d+\.\d+) K/g)]; if (h.length) { heads = h.map(m => ({ T: +m[1], from: m.index - 20 })); return; }
      const t = toks(line); if (!heads.length || t.length < 3) return;
      heads.forEach((hd, k) => { const g = t.filter(x => x.at >= hd.from && (k + 1 === heads.length || x.at < heads[k + 1].from)); if (g.length >= 3) bin.push({ T: hd.T, p: g[0], x2: g[1], line: n + 1 }); }); }
    const tern = n >= 406 && n < 497 ? n2 : n >= 570 && n < 637 ? c2 : null;
    if (tern) { const t = toks(line); if (t.length < 4) return; if (t[0].at < 15 && /\.15$/.test(t[0].s)) { T = t[0].v; t.shift(); }
      for (const g of [t.filter(x => x.at >= 15 && x.at < 88), t.filter(x => x.at >= 88)]) if (g.length >= 4 && g[0].v > 100) tern.push({ T, p: g[0], x2: g[1], x3: g[2], line: n + 1 }); } });
  const all = tsv('xiong-2015-jced-60-3077.tsv'), pt = (r, third) => ({ T: +r['Temperature, K@gas'], p: +r.value, x2: +r['Mole fraction[CO2]@gas'] * 100, x3: third ? +r[third] * 100 : '' });
  const m3 = (p, t, eq) => p.T === t.T && eq(p.p, t.p) && eq(p.x2, t.x2) && (t.x3 === '' || eq(p.x3, t.x3));
  report('Xiong 2015, methane and carbon dioxide', bin, all.filter(r => r.set === '3').map(r => pt(r)), m3);
  report('Xiong 2015, with nitrogen', n2, all.filter(r => r.set === '1').map(r => pt(r, 'Mole fraction[N2]@gas')), m3);
  report('Xiong 2015, with ethane', c2, all.filter(r => r.set === '2').map(r => pt(r, 'Mole fraction[C2H6]@gas')), m3); }
// 5. Souza 2020: table 5, (T, p in MPa)
{ const L = text('souza2020.txt'), pts = [];
  L.forEach((line, n) => { if (n < 340 || n > 352) return; const t = toks(line.slice(85)); for (let i = 0; i + 1 < t.length; i += 2) if (t[i].v > 200 && t[i].v < 217 && t[i].dec === 2 && t[i + 1].dec === 3) pts.push({ T: t[i], p: t[i + 1], line: n + 1 }); });
  const rows = tsv('souza-2020-fpe-522-112762-svle.tsv').map(r => ({ T: +r['Temperature, K@gas'], p: +r.value / 1000 }));
  report('Souza 2020', pts, rows, (p, t, eq) => eq(p.T, t.T) && eq(p.p, t.p)); }
