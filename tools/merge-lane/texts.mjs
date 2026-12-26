// The language files by their keys, for affected.mjs (README.md of this folder, "Language files, by key").
// A test that reads a language file runs for a changed key when code it ran names that key, not for the file's sake.
// How code names a key, given the strings its methods hold:
//   whole   a string is the key, or joins with another one into it ("gui.icheme.fluid." + "group.sequencer");
//   part    a string stands for few keys and this is one of them: a prefix "gui.icheme.vessel.kind." before an enum's
//           name, a suffix "group.sequencer" behind a screen's prefix, a pattern "gui.icheme.\u0001.hint".
// A bare word ("oil") names no key alone, only joined with what stands before it.
// "Few" is FEW keys, or one family whatever its size: the string is all of the key but its last word, four words or
// more ("gui.icheme.vessel.role." before each role's name).
// A key that no code of the mod names that closely (its name comes from data) is named by the strings that come closest
// to it.
export const LANGUAGE = /^src\/main\/resources\/assets\/icheme\/lang\/\w+\.json$/;
const FEW = 60;
const HOLE = '\u0001';

const parse = text => { try { return JSON.parse(text || '{}'); } catch { return null; } };
// The keys whose line differs between two texts of a language file, or null where one does not parse.
export function changedKeys(before, after) {
  const a = parse(before), b = parse(after);
  if (!a || !b) return null;
  return [...new Set([...Object.keys(a), ...Object.keys(b)])].filter(k => a[k] !== b[k]);
}

const KEYISH = /^[A-Za-z0-9_.\-/\u0001]+$/;
const pattern = s => new RegExp('^' + s.split(HOLE).map(x => x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('.+') + '$');

// namer(strings, keys): strings, a Map of each string to whether the mod's own code (not a test) holds it; keys, every
// key of the file before and after. Gives, for one key, the evidence: [{all: [string...], how}], each a set of strings that
// name the key when a test ran code holding all of them.
export function namer(strings, keys) {
  const list = [...strings.keys()].filter(s => s.length > 2 && KEYISH.test(s) && /[A-Za-z]/.test(s));
  const longest = s => s.split(HOLE).reduce((a, b) => b.length > a.length ? b : a, '');
  const plain = new Set(list.filter(s => !s.includes(HOLE))), holes = list.filter(s => s.includes(HOLE)).map(s => [s, pattern(s), /^\w+\./.test(s) ? pattern(HOLE + '.' + s) : null, longest(s)]);
  const counts = new Map();
  const count = (id, test) => { if (!counts.has(id)) { let n = 0; for (const k of keys) if (test(k)) n++; counts.set(id, n); } return counts.get(id); };
  const evidence = (key, nearest) => {
    const found = [], close = [];
    if (strings.has(key)) found.push({ all: [key], how: `"${key}"` });
    // Two strings that join at a dot into the key, or into the end of it that few keys share: the dot on either side,
    // between them, or before a pattern's hole ("purifier.*" + "purity").
    for (let from = 0; from >= 0; from = key.indexOf('.', from) + 1 || -1) {
      const end = key.slice(from);
      if (from && (!end.includes('.') || count('s.' + end, k => k.endsWith('.' + end)) > FEW)) continue;
      for (let i = end.indexOf('.'); i > 0; i = end.indexOf('.', i + 1)) {
        const a = end.slice(0, i), b = end.slice(i + 1);
        for (const all of [[a + '.', b], [a, '.' + b], [a, b], [a + '.' + HOLE, b]]) if (all.every(s => strings.has(s))) found.push({ all, how: `"${all[0].replace(HOLE, '*')}" + "${b}"` });
      }
    }
    const family = key.slice(0, key.lastIndexOf('.') + 1);
    const part = (s, n) => close.push({ s, n, few: n <= FEW || family.split('.').length > 4 && (s === family || s + '.' === family || s === family + HOLE) });
    // The key's parts between dots, with and without the dot on either side, looked up among the strings: those it
    // starts with, those it ends with, and those within it behind a prefix that a screen puts before every key it asks
    // for ("metric." + the metric's name).
    const dots = [-1]; for (let i = key.indexOf('.'); i > 0; i = key.indexOf('.', i + 1)) dots.push(i); dots.push(key.length);
    for (let i = 0; i < dots.length - 1; i++) for (let j = i + 1; j < dots.length; j++) {
      const s = key.slice(dots[i] + 1, dots[j]), first = i === 0, last = j === dots.length - 1;
      if (first && last) continue;
      if (first) { if (plain.has(s + '.')) part(s + '.', count('p' + s, k => k.startsWith(s + '.'))); if (s.includes('.') && plain.has(s)) part(s, count('p' + s, k => k.startsWith(s + '.'))); }
      else if (last) { for (const x of [s, '.' + s]) if (x.includes('.') && plain.has(x)) part(x, count('s' + s, k => k.endsWith('.' + s))); }
      else if (plain.has(s + '.')) part(s + '.', count('m' + s, k => k.includes('.' + s + '.')));
    }
    for (const [s, re, within, piece] of holes) if (key.includes(piece)) { if (re.test(key)) part(s, count('h' + s, k => re.test(k))); else if (within?.test(key)) part(s, count('w' + s, k => within.test(k))); }
    // nearest: no code of the mod names the key as one of few (a name from data), so the mod's closest strings stand for it.
    const mine = close.filter(c => strings.get(c.s));
    const limit = nearest && mine.length ? Math.max(FEW, Math.min(...mine.map(c => c.n))) : FEW;
    for (const c of close) if (c.few || c.n <= limit) found.push({ all: [c.s], how: `"${c.s.replaceAll(HOLE, '*')}", ${c.n} keys` });
    return found;
  };
  // A line's last part is often added to a key that is passed on (key + ".hint"): the key without it names it too.
  return key => {
    const found = evidence(key, false), cut = key.lastIndexOf('.'), tail = key.slice(cut);
    const ends = [tail, HOLE + tail].filter(s => strings.has(s));
    if (cut > 0 && ends.length) for (const f of evidence(key.slice(0, cut), false)) for (const end of ends) if (f.all.length > 1 || f.all[0].includes('.')) found.push({ all: [...f.all, end], how: `${f.how} + "${tail}"` });
    return found.some(f => f.all.every(s => strings.get(s))) ? found : [...found, ...evidence(key, true)];
  };
}
