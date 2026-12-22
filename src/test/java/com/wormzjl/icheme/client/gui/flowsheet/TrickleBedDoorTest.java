package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactor designer, the trickle bed's door (batch 2026-12-11-catalyst-trickle-bed, S2): its five pages for an editor and a
 * reader, every text with its English line, the glass at the least window and the design size, the edits it writes, and the
 * Catalyst page's library route (the catalog's reference designs, Copy from item, a zone's pick by name). The fit at every width
 * is {@link SimulatorColumnsTest}'s.
 */
class TrickleBedDoorTest {
    /** Three zones of the reference catalyst (2, 5, 7 m) in a 2.5 m shell, a plain distributor and a quench under zone 2, three thermowells. */
    static Params threeZones() {
        String c = TrickleBedUnit.REFERENCE_CATALYST;
        return new Params(JsonParser.parseString("{\"diameter\": 2.5, \"pressure\": 6e6, \"age_hours\": 0,"
                + " \"zones\": [{\"height\": 2, \"catalyst\": \"" + c + "\"}, {\"height\": 5, \"catalyst\": \"" + c + "\"}, {\"height\": 7, \"catalyst\": \"" + c + "\"}],"
                + " \"quench\": [{\"on\": \"off\"}, {\"on\": \"on\", \"flow\": 1.2, \"capacity\": 3}],"
                + " \"thermowells\": [{\"zone\": 0, \"depth\": 1}, {\"zone\": 1, \"depth\": 4}, {\"zone\": 2, \"depth\": 6.5}]}").getAsJsonObject());
    }

    /** A host holding {@code held} in the player's hands; a reader where {@code reader}. */
    private record Host(boolean reads, List<@Nullable CatalystDesign> held) implements SimulatorHost {
        @Override public boolean reader() {
            return reads;
        }

        @Override public List<@Nullable CatalystDesign> heldCatalysts() {
            return held;
        }
    }

    private static Flowsheet sheet() {
        var units = List.of(new Flowsheet.Unit("R", TrickleBedUnit.TYPE, "R-201", 100, 60, threeZones()));
        return SheetEditor.withReference(new Flowsheet(SheetFixture.basis(), units, List.of(), FlowsheetSolver.Settings.DEFAULT), TrickleBedUnit.TYPE);
    }

    private static SheetContext context(SheetFixture.Texts texts, SimulatorHost host) {
        var editor = SheetFixture.editor(sheet());
        host.lock(editor);
        return new SheetContext(editor, new SheetState(editor.sheet(), null, null, 0, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, host, List.of());
    }

    private static Door door(SheetContext x, Door.View view) {
        return UnitDoors.door(x, "R", view);
    }

    private static Door page(SheetContext x, TrickleBedDoor.Page page) {
        var view = new Door.View();
        view.tab = page.ordinal();
        return door(x, view);
    }

    private static List<Column.Row> rows(List<Column.Row> rows) {
        var out = new ArrayList<Column.Row>();
        for (var row : rows) {
            out.add(row);
            if (row instanceof Column.Group g) out.addAll(rows(g.rows()));
        }
        return out;
    }

    private static List<Column.Button> buttons(Door door) {
        var out = new ArrayList<Column.Button>();
        for (var row : rows(door.columns().getFirst())) if (row instanceof Column.Buttons b) out.addAll(b.buttons());
        return out;
    }

    private static Column.Button button(Door door, String key) {
        return buttons(door).stream().filter(b -> b.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("no key " + key + " in " + buttons(door)));
    }

    private static List<Column.Choice> choices(Door door) {
        return rows(door.columns().getFirst()).stream().filter(r -> r instanceof Column.Choice).map(r -> (Column.Choice) r).toList();
    }

    private static List<Column.Setting> settings(Door door) {
        return rows(door.columns().getFirst()).stream().filter(r -> r instanceof Column.Setting).map(r -> (Column.Setting) r).toList();
    }

    /** A canvas that keeps each text with its box. */
    private static final class Recording implements Canvas {
        final List<String> texts = new ArrayList<>();
        final List<Rect> places = new ArrayList<>();
        private final Measure m;

        Recording(Measure m) {
            this.m = m;
        }

        @Override public Measure measure() {
            return m;
        }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
        }

        @Override public void text(String text, int x, int y, int argb) {
            texts.add(text);
            places.add(new Rect(x, y, m.width(text), 9));
        }

        @Override public void text(String text, float x, float y, float scale, int argb) {
            text(text, (int) x, (int) y, argb);
        }

        @Override public void clip(Rect area) {
        }

        @Override public void unclip() {
        }
    }

    @Test void everyPageNamesItsTextsInEnglishAndItsGlassDrawsInsideItself() {
        var texts = new SheetFixture.Texts();
        for (boolean reader : new boolean[]{false, true}) {
            var x = context(texts, new Host(reader, List.of()));
            for (var page : TrickleBedDoor.Page.values()) {
                var door = page(x, page);
                assertEquals(5, door.tabs().size(), page + ": five tabs");
                assertTrue(door.tabs().get(page.ordinal()).latched(), page + ": its own tab latched");
                for (int[] size : new int[][]{{FluidGuiLayout.imageWidth(320), FluidGuiLayout.imageHeight(240)}, {FluidGuiLayout.imageWidth(464), FluidGuiLayout.imageHeight(254)},
                        {SimulatorFrame.DOOR_W, SimulatorFrame.DOOR_H}}) {
                    var box = PanelSkin.LIGHT.well(new Recording(texts.measure), DoorFrame.glass(door, size[0], size[1]));
                    var canvas = new Recording(texts.measure);
                    door.glass().draw(canvas, PanelSkin.LIGHT, box);
                    // A glass that scrolls keeps its text beside its bar; nothing it writes is wider than the glass.
                    for (var place : canvas.places) assertTrue(place.x() >= box.x() && place.right() <= box.right(), page + " at " + size[0] + " by " + size[1] + ": a text past the glass " + place + " " + canvas.texts);
                }
            }
        }
        assertEquals(Set.of(), texts.missing, "every line the door asks for");
    }

    @Test void anEditorStepsTheSetupAndAReaderSeesItInLine() {
        var texts = new SheetFixture.Texts();
        var editor = page(context(texts, new Host(false, List.of())), TrickleBedDoor.Page.REACTOR);
        var reader = page(context(texts, new Host(true, List.of())), TrickleBedDoor.Page.REACTOR);
        for (var key : List.of("add_zone", "remove_zone", "quench/0/on", "quench/1/off", "space")) {
            assertTrue(button(editor, key).active(), "an editor's " + key);
            assertFalse(button(reader, key).active(), "a reader's " + key);
        }
        assertTrue(button(editor, "quench/1/on").latched(), "the quench under zone 2 stands on");
        assertTrue(button(reader, "zone/1").active(), "a reader still opens a zone's catalyst");
        assertEquals(List.of("height/0", "height/1", "height/2", "wells"), settings(editor).stream().map(Column.Setting::key).toList(), "a height a zone, then the points");
        assertTrue(settings(editor).stream().allMatch(Column.Setting::steps), "an editor's settings step");
        assertTrue(settings(reader).stream().noneMatch(Column.Setting::steps), "a reader's show their value in line, with no steppers");
        assertEquals(List.of("2", "5", "7"), settings(editor).subList(0, 3).stream().map(Column.Setting::value).toList(), "the zones' heights, m");
        assertEquals(Set.of("name", "diameter", "pressure", "flow/1", "capacity/1", "well_depth"), editor.values().keySet(), "the entries: no target, no temperature");
        assertEquals("1.2", editor.values().get("flow/1"));
    }

    @Test void theEditsWriteTheUnitsSettingsAndKeepItsRowsWhole() {
        var x = context(new SheetFixture.Texts(), new Host(false, List.of()));
        var view = new Door.View();
        door(x, view).actions().button("add_zone");
        var s = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(4, s.zones().size(), "a zone added");
        assertEquals(7, s.zones().get(3).height(), "it takes the last zone's height");
        door(x, view).actions().button("quench/2/on");
        s = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertTrue(s.quench(2).on(), "the new distributor quenches");
        assertEquals(TrickleBedDoor.quenchCapacity(s.diameter()), s.quench(2).capacity(), "a new valve is sized for the vessel");
        assertEquals(s.quench(2).capacity() / 2, s.quench(2).flow(), "its set starts at half");
        view.zone = 3;
        door(x, view).actions().button("remove_zone");
        s = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(3, s.zones().size());
        assertEquals(2, s.quench().size(), "the distributor above the zone taken away goes with it");
        door(x, view).actions().button("height/2-");
        assertEquals(6.5, TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(2).height(), "a step of 0.5 m");
        for (int i = 0; i < 20; i++) door(x, view).actions().button("height/2-");
        s = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(TrickleBedDoor.LEAST_HEIGHT, s.zones().get(2).height(), "a zone keeps its least height");
        assertTrue(s.wells().get(2).depth() <= TrickleBedDoor.LEAST_HEIGHT, "a thermowell deeper than its shorter zone stands at its bottom");
        door(x, view).actions().entry("flow/1", "2.5");
        assertEquals(2.5, TrickleBedDoor.setup(x.editor().unit("R").params()).quench(1).flow());
        door(x, view).actions().button("space");
        s = TrickleBedDoor.setup(x.editor().unit("R").params());
        double bed = s.bed();
        for (int j = 0; j < 3; j++) assertEquals(bed * (j + .5) / 3, s.depth(j), 1e-9, "TI-" + (j + 1) + " spaced evenly");
        // The setup still reads as the unit reads it.
        var library = x.editor().sheet().catalysts();
        assertDoesNotThrow(() -> TrickleBedUnit.design(x.editor().unit("R").params(), name -> library.stream().filter(c -> c.name().equals(name)).map(Flowsheet.Catalyst::design).findFirst().orElse(null)));
    }

    /** Remove zone takes the selected zone: its thermowells and the distributor above it go, the zones below keep theirs. */
    /** The designer numbers its thermowells as the built reactor's page and channels do: from the top down, whatever order they were added in. */
    @Test void thermowellsAreNumberedFromTheTopDown() {
        var x = SheetFixture.editor(sheet("{\"zones\": [{\"height\": 2}, {\"height\": 5}], \"thermowells\": [{\"zone\": 1, \"depth\": 3}, {\"zone\": 0, \"depth\": 1.5}, {\"zone\": 1, \"depth\": 0.5}, {\"zone\": 0, \"depth\": 0.5}]}"));
        var s = TrickleBedDoor.setup(x.unit("R").params());
        assertEquals(List.of("TI-4", "TI-2", "TI-3", "TI-1"), List.of(s.tag(0), s.tag(1), s.tag(2), s.tag(3)));
        assertEquals(List.of(3, 1, 2, 0), s.down(), "the rows from TI-1 down");
        assertArrayEquals(com.wormzjl.icheme.science.reactor.WellNumbers.numbers(new double[]{2, 5}, new int[]{1, 0, 1, 0}, new double[]{3, 1.5, .5, .5}), s.numbers(), "the built reactor's numbers");
    }

    @Test void removeZoneTakesTheSelectedZone() {
        var x = context(new SheetFixture.Texts(), new Host(false, List.of()));
        var view = new Door.View();
        var before = TrickleBedDoor.setup(x.editor().unit("R").params());
        view.zone = 1;
        door(x, view).actions().button("remove_zone");
        var after = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(List.of(before.zones().get(0), before.zones().get(2)), after.zones());
        assertEquals(List.of(before.quench(1)), after.quench(), "the distributor under the zone taken away stays, under the zone above it");
        assertEquals(before.wells().stream().filter(w -> w.zone() != 1).map(w -> new TrickleBedDoor.Well(w.zone() == 2 ? 1 : 0, w.depth())).toList(), after.wells());
        assertEquals(1, view.zone, "the zone that took its place is in hand");
        view.zone = 0;
        door(x, view).actions().button("remove_zone");
        after = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(List.of(before.zones().get(2)), after.zones());
        assertEquals(List.of(), after.quench());
    }

    /**
     * The door's limits are the reactor design's, so whatever it lets a player set can be checked, sent and built: no fifth zone
     * past {@link ReactorDesign#MOST_ZONES}, no zone past {@link ReactorDesign#TALLEST_ZONE}, a typed diameter brought within
     * the design's range onto a size the constructor builds, and the setup still a design {@link ReactorDesign#checked} takes.
     */
    @Test void theDoorsLimitsAreTheReactorDesigns() {
        assertEquals(ReactorDesign.MOST_ZONES, TrickleBedDoor.MOST_ZONES);
        assertEquals(ReactorDesign.MOST_THERMOWELLS, TrickleBedDoor.MOST_WELLS);
        assertEquals(ReactorDesign.SHORTEST_ZONE, TrickleBedDoor.LEAST_HEIGHT);
        assertEquals(ReactorDesign.TALLEST_ZONE, TrickleBedDoor.MOST_HEIGHT);
        var x = context(new SheetFixture.Texts(), new Host(false, List.of()));
        var view = new Door.View();
        for (int i = 0; i < 10; i++) door(x, view).actions().button("add_zone");
        var s = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(ReactorDesign.MOST_ZONES, s.zones().size(), "no zone past the design's most");
        for (int i = 0; i < 10; i++) door(x, view).actions().button("height/0+");
        assertEquals(ReactorDesign.TALLEST_ZONE, TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(0).height(), "no zone past the design's tallest");
        door(x, view).actions().entry("diameter", "9");
        assertEquals(ReactorDesign.WIDEST, TrickleBedDoor.setup(x.editor().unit("R").params()).diameter(), 1e-9, "a diameter past the widest is the widest");
        door(x, view).actions().entry("diameter", "2.4");
        double typed = TrickleBedDoor.setup(x.editor().unit("R").params()).diameter();
        var unit = com.wormzjl.icheme.science.equipment.UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR);
        assertEquals(unit.snap(typed), typed, 1e-9, "a typed diameter stands on a size the constructor builds");
        door(x, view).actions().entry("diameter", "0.1");
        assertEquals(ReactorDesign.NARROWEST, TrickleBedDoor.setup(x.editor().unit("R").params()).diameter(), 1e-9);
        var library = x.editor().sheet().catalysts();
        var design = TrickleBedUnit.design(x.editor().unit("R").params(), name -> library.stream().filter(c -> c.name().equals(name)).map(Flowsheet.Catalyst::design).findFirst().orElse(null));
        assertDoesNotThrow(() -> ReactorDesign.checked(design), "the door's reactor is one the design takes");
    }

    @Test void aZonePicksAReferenceDesignAndTheLibraryTakesItInOneStep() {
        var x = context(new SheetFixture.Texts(), new Host(false, List.of()));
        // A library holding only a design of the player's: the catalog's reference is offered after it.
        var own = new Flowsheet.Catalyst("Own trilobe", renamed(reference(), "Own trilobe"));
        x.editor().catalysts(List.of(own), null);
        var view = new Door.View();
        view.tab = TrickleBedDoor.Page.CATALYST.ordinal();
        view.zone = 1;
        var offers = TrickleBedDoor.offers(x.editor().sheet().catalysts(), TrickleBedDoor.references());
        assertEquals("Own trilobe", offers.getFirst().name(), "the sheet's own design first");
        int at = TrickleBedDoor.index(offers, TrickleBedUnit.REFERENCE_CATALYST);
        assertTrue(at > 0 && !offers.get(at).held(), "the catalog's reference design offered though the library lacks it");
        var chosen = choices(door(x, view)).get(1 + at);
        assertTrue(chosen.selected(), "zone 2 names the reference: chosen");
        assertEquals("pick/0", choices(door(x, view)).get(1).action(), "the player's own design is one press away");
        assertEquals(offers.size(), choices(door(x, view)).stream().skip(1).map(Column.Choice::title).distinct().count(), "no two designs read alike");
        door(x, view).actions().button("pick/0");
        assertEquals("Own trilobe", TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(1).catalyst(), "zone 2 picks the library's design by name");
        door(x, view).actions().button("pick/" + at);
        assertNotNull(x.editor().sheet().catalyst(TrickleBedUnit.REFERENCE_CATALYST), "the reference came into the library");
        assertEquals(TrickleBedUnit.REFERENCE_CATALYST, TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(1).catalyst());
        var before = x.editor().sheet();
        door(x, view).actions().button("pick/" + TrickleBedDoor.index(TrickleBedDoor.offers(before.catalysts(), TrickleBedDoor.references()), TrickleBedUnit.REFERENCE_CATALYST));
        assertSame(before, x.editor().sheet(), "the design a zone holds, pressed again, is no edit");
        x.editor().undo();
        assertNull(x.editor().sheet().catalyst(TrickleBedUnit.REFERENCE_CATALYST), "one undo takes the library's entry back");
        assertEquals("Own trilobe", TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(1).catalyst(), "and the zone's pick with it");
    }

    @Test void copyFromItemTakesTheHeldDesignUnderItsName() {
        var refs = TrickleBedDoor.references();
        var library = List.of(new Flowsheet.Catalyst(TrickleBedUnit.REFERENCE_CATALYST, reference()));
        var mine = renamed(reference(), "My trilobe");
        assertEquals("door.reactor.no_item", TrickleBedDoor.copy(library, refs, List.of()).refusal(), "nothing in the hands");
        assertEquals("door.reactor.blank_item", TrickleBedDoor.copy(library, refs, Arrays.asList((CatalystDesign) null)).refusal(), "a catalyst item with no design");
        var copied = TrickleBedDoor.copy(library, refs, Arrays.asList(null, mine));
        assertNull(copied.refusal(), "the off hand's design, where the main hand's carries none");
        assertEquals("My trilobe", copied.name());
        assertEquals(2, copied.library().size(), "the design joins the library");
        assertEquals(mine, copied.library().getLast().design());
        var again = TrickleBedDoor.copy(copied.library(), refs, List.of(mine));
        assertEquals("My trilobe", again.name(), "the same design again is the library's entry");
        assertEquals(2, again.library().size(), "and adds nothing");
        var other = renamed(withPore(mine, mine.poreDiameterMetres() * 1.5), "My trilobe");
        assertEquals("door.reactor.name_taken", TrickleBedDoor.copy(copied.library(), refs, List.of(other)).refusal(), "another design under a name the library uses");
        var clash = renamed(mine, TrickleBedUnit.REFERENCE_CATALYST);
        assertEquals("door.reactor.name_taken", TrickleBedDoor.copy(List.of(), refs, List.of(clash)).refusal(), "another design under a reference's name");
    }

    @Test void copyFromItemOnTheDoorFillsTheZoneOrSaysWhyOnTheLastRow() {
        var mine = renamed(reference(), "My trilobe");
        var x = context(new SheetFixture.Texts(), new Host(false, List.of(mine)));
        var view = new Door.View();
        view.tab = TrickleBedDoor.Page.CATALYST.ordinal();
        view.zone = 2;
        door(x, view).actions().button("copy_item");
        assertNull(view.refusal);
        assertEquals(mine, x.editor().sheet().catalyst("My trilobe").design(), "the held design in the library under its name");
        assertEquals("My trilobe", TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(2).catalyst(), "zone 3 holds it");
        var empty = context(new SheetFixture.Texts(), new Host(false, List.of()));
        var shown = door(empty, view);
        shown.actions().button("copy_item");
        assertEquals("door.reactor.no_item", view.refusal);
        var last = door(empty, view).columns().getFirst().getLast();
        assertInstanceOf(Column.Paragraph.class, last, "the refusal is the column's last row");
        view.press("tab/0");
        assertNull(view.refusal, "a change of tab clears it");
        view.tab = TrickleBedDoor.Page.CATALYST.ordinal();
        assertInstanceOf(Column.Gap.class, door(empty, view).columns().getFirst().getLast(), "its room kept while there is none");
    }

    @Test void aClickOnTheStripSelectsAZoneOrAThermowell() {
        var x = context(new SheetFixture.Texts(), new Host(false, List.of()));
        var view = new Door.View();
        var door = door(x, view);
        var box = new Rect(150, 72, 300, 132);
        var setup = TrickleBedDoor.setup(x.editor().unit("R").params());
        var l = com.wormzjl.icheme.client.gui.common.ReactorElevation.of(setup.spec(), com.wormzjl.icheme.client.gui.common.ReactorElevation.strip(box));
        assertEquals("select/2", door.glass().click(box, l.cx(), (l.bounds()[2] + l.bounds()[3]) / 2.0));
        assertEquals("well/1", door.glass().click(box, l.left() - 3, l.wells()[1]));
        door.actions().button("select/2");
        door.actions().button("well/1");
        assertEquals(2, view.zone);
        assertEquals(1, view.well);
        assertEquals(0, view.tab, "a click on the strip stays on its page");
    }

    // ---- The final review's rows ----

    private static Flowsheet sheet(String params) {
        var units = List.of(new Flowsheet.Unit("R", TrickleBedUnit.TYPE, "R-201", 100, 60, new Params(JsonParser.parseString(params).getAsJsonObject())));
        return SheetEditor.withReference(new Flowsheet(SheetFixture.basis(), units, List.of(), FlowsheetSolver.Settings.DEFAULT), TrickleBedUnit.TYPE);
    }

    private static SheetContext malformed(String wells) {
        var editor = SheetFixture.editor(sheet("{\"diameter\": 2.5, \"pressure\": 6e6, \"zones\": [{\"height\": 3}, {\"height\": 4}], \"quench\": [{\"on\": \"off\"}, {\"on\": \"on\", \"flow\": 1, \"capacity\": 2}, 7],"
                + " \"thermowells\": " + wells + "}"));
        var texts = new SheetFixture.Texts();
        return new SheetContext(editor, new SheetState(editor.sheet(), null, null, 0, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, new Host(false, List.of()), List.of());
    }

    /** FR-34: a row the door cannot read is dropped, so an edit lands on the thermowell it shows, and no key throws. */
    @Test void aMalformedSheetsEditsLandOnTheRowsShown() {
        var x = malformed("[{\"zone\": 9, \"depth\": 1}, {\"zone\": 0, \"depth\": 1}]");
        var shown = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(List.of(new TrickleBedDoor.Well(0, 1)), shown.wells());
        assertEquals(1, shown.quench().size(), "no distributor past the last zone but one");
        door(x, new Door.View()).actions().entry("well_depth", "2.5");
        var after = TrickleBedDoor.setup(x.editor().unit("R").params());
        assertEquals(List.of(new TrickleBedDoor.Well(0, 2.5)), after.wells(), "TI-1, the row shown, moved");
        assertEquals(2, after.zones().size(), "no zone was taken");
        assertEquals(1, x.editor().unit("R").params().json().getAsJsonArray("thermowells").size());
        assertEquals(1, x.editor().unit("R").params().json().getAsJsonArray("quench").size(), "the rows the unit would refuse are gone with the edit");
        for (var rows : List.of("[{\"zone\": \"top\"}, {\"zone\": 1, \"depth\": 3.5}]", "[3, {\"depth\": 1}, {\"zone\": 1, \"depth\": 3.5}]", "\"none\""))
            for (var key : List.of("height/1-", "remove_zone", "add_zone", "wells-", "wells+", "space", "quench/0/on", "pick/none", "pick/0")) {
                var bad = malformed(rows);
                assertDoesNotThrow(() -> door(bad, new Door.View()).actions().button(key), key + " on " + rows);
                var s = TrickleBedDoor.setup(bad.editor().unit("R").params());
                for (int j = 0; j < s.wells().size(); j++) assertTrue(Double.isFinite(s.depth(j)), key + " on " + rows);
            }
        var stepped = malformed("[{\"zone\": \"top\"}, {\"zone\": 1, \"depth\": 4}]");
        door(stepped, new Door.View()).actions().button("height/1-");
        assertEquals(List.of(new TrickleBedDoor.Well(1, 3.5)), TrickleBedDoor.setup(stepped.editor().unit("R").params()).wells(), "the shorter zone's thermowell stands at its bottom");
        // A zone whose height does not read takes no NaN depth.
        var flat = SheetFixture.editor(sheet("{\"zones\": [{\"height\": \"tall\"}], \"thermowells\": [{\"zone\": 0, \"depth\": 1}]}"));
        assertEquals(new TrickleBedDoor.Well(0, 0), TrickleBedDoor.place(TrickleBedDoor.setup(flat.unit("R").params()), 1));
    }

    /** {@link #sheet()} on a run that read {@code readings} for the reactor; the lives, whether they are in hand, and a rating as given. */
    private static SheetContext ran(SheetFixture.Texts texts, java.util.Map<String, Double> readings, @Nullable SimulatorRunner.Lives.Units units, boolean working, boolean stale) {
        var ran = sheet();
        var report = new com.wormzjl.icheme.science.flowsheet.Report();
        readings.forEach(report::reading);
        var run = new com.wormzjl.icheme.science.flowsheet.FlowsheetRun(com.wormzjl.icheme.science.flowsheet.FlowsheetRun.Status.STEADY, java.util.Map.of(),
                java.util.Map.of("R", com.wormzjl.icheme.science.flowsheet.FlowsheetRun.Outcome.SOLVED), java.util.Map.of("R", report), List.of(), List.of(), 0, 0, 0, 0, 0, List.of(), List.of());
        var finished = new SimulatorHost.Finished(ran, run, 1);
        var rating = new com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.SizedUnit(null, new com.wormzjl.icheme.science.flowsheet.sizing.Rating(List.of(
                new com.wormzjl.icheme.science.flowsheet.sizing.Reading(com.wormzjl.icheme.science.flowsheet.sizing.Limit.REACTOR_QUENCH, 1, Double.NEGATIVE_INFINITY, 2)), java.util.Map.of()));
        var host = new SimulatorHost() {
            @Override public Finished last() {
                return finished;
            }

            @Override public SimulatorRunner.Rated rated() {
                return new SimulatorRunner.Rated(ran, finished, new com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.Sized(java.util.Map.of(), java.util.Map.of("R", rating), List.of()), false);
            }

            @Override public SimulatorRunner.Lives lives() {
                return units == null ? null : new SimulatorRunner.Lives(finished, units);
            }

            @Override public boolean working() {
                return working;
            }
        };
        var editor = SheetFixture.editor(ran);
        if (stale) editor.set("R", "diameter", 3, null);
        return new SheetContext(editor, new SheetState(editor.sheet(), ran, run, 1, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, host, List.of());
    }

    /** The designer on a run with its life, one zone plugged, for an editor; and as a reader opens it: what the tours' gate walks. */
    static List<SheetContext> ranAndReader() {
        var texts = new SheetFixture.Texts();
        var life = new TrickleBedUnit.Life(List.of(new TrickleBedUnit.LifeStep(0, 1e-5, 1e5, 1), new TrickleBedUnit.LifeStep(500, 2e-5, 1e5, .7)), new double[]{500, Double.NaN, Double.NaN}, Double.NaN, "", null);
        var editor = ran(texts, java.util.Map.of(), lived(life), false, false);
        var locked = ran(texts, java.util.Map.of(), lived(life), false, false);
        new Host(true, List.of()).lock(locked.editor());
        return List.of(editor, locked);
    }

    private static String glass(SheetContext x, TrickleBedDoor.Page page, int width) {
        var canvas = new Recording(x.m());
        page(x, page).glass().draw(canvas, PanelSkin.LIGHT, new Rect(150, 72, width, 160));
        return String.join(" ", canvas.texts);
    }

    /** FR-31: a unit changed since its run shows no limits, as its other pages show no results. */
    @Test void theLimitsHoldForTheRunShown() {
        var texts = new SheetFixture.Texts();
        String rate = texts.get("flowsheet.door.reactor.rate");
        assertFalse(glass(ran(texts, java.util.Map.of(), null, false, false), TrickleBedDoor.Page.EQUIPMENT, 300).contains(rate.substring(0, 13)));
        assertTrue(rate.startsWith(glass(ran(texts, java.util.Map.of(), null, false, true), TrickleBedDoor.Page.EQUIPMENT, 300)));
    }

    /** FR-32, FR-40: the door and the glass give one line for one reason; while the lives are in hand the glass says so. */
    @Test void theLifesLineIsOneOnTheDoorAndTheGlass() {
        var texts = new SheetFixture.Texts();
        double[] none = {Double.NaN, Double.NaN, Double.NaN};
        var cases = new java.util.LinkedHashMap<String, SimulatorRunner.Lives.Units>();
        cases.put("life_empty", lived(new TrickleBedUnit.Life(List.of(), none, Double.NaN, "", TrickleBedUnit.Life.None.NO_CATALYST)));
        cases.put("life_no_feed", lived(new TrickleBedUnit.Life(List.of(), none, Double.NaN, "", TrickleBedUnit.Life.None.NO_FEED)));
        cases.put("life_refused", lived(new TrickleBedUnit.Life(List.of(), none, 0, "no flash", null)));
        cases.put("life_none", null);
        cases.forEach((key, units) -> {
            var x = ran(texts, java.util.Map.of(), units, false, false);
            String line = texts.get("flowsheet.door.reactor." + key);
            assertEquals(line, glass(x, TrickleBedDoor.Page.LIFE, 300), key + " on the glass");
            assertTrue(rows(page(x, TrickleBedDoor.Page.LIFE).columns().getFirst()).stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(line)), key + " on the door");
        });
        var refused = new SimulatorRunner.Lives.Units(java.util.Map.of(), java.util.Map.of("R", "java.lang.StackOverflowError"));
        assertEquals(texts.get("flowsheet.door.reactor.life_refused"), glass(ran(texts, java.util.Map.of(), refused, false, false), TrickleBedDoor.Page.LIFE, 300));
        String working = texts.get("flowsheet.door.reactor.life_working");
        assertEquals(working, glass(ran(texts, java.util.Map.of(), null, true, false), TrickleBedDoor.Page.LIFE, 300));
        assertNotEquals(working, glass(ran(texts, java.util.Map.of(), null, true, true), TrickleBedDoor.Page.LIFE, 300), "not for a unit changed since");
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    private static SimulatorRunner.Lives.Units lived(TrickleBedUnit.Life life) {
        return new SimulatorRunner.Lives.Units(java.util.Map.of("R", life), java.util.Map.of());
    }

    /** FR-36: the set is a share of the wired quench, so the door and the callout show what the distributor takes beside it. */
    @Test void aQuenchShowsWhatItTakesBesideItsSet() {
        var texts = new SheetFixture.Texts();
        var x = ran(texts, java.util.Map.of(TrickleBedUnit.quenchFlow(0), 0., TrickleBedUnit.quenchFlow(1), 3.), null, false, false);
        var taken = rows(page(x, TrickleBedDoor.Page.REACTOR).columns().getFirst()).stream().filter(r -> r instanceof Column.Reading m && m.key().startsWith("meter:taken/")).map(r -> (Column.Reading) r).toList();
        assertEquals(1, taken.size(), "one a distributor that quenches");
        assertEquals("3", taken.getFirst().value().replaceAll("\\.?0*$", ""), "what it takes, not its set of 1.2");
        assertTrue(glass(x, TrickleBedDoor.Page.REACTOR, 400).contains(texts.get("flowsheet.door.reactor.callout_taking", "1.20", "3.00")));
        String narrow = glass(x, TrickleBedDoor.Page.REACTOR, com.wormzjl.icheme.client.gui.common.ReactorElevation.STRIP + 118);
        assertTrue(narrow.contains("1.20") && narrow.contains("3.00"), narrow);
        var before = glass(context(texts, new Host(false, List.of())), TrickleBedDoor.Page.REACTOR, 400);
        assertTrue(before.contains(texts.get("flowsheet.door.reactor.callout_quench", "1.20")), before);
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    /** FR-37: four zones that plug together have a mark a row. */
    @Test void fourPluggedZonesMarksStandApart() {
        var texts = new SheetFixture.Texts();
        var steps = new ArrayList<TrickleBedUnit.LifeStep>();
        for (int i = 0; i <= 16; i++) steps.add(new TrickleBedUnit.LifeStep(500 * i, 1e-5, 1e5 + i, .8));
        var life = new TrickleBedUnit.Life(steps, new double[]{6000, 6000, 6000, 6000}, Double.NaN, "", null);
        var canvas = new Recording(texts.measure);
        page(ran(texts, java.util.Map.of(), lived(life), false, false), TrickleBedDoor.Page.LIFE).glass().draw(canvas, PanelSkin.LIGHT, new Rect(150, 72, 300, 160));
        var marks = new ArrayList<Rect>();
        for (int i = 0; i < canvas.texts.size(); i++)
            for (int z = 1; z <= 4; z++) if (canvas.texts.get(i).equals(texts.get("flowsheet.door.reactor.plugged_mark", z))) marks.add(canvas.places.get(i));
        assertEquals(4, marks.size());
        assertEquals(4, marks.stream().map(Rect::y).distinct().count(), "a row each");
    }

    private static CatalystDesign reference() {
        return SheetFixture.CATALOG.catalysts().designs().get(TrickleBedUnit.REFERENCE_CATALYST).design();
    }

    private static CatalystDesign renamed(CatalystDesign d, String name) {
        return new CatalystDesign(name, d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(), d.loadings(), d.additives(),
                d.preparation(), d.zeolite(), d.delivery(), d.texture());
    }

    private static CatalystDesign withPore(CatalystDesign d, double pore) {
        return new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), pore, d.macroporeShare(), d.loadings(), d.additives(),
                d.preparation(), d.zeolite(), d.delivery(), d.texture());
    }
}
