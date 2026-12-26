package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.adsorption.Adsorbent;
import com.wormzjl.icheme.science.adsorption.AdsorbentTrial;
import com.wormzjl.icheme.science.adsorption.AdsorptionProcess;
import com.wormzjl.icheme.science.adsorption.SwingSolid;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's glass for an adsorbent (batch 2026-12-25-pressure-swing-adsorption, C). On the Design page a chart, how
 * much of each of the process's feed gases the adsorbent holds alone at 25 °C against the pressure, and under it an entry a
 * gas; on the Test page an entry an adsorption time, the tail gas and the gas speed. The entries are {@link PelletGlass}'s, and
 * the whole glass scrolls. Minecraft-free: the screen and the render tool draw the same thing, inside the caller's
 * {@code Canvas.batch}.
 */
public final class IsothermGlass {
    private IsothermGlass() {
    }

    /** The chart's temperature, K, and the pressures a line is read at. */
    public static final double KELVIN = 298.15;
    static final int POINTS = 60;
    /** The plot's height, and the chart's with its title and its axis. */
    static final int PLOT = 60, CHART = 10 + PLOT + 2 + 10 + 4;
    /** A gas's line, by its place in the feed: told apart on the dark glass. */
    private static final int[] COLOURS = {0xFF6FB7E8, 0xFFEF9F27, 0xFF7ED07A, 0xFFE58CC4, 0xFFE8DC6A, 0xFFB9A2F0};
    private static final String KEY = AdsorbentShopColumn.KEY + "glass.";

    /** A gas's line: its name, its loading at {@link #POINTS} + 1 pressures from 0 to the chart's, mol/kg, and its colour. */
    public record Curve(String name, double[] loading, int colour) {
    }

    /** What the Design page's glass shows: the chart's title, its pressure axis's name and end, the loading at its top, the gases' lines and entries. */
    public record Design(String title, String axis, String end, double top, List<Curve> curves, List<PelletGlass.Entry> entries) {
    }

    /** The Design glass of {@code process} on {@code adsorbent}; {@code names} gives a component's name by its id. */
    public static Design of(AdsorptionProcess process, Adsorbent adsorbent, UnaryOperator<String> names, HeatControlColumn.Texts t) {
        var in = AdsorbentTrial.inputs(process, 1);
        var compounds = in.compounds();
        var solid = SwingSolid.of(adsorbent, compounds);
        double high = in.settings().high(), most = 0;
        double[] fed = new double[compounds.size()];
        for (int i = 0; i < fed.length; i++) fed[i] = in.feed().shares()[i] * high;
        var curves = new ArrayList<Curve>();
        var entries = new ArrayList<PelletGlass.Entry>();
        for (int i = 0; i < fed.length; i++) {
            String id = compounds.get(i), name = names.apply(id);
            if (!AdsorbentShopColumn.Gases.holds(adsorbent, id)) {
                entries.add(new PelletGlass.Entry(name, List.of(), t.get(KEY + "passes"), Palette.MUTED));
                continue;
            }
            double[] loading = new double[POINTS + 1], alone = new double[fed.length];
            for (int k = 0; k <= POINTS; k++) {
                alone[i] = high * k / POINTS;
                loading[k] = solid.loading(i, alone, KELVIN);
                most = Math.max(most, loading[k]);
            }
            curves.add(new Curve(name, loading, COLOURS[i % COLOURS.length]));
            var gas = adsorbent.gases().get(id);
            entries.add(new PelletGlass.Entry(name, List.of(
                    new PelletGlass.Property(t.get(KEY + "loading"), String.format(Locale.ROOT, "%.3f mol/kg", solid.loading(i, fed, in.feed().kelvin()))),
                    new PelletGlass.Property(t.get(KEY + "heat"), String.format(Locale.ROOT, "%.1f kJ/mol", gas.heat() / 1000)),
                    new PelletGlass.Property(t.get(KEY + "rate"), String.format(Locale.ROOT, "%s /s", significant(gas.rate())))), "", Palette.MUTED));
        }
        return new Design(t.get(KEY + "title"), t.get(KEY + "axis"), String.format(Locale.ROOT, "%.0f", high / 1e5), top(most), List.copyOf(curves), List.copyOf(entries));
    }

    /** {@code value} to two significant digits, without an exponent. */
    static String significant(double value) {
        return new java.math.BigDecimal(value).round(new java.math.MathContext(2)).stripTrailingZeros().toPlainString();
    }

    /** The chart's top over {@code most}: the next half of its power of ten. */
    static double top(double most) {
        if (!(most > 0)) return 1;
        double step = Math.pow(10, Math.floor(Math.log10(most))) / 2;
        return Math.ceil(most / step - 1e-9) * step;
    }

    /** Draws {@code in} in {@code box}, {@code dy} px scrolled; only where {@code draw}. Returns its height. */
    public static int design(Canvas c, Rect box, Design in, int dy, boolean draw) {
        if (draw) chart(c, new Rect(box.x() + 3, box.y() + 2 - dy, box.w() - 6, CHART), in);
        return CHART + PelletGlass.test(c, new Rect(box.x(), box.y() + CHART, box.w(), box.h()), in.entries(), dy, draw);
    }

    /** The chart in {@code area}: its title, the axes with their ends, a line a gas and its name at the line's end. */
    static void chart(Canvas c, Rect area, Design in) {
        var m = c.measure();
        c.text(m.cut(in.title(), area.w()), area.x(), area.y(), Palette.MUTED);
        String most = in.top() == Math.rint(in.top()) ? String.format(Locale.ROOT, "%.0f", in.top()) : significant(in.top());
        int names = 0;
        for (var curve : in.curves()) names = Math.max(names, m.width(curve.name()));
        int x0 = area.x() + Math.max(m.width(most), m.width("0")) + 3, x1 = area.right() - names - 4, y0 = area.y() + 11, y1 = y0 + PLOT;
        c.fill(x0 - 1, y0, x0, y1 + 1, Palette.LINE);
        c.fill(x0 - 1, y1, x1, y1 + 1, Palette.LINE);
        c.fill(x0, y0, x1, y0 + 1, PelletGlass.alpha(Palette.LINE, 0x60));
        c.fill(x0, (y0 + y1) / 2, x1, (y0 + y1) / 2 + 1, PelletGlass.alpha(Palette.LINE, 0x60));
        c.text(most, x0 - 3 - m.width(most), y0 - 1, Palette.TEXT);
        c.text("0", x0 - 3 - m.width("0"), y1 - 7, Palette.TEXT);
        c.text(in.end(), x1 - m.width(in.end()), y1 + 3, Palette.TEXT);
        c.text(m.cut(in.axis(), x1 - m.width(in.end()) - 4 - x0), x0, y1 + 3, Palette.MUTED);
        // The names at the lines' ends, top first, each a line under the one before where the ends are closer than that.
        var order = in.curves().stream().sorted(Comparator.comparingDouble(k -> -k.loading()[POINTS])).toList();
        int[] at = new int[order.size()];
        for (int i = 0; i < at.length; i++) at[i] = Math.max(i == 0 ? y0 - 2 : at[i - 1] + 9, y(order.get(i).loading()[POINTS], in.top(), y0, y1) - 4);
        for (int i = at.length - 1; i >= 0; i--) at[i] = Math.min(at[i], (i == at.length - 1 ? y1 + 1 : at[i + 1]) - 9 + (i == at.length - 1 ? 2 : 0));
        for (int i = 0; i < at.length; i++) c.text(order.get(i).name(), x1 + 4, at[i], order.get(i).colour());
        for (var curve : in.curves()) {
            int last = y1;
            for (int x = x0; x < x1; x++) {
                double k = (double) (x - x0) / (x1 - 1 - x0) * POINTS;
                int low = Math.min(POINTS - 1, (int) k);
                int y = y(curve.loading()[low] + (k - low) * (curve.loading()[low + 1] - curve.loading()[low]), in.top(), y0, y1);
                c.fill(x, Math.min(y, last), x + 1, Math.max(y + 1, last), curve.colour());
                last = y;
            }
        }
    }

    private static int y(double loading, double top, int y0, int y1) {
        return (int) Math.round(y1 - 1 - loading / top * (y1 - 1 - y0));
    }

    /** A product at this purity or better shows its impurity in parts per million beside it. */
    static final double PURE = .9999;

    /**
     * The Test glass's entries of {@code process} from a run's {@code outcomes} (an adsorption time each; null waits, or runs
     * where {@code running} and it is the first null; null for no run), then the tail gas and the gas speed at the record's
     * own time, once it has run.
     */
    public static List<PelletGlass.Entry> test(AdsorptionProcess process, @Nullable List<AdsorbentTrial.@Nullable Outcome> outcomes, boolean running, String broken,
                                               UnaryOperator<String> names, HeatControlColumn.Texts t) {
        String k = AdsorbentShopColumn.KEY + "result.", shared = CatalystShopColumn.KEY + "result.";
        var out = new ArrayList<PelletGlass.Entry>();
        boolean seenWaiting = false;
        for (int i = 0; i < AdsorbentTrial.STEP_SCALES.size(); i++) {
            String title = t.get(k + "time", String.format(Locale.ROOT, "%.0f", process.trial().adsorptionSeconds() * AdsorbentTrial.STEP_SCALES.get(i)));
            var o = outcomes == null ? null : outcomes.get(i);
            if (o == null) {
                String note = outcomes != null && running ? t.get(shared + (seenWaiting ? "waits" : "running"))
                        : outcomes == null || broken.isEmpty() ? t.get(shared + "none") : t.get(shared + "broken", broken);
                seenWaiting = true;
                out.add(new PelletGlass.Entry(title, List.of(), note, running ? Palette.WARN : Palette.MUTED));
                continue;
            }
            var cells = new ArrayList<PelletGlass.Property>();
            cells.add(new PelletGlass.Property(t.get(k + "purity"), Double.isNaN(o.purity()) ? "-" : String.format(Locale.ROOT, o.purity() >= PURE ? "%.4f %%" : "%.2f %%", 100 * o.purity())));
            if (o.purity() >= PURE) cells.add(new PelletGlass.Property(t.get(k + "impurity"), String.format(Locale.ROOT, "%.1f ppm", 1e6 * (1 - o.purity()))));
            cells.add(new PelletGlass.Property(t.get(k + "recovery"), share(o.recovery())));
            cells.add(new PelletGlass.Property(t.get(k + "product_share"), share(o.productShare())));
            out.add(new PelletGlass.Entry(title, cells, o.settled() ? "" : t.get(k + "unsettled"), Palette.WARN));
        }
        var own = outcomes == null ? null : outcomes.get(AdsorbentTrial.RECORD);
        if (own == null) return out;
        String seconds = String.format(Locale.ROOT, "%.0f", own.seconds());
        var tail = new ArrayList<PelletGlass.Property>();
        var compounds = AdsorbentTrial.inputs(process, 1).compounds();
        for (int i = 0; i < compounds.size(); i++) tail.add(new PelletGlass.Property(names.apply(compounds.get(i)), share(own.tailShares()[i])));
        out.add(new PelletGlass.Entry(t.get(k + "tail", seconds), tail, "", Palette.MUTED));
        out.add(new PelletGlass.Entry(t.get(k + "speed_at", seconds), List.of(
                new PelletGlass.Property(t.get(k + "speed"), String.format(Locale.ROOT, "%.3f m/s", own.speed())),
                new PelletGlass.Property(t.get(k + "lift"), String.format(Locale.ROOT, "%.3f m/s", own.lift()))), "", Palette.MUTED));
        return out;
    }

    private static String share(double share) {
        return Double.isNaN(share) ? "-" : String.format(Locale.ROOT, "%.1f %%", 100 * share);
    }
}
