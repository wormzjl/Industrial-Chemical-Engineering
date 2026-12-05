package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.display.DisplayUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FeedMixtureTest {
    private static SheetContext context() {
        var sheet = SheetFixture.water();
        var texts = new SheetFixture.Texts();
        var units = new SheetUnits(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.BAR,
                DisplayUnit.FlowRateUnit.PER_HOUR, SheetUnits.Basis.MOLE);
        return new SheetContext(SheetFixture.editor(sheet), new SheetState(sheet, null, null, 1.2, null),
                units, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, List.of());
    }

    @Test
    void relativeAmountsNormalizeTogetherWithoutChangingCarrierFlow() {
        var x = context();
        var before = x.editor().stream("FEED").feed();
        var axis = x.fluids().axis();
        int existing = axis.indexOf(before.amounts().keySet().iterator().next());
        var view = new Door.View();
        view.tab = 1;
        var door = StreamDoors.door(x, "FEED", view);
        var picker = door.glass().slots(new Rect(0, 0, 220, 100)).getFirst();
        int added = picker.choices().getFirst().id();
        door.actions().entry(picker.key(), Integer.toString(added));
        door.actions().entry("part/" + existing, "3");
        door.actions().entry("part/" + added, "1");

        var feed = x.editor().stream("FEED").feed();
        double flow = SheetContext.total(before);
        assertEquals(flow, SheetContext.total(feed), 1e-10);
        assertEquals(flow * .75, feed.amounts().get(axis.get(existing)), 1e-10);
        assertEquals(flow * .25, feed.amounts().get(axis.get(added)), 1e-10);
        assertEquals(before.temperature(), feed.temperature());
        assertEquals(before.pressure(), feed.pressure());
        door.actions().button("mass_basis");
        assertSame(feed, x.editor().stream("FEED").feed(), "A display-basis change must not write the sheet");
        door.actions().entry("part/" + existing, "2");
        door.actions().entry("part/" + added, "1");
        var mass = x.editor().stream("FEED").feed();
        assertEquals(flow, SheetContext.total(mass), 1e-10);
        assertEquals(2, mass.amounts().get(axis.get(existing)) * x.fluids().weight(existing)
                / (mass.amounts().get(axis.get(added)) * x.fluids().weight(added)), 1e-10);
    }

    @Test
    void solidGradesKeepExactSizeAndAbsoluteMassFlow() {
        var x = context();
        var before = x.editor().stream("FEED").feed();
        var view = new Door.View();
        view.tab = 2;
        var door = StreamDoors.door(x, "FEED", view);
        var picker = door.glass().slots(new Rect(0, 0, 220, 100)).getFirst();
        var selected = picker.choices().getFirst();
        door.actions().entry(picker.key(), Integer.toString(selected.id()));
        door.actions().entry("solid/0", "125.123456789");
        door.actions().entry("rate/0", "0.04");
        door.actions().entry("solid/0", "0");
        door.actions().entry("rate/0", "-2");
        var changed = x.editor().stream("FEED").feed();
        var grade = changed.solids().getFirst();
        assertEquals(selected.identifier(), grade.material());
        assertEquals("125.123456789", grade.micrometres());
        assertEquals(.04, grade.massFlow());
        assertEquals(before.amounts(), changed.amounts());
        door.actions().button("remove/solid/0");
        assertTrue(x.editor().stream("FEED").feed().solids().isEmpty());
    }
}
