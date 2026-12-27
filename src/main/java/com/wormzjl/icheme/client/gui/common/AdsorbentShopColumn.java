package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.CatalystShopColumn.Shown;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.adsorption.Adsorbent;
import com.wormzjl.icheme.science.adsorption.AdsorptionProcess;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * The catalyst shop's door for an adsorbent (batch 2026-12-25-pressure-swing-adsorption, C): the rows of its Design, Test and
 * Make pages in {@link CatalystShopColumn}'s frame. An adsorbent has no free design variable: the player picks the process,
 * whose record names the one adsorbent it runs on, and the pages show what that holds, how the process's pilot trial runs on
 * it, and make it. No Minecraft class.
 */
public final class AdsorbentShopColumn {
    private AdsorbentShopColumn() {
    }

    /** The keys' prefix under {@code gui.icheme.}, and those of the names of a process and an adsorbent. */
    public static final String KEY = "adsorbent_shop.", PROCESS = "adsorption_process.", ADSORBENT = "adsorbent.";

    /** An adsorbent's gases: those it holds, by component id, and the process's feed gases it holds none of. */
    public record Gases(List<String> held, List<String> passing) {
        public static Gases of(AdsorptionProcess process, Adsorbent adsorbent) {
            return new Gases(adsorbent.gases().keySet().stream().filter(id -> holds(adsorbent, id)).toList(),
                    process.trial().feed().keySet().stream().filter(id -> !holds(adsorbent, id)).toList());
        }

        /** Whether {@code adsorbent} takes up {@code gas}: it has an entry, a site and a rate. */
        static boolean holds(Adsorbent adsorbent, String gas) {
            var g = adsorbent.gases().get(gas);
            if (g == null || !(g.rate() > 0)) return false;
            for (double[] site : g.sites()) if (site[2] > 0) return true;
            return false;
        }
    }

    /**
     * The Design page: the processes to pick from, by id ({@code process:} keys), then the adsorbent the chosen one runs on.
     *
     * @param names a component's name by its id
     */
    public static Shown design(List<String> processes, AdsorptionProcess chosen, Adsorbent adsorbent, UnaryOperator<String> names, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var choices = new ArrayList<Column.Row>();
        for (var id : processes) choices.add(new Column.Choice(t.get(PROCESS + id), t.get(KEY + "process.hint"), id.equals(chosen.id()), "process:" + id));
        rows.add(new Column.Group(t.get(KEY + "group.process"), t.get(KEY + "group.process.hint"), choices));
        var gases = Gases.of(chosen, adsorbent);
        rows.add(new Column.Group(t.get(KEY + "group.adsorbent"), t.get(KEY + "group.adsorbent.hint"), List.of(
                new Column.Paragraph(t.get(ADSORBENT + adsorbent.id()), Palette.TEXT),
                new Column.Reading("bulk_density", t.get(KEY + "bulk_density"), number("%.0f", adsorbent.bulkDensity()), "kg/m³", t.get(KEY + "bulk_density.hint")),
                new Column.Reading("pellet_diameter", t.get(KEY + "pellet_diameter"), number("%.1f", adsorbent.pelletDiameter() * 1000), "mm", t.get(KEY + "pellet_diameter.hint")))));
        rows.add(new Column.Group(t.get(KEY + "group.gases"), t.get(KEY + "group.gases.hint"), List.of(
                new Column.Words(t.get(KEY + "held"), list(gases.held(), names, t), t.get(KEY + "held.hint")),
                new Column.Words(t.get(KEY + "not_adsorbed"), list(gases.passing(), names, t), t.get(KEY + "not_adsorbed.hint")))));
        return new Shown(rows, List.of(close(t)), null);
    }

    private static String list(List<String> ids, UnaryOperator<String> names, HeatControlColumn.Texts t) {
        return ids.isEmpty() ? t.get(KEY + "none") : String.join(", ", ids.stream().map(names).toList());
    }

    /** The Test page: Run test, then the conditions of {@code process}'s trial. */
    public static Shown test(AdsorptionProcess process, boolean canRun, HeatControlColumn.Texts t) {
        var trial = process.trial();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get(KEY + "group.test"), t.get(KEY + "group.test.hint"), List.of(
                new Column.Buttons(List.of(new Column.Button("run", t.get(CatalystShopColumn.KEY + "run"), canRun, t.get(KEY + "run.hint")))),
                new Column.Paragraph(t.get(PROCESS + process.id()), Palette.TEXT))));
        rows.add(new Column.Group(t.get(KEY + "group.trial"), t.get(KEY + "group.trial.hint"), List.of(
                reading("beds", Integer.toString(trial.beds()), "", t),
                reading("equalizations", Integer.toString(trial.equalizations()), "", t),
                reading("adsorption_time", number("%.0f", trial.adsorptionSeconds()), "s", t),
                reading("feed_temperature", CatalystShopColumn.celsius(trial.feedKelvin()), "°C", t),
                reading("feed_pressure", number("%.1f", trial.adsorptionPascal() / 1e5), "bar", t),
                reading("tail_pressure", number("%.1f", trial.tailPascal() / 1e5), "bar", t),
                reading("purge", number("%.1f", trial.purgeRatio()), "", t))));
        return new Shown(rows, List.of(close(t)), null);
    }

    private static Column.Reading reading(String key, String value, String unit, HeatControlColumn.Texts t) {
        return new Column.Reading(key, t.get(KEY + key), value, unit, t.get(KEY + key + ".hint"));
    }

    /** What the Make page shows: the process and its adsorbent, by id; the count, whether the player may make, and the answer line as on the catalyst's Make. */
    public record Make(String process, String adsorbent, String count, boolean canMake, String answer, boolean waiting, boolean refused) {
    }

    /** The Make page: the count and Make, then the adsorbent it makes and what that is for; the answer last. */
    public static Shown make(Make in, HeatControlColumn.Texts t) {
        String shop = CatalystShopColumn.KEY;
        var rows = List.<Column.Row>of(new Column.Group(t.get(shop + "group.make"), t.get(KEY + "group.make.hint"), List.of(
                        in.canMake() ? new Column.Field("count", t.get(shop + "count"), "", t.get(shop + "count.hint"))
                                : new Column.Reading("count", t.get(shop + "count"), in.count(), "", t.get(shop + "count.hint")),
                        new Column.Buttons(List.of(new Column.Button("make", t.get(shop + "make"), in.canMake() && !in.waiting(), t.get(shop + "make.hint")))),
                        new Column.Paragraph(t.get(ADSORBENT + in.adsorbent()), Palette.TEXT),
                        new Column.Paragraph(t.get(PROCESS + in.process()), Palette.MUTED))),
                CatalystShopColumn.answer(in.answer(), in.waiting() || in.refused()));
        return new Shown(rows, List.of(close(t)), null);
    }

    private static Column.Button close(HeatControlColumn.Texts t) {
        return CatalystShopColumn.close(t);
    }

    private static String number(String format, double value) {
        return String.format(Locale.ROOT, format, value);
    }
}
