package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.runtime.fluid.SubstationView;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An electrical substation's page (batch 2026-12-01-control-system, brief 18, step 6), as MachineColumnTest and
 * DeviceColumnTest: every text the page names has its English line; the column fits the door at every width it takes, its
 * boxes and units in line; it holds no widget, so a reader and an editor see the same page; the published view maps to the
 * page in MJ, % and kW, positive to the circuit; the status word is an alarm first, else which way the power goes.
 */
public class SubstationColumnTest {
    private static final Measure M = Measure.fixed(6);

    /** A sample of the page: its name, its view (null before the first). */
    public record Case(String name, @Nullable SubstationView view) {
        public SubstationColumn.Input in() {
            return SubstationColumn.input(view);
        }
    }

    /** A 2.5 MW substation (750 MJ): waiting, charging, discharging at its rating, idle, empty, low. */
    public static List<Case> cases() {
        return List.of(new Case("waiting", null),
                new Case("charging", view(2.1e8, -1.25e6, false, false, false)),
                new Case("discharging at its rating", view(6.0e8, 2.5e6, false, false, true)),
                new Case("idle", view(7.5e8, 0, false, false, false)),
                new Case("empty", view(0, 0, true, true, false)),
                new Case("low and charging hard", view(1.0e8, -99_999_999.9, false, true, true)));
    }

    private static SubstationView view(double stored, double power, boolean noPower, boolean levelLow, boolean overCapacity) {
        return new SubstationView(140, 2.5e6, 7.5e8, stored, power, noPower, levelLow, overCapacity);
    }

    private static Column place(SubstationColumn.Input in, HeatControlColumn.Texts t, int width) {
        return Column.place(SubstationColumn.rows(in, t), 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(width) - 10, M, Column.Metrics.COMPACT);
    }

    @Test
    void everyTextThePageNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var c : cases()) {
            SubstationColumn.rows(c.in(), texts);
            if (c.view() != null) SubstationColumn.nameplate(c.view(), texts);
        }
        for (var status : SubstationColumn.Status.values()) {
            texts.get(status.key());
            texts.get(status.key() + ".hint");
        }
        // The keys SubstationScreen reads itself.
        for (var key : List.of("machine.waiting_first", "machine.nameplate", "vessel.title.substation", "fluid.overview", "fluid.close", "fluid.datasheet", "fluid.datasheet.hint"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }

    /** Every plate is one line at every width; nothing is cut; units whole; boxes and units in line; no widget. */
    @Test
    void thePageFitsTheDoorAtEverySupportedWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var c : cases())
            for (int width = 300; width <= 790; width += 7) {
                var column = place(c.in(), texts, width);
                var bounds = column.bounds();
                assertTrue(bounds.right() <= FluidGuiLayout.side(width), c.name() + " ends left of its bar at " + width);
                for (var p : column.rows()) {
                    assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), c.name() + " at " + width);
                    for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), c.name() + " a text cut at " + width + ": " + t);
                    if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), c.name() + " a plate in one line at " + width + ": " + g.title());
                    if (p.row() instanceof Column.Reading r) assertTrue(p.texts().contains(r.unit()), c.name() + " a unit whole at " + width + ": " + r.unit());
                    assertFalse(p.row() instanceof Column.Field || p.row() instanceof Column.Buttons || p.row() instanceof Column.Selector,
                            c.name() + ": no entry, no key, no switch, so a reader and an editor see the same page");
                }
                DeviceColumnTest.assertInLine(column, c.name() + " at " + width);
            }
    }

    /** The page fits the device page's design view, so it never scrolls at the design height. */
    @Test
    void thePageFitsTheDesignView() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        int view = FluidGuiLayout.doorView(FluidGuiLayout.HEIGHT);
        for (var c : cases()) assertTrue(place(c.in(), texts, 464).bounds().h() <= view, c.name());
    }

    /** The view as the page shows it: MJ, % and kW from SI; a dash before the first view; the nameplate's rating, capacity and time. */
    @Test
    void thePublishedViewMapsToThePage() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var charging = cases().get(1).view();
        assertEquals(new SubstationColumn.Input("210.0", "28.0", "-1250"), SubstationColumn.input(charging));
        assertEquals(new SubstationColumn.Input("—", "—", "—"), SubstationColumn.input(null));
        assertEquals(List.of("2.5 MW", "750.0 MJ", "5.0 min"), SubstationColumn.nameplate(charging, texts).stream().map(l -> l[1]).toList());
        // The largest, full and giving its rating: whole numbers, so each stays whole in its box.
        var largest = new SubstationView(2, 6.3e8, 1.89e11, 1.89e11, -6.3e8, false, false, true);
        assertEquals(new SubstationColumn.Input("189000", "100.0", "-630000"), SubstationColumn.input(largest));
        assertEquals("999.9", SubstationColumn.value(999.94));
        var readings = new ArrayList<String>();
        for (var p : place(SubstationColumn.input(charging), texts, 464).rows()) if (p.row() instanceof Column.Reading r) readings.add(r.key() + "=" + r.value() + " " + r.unit());
        assertEquals(List.of("meter:stored=210.0 MJ", "meter:charge=28.0 %", "meter:power=-1250 kW"), readings);
        assertEquals(1, new SubstationView(1, 1e6, 1e6, 2e6, 0, false, false, false).charge(), "the charge reads at most 1");
    }

    /** NO POWER, then LEVEL LOW, then OVER CAPACITY; else DISCHARGING at 1 W and more to the circuit, CHARGING at 1 W and more from it, else IDLE. */
    @Test
    void theStatusIsAnAlarmFirstThenTheWayThePowerGoes() {
        var expected = List.of(SubstationColumn.Status.CHARGING, SubstationColumn.Status.OVER_CAPACITY, SubstationColumn.Status.IDLE,
                SubstationColumn.Status.NO_POWER, SubstationColumn.Status.LEVEL_LOW);
        var cases = cases().subList(1, cases().size());
        for (int i = 0; i < cases.size(); i++) assertEquals(expected.get(i), SubstationColumn.status(cases.get(i).view()), cases.get(i).name());
        assertEquals(SubstationColumn.Status.DISCHARGING, SubstationColumn.status(view(5e8, SubstationColumn.IDLE, false, false, false)));
        assertEquals(SubstationColumn.Status.CHARGING, SubstationColumn.status(view(5e8, -SubstationColumn.IDLE, false, false, false)));
        assertEquals(SubstationColumn.Status.IDLE, SubstationColumn.status(view(5e8, 0.999, false, false, false)));
        for (var s : SubstationColumn.Status.values())
            assertEquals(s == SubstationColumn.Status.NO_POWER || s == SubstationColumn.Status.LEVEL_LOW || s == SubstationColumn.Status.OVER_CAPACITY, s.warns(), s.name());
    }
}
