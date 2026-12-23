import java.nio.file.*; import java.time.*; import java.util.*; import jdk.jfr.consumer.*;
/** Per thread group: CPU samples and allocation by mod method, inclusive and by first mod frame. Args: recording [rows]; -Dfrom, -Dto epoch ms; -Dunder=Class.method keeps stacks holding it. */
public class JfrInclusive {
    static String group(String n) { return n == null ? "?" : n.replaceAll("[-# ]*\\d+$", "").replaceAll("\\d+", "N"); }
    static String name(RecordedFrame f) { var t = f.getMethod().getType().getName(); return t.substring(t.lastIndexOf('.') + 1) + "." + f.getMethod().getName(); }
    static class G { long cpu, alloc; Map<String, Long> self = new HashMap<>(), incl = new HashMap<>(), top = new HashMap<>(), a = new HashMap<>(), ai = new HashMap<>(), line = new HashMap<>(); }
    public static void main(String[] x) throws Exception {
        int rows = x.length > 1 ? Integer.parseInt(x[1]) : 30; long from = Long.getLong("from", 0), to = Long.getLong("to", Long.MAX_VALUE); String under = System.getProperty("under");
        var gs = new HashMap<String, G>(); long first = Long.MAX_VALUE, last = 0; double gc = 0; int gcs = 0;
        try (var r = new RecordingFile(Path.of(x[0]))) {
            while (r.hasMoreEvents()) {
                var e = r.readEvent(); var type = e.getEventType().getName(); long at = e.getStartTime().toEpochMilli();
                if (at < from || at > to) continue; first = Math.min(first, at); last = Math.max(last, at);
                if (type.equals("jdk.GarbageCollection")) { gc += e.getDuration("sumOfPauses").toNanos() / 1e6; gcs++; continue; }
                boolean cpu = type.equals("jdk.ExecutionSample"), al = type.equals("jdk.ObjectAllocationSample");
                if (!cpu && !al || e.getStackTrace() == null) continue;
                var th = cpu ? e.getThread("sampledThread") : e.getThread(); var g = gs.computeIfAbsent(group(th == null ? null : th.getJavaName()), k -> new G());
                var fr = e.getStackTrace().getFrames(); if (under != null && fr.stream().noneMatch(f -> name(f).equals(under))) continue;
                long w = cpu ? 1 : e.getLong("weight"); if (cpu) g.cpu++; else g.alloc += w;
                var seen = new HashSet<String>(); boolean f1 = true;
                if (cpu && !fr.isEmpty()) g.top.merge(name(fr.get(0)), 1L, Long::sum);
                for (var f : fr) { if (!f.getMethod().getType().getName().startsWith("com.wormzjl.")) continue; var n = name(f);
                    if (f1) { (cpu ? g.self : g.a).merge(n, w, Long::sum); if (cpu) g.line.merge(n + ":" + f.getLineNumber(), 1L, Long::sum); f1 = false; }
                    if (seen.add(n)) (cpu ? g.incl : g.ai).merge(n, w, Long::sum); }
                if (f1) (cpu ? g.self : g.a).merge("(no mod frame) " + (fr.isEmpty() ? "" : name(fr.get(0))), w, Long::sum);
            }
        }
        System.out.printf("window %.1f s, %d collections, %.0f ms paused%n", (last - first) / 1e3, gcs, gc);
        gs.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue().cpu)).forEach(e -> { var g = e.getValue(); System.out.printf("GROUP %-40s cpu %6d samples, alloc %8.1f MB%n", e.getKey(), g.cpu, g.alloc / 1e6); });
        gs.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue().cpu)).limit(Integer.getInteger("groups", 4)).forEach(e -> { var g = e.getValue();
            System.out.println("\n===== " + e.getKey()); p("cpu inclusive", g.incl, g.cpu, rows, false); p("cpu first mod frame", g.self, g.cpu, rows, false); p("cpu line", g.line, g.cpu, rows / 2, false); p("cpu top frame", g.top, g.cpu, rows / 2, false); p("alloc first mod frame", g.a, g.alloc, rows / 2, true); p("alloc inclusive", g.ai, g.alloc, rows, true); });
    }
    static void p(String t, Map<String, Long> m, long all, int rows, boolean mb) { System.out.println("-- " + t); m.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(rows).forEach(e -> System.out.printf("%5.1f%% %s %s%n", 100. * e.getValue() / Math.max(1, all), mb ? String.format("%8.1f MB", e.getValue() / 1e6) : String.format("%7d", e.getValue()), e.getKey())); }
}
