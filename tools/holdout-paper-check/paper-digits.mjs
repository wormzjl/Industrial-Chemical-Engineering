// Writes the Zhang 2011 and Shen 2012 holdout tables with the digits their papers' tables print, into <out folder>, and
// lists every changed value. The papers' text comes from pdftotext -layout copies (not tracked; see README.md).
// node tools/holdout-paper-check/paper-digits.mjs <text folder> <out folder>   (from the worktree root)
import fs from 'node:fs';
const D = 'src/test/resources/science/thermo/solid-co2-holdouts/', P = folder(process.argv[2]), OUT = folder(process.argv[3]);
function folder(f) { if (!f) { console.error('usage: node tools/holdout-paper-check/paper-digits.mjs <text folder> <out folder>'); process.exit(2); } return f + '/'; }
fs.mkdirSync(OUT, { recursive: true });
const toks = line => [...line.replace(/\(\([^)]*\)/g, m => ' '.repeat(m.length)).matchAll(/\d+(?:\.\d+)?/g)].map(m => ({ s: m[0], v: +m[0], at: m.index, dec: (m[0].split('.')[1] || '').length }));
const same = (paper, value) => Math.abs(paper.v - value) <= .5 * 10 ** -paper.dec + 1e-12;
function rewrite(name, change) {
  const raw = fs.readFileSync(D + name, 'utf8'), eol = raw.includes('\r\n') ? '\r\n' : '\n', lines = raw.split(eol); let head = null, n = 0;
  const out = lines.map(l => { if (!l || l.startsWith('#')) return l; const c = l.split('\t'); if (!head) { head = c; return l; } const before = c.join('\t'); change(c, head); const after = c.join('\t'); if (after !== before) { n++; console.log('  ' + name.split('-')[0] + ': ' + before.split('\t').filter((v, i) => v !== c[i]).join(',') + ' -> ' + c.filter((v, i) => v !== before.split('\t')[i]).join(',') + '   (row ' + c[0] + ' ' + c.slice(7).filter(Boolean).join(' ') + ')'); } return after; });
  fs.writeFileSync(OUT + name, out.join(eol)); console.log(name + ': ' + n + ' values changed');
}
// Zhang 2011, table 1: P and T per CO2 fraction
{ const pts = []; let x = null;
  fs.readFileSync(P + 'zhang2011.txt', 'utf8').split(/\r?\n/).forEach((line, n) => { if (n < 85 || n > 147) return; const m = line.match(/CO2: (0\.\d+)/); if (m) { x = +m[1]; return; } const t = toks(line.slice(0, 62)); if (x !== null && t.length >= 2 && t[0].v > 200 && t[1].v > 180 && t[1].v < 220 && t[1].dec === 1) pts.push({ x, P: t[0], T: t[1] }); });
  rewrite('zhang-2011-jced-56-2971.tsv', (c, h) => { const iP = h.indexOf('Pressure, kPa@gas'), ix = h.indexOf('Mole fraction[CO2]@gas'), p = pts.find(p => Math.abs(p.x - +c[ix]) < 1e-9 && same(p.P, +c[iP]) && same(p.T, +c[5])); if (!p) throw new Error('zhang row ' + c.join(' ')); c[iP] = p.P.s; }); }
// Shen 2012, tables 1 to 3: T, p in MPa, x
{ const pts = [];
  fs.readFileSync(P + 'shen2012.txt', 'utf8').split(/\r?\n/).forEach((line, n) => { if (n < 190 || n > 420) return; const t = toks(line); for (let i = 0; i + 2 < t.length; i++) if (t[i].dec === 1 && t[i].v >= 110 && t[i].v <= 171 && t[i + 1].dec === 3 && t[i + 1].v < 4 && t[i + 2].v < .1 && t[i + 2].dec >= 4) { pts.push({ T: t[i], p: t[i + 1], x: t[i + 2] }); i += 2; } });
  const all = fs.readFileSync(D + 'shen-2012-jced-57-2296.tsv', 'utf8').split(/\r?\n/).filter(l => l && !l.startsWith('#')).map(l => l.split('\t')).slice(1);
  const pressure = (set, T, solvent) => all.find(r => r[0] === String(+set - 1) && r[7] === T && (r[8] || '') === (solvent || ''));
  rewrite('shen-2012-jced-57-2296.tsv', (c) => { if (!['2', '4', '6'].includes(c[0])) { const p = pts.find(p => same(p.T, +c[7]) && Math.abs(p.p.v * 1000 - +c[5]) < 1e-6); if (!p) throw new Error('shen pressure row ' + c.join(' ')); return; }
    const pr = pressure(c[0], c[7], c[8]), p = pts.find(p => same(p.T, +c[7]) && Math.abs(p.p.v * 1000 - +pr[5]) < 1e-6 && same(p.x, +c[5])); if (!p) throw new Error('shen row ' + c.join(' ')); c[5] = p.x.s; }); }
