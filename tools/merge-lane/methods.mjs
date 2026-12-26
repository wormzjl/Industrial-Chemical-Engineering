// Method-level facts of the compiled classes, for affected.mjs (README.md of this folder, "Method-level selection").
// scan(root, sets) reads build/classes/java/<set> and gives, per method of the mod's classes:
//   digest  a hash of what the method does: its flags, name, descriptor, annotations, exceptions and code, with every
//           constant-pool index resolved to what it names (so a change elsewhere in the class moves no digest) and the
//           debug tables left out (so a comment or a moved line moves none either). A lambda body is folded into the
//           methods that create it: in their code the lambda stands as its own digest, not its numbered name.
//   strings the string constants its code loads (ldc and bootstrap arguments): the files it may name;
//   refs    the mod's classes its code names (owners of fields and methods, new, casts, class constants);
//   calls   the mod's methods its code names, and touch the classes whose members it names: the static call graph that
//           stands in for a test class with no record (affected.mjs, reachable);
//   lines   the source lines its code stands on, sorted;
//   walks   whether it lists a folder or goes from a file to its neighbours (Files.walk, resolveSibling and the like).
// and per class its shape: what reflection and dispatch see beyond the code (flags, supertypes, annotations, record
// components, fields, and its instance methods that are not private); and its form, the part of the shape that a test
// which ran none of the changed methods can still see: no static or private field, and of the methods only those that
// override one (a new static field, or a new method that overrides nothing, reaches nobody who does not name it).
// Method keys are "<class>.<name><descriptor>" with the class's internal name less com/wormzjl/icheme/.
import fs from 'fs';
import path from 'path';
import crypto from 'crypto';

export const PREFIX = 'com/wormzjl/icheme/';
export const short = name => name.startsWith(PREFIX) ? name.slice(PREFIX.length) : name;
const hash = text => crypto.createHash('sha1').update(text).digest('base64').slice(0, 11);

// Instruction lengths; 0 for the three of variable length (tableswitch, lookupswitch, wide).
const LEN = new Uint8Array(256).fill(1);
for (const [ops, n] of [[[0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3a, 0xa9, 0xbc], 2],
  [[0x11, 0x13, 0x14, 0x84, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xbb, 0xbd, 0xc0, 0xc1, 0xc6, 0xc7], 3],
  [[0xc5], 4], [[0xb9, 0xba, 0xc8, 0xc9], 5]]) for (const op of ops) LEN[op] = n;
for (let op = 0x99; op <= 0xa8; op++) LEN[op] = 3;
LEN[0xaa] = LEN[0xab] = LEN[0xc4] = 0;
const CP_WIDE = new Set([0x13, 0x14, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xbb, 0xbd, 0xc0, 0xc1, 0xc5]);

const WALKERS = new Set(['walk', 'walkFileTree', 'list', 'listFiles', 'find', 'newDirectoryStream', 'getParent', 'getParentFile', 'resolveSibling']);

function parse(buf) {
  let p = 8;
  const u1 = () => buf[p++], u2 = () => { const v = buf.readUInt16BE(p); p += 2; return v; };
  const u4 = () => { const v = buf.readUInt32BE(p); p += 4; return v; };
  const n = u2(), cp = new Array(n);
  for (let i = 1; i < n; i++) {
    const tag = u1();
    if (tag === 1) { const len = u2(); cp[i] = { tag, s: buf.toString('utf8', p, p + len) }; p += len; }
    else if (tag === 7 || tag === 8 || tag === 16 || tag === 19 || tag === 20) cp[i] = { tag, a: u2() };
    else if (tag === 15) cp[i] = { tag, kind: u1(), a: u2() };
    else if (tag === 3 || tag === 4) cp[i] = { tag, raw: buf.toString('hex', p, p + 4) }, p += 4;
    else if (tag === 5 || tag === 6) { cp[i] = { tag, raw: buf.toString('hex', p, p + 8) }; p += 8; i++; }
    else if ([9, 10, 11, 12, 17, 18].includes(tag)) cp[i] = { tag, a: u2(), b: u2() };
    else throw new Error(`constant tag ${tag}`);
  }
  const attrs = () => { const list = []; for (let k = u2(); k > 0; k--) { const name = cp[u2()].s, len = u4(); list.push({ name, at: p, len }); p += len; } return list; };
  const access = u2(), self = cp[cp[u2()].a].s, superIndex = u2();
  const superName = superIndex ? cp[cp[superIndex].a].s : null;
  const interfaces = []; for (let k = u2(); k > 0; k--) interfaces.push(cp[cp[u2()].a].s);
  const fields = []; for (let k = u2(); k > 0; k--) fields.push({ access: u2(), name: cp[u2()].s, desc: cp[u2()].s, attrs: attrs() });
  const methods = []; for (let k = u2(); k > 0; k--) methods.push({ access: u2(), name: cp[u2()].s, desc: cp[u2()].s, attrs: attrs() });
  return { buf, cp, access, self, superName, interfaces, fields, methods, attrs: attrs() };
}

function describe(c) {
  const { buf, cp } = c;
  const utf = i => cp[i].s;
  const bootstrap = [];
  const bsm = c.attrs.find(a => a.name === 'BootstrapMethods');
  if (bsm) { let p = bsm.at + 2; for (let k = buf.readUInt16BE(bsm.at); k > 0; k--) { const ref = buf.readUInt16BE(p), args = []; p += 2; for (let j = buf.readUInt16BE(p); j > 0; j--) { p += 2; args.push(buf.readUInt16BE(p)); } p += 2; bootstrap.push({ ref, args }); } }
  const memberOf = i => { const e = cp[i], nt = cp[e.b]; return { owner: cp[e.a] && cp[cp[e.a].a].s, name: utf(nt.a), desc: utf(nt.b) }; };
  const byName = new Map(c.methods.map(m => [m.name + m.desc, m]));
  // The digest of a lambda body of this class, by name and descriptor: what stands for it where it is created.
  const lambdaDigest = new Map(), visiting = new Set();
  const lambdaOf = i => { // a method handle naming a lambda body of this class, or null
    const e = cp[i];
    if (e?.tag !== 15) return null;
    const m = memberOf(e.a);
    return m.owner === c.self && m.name.startsWith('lambda$') && byName.has(m.name + m.desc) ? m.name + m.desc : null;
  };
  const render = i => {
    const e = cp[i];
    if (!e) return '?';
    switch (e.tag) {
      case 1: return e.s;
      case 3: return 'i' + e.raw; case 4: return 'f' + e.raw; case 5: return 'l' + e.raw; case 6: return 'd' + e.raw;
      case 7: return 'C' + utf(e.a);
      case 8: return 'S' + JSON.stringify(utf(e.a));
      case 9: case 10: case 11: { const m = memberOf(i); return `R${m.owner}.${m.name}:${m.desc}`; }
      case 12: return utf(e.a) + ':' + utf(e.b);
      case 15: { const l = lambdaOf(i); return l ? `L${digestOf(byName.get(l))}` : `H${e.kind}${render(e.a)}`; }
      case 16: return 'T' + utf(e.a);
      case 17: case 18: { const b = bootstrap[e.a]; return `D${render(b.ref)}(${b.args.map(render).join(',')})${render(e.b)}`; }
      default: return 'M' + utf(e.a);
    }
  };
  let sink = null; // the string values of the annotations being read, when asked for
  const elementValue = p => {
    const tag = String.fromCharCode(buf[p]);
    if (tag === 's' && sink) sink.push(utf(buf.readUInt16BE(p + 1)));
    if ('BCDFIJSZs'.includes(tag)) return [tag + render(buf.readUInt16BE(p + 1)), p + 3];
    if (tag === 'e') return [`e${utf(buf.readUInt16BE(p + 1))}.${utf(buf.readUInt16BE(p + 3))}`, p + 5];
    if (tag === 'c') return ['c' + utf(buf.readUInt16BE(p + 1)), p + 3];
    if (tag === '@') { const [s, q] = annotation(p + 1); return ['@' + s, q]; }
    if (tag === '[') { const out = []; let q = p + 3; for (let k = buf.readUInt16BE(p + 1); k > 0; k--) { const [s, r] = elementValue(q); out.push(s); q = r; } return [`[${out.join(',')}]`, q]; }
    throw new Error('element value ' + tag);
  };
  function annotation(p) {
    const type = utf(buf.readUInt16BE(p)), pairs = []; let q = p + 4;
    for (let k = buf.readUInt16BE(p + 2); k > 0; k--) { const name = utf(buf.readUInt16BE(q)); const [s, r] = elementValue(q + 2); pairs.push(name + '=' + s); q = r; }
    return [`${type}(${pairs.join(',')})`, q];
  }
  // Annotations, signatures and the like, by attribute name; the code and the debug tables are left to the caller.
  const ANNOTATIONS = new Set(['RuntimeVisibleAnnotations', 'RuntimeInvisibleAnnotations']);
  const PARAMETERS = new Set(['RuntimeVisibleParameterAnnotations', 'RuntimeInvisibleParameterAnnotations']);
  const meta = list => list.map(a => {
    if (ANNOTATIONS.has(a.name)) { const out = []; let q = a.at + 2; for (let k = buf.readUInt16BE(a.at); k > 0; k--) { const [s, r] = annotation(q); out.push(s); q = r; } return a.name[7] + out.join(';'); }
    if (PARAMETERS.has(a.name)) {
      const out = []; let q = a.at + 1;
      for (let k = buf[a.at]; k > 0; k--) {
        const one = [], count = buf.readUInt16BE(q); q += 2;
        for (let j = 0; j < count; j++) { const [s, r] = annotation(q); one.push(s); q = r; }
        out.push(one.join(';'));
      }
      return 'P' + out.join('|');
    }
    if (a.name === 'AnnotationDefault') return 'A' + elementValue(a.at)[0];
    if (a.name === 'Signature') return 'G' + utf(buf.readUInt16BE(a.at));
    if (a.name === 'Exceptions') { const out = []; for (let k = 0; k < buf.readUInt16BE(a.at); k++) out.push(render(buf.readUInt16BE(a.at + 2 + 2 * k))); return 'E' + out.join(','); }
    return null;
  }).filter(Boolean).join(' ');
  // One method's code, resolved: its digest text, the strings it loads, the classes it names, the lambdas it creates.
  const codeOf = m => {
    const code = m.attrs.find(a => a.name === 'Code');
    if (!code) return { text: '', strings: [], refs: [], lambdas: [], calls: [], touch: [], lines: [], walks: false };
    const len = buf.readUInt32BE(code.at + 4), start = code.at + 8, end = start + len;
    const parts = [], strings = new Set(), refs = new Set(), lambdas = new Set(), calls = new Set(), touch = new Set();
    let walks = false;
    const note = i => {
      const e = cp[i];
      if (!e) return;
      if (e.tag === 8) strings.add(utf(e.a));
      else if (e.tag === 7) refs.add(utf(e.a).replace(/^\[+L?|;$/g, ''));
      else if (e.tag === 9 || e.tag === 10 || e.tag === 11) {
        const t = memberOf(i);
        refs.add(t.owner); touch.add(t.owner);
        if (e.tag !== 9 && t.owner?.startsWith(PREFIX)) calls.add(`${short(t.owner)}.${t.name}${t.desc}`);
        if (WALKERS.has(t.name) && /^java\/(nio\/file|io)\//.test(t.owner ?? '')) walks = true;
      }
      else if (e.tag === 15) { const l = lambdaOf(i); if (l) lambdas.add(l); else note(e.a); }
      else if (e.tag === 18 || e.tag === 17) { const b = bootstrap[e.a]; note(b.ref); for (const x of b.args) note(x); }
    };
    for (let p = start; p < end;) {
      const op = buf[p];
      let n = LEN[op];
      if (op === 0xaa) { const pad = (4 - ((p - start + 1) % 4)) % 4, q = p + 1 + pad; n = 1 + pad + 12 + 4 * (buf.readInt32BE(q + 8) - buf.readInt32BE(q + 4) + 1); }
      else if (op === 0xab) { const pad = (4 - ((p - start + 1) % 4)) % 4, q = p + 1 + pad; n = 1 + pad + 8 + 8 * buf.readInt32BE(q + 4); }
      else if (op === 0xc4) n = buf[p + 1] === 0x84 ? 6 : 4;
      if (op === 0x12 || CP_WIDE.has(op)) {
        const i = op === 0x12 ? buf[p + 1] : buf.readUInt16BE(p + 1);
        note(i);
        parts.push(op.toString(16) + render(i) + (n > 3 && op !== 0x12 ? buf.toString('hex', p + 3, p + n) : ''));
      } else parts.push(buf.toString('hex', p, p + n));
      p += n;
    }
    const handlers = [];
    for (let k = 0, q = end + 2; k < buf.readUInt16BE(end); k++, q += 8) {
      const type = buf.readUInt16BE(q + 6);
      handlers.push(`${buf.readUInt16BE(q)}-${buf.readUInt16BE(q + 2)}>${buf.readUInt16BE(q + 4)}:${type ? render(type) : '*'}`);
    }
    const lineSet = new Set();
    let q = end + 2 + 8 * buf.readUInt16BE(end);
    for (let k = buf.readUInt16BE(q), at = q + 2; k > 0; k--) {
      const name = utf(buf.readUInt16BE(at)), size = buf.readUInt32BE(at + 2);
      if (name === 'LineNumberTable') for (let j = 0; j < buf.readUInt16BE(at + 6); j++) lineSet.add(buf.readUInt16BE(at + 8 + 4 * j + 2));
      at += 6 + size;
    }
    return { text: parts.join(' ') + ' | ' + handlers.join(' '), strings: [...strings], refs: [...refs].filter(r => r.startsWith(PREFIX)).map(short), lambdas: [...lambdas],
      calls: [...calls], touch: [...touch].filter(r => r?.startsWith(PREFIX)).map(short), lines: [...lineSet].sort((a, b) => a - b), walks };
  };
  const codes = new Map();
  const codeFor = m => { if (!codes.has(m)) codes.set(m, codeOf(m)); return codes.get(m); };
  function digestOf(m) {
    const key = m.name + m.desc;
    if (lambdaDigest.has(key)) return lambdaDigest.get(key);
    if (visiting.has(key)) return '~' + key;
    visiting.add(key);
    const d = hash(`${m.access} ${m.name}${m.desc} ${meta(m.attrs)} ${codeFor(m).text}`);
    visiting.delete(key);
    lambdaDigest.set(key, d);
    return d;
  }
  // A file can be named in an annotation too (@CsvFileSource(resources = "pipe-reflections.csv")): the strings of a
  // method's annotations, and of its class's, count as its strings.
  const annotationStrings = attrs => { sink = []; meta(attrs); const r = sink; sink = null; return r; };
  const classStrings = annotationStrings(c.attrs);
  const methods = c.methods.map(m => {
    const code = codeFor(m);
    return { name: m.name, desc: m.desc, access: m.access, digest: digestOf(m), ...code,
      strings: [...new Set([...code.strings, ...annotationStrings(m.attrs), ...classStrings])], hasCode: m.attrs.some(a => a.name === 'Code') };
  });
  const record = c.attrs.find(a => a.name === 'Record');
  let components = '';
  if (record) {
    const out = []; let q = record.at + 2;
    for (let k = buf.readUInt16BE(record.at); k > 0; k--) {
      const name = utf(buf.readUInt16BE(q)), desc = utf(buf.readUInt16BE(q + 2)), count = buf.readUInt16BE(q + 4), list = [];
      q += 6;
      for (let j = 0; j < count; j++) { const len = buf.readUInt32BE(q + 2); list.push({ name: utf(buf.readUInt16BE(q)), at: q + 6, len }); q += 6 + len; }
      out.push(`${name}:${desc} ${meta(list)}`);
    }
    components = out.join(';');
  }
  const permitted = c.attrs.find(a => a.name === 'PermittedSubclasses');
  const shape = hash([c.access & ~0x20, c.superName, c.interfaces.join(','), meta(c.attrs), components,
    permitted ? Array.from({ length: buf.readUInt16BE(permitted.at) }, (_, k) => render(buf.readUInt16BE(permitted.at + 2 + 2 * k))).join(',') : '',
    c.fields.map(f => `${f.access} ${f.name}:${f.desc} ${meta(f.attrs)}`).join(';'),
    c.methods.filter(m => !(m.access & 0x000A) && m.name[0] !== '<').map(m => `${m.access} ${m.name}${m.desc}`).sort().join(';')].join('\n'));
  const isEnum = c.superName === 'java/lang/Enum';
  const formed = [c.access & ~0x20, c.superName, c.interfaces.join(','), meta(c.attrs), components,
    c.fields.filter(f => f.access & 0x4000 || !isEnum && !(f.access & 0x000A)).map(f => `${f.access} ${f.name}:${f.desc} ${meta(f.attrs)}`).join(';')].join('\n');
  const instance = c.methods.filter(m => !(m.access & 0x000A) && m.name[0] !== '<').map(m => ({ sig: m.name + m.desc, access: m.access }));
  return { self: c.self, superName: c.superName, interfaces: c.interfaces, methods, shape, formed, instance };
}
// Supertypes outside the mod whose methods are known: a class with no other outside supertype overrides only these.
const PLAIN = new Set(['java/lang/Object', 'java/lang/Record', 'java/lang/Enum']);
const OBJECT = new Set(['toString()Ljava/lang/String;', 'hashCode()I', 'equals(Ljava/lang/Object;)Z', 'clone()Ljava/lang/Object;']);

// Every class of the given source sets, described. Classes outside com/wormzjl/icheme/ are skipped.
export function scan(root, sets) {
  const out = { methods: new Map(), shapes: new Map(), supers: new Map(), byClass: new Map(), creators: new Map(), forms: new Map(), subs: new Map(), outside: new Set() };
  const seen = new Map();
  for (const set of sets) {
    const dir = path.join(root, 'build/classes/java', set);
    if (!fs.existsSync(dir)) continue;
    const walk = d => { for (const e of fs.readdirSync(d, { withFileTypes: true })) {
      const f = path.join(d, e.name);
      if (e.isDirectory()) { walk(f); continue; }
      if (!e.name.endsWith('.class')) continue;
      const c = describe(parse(fs.readFileSync(f)));
      if (!c.self.startsWith(PREFIX)) continue;
      const cls = short(c.self);
      out.shapes.set(cls, c.shape);
      seen.set(cls, c);
      out.supers.set(cls, [c.superName, ...c.interfaces].filter(s => s?.startsWith(PREFIX)).map(short));
      const keys = [];
      for (const m of c.methods) {
        if (!m.hasCode) continue;
        const key = `${cls}.${m.name}${m.desc}`;
        keys.push(key);
        out.methods.set(key, { digest: m.digest, strings: m.strings, refs: m.refs, lambdas: m.lambdas.map(l => `${cls}.${l}`), calls: m.calls, touch: m.touch, lines: m.lines, walks: m.walks });
        for (const l of m.lambdas) { const lk = `${cls}.${l}`; if (!out.creators.has(lk)) out.creators.set(lk, []); out.creators.get(lk).push(key); }
      }
      out.byClass.set(cls, keys);
    } };
    walk(dir);
  }
  // The forms need the supertypes' methods. outside: the classes that extend or implement a type outside the mod, whose
  // methods code outside the mod can call.
  const inherited = new Map();
  const above = cls => { // the instance methods declared above a class, and whether a supertype outside the mod may declare more
    if (inherited.has(cls)) return inherited.get(cls);
    const r = { sigs: new Set(), open: false };
    inherited.set(cls, r);
    const c = seen.get(cls);
    for (const s of c ? [c.superName, ...c.interfaces] : []) {
      if (!s || PLAIN.has(s)) continue;
      if (!s.startsWith(PREFIX) || !seen.has(short(s))) { r.open = true; continue; }
      const up = above(short(s));
      for (const m of seen.get(short(s)).instance) r.sigs.add(m.sig);
      for (const x of up.sigs) r.sigs.add(x);
      if (up.open) r.open = true;
    }
    return r;
  };
  for (const [cls, c] of seen) {
    const up = above(cls);
    if (up.open) out.outside.add(cls);
    out.forms.set(cls, hash(c.formed + '\n' + c.instance.filter(m => up.open || up.sigs.has(m.sig) || OBJECT.has(m.sig)).map(m => `${m.access} ${m.sig}`).sort().join(';')));
    for (const s of out.supers.get(cls)) { if (!out.subs.has(s)) out.subs.set(s, []); out.subs.get(s).push(cls); }
  }
  return out;
}

// A recorded method, as the selection keeps it: a lambda body stands as the methods that create it (their digests hold
// its digest), transitively; a lambda no method creates stays as it is.
export function folder(s) {
  const memo = new Map();
  const fold = key => {
    if (memo.has(key)) return memo.get(key);
    memo.set(key, [key]);
    const by = s.creators.get(key);
    const r = by?.length ? [...new Set(by.flatMap(fold))] : [key];
    memo.set(key, r);
    return r;
  };
  return fold;
}

// What a digest table stores: per method its digest, per class its shape and its form.
export const table = s => ({ methods: Object.fromEntries([...s.methods].map(([k, v]) => [k, v.digest])), shapes: Object.fromEntries(s.shapes), forms: Object.fromEntries(s.forms) });
