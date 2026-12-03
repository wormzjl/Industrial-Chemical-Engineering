// Allocation weight by the first mod frame (the bench's own GameTest frames skipped) and the allocated class, on one thread,
// from a JFR recording's jdk.ObjectAllocationSample events (README.md). The simulator bench's reader with a thread filter: the
// server bench's recordings hold the engine's worker threads too.
//   node alloc-sites.js <recording.jfr> [rows] [thread regex, default "^Server thread$"] [frame prefix, default any mod frame] [jdk folder]
// A frame prefix such as "control." names the first frame of that package instead: which control call caused the allocation.
const { spawn } = require('child_process');
const readline = require('readline');
const path = require('path');
const [file, rowsArg, threadArg, frameArg, jdkArg] = process.argv.slice(2);
const jdk = jdkArg || 'C:/Program Files/Java/jdk-21.0.11';
const only = new RegExp(threadArg || '^Server thread$');
const jfr = spawn(path.join(jdk, 'bin', 'jfr.exe'), ['print', '--stack-depth', '40', '--events', 'jdk.ObjectAllocationSample', file]);
const units = { bytes: 1, byte: 1, kB: 1024, MB: 1048576, GB: 1073741824 };
const sites = new Map();
let total = 0, other = 0, event = null;
function close() {
  if (!event) return;
  if (!only.test(event.thread)) other += event.weight;
  else {
    const key = (event.site || '(no mod frame)') + '  ' + event.cls;
    sites.set(key, (sites.get(key) || 0) + event.weight);
    total += event.weight;
  }
  event = null;
}
readline.createInterface({ input: jfr.stdout }).on('line', line => {
  const t = line.trim();
  if (t.startsWith('jdk.ObjectAllocationSample')) { close(); event = { weight: 0, cls: '?', thread: '', site: null }; return; }
  if (!event) return;
  let m;
  if ((m = t.match(/^objectClass = (\S+)/))) event.cls = m[1];
  else if ((m = t.match(/^weight = ([\d.,]+) (\w+)/))) event.weight = parseFloat(m[1].replace(',', '')) * (units[m[2]] || 1);
  else if ((m = t.match(/^eventThread = "([^"]*)"/))) event.thread = m[1];
  else if (!event.site && t.startsWith('com.wormzjl.icheme.') && !t.includes('.gametest.')) {
    m = t.match(/^com\.wormzjl\.icheme\.(?:science\.|runtime\.)?([\w.$]+)\(.*line: (\d+)/);
    if (m && (!frameArg || m[1].startsWith(frameArg))) event.site = m[1] + ':' + m[2];
  }
});
jfr.on('close', () => {
  close();
  console.log(`thread ${only}: ${(total / 1048576).toFixed(0)} MB sampled weight (other threads ${(other / 1048576).toFixed(0)} MB left out)`);
  for (const [key, w] of [...sites].sort((a, b) => b[1] - a[1]).slice(0, Number(rowsArg || 30)))
    console.log(`${(100 * w / total).toFixed(1).padStart(5)} %  ${key}`);
});
