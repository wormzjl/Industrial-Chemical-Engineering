package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier.StepMode;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PurifierOperation;
import org.junit.jupiter.api.Test;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An adsorber set's pages (batches 2026-12-23-test-world-hydroprocessing, PG, and 2026-12-25-pressure-swing-adsorption, W3): the
 * Overview's readings with the adsorbent first, the Controls page's settings; what a controller holds and what the mode does not read is a
 * meter, what waits for the next bed cycle has its line; every text has its English line; nothing is cut or out of line at any width.
 */
class PurifierColumnTest {
    private static final Measure M = Measure.fixed(6);
    static final FluidDeviceSpec.Purifier ASKED = new FluidDeviceSpec.Purifier(29e5, 1.5e5, StepMode.TIME, 200, 1.4, 1.2, FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, true);
    private static final FluidView.PurifierProgram NOW = new FluidView.PurifierProgram(29e5, 1.5e5, StepMode.TIME, 150, 1.4, 1.2, 2);

    /** A reformer gas's set of four beds at its rate ({@code reading}), or before its first cycle. */
    static FluidView.Purifier page(boolean reading) {
        return page(reading, null, null, List.of());
    }

    static FluidView.Purifier page(boolean reading, FluidView.@Nullable PurifierProgram pending, FluidView.@Nullable PurifierHeld held, List<String> alarms) {
        return reading ? new FluidView.Purifier(29e5, 2.664, .369, 2.295, 182.5, 24.1, 317.8, .0208, 0.0, 4, NOW, pending, new FluidView.PurifierCharge("icheme:activated_carbon", 1800, 1810),
                        new FluidView.PurifierBed(.42, 600, .99995, .883, .052, .214, 910.0, 331.4, 296.2, 52100.0), alarms, held)
                : new FluidView.Purifier(29e5, null, null, null, null, null, null, null, null, 4, null, null, null, null, alarms, held);
    }

    static PurifierColumn.Input input(FluidView.@Nullable Purifier page) {
        boolean charged = page != null && page.charge() != null;
        return new PurifierColumn.Input(page, charged ? "Activated carbon" : null, charged ? List.of("Hydrogen from reformer gas", "Hydrogen from refinery gas") : List.of(), true, true);
    }

    private static List<Column.Row> group(List<Column.Row> rows, int at) {
        return ((Column.Group) rows.get(at)).rows();
    }

    private static List<Column.Row> controls(FluidView.Purifier page, FluidDeviceSpec.Purifier asked, boolean edit, HeatControlColumn.Texts t) {
        return PurifierColumn.controls(page, asked, edit, BoilerColumnTest.UNITS, t);
    }

    private static @Nullable Column.Row row(List<Column.Row> rows, String key) {
        for (var group : rows)
            for (var row : ((Column.Group) group).rows()) if (row instanceof Column.Field f && f.key().equals(key) || row instanceof Column.Reading r && r.key().equals(key)) return row;
        return null;
    }

    private static List<String> lines(List<Column.Row> rows) {
        return rows.stream().flatMap(g -> ((Column.Group) g).rows().stream()).filter(Column.Paragraph.class::isInstance).map(p -> ((Column.Paragraph) p).text()).toList();
    }

    @Test
    void theOverviewLeadsWithTheAdsorbent() {
        var texts = new HeatControlColumnTest.Recording();
        for (boolean edit : new boolean[]{true, false}) {
            var key = assertInstanceOf(Column.Buttons.class, group(PurifierColumn.overview(input(page(true)), edit, BoilerColumnTest.UNITS, texts), 0).getFirst()).buttons().getFirst();
            assertEquals(PurifierColumn.OPEN_CHARGE, key.key());
            assertEquals(edit, key.active(), "the adsorbent's menu is an editor's");
        }
        var rows = PurifierColumn.overview(input(page(true)), true, BoilerColumnTest.UNITS, texts);
        assertEquals(List.of("Activated carbon", texts.get("purifier.items.of", 1800, 1810), "Hydrogen from reformer gas, Hydrogen from refinery gas"),
                group(rows, 0).subList(1, 4).stream().map(r -> ((Column.Words) r).value()).toList());
        assertEquals(List.of("99.995", "50.0", "88.3"), group(rows, 1).stream().map(r -> ((Column.Reading) r).value()).toList(), "purity, impurities in ppm, recovery");
        assertEquals(.42, assertInstanceOf(Column.Gauge.class, group(rows, 3).getLast()).share());
        assertEquals("Tail gas", assertInstanceOf(Column.Reading.class, group(rows, 2).getLast()).label());

        var bare = PurifierColumn.overview(input(page(false)), true, BoilerColumnTest.UNITS, texts);
        assertEquals(texts.get("purifier.uncharged"), ((Column.Words) group(bare, 0).get(1)).value());
        for (int g = 1; g < bare.size(); g++) for (var row : group(bare, g)) assertEquals("—", row instanceof Column.Gauge gauge ? gauge.value() : ((Column.Reading) row).value(), "before the first cycle");
        assertEquals(rows.size(), PurifierColumn.overview(input(null), true, BoilerColumnTest.UNITS, texts).size(), "before the first view");
        var other = new PurifierColumn.Input(page(true), "Activated carbon", List.of(), false, false);
        assertEquals(rows.size() - 2, PurifierColumn.overview(other, true, BoilerColumnTest.UNITS, texts).size(), "a world without hydrogen and its sulfide has no group of theirs");
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    /** An impurity is never rounded away, and a dirty product shows its purity alone. */
    @Test
    void thePurityIsNotRoundedUp() {
        assertEquals("99.999", PurifierColumn.percent(.9999999));
        assertEquals("100.000", PurifierColumn.percent(1));
        assertEquals("88.200", PurifierColumn.percent(.882));
        var dirty = new FluidView.Purifier(29e5, 1., 1., 1., 1., 1., 300., 0., 0., 4, NOW, null, null, new FluidView.PurifierBed(.1, 600, .97, .9, .1, .2, 1e3, 300., null, 1e4), List.of(), null);
        assertEquals("—", ((Column.Reading) group(PurifierColumn.overview(input(dirty), true, BoilerColumnTest.UNITS, new HeatControlColumnTest.Recording()), 1).get(1)).value());
    }

    @Test
    void theControlsAreTheSequencersSettings() {
        var texts = new HeatControlColumnTest.Recording();
        var rows = controls(page(true), ASKED, true, texts);
        var run = assertInstanceOf(Column.Selector.class, group(rows, 0).getFirst(), "the switch first");
        assertEquals(List.of(PurifierColumn.STOP, PurifierColumn.RUN), List.of(run.off().key(), run.on().key()));
        assertTrue(run.on().latched() && !run.on().active() && run.off().active());
        for (var key : List.of(PurifierColumn.SET, PurifierColumn.TAIL_SET, PurifierColumn.SECONDS, PurifierColumn.PURGE)) assertInstanceOf(Column.Field.class, row(rows, key), key);
        assertNull(row(rows, PurifierColumn.VOLUMES), "a time ends the step: the feed per step is not typed");
        assertEquals("1.40", ((Column.Reading) row(rows, "meter:" + PurifierColumn.VOLUMES)).value());
        var volume = controls(page(true), new FluidDeviceSpec.Purifier(29e5, 1.5e5, StepMode.FEED_VOLUME, 150, 1.4, 1.2, 1, false), true, texts);
        assertInstanceOf(Column.Field.class, row(volume, PurifierColumn.VOLUMES));
        assertEquals("150.0", ((Column.Reading) row(volume, "meter:" + PurifierColumn.SECONDS)).value());
        assertTrue(((Column.Selector) group(volume, 0).getFirst()).off().latched(), "stopped");
        var counts = ((Column.Buttons) group(volume, 4).getLast()).buttons();
        assertEquals(List.of("0", "1", "2"), counts.stream().map(Column.Button::text).toList(), "four beds run at most two");
        assertEquals(List.of(false, true, false), counts.stream().map(Column.Button::latched).toList());

        var reader = controls(page(true), ASKED, false, texts);
        for (var group : reader)
            for (var row : ((Column.Group) group).rows()) {
                assertFalse(row instanceof Column.Field, "a reader types nothing");
                if (row instanceof Column.Buttons b) assertTrue(b.buttons().stream().noneMatch(Column.Button::active));
                if (row instanceof Column.Selector s) assertFalse(s.off().active() || s.on().active());
            }
        assertTrue(lines(controls(null, null, true, texts)).isEmpty());
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    /** What differs from the settings in force until the next bed cycle stands under its setting; what does not has no line. */
    @Test
    void aPendingSettingHasItsLine() {
        var texts = new HeatControlColumnTest.Recording();
        assertTrue(lines(controls(page(true), ASKED, true, texts)).isEmpty());
        var next = new FluidView.PurifierProgram(29e5, 1.5e5, StepMode.TIME, 200, 1.4, .8, 2);
        assertEquals(List.of(texts.get("purifier.pending", "200.0 s"), texts.get("purifier.pending", "0.8")), lines(controls(page(true, next, null, List.of()), ASKED, true, texts)));
        var all = new FluidView.PurifierProgram(20e5, 1.2e5, StepMode.FEED_VOLUME, 200, 2, .8, 1);
        assertEquals(List.of("20.0 bar", "1.2 bar", texts.get("purifier.mode.feed_volume"), "200.0 s", "2.0 " + texts.get("purifier.volumes.unit"), "0.8", "1").stream().map(v -> texts.get("purifier.pending", v)).toList(),
                lines(controls(page(true, all, null, List.of()), ASKED, true, texts)));
    }

    @Test
    void aHeldSettingIsAMeter() {
        var texts = new HeatControlColumnTest.Recording();
        var rows = controls(page(true, null, new FluidView.PurifierHeld(90.0, null, .9, false), List.of()), ASKED, true, texts);
        assertEquals("90.0", ((Column.Reading) row(rows, "meter:" + PurifierColumn.SECONDS)).value());
        assertEquals("0.90", ((Column.Reading) row(rows, "meter:" + PurifierColumn.PURGE)).value());
        assertTrue(((Column.Reading) row(rows, "meter:" + PurifierColumn.PURGE)).hint().endsWith(texts.get("purifier.held")));
        assertEquals(texts.get("purifier.run.off"), assertInstanceOf(Column.Words.class, group(rows, 0).getFirst()).value());
        assertInstanceOf(Column.Field.class, row(rows, PurifierColumn.SET), "no controller holds a pressure");
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void theStatusNamesTheFirstNotice() {
        var texts = new HeatControlColumnTest.Recording();
        assertNull(PurifierColumn.status(page(true), texts));
        assertNull(PurifierColumn.status(null, texts));
        for (var notice : PurifierOperation.Notice.values()) {
            if (notice == PurifierOperation.Notice.NO_SET) continue;
            assertEquals(texts.get("status." + notice.name().toLowerCase(Locale.ROOT)), PurifierColumn.status(page(true, null, null, List.of(notice.name(), "NOT_HELD")), texts));
        }
        for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.ADSORBER) texts.get("status." + alarm.name().toLowerCase(Locale.ROOT));
        var unset = new FluidView.Purifier(0, null, null, null, null, null, null, null, null, 4, null, null, null, null, List.of("NO_SET"), null);
        assertEquals(texts.get("purifier.no_set"), PurifierColumn.status(unset, texts));
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void thePagesFitAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording();
        var next = new FluidView.PurifierProgram(20e5, 1.2e5, StepMode.FEED_VOLUME, 200, 2, .8, 1);
        for (boolean edit : new boolean[]{true, false})
            for (int width = 300; width <= 790; width += 7) {
                int available = VesselOverview.layout(width, 254).readings().w() - ScrollView.BAR - 4;
                var read = place(VesselOverview.alignedUnits(PurifierColumn.overview(input(page(true)), edit, BoilerColumnTest.UNITS, texts)), available, "overview at " + width);
                var bare = place(VesselOverview.alignedUnits(PurifierColumn.overview(input(page(false)), edit, BoilerColumnTest.UNITS, texts)), available, "waiting overview at " + width);
                for (var column : List.of(read, bare)) assertEquals(read.rows().get(1).slots(), column.rows().get(1).slots(), "the key moved at " + width);
                int door = ReactorColumn.pages(width, 254).door().w() - ScrollView.BAR - 4;
                for (var page : java.util.Arrays.asList(null, page(false), page(true), page(true, next, null, List.of()), page(true, null, new FluidView.PurifierHeld(90.0, 1.1, .9, true), List.of())))
                    place(controls(page, page == null ? null : ASKED, edit, texts), door, "controls at " + width);
            }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    private static Column place(List<Column.Row> rows, int width, String what) {
        var column = Column.place(rows, 0, 0, width, M, Column.Metrics.COMPACT);
        DeviceColumnTest.assertInLine(column, what);
        for (var placed : column.rows()) for (var text : placed.texts()) assertTrue(M.width(text) <= placed.rect().w(), "cut, " + what + ": " + text);
        return column;
    }
}
