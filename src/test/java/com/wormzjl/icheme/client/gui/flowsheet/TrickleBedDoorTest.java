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
        assertEquals(TrickleBedDoor.QUENCH_FLOW, s.quench(2).flow());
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
        assertTrue(button(door(x, view), "pick/" + at).latched(), "zone 2 names the reference: its key latched");
        door(x, view).actions().button("pick/0");
        assertEquals("Own trilobe", TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(1).catalyst(), "zone 2 picks the library's design by name");
        door(x, view).actions().button("pick/" + at);
        assertNotNull(x.editor().sheet().catalyst(TrickleBedUnit.REFERENCE_CATALYST), "the reference came into the library");
        assertEquals(TrickleBedUnit.REFERENCE_CATALYST, TrickleBedDoor.setup(x.editor().unit("R").params()).zones().get(1).catalyst());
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
        var l = com.wormzjl.icheme.client.gui.common.ReactorElevation.of(setup.spec(), ReactorGlass.strip(box));
        assertEquals("select/2", door.glass().click(box, l.cx(), (l.bounds()[2] + l.bounds()[3]) / 2.0));
        assertEquals("well/1", door.glass().click(box, l.left() - 3, l.wells()[1]));
        door.actions().button("select/2");
        door.actions().button("well/1");
        assertEquals(2, view.zone);
        assertEquals(1, view.well);
        assertEquals(0, view.tab, "a click on the strip stays on its page");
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
