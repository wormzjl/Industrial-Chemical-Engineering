// The tests that a branch's changes can reach, from the classes each test class loaded when it last passed
// (README.md of this folder). Usage, from the worktree root, after testClasses and compileFluidGameTestJava:
//   node tools/merge-lane/affected.mjs select [--explain <test class>] [--since <commit>|<A>..<B>] [--methods closure|prior|own|off]
//   node tools/merge-lane/affected.mjs save [--new] <load-log folder> <results folder>...
//   node tools/merge-lane/affected.mjs stamp <gametest|campaign> [<output folder>]
//   node tools/merge-lane/affected.mjs digest [--out <file>]
//   node tools/merge-lane/affected.mjs optional
// select prints: FULL <reason> | TASK <task> NONE|<n>/<total> | PICK <task> [!]<test filter>
// | STEP <regression|gametest|campaign> due|skip <why> | NOTE <text> | CAUSE <n> <changed thing> | WHY <class> <reason>.
//   PICK lines are the filters of each test task: one per class to run, and !<class>.<method> for each of its tests
//   that the lane leaves out (left-out.txt). lane.sh hands them to Gradle in a file (record.init.gradle, -PlaneTests).
// save adds the load sets of the passed test classes, recorded at HEAD, to the load map; with --new (a thread's run) only
// those of classes that have no record of their methods on this line of commits, so that no lane's record is pushed out.
// stamp records that a step ran at HEAD: the next select asks what changed since then, not since main.
// optional prints the tests of left-out.txt as "<task> <filter>" lines, for lane.sh's optional step.
// --since replays a past batch on today's load sets: every load set counts as recorded at <commit>, the batch's
// base; <A>..<B> takes the changes between two commits instead of those up to the working tree.
// The load map is $LANE_MAP, or tools/merge-lane/logs/load-map.json.gz in the main checkout (git-ignored, shared);
// steps.json beside it holds the stamps.
import fs from 'fs';
import path from 'path';
import zlib from 'zlib';
import crypto from 'crypto';
import { execFileSync, spawn } from 'child_process';
import { fileURLToPath } from 'url';
import { scan, folder, table, short } from './methods.mjs';
import { LANGUAGE, changedKeys, namer } from './texts.mjs';

const [mode = 'select', ...rest] = process.argv.slice(2);
const git = (...a) => execFileSync('git', a, { encoding: 'utf8', maxBuffer: 1 << 28 }).replace(/\r/g, '');
const gitOk = (...a) => { try { execFileSync('git', a, { stdio: 'ignore' }); return true; } catch { return false; } };
const root = git('rev-parse', '--show-toplevel').trim();
const mainCheckout = git('worktree', 'list', '--porcelain').split('\n')[0].replace(/^worktree /, '').trim();
const mapFile = process.env.LANE_MAP || path.join(mainCheckout, 'tools/merge-lane/logs/load-map.json.gz');
const stepsFile = path.join(path.dirname(mapFile), 'steps.json');
// Method-level selection (README.md, "Method-level selection"): the methods each test class ran are in the map's
// version 2 fields (methods, prior: indices into map.methods); the digests of every method at a recorded commit are in
// methods/<commit>.json.gz beside the map, keyed by a hash of the method's key.
const tablesDir = path.join(path.dirname(mapFile), 'methods');
const tableFile = commit => path.join(tablesDir, commit + '.json.gz');
const hashes = new Map();
const keyHash = key => { let h = hashes.get(key); if (h === undefined) hashes.set(key, h = crypto.createHash('sha1').update(key).digest('base64').slice(0, 10)); return h; };
const storedTable = s => { const t = table(s); return { methods: Object.fromEntries(Object.entries(t.methods).map(([k, d]) => [keyHash(k), d.slice(0, 10)])), shapes: t.shapes, forms: t.forms }; };
const writeGz = (file, value) => { fs.mkdirSync(path.dirname(file), { recursive: true }); const part = `${file}.${process.pid}.tmp`; fs.writeFileSync(part, zlib.gzipSync(JSON.stringify(value))); fs.renameSync(part, file); };
const readGz = file => JSON.parse(zlib.gunzipSync(fs.readFileSync(file)).toString('utf8'));
// A version-2 list of indices, sorted, is stored as its differences in base 36: "3a,1,5" for [118, 119, 124].
const packIds = ids => { let last = 0; return ids.map(i => { const d = i - last; last = i; return d.toString(36); }).join(','); };
const unpackIds = text => { let last = 0; return text ? text.split(',').map(d => (last += parseInt(d, 36))) : []; };
const unpack = e => e && typeof e.methods === 'string'
  ? { ...e, methods: unpackIds(e.methods), prior: unpackIds(e.prior), loads: unpackIds(e.loads), priorLoads: unpackIds(e.priorLoads) } : e;
const SETS = ['main', 'test', 'fluidGameTest'];
const PREFIX = 'com/wormzjl/icheme/';
const KEEP = 3; // load sets kept per test class, newest first: one per recent commit line
const STEPS_KEPT = 8; // stamps kept per step
const out = [];
let range = null; // --since A..B
const emit = line => out.push(line);

// ---- class files: source file of each class, string constants, static fields, test classes --------------------------
function parseClass(buf) {
  let p = 8;
  const u1 = () => buf[p++], u2 = () => { const v = buf.readUInt16BE(p); p += 2; return v; };
  const u4 = () => { const v = buf.readUInt32BE(p); p += 4; return v; };
  const n = u2(), utf = [], strings = [], classRefs = [];
  for (let i = 1; i < n; i++) {
    const tag = u1();
    if (tag === 1) { const len = u2(); utf[i] = buf.toString('utf8', p, p + len); p += len; }
    else if (tag === 7) classRefs[i] = u2();
    else if (tag === 8) strings.push(u2());
    else if (tag === 16 || tag === 19 || tag === 20) p += 2;
    else if (tag === 15) p += 3;
    else if ([3, 4, 9, 10, 11, 12, 17, 18].includes(tag)) p += 4;
    else if (tag === 5 || tag === 6) { p += 8; i++; }
    else throw new Error(`constant tag ${tag}`);
  }
  const access = u2(), self = utf[classRefs[u2()]], superIndex = u2();
  const superName = superIndex ? utf[classRefs[superIndex]] : null;
  const interfaces = u2(); p += 2 * interfaces;
  // The static fields by name, and whether javac gave each a ConstantValue: a compile-time constant, copied into its users.
  const fields = [];
  for (let m = u2(); m > 0; m--) {
    const flags = u2(), name = utf[u2()]; p += 2;
    let constant = false;
    for (let a = u2(); a > 0; a--) { if (utf[u2()] === 'ConstantValue') constant = true; const len = u4(); p += len; }
    if (flags & 0x0008) fields.push({ name, constant });
  }
  for (let m = u2(); m > 0; m--) { p += 6; for (let a = u2(); a > 0; a--) { p += 2; const len = u4(); p += len; } }
  let sourceFile = null;
  for (let a = u2(); a > 0; a--) {
    const name = utf[u2()], len = u4();
    if (name === 'SourceFile') sourceFile = utf[buf.readUInt16BE(p)];
    p += len;
  }
  return { self, superName, access, sourceFile, fields, utf: utf.filter(Boolean), strings: strings.map(i => utf[i]).filter(s => s != null) };
}

const classes = new Map(); // internal name -> class
for (const set of SETS) {
  const dir = path.join(root, 'build/classes/java', set);
  if (!fs.existsSync(dir)) { console.error(`no compiled classes in ${path.relative(root, dir)}: run testClasses compileFluidGameTestJava`); process.exit(2); }
  const walk = d => { for (const e of fs.readdirSync(d, { withFileTypes: true })) {
    const f = path.join(d, e.name);
    if (e.isDirectory()) walk(f);
    else if (e.name.endsWith('.class')) {
      const c = parseClass(fs.readFileSync(f));
      const pkg = c.self.slice(0, c.self.lastIndexOf('/') + 1), outer = c.self.slice(pkg.length).split('$')[0];
      let node = `src/${set}/java/${pkg}${c.sourceFile ?? outer + '.java'}`;
      if (!fs.existsSync(path.join(root, node))) node = `src/${set}/java/${pkg}${outer}.java`;
      classes.set(c.self, { ...c, node, set });
    } } };
  walk(dir);
}
const nodeOf = name => { // a loaded or referenced class name -> its source file
  let n = name.replace(/\./g, '/').replace(/\$\$Lambda.*$/, '').replace(/\/0x[0-9a-f]+$/, '');
  while (n.startsWith(PREFIX)) {
    if (classes.has(n)) return classes.get(n).node;
    const cut = n.lastIndexOf('$');
    if (cut < 0) return null;
    n = n.slice(0, cut);
  }
  return null;
};

// Test classes and the task that runs each (build.gradle: test, holdGates, columnGates, equipmentGates,
// fluidSolverRegression).
const gradle = fs.readFileSync(path.join(root, 'build.gradle'), 'utf8');
const slow = new Set([...((gradle.match(/def slowGateClasses = \[([\s\S]*?)\]\.collect/) || [, ''])[1]).matchAll(/'([\w.]+)'/g)]
  .map(m => 'com.wormzjl.icheme.' + m[1]));
if (!slow.size) { console.error('slowGateClasses not found in build.gradle'); process.exit(2); }
const JUNIT = /^Lorg\/junit\/jupiter\/api\/(Test|TestFactory|RepeatedTest|TestTemplate);$|^Lorg\/junit\/jupiter\/params\/ParameterizedTest;$/;
const hasTests = c => { for (let k = c; k; k = classes.get(k.superName)) if (k.utf.some(u => JUNIT.test(u))) return true; return false; };
const taskOf = fqn => {
  const r = fqn.slice('com.wormzjl.icheme.'.length);
  if (r.startsWith('fluid.benchmark.')) return r === 'fluid.benchmark.FluidSolverRegressionTest' ? 'fluidSolverRegression' : null;
  if (r.startsWith('science.column.v3.')) return 'columnGates';
  if (r.startsWith('science.equipment.')) return 'equipmentGates';
  return slow.has(fqn) ? 'holdGates' : 'test';
};
const tests = new Map(); // fqn -> {node, task, nested}
for (const c of classes.values()) {
  if (c.set !== 'test' || (c.access & 0x0600) || !hasTests(c)) continue;
  const outer = c.self.split('$')[0], fqn = outer.replace(/\//g, '.');
  const t = tests.get(fqn) ?? { node: classes.get(outer)?.node ?? c.node, task: taskOf(fqn), nested: false };
  if (c.self.includes('$')) t.nested = true;
  if (t.task) tests.set(fqn, t);
}

// ---- the load map and the steps' stamps ------------------------------------------------------------------------------
const readMap = () => fs.existsSync(mapFile) ? JSON.parse(zlib.gunzipSync(fs.readFileSync(mapFile)).toString('utf8')) : { version: 1, files: [], tests: {} };
const map = readMap();
const readSteps = () => fs.existsSync(stepsFile) ? JSON.parse(fs.readFileSync(stepsFile, 'utf8')) : {};
const dirty = (...more) => git('status', '--porcelain', '--untracked-files=no', '--', 'src', 'build.gradle', 'settings.gradle', 'gradle.properties', ...more).trim();

if (mode === 'save') {
  const fresh = rest.includes('--new'), [logs, ...resultDirs] = rest.filter(a => a !== '--new');
  const head = git('rev-parse', 'HEAD').trim();
  if (dirty()) { console.log('NOTE load sets not saved: src or the build files have uncommitted changes, so HEAD is not what ran'); process.exit(0); }
  // A class passed when every result file of it passed (its nested classes have their own).
  const seen = new Set(), failed = new Set();
  for (const d of resultDirs) for (const f of fs.existsSync(d) ? fs.readdirSync(d) : []) {
    const m = f.match(/^TEST-(.+)\.xml$/); if (!m) continue;
    const suite = (fs.readFileSync(path.join(d, f), 'utf8').match(/<testsuite [^>]*>/) || [''])[0];
    const fqn = m[1].split('$')[0];
    seen.add(fqn);
    if (!/ failures="0"/.test(suite) || !/ errors="0"/.test(suite)) failed.add(fqn);
  }
  // Each JVM's loads go to every test class of this run that it loaded: the test classes share JVMs
  // (record.init.gradle, -PlaneGroup), and a larger load set is a safe one.
  const sets = new Map(), inits = new Map(), initLogged = new Set();
  for (const f of fs.readdirSync(logs).filter(f => /\.log(\.\d+)?$/.test(f))) {
    const text = fs.readFileSync(path.join(logs, f), 'utf8');
    const loaded = [...text.matchAll(/\] (com\.wormzjl\.icheme\.\S+) source:/g)].map(m => m[1]);
    const started = [...text.matchAll(/Initializing '?(com\/wormzjl\/icheme\/[^'\s(]+)/g)].map(m => m[1]);
    const ran = new Set(loaded.map(n => n.split('$')[0]).filter(n => tests.has(n) && seen.has(n)));
    for (const fqn of ran) {
      if (!sets.has(fqn)) { sets.set(fqn, new Set()); inits.set(fqn, new Set()); }
      for (const n of loaded) { const node = nodeOf(n); if (node) sets.get(fqn).add(node); }
      for (const n of started) { const node = nodeOf(n); if (node) inits.get(fqn).add(node); }
      if (started.length) initLogged.add(fqn);
    }
  }
  // The methods each test class ran (method-agent, <task>-<pid>-<time>.hits): its own window, and the windows of the test
  // classes before it in its JVM (prior), less those classes' own methods. A JVM's static state (initializers, caches
  // filled on first use) can come from code an earlier class ran, so the selection counts the prior windows too.
  const own = new Map(), prior = new Map(), ownLoads = new Map(), priorLoads = new Map();
  const hitLogs = fs.readdirSync(logs).filter(f => f.endsWith('.hits'));
  let described = null;
  if (hitLogs.length) {
    described = scan(root, SETS);
    const fold = folder(described);
    const testOf = cls => { const fqn = ('com/wormzjl/icheme/' + cls.split('$')[0]).replace(/\//g, '.'); return tests.has(fqn) ? fqn : null; };
    const classOf = key => key.slice(0, key.indexOf('.'));
    for (const f of hitLogs) {
      const keyOf = [], always = new Set(), windows = [], classOfId = [];
      for (const line of fs.readFileSync(path.join(logs, f), 'utf8').split('\n')) {
        const [kind, a, b] = line.split(' ', 3);
        if (kind === 'M' || kind === 'U') keyOf[+a] = short(b ?? '');
        else if (kind === 'C') classOfId[+a] = b;
        // A class the agent could not instrument: every method of it counts as run from then on.
        else if (kind === 'X') for (const k of described.byClass.get(short(a)) ?? []) always.add(k);
        else if (kind === 'W') {
          const fqn = a.split('$')[0], keys = new Set(always), loads = new Set();
          const [ran, loadedIds = ''] = line.split(' ').slice(2).join(' ').split('/');
          for (const id of ran.split(' ').filter(Boolean)) { const k = keyOf[+id]; if (k) for (const x of fold(k)) keys.add(x); }
          for (const id of loadedIds.split(' ').filter(Boolean)) { const node = nodeOf(classOfId[+id] ?? ''); if (node) loads.add(node); }
          // A nested class's window and its outer class's are one: JUnit runs the nested class inside the outer one.
          if (windows.length && windows.at(-1).fqn === fqn) { for (const k of keys) windows.at(-1).keys.add(k); for (const l of loads) windows.at(-1).loads.add(l); }
          else windows.push({ fqn, keys, loads });
        }
      }
      const before = new Set(), loadedBefore = new Set(), testNodes = new Set([...tests.values()].map(t => t.node));
      for (const w of windows) {
        if (tests.has(w.fqn) && seen.has(w.fqn)) {
          if (!own.has(w.fqn)) { own.set(w.fqn, new Set()); prior.set(w.fqn, new Set(before)); ownLoads.set(w.fqn, new Set()); priorLoads.set(w.fqn, new Set(loadedBefore)); }
          for (const k of w.keys) own.get(w.fqn).add(k);
          for (const l of w.loads) ownLoads.get(w.fqn).add(l);
        }
        for (const k of w.keys) if (!testOf(classOf(k))) before.add(k);
        for (const l of w.loads) if (!testNodes.has(l)) loadedBefore.add(l);
      }
    }
  }
  const index = new Map(map.files.map((f, i) => [f, i]));
  const id = f => { if (!index.has(f)) { index.set(f, map.files.length); map.files.push(f); } return index.get(f); };
  map.methods ??= [];
  const methodIndex = new Map(map.methods.map((k, i) => [k, i]));
  const mid = k => { if (!methodIndex.has(k)) { methodIndex.set(k, map.methods.length); map.methods.push(k); } return methodIndex.get(k); };
  let saved = 0, withMethods = 0;
  for (const [fqn, files] of sets) {
    if (failed.has(fqn)) continue;
    if (fresh && (map.tests[fqn] ?? []).some(e => e.methods !== undefined && gitOk('merge-base', '--is-ancestor', e.commit, 'HEAD'))) continue;
    const entry = { commit: head, task: tests.get(fqn).task, files: [...files].map(id).sort((a, b) => a - b) };
    // The files with a class this JVM initialized (-Xlog:class+init): a file only loaded ran no code of its own.
    if (initLogged.has(fqn)) entry.init = [...inits.get(fqn)].map(id).sort((a, b) => a - b);
    if (own.has(fqn)) {
      const mine = own.get(fqn);
      entry.methods = packIds([...mine].map(mid).sort((a, b) => a - b));
      entry.prior = packIds([...prior.get(fqn)].filter(k => !mine.has(k)).map(mid).sort((a, b) => a - b));
      // The files whose classes were first loaded in its window, and in the windows before it: what a change of a
      // class's shape (fields, supertypes, annotations, overriding methods) reaches through reflection or dispatch.
      const mineLoaded = ownLoads.get(fqn);
      entry.loads = packIds([...mineLoaded].map(id).sort((a, b) => a - b));
      entry.priorLoads = packIds([...priorLoads.get(fqn)].filter(f => !mineLoaded.has(f)).map(id).sort((a, b) => a - b));
      withMethods++;
    }
    map.tests[fqn] = [entry, ...(map.tests[fqn] ?? []).filter(e => e.commit !== head)].slice(0, KEEP);
    saved++;
  }
  if (withMethods) {
    map.version = Math.max(map.version ?? 1, 2);
    if (!fs.existsSync(tableFile(head))) writeGz(tableFile(head), storedTable(described));
    // A table no method record names any more goes.
    const named = new Set(Object.values(map.tests).flat().filter(e => e.methods !== undefined).map(e => e.commit));
    for (const f of fs.readdirSync(tablesDir)) { const m = f.match(/^([0-9a-f]{40})\.json\.gz$/); if (m && !named.has(m[1])) fs.rmSync(path.join(tablesDir, f)); }
  }
  writeGz(mapFile, map);
  console.log(`NOTE saved ${saved} load sets at ${head.slice(0, 10)} (${sets.size - saved} ${fresh ? 'recorded before or not passed' : 'not passed'}; ${withMethods} with their methods) to ${mapFile}`);
  process.exit(0);
}
if (mode === 'optional') {
  for (const line of fs.readFileSync(new URL('./left-out.txt', import.meta.url), 'utf8').split(/\r?\n/)) {
    if (!line.trim() || line.startsWith('#')) continue;
    const filter = line.split(/\s+/)[0], t = tests.get(filter.slice(0, filter.lastIndexOf('.')).split('$')[0]);
    if (t) console.log(`${t.task} ${filter}`); else console.error(`left-out.txt: no test class for ${filter}`);
  }
  process.exit(0);
}
if (mode === 'digest') {
  // The digest table of HEAD's compiled classes, for a replay of a past batch (README.md, "Method-level selection").
  const outFile = rest[rest.indexOf('--out') + 1] && rest.includes('--out') ? path.resolve(rest[rest.indexOf('--out') + 1]) : tableFile(git('rev-parse', 'HEAD').trim());
  if (dirty()) { console.log('NOTE no table written: src or the build files have uncommitted changes, so the classes are not HEAD\'s'); process.exit(0); }
  writeGz(outFile, storedTable(scan(root, SETS)));
  console.log(`NOTE digest table of ${git('rev-parse', '--short', 'HEAD').trim()} written to ${outFile}`);
  process.exit(0);
}
if (mode === 'stamp') {
  const [step, folder] = rest;
  if (!['gametest', 'campaign'].includes(step)) { console.error('usage: affected.mjs stamp <gametest|campaign> [<output folder>]'); process.exit(2); }
  if (dirty('tools/merge-lane/campaign-seeds.txt')) { console.log(`NOTE ${step} not stamped: uncommitted changes, so HEAD is not what ran`); process.exit(0); }
  const head = git('rev-parse', 'HEAD').trim(), steps = readSteps();
  steps[step] = [{ commit: head, at: new Date().toISOString().slice(0, 10), out: folder ? path.resolve(folder) : null },
    ...(steps[step] ?? []).filter(e => e.commit !== head)].slice(0, STEPS_KEPT);
  fs.mkdirSync(path.dirname(stepsFile), { recursive: true });
  fs.writeFileSync(stepsFile + '.tmp', JSON.stringify(steps, null, 1));
  fs.renameSync(stepsFile + '.tmp', stepsFile);
  console.log(`NOTE ${step} stamped at ${head.slice(0, 10)} in ${stepsFile}`);
  process.exit(0);
}
if (mode !== 'select') { console.error('usage: affected.mjs select [--methods prior|own|off] | save <logs> <results>... | stamp <step> [<folder>] | digest [--out <file>]'); process.exit(2); }

// ---- what changed since a commit: seeds (changed or touched source files), FULL reasons, step reasons -----------------
const lines = name => fs.readFileSync(new URL(name, import.meta.url), 'utf8').replace(/\r/g, '').split('\n').filter(l => l && !l.startsWith('#'));
const readers = lines('./readers.txt').map(l => l.split(/\s+/)).map(([re, node]) => [new RegExp(re), node]);
const campaignInputs = lines('./campaign-inputs.txt').map(l => new RegExp(l));
const texts = new Map();
const sourceText = node => { if (!texts.has(node)) { const f = path.join(root, node); texts.set(node, fs.existsSync(f) ? fs.readFileSync(f, 'utf8') : ''); } return texts.get(node); };
// A file's text with its comments blanked and its literals kept, so a use on a line whose string holds // or /* still counts.
const COMMENT_OR_LITERAL = /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'|\/\*[\s\S]*?\*\/|\/\/[^\n]*/g;
const codeTexts = new Map();
const codeText = node => {
  if (!codeTexts.has(node)) codeTexts.set(node, sourceText(node).replace(COMMENT_OR_LITERAL, m => m.startsWith('/') ? ' ' : m));
  return codeTexts.get(node);
};
const IGNORED = /^(documentation|research|tools|\.claude|\.github)\/|^[^/]+\.md$|^\.git(ignore|attributes)$|^LICENSE/;
// build.gradle is not a full-run file (owner, 2026-11-10: "changing build.gradle should not trigger a full test"): its
// compileOnly dependencies, test JVM settings and gate lists do not change what a test computes, and the game and loader
// versions live in gradle.properties. gradle.properties is not a full-run file either (owner, 2026-11-16:
// "gradle.properties change should not trigger full test"); a game or loader version change is run with --all.
const FULL = /^(settings\.gradle|gradlew(\.bat)?|gradle\/.*|(?!build\.gradle$)[^/]+\.gradle(\.kts)?)$|^tools\/development\.gradle$/;
// Compile-time constants. javac marks each with a ConstantValue in its class file, so the constants of a source file as
// compiled now are exact: constantTypes gives, per file, each constant's name and the simple names of the types that
// declare it. A file's earlier text has no class file: there a constant is a static final primitive or String with an
// initializer, or, in a file that declares an interface, a field that is still a static field now. (Until 2026-11-16
// the second rule took any initialized local of such a file for a constant: 125 test classes of one lane ran for it.)
const PRIMITIVE = '(?:int|long|double|float|short|byte|char|boolean|String)';
const constantTypes = new Map(), staticFields = new Map(); // source file -> Map(constant -> Set(type)) | Set(field)
for (const c of classes.values()) for (const f of c.fields) {
  if (!staticFields.has(c.node)) { staticFields.set(c.node, new Set()); constantTypes.set(c.node, new Map()); }
  staticFields.get(c.node).add(f.name);
  if (!f.constant) continue;
  const types = constantTypes.get(c.node);
  if (!types.has(f.name)) types.set(f.name, new Set());
  types.get(f.name).add(c.self.slice(Math.max(c.self.lastIndexOf('/'), c.self.lastIndexOf('$')) + 1));
}
const code = text => text.replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/\/\/[^\n]*/g, ' ');
// Every initializer or assignment of a name in a text, through its semicolon: what the constant's value is written as.
const written = (text, name) => [...code(text).matchAll(new RegExp(`\\b${name}\\s*=(?!=)([^;]*);`, 'g'))].map(m => m[1].replace(/\s+/g, ' ').trim()).join(' | ');
function earlierConstants(text, node) {
  const t = code(text), found = new Set();
  for (const m of t.matchAll(new RegExp(`\\b(?:static\\s+final|final\\s+static)\\s+${PRIMITIVE}\\s+(\\w+)\\s*=`, 'g'))) found.add(m[1]);
  if (/\binterface\s+\w+/.test(t)) for (const m of t.matchAll(new RegExp(`^\\s*(?:public\\s+)?${PRIMITIVE}\\s+(\\w+)\\s*=`, 'gm'))) if (staticFields.get(node)?.has(m[1])) found.add(m[1]);
  return found;
}
// The constants of a file whose value is written differently than before, each with the types a user names it by: its
// declaring types as compiled now, or every type of the file for a constant that is no constant any more.
function changedConstants(node, before, after) {
  const now = constantTypes.get(node) ?? new Map(), found = [];
  for (const name of new Set([...now.keys(), ...earlierConstants(before, node)])) {
    if (written(before, name) === written(after, name)) continue;
    const types = now.get(name) ?? new Set([...code(after + '\n' + before).matchAll(/\b(?:class|interface|enum|record)\s+(\w+)/g)].map(m => m[1]));
    found.push([name, [...types]]);
  }
  return found;
}
// The texts of a commit's files, in one git process: a process for each file was most of the selection's work on
// Windows (about a thousand of them on a lane whose load sets were recorded at several commits). A file the commit
// does not have is the empty text.
function showAll(commit, files) {
  const texts = new Map();
  if (!files.length) return texts;
  const buf = execFileSync('git', ['cat-file', '--batch'], { input: files.map(f => `${commit}:${f}\n`).join(''), stdio: ['pipe', 'pipe', 'ignore'], maxBuffer: 1 << 29 });
  let at = 0;
  for (const f of files) {
    const end = buf.indexOf(10, at), head = buf.toString('utf8', at, end).match(/ (\w+) (\d+)$/);
    at = end + 1;
    if (!head) { texts.set(f, ''); continue; } // "<name> missing"
    texts.set(f, head[1] === 'blob' ? buf.toString('utf8', at, at + +head[2]) : '');
    at += +head[2] + 1;
  }
  return texts;
}
const constants = new Map(); // string constant -> the sources that hold it
for (const c of classes.values()) for (const s of c.strings) { if (!constants.has(s)) constants.set(s, new Set()); constants.get(s).add(c.node); }
const nodes = [...new Set([...classes.values()].map(c => c.node))];

// A string constant names a path when it is a segment-aligned prefix of the path, or of a tail of it; a constant that
// names a file names its folder too (siblings are often read through it).
const pathMatchers = new Map();
function namesPath(file) {
  if (!pathMatchers.has(file)) pathMatchers.set(file, pathMatcher(file));
  return pathMatchers.get(file);
}
function pathMatcher(file) {
  const tails = new Set();
  for (const f of [file, file.replace(/^src\/[^/]+\/resources\//, '')]) { const s = f.split('/'); for (let i = 0; i < s.length; i++) tails.add(s.slice(i).join('/')); }
  const base = file.slice(file.lastIndexOf('/') + 1);
  const names = s => {
    const n = s.replace(/\\/g, '/').replace(/^\.?\//, '');
    if (n.length < 3 || !/[A-Za-z]/.test(n) || /\s/.test(n)) return [];
    if (!n.includes('/')) return n === base ? [n] : [];
    return /\.[A-Za-z0-9]+$/.test(n.slice(n.lastIndexOf('/') + 1)) ? [n, n.slice(0, n.lastIndexOf('/') + 1)] : [n];
  };
  const known = new Map(); // a string's answer, once: the same strings recur in thousands of methods
  return s => {
    let r = known.get(s);
    if (r === undefined) known.set(s, r = names(s).some(n => [...tails].some(t => n.endsWith('/') ? t.startsWith(n) : t === n || t.startsWith(n + '/'))));
    return r;
  };
}
// The source files that read a file other than through a string constant: the classes of the resource's package
// (getResource with a relative name) and readers.txt.
function readerNodes(file, packageToo = true) {
  const hits = new Set();
  const pkg = file.match(/^src\/[^/]+\/resources\/(com\/wormzjl\/icheme\/.*)\/[^/]+$/);
  if (pkg && packageToo) for (const c of classes.values()) if (c.self.startsWith(pkg[1] + '/') && !c.self.slice(pkg[1].length + 1).includes('/')) hits.add(c.node);
  for (const [re, node] of readers) if (re.test(file)) hits.add(node);
  return hits;
}
const readersKnown = new Map();
function readersOf(file) {
  if (readersKnown.has(file)) return readersKnown.get(file);
  const named = namesPath(file), hits = readerNodes(file);
  for (const [s, holders] of constants) if (named(s)) for (const node of holders) hits.add(node);
  readersKnown.set(file, hits);
  return hits;
}

// The sources that named a file at a commit, by the string literals of their code there (not their comments), as
// readersOf names it by the constants of the compiled classes.
function readersAt(commit, file) {
  const named = namesPath(file);
  const key = file.replace(/^src\/[^/]+\/resources\//, '').split('/');
  const words = [...new Set([key.at(-1), ...(key.length > 1 ? [key.at(-2)] : [])])].flatMap(w => ['-e', w]);
  let listed;
  try { listed = git('grep', '-l', '-F', ...words, commit, '--', 'src/*.java'); } catch { return []; } // exit 1: no match
  const files = listed.split('\n').filter(Boolean).map(l => l.slice(l.indexOf(':') + 1));
  const found = [];
  for (const [f, text] of showAll(commit, files)) {
    for (const m of text.matchAll(COMMENT_OR_LITERAL)) {
      if (m[0][0] !== '"') continue;
      const literal = m[0].startsWith('"""') ? m[0].slice(3, -3) : m[0].slice(1, -1);
      if (named(literal.replace(/\\(.)/g, '$1'))) { found.push(f); break; }
    }
  }
  return found;
}

// The sources whose code (not its comments) holds a word, in the order of nodes: what \bword\b finds in each of them.
let wordIndex = null;
function holding(word) {
  if (!/^\w+$/.test(word)) { const re = new RegExp(`\\b${word}\\b`); return nodes.filter(c => re.test(codeText(c))); }
  if (!wordIndex) {
    wordIndex = new Map();
    for (const c of nodes) for (const w of new Set(codeText(c).match(/\w+/g))) { const at = wordIndex.get(w); if (at) at.push(c); else wordIndex.set(w, [c]); }
  }
  return wordIndex.get(word) ?? [];
}

const sinceCache = new Map();
function since(commit) {
  if (sinceCache.has(commit)) return sinceCache.get(commit);
  // sources: the changed Java sources; scans: the source-scanning tests due; resources: the other changed files.
  const r = { seeds: new Map(), full: [], notes: [], gametest: null, campaign: null, files: 0, sources: new Set(), scans: new Set(), resources: [], users: new Map() };
  const seed = (node, why) => { if (!r.seeds.has(node)) r.seeds.set(node, why); };
  const pending = []; // [constant name, holder file, the types that declare it] whose value changed
  // Against the working tree, as compiled: uncommitted edits and new files count too.
  const changed = range ? git('diff', '--name-only', '--no-renames', ...range).split('\n').filter(Boolean)
    : [...new Set([...git('diff', '--name-only', '--no-renames', commit).split('\n'),
      ...git('ls-files', '--others', '--exclude-standard', 'src').split('\n')].filter(Boolean))];
  r.files = changed.length;
  const sources = changed.filter(f => { const m = f.match(/^src\/([^/]+)\/java\/.*\.java$/); return m && SETS.includes(m[1]); });
  const earlier = showAll(commit, sources), later = range ? showAll(range[1], sources) : null;
  for (const f of changed) {
    if (campaignInputs.some(re => re.test(f))) r.campaign ??= `${f} changed`;
    if (IGNORED.test(f)) continue;
    if (FULL.test(f)) { r.full.push(`${f} changed`); continue; }
    if (f === 'build.gradle') { r.notes.push('build.gradle changed: no test selected for it (owner, 2026-11-10)'); continue; }
    if (f === 'gradle.properties') {
      const diff = git('diff', '-U0', ...(range ?? [commit]), '--', f).split('\n').filter(l => /^[+-][^+-]/.test(l));
      if (diff.some(l => !/^[+-]\s*mod_version\s*=/.test(l))) r.notes.push('gradle.properties changed beyond mod_version: no test selected for it (owner, 2026-11-16)');
      continue;
    }
    if (/^src\/(main\/resources\/(data|META-INF)|main\/templates|fluidGameTest)\//.test(f)) r.gametest ??= `${f} changed`;
    const java = f.match(/^src\/([^/]+)\/java\/.*\.java$/);
    if (java) {
      if (!SETS.includes(java[1])) { r.notes.push(`${f}: source set ${java[1]} has no tests`); continue; }
      seed(f, 'changed');
      r.sources.add(f);
      // This gate walks Java sources on disk, so its loaded classes omit what it checks.
      if (/^src\/(?:main\/java\/com\/wormzjl\/icheme\/(?:science|runtime)|test\/java\/com\/wormzjl\/icheme\/fluid\/benchmark)\//.test(f)) {
        seed('src/test/java/com/wormzjl/icheme/science/fluid/DeterministicMathSourceTest.java', `scans ${f}`);
        r.scans.add('src/test/java/com/wormzjl/icheme/science/fluid/DeterministicMathSourceTest.java');
      }
      if (java[1] === 'fluidGameTest' || (java[1] === 'main' && !f.includes('/client/'))) r.gametest ??= `${f} changed`;
      const before = earlier.get(f), after = later ? later.get(f) : sourceText(f);
      for (const [name, types] of changedConstants(f, before, after)) pending.push([name, f, types]);
      continue;
    }
    const hits = readersOf(f);
    for (const h of hits) seed(h, `reads ${f}`);
    r.resources.push(f);
    if (!hits.size) {
      const test = /^src\/(test|fluidGameTest)\//.test(f);
      const exists = p => range ? gitOk('cat-file', '-e', `${range[1]}:${p}`) : fs.existsSync(path.join(root, p));
      // A deleted test resource that no class names now: every class that read it was changed or deleted with it.
      // Its readers at the commit show which; those left run, and the full suite only when none is found.
      const old = test && !exists(f) ? readersAt(commit, f) : [];
      if (old.length) {
        const left = old.filter(exists);
        for (const n of left) seed(n, `read ${f}, deleted`);
        r.notes.push(`${f} deleted: read at ${commit.slice(0, 10)} by ${old.map(n => n.slice(n.lastIndexOf('/') + 1, -5)).join(', ')}; ${left.length ? `${left.length} left, selected` : 'none left'}`);
      } else if (test) r.full.push(`${f}: a test resource that no class names`);
      else r.notes.push(`${f}: no class names it`);
    }
  }
  // javac copies a compile-time constant into the classes that use it, which then never load its holder: a file that
  // names a constant whose value changed changed too, and so do its own constants that are built from it.
  const done = new Set();
  while (pending.length) {
    const [name, holder, types] = pending.pop();
    if (done.has(holder + '#' + name)) continue;
    done.add(holder + '#' + name);
    // A user names the constant's declaring type: Type.NAME, a static import, or extends/implements it.
    if (!types.length) types.push(holder.slice(holder.lastIndexOf('/') + 1, -5));
    const t = `(?:${types.join('|')})`;
    const word = new RegExp(`\\b${name}\\b`);
    const use = new RegExp(`\\b${t}\\s*\\.\\s*(?:${name}\\b|\\*)|\\b(?:extends|implements)\\s+[\\w.,\\s<>]*\\b${t}\\b`);
    // A user's code, not its comments: a comment makes javac copy nothing. (Until 2026-12-01 the raw text counted:
    // MachineDuty's javadoc naming NetworkProtocol.VERSION picked 111 test classes of one batch for nothing.)
    for (const c of holding(name)) {
      if (c === holder || !use.test(codeText(c))) continue;
      const user = `uses ${holder.slice(holder.lastIndexOf('/') + 1, -5)}.${name}, a changed constant`;
      seed(c, user);
      r.users.set(c, user);
      for (const [n, own] of constantTypes.get(c) ?? []) if (word.test(written(sourceText(c), n))) pending.push([n, c, [...own]]);
    }
  }
  sinceCache.set(commit, r);
  return r;
}

// ---- selection -------------------------------------------------------------------------------------------------------
const opt = name => { const i = rest.indexOf(name); return i >= 0 ? rest[i + 1] : null; };
const replay = opt('--since');
range = replay?.includes('..') ? replay.split('..') : null;
const base = replay ? git('rev-parse', range ? range[0] : replay).trim() : git('merge-base', 'HEAD', 'main').trim();
const fromBase = since(base);
for (const f of fromBase.full) emit(`FULL ${f}`);
for (const n of fromBase.notes) emit(`NOTE ${n}`);
const ancestor = new Map();
const isAncestor = c => { if (!ancestor.has(c)) ancestor.set(c, gitOk('merge-base', '--is-ancestor', c, 'HEAD')); return ancestor.get(c); };
const explainName = opt('--explain');
const chosen = new Map([...new Set([...tests.values()].map(t => t.task))].map(k => [k, []]));
const why = new Map();
let unrecorded = 0, onlyLoaded = 0;

// ---- method-level selection (README.md, "Method-level selection") ------------------------------------------------
// --methods closure (the default): a test class runs when a method it ran changed, or a method that a class before it in
// its JVM ran in a class it reaches; prior: any method the classes before it in its JVM ran; own: only its own; off: by
// class files, as before version 2.
const methodsMode = opt('--methods') ?? 'closure';
if (!['prior', 'closure', 'own', 'off'].includes(methodsMode)) { console.error('--methods prior|closure|own|off'); process.exit(2); }
let described = null, fold = null, nowTable = null;
const describedNow = () => { if (!described) { described = scan(root, SETS); fold = folder(described); } return described; };
const classOfKey = key => key.slice(0, key.indexOf('.'));
const nodeOfClass = cls => classes.get(PREFIX + cls)?.node;
// What one recorded method reaches beyond its own code: the strings and classes of the lambdas it creates.
const reach = new Map();
const reachOf = key => {
  if (reach.has(key)) return reach.get(key);
  const strings = new Set(), refs = new Set(), seenKeys = new Set();
  const visit = k => { if (seenKeys.has(k)) return; seenKeys.add(k); const m = describedNow().methods.get(k); if (!m) return; m.strings.forEach(s => strings.add(s)); m.refs.forEach(r => refs.add(r)); m.lambdas.forEach(visit); };
  visit(key);
  const r = { strings: [...strings], refs: [...refs] };
  reach.set(key, r);
  return r;
};
let bySource = null;
const methodsOf = node => { if (!bySource) { bySource = new Map(); for (const k of describedNow().methods.keys()) { const n = nodeOfClass(classOfKey(k)); if (!bySource.has(n)) bySource.set(n, []); bySource.get(n).push(k); } } return bySource.get(node) ?? []; };
const supersOf = new Map();
const withSupers = cls => {
  if (supersOf.has(cls)) return supersOf.get(cls);
  const out = new Set([cls]); supersOf.set(cls, out);
  for (const s of describedNow().supers.get(cls) ?? []) for (const x of withSupers(s)) out.add(x);
  return out;
};

// ---- digest tables: what every method was at a commit ----------------------------------------------------------------
// A table is good for the Java sources it was made of, not for a commit's name: each is known by the blobs of its
// sources. The lane's tables are named by their commit; every select keeps one of the working tree it judged
// (src-<hash of its blobs>), so the state a thread passed at has a table when the thread asks what changed since.
const JAVA_DIRS = SETS.map(s => `src/${s}/java`);
const TABLES_KEPT = 40; // src- tables, newest first
const blobsKnown = new Map();
function blobsAt(commit) {
  if (!blobsKnown.has(commit)) {
    let text = null;
    try { text = git('ls-tree', '-r', commit, '--', ...JAVA_DIRS); } catch { /* a commit that is gone */ }
    blobsKnown.set(commit, text === null ? null : new Map(text.split('\n').filter(l => l.endsWith('.java')).map(l => { const [head, file] = l.split('\t'); return [file, head.split(' ')[2]]; })));
  }
  return blobsKnown.get(commit);
}
function blobsNow() {
  const blobs = new Map(blobsAt(git('rev-parse', 'HEAD').trim()));
  const edited = [...new Set([...git('diff', '--name-only', '--no-renames', 'HEAD', '--', ...JAVA_DIRS).split('\n'),
    ...git('ls-files', '--others', '--exclude-standard', '--', ...JAVA_DIRS).split('\n')])].filter(f => f.endsWith('.java'));
  const there = edited.filter(f => fs.existsSync(path.join(root, f)));
  for (const f of edited) blobs.delete(f);
  if (there.length) {
    const ids = execFileSync('git', ['hash-object', '--stdin-paths'], { cwd: root, input: there.join('\n') + '\n', encoding: 'utf8', stdio: ['pipe', 'pipe', 'ignore'] }).trim().split(/\r?\n/);
    there.forEach((f, i) => blobs.set(f, ids[i]));
  }
  return blobs;
}
const blobsHash = blobs => crypto.createHash('sha1').update([...blobs].sort((a, b) => a[0] < b[0] ? -1 : 1).map(e => e.join(' ')).join('\n')).digest('hex');
const tables = new Map();
const tableOf = file => { if (!tables.has(file)) tables.set(file, readGz(file)); return tables.get(file); };
const srcFile = hash => path.join(tablesDir, `src-${hash}.json.gz`);
// Every table kept: its file and the blobs it was made of, those of the wanted commit's line first.
function keptTables() {
  if (!fs.existsSync(tablesDir)) return [];
  return fs.readdirSync(tablesDir).filter(f => f.endsWith('.json.gz')).map(f => ({ file: path.join(tablesDir, f), commit: f.match(/^([0-9a-f]{40})\./)?.[1], at: fs.statSync(path.join(tablesDir, f)).mtimeMs }))
    .sort((a, b) => b.at - a.at).map(t => ({ ...t, blobs: () => t.commit ? blobsAt(t.commit) : (t.known ??= new Map(Object.entries(tableOf(t.file).blobs ?? {}))) }));
}
let kept = null;
const same = (a, b) => a && b && a.size === b.size && [...a].every(([f, id]) => b.get(f) === id);
// The exact table of a commit, or null.
function tableAt(commit) {
  if (fs.existsSync(tableFile(commit))) return tableOf(tableFile(commit));
  const blobs = blobsAt(commit);
  if (!blobs) return null;
  if (fs.existsSync(srcFile(blobsHash(blobs)))) return tableOf(srcFile(blobsHash(blobs)));
  kept ??= keptTables();
  const twin = kept.find(t => t.commit && same(blobsAt(t.commit), blobs));
  return twin ? tableOf(twin.file) : null;
}
// The digests the changes are judged against: those of the working tree's classes, or of B for --since A..B.
const later = () => range ? tableAt(git('rev-parse', range[1]).trim()) : (nowTable ??= storedTable(describedNow()));
// Whether a source is newer than every class compiled of its source set: the classes are not the working tree's.
const staleSet = () => SETS.find(set => {
  const newest = (dir, end) => { let t = 0; for (const e of fs.readdirSync(dir, { withFileTypes: true, recursive: true })) if (e.name.endsWith(end)) t = Math.max(t, fs.statSync(path.join(e.parentPath ?? e.path, e.name)).mtimeMs); return t; };
  return newest(path.join(root, `src/${set}/java`), '.java') > newest(path.join(root, 'build/classes/java', set), '.class');
});
function keepTable() {
  const stale = staleSet();
  if (stale) { emit(`NOTE src/${stale}/java has a source newer than its classes: run testClasses compileFluidGameTestJava first, or the selection judges old code`); return; }
  const blobs = blobsNow(), file = srcFile(blobsHash(blobs));
  if (fs.existsSync(file)) { fs.utimesSync(file, new Date(), new Date()); return; }
  writeGz(file, { ...later(), blobs: Object.fromEntries(blobs) });
  const old = fs.readdirSync(tablesDir).filter(f => /^src-[0-9a-f]{40}\.json\.gz$/.test(f)).map(f => path.join(tablesDir, f)).map(f => [f, fs.statSync(f).mtimeMs]).sort((a, b) => b[1] - a[1]);
  for (const [f] of old.slice(TABLES_KEPT)) fs.rmSync(f, { force: true });
}

// ---- which methods read a file ---------------------------------------------------------------------------------------
// A method reads the file its string names, whole or by a pattern ("lang/\u0001.json"). A string that names a folder
// reads the file only where the class goes through the folder (methods.mjs, walks) or names no file at all, so that the
// name must come from elsewhere: a class with Path.of("src/main/resources") and "sounds.json" reads sounds.json. The
// method that goes through the folder says how far: the folders and the endings (".java") it names bound what it reads.
const FILE_NAME = /^[^\s]*\.[A-Za-z][A-Za-z0-9]{1,5}$/;
let byOuter = null;
let parts = null; // every folder and file name under src
const pathParts = () => parts ??= new Set(git('ls-files', 'src').split('\n').flatMap(f => f.split('/')));
const bounds = new Map(); // a method that goes through folders -> the endings and the folders it names
const goesTo = (key, file) => {
  if (!bounds.has(key)) bounds.set(key, boundsOf(key));
  const { ends, named } = bounds.get(key);
  return (!ends.length || ends.some(e => file.endsWith(e))) && (!named.length || named.some(s => `/${file}/`.includes(`/${s}/`)));
};
const boundsOf = key => {
  const strings = reachOf(fold(key)[0]).strings.map(s => s.replace(/\\/g, '/')), ends = strings.filter(s => /^\.[a-z0-9]{1,6}$/.test(s));
  const named = strings.map(s => s.replace(/^\.?\/|\/$/g, '')).filter(s => s && !/\s/.test(s) && s.split('/').every(x => pathParts().has(x)));
  return { ends, named };
};
const outers = () => {
  if (byOuter) return byOuter;
  byOuter = new Map();
  for (const [key, m] of describedNow().methods) {
    const o = classOfKey(key).split('$')[0];
    if (!byOuter.has(o)) byOuter.set(o, { methods: [], files: false, walks: [] });
    const c = byOuter.get(o);
    const paths = m.strings.filter(s => s.length < 200 && !/\s/.test(s) && /[/.]/.test(s));
    if (paths.length) c.methods.push([key, paths]);
    if (paths.some(s => FILE_NAME.test(s))) c.files = true;
    if (m.walks) c.walks.push(key);
  }
  return byOuter;
};
// Whether a method that names a folder hands it to one that goes through it: the same one, one of its class that it calls,
// or any of its class where a field holds the folder.
const led = new Map();
const leads = (from, to) => { const id = from + ' ' + to; if (!led.has(id)) led.set(id, leadsTo(from, to)); return led.get(id); };
const leadsTo = (from, to) => {
  if (/\.<(cl)?init>/.test(from)) return true;
  const outer = classOfKey(from).split('$')[0], goal = new Set([to, ...fold(to)]), seen = new Set(), todo = [from, ...fold(from)];
  while (todo.length) {
    const k = todo.pop(), m = describedNow().methods.get(k);
    if (goal.has(k)) return true;
    if (!m || seen.has(k)) continue;
    seen.add(k);
    todo.push(...m.lambdas, ...m.calls.filter(x => classOfKey(x).split('$')[0] === outer));
  }
  return false;
};
// Every string that can name a file, once: read as a path, with the methods that hold it.
let pathStrings = null;
const named = () => {
  if (pathStrings) return pathStrings;
  pathStrings = new Map();
  for (const [, c] of outers()) for (const [key, paths] of c.methods) for (const raw of paths) {
    if (!pathStrings.has(raw)) {
      const s = raw.replace(/\\/g, '/').replace(/^\.?\//, '').replace(/%s/g, '\u0001');
      const hole = s.includes('\u0001'), slash = s.includes('/');
      const type = s.length < 3 || !/[A-Za-z]/.test(s) ? null : s.endsWith('/\u0001') ? 'under' : hole ? !slash ? FILE_NAME.test(s) ? 'name' : null : /[A-Za-z]{2}/.test(s) ? 'pattern' : null
        : !slash ? 'bare' : FILE_NAME.test(s) ? 'path' : 'folder';
      pathStrings.set(raw, { s, type, holders: [] });
    }
    pathStrings.get(raw).holders.push([key, c]);
  }
  for (const [raw, x] of pathStrings) if (!x.type) pathStrings.delete(raw);
  return pathStrings;
};
const readersOfFile = new Map();
function readerMethods(file) {
  if (readersOfFile.has(file)) return readersOfFile.get(file);
  // The file's path and its ends ("lang/en_us.json"); the folders each of them starts with; the folder part of each.
  const tails = new Set(), under = new Set(), beside = new Set();
  for (const f of [file, file.replace(/^src\/[^/]+\/resources\//, '')]) { const s = f.split('/'); for (let i = 0; i < s.length; i++) tails.add(s.slice(i).join('/')); }
  for (const t of tails) for (let i = t.indexOf('/'); i > 0; i = t.indexOf('/', i + 1)) under.add(t.slice(0, i + 1));
  for (const t of tails) if (t.includes('/')) beside.add(t.slice(0, t.lastIndexOf('/') + 1));
  const base = file.slice(file.lastIndexOf('/') + 1);
  const found = new Set(), folders = new Set(), roots = new Set(), names = [];
  const add = (set, key) => { for (const k of fold(key)) set.add(k); set.add(key); };
  for (const { s, type, holders } of named().values()) {
    // 'file' | 'folder' | 'sibling' | 'name' (name + ".png": only with a folder of the class) | null
    const k = type === 'bare' ? s === base ? 'file' : null
      : type === 'under' ? under.has(s.slice(0, -1)) ? 'folder' : null
      : type === 'name' ? pathPattern(s).test(base) ? 'name' : null
      : type === 'pattern' ? [...tails].some(t => pathPattern(s).test(t)) ? 'file' : null
      : tails.has(s) ? 'file'
      : type === 'path' ? beside.has(s.slice(0, s.lastIndexOf('/') + 1)) ? 'sibling' : null
      : under.has(s.endsWith('/') ? s : s + '/') ? 'folder' : null;
    if (!k) continue;
    for (const [key, c] of holders) {
      if (k === 'folder') roots.add(c);
      if (k === 'name') names.push([key, c]);
      else if (k === 'file' || k === 'folder' && !c.walks.length && !c.files) add(found, key);
      else { for (const w of c.walks) if (goesTo(w, file) && leads(key, w)) add(found, w); if (k === 'folder') add(folders, key); }
    }
  }
  for (const [key, c] of names) if (roots.has(c)) add(found, key);
  for (const node of readerNodes(file, !found.size)) for (const key of methodsOf(node)) add(found, key);
  // Nobody names the file or goes to it: who names its folder is all that is known.
  let readers = found.size ? found : folders;
  // A source counts for the tests that scan it; DeterministicMathSourceTest has its own rule (since, scans).
  if (/^src\/main\/java\//.test(file)) readers = new Set([...readers].filter(k => { const n = nodeOfClass(classOfKey(k)); return n?.startsWith('src/test/') && !n.endsWith('/DeterministicMathSourceTest.java'); }));
  readersOfFile.set(file, readers);
  return readers;
}
// The code that names each key of a language file. The strings are those of the classes as compiled now, the keys those
// of the file as it is now, so one answer serves every commit.
let textStrings = null;
const textNames = new Map(); // language file -> key -> evidence
function namesOf(file, text) {
  if (!textStrings) {
    const holders = new Map(), strings = new Map();
    for (const [key, m] of describedNow().methods) {
      const mine = nodeOfClass(classOfKey(key))?.startsWith('src/main/');
      for (const x of m.strings) { if (x.length > 160) continue; if (!holders.has(x)) holders.set(x, new Set()); for (const k of fold(key)) holders.get(x).add(k); strings.set(x, strings.get(x) || !!mine); }
    }
    textStrings = { holders, strings };
  }
  if (!textNames.has(file)) {
    const { holders, strings } = textStrings, names = namer(strings, new Set(Object.keys(JSON.parse(text || '{}')))), known = new Map();
    textNames.set(file, key => { if (!known.has(key)) known.set(key, names(key).map(e => ({ how: e.how, all: e.all.map(x => holders.get(x) ?? new Set()) }))); return known.get(key); });
  }
  return textNames.get(file);
}
const patterns = new Map();
const pathPattern = s => { if (!patterns.has(s)) patterns.set(s, new RegExp('^' + s.split('\u0001').map(x => x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('.*') + '$')); return patterns.get(s); };
const wholeTexts = lines('./text-whole.txt');

// ---- what a change since a commit reaches, method by method ----------------------------------------------------------
// The methods of a source that stand on a line that differs from the commit's, or null where the difference is not one
// of method bodies and new lines alone (a field's type, a signature): then every method of the source may differ.
function linesChanged(commit, file) {
  const diff = git('diff', '-U0', '--no-renames', ...(range ? [commit, range[1]] : [commit]), '--', file).split('\n');
  const text = (range ? showAll(range[1], [file]).get(file) : sourceText(file)).split(/\r?\n/);
  const idle = l => /^\s*(\/\/.*|\/?\*.*|import\s.*|[{}\s]*)$/.test(l); // a comment line, an import, a bracket: no code of its own
  const mine = methodsOf(file).map(k => [k, describedNow().methods.get(k)]).filter(([, m]) => m.lines.length);
  const spans = mine.map(([k, m]) => ({ k, first: m.lines[0], last: m.lines.at(-1), init: /\.<(cl)?init>/.test(k), lines: new Set(m.lines) }));
  const at = n => spans.filter(s => s.init ? s.lines.has(n) : n >= s.first && n <= s.last);
  const methods = new Set(), removed = [];
  for (let i = 0; i < diff.length; i++) {
    const h = diff[i].match(/^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@/);
    if (!h) continue;
    const start = +h[1], count = h[2] === undefined ? 1 : +h[2], gone = [];
    for (let j = i + 1; j < diff.length && /^[-+\\]/.test(diff[j]); j++) if (diff[j][0] === '-' && !idle(diff[j].slice(1))) gone.push(diff[j].slice(1));
    removed.push(...gone);
    let covered = false, bare = false;
    for (let n = start; n < start + count; n++) {
      if (idle(text[n - 1] ?? '')) continue;
      const on = at(n);
      if (on.length) covered = true; else bare = true;
      for (const s of on) methods.add(s.k);
    }
    // Lines taken out and none put in: the methods around the place.
    if (!count && gone.length) for (const s of at(start)) if (at(start + 1).includes(s)) { methods.add(s.k); covered = true; }
    if (gone.length && (bare || !covered)) return null;
  }
  const f = new Set([...methods].flatMap(fold));
  return { methods: f, gone: key => removed.some(l => l.includes(key.slice(key.indexOf('.') + 1, key.indexOf('(')) + '(')) };
}
const contexts = new Map();
function context(commit) {
  if (contexts.has(commit)) return contexts.get(commit);
  const after = later();
  if (!after) { contexts.set(commit, null); return null; }
  const s = since(commit), now = describedNow(), exact = tableAt(commit);
  const touched = new Set([...s.sources, ...s.users.keys()]); // sources whose code can differ from the commit's
  const byLines = new Map();
  let baseOf, note = null; // source file -> the table that holds the commit's digests of it, or null: not known
  if (exact) baseOf = () => exact;
  else {
    // No table of these sources. A source's digests are the same in every state that has the same text of it, so each
    // touched source takes them from any table made of that text.
    const blobs = blobsAt(commit) ?? new Map(), holder = new Map();
    kept ??= keptTables();
    let left = [...touched].filter(f => blobs.has(f));
    for (const t of kept) {
      if (!left.length) break;
      const theirs = t.blobs();
      if (!theirs) continue;
      const got = left.filter(f => theirs.get(f) === blobs.get(f));
      if (!got.length) continue;
      const table = tableOf(t.file);
      for (const f of got) holder.set(f, table);
      left = left.filter(f => !holder.has(f));
    }
    // A source no table holds as it was: the methods on the lines that differ, by the line tables of the classes.
    for (const f of left) byLines.set(f, linesChanged(commit, f));
    const whole = left.filter(f => !byLines.get(f));
    if (left.length) note = `no digest table holds ${left.length} source(s) as at ${commit.slice(0, 10)}: judged by their changed lines${whole.length ? `, and as changed throughout: ${whole.map(f => f.slice(f.lastIndexOf('/') + 1, -5)).slice(0, 8).join(', ')}` : ''}`;
    baseOf = f => holder.get(f) ?? null;
  }
  const changedKnown = new Map();
  // The source file of a class, also of one that is gone.
  const fileOf = cls => nodeOfClass(cls) ?? JAVA_DIRS.map(d => `${d}/${PREFIX}${cls.split('$')[0]}.java`).find(f => s.sources.has(f));
  const changed = key => { // why a method is another one than at the commit, or null
    if (changedKnown.has(key)) return changedKnown.get(key);
    const file = fileOf(classOfKey(key)), h = keyHash(key), b = after.methods[h];
    let reason = null;
    const base = exact ?? (file && touched.has(file) ? baseOf(file) : undefined);
    if (base) { const a = base.methods[h]; if (a !== b) reason = a === undefined ? 'new' : b === undefined ? 'removed' : 'changed'; }
    else if (base === null) {
      const l = byLines.get(file);
      if (!l) reason = 'its source changed, no digest of the earlier one';
      else if (l.methods.has(key)) reason = 'changed (by its lines)';
      else if (b === undefined && l.gone(key)) reason = 'removed';
    }
    changedKnown.set(key, reason);
    return reason;
  };
  // The classes whose form (methods.mjs) changed; by the shape, which holds more, where the earlier table has no form.
  const forms = new Map();
  for (const cls of new Set([...Object.keys(after.shapes), ...(exact ? Object.keys(exact.shapes) : [])])) {
    const file = fileOf(cls), base = exact ?? (file && touched.has(file) ? baseOf(file) : undefined);
    if (!base) continue;
    const by = base.forms && after.forms ? 'forms' : 'shapes';
    if (base[by][cls] !== after[by][cls]) forms.set(cls, 'changed its supertypes, fields or overriding methods');
  }
  // Files read: the resources, and the sources that a test reads as text.
  const files = [], read = new Map(); // read: method -> the first changed file it reads, but for the language files
  for (const f of [...s.resources, ...s.sources]) {
    if (s.sources.has(f) && !f.startsWith('src/main/')) continue;
    const readers = readerMethods(f);
    const before = LANGUAGE.test(f) ? showAll(commit, [f]).get(f) : null, text = before === null ? null : range ? showAll(range[1], [f]).get(f) : fs.existsSync(path.join(root, f)) ? fs.readFileSync(path.join(root, f), 'utf8') : '';
    const keys = before === null ? null : changedKeys(before, text);
    if (!keys) { for (const k of readers) if (!read.has(k)) read.set(k, f); continue; }
    files.push({ f, readers, keys: keys.map(key => ({ key, evidence: namesOf(f, text)(key) })) });
  }
  const c = { commit, s, changed, forms, files, read, note };
  contexts.set(commit, c);
  return c;
}
// Why a test class that ran the methods ids runs again, or null. verb: how it comes to them.
function judge(c, ids, own, verb) {
  const at = k => own.has(k) ? '' : 'before it in its JVM: ';
  for (const k of ids) { const why = c.changed(k); if (why) return `${at(k)}${verb} ${k}: ${why}`; }
  if (c.forms.size) {
    const seen = new Set();
    for (const k of ids) { const cls = classOfKey(k); if (seen.has(cls)) continue; seen.add(cls); for (const x of withSupers(cls)) if (c.forms.has(x)) return `${at(k)}${verb} ${k}: ${x} ${c.forms.get(x)}`; }
  }
  if (c.read.size) for (const k of ids) { const f = c.read.get(k); if (f) return `${at(k)}${verb} ${k}: reads ${f}`; }
  for (const { f, readers, keys } of c.files) {
    // Before the readers: a test that checks every language may name en_us.json only and list the folder for the others.
    const whole = ids.find(k => wholeTexts.some(w => k.startsWith(w + '(')));
    if (whole) return `${verb} ${whole}: checks every line of ${f}`;
    const reader = ids.find(k => readers.has(k));
    if (!reader) continue;
    const has = new Set(ids);
    const runs = set => { if (set.size < has.size) { for (const k of set) if (has.has(k)) return true; } else for (const k of has) if (set.has(k)) return true; return false; };
    for (const { key, evidence } of keys) for (const e of evidence) if (e.all.every(runs)) return `reads the text ${key} of ${f} (names it by ${e.how})`;
  }
  return null;
}
// The methods a test class with no record can call, by its code: a call reaches the method it names, up in a supertype
// and down in every override; a class whose members are named runs its initializer; a class made that extends or
// implements a type outside the mod can have any of its methods called.
const reachable = fqn => {
  const now = describedNow(), outer = short(fqn.replace(/\./g, '/'));
  const seen = new Set(), todo = [], opened = new Set();
  const visit = k => { if (now.methods.has(k) && !seen.has(k)) { seen.add(k); todo.push(k); } };
  const down = (cls, sig, done) => { if (done.has(cls)) return; done.add(cls); visit(`${cls}.${sig}`); for (const x of now.subs.get(cls) ?? []) down(x, sig, done); };
  for (const cls of now.byClass.keys()) if (cls.split('$')[0] === outer) for (const x of withSupers(cls)) for (const k of now.byClass.get(x) ?? []) visit(k);
  while (todo.length) {
    const k = todo.pop(), m = now.methods.get(k);
    m.lambdas.forEach(visit);
    for (const t of m.touch) for (const x of withSupers(t)) visit(`${x}.<clinit>()V`);
    for (const call of m.calls) {
      const dot = call.indexOf('.'), cls = call.slice(0, dot), sig = call.slice(dot + 1);
      if (sig.startsWith('<init>')) {
        visit(call);
        for (const x of withSupers(cls)) if (now.outside.has(cls) && !opened.has(x)) { opened.add(x); for (const y of now.byClass.get(x) ?? []) visit(y); }
      } else { const done = new Set(); for (const x of withSupers(cls)) visit(`${x}.${sig}`); down(cls, sig, done); }
    }
  }
  return new Set([...seen].flatMap(fold));
};
// A record older than the commit asked about (--since) lacks what its test runs since then: the methods that new or
// changed code of its run calls. They are followed by their calls, through every method that is new or changed since the
// record; a method that stands as recorded is taken and not followed.
const grown = new Map(); // record commit -> method -> its callees that count
function catchUp(recorded, fqn, own) {
  const then = tableAt(recorded);
  if (!then) return own;
  if (!grown.has(recorded)) grown.set(recorded, new Map());
  const memo = grown.get(recorded), now = describedNow(), table = later();
  const moved = k => then.methods[keyHash(k)] !== table.methods[keyHash(k)];
  const callees = k => {
    if (memo.has(k)) return memo.get(k);
    const found = new Set(), take = x => { if (now.methods.has(x)) found.add(x); };
    const m = now.methods.get(k);
    m.lambdas.forEach(take);
    for (const t of m.touch) take(`${t}.<clinit>()V`);
    for (const call of m.calls) {
      const dot = call.indexOf('.'), sig = call.slice(dot + 1), seen = new Set();
      const down = cls => { if (seen.has(cls)) return; seen.add(cls); take(`${cls}.${sig}`); if (!sig.startsWith('<')) (now.subs.get(cls) ?? []).forEach(down); };
      for (const x of sig.startsWith('<') ? [call.slice(0, dot)] : withSupers(call.slice(0, dot))) take(`${x}.${sig}`);
      down(call.slice(0, dot));
    }
    const r = [...found];
    memo.set(k, r);
    return r;
  };
  const all = new Set(own), outer = short(fqn.replace(/\./g, '/'));
  const todo = [...own].filter(k => now.methods.has(k) && moved(k));
  for (const [cls, keys] of now.byClass) if (cls.split('$')[0] === outer) for (const k of keys) if (!all.has(k) && moved(k)) { all.add(k); todo.push(k); }
  while (todo.length) for (const k of callees(todo.pop())) if (!all.has(k)) { all.add(k); if (moved(k)) todo.push(k); }
  return new Set([...all].flatMap(k => now.methods.has(k) ? fold(k) : [k]));
}
let byMethods = 0, byFiles = 0, byCalls = 0;
// What changed since a commit is worked out once per commit the records were made at, and the records of a branch come
// from tens of them. The lane's select shares those commits out: --judge <commits> makes this process judge only the
// test classes recorded at them and print its reasons and counts, which the first process adds to its own.
const recordOf = fqn => (map.tests[fqn] ?? []).find(e => isAncestor(e.commit));
const judged = opt('--judge')?.split(',');
const JUDGES = 6; // processes, this one included
const helpers = [];
let mine = judged && new Set(judged);
if (!judged && !replay && methodsMode !== 'off') {
  const load = new Map();
  for (const fqn of tests.keys()) { const c = recordOf(fqn)?.commit; if (c) load.set(c, (load.get(c) ?? 0) + 1); }
  // A commit costs about as much as judging 150 test classes against it.
  const shares = Array.from({ length: Math.min(JUDGES, load.size) }, () => ({ cost: 0, commits: [] }));
  for (const [c, n] of [...load].sort((a, b) => b[1] - a[1])) { const s = shares.reduce((x, y) => y.cost < x.cost ? y : x); s.commits.push(c); s.cost += 150 + n; }
  if (shares.length > 1) {
    mine = new Set(shares[0].commits);
    for (const s of shares.slice(1)) {
      const child = spawn(process.execPath, [fileURLToPath(import.meta.url), 'select', '--methods', methodsMode, '--judge', s.commits.join(',')], { stdio: ['ignore', 'pipe', 'inherit'] });
      const text = [];
      child.stdout.on('data', d => text.push(d));
      helpers.push(new Promise((done, fail) => { child.on('error', fail); child.on('close', code => code ? fail(new Error(`a judging process ended with ${code}`)) : done(JSON.parse(Buffer.concat(text).toString('utf8')))); }));
    }
  }
}
const verdicts = new Map(); // test class -> why it runs
for (const [fqn, t] of tests) {
  const record = recordOf(fqn);
  if (mine && (record ? !mine.has(record.commit) : judged)) continue;
  const found = unpack(record);
  const entry = found && replay ? { ...found, commit: base } : found;
  let reason = null;
  // With --since the class passed at that commit, so one with no record of its methods is judged by its code; the lane,
  // which knows of no pass of such a class, runs it.
  const c = methodsMode === 'off' ? null : entry?.methods ? context(entry.commit) : replay ? context(base) : null;
  if (c) {
    const s = c.s;
    if (s.full.length) reason = `since ${c.commit.slice(0, 10)}: ${s.full[0]}`;
    else if (s.sources.has(t.node)) reason = 'its source: changed';
    else if (s.scans.has(t.node)) reason = `its source: ${s.seeds.get(t.node)}`;
    else if (!entry?.methods) reason = judge(c, [...reachable(fqn)], { has: () => true }, 'can call');
    else {
      let own = new Set(entry.methods.map(i => map.methods[i]));
      if (replay) own = catchUp(found.commit, fqn, own);
      let ids = [...own];
      if (methodsMode === 'prior') ids.push(...entry.prior.map(i => map.methods[i]));
      // closure: the methods of earlier windows in its JVM whose class it reaches, transitively: its own methods' classes,
      // the classes their code names and those classes' supertypes, then the same for each method of an earlier window
      // so reached. A static initializer or a lazily built cache that it reads through a class it names counts; code
      // of a class it never reaches does not.
      if (methodsMode === 'closure') {
        const reached = new Set();
        const reachClass = x => { for (const y of withSupers(x)) reached.add(y); };
        for (const k of own) { reachClass(classOfKey(k)); reachOf(k).refs.forEach(reachClass); }
        let pending = entry.prior.map(i => map.methods[i]), grew = true;
        while (grew) {
          grew = false;
          const rest = [];
          for (const k of pending) {
            if (!reached.has(classOfKey(k))) { rest.push(k); continue; }
            ids.push(k); reachClass(classOfKey(k)); reachOf(k).refs.forEach(reachClass); grew = true;
          }
          pending = rest;
        }
      }
      reason = judge(c, ids, own, 'runs');
    }
    if (entry?.methods) byMethods++; else byCalls++;
  }
  else if (!entry) { reason = 'no load set recorded on this line of commits'; unrecorded++; }
  else {
    byFiles++;
    const s = since(entry.commit);
    if (s.full.length) reason = `since ${entry.commit.slice(0, 10)}: ${s.full[0]}`;
    else if (s.seeds.has(t.node)) reason = `its source: ${s.seeds.get(t.node)}`;
    else {
      const hits = entry.files.map(i => map.files[i]).filter(f => s.seeds.has(f));
      if (hits.length) {
        reason = `loads ${hits[0]}: ${s.seeds.get(hits[0])}`;
        // Counted, not used: the class runs. A file that was loaded and never initialized ran no code in this test.
        if (entry.init) { const ran = new Set(entry.init.map(i => map.files[i])); if (!hits.some(f => ran.has(f))) { onlyLoaded++; reason += ' (loaded, never initialized)'; } }
      }
    }
  }
  if (reason) verdicts.set(fqn, reason);
}
const contextNotes = new Map([...contexts].filter(([, c]) => c?.note).map(([commit, c]) => [commit, c.note]));
if (judged) {
  fs.writeSync(1, JSON.stringify({ verdicts: [...verdicts], notes: [...contextNotes], counts: [byMethods, byFiles, byCalls, unrecorded, onlyLoaded] }));
  process.exit(0);
}
for (const r of await Promise.all(helpers)) {
  for (const [fqn, reason] of r.verdicts) verdicts.set(fqn, reason);
  for (const [commit, note] of r.notes) contextNotes.set(commit, note);
  byMethods += r.counts[0]; byFiles += r.counts[1]; byCalls += r.counts[2]; unrecorded += r.counts[3]; onlyLoaded += r.counts[4];
}
for (const [fqn, t] of tests) if (verdicts.has(fqn)) { chosen.get(t.task).push(fqn); why.set(fqn, verdicts.get(fqn)); }
if (methodsMode !== 'off' && !range) keepTable();
if (explainName) {
  const fqn = [...tests.keys()].find(k => k === explainName || k.endsWith('.' + explainName));
  console.error(fqn ? `${fqn}: ${why.get(fqn) ?? 'not affected'}` : `${explainName}: no such test class`);
}

// The tests the lane leaves out (left-out.txt, owner 2026-11-16): by test class, as Gradle filters.
const leftOut = new Map();
for (const filter of lines('./left-out.txt').map(l => l.split(/\s+/)[0])) {
  const fqn = filter.slice(0, filter.lastIndexOf('.')).split('$')[0];
  if (!leftOut.has(fqn)) leftOut.set(fqn, []);
  leftOut.get(fqn).push(filter);
}
let left = 0;
for (const task of ['test', 'holdGates', 'columnGates', 'equipmentGates', 'fluidSolverRegression']) {
  const picked = (chosen.get(task) ?? []).sort(), all = [...tests].filter(([, t]) => t.task === task).length;
  if (!picked.length) { emit(`TASK ${task} NONE 0/${all}`); continue; }
  emit(`TASK ${task} ${picked.length}/${all}`);
  if (task === 'fluidSolverRegression') continue;
  // One filter per class, Name$* for a class with nested test classes, and !<filter> for each of its tests left out.
  for (const fqn of picked) {
    emit(`PICK ${task} ${fqn}`);
    if (tests.get(fqn).nested) emit(`PICK ${task} ${fqn}$*`);
    for (const filter of leftOut.get(fqn) ?? []) { emit(`PICK ${task} !${filter}`); left++; }
  }
}
const regression = (chosen.get('fluidSolverRegression') ?? []).length;
emit(`STEP regression ${regression ? 'due' : 'skip'} ${regression ? why.get('com.wormzjl.icheme.fluid.benchmark.FluidSolverRegressionTest') : 'FluidSolverRegressionTest loads nothing that changed'}`);
// The GameTests and the campaign run when something they load changed since their last run on this line of commits
// (stamp), or since main when they have none: a second lane of a batch does not repeat a step its changes cannot reach.
const steps = replay ? {} : readSteps();
function stepDue(step, reach) {
  const marks = [...(steps[step] ?? []).filter(e => isAncestor(e.commit)).map(e => ({ commit: e.commit, label: `its last run (${e.commit.slice(0, 10)}, ${e.at})`, out: e.out })),
    { commit: base, label: `main (${base.slice(0, 10)})` }];
  let first = null;
  for (const m of marks) {
    const reason = reach(since(m.commit));
    if (!reason) return { due: false, text: `nothing it loads changed since ${m.label}`, out: m.out };
    first ??= `${reason} since ${m.label}`;
  }
  return { due: true, text: first, out: marks[0].out };
}
const gametest = stepDue('gametest', s => s.full[0] ?? s.gametest);
emit(`STEP gametest ${gametest.due ? 'due' : 'skip'} ${gametest.text}`);
const campaign = stepDue('campaign', s => s.campaign);
emit(`STEP campaign ${campaign.due ? 'due' : 'skip'} ${campaign.text}`);
if (campaign.out) emit(`NOTE the campaign's last reports on this line of commits: ${campaign.out}`);
if (byCalls) emit(`NOTE unrecorded: ${byCalls} classes, ${[...why.values()].filter(r => r.startsWith('can call')).length} of them picked: run with -PlaneRecord=<folder>, commit, then affected.mjs save --new <folder> build/test-results/<task>...`);
emit(`NOTE methods (${methodsMode}): ${byMethods} test classes judged by the methods they ran, ${byCalls} with no record by the methods their code can call, ${byFiles} by the files they loaded`);
for (const n of new Set([...contextNotes].sort((a, b) => a[0] < b[0] ? -1 : 1).map(e => e[1]))) emit(`NOTE ${n}`);
// What each changed thing costs: the selected classes by the changed method, file or key that picked them.
const causes = new Map();
for (const reason of why.values()) { const c = reason.replace(/^before it in its JVM: /, '').replace(/^(runs|can call) (\S+): reads /, 'reads ').replace(/^(can call) /, 'runs ').replace(/ \(.*\)$/, ''); causes.set(c, (causes.get(c) ?? 0) + 1); }
for (const [c, n] of [...causes].sort((x, y) => y[1] - x[1]).slice(0, 12)) emit(`CAUSE ${n} ${c}`);
if (onlyLoaded) emit(`NOTE ${onlyLoaded} selected test classes only loaded what changed and initialized none of it (they run; README, "Loaded and never initialized")`);
emit(`NOTE since main (${base.slice(0, 10)}): ${fromBase.files} files changed; ${unrecorded} test classes have no load set; ${left} tests left out (left-out.txt); map ${path.relative(root, mapFile).startsWith('..') ? mapFile : path.relative(root, mapFile)}`);
for (const [fqn, r] of why) if (r.startsWith('no load set') === false) emit(`WHY ${fqn.slice(19)} ${r}`);
console.log(out.join('\n'));
