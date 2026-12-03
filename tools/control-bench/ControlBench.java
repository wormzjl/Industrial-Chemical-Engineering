import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.HeldDraws;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;

/**
 * The control system's client cost (batch 2026-12-01-control-system, brief 23): a screen page's frame and the display wall's
 * paint and frame on a counting canvas, retained heap, and the size of a payload as the wire would carry it. A plain JVM: the
 * mod's classes and resources, gson, and the merged game jar (NBT and the kit's game-facing classes load; nothing of the game
 * runs). Each claim is one phase in its own JVM: a warm-up of {@code -Dwarm} seconds, then a measurement of {@code -Dmeasure}
 * seconds (the owner's rule: 60 and 60) with a JFR recording of that window only. The server's cadence cannot run here: a
 * {@code FluidWorldAuthority} needs a running {@code MinecraftServer} (README.md, "Server phases").
 * <pre>java -cp "build/classes/java/main;build/resources/main;gson.jar;merged.jar" tools/control-bench/ControlBench.java &lt;phase&gt; &lt;out folder&gt;</pre>
 */
public final class ControlBench {
    static final double WARM = Double.parseDouble(System.getProperty("warm", "60")), MEASURE = Double.parseDouble(System.getProperty("measure", "60"));
    /** The console's design size (DcsSheets' first size) and the big window (944 by 524), as the screen lays them. */
    static final int W = Integer.getInteger("width", 464), H = Integer.getInteger("height", 254);
    static final Measure M = Measure.fixed(6);
    static final Skin SKIN = PanelSkin.LIGHT;
    static final JsonObject LANG = JsonParser.parseReader(new InputStreamReader(ClassLoader.getSystemResourceAsStream("assets/icheme/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
    /** The game's lookup: a key, then its arguments formatted in. */
    static final HeatControlColumn.Texts T = (key, a) -> {
        var line = LANG.get("gui.icheme." + key);
        String text = line == null ? key : line.getAsString();
        try {
            return a.length == 0 ? text : String.format(Locale.ROOT, text, a);
        } catch (RuntimeException bad) {
            return text;
        }
    };
    static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    static final com.sun.management.OperatingSystemMXBean OS = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    static Path OUT;
    static final StringBuilder REPORT = new StringBuilder();

    static void say(String format, Object... args) {
        String line = String.format(Locale.ROOT, format, args);
        System.out.println(line);
        REPORT.append(line).append('\n');
    }

    // ---- The timed loop (the simulator bench's) ----

    interface Op {
        void run() throws Exception;
    }

    static long[] grow(long[] a, int n) {
        return n < a.length ? a : Arrays.copyOf(a, a.length * 2);
    }

    /** CPU of every live Java thread; what the process spends beyond it is the VM's own threads. */
    static long javaThreadsCpu() {
        long sum = 0;
        for (long id : THREADS.getAllThreadIds()) sum += Math.max(0, THREADS.getThreadCpuTime(id));
        return sum;
    }

    static double ms(long ns) {
        return ns / 1e6;
    }

    /**
     * {@code op} again and again: {@link #WARM} seconds, then {@link #MEASURE} seconds recorded by JFR to {@code <name>.jfr}. Prints
     * wall and thread CPU per call (mean, p50, p99, max), process CPU, bytes the bench thread allocated per call (the counter a
     * choice ranks by: JFR's allocation views count its own instrumentation), GC count and time, and the heap's peak.
     */
    static long timed(String name, Op op) throws Exception {
        long end = System.nanoTime() + (long) (WARM * 1e9);
        int warm = 0;
        do {
            op.run();
            warm++;
        } while (System.nanoTime() < end);
        System.gc();
        var pools = ManagementFactory.getMemoryPoolMXBeans().stream().filter(p -> p.getType() == MemoryType.HEAP).toList();
        pools.forEach(MemoryPoolMXBean::resetPeakUsage);
        var gcs = ManagementFactory.getGarbageCollectorMXBeans();
        long gcCount0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum(), gcTime0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        var recording = new Recording(Configuration.getConfiguration("profile"));
        recording.setName(name);
        recording.start();
        long[] walls = new long[1024], cpus = new long[1024];
        int n = 0;
        long java0 = javaThreadsCpu(), alloc0 = THREADS.getCurrentThreadAllocatedBytes(), process0 = OS.getProcessCpuTime(), began = System.nanoTime();
        end = began + (long) (MEASURE * 1e9);
        do {
            long w = System.nanoTime(), c = THREADS.getCurrentThreadCpuTime();
            op.run();
            walls = grow(walls, n);
            cpus = grow(cpus, n);
            cpus[n] = THREADS.getCurrentThreadCpuTime() - c;
            walls[n++] = System.nanoTime() - w;
        } while (System.nanoTime() < end);
        long took = System.nanoTime() - began, alloc = THREADS.getCurrentThreadAllocatedBytes() - alloc0, process = OS.getProcessCpuTime() - process0, javaAll = javaThreadsCpu() - java0;
        recording.stop();
        recording.dump(OUT.resolve(name + ".jfr"));
        recording.close();
        long gcCount = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum() - gcCount0, gcTime = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum() - gcTime0;
        long peak = pools.stream().mapToLong(p -> p.getPeakUsage().getUsed()).sum();
        var w = Arrays.copyOf(walls, n);
        var c = Arrays.copyOf(cpus, n);
        Arrays.sort(w);
        double cpuMean = Arrays.stream(c).average().orElse(0);
        say("%s: %d warm-up calls, %d measured in %.1f s", name, warm, n, took / 1e9);
        say("  wall ms: mean %.4f  p50 %.4f  p99 %.4f  max %.4f", ms(took) / n, ms(w[n / 2]), ms(w[Math.min(n - 1, (int) (n * 0.99))]), ms(w[n - 1]));
        long own = Arrays.stream(c).sum();
        say("  thread CPU ms: mean %.4f; process CPU ms per call %.4f: other Java threads %.4f, VM threads (GC, JIT, JFR) %.4f", cpuMean / 1e6, ms(process) / n, ms(javaAll - own) / n,
                ms(process - javaAll) / n);
        say("  allocated per call: %.1f kB; GC %d collections, %d ms in %.1f s; heap peak %.1f MB (Xmx %.0f MB)", alloc / 1024.0 / n, gcCount, gcTime, took / 1e9, peak / 1048576.0,
                Runtime.getRuntime().maxMemory() / 1048576.0);
        return n;
    }

    // ---- Heap ----

    static long used() throws InterruptedException {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            System.gc();
            Thread.sleep(60);
            best = Math.min(best, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
        }
        return best;
    }

    /** The heap {@code make}'s result holds that nothing held before: used after a full GC, with and without it. */
    static <T> T retained(String what, Supplier<T> make) throws InterruptedException {
        long before = used();
        T kept = make.get();
        long after = used();
        say("  %-58s %9.1f kB", what, (after - before) / 1024.0);
        return kept;
    }

    // ---- The wire ----

    /** A tag's bytes as the network writes it (unnamed root, as {@code FriendlyByteBuf.writeNbt}). */
    static int nbtBytes(net.minecraft.nbt.CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            net.minecraft.nbt.NbtIo.writeAnyTag(tag, out);
        }
        return bytes.size();
    }

    // ---- The counting canvas (the simulator bench's) ----

    /**
     * Counts what a frame sends the GPU, as GuiCanvas and DrawCallTest count it ({@link HeldDraws}): outside a batch every fill,
     * text and sprite is one draw; inside, fills go out in runs while texts and sprites wait until a fill or text would cover them,
     * a clip changes or the batch ends. Quads: a fill, a glyph or a sprite each. It misses the game's own flushes (the simulator
     * review's note): the client run judges the GPU, these counts rank the work.
     */
    static final class Counting implements Canvas {
        final HeldDraws held = new HeldDraws();
        long fills, glyphs, sprites, texts;

        @Override public Measure measure() {
            return M;
        }

        @Override public void batch(Runnable body) {
            held.begin(() -> {
            });
            try {
                body.run();
            } finally {
                held.end();
            }
        }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills++;
            held.fill(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        }

        @Override public void text(String text, int x, int y, int argb) {
            text(text, x, y, 1, argb);
        }

        @Override public void text(String text, float x, float y, float scale, int argb) {
            texts++;
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ') glyphs++;
            held.text(x, y, x + M.width(text) * scale, y + M.height() * scale, () -> {
            });
        }

        @Override public void sprite(Sprite sprite, float x0, float y0, float x1, float y1, int argb) {
            sprites++;
            held.sprite(x0, y0, x1, y1, () -> {
            });
        }

        @Override public void clip(Rect area) {
            held.clip();
        }

        @Override public void unclip() {
            held.clip();
        }

        String line() {
            return String.format(Locale.ROOT, "%d draw calls (%d fill runs, %d text runs, %d sprites), %d fills, %d texts (%d glyphs), %d sprites; %d quads, %d vertices",
                    held.draws(), held.fillDraws(), held.textDraws(), held.spriteDraws(), fills, texts, glyphs, sprites, fills + glyphs + sprites, 4 * (fills + glyphs + sprites));
        }
    }

    // ---- A console page, as ControlPanelScreen.render draws it ----

    /**
     * One frame of a console page as the screen's render path does it: the whole frame in one batch; renderBg's page; renderLabels'
     * title, the rows built again ({@code rows()}: once a frame, the screen's {@code door.placeAll(rows(), ...)}), placed and drawn
     * with their widgets, then the page's own drawing in the gaps (the Tags table; the Trends plot, its lines decoded from the view
     * again each frame, and its table). Widget drawing follows {@code DcsSheets}' column, as the kit's skin draws them.
     */
    static final class Console {
        final DcsColumns.Frame frame = DcsColumns.frame(W + 8, H + 8);
        final String page;
        /** The view the client keeps between frames: the page's data as the last snapshot gave it. */
        final DcsColumns.Tags tags;
        final List<float[]> points = new ArrayList<>();
        final List<DcsColumns.Pen> pens = new ArrayList<>();

        Console(String page) {
            this.page = page;
            tags = tagPage(64, 3);
            if (page.equals("trends")) pensOver(8, 720);
        }

        void frame(Counting c) {
            c.batch(() -> draw(c));
        }

        private void draw(Counting c) {
            SKIN.page(c, new Rect(0, 0, frame.width(), frame.height()));
            SKIN.title(c, 10, 10, "DCS console");
            int tab = page.equals("tags") ? 1 : page.equals("trends") ? 3 : 0;
            var tabs = DcsColumns.tabs(tab, T);
            var fitted = DcsColumns.frame(frame.width() + 8, frame.height() + 8, M, T).tabs();
            for (int i = 0; i < tabs.size(); i++)
                SKIN.button(c, fitted.get(i), tabs.get(i).text(), tabs.get(i).latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            var footer = DialogColumns.footer(frame.width(), frame.height(), 2);
            SKIN.button(c, footer.get(0), T.get("control.close"), Skin.Press.REST, false);
            SKIN.button(c, footer.get(1), T.get("control.apply"), Skin.Press.OFF, false);
            var area = frame.wide();
            switch (page) {
                case "tags" -> {
                    var table = DcsColumns.table(tags, DcsColumns.tableWidth(area.w()), M, T);
                    var rows = DcsColumns.tags(tags, table, area.w(), M, T);
                    var column = column(c, area, rows, Map.of("find", ""));
                    var gap = DcsColumns.tableGap(column);
                    c.clip(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()));
                    DcsColumns.draw(c, table, SKIN.well(c, gap.rect()), 0);
                    c.unclip();
                }
                case "trends" -> {
                    var table = DcsColumns.trendTable(pens, -1, T.get("control.dcs.trends.empty.editor"), DcsColumns.tableWidth(area.w()), M, T);
                    var rows = DcsColumns.trends(DcsColumns.trendStatus(pens.size(), 1, T), Palette.MUTED, 1, pens.size(), false, true, table,
                            DcsColumns.plotHeight(frame.height()), area.w(), M, T);
                    var column = column(c, area, rows, Map.of());
                    var gaps = DcsColumns.gaps(column);
                    c.clip(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()));
                    var plot = SKIN.well(c, gaps.get(0).rect());
                    // The screen decodes each line's points from the trend view every frame (points(readings.get(i))).
                    var lines = new ArrayList<TrendPlot.Line>();
                    for (int i = 0; i < points.size(); i++)
                        lines.add(new TrendPlot.Line(points.get(i).clone(), DcsColumns.TREND_COLOURS.get(i % DcsColumns.TREND_COLOURS.size())));
                    TrendPlot.draw(c, plot, lines, TrendPlot.marks(7200, T), -1, "", M);
                    DcsColumns.draw(c, table, SKIN.well(c, gaps.get(1).rect()), 0, -1);
                    c.unclip();
                }
                default -> throw new IllegalArgumentException("page " + page + ": written in step 1, after the batch branch's merge");
            }
        }

        /** The page's one column in its area, with its widgets, as DcsSheets.column draws them; a bar where it is taller than its view. */
        private Column column(Counting c, Rect area, List<Column.Row> rows, Map<String, String> values) {
            var column = Column.place(rows, area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
            var viewport = new Rect(area.x() - 2, area.y(), area.w() + 4, area.h());
            c.clip(viewport);
            column.draw(c, 0, SKIN);
            for (var p : column.rows()) {
                if (p.row() instanceof Column.Field f) SKIN.field(c, p.slots().get(f.key()), values.getOrDefault(f.key(), ""), "", false);
                else if (p.row() instanceof Column.Wide w) SKIN.field(c, p.slots().get(w.key()), values.getOrDefault(w.key(), ""), "", false);
                else if (p.row() instanceof Column.Buttons b)
                    for (var spec : b.buttons()) {
                        var r = p.slots().get(spec.key());
                        if (spec.soft() && !spec.latched()) SKIN.softKey(c, r, spec.text(), false);
                        else SKIN.button(c, r, spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                    }
            }
            c.unclip();
            int tall = column.bounds().h();
            if (tall > area.h()) {
                var bar = new ScrollView();
                bar.layout(viewport, frame.bar(), tall);
                bar.drawBar(c, SKIN);
            }
            return column;
        }

        /** A full Tags page: {@code n} rows of a {@code pages}-page list, the readers named, as a running plant fills it. */
        static DcsColumns.Tags tagPage(int n, int pages) {
            var list = new ArrayList<DcsColumns.Tag>();
            for (int i = 0; i < n; i++) {
                String kind = switch (i % 4) { case 0 -> "LT"; case 1 -> "PT"; case 2 -> "FT"; default -> "TT"; };
                list.add(new DcsColumns.Tag(String.format(Locale.ROOT, "%s-%04d", kind, i + 1), "Reading " + (i + 1), String.format(Locale.ROOT, "%.2f bar", 1 + i / 10.0), "Good", true,
                        String.format(Locale.ROOT, "V-%04d", i / 4 + 1), String.format(Locale.ROOT, "LIC-%04d", i + 1)));
            }
            return new DcsColumns.Tags(list, 0, 0, 0, pages, n * pages, n * pages, 14);
        }

        /** {@code count} pens of {@code n} points each (8 over 2 hours at 10 s: 720), as the client holds them. */
        void pensOver(int count, int n) {
            for (int i = 0; i < count; i++) {
                var p = new float[n];
                var at = new ArrayList<String>();
                for (int k = 0; k < n; k++) {
                    p[k] = (float) (1e5 * (1 + i) + 1e3 * Math.sin(k / 20.0 + i));
                    at.add(String.format(Locale.ROOT, "%.2f bar", p[k] / 1e5));
                }
                var range = TrendPlot.range(p);
                points.add(p);
                pens.add(new DcsColumns.Pen(String.format(Locale.ROOT, "PT-%04d", i + 1), "Pressure " + (i + 1), at.getLast(), true, at,
                        String.format(Locale.ROOT, "%.2f", range[0] / 1e5), String.format(Locale.ROOT, "%.2f", range[1] / 1e5), "pipe"));
            }
        }
    }

    // ---- The phases ----

    static void framePhase(String page) throws Exception {
        var console = new Console(page);
        var one = new Counting();
        console.frame(one);
        say("frame %s at %d by %d: %s", page, W, H, one.line());
        var c = new Counting();
        timed("frame-" + page, () -> console.frame(c));
    }

    /**
     * One {@code WallPainter.paint} of a wall as {@code DisplayWallTextures} draws it (dark skin, 128 px a panel): {@code a},
     * {@code b} and {@code c} the three layouts on an 8 by 5 wall, {@code small} layout A on a 4 by 2 wall; the crude unit
     * example of sheet 20 with no alarm waiting ({@code WallSheets.view}, from the render tools' classes on the class path).
     */
    static void wallPaintPhase(String spec) throws Exception {
        var layout = switch (spec) {
            case "a", "small" -> com.wormzjl.icheme.runtime.control.WallFacts.Layout.SHEET_READINGS;
            case "b" -> com.wormzjl.icheme.runtime.control.WallFacts.Layout.SHEET_CALLOUTS;
            case "c" -> com.wormzjl.icheme.runtime.control.WallFacts.Layout.PANES;
            default -> throw new IllegalArgumentException("wall:paint:" + spec + " (a, b, c or small)");
        };
        int cols = spec.equals("small") ? 4 : 8, rows = spec.equals("small") ? 2 : 5;
        var make = Class.forName("WallSheets").getDeclaredMethod("view", com.wormzjl.icheme.runtime.control.WallFacts.Layout.class, boolean.class);
        make.setAccessible(true);
        var view = (com.wormzjl.icheme.client.gui.control.WallView) make.invoke(null, layout, false);
        var one = new Counting();
        com.wormzjl.icheme.client.gui.control.WallPainter.paint(one, PanelSkin.DARK, view, cols, rows, T);
        say("wall paint %s, %d by %d panels (%d by %d px): %s", spec, cols, rows, cols * 128, rows * 128, one.line());
        var c = new Counting();
        timed("wall-paint-" + spec, () -> com.wormzjl.icheme.client.gui.control.WallPainter.paint(c, PanelSkin.DARK, view, cols, rows, T));
    }

    public static void main(String[] args) throws Exception {
        String phase = args[0];
        OUT = Path.of(args[1]);
        Files.createDirectories(OUT);
        say("phase %s, JDK %s, %d cores, Xmx %.0f MB, warm %.0f s, measure %.0f s", phase, System.getProperty("java.version"),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / 1048576.0, WARM, MEASURE);
        String[] p = phase.split(":", 2);
        switch (p[0]) {
            case "frame" -> framePhase(p[1]);
            case "wall" -> {
                if (!p[1].startsWith("paint:")) throw new IllegalArgumentException("phase " + phase + ": wall:frame needs a client (README.md)");
                wallPaintPhase(p[1].substring(6));
            }
            // Written in step 1, after the batch branch's merge (briefs 19 to 22 bring the Wall page, WallPainter, the yard):
            // frame:loops|alarms|flowsheet|equipment|wall|control|program, wall:paint:<layout>, wall:frame, ram.
            default -> throw new IllegalArgumentException("phase " + phase + " (README.md lists what is written)");
        }
        Files.writeString(OUT.resolve(phase.replace(':', '-') + ".txt"), REPORT);
    }
}
