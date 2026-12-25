package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.ReactorElevation;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.science.reactor.WellNumbers;
import com.wormzjl.icheme.world.item.CatalystItem;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * The trickle bed's door on a sheet, the reactor designer (batch 2026-12-11-catalyst-trickle-bed, S2; CATALYST_SCREENS_PLAN.md
 * 2.1 and 2.3, the owner's option B): five pages, Reactor, Catalyst, Profiles, Catalyst life and Equipment, the vessel as a strip
 * on the glass with the curve beside it on one height axis ({@link ReactorGlass}). The door states only the player's setup and
 * what the run made of it: it sets no target, finds no temperature and sizes nothing (the owner, 2026-12-12). Settings are the
 * unit's SI keys ({@link TrickleBedUnit}); each edit writes them back through the editor, one undo step a key.
 */
final class TrickleBedDoor {
    private TrickleBedDoor() {
    }

    /** The door's pages, in the tabs' order. */
    enum Page { REACTOR, CATALYST, PROFILES, LIFE, EQUIPMENT }

    /** The hours the Catalyst life page shows at first, its step, and its most: the life's own span. */
    static final int SPAN = 8000, SPAN_STEP = 1000, MOST_SPAN = (int) BedLife.SPAN_HOURS;
    /** A zone height's step, m; its least and most are the reactor design's ({@link ReactorDesign#SHORTEST_ZONE}, {@link ReactorDesign#TALLEST_ZONE}). */
    static final double HEIGHT_STEP = .5, LEAST_HEIGHT = ReactorDesign.SHORTEST_ZONE, MOST_HEIGHT = ReactorDesign.TALLEST_ZONE;
    /** The most zones and thermowells a door adds: the reactor design's, so a door's reactor can be checked, sent and built. */
    static final int MOST_ZONES = ReactorDesign.MOST_ZONES, MOST_WELLS = ReactorDesign.MOST_THERMOWELLS;
    /** The width a player's design name is cut to on a key; its hover holds it whole. */
    static final int NAME_WIDTH = 80;

    // ---- The setup as the door reads it ----

    /** A zone: its height (m) and its catalyst's name (blank: none). */
    record Zone(double height, String catalyst) {
    }

    /** A distributor: whether it quenches, its flow set and its valve's capacity (kg/s; NaN where not set). */
    record Quench(boolean on, double flow, double capacity) {
    }

    /** A thermowell: its zone (0 the top) and its depth below that zone's top, m. */
    record Well(int zone, double depth) {
    }

    /** The unit's settings as the door shows them ({@link #tidy}'s rows): a value that does not read is NaN or blank, never a refusal. */
    record Setup(double diameter, List<Zone> zones, List<Quench> quench, List<Well> wells) {
        /** The bed's height, m. */
        double bed() {
            double bed = 0;
            for (var z : zones) bed += Double.isFinite(z.height()) ? z.height() : 0;
            return bed;
        }

        /** The depth of zone {@code zone}'s top from the bed's top, m. */
        double top(int zone) {
            double depth = 0;
            for (int i = 0; i < zone && i < zones.size(); i++) depth += Double.isFinite(zones.get(i).height()) ? zones.get(i).height() : 0;
            return depth;
        }

        /** Distributor {@code d}'s row, a plain one where the door holds none. */
        Quench quench(int d) {
            return d < quench.size() ? quench.get(d) : new Quench(false, Double.NaN, Double.NaN);
        }

        /** Thermowell {@code j}'s depth from the bed's top, m. */
        double depth(int j) {
            var w = wells.get(j);
            return top(w.zone()) + w.depth();
        }

        /**
         * Each thermowell's tag number, by its row: from 1 at the bed's top, down, as the built reactor's pages and channels
         * number them ({@link WellNumbers}).
         */
        int[] numbers() {
            double[] depths = new double[wells.size()];
            int[] zone = new int[depths.length];
            for (int j = 0; j < depths.length; j++) {
                zone[j] = wells.get(j).zone();
                depths[j] = wells.get(j).depth();
            }
            return WellNumbers.numbers(spec().zones(), zone, depths);
        }

        /** The thermowells' rows from the bed's top down: TI-1's first. */
        List<Integer> down() {
            int[] number = numbers();
            var down = new ArrayList<Integer>();
            for (int j = 0; j < number.length; j++) down.add(j);
            down.sort(java.util.Comparator.comparingInt(j -> number[j]));
            return down;
        }

        /** Thermowell {@code j}'s tag. */
        String tag(int j) {
            return "TI-" + numbers()[j];
        }

        /** The strip's plain values. */
        ReactorElevation.Spec spec() {
            double[] heights = new double[zones.size()];
            for (int i = 0; i < heights.length; i++) heights[i] = Double.isFinite(zones.get(i).height()) ? zones.get(i).height() : 0;
            boolean[] quenches = new boolean[Math.max(0, zones.size() - 1)];
            for (int d = 0; d < quenches.length; d++) quenches[d] = quench(d).on();
            double[] depths = new double[wells.size()];
            for (int j = 0; j < depths.length; j++) depths[j] = depth(j);
            return new ReactorElevation.Spec(Double.isFinite(diameter) ? diameter : 0, heights, quenches, depths);
        }
    }

    static Setup setup(Params params) {
        var p = new Params(tidy(params.json().deepCopy()));
        var zones = new ArrayList<Zone>();
        for (var row : rows(p, "zones")) zones.add(new Zone(number(row, "height"), text(row, "catalyst")));
        var quench = new ArrayList<Quench>();
        for (var row : rows(p, "quench")) quench.add(new Quench(text(row, "on").equals("on"), number(row, "flow"), number(row, "capacity")));
        var wells = new ArrayList<Well>();
        for (var row : rows(p, "thermowells")) wells.add(new Well((int) number(row, "zone"), number(row, "depth")));
        return new Setup(number(p, "diameter"), zones, quench, wells);
    }

    /**
     * {@code json} with only the rows the door shows, so a row's place on the door is its place in the settings and every edit
     * lands on the row shown: a thermowell whose zone or depth does not read, or whose zone the reactor lacks, is dropped, and so
     * is a distributor past the last zone but one. A zone or a distributor that is no row stands as an empty one. What a hand-edited
     * or older sheet holds; the door writes none of it.
     */
    static JsonObject tidy(JsonObject json) {
        for (var key : List.of("zones", "quench", "thermowells")) if (json.has(key) && !json.get(key).isJsonArray()) json.remove(key);
        for (var key : List.of("zones", "quench"))
            if (json.has(key)) {
                var rows = json.getAsJsonArray(key);
                for (int i = 0; i < rows.size(); i++) if (!rows.get(i).isJsonObject()) rows.set(i, new JsonObject());
            }
        int zones = json.has("zones") ? json.getAsJsonArray("zones").size() : 0;
        if (json.has("quench")) {
            var quench = json.getAsJsonArray("quench");
            while (quench.size() > Math.max(0, zones - 1)) quench.remove(quench.size() - 1);
        }
        if (json.has("thermowells")) {
            var wells = json.getAsJsonArray("thermowells");
            for (int j = wells.size() - 1; j >= 0; j--) {
                var row = wells.get(j).isJsonObject() ? new Params(wells.get(j).getAsJsonObject()) : null;
                double zone = row == null ? Double.NaN : number(row, "zone");
                if (!(zone >= 0 && zone < zones && zone == Math.rint(zone)) || !Double.isFinite(number(row, "depth"))) wells.remove(j);
            }
        }
        return json;
    }

    private static List<Params> rows(Params p, String key) {
        try {
            return p.rows(key);
        } catch (FlowsheetFailure wrongKind) {
            return List.of();
        }
    }

    private static double number(Params p, String key) {
        try {
            return p.number(key, Double.NaN);
        } catch (FlowsheetFailure wrongKind) {
            return Double.NaN;
        }
    }

    private static String text(Params p, String key) {
        try {
            return p.text(key, "");
        } catch (FlowsheetFailure wrongKind) {
            return "";
        }
    }

    // ---- The library ----

    /** A design the Catalyst page offers: the sheet's own (its library) first, then each of the catalog's reference designs it lacks. */
    record Offer(String name, CatalystDesign design, boolean held) {
    }

    /** The catalog's reference designs, by their record's id: the names a dropped reactor's zone and the library use. */
    static Map<String, CatalystDesign> references() {
        return REFERENCES;
    }

    private static final Map<String, CatalystDesign> REFERENCES;

    static {
        var out = new TreeMap<String, CatalystDesign>();
        MaterialCatalog.bundled().catalysts().designs().forEach((id, record) -> out.put(id, record.design()));
        REFERENCES = java.util.Collections.unmodifiableMap(out);
    }

    /**
     * A library name as the door shows it: a catalog record's id (the name a reference design takes in the library) as that
     * design's own name, "Nickel-molybdenum, 1994" for {@code nickel_molybdenum_1994}; a player's name as it stands.
     */
    static String shown(String name) {
        var reference = REFERENCES.get(name);
        return reference == null ? name : reference.name();
    }

    static List<Offer> offers(List<Flowsheet.Catalyst> library, Map<String, CatalystDesign> references) {
        var offers = new ArrayList<Offer>();
        var named = new java.util.HashSet<String>();
        for (var c : library) {
            offers.add(new Offer(c.name(), c.design(), true));
            named.add(c.name());
        }
        references.forEach((id, design) -> {
            if (!named.contains(id)) offers.add(new Offer(id, design, false));
        });
        return offers;
    }

    /** The place of {@code name} among {@code offers}, which picks its colour; -1 for none or a name no offer has. */
    static int index(List<Offer> offers, String name) {
        if (name.isBlank()) return -1;
        for (int i = 0; i < offers.size(); i++) if (offers.get(i).name().equals(name)) return i;
        return -1;
    }

    /**
     * What Copy from item does to the library: the first catalyst in the player's hands that carries a design is taken under its
     * design's name. A design the library already holds by that name is taken as it is; another design under a name the library
     * or the catalog already uses is refused. {@code name} the name the zone then picks, or a refusal's key.
     */
    record Copy(List<Flowsheet.Catalyst> library, @Nullable String name, @Nullable String refusal) {
    }

    static Copy copy(List<Flowsheet.Catalyst> library, Map<String, CatalystDesign> references, List<@Nullable CatalystDesign> held) {
        if (held.isEmpty()) return new Copy(library, null, "door.reactor.no_item");
        CatalystDesign design = null;
        for (var d : held) if (d != null) {
            design = d;
            break;
        }
        if (design == null || design.name().isBlank()) return new Copy(library, null, "door.reactor.blank_item");
        String name = design.name();
        for (var c : library)
            if (c.name().equals(name)) return c.design().equals(design) ? new Copy(library, name, null) : new Copy(library, null, "door.reactor.name_taken");
        var reference = references.get(name);
        if (reference != null && !reference.equals(design)) return new Copy(library, null, "door.reactor.name_taken");
        var next = new ArrayList<>(library);
        next.add(new Flowsheet.Catalyst(name, design));
        return new Copy(next, name, null);
    }

    // ---- The door ----

    static Door door(SheetContext x, String id, Door.View view) {
        var unit = x.editor().unit(id);
        var r = new UnitDoors.Rows(x, unit);
        var setup = setup(unit.params());
        int zones = setup.zones().size();
        view.zone = zones == 0 ? 0 : Math.floorMod(Math.min(view.zone, zones - 1), zones);
        view.well = setup.wells().isEmpty() ? 0 : Math.min(Math.max(0, view.well), setup.wells().size() - 1);
        var page = Page.values()[Math.min(Math.max(0, view.tab), Page.values().length - 1)];
        boolean edits = !x.editor().locked();
        var offers = offers(x.editor().sheet().catalysts(), references());
        var life = life(x, id);
        switch (page) {
            case REACTOR -> reactor(r, x, id, setup, view, edits);
            case CATALYST -> catalyst(r, x, setup, view, offers, edits);
            case PROFILES -> profiles(r, x, id, setup, view);
            case LIFE -> life(r, x, view, life);
            case EQUIPMENT -> equipment(r, x, setup, offers);
        }
        int[] colours = new int[zones];
        for (int z = 0; z < zones; z++) colours[z] = index(offers, setup.zones().get(z).catalyst());
        Door.Glass glass = switch (page) {
            case REACTOR, CATALYST -> ReactorGlass.strip(x, id, view, setup, colours, offers, false);
            case PROFILES -> ReactorGlass.strip(x, id, view, setup, colours, offers, true);
            case LIFE -> ReactorGlass.life(x, id, view, life);
            case EQUIPMENT -> ReactorGlass.limits(x, id, view);
        };
        var title = x.t().get(Tiles.name(unit.type()));
        var status = UnitDoors.status(x, unit);
        var tabs = Door.tabs(view.tab, x.text("door.reactor.tab.reactor"), x.text("door.reactor.tab.catalyst"), x.text("door.reactor.tab.profiles"),
                x.text("door.reactor.tab.life"), x.text("door.reactor.tab.equipment"));
        return new Door(title, tabs, view.tab, status.text(), status.tone(), false, List.of(r.rows), r.values, glass, List.of(), new Door.Actions() {
            @Override public void entry(String key, String text) {
                write(x, id, view, key, text);
            }

            @Override public void button(String key) {
                if (view.press(key)) return;
                press(x, id, view, key);
            }
        });
    }

    /** The run's catalyst life for {@code id}, where it holds for the run on show and the unit is not greyed; else null. */
    static @Nullable Life life(SheetContext x, String id) {
        var lives = x.host().lives();
        if (lives == null || lives.run() != x.host().last() || x.state().shown(id) == null) return null;
        var life = lives.units().lives().get(id);
        if (life != null) return new Life(life, null);
        var refused = lives.units().refused().get(id);
        return refused == null ? null : new Life(null, refused);
    }

    /** A life on show, or why the run has none. */
    record Life(TrickleBedUnit.@Nullable Life life, @Nullable String refused) {
    }

    /** The line that stands where there is no life to chart, the same on the door and the glass; null where there is one. */
    static @Nullable String lifeLine(@Nullable Life shown) {
        if (shown == null) return "door.reactor.life_none";
        var life = shown.life();
        if (life != null && !life.steps().isEmpty()) return null;
        if (life == null || life.none() == null) return "door.reactor.life_refused";
        return switch (life.none()) {
            case NO_CATALYST -> "door.reactor.life_empty";
            case NO_FEED -> "door.reactor.life_no_feed";
        };
    }

    // ---- Reactor ----

    private static void reactor(UnitDoors.Rows r, SheetContext x, String id, Setup s, Door.View view, boolean edits) {
        r.group("vessel", r.entry("diameter", x.text("door.diameter"), UnitDoors.Quantity.LENGTH), r.entry("pressure", x.text("door.outlet_pressure"), UnitDoors.Quantity.PRESSURE));
        var zones = new ArrayList<Column.Row>();
        for (int z = 0; z < s.zones().size(); z++) {
            var zone = s.zones().get(z);
            zones.add(new Column.Setting("height/" + z, x.text("door.reactor.zone_height", z + 1), metres(zone.height()), "m", x.text("door.reactor.height_hint"), edits));
            zones.add(new Column.Buttons(List.of(new Column.Button("zone/" + z, catalystName(x, zone.catalyst()), true, x.text("door.reactor.zone_hint", zone.catalyst().isBlank() ? x.text("door.reactor.no_catalyst") : shown(zone.catalyst())),
                    z == view.zone))));
        }
        zones.add(new Column.Buttons(List.of(Door.key("add_zone", x.text("door.reactor.add_zone"), edits && s.zones().size() < MOST_ZONES, null),
                Door.key("remove_zone", x.text("door.reactor.remove_zone", view.zone + 1), edits && s.zones().size() > 1, x.text("door.reactor.remove_zone_hint")))));
        r.group("zones", zones.toArray(Column.Row[]::new));
        if (s.zones().size() > 1) {
            var rows = new ArrayList<Column.Row>();
            var read = Reader.of(x, id);
            for (int d = 0; d + 1 < s.zones().size(); d++) {
                var q = s.quench(d);
                rows.add(new Column.Line(x.text("door.reactor.under", d + 1), Palette.TEXT));
                rows.add(new Column.Buttons(List.of(new Column.Button("quench/" + d + "/off", x.text("door.reactor.plain"), edits && q.on(), null, !q.on()),
                        new Column.Button("quench/" + d + "/on", x.text("door.reactor.quench"), edits && !q.on(), null, q.on()))));
                if (q.on()) {
                    rows.add(massFlow(r, "flow/" + d, x.text("door.reactor.flow_set"), q.flow(), x.text("door.reactor.flow_set_hint")));
                    // Short of quench a distributor takes less than its set, so its take is its own reading.
                    rows.add(new Column.Reading("meter:taken/" + d, x.text("door.reactor.flow_taken"), read.of(TrickleBedUnit.quenchFlow(d), 1, 3), "kg/s", x.text("door.reactor.taken_hint")));
                    rows.add(massFlow(r, "capacity/" + d, x.text("door.reactor.valve_capacity"), q.capacity(), x.text("door.reactor.valve_capacity_hint")));
                }
            }
            r.group("distributors", rows.toArray(Column.Row[]::new));
        }
        var wells = new ArrayList<Column.Row>();
        wells.add(new Column.Setting("wells", x.text("door.reactor.points"), Integer.toString(s.wells().size()), "", x.text("door.reactor.points_hint"), edits));
        wells.add(new Column.Buttons(List.of(Door.key("space", x.text("door.reactor.space_evenly"), edits && !s.wells().isEmpty(), x.text("door.reactor.space_hint")))));
        if (!s.wells().isEmpty()) {
            wells.add(new Column.Buttons(List.of(Door.key("well_previous", "‹", s.wells().size() > 1, x.text("door.reactor.previous_point")),
                    Door.key("well_next", "›", s.wells().size() > 1, x.text("door.reactor.next_point")))));
            r.entries.put("well_depth", UnitDoors.Quantity.LENGTH);
            r.values.put("well_depth", metres(s.depth(view.well)));
            wells.add(Door.entry("well_depth", x.text("door.reactor.well_depth", s.tag(view.well)), "m"));
        }
        r.group("thermowells", wells.toArray(Column.Row[]::new));
    }

    private static Column.Field massFlow(UnitDoors.Rows r, String key, String label, double value, String hint) {
        r.entries.put(key, UnitDoors.Quantity.MASS_FLOW);
        r.values.put(key, Double.isNaN(value) ? "" : trim(value));
        return new Column.Field(key, label, "kg/s", hint);
    }

    /** A catalyst's name on a key: the player's own, cut to {@link #NAME_WIDTH}; "No catalyst" for none. */
    private static String catalystName(SheetContext x, String name) {
        return name.isBlank() ? x.text("door.reactor.no_catalyst") : x.m().cut(shown(name), NAME_WIDTH);
    }

    // ---- Catalyst ----

    private static void catalyst(UnitDoors.Rows r, SheetContext x, Setup s, Door.View view, List<Offer> offers, boolean edits) {
        r.rows.clear();
        r.values.remove("name");
        if (s.zones().isEmpty()) {
            r.group("zones", new Column.Line(x.text("door.reactor.no_zones"), Palette.MUTED));
            return;
        }
        String chosen = s.zones().get(view.zone).catalyst();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(Door.key("zone_previous", "‹", s.zones().size() > 1, x.text("door.reactor.previous_zone")),
                Door.key("zone_next", "›", s.zones().size() > 1, x.text("door.reactor.next_zone")))));
        // Each design's name in full: two of the catalog's differ only at their end.
        rows.add(new Column.Choice(x.text("door.reactor.no_catalyst"), null, chosen.isBlank(), "pick/none"));
        for (int i = 0; i < offers.size(); i++) {
            var offer = offers.get(i);
            boolean on = offer.name().equals(chosen);
            rows.add(new Column.Choice(shown(offer.name()), x.text(offer.held() ? "door.reactor.pick_hint" : "door.reactor.pick_reference_hint", shown(offer.name())), on,
                    "pick/" + i));
        }
        rows.add(new Column.Buttons(List.of(Door.key("copy_item", x.text("door.reactor.copy_item"), edits, x.text("door.reactor.copy_hint")))));
        r.rows.add(Door.group(x.text("door.reactor.zone_title", view.zone + 1), rows.toArray(Column.Row[]::new)));
        int at = index(offers, chosen);
        if (at >= 0) r.rows.add(Door.group(x.text("door.reactor.design"), design(x, offers.get(at).design(), s, view.zone)));
        // The refusal of Copy from item: the column's last row, its room kept while there is none.
        r.rows.add(view.refusal == null ? new Column.Gap(Column.Metrics.COMPACT.line()) : new Column.Paragraph(x.text(view.refusal), Palette.WARN));
    }

    /** A design's readings: its form and size, its texture, and what the zone takes of it. */
    private static Column.Row[] design(SheetContext x, CatalystDesign design, Setup s, int zone) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Line(x.text("door.reactor.form", x.t().get("catalyst.form." + CatalystJson.name(design.form())), SheetUnits.number(1, design.sizeMetres() * 1e3)), Palette.TEXT));
        // The finished catalyst's texture (a support's design has its oxides take their room out of the pores).
        Pellet pellet = pellet(design);
        double pore = pellet == null ? design.poreDiameterMetres() : pellet.poreDiameter(), volume = pellet == null ? design.poreVolume() : pellet.poreVolume();
        rows.add(Door.meter("pore_diameter", x.text("door.reactor.pore_diameter"), SheetUnits.number(1, pore * 1e9), "nm"));
        rows.add(Door.meter("pore_volume", x.text("door.reactor.pore_volume"), SheetUnits.number(2, volume * 1e3), "cm³/g"));
        rows.add(Door.meter("bulk_density", x.text("door.reactor.bulk_density"), pellet == null ? "" : SheetUnits.number(0, pellet.bulkDensity()), "kg/m³"));
        double kilograms = kilograms(s, zone, pellet);
        rows.add(new Column.Reading("meter:to_load", x.text("door.reactor.to_load"), Double.isNaN(kilograms) ? "" : Integer.toString((int) Math.floor(kilograms / CatalystItem.KILOGRAMS + 1e-9)),
                "", x.text("door.reactor.to_load_hint")));
        return rows.toArray(Column.Row[]::new);
    }

    static @Nullable Pellet pellet(CatalystDesign design) {
        try {
            return Pellet.of(design, MaterialCatalog.bundled().catalysts());
        } catch (RuntimeException unknown) {
            // A design the catalog refuses (a support or a phase it lacks) has no pellet: its loads stay blank.
            return null;
        }
    }

    /** The catalyst zone {@code zone} takes, kg: its volume full at the pellet's bulk density; NaN where either is unknown. */
    private static double kilograms(Setup s, int zone, @Nullable Pellet pellet) {
        double height = s.zones().get(zone).height();
        return pellet == null || !(height > 0) || !(s.diameter() > 0) ? Double.NaN : ReactorDesign.capacityKilograms(height, s.diameter(), pellet.bulkDensity());
    }

    // ---- Profiles ----

    /** The curves the Profiles page draws: the temperature and the pressure, which the run reads along the bed. */
    enum Curve { TEMPERATURE, PRESSURE }

    private static void profiles(UnitDoors.Rows r, SheetContext x, String id, Setup s, Door.View view) {
        var u = x.units();
        var read = Reader.of(x, id);
        r.rows.clear();
        r.values.remove("name");
        var keys = new ArrayList<Column.Button>();
        for (var curve : Curve.values()) keys.add(Door.position("curve/" + curve.ordinal(), x.text("door.reactor.curve." + curve.name().toLowerCase(java.util.Locale.ROOT)), view.curve == curve.ordinal()));
        r.rows.add(Door.group(x.text("door.reactor.curve"), new Column.Buttons(keys)));
        var bed = new ArrayList<Column.Row>(List.of(
                Door.meter("bed_inlet", x.text("door.reactor.bed_inlet"), read.temperature(u, TrickleBedUnit.MIXED_INLET_TEMPERATURE), u.temperature().symbol()),
                Door.meter("outlet_temperature", x.text("door.outlet_temperature"), read.temperature(u), u.temperature().symbol()),
                Door.meter("average", x.text("door.reactor.average"), read.temperature(u, TrickleBedUnit.AVERAGE_TEMPERATURE), u.temperature().symbol()),
                Door.meter("bed_drop", x.text("door.drop"), read.of(TrickleBedUnit.PRESSURE_DROP, u.pressure().si(1), 3), u.pressure().symbol()),
                Door.meter(x.text("door.sulfur_out"), read.of(TrickleBedUnit.SULFUR_OUT, 1e-6, 1), "mg/kg"),
                Door.meter(x.text("door.nitrogen_out"), read.of(TrickleBedUnit.NITROGEN_OUT, 1e-6, 1), "mg/kg"),
                Door.meter(x.text("door.conversion"), read.of(TrickleBedUnit.CONVERSION, .01, 1), "%"),
                Door.meter(x.text("door.hydrogen_consumed"), read.of(TrickleBedUnit.HYDROGEN_CONSUMED, 1, 3), "kg/s"),
                Door.meter(x.text("door.least_wetting"), read.of(TrickleBedUnit.LEAST_WETTING, .01, 0), "%")));
        r.rows.add(Door.group(x.text("door.reactor.bed"), bed.toArray(Column.Row[]::new)));
        r.rows.add(Door.group(x.text("door.reactor.hydrogen"),
                Door.meter("hydrogen_inlet", x.text("door.inlet_pressure"), read.of(TrickleBedUnit.HYDROGEN_INLET, u.pressure().si(1), 2), u.pressure().symbol()),
                Door.meter("hydrogen_outlet", x.text("door.outlet_pressure"), read.of(TrickleBedUnit.HYDROGEN_OUTLET, u.pressure().si(1), 2), u.pressure().symbol())));
        var zones = new ArrayList<Column.Row>();
        for (int z = 0; z < s.zones().size(); z++) {
            zones.add(Door.meter("zone_rise/" + z, x.text("door.zone_rise", z + 1), read.of(TrickleBedUnit.zone(z, TrickleBedUnit.RISE), 1, 1), "K"));
            zones.add(Door.meter("zone_average/" + z, x.text("door.zone_average", z + 1), read.temperature(u, TrickleBedUnit.zone(z, TrickleBedUnit.AVERAGE)), u.temperature().symbol()));
        }
        if (!zones.isEmpty()) r.rows.add(Door.group(x.text("door.group.zones"), zones.toArray(Column.Row[]::new)));
        var wells = new ArrayList<Column.Row>();
        for (int j : s.down())
            wells.add(Door.meter("well/" + j, s.tag(j), read.temperature(u, TrickleBedUnit.well(j)), u.temperature().symbol()));
        if (!wells.isEmpty()) r.rows.add(Door.group(x.text("door.group.thermowells"), wells.toArray(Column.Row[]::new)));
    }

    // ---- Catalyst life ----

    private static void life(UnitDoors.Rows r, SheetContext x, Door.View view, @Nullable Life shown) {
        r.rows.clear();
        r.values.remove("name");
        r.group("catalyst", r.entry("age_hours", x.text("door.catalyst_age"), UnitDoors.Quantity.PLAIN, 0));
        r.rows.add(Door.group(x.text("door.reactor.span"), new Column.Setting("span", x.text("door.reactor.hours_shown"), Integer.toString(view.span), "h", x.text("door.reactor.span_hint"), true)));
        String line = lifeLine(shown);
        if (line != null) {
            // The refusal's own words, the solve's or the setup's, stand in the hover.
            String why = shown == null ? null : shown.life() == null ? shown.refused() : shown.life().stoppedWhy();
            r.rows.add(new Column.Paragraph(x.text(line), shown == null ? Palette.MUTED : Palette.WARN, why == null || why.isEmpty() ? null : why));
            return;
        }
        var life = shown.life();
        var u = x.units();
        var first = life.steps().getFirst();
        var last = last(life, first.hours() + view.span);
        r.rows.add(Door.group(x.text("door.reactor.at", hours(first.hours())), lifeRows(x, u, first, "start")));
        r.rows.add(Door.group(x.text("door.reactor.at", hours(last.hours())), lifeRows(x, u, last, "end")));
        var lines = new ArrayList<Column.Row>();
        double end = first.hours() + view.span;
        for (int z = 0; z < life.pluggedHours().length; z++)
            if (life.pluggedHours()[z] <= end) lines.add(new Column.Line(x.text("door.reactor.plugged", z + 1, hours(life.pluggedHours()[z])), Palette.WARN));
        if (lines.isEmpty()) lines.add(new Column.Line(x.text("door.reactor.not_plugged", hours(view.span)), Palette.TEXT));
        if (life.stoppedHours() <= end) lines.add(new Column.Paragraph(x.text("door.reactor.stopped", hours(life.stoppedHours())), Palette.WARN, life.stoppedWhy()));
        r.rows.add(Door.group(x.text("door.reactor.plugged_group"), lines.toArray(Column.Row[]::new)));
    }

    /** The last step at or before {@code hours}. */
    static TrickleBedUnit.LifeStep last(TrickleBedUnit.Life life, double hours) {
        var at = life.steps().getFirst();
        for (var step : life.steps()) if (step.hours() <= hours + 1e-6) at = step;
        return at;
    }

    private static Column.Row[] lifeRows(SheetContext x, SheetUnits u, TrickleBedUnit.LifeStep step, String key) {
        return new Column.Row[]{
                Door.meter("sulfur_" + key, x.text("door.sulfur_out"), SheetUnits.number(1, step.sulfur() * 1e6), "mg/kg"),
                Door.meter("drop_" + key, x.text("door.drop"), SheetUnits.number(3, u.pressure().display(step.pressureDrop())), u.pressure().symbol()),
                Door.meter("sites_" + key, x.text("door.reactor.sites"), SheetUnits.number(0, 100 * step.activity()), "%")};
    }

    static String hours(double hours) {
        return SheetUnits.number(0, hours);
    }

    // ---- Equipment ----

    private static void equipment(UnitDoors.Rows r, SheetContext x, Setup s, List<Offer> offers) {
        r.rows.clear();
        r.values.remove("name");
        double bed = s.bed(), area = s.diameter() > 0 ? Math.PI * s.diameter() * s.diameter() / 4 : Double.NaN;
        r.group("vessel", Door.meter("diameter", x.text("door.diameter"), Double.isFinite(s.diameter()) ? SheetUnits.number(2, s.diameter()) : "", "m"),
                Door.meter("bed_height", x.text("door.reactor.bed_height"), SheetUnits.number(1, bed), "m"),
                Door.meter("bed_volume", x.text("door.reactor.bed_volume"), Double.isFinite(area) ? SheetUnits.number(1, area * bed) : "", "m³"));
        var loads = new ArrayList<Column.Row>();
        for (int z = 0; z < s.zones().size(); z++) {
            int at = index(offers, s.zones().get(z).catalyst());
            double kilograms = at < 0 ? Double.NaN : kilograms(s, z, pellet(offers.get(at).design()));
            loads.add(Door.meter("load/" + z, x.text("door.reactor.zone_load", z + 1), Double.isNaN(kilograms) ? "" : SheetUnits.number(2, kilograms / 1e3), "t"));
        }
        if (!loads.isEmpty()) r.rows.add(Door.group(x.text("door.reactor.loads"), loads.toArray(Column.Row[]::new)));
    }

    // ---- Edits ----

    private static String metres(double value) {
        return !Double.isFinite(value) ? "" : BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** A setting as an entry shows it: at most three decimals, no trailing zeros. */
    private static String trim(double value) {
        return !Double.isFinite(value) ? "" : BigDecimal.valueOf(value).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /**
     * Changes a copy of the unit's settings and writes it as one step ({@code step} null: a step of its own). The copy is
     * {@link #tidy} before the change, so a row's place is the door's, and after it, so what a removed zone held goes with it.
     */
    private static void edit(SheetContext x, String id, @Nullable String step, Consumer<JsonObject> change) {
        var json = tidy(x.editor().unit(id).params().json().deepCopy());
        change.accept(json);
        x.editor().setParams(id, new Params(tidy(json)), step);
    }

    private static JsonArray array(JsonObject json, String key) {
        if (!json.has(key) || !json.get(key).isJsonArray()) json.add(key, new JsonArray());
        return json.getAsJsonArray(key);
    }

    private static void write(SheetContext x, String id, Door.View view, String key, String text) {
        String step = "entry " + id + " " + key;
        if (key.equals("name")) {
            x.editor().rename(id, text);
            return;
        }
        var value = SheetContext.number(text);
        if (value == null) return;
        var u = x.units();
        switch (key) {
            case "diameter" -> {
                if (value > 0) edit(x, id, step, json -> json.addProperty("diameter", diameter(value)));
            }
            case "pressure" -> edit(x, id, step, json -> json.addProperty("pressure", u.pressure().si(value)));
            case "age_hours" -> {
                if (value >= 0) edit(x, id, step, json -> json.addProperty("age_hours", value));
            }
            case "well_depth" -> {
                var s = setup(x.editor().unit(id).params());
                if (view.well >= s.wells().size() || value < 0) return;
                var at = place(s, Math.min(value, s.bed()));
                edit(x, id, step, json -> {
                    var row = array(json, "thermowells").get(view.well).getAsJsonObject();
                    row.addProperty("zone", at.zone());
                    row.addProperty("depth", at.depth());
                });
            }
            default -> {
                var parts = key.split("/");
                if (parts.length != 2 || !(parts[0].equals("flow") || parts[0].equals("capacity")) || value < 0) return;
                int d = Integer.parseInt(parts[1]);
                edit(x, id, step, json -> quenchRow(json, d).addProperty(parts[0], value));
            }
        }
    }

    /** A typed diameter, m, as the constructor builds it: within the reactor design's range and on one of the trickle bed's sizes. */
    static double diameter(double typed) {
        double within = Math.max(ReactorDesign.NARROWEST, Math.min(ReactorDesign.WIDEST, typed));
        return com.wormzjl.icheme.science.equipment.UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR).snap(within);
    }

    /** A new quench valve's capacity on a reactor {@code diameter} m across, kg/s: the standard valve's, to 0.1 kg/s. Its set starts at half. */
    static double quenchCapacity(double diameter) {
        return Math.max(.1, Math.round(10 * ReactorDesign.standardValveCapacity(diameter > 0 ? diameter : ReactorDesign.NARROWEST)) / 10.);
    }

    /** The thermowell at depth {@code depth} m from the bed's top: its zone and its depth in it. */
    static Well place(Setup s, double depth) {
        for (int z = 0; z < s.zones().size(); z++) {
            double height = Double.isFinite(s.zones().get(z).height()) ? s.zones().get(z).height() : 0;
            if (depth <= s.top(z) + height || z == s.zones().size() - 1) return new Well(z, Math.max(0, Math.min(height, depth - s.top(z))));
        }
        return new Well(0, 0);
    }

    /** Distributor {@code d}'s row, the rows before it written as plain where the door held none. */
    private static JsonObject quenchRow(JsonObject json, int d) {
        var rows = array(json, "quench");
        while (rows.size() <= d) {
            var plain = new JsonObject();
            plain.addProperty("on", "off");
            rows.add(plain);
        }
        return rows.get(d).getAsJsonObject();
    }

    private static void press(SheetContext x, String id, Door.View view, String key) {
        var unit = x.editor().unit(id);
        var s = setup(unit.params());
        int zones = s.zones().size();
        if (key.startsWith("zone/")) {
            view.zone = Integer.parseInt(key.substring(5));
            view.press("tab/" + Page.CATALYST.ordinal());
            return;
        }
        if (key.startsWith("select/")) {
            view.zone = Integer.parseInt(key.substring(7));
            return;
        }
        if (key.startsWith("well/")) {
            view.well = Integer.parseInt(key.substring(5));
            return;
        }
        if (key.startsWith("curve/")) {
            view.curve = Integer.parseInt(key.substring(6));
            return;
        }
        switch (key) {
            case "zone_previous", "zone_next" -> {
                if (zones > 0) view.zone = Math.floorMod(view.zone + (key.endsWith("next") ? 1 : -1), zones);
                view.refusal = null;
                return;
            }
            case "well_previous", "well_next" -> {
                var down = s.down();
                if (!down.isEmpty()) view.well = down.get(Math.floorMod(down.indexOf(Math.min(view.well, down.size() - 1)) + (key.endsWith("next") ? 1 : -1), down.size()));
                return;
            }
            case "span-", "span+" -> {
                view.span = Math.max(SPAN_STEP, Math.min(MOST_SPAN, view.span + (key.endsWith("+") ? SPAN_STEP : -SPAN_STEP)));
                return;
            }
            default -> {
            }
        }
        if (x.editor().locked()) return;
        if (key.startsWith("height/")) {
            int z = Integer.parseInt(key.substring(7, key.length() - 1));
            double was = s.zones().get(z).height(), next = Math.max(LEAST_HEIGHT, Math.min(MOST_HEIGHT, (Double.isFinite(was) ? was : LEAST_HEIGHT) + (key.endsWith("+") ? HEIGHT_STEP : -HEIGHT_STEP)));
            edit(x, id, null, json -> {
                array(json, "zones").get(z).getAsJsonObject().addProperty("height", next);
                // A thermowell deeper than its shorter zone stands at the zone's bottom.
                for (var element : array(json, "thermowells")) {
                    var row = element.getAsJsonObject();
                    if (row.get("zone").getAsInt() == z && row.get("depth").getAsDouble() > next) row.addProperty("depth", next);
                }
            });
            return;
        }
        if (key.startsWith("quench/")) {
            var parts = key.split("/");
            int d = Integer.parseInt(parts[1]);
            boolean on = parts[2].equals("on");
            edit(x, id, null, json -> {
                var row = quenchRow(json, d);
                row.addProperty("on", on ? "on" : "off");
                if (on && !row.has("flow")) row.addProperty("flow", quenchCapacity(s.diameter()) / 2);
                if (on && !row.has("capacity")) row.addProperty("capacity", quenchCapacity(s.diameter()));
            });
            return;
        }
        if (key.startsWith("pick/")) {
            pick(x, id, view, key.substring(5));
            return;
        }
        switch (key) {
            case "add_zone" -> {
                if (zones >= MOST_ZONES) return;
                edit(x, id, null, json -> {
                    var rows = array(json, "zones");
                    var row = new JsonObject();
                    var last = zones == 0 ? null : s.zones().getLast();
                    row.addProperty("height", Math.min(MOST_HEIGHT, last != null && last.height() > 0 ? last.height() : TrickleBedUnit.ZONE_HEIGHT));
                    if (last != null && !last.catalyst().isBlank()) row.addProperty("catalyst", last.catalyst());
                    rows.add(row);
                });
            }
            case "remove_zone" -> {
                if (zones <= 1) return;
                // The distributor above the zone taken away goes with it (the top zone's: the one below), and so do its
                // thermowells; those further down follow their zones up.
                int gone = Math.min(view.zone, zones - 1);
                edit(x, id, null, json -> {
                    array(json, "zones").remove(gone);
                    var quench = array(json, "quench");
                    int above = Math.max(0, gone - 1);
                    if (above < quench.size()) quench.remove(above);
                    var wells = array(json, "thermowells");
                    for (int j = wells.size() - 1; j >= 0; j--) {
                        var row = wells.get(j).getAsJsonObject();
                        int zone = row.get("zone").getAsInt();
                        if (zone == gone) wells.remove(j);
                        else if (zone > gone) row.addProperty("zone", zone - 1);
                    }
                });
                view.zone = Math.min(gone, zones - 2);
            }
            case "wells-" -> {
                if (s.wells().isEmpty()) return;
                int gone = Math.min(view.well, s.wells().size() - 1);
                edit(x, id, null, json -> array(json, "thermowells").remove(gone));
                view.well = Math.max(0, Math.min(gone, s.wells().size() - 2));
            }
            case "wells+" -> {
                if (zones == 0 || s.wells().size() >= MOST_WELLS) return;
                int z = Math.min(view.zone, zones - 1);
                double height = s.zones().get(z).height();
                edit(x, id, null, json -> {
                    var row = new JsonObject();
                    row.addProperty("zone", z);
                    row.addProperty("depth", Double.isFinite(height) ? height / 2 : 0);
                    array(json, "thermowells").add(row);
                });
                view.well = s.wells().size();
            }
            case "space" -> {
                int n = s.wells().size();
                if (n == 0) return;
                edit(x, id, null, json -> {
                    var wells = new JsonArray();
                    for (int j = 0; j < n; j++) {
                        var at = place(s, s.bed() * (j + .5) / n);
                        var row = new JsonObject();
                        row.addProperty("zone", at.zone());
                        row.addProperty("depth", at.depth());
                        wells.add(row);
                    }
                    json.add("thermowells", wells);
                });
            }
            case "copy_item" -> {
                if (zones == 0) return;
                var copy = copy(x.editor().sheet().catalysts(), references(), x.host().heldCatalysts());
                if (copy.refusal() != null) {
                    view.refusal = copy.refusal();
                    return;
                }
                view.refusal = null;
                choose(x, id, view.zone, copy.library(), copy.name());
            }
            default -> {
            }
        }
    }

    /** The zone in hand takes offer {@code which} ({@code none}: no catalyst); a reference design the library lacks comes in with it, in one step. */
    private static void pick(SheetContext x, String id, Door.View view, String which) {
        var s = setup(x.editor().unit(id).params());
        if (s.zones().isEmpty()) return;
        view.refusal = null;
        var library = x.editor().sheet().catalysts();
        if (which.equals("none")) {
            choose(x, id, view.zone, library, "");
            return;
        }
        var offers = offers(library, references());
        int i = Integer.parseInt(which);
        if (i < 0 || i >= offers.size()) return;
        var offer = offers.get(i);
        var next = new ArrayList<>(library);
        if (!offer.held()) next.add(new Flowsheet.Catalyst(offer.name(), offer.design()));
        choose(x, id, view.zone, next, offer.name());
    }

    /** Zone {@code zone} names {@code name} (blank: none), with the library at {@code library}: one undo step. */
    private static void choose(SheetContext x, String id, int zone, List<Flowsheet.Catalyst> library, String name) {
        if (library.equals(x.editor().sheet().catalysts()) && setup(x.editor().unit(id).params()).zones().get(zone).catalyst().equals(name)) return;
        var json = tidy(x.editor().unit(id).params().json().deepCopy());
        var row = array(json, "zones").get(zone).getAsJsonObject();
        if (name.isBlank()) row.remove("catalyst");
        else row.addProperty("catalyst", name);
        x.editor().catalysts(library, id, new Params(json), null);
    }
}
