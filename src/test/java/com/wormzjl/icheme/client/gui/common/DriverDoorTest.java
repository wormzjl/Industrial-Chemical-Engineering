package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.machine.ShaftTrain.Mode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A driver's own groups on its device page (owner 2026-12-12 and 2026-12-21), with the gates of a column builder: every text has
 * its English line; at every width the Overview's readings pane takes, nothing is cut, plates in one line, boxes and units in
 * line; each kind and mode shows its keys and entry for an editor; a reader's switch acts nowhere and it sets nothing.
 */
class DriverDoorTest {
    private static final Measure M = Measure.fixed(6);

    /** Every kind in every mode it offers, as an editor and a reader, running and stopped. */
    private static List<DriverDoor.Input> cases() {
        var out = new ArrayList<DriverDoor.Input>();
        for (var kind : DriverDoor.Kind.values())
            for (var mode : kind.modes())
                for (boolean edit : new boolean[]{true, false})
                    for (boolean running : new boolean[]{true, false})
                        out.add(input(kind, edit, running, mode));
        return out;
    }

    private static DriverDoor.Input input(DriverDoor.Kind kind, boolean edit, boolean running, Mode mode) {
        return kind == DriverDoor.Kind.PRIME_MOVER ? new DriverDoor.Input(kind, edit, running, mode, "30.0", "28.4", "bar", "28.4")
                : new DriverDoor.Input(kind, edit, running, mode, null, null, null, null);
    }

    private static Column place(DriverDoor.Input in, HeatControlColumn.Texts t, int width) {
        var pane = RotatingOverview.layout(width, 254).readings();
        return Column.place(VesselOverview.alignedUnits(DriverDoor.rows(in, t)), pane.x(), pane.y(), pane.w() - ScrollView.BAR - 4, M, Column.Metrics.COMPACT);
    }

    private static Map<String, Column.Placed> widgets(Column column) {
        var out = new LinkedHashMap<String, Column.Placed>();
        for (var p : column.rows())
            if (p.row() instanceof Column.Field || p.row() instanceof Column.Buttons || p.row() instanceof Column.Selector)
                for (var key : p.slots().keySet()) out.put(key, p);
        return out;
    }

    @Test
    void everyTextTheDoorNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var in : cases()) DriverDoor.rows(in, texts);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theDoorFitsTheReadingsPaneAtEverySupportedWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var in : cases())
            for (int width = 300; width <= 790; width += 7) {
                String what = in.kind() + " " + in.mode() + (in.canEdit() ? "" : " reader") + " at " + width;
                var column = place(in, texts, width);
                var bounds = column.bounds();
                for (var p : column.rows()) {
                    assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), what);
                    for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), what + ": a text cut: " + t);
                    for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, what + ": a box " + s);
                    if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), what + ": a plate in one line: " + g.title());
                }
                column.slots();
                DeviceColumnTest.assertInLine(column, what);
            }
    }

    @Test
    void eachKindHasItsSwitchModesAndEntry() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        // A steam turbine: Trip and Run, Speed, Flow and Pressure; its speed in rpm in Speed mode only; no fuel.
        var turbine = place(input(DriverDoor.Kind.STEAM_TURBINE, true, true, Mode.SPEED), texts, 464);
        var selector = selector(turbine);
        assertEquals(List.of("Trip", "Run"), List.of(selector.off().text(), selector.on().text()));
        assertTrue(selector.on().latched() && selector.target().active(), "Run stands, Trip acts");
        assertEquals(Set.of(DriverDoor.ON, "driver_mode:speed", "driver_mode:flow", "driver_mode:pressure", DriverDoor.SPEED), widgets(turbine).keySet());
        assertEquals(Set.of(DriverDoor.ON, "driver_mode:speed", "driver_mode:flow", "driver_mode:pressure"),
                widgets(place(input(DriverDoor.Kind.STEAM_TURBINE, true, true, Mode.REGULATE_FLOW), texts, 464)).keySet(),
                "Flow takes its target from the casing: no entry");
        assertFalse(turbine.slots().containsKey("driver:fuel_supply"), "a turbine burns no fuel");
        // A prime mover: Off and On, Speed and Duty; its speed in rpm, or its duty in %; its fuel supply.
        var speed = place(input(DriverDoor.Kind.PRIME_MOVER, true, false, Mode.SPEED), texts, 464);
        var off = selector(speed);
        assertEquals(List.of("Off", "On"), List.of(off.off().text(), off.on().text()));
        assertTrue(off.off().latched() && off.on().active(), "Off stands, On acts");
        assertEquals(Set.of(DriverDoor.ON, "driver_mode:speed", "driver_mode:duty", DriverDoor.SPEED), widgets(speed).keySet());
        var duty = place(input(DriverDoor.Kind.PRIME_MOVER, true, true, Mode.DUTY), texts, 464);
        assertEquals(Set.of(DriverDoor.ON, "driver_mode:speed", "driver_mode:duty", DriverDoor.DUTY), widgets(duty).keySet());
        var field = duty.rows().stream().map(Column.Placed::row).filter(Column.Field.class::isInstance).map(Column.Field.class::cast).findFirst().orElseThrow();
        assertEquals("%", field.unit());
        assertTrue(duty.slots().keySet().containsAll(List.of("driver:fuel_supply", "driver:fuel_required")), "its fuel supply and the supply full fuel needs");
        // Each kind's own Regulate hover: a prime mover's speaks of a duty, a turbine's of its casing.
        var hints = new LinkedHashMap<DriverDoor.Kind, String>();
        for (var kind : DriverDoor.Kind.values())
            for (var row : DriverDoor.rows(input(kind, true, true, Mode.SPEED), texts))
                if (row instanceof Column.Group g && g.title().equals(texts.get(MachineColumn.KEY + "regulate"))) hints.put(kind, g.hint());
        assertTrue(hints.get(DriverDoor.Kind.PRIME_MOVER).contains("duty"), hints.toString());
        assertTrue(hints.get(DriverDoor.Kind.STEAM_TURBINE).contains("pump or compressor"), hints.toString());
    }

    /**
     * A turbine regulates over its data cable as a motor does (owner 2026-12-21): its Flow and Pressure keys hover the drive's
     * own lines, which name the data cable, and its Regulate hover says so too.
     */
    @Test
    void aTurbinesFlowAndPressureFollowTheCasingItsDataCableReaches() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var hints = new LinkedHashMap<String, String>();
        String regulate = null;
        for (var row : DriverDoor.rows(input(DriverDoor.Kind.STEAM_TURBINE, true, true, Mode.REGULATE_FLOW), texts))
            if (row instanceof Column.Group g && g.title().equals(texts.get(MachineColumn.KEY + "regulate"))) {
                regulate = g.hint();
                for (var r : g.rows()) if (r instanceof Column.Buttons b) for (var k : b.buttons()) hints.put(k.key(), k.hint());
            }
        assertEquals(texts.get(MachineColumn.KEY + "regulate.flow.hint"), hints.get("driver_mode:flow"), hints.toString());
        assertEquals(texts.get(MachineColumn.KEY + "regulate.pressure.hint"), hints.get("driver_mode:pressure"), hints.toString());
        for (var hint : java.util.Arrays.asList(hints.get("driver_mode:flow"), hints.get("driver_mode:pressure"), regulate))
            assertTrue(hint != null && hint.contains("data cable"), hint);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void aReaderSetsNothing() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var in : cases()) {
            if (in.canEdit()) continue;
            var column = place(in, texts, 464);
            assertEquals(Set.of(DriverDoor.ON), widgets(column).keySet(), in.kind() + " reader: the switch alone");
            assertFalse(selector(column).target().active(), in.kind() + " reader's switch");
        }
    }

    @Test
    void theModeKeysNameTheirModes() {
        for (var kind : DriverDoor.Kind.values())
            for (var mode : kind.modes()) assertEquals(mode, DriverDoor.mode(DriverDoor.modeKey(mode)));
        assertNull(DriverDoor.mode(DriverDoor.ON));
        assertNull(DriverDoor.mode("driver_mode:none"));
        assertEquals(DriverDoor.Kind.STEAM_TURBINE, DriverDoor.Kind.of("STEAM_TURBINE"));
        assertEquals(DriverDoor.Kind.PRIME_MOVER, DriverDoor.Kind.of("GAS_TURBINE"));
        assertEquals(DriverDoor.Kind.PRIME_MOVER, DriverDoor.Kind.of("COMBUSTION_ENGINE"));
        assertNull(DriverDoor.Kind.of("MOTOR"), "a motor drives a casing: its page is its own");
        assertThrows(IllegalArgumentException.class, () -> input(DriverDoor.Kind.STEAM_TURBINE, true, true, Mode.DUTY), "a turbine holds no duty");
    }

    private static Column.Selector selector(Column column) {
        return column.rows().stream().map(Column.Placed::row).filter(Column.Selector.class::isInstance).map(Column.Selector.class::cast).findFirst().orElseThrow();
    }
}
