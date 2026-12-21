package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Category;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Equipment;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.flowsheet.SizingCoverageTest;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ConstructorDefaults;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.equipment.TurbineExhaustLayout;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.equipment.VesselPlacement.Form;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The equipment constructor's panel on the GUI kit (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md order 3): every text
 * it names has its English line; every page of every kind fits the door, at full width and narrowed for its bar, with
 * no text cut, steppers of 14 px and other widgets of 40, plates in one line and boxes and units in line; each page
 * shows its keys, the current positions latched; the widgets keep their slots while the values and the labels that
 * follow them change; the footer and the key beside the title fit.
 */
class ConstructorColumnTest {
    private static final Measure M = Measure.fixed(6);

    @Test void heatExchangerSubTypesShareTheOneMajorEquipmentEntry() {
        var texts=new HeatControlColumnTest.Recording("gui.icheme.");
        var type=com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW;
        var design=new ConstructorColumn.Design(Form.EXCHANGER,1.5,6,2,3,0,0,ProcessUnit.Bank.ONE,null,
                new ConstructorColumn.Outlet(1,0,STANDING),16,com.wormzjl.icheme.science.equipment.TowerBank.ONE,MachineDuty.NONE,type);
        var buttons=ConstructorColumn.buttons(ConstructorColumn.design(design,texts).rows());
        assertEquals(1,java.util.Arrays.stream(Equipment.values()).filter(e->e==Equipment.EXCHANGER).count());
        for(var subtype:com.wormzjl.icheme.science.equipment.ExchangerType.CATALOG) {
            var button=buttons.stream().filter(b->b.key().equals("exchanger:"+subtype.name())).findFirst().orElseThrow();
            assertEquals(subtype==type,button.latched());
        }
        var choices = buttons.stream().filter(button -> button.key().startsWith("bypass:")).toList();
        assertEquals(List.of("bypass:NONE", "bypass:TUBE_PAIRED", "bypass:SHELL_PAIRED"), choices.stream().map(Column.Button::key).toList());
        assertEquals(List.of("bypass:NONE"), choices.stream().filter(Column.Button::latched).map(Column.Button::key).toList());
    }
    @Test void deconstructionNamesItsPhysicalTargetAndDisablesMissingOrPendingTargets() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var page = ConstructorColumn.design(design(Form.VERTICAL, 2, 4, 2, 1, 0, 0), t);
        for (var target : List.of(new ConstructorColumn.Removal(null, "", 0, false),
                new ConstructorColumn.Removal("V-101 · Drum", "4, 64, 8", 382, false),
                new ConstructorColumn.Removal("V-101 · Drum", "4, 64, 8", 382, true))) {
            var shown = ConstructorColumn.withRemoval(page, target, t);
            // WP4 of batch 2026-11-16-fouling-corrosion: Repair stands beside Deconstruct, off with it.
            for (var key : List.of("deconstruct", "repair")) {
                var button = ConstructorColumn.buttons(shown.rows()).stream().filter(b -> b.key().equals(key)).findFirst().orElseThrow();
                assertEquals(target.target() != null && !target.waiting(), button.active(), key);
            }
            for (int width : new int[]{ConstructorColumn.WIDTH, ConstructorColumn.WIDTH - BAR}) {
                var placed = Column.place(shown.rows(), 0, 0, width, M, Column.Metrics.COMPACT);
                assertTrue(placed.bounds().w() <= width);
            }
        }
    }

    /** The door's height in the renders (464 by 254 GUI px), and the room the view's bar takes where a column scrolls. */
    private static final int HEIGHT = 254, BAR = ScrollView.BAR + 4;
    private static final List<String> STANDING = List.of("front", "right", "back", "left"), LYING = List.of("front", "top", "back", "bottom");
    private static final String[] ROLES = {"reflux", "feed", "pumparound_draw", "return", "vapour_return", "draw", "steam", "bottoms"};

    private record Case(String name, ConstructorColumn.Page page) {
    }

    static ConstructorColumn.Design design(Form form, double diameter, int length, int support, int forward, int right, int up) {
        return design(form, diameter, length, support, forward, right, up, false);
    }

    /**
     * A machine's design point at these sizes; {@code largest}, every setting stepped to its end, the most poles, the
     * variable drive and VHP steam (the widest values); {@link MachineDuty#NONE} for another form.
     */
    private static MachineDuty duty(Form form, double size, int length, boolean largest) {
        if (!form.designed() || !UnitDesign.of(form.kind()).hasDuty()) return MachineDuty.NONE;
        var u = UnitDesign.of(form.kind());
        var d = u.duty(size, length);
        if (!largest) return d;
        if (d.steam() != null) d = d.withSteam(MachineDuty.Steam.VHP);
        for (var setting : List.of("flow", "head", "power", "exhaust")) d = u.step(d, setting, 1000);
        if (d.poles() != 0) d = d.withPoles(form.kind() == EquipmentShape.Kind.PUMP ? 4 : 8);
        return form.kind() == EquipmentShape.Kind.MOTOR ? d.withDrive(MachineDuty.Drive.VARIABLE) : d;
    }

    private static ConstructorColumn.Design design(Form form, double diameter, int length, int support, int forward, int right, int up, boolean largest) {
        var outlet = form == Form.TRICKLE_BED_REACTOR ? new ConstructorColumn.Outlet(0b1011, 3, STANDING) : new ConstructorColumn.Outlet(1, 0, STANDING);
        var column = form.column() ? new ConstructorColumn.Imported(diameter, length + 2, length / 2 + 1) : null;
        return new ConstructorColumn.Design(form, diameter, length, support, forward, right, up, new ProcessUnit.Bank(right == 0 ? 1 : ProcessUnit.Bank.MAX_PARALLEL,
                right == 0 ? 1 : ProcessUnit.Bank.MAX_SERIES), column, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE, duty(form, diameter, length, largest));
    }

    /** Every form at its least and its largest sizes and places, the right and up shifts at their least. */
    static List<ConstructorColumn.Design> designs() {
        var out = new ArrayList<ConstructorColumn.Design>();
        for (var form : Form.values()) {
            if (form.designed()) {
                var d = UnitDesign.of(form.kind());
                out.add(design(form, d.minSize(), d.minLength(d.minSize()), 1, 1, 0, 0));
                out.add(design(form, d.maxSize(), d.maxLength(d.maxSize()), 16, VesselPlacement.MAX_FORWARD, -VesselPlacement.MAX_SHIFT, -VesselPlacement.MAX_SHIFT, true));
            } else {
                out.add(design(form, 0.5, 1, 1, 1, 0, 0));
                out.add(design(form, form.column() ? 15 : 10, 64, 16, VesselPlacement.MAX_FORWARD, -VesselPlacement.MAX_SHIFT, -VesselPlacement.MAX_SHIFT));
            }
        }
        // A kettle in steam service (plan 3.10) at its smallest and largest (the pairs feed the slot sweep).
        var kettle = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        out.add(serviced(design(Form.KETTLE, kettle.minSize(), kettle.minLength(kettle.minSize()), 1, 1, 0, 0), EquipmentShape.Service.STEAM_GENERATOR));
        out.add(serviced(design(Form.KETTLE, kettle.maxSize(), kettle.maxLength(kettle.maxSize()), 16, VesselPlacement.MAX_FORWARD, -VesselPlacement.MAX_SHIFT,
                -VesselPlacement.MAX_SHIFT, true), EquipmentShape.Service.STEAM_GENERATOR));
        return out;
    }

    /** {@code d} with a trickle bed's stated zones {@code zones}. */
    static ConstructorColumn.Design zoned(ConstructorColumn.Design d, List<ConstructorColumn.Zone> zones) {
        return new ConstructorColumn.Design(d.form(), d.diameter(), d.length(), d.support(), d.forward(), d.right(), d.up(), d.bank(), d.column(), d.outlet(), d.reach(),
                d.towerBank(), d.duty(), d.exchangerType(), d.still(), d.material(), d.exchangerBypass(), d.operatingPressure(), d.service(), zones);
    }

    /** Every paragraph of {@code rows}, inside their groups too. */
    private static List<String> paragraphs(List<Column.Row> rows) {
        var out = new ArrayList<String>();
        for (var row : rows) {
            if (row instanceof Column.Paragraph p) out.add(p.text());
            if (row instanceof Column.Group g) out.addAll(paragraphs(g.rows()));
        }
        return out;
    }

    /**
     * A trickle bed's design page (shape fields 21, W1.7): a manual draft keeps its diameter, beds and skirt rows and shows no
     * zones; a draft with stated zones (a simulator's import) keeps the same rows and adds one reading row of each zone's
     * height and catalyst, top first. The zones are shown, never stepped.
     */
    @Test void aTrickleBedShowsItsStatedZonesInOneReadingRow() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var manual = design(Form.TRICKLE_BED_REACTOR, 3, 3, 5, 1, 0, 0);
        var plain = ConstructorColumn.design(manual, t);
        var zoned = ConstructorColumn.design(zoned(manual, List.of(new ConstructorColumn.Zone(3.5, 24.74), new ConstructorColumn.Zone(4.5, 31.81),
                new ConstructorColumn.Zone(6, 42.41))), t);
        assertEquals(ConstructorColumn.buttons(plain.rows()).stream().map(Column.Button::key).toList(),
                ConstructorColumn.buttons(zoned.rows()).stream().map(Column.Button::key).toList(), "the same rows and keys");
        var before = paragraphs(plain.rows());
        var after = paragraphs(zoned.rows());
        assertEquals(before.size() + 1, after.size());
        var row = after.stream().filter(p -> !before.contains(p)).findFirst().orElseThrow();
        assertEquals("Zones, top first: 3.5, 4.5, 6.0 m high, " + String.join(", ", UnitDesign.number(24.74), UnitDesign.number(31.81), UnitDesign.number(42.41))
                + " m³ of catalyst", row);
        assertTrue(t.missing.isEmpty(), t.missing.toString());
        // Four zones at the largest size, the widest row: inside the door at its width and narrowed for its bar.
        var reactor = UnitDesign.of(EquipmentShape.Kind.TRICKLE_BED_REACTOR);
        var widest = ConstructorColumn.design(zoned(design(Form.TRICKLE_BED_REACTOR, reactor.maxSize(), 4, 16, VesselPlacement.MAX_FORWARD, -VesselPlacement.MAX_SHIFT,
                -VesselPlacement.MAX_SHIFT, true), List.of(new ConstructorColumn.Zone(6.5, 127.6), new ConstructorColumn.Zone(7, 137.4),
                new ConstructorColumn.Zone(7, 137.4), new ConstructorColumn.Zone(7, 137.4))), t);
        for (int width : new int[]{ConstructorColumn.WIDTH, ConstructorColumn.WIDTH - BAR})
            assertTrue(Column.place(widest.rows(), 0, 0, width, M, Column.Metrics.COMPACT).bounds().w() <= width, "at " + width);
    }

    /** Every setting of {@code rows} by its key, inside their groups too. */
    private static Map<String, Column.Setting> settings(List<Column.Row> rows) {
        var out = new LinkedHashMap<String, Column.Setting>();
        for (var row : rows) {
            if (row instanceof Column.Setting s) out.put(s.key(), s);
            if (row instanceof Column.Group g) out.putAll(settings(g.rows()));
        }
        return out;
    }

    /**
     * An imported trickle bed (S1.6) builds its design's diameter and a bed a zone, whatever the draft's sizes: like a column's
     * imported diameter and trays, its Diameter and Beds are shown without steppers, each with its own hover, the beds the
     * zones' count. Its skirt stays stepped; a manual draft steps all three.
     */
    @Test void anImportedTrickleBedShowsItsDiameterAndBedsWithoutSteppers() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var manual = design(Form.TRICKLE_BED_REACTOR, 3, 3, 5, 1, 0, 0);
        var plain = settings(ConstructorColumn.design(manual, t).rows());
        for (var key : List.of("size", "length", "support")) assertTrue(plain.get(key).steps(), key + " stepped on a manual draft");
        var imported = settings(ConstructorColumn.design(zoned(manual, List.of(new ConstructorColumn.Zone(3.5, 24.74), new ConstructorColumn.Zone(4.5, 31.81))), t).rows());
        var size = imported.get("size");
        var beds = imported.get("length");
        assertFalse(size.steps(), "the imported diameter is shown, not stepped");
        assertFalse(beds.steps(), "the imported beds are shown, not stepped");
        assertTrue(imported.get("support").steps(), "the skirt stays the player's");
        assertEquals(plain.get("size").label(), size.label());
        assertEquals(plain.get("length").label(), beds.label());
        assertEquals("2", beds.value(), "a bed a stated zone");
        assertEquals(t.get(ConstructorColumn.KEY + "trickle_bed_reactor.diameter.imported.hint"), size.hint());
        assertEquals(t.get(ConstructorColumn.KEY + "trickle_bed_reactor.beds.imported.hint"), beds.hint());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** {@code d} with a kettle's service {@code service}. */
    static ConstructorColumn.Design serviced(ConstructorColumn.Design d, EquipmentShape.Service service) {
        return new ConstructorColumn.Design(d.form(), d.diameter(), d.length(), d.support(), d.forward(), d.right(), d.up(), d.bank(), d.column(), d.outlet(), d.reach(),
                d.towerBank(), d.duty(), d.exchangerType(), d.still(), d.material(), d.exchangerBypass(), d.operatingPressure(), service);
    }

    /**
     * A kettle's Service (plan 3.10): Reboiler and Steam generator, the draft's latched and the other a key that moves it
     * there, in a group right after the kettle's Size; no other form shows it.
     */
    @Test void aKettleChoosesItsServiceBesideItsSize() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var kettle = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        var reboiler = design(Form.KETTLE, kettle.minSize(), kettle.minLength(kettle.minSize()), 1, 1, 0, 0);
        for (var service : EquipmentShape.Service.values()) {
            var page = ConstructorColumn.design(serviced(reboiler, service), t);
            var keys = buttons(page);
            for (var other : EquipmentShape.Service.values()) {
                var button = keys.get("service:" + other.name());
                assertNotNull(button, "the key of " + other);
                assertEquals(other == service, button.latched(), other + " latched only where it is the draft's");
                assertEquals(other != service, button.active(), other + " is a key only where it moves the draft");
            }
            int size = -1, chosen = -1;
            for (int i = 0; i < page.rows().size(); i++)
                if (page.rows().get(i) instanceof Column.Group g) {
                    if (g.title().equals(t.get(ConstructorColumn.KEY + "group.size"))) size = i;
                    if (g.title().equals(t.get(ConstructorColumn.KEY + "service"))) chosen = i;
                }
            assertEquals(size + 1, chosen, "the Service group follows the Size group");
        }
        assertEquals(t.get(ConstructorColumn.KEY + "service.steam_generator"), buttons(ConstructorColumn.design(reboiler, t)).get("service:STEAM_GENERATOR").text());
        for (var form : List.of(Form.EXCHANGER, Form.VERTICAL, Form.PUMP))
            assertTrue(buttons(ConstructorColumn.design(design(form, form.designed() ? UnitDesign.of(form.kind()).minSize() : 2, 4, 2, 1, 0, 0), t)).keySet().stream()
                    .noneMatch(k -> k.startsWith("service:")), form + " shows no service");
    }

    private static ConstructorColumn.Connections connections(int count, int selected, boolean horizontal, int offset, String way, boolean room, boolean boot, int outlets) {
        return new ConstructorColumn.Connections(count, selected, 2, horizontal ? LYING : STANDING, "12.5", horizontal, offset, way, count < 6, room, boot,
                new ConstructorColumn.Outlet(outlets, 1, STANDING));
    }

    static List<ConstructorColumn.Connections> connectionCases() {
        return List.of(connections(0, 0, false, 0, null, false, false, 1), connections(0, 0, true, 0, null, true, false, 1),
                connections(2, 1, false, 0, null, false, false, 0b1011), connections(6, 5, false, -3, "left", false, false, 1),
                connections(3, 0, true, 2, "bottom", true, true, 1), connections(3, 2, true, -2, "front", false, false, 1),
                padded(connections(2, 1, false, 0, null, false, false, 0b1011)), padded(connections(3, 0, true, 2, "bottom", true, true, 1)));
    }

    /** {@code c} with a demister (batch 2026-11-17-three-phase-separator). */
    private static ConstructorColumn.Connections padded(ConstructorColumn.Connections c) {
        return new ConstructorColumn.Connections(c.count(), c.selected(), c.side(), c.words(), c.station(), c.horizontal(), c.offset(), c.way(), c.addable(), c.bootRoom(), c.boot(),
                c.outlet(), true);
    }

    static ConstructorColumn.Nozzles nozzles(String role, boolean placed, boolean turned, int count) {
        var shown = new ConstructorColumn.Nozzle(role, 9, placed, "41.5", new UnitDesign.Line("nozzle.sump_in", 53), turned, 3, 1);
        return new ConstructorColumn.Nozzles(count, count - 1, shown, STANDING, turned ? 3 : 0);
    }

    private static List<Case> cases(HeatControlColumn.Texts t) {
        var out = new ArrayList<Case>();
        for (var shown : Category.values())
            for (var current : new Equipment[]{Equipment.VERTICAL_DRUM, Equipment.FIXED_BED_GASIFIER})
                out.add(new Case("choose " + shown + " " + current, ConstructorColumn.choose(shown, current, 16, t)));
        for (var d : designs()) out.add(new Case("design " + d.form() + " " + d.diameter(), ConstructorColumn.design(d, t)));
        for (var c : connectionCases()) out.add(new Case("connections " + c, ConstructorColumn.connections(c, t)));
        out.add(new Case("no nozzles", ConstructorColumn.nozzles(new ConstructorColumn.Nozzles(0, 0, null, STANDING, 0), t)));
        for (var role : ROLES)
            for (boolean turned : new boolean[]{false, true}) out.add(new Case("nozzle " + role + " " + turned, ConstructorColumn.nozzles(nozzles(role, !turned, turned, 14), t)));
        for (int channel : new int[]{0, 1}) out.add(new Case("paint " + channel, ConstructorColumn.paint(channel, t)));
        out.add(new Case("templates", ConstructorColumn.templates(TEMPLATES, 0, t)));
        out.add(new Case("no templates, files unreadable", ConstructorColumn.templates(List.of(), 3, t)));
        out.add(new Case("imports", ConstructorColumn.imports(imports(t), t)));
        // Brief 16: a longer member name than today's, written out in full, wraps beside its mark at 172 and 172 less the bar.
        var longest = ConstructorColumn.listed(new SentDesign("U-110", "pa 12 cooler", 12, sent().getLast().shape(), null), t);
        out.add(new Case("imports, a long name", ConstructorColumn.imports(List.of(longest), t)));
        out.add(new Case("no imports", ConstructorColumn.imports(List.of(), t)));
        var removal = new ConstructorColumn.Removal("V-101 · Vertical drum", "12, 64, -8", 382, false);
        out.add(new Case("deconstruction on design", ConstructorColumn.withRemoval(ConstructorColumn.design(design(Form.VERTICAL, 2, 4, 2, 1, 0, 0), t), removal, t)));
        out.add(new Case("deconstruction on choice", ConstructorColumn.withRemoval(ConstructorColumn.choose(Category.VESSELS, Equipment.COLUMN, 16, t), removal, t)));
        var distant = new ConstructorColumn.Removal("V-101 · Very long equipment name at the world border", "-29999980, -64, 29999980", 1000000, false,
                "You do not have permission to deconstruct every cell of this equipment.", true);
        out.add(new Case("deconstruction at world border with error", ConstructorColumn.withRemoval(ConstructorColumn.choose(Category.VESSELS, Equipment.COLUMN, 16, t), distant, t)));
        // WP4: the structure's wall left and words after the keys, a refusal of its Repair under them.
        var worn = new ConstructorColumn.Removal("V-101 · Vertical drum", "12, 64, -8", 382, false, "Drain and depressure its vessels first.", true, .97, "LEAKING · FAILED");
        out.add(new Case("repair with wall state and refusal", ConstructorColumn.withRemoval(ConstructorColumn.design(design(Form.VERTICAL, 2, 4, 2, 1, 0, 0), t), worn, t)));
        return out;
    }

    /**
     * What a simulator holds, as Send to block stores it: the calculator's untagged design, then every size the stage proposes, as a unit, a
     * member with its count, or a column. Each named on the page as {@link ConstructorColumn#listed} names it.
     */
    private static List<SentDesign> sent() {
        var out = new ArrayList<SentDesign>();
        for (var size : SizingCoverageTest.samples()) {
            var shape = size.shape();
            if (shape == null) continue;
            if (size instanceof ColumnSizing.Size c) {
                var design = new ColumnDesign(c.layout(), c.diameter());
                out.addFirst(SentDesign.column("", design));
                out.add(SentDesign.column("T-101", design));
            } else out.add(new SentDesign("U-10" + out.size(), out.size() % 2 == 0 ? "" : "pa " + out.size() + " cooler", size.count(), shape, null,
                    com.wormzjl.icheme.client.gui.flowsheet.SizingCoverageTest.payload(size)));
        }
        out.add(new SentDesign("T-101", "condenser", 5, out.get(2).shape(), null));
        return out;
    }

    static List<ConstructorColumn.Listed> imports(HeatControlColumn.Texts t) {
        return sent().stream().map(s -> ConstructorColumn.listed(s, t)).toList();
    }

    /**
     * S5: the Import page lists every design a key a row, each acting, named by its tag, a member's own name and its count. Import stands on
     * the choice page of every group, under its kinds, and on a column's design page beside its Templates; no other design page grows.
     */
    @Test
    void theImportPageListsEveryDesignAndEveryFormHasImport() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var sent = sent();
        var listed = imports(t);
        var page = ConstructorColumn.imports(listed, t);
        // Brief 16: each design a choice row, its action design:<index>, none chosen.
        var choices = new LinkedHashMap<String, Column.Choice>();
        for (var r : ((Column.Group) page.rows().getFirst()).rows()) if (r instanceof Column.Choice c) choices.put(c.action(), c);
        assertEquals(java.util.stream.IntStream.range(0, sent.size()).mapToObj(i -> "design:" + i).toList(), List.copyOf(choices.keySet()));
        assertTrue(choices.values().stream().noneMatch(Column.Choice::selected));
        assertEquals(listed.stream().map(ConstructorColumn.Listed::name).toList(), choices.values().stream().map(Column.Choice::title).toList(), "each named whole");
        assertEquals(t.get(ConstructorColumn.KEY + "import.saved"), listed.getFirst().name(), "the calculator's design first, by what it is");
        var condenser = listed.getLast();
        assertEquals(t.get(ConstructorColumn.KEY + "import.count", t.get(ConstructorColumn.KEY + "import.member", "T-101", t.get("flowsheet.sizing.member.condenser")), 5), condenser.name());
        assertTrue(condenser.hint().contains(t.get("vessel.title.exchanger")), condenser.hint());
        assertEquals(condenser.hint(), choices.get("design:" + (sent.size() - 1)).hint());
        var lying = sent.stream().filter(s -> s.shape().kind() == com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.DRUM && s.shape().orientation().horizontal()).findFirst().orElseThrow();
        assertTrue(ConstructorColumn.listed(lying, t).hint().contains(t.get(ConstructorColumn.KEY + "equipment.horizontal_drum")), "a lying drum is named as one");
        assertTrue(page.footer().isEmpty() && !page.display(), "Back by the title, no footer, no message display");
        assertEquals(List.of(t.get(ConstructorColumn.KEY + "imports.none")),
                ((Column.Group) ConstructorColumn.imports(List.of(), t).rows().getFirst()).rows().stream().map(r -> ((Column.Line) r).text()).toList());
        for (var category : Category.values()) {
            var b = buttons(ConstructorColumn.choose(category, Equipment.PUMP, 16, t));
            assertTrue(b.containsKey("import") && b.get("import").active(), category + "'s choice page has Import");
        }
        for (var d : designs()) assertEquals(d.form().column(), buttons(ConstructorColumn.design(d, t)).containsKey("import"), d.form() + "'s design page");
    }

    /** The Templates page as the screen fills it: the bundled crude templates and the pot (off), then one of the player's. */
    static final List<ConstructorColumn.Template> TEMPLATES = List.of(new ConstructorColumn.Template("Heavy crude", true, "Heavy crude, bundled"),
            new ConstructorColumn.Template("Medium crude (default)", true, "bundled"), new ConstructorColumn.Template("Light crude", true, "bundled"),
            new ConstructorColumn.Template("Two-tray pot", false, "builds no column"), new ConstructorColumn.Template("My column", true, "yours"));

    @Test
    void theTemplatesPageListsEveryTemplateAKeyARowTheUnusableOff() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var page = ConstructorColumn.templates(TEMPLATES, 0, t);
        var keys = buttons(page);
        assertEquals(List.of("template:0", "template:1", "template:2", "template:3", "template:4"), List.copyOf(keys.keySet()));
        assertFalse(keys.get("template:3").active(), "a template that builds no column is off");
        assertTrue(keys.get("template:4").active() && !keys.get("template:4").latched());
        assertEquals("builds no column", keys.get("template:3").hint());
        assertTrue(page.footer().isEmpty() && !page.display(), "Back by the title, no footer, no message display");
        var empty = ConstructorColumn.templates(List.of(), 2, t);
        assertEquals(List.of(t.get(ConstructorColumn.KEY + "templates.none"), t.get(ConstructorColumn.KEY + "templates.unreadable", 2)),
                ((Column.Group) empty.rows().getFirst()).rows().stream().map(r -> ((Column.Line) r).text()).toList());
        var column = buttons(ConstructorColumn.design(design(Form.COLUMN, 2, 20, 3, 3, 0, 0), t));
        assertTrue(column.get("import").active() && column.get("templates").active(), "a column's Templates beside its Import");
        assertFalse(buttons(ConstructorColumn.design(design(Form.VERTICAL, 2, 6, 3, 3, 0, 0), t)).containsKey("templates"), "a drum has no templates");
    }

    @Test
    void everyTextTheConstructorNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        cases(texts);
        // The keys the screen reads itself: the title and its key, the message display and its hover, the schematic, the swatches.
        var keys = new ArrayList<>(List.of("change", "change.hint", "importing", "import_needed", "standing", "blocked", "extent", "cells", "volume", "volume.hint",
                "status.hint", "clash.hint", "nozzle.status.hint", "nozzle.unplaced", "nozzle.sump_out", "nozzle.over", "nozzle.under_in", "nozzle.under_out",
                "schematic.feed", "schematic.draws", "schematic.extras", "paint.swatch", "clash.connection", "clash.vapour", "clash.liquid", "clash.saddle",
                "clash.ground", "clash.manway", "clash.boot", "template.bundled", "template.own", "template.unusable"));
        for (var e : Equipment.values()) keys.add("equipment." + e.key() + ".hint");
        for (var key : keys) texts.get(ConstructorColumn.KEY + key, "1", "2", "3", "4", "5");
        assertEquals(Set.of(), texts.missing);
    }

    /** Every button text fits its slot ({@code Skin.centred} cuts at the slot less 6 px). */
    private static void buttonsFit(Column column, String at) {
        for (var p : column.rows())
            if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) assertTrue(M.width(spec.text()) <= p.slots().get(spec.key()).w() - 6, at + ": a button's text cut: " + spec.text());
    }

    /**
     * No text cut: every line inside its row, every button's text inside its button, every value inside its box; every
     * widget inside its row, a stepper 14 px and any other widget at least 40; plates in one line; units whole; boxes and
     * units in line; one widget per key. At full width and narrowed for the view's bar.
     */
    @Test
    void eachPageFitsTheDoorWithItsBoxesInLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var c : cases(texts))
            for (int width : new int[]{c.page().area(HEIGHT).w(), c.page().area(HEIGHT).w() - BAR}) {
                var column = Column.place(c.page().rows(), ConstructorColumn.LEFT, DialogColumns.TOP, width, M, Column.Metrics.COMPACT);
                var bounds = column.bounds();
                String at = c.name() + " at " + width;
                for (var p : column.rows()) {
                    assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), at);
                    for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), at + ": a text cut: " + t);
                    for (var e : p.slots().entrySet()) {
                        var s = e.getValue();
                        assertTrue(s.inside(p.rect()), at + ": a widget outside its row " + e.getKey());
                        boolean stepper = p.row() instanceof Column.Setting setting && !e.getKey().equals(setting.key());
                        assertTrue(stepper ? s.w() == Column.STEP : s.w() >= 40, at + ": a widget too narrow " + e.getKey() + " " + s);
                    }
                    if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), at + ": a plate in one line: " + g.title());
                    if (p.row() instanceof Column.Setting s) {
                        assertTrue(p.texts().contains(s.unit()), at + ": a unit whole: " + s.unit());
                        assertTrue(M.width(s.value()) <= Column.BOX - 8, at + ": a value wider than its box: " + s.value());
                    }
                    if (p.row() instanceof Column.Reading r) assertTrue(M.width(r.value()) <= Column.BOX - 8, at + ": a value wider than its box: " + r.value());
                    if (p.row() instanceof Column.Field f) assertTrue(p.texts().contains(f.unit()), at + ": a unit whole: " + f.unit());
                }
                buttonsFit(column, at);
                column.slots();
                DeviceColumnTest.assertInLine(column, at);
            }
    }

    /** The footer's push buttons share the door's width, Build the last; their texts and the title's key fit; the column's area lies over the message display. */
    @Test
    void theFooterTheTitleKeyAndTheDisplayFit() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var c : cases(t)) {
            var footer = c.page().footer();
            if (footer.isEmpty()) {
                assertFalse(c.page().display(), c.name() + ": the choice page shows no message display");
                assertEquals(List.of(), ConstructorColumn.footer(HEIGHT, 0), "and no push buttons");
                continue;
            }
            assertTrue(c.page().display(), c.name());
            assertTrue(footer.size() >= 2 && footer.size() <= 3, c.name() + ": two or three push buttons share the width");
            assertEquals("build", footer.getLast().key(), c.name() + ": Build last");
            var slots = ConstructorColumn.footer(HEIGHT, footer.size());
            for (int i = 0; i < footer.size(); i++) {
                var slot = slots.get(i);
                assertTrue(slot.x() >= 10 && slot.right() <= ConstructorColumn.PANEL - 10 && slot.bottom() <= HEIGHT - 8, c.name() + ": " + slot);
                assertTrue(M.width(footer.get(i).text()) <= slot.w() - 6, c.name() + ": a push button's text cut: " + footer.get(i).text());
            }
        }
        for (var key : List.of("change", "back")) assertTrue(M.width(t.get(ConstructorColumn.KEY + key)) <= ConstructorColumn.TITLE_KEY.w() - 6, key);
        assertTrue(ConstructorColumn.TITLE_KEY.right() <= ConstructorColumn.PANEL - 10 && ConstructorColumn.TITLE_KEY.x() >= 6 + ConstructorColumn.TITLE + 8 + 4,
                "the key clears the widest title plate");
        for (int height : new int[]{240, HEIGHT, 360}) {
            var area = ConstructorColumn.area(height, true);
            var display = ConstructorColumn.display(height);
            assertTrue(area.bottom() <= display.y() - 5 - 4, "the column ends 4 px over the display's window");
            assertTrue(display.y() + 10 <= ConstructorColumn.footer(height, 3).getFirst().y() - 4, "the display over the footer");
            assertEquals(height - 8, ConstructorColumn.area(height, false).bottom());
        }
    }

    private static Map<String, Column.Button> buttons(ConstructorColumn.Page page) {
        var out = new LinkedHashMap<String, Column.Button>();
        for (var b : ConstructorColumn.buttons(page.rows())) out.put(b.key(), b);
        for (var b : page.footer()) out.put(b.key(), b);
        return out;
    }

    private static List<String> slots(ConstructorColumn.Page page) {
        return List.copyOf(Column.place(page.rows(), ConstructorColumn.LEFT, DialogColumns.TOP, ConstructorColumn.WIDTH, M, Column.Metrics.COMPACT).slots().keySet());
    }

    @Test
    void gasTurbineIncludesItsExhaustRoute() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var choices = buttons(ConstructorColumn.choose(Category.ROTATING, Equipment.GAS_TURBINE, 16, t));
        assertTrue(choices.get("kind:gas_turbine").latched());
        assertFalse(choices.containsKey("kind:turbine_exhaust"));

        var defaults = ConstructorDefaults.sizes(Form.GAS_TURBINE);
        assertEquals(TurbineExhaustLayout.PACKAGE_STACK, defaults.length());
        var direct = buttons(ConstructorColumn.design(design(Form.GAS_TURBINE, defaults.diameter(), defaults.length(), 0, 1, 0, 0), t));
        assertEquals("Direct stack", direct.get("turbine_exhaust:stack").text());
        assertEquals("Heat recovery", direct.get("turbine_exhaust:recovery").text());
        assertTrue(direct.get("turbine_exhaust:stack").latched() && !direct.get("turbine_exhaust:stack").active());
        assertTrue(direct.get("turbine_exhaust:recovery").active());

        var recovery = buttons(ConstructorColumn.design(design(Form.GAS_TURBINE, defaults.diameter(), TurbineExhaustLayout.PACKAGE_RECOVERY, 0, 1, 0, 0), t));
        assertTrue(recovery.get("turbine_exhaust:recovery").latched() && !recovery.get("turbine_exhaust:recovery").active());
        assertTrue(recovery.get("turbine_exhaust:stack").active());
    }

    /** What each page shows, by its widgets' keys; the current positions latched, the others keys that move them there. */
    @Test
    void eachPageShowsItsKeysWithTheCurrentPositionsLatched() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var page = ConstructorColumn.choose(Category.SEPARATION, Equipment.COLUMN, 16, t);
        var choose = buttons(page);
        var saved = (Column.Group) page.rows().getFirst();
        assertEquals(List.of("import"), ConstructorColumn.buttons(saved.rows()).stream().map(Column.Button::key).toList());
        assertEquals(List.of("import", "category:vessels", "category:separation", "category:heat", "category:reactors", "category:solid_fuel",
                "category:utilities", "category:rotating", "kind:column", "kind:batch_still", "kind:adsorber", "kind:cyclone", "kind:desalter"), List.copyOf(choose.keySet()));
        assertTrue(choose.get("category:separation").latched() && !choose.get("category:separation").active() && choose.get("category:heat").active());
        assertTrue(choose.get("kind:column").latched() && choose.get("kind:column").active());
        assertEquals("Distillation column", choose.get("kind:column").text());
        assertEquals("Cyclone separator [WIP]", choose.get("kind:cyclone").text());
        assertEquals(Category.ROTATING, Equipment.LIQUID_RING_PUMP.category);
        assertEquals(Category.ROTATING, Equipment.GAS_TURBINE.category);
        assertEquals(Category.UTILITIES, Equipment.EJECTOR.category);
        var elsewhere = buttons(ConstructorColumn.choose(Category.HEAT, Equipment.COLUMN, 16, t));
        assertTrue(elsewhere.values().stream().filter(b -> b.key().startsWith("kind:")).noneMatch(Column.Button::latched), "the draft's kind latched only in its group");
        for (var category : Category.values())
            assertEquals(java.util.Arrays.stream(Equipment.values()).filter(e -> e.category == category).count(),
                    buttons(ConstructorColumn.choose(category, Equipment.PUMP, 16, t)).keySet().stream().filter(k -> k.startsWith("kind:")).count(), category + "'s kinds");

        var drum = ConstructorColumn.design(design(Form.VERTICAL, 2, 6, 3, 3, 0, 0), t);
        assertEquals(List.of("size", "size-", "size+", "length", "length-", "length+", "support", "support-", "support+", "material:CARBON_STEEL",
                "material:CHROME_STEEL", "material:STAINLESS_STEEL", "material:NICKEL_ALLOY", "forward", "forward-", "forward+", "right", "right-",
                "right+", "up", "up-", "up+"), slots(drum));
        // The material of construction (shape fields 13): the draft's latched; a form without a fluid device shows none.
        assertTrue(buttons(drum).get("material:CARBON_STEEL").latched() && buttons(drum).get("material:NICKEL_ALLOY").active());
        assertEquals(t.get("metallurgy.carbon_steel"), buttons(drum).get("material:CARBON_STEEL").text());
        assertEquals(t.get("metallurgy.nickel_alloy"), buttons(drum).get("material:NICKEL_ALLOY").text());
        assertEquals(List.of("paint", "build"), drum.footer().stream().map(Column.Button::key).toList());
        var lying = ConstructorColumn.design(design(Form.CROSSWISE, 2, 6, 3, 3, 0, 0), t);
        assertTrue(buttons(lying).get("axis:crosswise").latched() && buttons(lying).get("axis:lengthwise").active());
        var column = ConstructorColumn.design(design(Form.COLUMN, 2, 20, 3, 3, 0, 0), t);
        assertEquals(List.of("size", "trays", "feed", "support", "support-", "support+", "import"), slots(column).subList(0, 7), "the imported design shown, not stepped");
        // A column carries a material too (WP8 of batch 2026-11-16-fouling-corrosion): its unit's wall corrodes and wears as it.
        assertTrue(slots(column).containsAll(List.of("material:CARBON_STEEL", "material:CHROME_STEEL", "material:STAINLESS_STEEL", "material:NICKEL_ALLOY")), slots(column).toString());
        assertTrue(buttons(column).get("material:CARBON_STEEL").latched());
        var cooler = slots(ConstructorColumn.design(design(Form.AIR_COOLER, 3, 6, 4, 3, 0, 0), t));
        assertTrue(cooler.containsAll(List.of("parallel", "series", "support")));
        var pump = ConstructorColumn.design(design(Form.PUMP, 0.1, 1, 0, 3, 0, 0), t);
        assertFalse(slots(pump).contains("support"), "a pump stands at grade");
        // A machine's design point (option A): its settings stepped, the sizes they give shown, its classes latched keys.
        assertEquals(List.of("flow", "flow-", "flow+", "head", "head-", "head+", "size", "base_speed", "base_speed-", "base_speed+"), slots(pump).subList(0, 10));
        assertFalse(slots(pump).stream().anyMatch(k->k.startsWith("poles:")));
        var motor = ConstructorColumn.design(design(Form.MOTOR, 250, 1, 2, 3, 0, 0), t);
        assertEquals(List.of("power","power-","power+","support","support-","support+","base_speed","base_speed-","base_speed+"),slots(motor).subList(0,9));
        assertFalse(slots(motor).stream().anyMatch(k->k.startsWith("poles:")||k.startsWith("drive:")));
        var turbine = ConstructorColumn.design(design(Form.STEAM_TURBINE, 1, 1, 0, 3, 0, 0), t);
        assertEquals(List.of("power", "power-", "power+", "size", "support", "support-", "support+", "steam:lp", "steam:mp", "steam:hp", "steam:vhp", "exhaust", "exhaust-", "exhaust+"),
                slots(turbine).subList(0, 14));
        assertTrue(buttons(turbine).get("steam:hp").latched() && buttons(turbine).get("steam:vhp").active() && buttons(turbine).get("steam:lp").active());
        assertFalse(slots(ConstructorColumn.design(design(Form.GEARBOX, 250, 1, 0, 3, 0, 0), t)).contains("poles:2"), "a gearbox has no speed of its own");
        assertEquals(List.of("paint", "build"), pump.footer().stream().map(Column.Button::key).toList(), "a unit has no Nozzles page");
        var reactor = buttons(ConstructorColumn.design(design(Form.TRICKLE_BED_REACTOR, 2, 2, 3, 3, 0, 0), t));
        assertTrue(reactor.get("outlet:3").latched() && reactor.get("outlet:0").active() && !reactor.get("outlet:2").active() && !reactor.get("outlet:2").latched(),
                "the outlet latched where it faces; a side its design does not allow switched off");

        assertEquals(List.of("connection", "connection-", "connection+", "add", "remove", "demister:off", "demister:on"),
                slots(ConstructorColumn.connections(connections(0, 0, false, 0, null, false, false, 1), t)));
        var none = buttons(ConstructorColumn.connections(connections(0, 0, false, 0, null, false, false, 1), t));
        assertTrue(none.get("add").active() && !none.get("remove").active());
        // Every drum's Demister: Off latched by default, On latched with a pad; standing and lying alike.
        assertTrue(none.get("demister:off").latched() && none.get("demister:on").active() && !none.get("demister:on").latched());
        for (var c : List.of(connections(2, 1, false, 0, null, false, false, 0b1011), connections(3, 0, true, 2, "bottom", true, true, 1))) {
            var pad = buttons(ConstructorColumn.connections(padded(c), t));
            assertTrue(pad.get("demister:on").latched() && pad.get("demister:off").active() && !pad.get("demister:off").latched(), "a drum with a pad");
            assertEquals(t.get(ConstructorColumn.KEY + "demister.on"), pad.get("demister:on").text());
            assertEquals(t.get(ConstructorColumn.KEY + "demister.off"), pad.get("demister:off").text());
        }
        var standing = ConstructorColumn.connections(connections(2, 1, false, 0, null, false, false, 0b1011), t);
        assertTrue(slots(standing).containsAll(List.of("station", "offset", "side:0", "outlet:1")));
        assertTrue(buttons(standing).get("side:2").latched() && buttons(standing).get("outlet:1").latched());
        assertEquals(List.of("side:0", "side:2", "side:3", "side:1"), buttons(standing).keySet().stream().filter(k -> k.startsWith("side:")).toList(),
                "front, back, left, right");
        var short_ = buttons(ConstructorColumn.connections(connections(3, 2, true, -2, "front", false, false, 1), t));
        assertTrue(short_.get("boot:off").latched() && !short_.get("boot:on").active() && !short_.get("boot:on").latched(), "too short for a boot");
        assertEquals(t.get(ConstructorColumn.KEY + "boot.none"), short_.get("boot:on").text());
        var booted = buttons(ConstructorColumn.connections(connections(3, 0, true, 2, "bottom", true, true, 1), t));
        assertTrue(booted.get("boot:on").latched() && booted.get("boot:off").active());

        var unturned = buttons(ConstructorColumn.nozzles(nozzles("draw", true, false, 14), t));
        assertTrue(unturned.get("face:auto").latched() && unturned.get("face:3").active() && !unturned.get("reset").active());
        assertEquals(t.get(ConstructorColumn.KEY + "nozzle.auto", t.get(ConstructorColumn.KEY + "side.left")), unturned.get("face:auto").text(), "Auto and the side it took");
        var turned = buttons(ConstructorColumn.nozzles(nozzles("draw", true, true, 14), t));
        assertTrue(turned.get("face:3").latched() && turned.get("face:auto").active() && turned.get("reset").active());
        assertEquals(List.of("nozzle", "nozzle-", "nozzle+"), slots(ConstructorColumn.nozzles(new ConstructorColumn.Nozzles(0, 0, null, STANDING, 0), t)));

        var paint = ConstructorColumn.paint(1, t);
        assertEquals(List.of("channel:0", "channel:1", "custom", "default"), slots(paint));
        assertTrue(buttons(paint).get("channel:1").latched() && buttons(paint).get("channel:0").active());
        var palette = DialogColumns.palette(Column.place(paint.rows(), ConstructorColumn.LEFT, DialogColumns.TOP, ConstructorColumn.WIDTH, M, Column.Metrics.COMPACT), 16);
        assertEquals(16, palette.size(), "the palette in the Paint group's gap");
        assertTrue(palette.stream().allMatch(r -> r.w() >= 16));
    }

    @Test void nozzleControlsStayOnTheMainDesignDoorWithOneFooter(){
        var t=new HeatControlColumnTest.Recording("gui.icheme.");
        for(var form:List.of(Form.VERTICAL,Form.CROSSWISE,Form.COLUMN)){
            var in=design(form,2,6,3,3,0,0);
            var page=ConstructorColumn.design(in,form.column()?null:connections(2,1,form.orientation().horizontal(),0,null,true,false,11),form.column()?nozzles("draw",true,true,14):null,t);
            var keys=slots(page);assertTrue(keys.containsAll(List.of("forward","right","up",form.column()?"nozzle":"connection")));
            assertEquals(List.of("paint","build"),page.footer().stream().map(Column.Button::key).toList());
            assertFalse(buttons(page).containsKey("nozzles"));if(form.column())assertTrue(buttons(page).containsKey("reset"));
            for(int width:new int[]{ConstructorColumn.WIDTH,ConstructorColumn.WIDTH-BAR}){
                var column=Column.place(page.rows(),0,0,width,M,Column.Metrics.COMPACT);column.slots();DeviceColumnTest.assertInLine(column,"inline nozzles "+form);
                for(var row:column.rows())for(var line:row.texts())assertTrue(M.width(line)<=row.rect().w(),line);
            }
        }
        assertEquals(Set.of(),t.missing);
    }
    @Test void pumpMotorAndGeneratorUseDirectRpmWithoutPoleButtons(){
        var t=new HeatControlColumnTest.Recording("gui.icheme.");
        for(var form:List.of(Form.PUMP,Form.MOTOR,Form.GENERATOR)){
            var d=UnitDesign.of(form.kind());var page=ConstructorColumn.design(design(form,d.minSize(),d.minLength(d.minSize()),0,3,0,0),t);
            assertTrue(slots(page).containsAll(List.of("base_speed","base_speed-","base_speed+")));
            assertFalse(slots(page).stream().anyMatch(k->k.startsWith("poles:")));
        }
    }

    private static Map<String, Rect> widgets(ConstructorColumn.Page page, int width) {
        var out = new LinkedHashMap<String, Rect>();
        for (var p : Column.place(page.rows(), ConstructorColumn.LEFT, DialogColumns.TOP, width, M, Column.Metrics.COMPACT).rows())
            if (p.row() instanceof Column.Buttons || p.row() instanceof Column.Setting || p.row() instanceof Column.Field) out.putAll(p.slots());
        return out;
    }

    /**
     * The screen places its widgets at a rebuild and the values and labels again each frame: a step moves no widget
     * (sizes and places to their ends, an offset's label naming its way, a nozzle's height), so a click lands where the
     * player aimed.
     */
    @Test
    void aWidgetKeepsItsSlotWhileTheValuesChange() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int width : new int[]{ConstructorColumn.WIDTH, ConstructorColumn.WIDTH - BAR}) {
            var designs = designs();
            for (int i = 0; i < designs.size(); i += 2) {
                var small = designs.get(i);
                var large = designs.get(i + 1);
                var moved = serviced(new ConstructorColumn.Design(small.form(), large.diameter(), large.length(), large.support(), large.forward(), large.right(), large.up(), large.bank(),
                        large.column(), small.outlet(), small.reach(), small.towerBank(), large.duty()), small.service());
                assertEquals(widgets(ConstructorColumn.design(small, t), width), widgets(ConstructorColumn.design(moved, t), width), small.form() + " at " + width);
            }
            for (boolean horizontal : new boolean[]{false, true}) {
                var centred = widgets(ConstructorColumn.connections(connections(3, 1, horizontal, 0, null, true, false, 1), t), width);
                for (var way : List.of("front", "back", "left", "right", "top", "bottom"))
                    assertEquals(centred, widgets(ConstructorColumn.connections(connections(3, 1, horizontal, -4, way, true, false, 1), t), width), "offset " + way + " at " + width);
            }
            var placed = new ConstructorColumn.Nozzles(14, 3, new ConstructorColumn.Nozzle("feed", 1, true, "41.5", new UnitDesign.Line("nozzle.over", 9), false, 1, 1), STANDING, 0);
            var unplaced = new ConstructorColumn.Nozzles(14, 3, new ConstructorColumn.Nozzle("feed", 1, false, "", new UnitDesign.Line("nozzle.over", 9), false, 1, 1), STANDING, 0);
            assertEquals(widgets(ConstructorColumn.nozzles(placed, t), width), widgets(ConstructorColumn.nozzles(unplaced, t), width));
        }
    }

    /**
     * N1: the name a design gives the structure it builds is its tag, a block member's own name after it, as the Import page lists it
     * without its count; the calculator's untagged design gives none. The design page's title puts the name first and stays in its room.
     */
    @Test
    void anImportedDesignsNameIsItsListedTagAndTheTitlePutsItFirst() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var sent : sent()) {
            String label = ConstructorColumn.label(sent, t);
            if (sent.tag().isEmpty()) assertEquals("", label);
            else assertTrue(ConstructorColumn.listed(sent, t).name().startsWith(label), label);
        }
        var condenser = sent().getLast();
        assertEquals(t.get(ConstructorColumn.KEY + "import.member", "T-101", t.get("flowsheet.sizing.member.condenser")), ConstructorColumn.label(condenser, t));
        java.util.function.BiFunction<String, String, String> named = (n, kind) -> t.get("device.named", n, kind);
        assertEquals("Drum", ConstructorColumn.title("", "Drum", "Drum", M, named), "no name: the kind");
        assertEquals(t.get("device.named", "V-1", "Drum"), ConstructorColumn.title("V-1", "Drum", "Drum", M, named));
        String longest = ConstructorColumn.title("X".repeat(32), "Heat exchanger", "Exchanger", M, named);
        assertTrue(M.width(longest) <= ConstructorColumn.TITLE, longest);
    }
}
