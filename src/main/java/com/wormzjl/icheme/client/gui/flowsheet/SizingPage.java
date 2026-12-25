package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.EjectorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.FlareSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ChimneySizing;
import com.wormzjl.icheme.science.flowsheet.sizing.StillSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PressurePath;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.Reading;
import com.wormzjl.icheme.science.flowsheet.sizing.Service;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.TankSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.TurbineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * The Sizing tab (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} section 3.8, sheets 24 to 28): four views of one
 * rating. The door separates equipment type from Auto/Manual sizing, using the constructor's dimension steppers; the
 * glass holds the table, the selected item's limits and the path's stair. Every key and entry is a fact of the sheet, written
 * through {@link SheetEditor} as one step; the lamps are the last rating's, which the screen rebuilds after an edit. Keys start
 * {@code sizing/}. Minecraft-free.
 */
public final class SizingPage {
    public enum View {
        UNITS, LINES, PRESSURE, BUILD
    }

    /** What the player picked. */
    public static final class State {
        public View view = View.UNITS;
        public @Nullable String unit, line;
        public int path;
        /** The first row the item table shows. */
        public int offset;
    }

    public static final String KEY = "sizing/";

    private SizingPage() {
    }

    // ---- What the tab reads ----

    /** The rating on show: the last one, where it holds for the run on show; null before the first. */
    public static SheetSizing.@Nullable Sized sized(SheetContext x) {
        var rated = x.host().rated();
        var last = x.host().last();
        return rated != null && last != null && rated.run() == last ? rated.sized() : null;
    }

    /** Whether the tab opens (plan section 3.1 item 1): a steady run, or a run whose sizes stand red until the next is steady. */
    public static boolean open(SheetContext x) {
        var last = x.host().last();
        return last != null && (last.run().status() == FlowsheetRun.Status.STEADY || x.editor().sheet().sizing().any());
    }

    /** Whether Size all may start: a steady run that nothing has greyed, and nothing in hand. */
    public static boolean sizes(SheetContext x) {
        return x.state().steady() && !x.state().running() && x.editor().editable();
    }

    /** The red rows of a rating: units, lines that flow, and paths. Each stops Send to block (plan section 3.1); a yellow row does not. */
    public static int reds(SheetSizing.Sized sized) {
        int red = 0;
        for (var unit : sized.units().values()) if (unit.rating().lamp() == Lamp.RED) red++;
        for (var line : sized.lines().values()) if (line.line().flows() && line.rating().lamp() == Lamp.RED) red++;
        for (var path : sized.paths()) if (path.rating().lamp() == Lamp.RED) red++;
        return red;
    }

    /**
     * What Send to block stores: each unit and member at the size the tab shows ({@link SheetSizing#designs}), of the material the
     * Materials tab shows ({@link MaterialsPage#chosen}: the player's, else Auto's); none before a rating.
     */
    public static List<SentDesign> designs(SheetContext x) {
        var sized = sized(x);
        return sized == null ? List.of() : SheetSizing.designs(x.editor().sheet(), sized, id -> MaterialsPage.chosen(x, id));
    }

    /**
     * Why Send to block is off, or null while it acts: only the holder sends (D2), on a steady run nothing has greyed, with no red row and
     * something to send, and nothing in hand.
     */
    public static @Nullable String unsent(SheetContext x) {
        var host = x.host();
        if (!host.stores()) return x.text("sizing.send_nowhere");
        if (host.reader()) return x.text("sizing.send_reader");
        if (host.running() != null) return x.text("sizing.send_running");
        var sized = sized(x);
        if (sized == null || !x.state().steady()) return x.text("sizing.send_run");
        int red = reds(sized);
        if (red > 0) return x.text("sizing.send_red", red);
        if (designs(x).isEmpty()) return x.text("sizing.send_none");
        return null;
    }

    static SizingFacts facts(SheetContext x) {
        return x.editor().sheet().sizing();
    }

    static @Nullable String unit(State state, SheetSizing.Sized sized) {
        if (state.unit != null && sized.units().containsKey(state.unit)) return state.unit;
        return sized.units().isEmpty() ? null : sized.units().keySet().iterator().next();
    }

    static @Nullable String line(State state, SheetSizing.Sized sized) {
        if (state.line != null && sized.lines().containsKey(state.line)) return state.line;
        return sized.lines().isEmpty() ? null : sized.lines().keySet().iterator().next();
    }

    static @Nullable PressurePath path(State state, SheetSizing.Sized sized) {
        var paths = sized.paths();
        return paths.isEmpty() ? null : paths.get(Math.floorMod(state.path, paths.size()));
    }

    /** The size a unit shows: the one its facts hold, else what the rating proposes. */
    static @Nullable UnitSize size(SheetContext x, String id, SheetSizing.@Nullable Sized sized) {
        var held = facts(x).unit(id).size();
        if (held != null) return held;
        var rated = sized == null ? null : sized.units().get(id);
        return rated == null ? null : rated.size();
    }

    static LineSizing.@Nullable Size lineSize(SheetContext x, String id, SheetSizing.@Nullable Sized sized) {
        var held = facts(x).line(id).size();
        if (held != null) return held;
        var rated = sized == null ? null : sized.lines().get(id);
        return rated == null ? null : rated.size();
    }

    static @Nullable String block(String id) {
        int slash = id.indexOf('/');
        return slash < 0 ? null : id.substring(0, slash);
    }

    /** A unit's, a stream's or a member's name: a member under its block's tag. */
    public static String name(SheetContext x, String id) {
        var unit = x.editor().unit(id);
        if (unit != null) return unit.name();
        var stream = x.editor().stream(id);
        if (stream != null) return stream.name();
        String block = block(id);
        if (block == null) return id;
        String own = member(x, id.substring(block.length() + 1));
        var owner = x.editor().unit(block);
        return owner == null ? own : owner.name() + " " + Door.lower(own);
    }

    /** A member's own name: {@code condenser}, {@code pa 2 cooler}. */
    public static String member(SheetContext x, String member) {
        var pa = SheetSizing.PumparoundMember.of(member);
        if (pa != null) return x.text("sizing.member." + pa.key(), pa.pumparound());
        return x.text("sizing.member." + member.replace(' ', '_'));
    }

    /** The tile a unit or member is: a member's by its size. */
    private static @Nullable String tile(SheetContext x, String id, @Nullable UnitSize size) {
        var unit = x.editor().unit(id);
        if (unit != null) return unit.type();
        return switch (size) {
            case PumpSizing.Size p -> "pump";
            case PumpSizing.Plunger p -> "pump";
            case EjectorSizing.Size e -> "ejector";
            case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> "vacuum_pump";
            case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> m.family() == com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE ? "combustion_engine" : "gas_turbine";
            case FlareSizing.Size f -> "flare";
            case ChimneySizing.Size c -> "chimney";
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> "adsorber";
            case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> "desalter";
            case com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size t -> "trickle_bed";
            case com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size b -> "shell_boiler";
            case StillSizing.Size s -> "batch_still";
            case TurbineSizing.Size s -> "steam_turbine";
            case ExchangerSizing.Size e -> e.kettle() ? "kettle" : "exchanger";
            case AirCoolerSizing.Size a -> "cooler";
            case DrumSizing.Size d -> "drum";
            case null, default -> null;
        };
    }

    /** What the item is built as: its type, else its tile's name. */
    static String equipment(SheetContext x, String id, @Nullable UnitSize size) {
        if(size instanceof ExchangerSizing.Size e&&!e.kettle()&&e.type()!=com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD)return x.t().get("exchanger.equipment."+e.type().key());
        var type = type(x, id, size);
        if (type != null) return x.text("sizing.equipment." + type.name().toLowerCase(Locale.ROOT));
        String tile = tile(x, id, size);
        return tile == null ? "" : x.t().get(Tiles.name(tile));
    }

    /** The type in use: the player's key, else the size's where its tile is built as types (an exchanger tile's size is no Water cooler). */
    private static @Nullable UnitType type(SheetContext x, String id, @Nullable UnitSize size) {
        var held = facts(x).unit(id).type();
        if (held != null && facts(x).unit(id).mode()==SizingFacts.Mode.FIXED) return held;
        var typed = SizingFacts.UnitFacts.typeOf(size);
        return Tiles.builtAs(tile(x, id, size), typed) ? typed : null;
    }

    // ---- Words and numbers ----

    /** A number at the digits its size wants. */
    public static String number(double value) {
        if (!Double.isFinite(value)) return "";
        if (SheetUnits.scientific(value)) return SheetUnits.e(value);
        double a = Math.abs(value);
        return SheetUnits.number(a >= 100 ? 0 : a >= 10 ? 1 : a >= .1 || a == 0 ? 2 : 3, value);
    }

    /** Limits a size meets or not: a reading of 1 or 0, which the tab says as yes or no. */
    private static final java.util.Set<Limit> YES_NO = java.util.EnumSet.of(Limit.RUN_STEADY, Limit.UNIT_SHAPE, Limit.COLUMN_SOLVES);

    private static String withUnit(String number, String unit) {
        return number.isEmpty() || unit.isEmpty() ? number : number + " " + unit;
    }

    public static String value(SheetContext x, Reading r) {
        if (YES_NO.contains(r.limit())) return x.text(r.met() ? "sizing.yes" : "sizing.no");
        return withUnit(number(r.value()), r.limit().unit());
    }

    /** The limit as a bound: max, min, or from and to. */
    public static String limit(SheetContext x, Reading r) {
        var limit = r.limit();
        if (YES_NO.contains(limit)) return x.text("sizing.yes");
        String unit = limit.unit();
        double low = r.low(), high = r.high();
        return switch (limit.bound().sense()) {
            case MOST -> x.text("sizing.most", withUnit(number(high), unit));
            case LEAST -> x.text("sizing.least", withUnit(number(low), unit));
            case ABOVE -> x.text("sizing.above", withUnit(number(low), unit));
            case WITHIN -> x.text("sizing.within", number(low), withUnit(number(high), unit));
        };
    }

    public static String limitName(SheetContext x, Limit limit) {
        return x.text("limit." + limit.name().toLowerCase(Locale.ROOT));
    }

    /** Where a limit comes from: the world, this plan, physics, or a source's tag as written. */
    public static String source(SheetContext x, Limit limit) {
        String from = limit.source();
        if (from.startsWith("World")) return x.text("sizing.from_world");
        if (from.startsWith("This plan")) return x.text("sizing.from_plan");
        if (from.startsWith("Physics")) return x.text("sizing.from_physics");
        return from;
    }

    public static int colour(Lamp lamp) {
        return switch (lamp) {
            case GREEN -> Palette.TEAL;
            case YELLOW -> Palette.YELLOW;
            case RED -> Palette.RED;
            case NONE -> Palette.LINE;
        };
    }

    static int tone(Lamp lamp) {
        return lamp == Lamp.RED ? Palette.RED : lamp == Lamp.YELLOW ? Palette.WARN : Palette.ACCENT;
    }

    /**
     * What the player builds, in a few words (the Build list): a centrifugal pump built with its duty reads the rated flow and
     * head to enter in the constructor, then its discharge and its design speed (rpm, the constructor's rated speed) ({@link PumpSizing#built(PumpSizing.Size, PumpSizing.Duty)}),
     * and where its rated head is more than one stage its stages ({@link com.wormzjl.icheme.science.equipment.design.UnitRatings#stages}: the
     * constructor builds it as a barrel; WP7 step 3 of batch 2026-11-27-port-lines-and-desalter-unit); any other size, or a pump with no
     * duty, reads as {@link #sizeText}.
     */
    public static String buildText(SheetContext x, @Nullable UnitSize size, com.wormzjl.icheme.science.flowsheet.sizing.Rating rating) {
        if (size instanceof PumpSizing.Size p) {
            var built = PumpSizing.built(p, PumpSizing.Duty.of(rating));
            if (built != null && !built.equals(p.shape())) {
                var u = x.units();
                String flow = number(u.time().display(built.duty().flow() / 3600)), unit = u.time().unit("m³"), head = number(built.duty().head()),
                        discharge = discharge(p.discharge()), speed = SheetUnits.number(0, com.wormzjl.icheme.science.equipment.UnitDesign.designSpeed(built));
                int stages = com.wormzjl.icheme.science.equipment.design.UnitRatings.stages(built.duty().head());
                return stages > 1 ? x.text("sizing.size.pump_duty_stages", flow, unit, head, discharge, speed, stages)
                        : x.text("sizing.size.pump_duty", flow, unit, head, discharge, speed);
            }
        }
        return sizeText(x, size);
    }

    /** A pump's discharge, m: two places, three off the hundredths (0.065 and 0.08 m, batch 2026-12-04-test-world-pump-control). */
    static String discharge(double d) {
        return SheetUnits.number(Math.abs(d * 100 - Math.rint(d * 100)) < 1e-6 ? 2 : 3, d);
    }

    /** A size in a few words: sheet 24's Size column. */
    public static String sizeText(SheetContext x, @Nullable UnitSize size) {
        String text = switch (size) {
            case PumpSizing.Size p -> x.text("sizing.size.pump", discharge(p.discharge()));
            case PumpSizing.Plunger p -> x.text("sizing.size.plunger_pump", com.wormzjl.icheme.science.equipment.UnitDesign.plungerPumpModel(p.shape()));
            case EjectorSizing.Size e -> x.text("sizing.size.ejector", SheetUnits.number(2, e.suction()));
            case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> x.text("sizing.size.vacuum_pump", com.wormzjl.icheme.science.equipment.UnitDesign.vacuumPumpModel(v.shape()));
            case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> x.text("sizing.size.prime_mover", com.wormzjl.icheme.science.equipment.UnitDesign.primeMoverModel(m.shape()).name());
            case FlareSizing.Size f -> x.text("sizing.size.flare", SheetUnits.number(2, f.tip()));
            case ChimneySizing.Size c -> x.text("sizing.size.chimney", SheetUnits.number(2, c.diameter()), c.height());
            case com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size b -> x.text("sizing.size.shell_boiler", SheetUnits.number(2, b.rating() / 1e6));
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> x.text("sizing.size.adsorber", a.beds(), SheetUnits.number(1, a.diameter()));
            case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> x.text("sizing.size.desalter", SheetUnits.number(1, d.diameter()), d.length());
            case com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size t -> x.text("sizing.size.trickle_bed", SheetUnits.number(1, t.diameter()), t.zoneHeights().size(), SheetUnits.number(1, t.design().height()));
            case StillSizing.Size s -> x.text("sizing.size.still", SheetUnits.number(0, s.pot()));
            case TurbineSizing.Size s -> x.text("sizing.size.turbine", SheetUnits.number(0, s.power()), s.steam().name(), SheetUnits.number(0, s.exhaust()));
            case ExchangerSizing.Size e -> x.text("sizing.size.exchanger", SheetUnits.number(2, e.shell()), e.tubes());
            case AirCoolerSizing.Size a -> x.text("sizing.size.air_cooler", a.bank().parallel(), a.bank().series(), SheetUnits.number(1, a.width()), a.length());
            case HeaterSizing.Size h -> x.text("sizing.size.heater", SheetUnits.number(1, h.diameter()), h.length());
            case CompressorSizing.Size k -> x.text("sizing.size.compressor", SheetUnits.number(2, k.size()), k.length());
            case DrumSizing.Size d -> x.text(d.boot() ? "sizing.size.drum_boot" : "sizing.size.drum", SheetUnits.number(1, d.diameter()), d.length());
            case TankSizing.Size t -> x.text("sizing.size.tank", SheetUnits.number(1, t.diameter()), t.shell());
            case ValveSizing.Size v -> x.text("sizing.size.valve", SheetUnits.number(2, v.bore()));
            case ColumnSizing.Size c -> x.text("sizing.size.column", SheetUnits.number(1, c.diameter()), c.layout().trays(), SheetUnits.number(1, c.height()));
            case com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size t -> t.kind() == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER
                    ? x.text("sizing.size.induced_tower", t.bank().columns(), t.bank().rows(), UnitDesign.size(t.size()), t.length())
                    : x.text("sizing.size.natural_tower", UnitDesign.size(t.size()), t.length());
            case null -> "";
        };
        return size != null && size.count() > 1 ? x.text("sizing.size.count", size.count(), text) : text;
    }

    static String lineSizeText(SheetContext x, LineSizing.@Nullable Size size) {
        if (size == null) return "";
        String bore = SheetUnits.number(2, size.bore());
        return size.runs() > 1 ? x.text("sizing.size.count", size.runs(), bore) : bore;
    }

    // ---- The door ----

    private static Column.Button position(String key, String text, boolean latched, boolean edits) {
        return new Column.Button(KEY + key, text, edits && !latched, null, latched);
    }

    public static List<Column.Row> rows(SheetContext x, State state) {
        var rows = new ArrayList<Column.Row>();
        rows.add(Door.group(x.text("sizing.view"),
                new Column.Buttons(List.of(Door.position(KEY + "view/0", x.text("sizing.units"), state.view == View.UNITS), Door.position(KEY + "view/1", x.text("sizing.lines"), state.view == View.LINES))),
                new Column.Buttons(List.of(Door.position(KEY + "view/2", x.text("sizing.pressure"), state.view == View.PRESSURE), Door.position(KEY + "view/3", x.text("sizing.build"), state.view == View.BUILD)))));
        rows.add(Door.group(x.text("sizing.design"), Door.entry(KEY + "design_flow", x.text("sizing.design_flow"), "%"), Door.entry(KEY + "line_length", x.text("sizing.line_length"), "m"),
                Door.entry(KEY + "pa_fall", x.text("sizing.pa_fall"), "K"), Door.entry(KEY + "water_hardness", x.text("sizing.water_hardness"), "mg/kg")));
        var sized = sized(x);
        if (sized == null) return rows;
        switch (state.view) {
            case UNITS -> {
                String id = unit(state, sized);
                if (id != null) rows.addAll(unitGroups(x, id, sized));
            }
            case LINES -> {
                String id = line(state, sized);
                if (id != null) rows.add(lineGroup(x, id, sized));
            }
            case PRESSURE -> {
                var path = path(state, sized);
                if (path != null) rows.add(pathGroup(x, state, sized, path));
            }
            case BUILD -> rows.add(buildGroup(x, sized));
        }
        return rows;
    }

    private static List<Column.Row> unitGroups(SheetContext x, String id, SheetSizing.Sized sized) {
        boolean edits = x.editor().editable();
        var held = facts(x).unit(id);
        var size = size(x, id, sized);
        var group = new ArrayList<Column.Row>();
        var equipmentRows = new ArrayList<Column.Row>();
        var methodRows = new ArrayList<Column.Row>();
        // A valve's bore is its inlet line's and a cooling tower's size its tile's geometry: neither has Auto or Fixed.
        // A trickle bed (batch 2026-12-11-catalyst-trickle-bed, S1.5) and an adsorber set (batch 2026-12-25-pressure-swing-adsorption, S1)
        // are set up on their doors: the sheet never sizes them, so neither.
        boolean valve = size instanceof ValveSizing.Size || size instanceof com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size || size instanceof com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size
                || size instanceof com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size set && !set.fact();
        if (!valve) methodRows.add(new Column.Buttons(List.of(position("auto", x.text("sizing.auto"), held.mode() == SizingFacts.Mode.AUTO, edits),
                position("fixed", x.text("sizing.fixed"), held.mode() == SizingFacts.Mode.FIXED, edits))));
        var unit = x.editor().unit(id);
        var types = unit == null ? List.<UnitType>of() : Tiles.types(unit.type());
        if (!types.isEmpty()) {
            var shown = type(x, id, size);
            var keys = new ArrayList<Column.Button>();
            for (var type : types)
                keys.add(new Column.Button(KEY + "type/" + type.name(), x.text("sizing.type." + type.name().toLowerCase(Locale.ROOT)), edits&&held.mode()==SizingFacts.Mode.FIXED, x.text("sizing.manual_hint"), type == shown));
            equipmentRows.add(new Column.Buttons(keys));
        }
        if (types.isEmpty()) equipmentRows.add(new Column.Line(equipment(x, id, size), Palette.TEXT));
        if(size instanceof ExchangerSizing.Size e&&!e.kettle()) {
            var subtypes=new ArrayList<Column.Button>();
            for(var subtype:com.wormzjl.icheme.science.equipment.ExchangerType.CATALOG)subtypes.add(new Column.Button(KEY+"exchanger/"+subtype.name(),x.t().get("exchanger.type."+subtype.key()),edits&&held.mode()==SizingFacts.Mode.FIXED,x.t().get("exchanger.type_hint"),e.type()==subtype));
            equipmentRows.add(new Column.Buttons(subtypes));
        }
        String hint = x.text("sizing.fixed_hint");
        switch (size) {
            case PumpSizing.Size p -> group.add(Door.entry(KEY + "size/discharge", x.text("sizing.discharge"), "m"));
            case PumpSizing.Plunger p -> group.add(Door.entry(KEY + "size/model", x.text("sizing.model"), ""));
            case EjectorSizing.Size e -> group.add(Door.entry(KEY + "size/suction", x.text("sizing.suction"), "m"));
            case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> group.add(Door.entry(KEY + "size/model", x.text("sizing.model"), ""));
            case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> group.add(Door.entry(KEY + "size/model", x.text("sizing.model"), ""));
            case FlareSizing.Size f -> group.add(Door.entry(KEY + "size/tip", x.text("sizing.tip"), "m"));
            case com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size b -> group.add(Door.entry(KEY + "size/rating", x.text("sizing.boiler_rating"), "MW"));
            // An adsorber set's beds, shown: they are changed on the tile's door.
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a when !a.fact() -> {
                group.add(Door.meter(x.text("sizing.diameter"), SheetUnits.number(1, a.diameter()), "m"));
                group.add(Door.meter(x.text("sizing.beds"), Integer.toString(a.beds()), ""));
            }
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> {
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.entry(KEY + "size/beds", x.text("sizing.beds"), ""));
            }
            case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> {
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.entry(KEY + "size/length", x.text("sizing.length"), "m"));
            }
            case ChimneySizing.Size c -> {
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.entry(KEY + "size/height", x.text("sizing.height"), "m"));
            }
            case StillSizing.Size s -> group.add(Door.entry(KEY + "size/pot", x.text("sizing.pot"), "L"));
            case TurbineSizing.Size s -> {
                group.add(Door.entry(KEY + "size/power", x.text("sizing.power"), "kW"));
                group.add(Door.entry(KEY + "size/exhaust", x.text("sizing.exhaust"), "kPa"));
            }
            case ExchangerSizing.Size e -> {
                group.add(new Column.Setting(KEY + "size/count", x.text("sizing.shells"), Integer.toString(e.shells()), "", hint, edits));
                group.add(Door.entry(KEY + "size/shell", x.text("sizing.shell"), "m"));
                // A kettle in steam service has one dimension: its tubes follow its shell (D1).
                if (!steam(x, id, e)) group.add(Door.entry(KEY + "size/tubes", x.text("sizing.tubes"), "m"));
            }
            case AirCoolerSizing.Size a -> {
                group.add(new Column.Setting(KEY + "size/count", x.text("sizing.banks"), Integer.toString(a.banks()), "", hint, edits));
                group.add(new Column.Setting(KEY + "size/parallel", x.text("sizing.parallel"), Integer.toString(a.bank().parallel()), "", hint, edits));
                group.add(new Column.Setting(KEY + "size/series", x.text("sizing.series"), Integer.toString(a.bank().series()), "", hint, edits));
                group.add(new Column.Setting(KEY + "size/bay", x.t().get(ConstructorColumn.KEY + "bay"), UnitDesign.size(a.width()), "m", hint, edits));
            }
            case HeaterSizing.Size h -> {
                group.add(new Column.Setting(KEY + "size/count", x.text("sizing.count"), Integer.toString(h.count()), "", hint, edits));
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
            }
            case CompressorSizing.Size k -> {
                group.add(Door.entry(KEY + "size/size", x.text("sizing.frame"), "m"));
                group.add(Door.entry(KEY + "size/length", x.text("sizing.length"), "m"));
            }
            case DrumSizing.Size d -> {
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.entry(KEY + "size/length", x.text("sizing.length"), "m"));
                group.add(new Column.Buttons(List.of(new Column.Button(KEY + "size/boot", x.text("sizing.boot"), edits && held.mode() == SizingFacts.Mode.FIXED, x.text("sizing.boot_hint"), d.boot()),
                        new Column.Button(KEY + "size/demister", x.text("sizing.demister"), edits && held.mode() == SizingFacts.Mode.FIXED, x.text("sizing.demister_hint"), d.demister()))));
            }
            case TankSizing.Size t -> {
                group.add(new Column.Setting(KEY + "size/count", x.text("sizing.count"), Integer.toString(t.count()), "", hint, edits));
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.entry(KEY + "size/shell", x.text("sizing.height"), "m"));
            }
            case ValveSizing.Size v -> group.add(Door.meter(x.text("sizing.bore"), SheetUnits.number(2, v.bore()), "m"));
            // The reactor's door's setup, shown; it is changed on the tile's door.
            case com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size t -> {
                group.add(Door.meter(x.text("sizing.diameter"), SheetUnits.number(1, t.diameter()), "m"));
                group.add(Door.meter(x.text("sizing.zones"), Integer.toString(t.zoneHeights().size()), ""));
                group.add(Door.meter(x.text("sizing.height"), SheetUnits.number(1, t.design().height()), "m"));
            }
            case com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size t -> {
                // The tile's geometry, shown as the constructor's tower page names it; it is changed on the tile's door.
                var design = UnitDesign.of(t.kind());
                group.add(Door.meter(x.t().get(ConstructorColumn.KEY + design.sizeRow()), UnitDesign.size(t.size()), "m"));
                group.add(Door.meter(x.t().get(ConstructorColumn.KEY + design.lengthRow()), Integer.toString(t.length()), "m"));
                if (t.kind() == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER) {
                    group.add(Door.meter(x.t().get(ConstructorColumn.KEY + "tower_columns"), Integer.toString(t.bank().columns()), ""));
                    group.add(Door.meter(x.t().get(ConstructorColumn.KEY + "tower_rows"), Integer.toString(t.bank().rows()), ""));
                }
            }
            case ColumnSizing.Size c -> {
                group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
                group.add(Door.meter(x.text("sizing.trays"), Integer.toString(c.layout().trays()), ""));
                group.add(Door.meter(x.text("sizing.height"), SheetUnits.number(1, c.height()), "m"));
            }
            case null -> {
                if (unit != null && unit.type().equals("column")) group.add(Door.entry(KEY + "size/diameter", x.text("sizing.diameter"), "m"));
            }
        }
        String tile = tile(x, id, size);
        if ("drum".equals(tile) && unit != null) group.add(Door.entry(KEY + "hold", x.text("sizing.hold"), "min"));
        if ("storage_tank".equals(tile)) group.add(Door.entry(KEY + "hold", x.text("sizing.hold"), "h"));
        var values = values(x, newState(id));
        var dimensions = dimensions(size);
        boolean manual = held.mode() == SizingFacts.Mode.FIXED;
        for (int i = 0; i < group.size(); i++) {
            var row = group.get(i);
            if (row instanceof Column.Field field && field.key().startsWith(KEY + "size/")) {
                String label = field.label(), unitText = field.unit(), fieldName = field.key().substring((KEY + "size/").length());
                String shown = values.getOrDefault(field.key(), "");
                if (dimensions != null) {
                    var design = UnitDesign.of(dimensions.kind());
                    boolean main = fieldName.equals(dimensions.main());
                    if (!main && dimensions.length() == null) {
                        group.remove(i--);
                        continue;
                    }
                    label = x.t().get(ConstructorColumn.KEY + (main ? design.sizeRow() : design.lengthRow()));
                    unitText = main ? design.sizeUnit() : design.lengthInMetres() ? "m" : "";
                    // A model's box reads what its unit names, the model's capacity (m³/h, a prime mover's MW), as the
                    // constructor's row does; the steppers step the model (P2 of batch 2026-11-16-supercritical-followups, item 5).
                    if (main && dimensions.main().equals("model")) shown = design.sizeText(dimensions.size());
                } else if (size instanceof DrumSizing.Size && fieldName.equals("length")) label = x.t().get(ConstructorColumn.KEY + "tangent_length");
                group.set(i, new Column.Setting(field.key(), label, shown, unitText, x.text(manual ? "sizing.fixed_hint" : "sizing.manual_hint"), edits && manual));
            } else if (row instanceof Column.Setting setting && setting.key().startsWith(KEY + "size/"))
                group.set(i, new Column.Setting(setting.key(), setting.label(), setting.value(), setting.unit(), x.text(manual ? "sizing.fixed_hint" : "sizing.manual_hint"), edits && manual));
        }
        equipmentRows.addAll(group);
        var rows = new ArrayList<Column.Row>();
        if (!methodRows.isEmpty()) rows.add(new Column.Group(x.text("sizing.method"), x.text("sizing.method_hint"), methodRows));
        rows.add(new Column.Group(x.text("sizing.equipment"), name(x, id), equipmentRows));
        return rows;
    }

    private static State newState(String id) {
        var state = new State();
        state.unit = id;
        return state;
    }

    /** The same dimensional definitions and grids that the equipment constructor uses. */
    private record Dimensions(EquipmentShape.Kind kind, String main, @Nullable String length, double size, int second) {
    }

    private static @Nullable Dimensions dimensions(@Nullable UnitSize size) {
        return switch (size) {
            case PumpSizing.Size p -> new Dimensions(EquipmentShape.Kind.PUMP, "discharge", null, p.discharge(), 1);
            case PumpSizing.Plunger p -> new Dimensions(EquipmentShape.Kind.PLUNGER_PUMP, "model", null, p.model(), 1);
            case EjectorSizing.Size e -> new Dimensions(EquipmentShape.Kind.EJECTOR, "suction", null, e.suction(), 1);
            case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> new Dimensions(v.shape().kind(), "model", null, v.model(), (int) v.shape().tangentLength());
            case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> new Dimensions(m.shape().kind(), "model", null, m.model(), (int) m.shape().tangentLength());
            case FlareSizing.Size f -> new Dimensions(EquipmentShape.Kind.FLARE_STACK, "tip", null, f.tip(), 1);
            case ChimneySizing.Size c -> new Dimensions(c.kind(), "diameter", "height", c.diameter(), c.height());
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a when !a.fact() -> null;
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> new Dimensions(EquipmentShape.Kind.ADSORBER, "diameter", "beds", a.diameter(), a.beds());
            case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> new Dimensions(EquipmentShape.Kind.DESALTER, "diameter", "length", d.diameter(), d.length());
            case StillSizing.Size s -> new Dimensions(EquipmentShape.Kind.BATCH_STILL, "pot", null, s.pot(), 1);
            case ExchangerSizing.Size e -> new Dimensions(e.kettle() ? EquipmentShape.Kind.KETTLE : EquipmentShape.Kind.EXCHANGER, "shell", "tubes", e.shell(), e.tubes());
            case HeaterSizing.Size h -> new Dimensions(h.type().kind(), "diameter", null, h.diameter(), h.length());
            case CompressorSizing.Size c -> new Dimensions(c.type().kind(), "size", "length", c.size(), c.length());
            case TankSizing.Size t -> new Dimensions(t.type().kind(), "diameter", t.type() == UnitType.SPHERE ? null : "shell", t.diameter(), t.shell());
            case null, default -> null;
        };
    }

    private static int length(UnitDesign design, double size, int value) {
        int least = design.minLength(size), next = Math.clamp(value, least, design.maxLength(size));
        return next - (next - least) % design.lengthStep();
    }

    /** Whether {@code size} of unit {@code id} is a kettle in steam service (its door's, or a pumparound kettle). */
    private static boolean steam(SheetContext x, String id, UnitSize size) {
        return size instanceof ExchangerSizing.Size e && e.kettle() && SheetSizing.steamKettle(x.editor().sheet(), sized(x), id);
    }

    /** A steam kettle on its shell {@code shell}: from the least steam size up, its tubes the length its shell gives. */
    private static ExchangerSizing.Size steamKettle(ExchangerSizing.Size e, double shell) {
        var design = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        double next = design.snap(shell, EquipmentShape.Service.STEAM_GENERATOR);
        return new ExchangerSizing.Size(true, e.shells(), next, design.defaultLength(next, EquipmentShape.Service.STEAM_GENERATOR), e.type());
    }

    /** One constructor-style step, clamped to its range; length follows a changed main size. */
    static @Nullable UnitSize stepped(UnitSize size, String field, int by) {
        return stepped(size, field, by, false);
    }

    /** As above; {@code steam}, a kettle in steam service: its shell steps on the steam sizes and its tubes follow. */
    static @Nullable UnitSize stepped(UnitSize size, String field, int by, boolean steam) {
        if (steam && size instanceof ExchangerSizing.Size e && e.kettle() && !field.equals("count")) {
            if (!field.equals("shell")) return null;
            return steamKettle(e, UnitDesign.of(EquipmentShape.Kind.KETTLE).step(e.shell(), by, EquipmentShape.Service.STEAM_GENERATOR));
        }
        if (field.equals("count")) {
            int most = size instanceof ExchangerSizing.Size || size instanceof AirCoolerSizing.Size ? ColumnComponents.MAX_UNITS : Integer.MAX_VALUE;
            return resized(size, field, Math.clamp(size.count() + by, 1, most));
        }
        if (size instanceof AirCoolerSizing.Size a) {
            if (field.equals("bay")) {
                double width = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER).step(a.width(), by);
                return width == a.width() ? a : new AirCoolerSizing.Size(width, a.bank(), a.banks());
            }
            if (field.equals("parallel")) return resized(size, field, Math.clamp(a.bank().parallel() + by, 1, ProcessUnit.Bank.MAX_PARALLEL));
            if (field.equals("series")) return resized(size, field, Math.clamp(a.bank().series() + by, 1, ProcessUnit.Bank.MAX_SERIES));
        }
        if (size instanceof TurbineSizing.Size t) {
            var duty = UnitDesign.of(EquipmentShape.Kind.STEAM_TURBINE).step(MachineDuty.turbine(t.power(), t.steam(), t.exhaust()), field, by);
            return new TurbineSizing.Size(duty.power(), duty.steam(), duty.exhaust());
        }
        if (size instanceof DrumSizing.Size d) return switch (field) {
            case "diameter" -> resized(size, field, Math.clamp(Math.round((d.diameter() + .5 * by) * 2) / 2., d.leastDiameter(), EquipmentShape.MAX_DIAMETER));
            case "length" -> resized(size, field, Math.clamp(d.length() + by, 1, (int) EquipmentShape.MAX_TANGENT_LENGTH));
            default -> null;
        };
        if (size instanceof ColumnSizing.Size c && field.equals("diameter"))
            return new ColumnSizing.Size(Math.clamp(Math.round((c.diameter() + .5 * by) * 2) / 2., EquipmentShape.MIN_DIAMETER, EquipmentShape.MAX_COLUMN_DIAMETER), c.layout());
        var dimensions = dimensions(size);
        if (dimensions == null) return null;
        var design = UnitDesign.of(dimensions.kind());
        if (field.equals(dimensions.main())) {
            double next = design.step(dimensions.size(), by);
            if (size instanceof TankSizing.Size t && t.type() == UnitType.SPHERE) return new TankSizing.Size(t.type(), t.count(), next, design.defaultLength(next));
            var resized = resized(size, field, next);
            return dimensions.length() == null ? resized : resized(resized, dimensions.length(), length(design, next, dimensions.second()));
        }
        if (field.equals(dimensions.length())) return resized(size, field, length(design, dimensions.size(), dimensions.second() + by * design.lengthStep()));
        return null;
    }

    private static Column.Group lineGroup(SheetContext x, String id, SheetSizing.Sized sized) {
        boolean edits = x.editor().editable();
        var held = x.editor().sheet().sizing().line(id);
        var rated = sized.lines().get(id);
        var size = lineSize(x, id, sized);
        var group = new ArrayList<Column.Row>();
        group.add(new Column.Buttons(List.of(position("line/auto", x.text("sizing.auto"), held.mode() == SizingFacts.Mode.AUTO, edits),
                position("line/fixed", x.text("sizing.fixed"), held.mode() == SizingFacts.Mode.FIXED, edits))));
        var service = held.service() != null ? held.service() : rated.line().service();
        String said = service == null ? x.text("sizing.no_flow") : x.text("sizing.service." + service.name().toLowerCase(Locale.ROOT));
        group.add(new Column.Buttons(List.of(new Column.Button(KEY + "service", said, edits, x.text(held.service() == null ? "sizing.service_hint" : "sizing.service_held_hint")))));
        group.add(Door.entry(KEY + "line/bore", x.text("sizing.bore"), "m"));
        group.add(new Column.Setting(KEY + "line/runs", x.text("sizing.runs"), size == null ? "1" : Integer.toString(size.runs()), "", x.text("sizing.fixed_hint"), edits));
        group.add(Door.entry(KEY + "line/length", x.text("sizing.line_length"), "m"));
        return new Column.Group(name(x, id), null, group);
    }

    private static Column.Group pathGroup(SheetContext x, State state, SheetSizing.Sized sized, PressurePath path) {
        int n = sized.paths().size(), i = Math.floorMod(state.path, n) + 1;
        var group = new ArrayList<Column.Row>();
        group.add(new Column.Setting(KEY + "path", x.text("sizing.path"), x.text("sizing.of", i, n), "", x.text("sizing.path_hint"), n > 1));
        group.add(Door.meter("from", x.text("sizing.from"), SheetUnits.number(2, path.from()), "bar"));
        group.add(Door.meter("head", x.text("sizing.head"), SheetUnits.number(2, path.head()), "bar"));
        group.add(Door.meter("to", x.text("sizing.to"), SheetUnits.number(2, path.to()), "bar"));
        group.add(Door.meter("available", x.text("sizing.available"), SheetUnits.number(2, path.available()), "bar"));
        group.add(Door.meter("lost", x.text("sizing.lost"), SheetUnits.number(2, path.lost()), "bar"));
        group.add(Door.meter("spare", x.text("sizing.spare"), SheetUnits.number(2, path.spare()), "bar"));
        return new Column.Group(x.text("sizing.path_group"), null, group);
    }

    private static Column.Group buildGroup(SheetContext x, SheetSizing.Sized sized) {
        int lines = 0;
        double pipe = 0, largest = 0;
        var basis = facts(x).basis();
        for (var entry : sized.lines().entrySet()) {
            var size = lineSize(x, entry.getKey(), sized);
            if (size == null || !entry.getValue().line().flows()) continue;
            lines++;
            pipe += size.runs() * basis.length(facts(x).line(entry.getKey()).length());
            largest = Math.max(largest, size.bore());
        }
        return Door.group(x.text("sizing.lines"), Door.meter("count", x.text("sizing.line_count"), Integer.toString(lines), ""), Door.meter("pipe", x.text("sizing.pipe"), SheetUnits.number(0, pipe), "m"),
                Door.meter("largest", x.text("sizing.largest"), SheetUnits.number(2, largest), "m"));
    }

    /** What the entries hold. */
    public static Map<String, String> values(SheetContext x, State state) {
        var values = new HashMap<String, String>();
        var basis = facts(x).basis();
        values.put(KEY + "design_flow", SheetUnits.number(0, basis.designFlow() * 100));
        values.put(KEY + "line_length", SheetUnits.number(0, basis.lineLength()));
        values.put(KEY + "pa_fall", SheetUnits.number(0, basis.paFall()));
        values.put(KEY + "water_hardness", SheetUnits.number(0, basis.waterHardness() * 1e6));
        var sized = sized(x);
        if (sized == null) return values;
        String unit = unit(state, sized);
        if (state.view == View.UNITS && unit != null) {
            switch (size(x, unit, sized)) {
                case PumpSizing.Size p -> values.put(KEY + "size/discharge", discharge(p.discharge()));
                case PumpSizing.Plunger p -> values.put(KEY + "size/model", Integer.toString(p.model()));
                case EjectorSizing.Size e -> values.put(KEY + "size/suction", SheetUnits.number(2, e.suction()));
                case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> values.put(KEY + "size/model", Integer.toString(v.model()));
                case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> values.put(KEY + "size/model", Integer.toString(m.model()));
                case FlareSizing.Size f -> values.put(KEY + "size/tip", SheetUnits.number(2, f.tip()));
                case com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size b -> values.put(KEY + "size/rating", SheetUnits.number(2, b.rating() / 1e6));
                case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a when !a.fact() -> {
                }
                case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> {
                    values.put(KEY + "size/diameter", SheetUnits.number(1, a.diameter()));
                    values.put(KEY + "size/beds", Integer.toString(a.beds()));
                }
                case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> {
                    values.put(KEY + "size/diameter", SheetUnits.number(1, d.diameter()));
                    values.put(KEY + "size/length", Integer.toString(d.length()));
                }
                case ChimneySizing.Size c -> {
                    values.put(KEY + "size/diameter", SheetUnits.number(2, c.diameter()));
                    values.put(KEY + "size/height", Integer.toString(c.height()));
                }
                case StillSizing.Size s -> values.put(KEY + "size/pot", SheetUnits.number(0, s.pot()));
                case TurbineSizing.Size s -> {
                    values.put(KEY + "size/power", SheetUnits.number(0, s.power()));
                    values.put(KEY + "size/exhaust", SheetUnits.number(0, s.exhaust()));
                }
                case ExchangerSizing.Size e -> {
                    values.put(KEY + "size/shell", SheetUnits.number(2, e.shell()));
                    values.put(KEY + "size/tubes", Integer.toString(e.tubes()));
                }
                case AirCoolerSizing.Size a -> { } // The bay width and bank counts are steppers.
                case HeaterSizing.Size h -> values.put(KEY + "size/diameter", UnitDesign.size(h.diameter()));
                case CompressorSizing.Size k -> {
                    values.put(KEY + "size/size", SheetUnits.number(2, k.size()));
                    values.put(KEY + "size/length", Integer.toString(k.length()));
                }
                case DrumSizing.Size d -> {
                    values.put(KEY + "size/diameter", SheetUnits.number(1, d.diameter()));
                    values.put(KEY + "size/length", Integer.toString(d.length()));
                }
                case TankSizing.Size t -> {
                    values.put(KEY + "size/diameter", SheetUnits.number(1, t.diameter()));
                    values.put(KEY + "size/shell", Integer.toString(t.shell()));
                }
                case null, default -> {
                }
            }
            var column = x.editor().unit(unit);
            if (column != null && column.type().equals("column")) values.put(KEY + "size/diameter", SheetUnits.number(1, ColumnDoor.of(column.params()).diameter()));
            var hold = facts(x).unit(unit).hold();
            values.put(KEY + "hold", hold == null ? "" : number(hold));
        }
        String line = line(state, sized);
        if (state.view == View.LINES && line != null) {
            var size = lineSize(x, line, sized);
            values.put(KEY + "line/bore", size == null ? "" : SheetUnits.number(2, size.bore()));
            values.put(KEY + "line/length", SheetUnits.number(0, facts(x).basis().length(facts(x).line(line).length())));
        }
        return values;
    }

    /** An entry typed: the basis, a hold, or a size, which keeps the item Fixed there. A value the item cannot take changes nothing. */
    public static void entry(SheetContext x, State state, String key, String text) {
        if (!key.startsWith(KEY)) return;
        key = key.substring(KEY.length());
        var value = SheetContext.number(text);
        String step = "entry sizing " + key;
        var facts = facts(x);
        var basis = facts.basis();
        try {
            switch (key) {
                case "design_flow" -> {
                    if (value != null) x.editor().sizing(facts.with(new DesignBasis(value / 100, basis.lineLength(), basis.paFall(), basis.waterHardness())), step);
                }
                case "line_length" -> {
                    if (value != null) x.editor().sizing(facts.with(new DesignBasis(basis.designFlow(), value, basis.paFall(), basis.waterHardness())), step);
                }
                case "pa_fall" -> {
                    if (value != null) x.editor().sizing(facts.with(new DesignBasis(basis.designFlow(), basis.lineLength(), value, basis.waterHardness())), step);
                }
                // The sheet's water hardness, mg/kg (batch 2026-12-04-steam-generation WP9).
                case "water_hardness" -> {
                    if (value != null) x.editor().sizing(facts.with(basis.withWaterHardness(value / 1e6)), step);
                }
                default -> typed(x, state, key, value, step);
            }
        } catch (IllegalArgumentException refused) {
            // A size the constructor's records refuse stays as it was; the entry shows what the player typed until the next rebuild.
        }
    }

    private static void typed(SheetContext x, State state, String key, @Nullable Double value, String step) {
        var sized = sized(x);
        if (sized == null) return;
        var facts = facts(x);
        if (state.view == View.LINES) {
            String id = line(state, sized);
            if (id == null) return;
            var held = facts.line(id);
            if (key.equals("line/length")) x.editor().sizing(facts.with(id, held.lasting(value == null || !(value > 0) ? null : value)), step);
            else if (key.equals("line/bore") && value != null) {
                var size = lineSize(x, id, sized);
                x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.FIXED).with(new LineSizing.Size(value, size == null ? 1 : size.runs()))), step);
            }
            return;
        }
        String id = unit(state, sized);
        if (id == null) return;
        var held = facts.unit(id);
        if (key.equals("hold")) {
            x.editor().sizing(facts.with(id, held.holding(value == null || !(value > 0) ? null : value)), step);
            return;
        }
        if (value == null || !key.startsWith("size/")) return;
        var unit = x.editor().unit(id);
        if (unit != null && unit.type().equals("column") && key.equals("size/diameter")) {
            var json = unit.params().json().deepCopy();
            json.addProperty("diameter", value);
            x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.FIXED)), id, new Params(json), step);
            return;
        }
        var size = size(x, id, sized);
        if (size == null) return;
        UnitSize next;
        if (steam(x, id, size)) next = key.equals("size/shell") ? steamKettle((ExchangerSizing.Size) size, value) : key.equals("size/tubes") ? null : resized(size, key.substring(5), value);
        else next = resized(size, key.substring(5), value);
        if (next != null) keep(x, id, next, step);
    }

    /** {@code size} with one field at {@code value}; null for a field it has not. Throws for a value its record refuses. */
    private static @Nullable UnitSize resized(UnitSize size, String field, double value) {
        int whole = (int) Math.round(value);
        return switch (size) {
            case PumpSizing.Size p -> field.equals("discharge") ? new PumpSizing.Size(value) : null;
            case PumpSizing.Plunger p -> field.equals("model") ? new PumpSizing.Plunger(whole) : null;
            case EjectorSizing.Size e -> field.equals("suction") ? new EjectorSizing.Size(value) : null;
            case com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size v -> field.equals("model") ? new com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size(v.type(), whole) : null;
            case com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size m -> field.equals("model") ? new com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size(m.family(), whole, m.coil()) : null;
            case FlareSizing.Size f -> field.equals("tip") ? new FlareSizing.Size(value) : null;
            case com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size b -> field.equals("rating") ? new com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size(value * 1e6) : null;
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a when !a.fact() -> null;
            case com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size a -> switch (field) {
                case "diameter" -> new com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size(value, a.beds());
                case "beds" -> new com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size(a.diameter(), whole);
                default -> null;
            };
            case com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size d -> switch (field) {
                case "diameter" -> new com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size(value, d.length());
                case "length" -> new com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size(d.diameter(), whole);
                default -> null;
            };
            case ChimneySizing.Size c -> switch (field) {
                case "diameter" -> new ChimneySizing.Size(c.kind(), value, c.height());
                case "height" -> new ChimneySizing.Size(c.kind(), c.diameter(), whole);
                default -> null;
            };
            case StillSizing.Size s -> field.equals("pot") ? s.withPot(value) : null;
            case TurbineSizing.Size s -> switch (field) {
                case "power" -> new TurbineSizing.Size(value, s.steam(), s.exhaust());
                case "exhaust" -> new TurbineSizing.Size(s.power(), s.steam(), value);
                default -> null;
            };
            case ExchangerSizing.Size e -> switch (field) {
                case "count" -> e.withShells(whole);
                case "shell" -> new ExchangerSizing.Size(e.kettle(), e.shells(), value, e.tubes(),e.type());
                case "tubes" -> new ExchangerSizing.Size(e.kettle(), e.shells(), e.shell(), whole,e.type());
                default -> null;
            };
            case AirCoolerSizing.Size a -> switch (field) {
                case "count" -> a.withBanks(whole);
                case "parallel" -> new AirCoolerSizing.Size(a.width(), new ProcessUnit.Bank(whole, a.bank().series()), a.banks());
                case "series" -> new AirCoolerSizing.Size(a.width(), new ProcessUnit.Bank(a.bank().parallel(), whole), a.banks());
                default -> null;
            };
            case HeaterSizing.Size h -> switch (field) {
                case "count" -> new HeaterSizing.Size(h.type(), whole, h.diameter());
                case "diameter" -> value == h.diameter() ? h : new HeaterSizing.Size(h.type(), h.count(), value);
                default -> null;
            };
            case CompressorSizing.Size k -> switch (field) {
                case "size" -> new CompressorSizing.Size(k.type(), value, k.length());
                case "length" -> new CompressorSizing.Size(k.type(), k.size(), whole);
                default -> null;
            };
            case DrumSizing.Size d -> switch (field) {
                case "diameter" -> new DrumSizing.Size(d.type(), value, d.length(), d.boot(), d.demister());
                case "length" -> new DrumSizing.Size(d.type(), d.diameter(), whole, d.boot(), d.demister());
                default -> null;
            };
            case TankSizing.Size t -> switch (field) {
                case "count" -> new TankSizing.Size(t.type(), whole, t.diameter(), t.shell());
                case "diameter" -> new TankSizing.Size(t.type(), t.count(), value, t.shell());
                case "shell" -> new TankSizing.Size(t.type(), t.count(), t.diameter(), whole);
                default -> null;
            };
            case ValveSizing.Size v -> null;
            case com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size t -> null;
            case ColumnSizing.Size c -> null;
            case com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size t -> null;
        };
    }

    /**
     * Keeps {@code size} on item {@code id}, Fixed, in one step. A member's count is its column door's (S3b): a condenser's, a
     * reboiler's or a pumparound cooler's count writes the door in the same step.
     */
    private static void keep(SheetContext x, String id, UnitSize size, @Nullable String step) {
        var facts = facts(x);
        var next = facts.with(id, facts.unit(id).with(SizingFacts.Mode.FIXED).with(size));
        String block = block(id);
        var column = block == null ? null : x.editor().unit(block);
        var json = column == null ? null : door(column, id.substring(block.length() + 1), size);
        if (json == null) x.editor().sizing(next, step);
        else x.editor().sizing(next, block, new Params(json), step);
    }

    /** The column's settings with member {@code member}'s count at {@code count}, or null for a member that has none on the door. */
    private static @Nullable JsonObject door(Flowsheet.Unit column, String member, UnitSize size) {
        var json = column.params().json().deepCopy();
        if(size instanceof ExchangerSizing.Size e&&!e.kettle())ColumnDoor.exchanger(json,member,e.type());
        int units = Math.clamp(size.count(), 1, ColumnComponents.MAX_UNITS);
        switch (member) {
            case "condenser" -> json.addProperty(ColumnDoor.CONDENSER_UNITS, units);
            case "reboiler" -> json.addProperty(ColumnDoor.KETTLE_UNITS, units);
            case SheetSizing.TRIM -> json.addProperty(ColumnDoor.TRIM_UNITS,units);
            default -> {
                var pa = SheetSizing.PumparoundMember.of(member);
                if (pa == null || !pa.part().equals(SheetSizing.PumparoundMember.COOLER) || !(json.get("pumparounds") instanceof JsonArray rows)) return null;
                var door = ColumnDoor.of(column.params());
                for (int i = 0; i < door.pumparounds().size(); i++)
                    if (door.pumparounds().get(i).id().equals(pa.pumparound()) && rows.get(i) instanceof JsonObject row) {
                        row.addProperty(ColumnDoor.UNITS, units);
                        return json;
                    }
                return null;
            }
        }
        return json;
    }

    /** A key pressed; false for one this page does not take. */
    public static boolean press(SheetContext x, State state, String key) {
        if (!key.startsWith(KEY)) return false;
        key = key.substring(KEY.length());
        if (key.startsWith("view/")) {
            state.view = View.values()[Integer.parseInt(key.substring(5))];
            state.offset = 0;
            return true;
        }
        if (key.equals("path-") || key.equals("path+")) {
            state.path += key.endsWith("+") ? 1 : -1;
            return true;
        }
        var sized = sized(x);
        if (sized == null) return true;
        var facts = facts(x);
        try {
            if (key.startsWith("line/") || key.equals("service")) lineKey(x, state, sized, facts, key);
            else unitKey(x, state, sized, facts, key);
        } catch (IllegalArgumentException refused) {
            // A step past what the record takes changes nothing.
        }
        return true;
    }

    private static void lineKey(SheetContext x, State state, SheetSizing.Sized sized, SizingFacts facts, String key) {
        String id = line(state, sized);
        if (id == null) return;
        var held = facts.line(id);
        switch (key) {
            case "line/auto" -> x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.AUTO)), null);
            case "line/fixed" -> {
                var kept = held.size() == null ? lineSize(x, id, sized) : held.size();
                x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.FIXED).with(kept)), null);
            }
            case "service" -> {
                // Round the services, then back to what the stream says.
                var all = Service.values();
                var now = held.service();
                var next = now == null ? all[0] : now.ordinal() + 1 < all.length ? all[now.ordinal() + 1] : null;
                x.editor().sizing(facts.with(id, held.serving(next)), null);
            }
            case "line/runs-", "line/runs+" -> {
                var size = lineSize(x, id, sized);
                if (size == null) return;
                int runs = size.runs() + (key.endsWith("+") ? 1 : -1);
                if (runs >= 1) x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.FIXED).with(new LineSizing.Size(size.bore(), runs))), null);
            }
            default -> {
            }
        }
    }

    private static void unitKey(SheetContext x, State state, SheetSizing.Sized sized, SizingFacts facts, String key) {
        String id = unit(state, sized);
        if (id == null) return;
        var held = facts.unit(id);
        var size = size(x, id, sized);
        if (key.equals("auto")) x.editor().sizing(facts.with(id, held.with(SizingFacts.Mode.AUTO)), null);
        else if (key.equals("fixed")) {
            // A size that is no fact (a column's door diameter, a valve's line bore) stays the sheet's; every other Fixed item keeps the size it shows.
            boolean own = size == null || size.fact();
            var next=held.with(SizingFacts.Mode.FIXED).with(own?size:held.size());
            var inferred=SizingFacts.UnitFacts.typeOf(size);
            if(Tiles.builtAs(tile(x,id,size),inferred))next=next.typed(inferred);
            x.editor().sizing(facts.with(id,next), null);
        } else if(key.startsWith("exchanger/")&&held.mode()==SizingFacts.Mode.FIXED&&size instanceof ExchangerSizing.Size e&&!e.kettle()) {
            keep(x,id,e.withType(com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(key.substring(10))),null);
        } else if (key.startsWith("type/")) {
            if(held.mode()!=SizingFacts.Mode.FIXED)return;
            var type = UnitType.valueOf(key.substring(5));
            if(type!=SizingFacts.UnitFacts.typeOf(size))x.editor().sizing(facts.with(id,held.typed(type).with(initial(type))),null);
        } else if (key.equals("size/boot") && size instanceof DrumSizing.Size d) keep(x, id, new DrumSizing.Size(d.type(), d.diameter(), d.length(), !d.boot(), d.demister()), null);
        else if (key.equals("size/demister") && size instanceof DrumSizing.Size d) keep(x, id, d.withDemister(!d.demister()), null);
        else if (key.startsWith("size/") && (key.endsWith("-") || key.endsWith("+")) && size != null) {
            if (held.mode() != SizingFacts.Mode.FIXED) return;
            String field = key.substring(5, key.length() - 1);
            int by = key.endsWith("+") ? 1 : -1;
            var column = x.editor().unit(id);
            if (size instanceof ColumnSizing.Size c && column != null) size = new ColumnSizing.Size(ColumnDoor.of(column.params()).diameter(), c.layout());
            var next = stepped(size, field, by, steam(x, id, size));
            if (next instanceof ColumnSizing.Size c) typed(x, state, "size/diameter", c.diameter(), "step sizing diameter");
            else if (next != null) keep(x, id, next, null);
        }
    }

    /** A different equipment family's constructor starting point. Sub-types of one exchanger keep their dimensions. */
    private static UnitSize initial(UnitType type) {
        if(type==UnitType.STANDING_DRUM||type==UnitType.LYING_DRUM)return new DrumSizing.Size(type,2,type==UnitType.STANDING_DRUM?4:6,false);
        var design=UnitDesign.of(type.kind());double d=design.minSize();int length=design.defaultLength(d);
        return switch(type) {
            case VERTICAL_HEATER,CABIN_HEATER -> new HeaterSizing.Size(type,1,d);
            case FLOATING_ROOF,SPHERE -> new TankSizing.Size(type,1,d,length);
            case PISTON,TURBO -> new CompressorSizing.Size(type,d,length);
            case AIR_COOLER -> new AirCoolerSizing.Size(d,ProcessUnit.Bank.ONE,1);
            case CENTRIFUGAL_PUMP -> new PumpSizing.Size(d);
            case PLUNGER -> new PumpSizing.Plunger(1);
            case WATER_COOLER -> new ExchangerSizing.Size(false,1,d,length);
            default -> throw new IllegalArgumentException("No starting size for "+type);
        };
    }

    /** What the status line says on the tab. */
    public static SheetState.Status status(SheetContext x) {
        String broken = x.host().broken();
        if (broken != null) return new SheetState.Status(x.text("sizing.broken", broken), Palette.WARN);
        var sized = sized(x);
        if (sized == null) return new SheetState.Status(x.text(x.host().rating() ? "sizing.rating" : "sizing.none"), Palette.MUTED);
        var last = x.host().last();
        if (last == null || last.run().status() != FlowsheetRun.Status.STEADY) return new SheetState.Status(x.text("sizing.unsteady"), Palette.WARN);
        int units = sized.units().size(), lines = 0;
        var tally = new Lamps();
        for (var entry : sized.units().entrySet()) tally.add(x, entry.getKey(), entry.getValue().rating());
        for (var entry : sized.lines().entrySet())
            if (entry.getValue().line().flows()) {
                lines++;
                tally.add(x, entry.getKey(), entry.getValue().rating());
            }
        for (var path : sized.paths()) tally.add(x, path.start(), path.rating());
        int red = tally.red, yellow = tally.yellow;
        String first = tally.first;
        if (first == null && yellow > 0) for (var entry : sized.units().entrySet())
            if (entry.getValue().rating().lamp() == Lamp.YELLOW) {
                first = missed(x, entry.getKey(), entry.getValue().rating());
                break;
            }
        if (first == null && yellow > 0) for (var path : sized.paths())
            if (path.rating().lamp() == Lamp.YELLOW) {
                first = missed(x, path.start(), path.rating());
                break;
            }
        String lamps = red + yellow == 0 ? x.text("sizing.all_met") : first == null ? x.text("sizing.missed", red, yellow) : x.text("sizing.missed_first", red, yellow, first);
        String design = SheetUnits.number(0, facts(x).basis().designFlow() * 100);
        String text = x.text(x.editor().sheet().sizing().any() ? "sizing.status" : "sizing.status_proposed", design, units, lines, lamps);
        if (x.state().edited()) text = x.text("status.edited") + " " + text;
        return new SheetState.Status(text, red > 0 || yellow > 0 ? Palette.WARN : x.state().edited() ? Palette.MUTED : Palette.ACCENT);
    }

    /** The red and yellow lamps of the units, lines and paths, and the first red item's miss. */
    private static final class Lamps {
        int red, yellow;
        @Nullable String first;

        void add(SheetContext x, String id, Rating rating) {
            var lamp = rating.lamp();
            if (lamp == Lamp.YELLOW) yellow++;
            if (lamp != Lamp.RED) return;
            red++;
            if (first == null) first = missed(x, id, rating);
        }
    }

    /** An item's first miss: its tag, the limit, its value and the bound. */
    private static String missed(SheetContext x, String id, Rating rating) {
        var closest = rating.closest();
        if (closest == null) return name(x, id);
        return x.text("sizing.miss", name(x, id), Door.lower(limitName(x, closest.limit())), value(x, closest), limit(x, closest));
    }

    // ---- The keys ----

    /** The tab's keys ({@link SimulatorFrame#keys}): Close, Size all (the confirming key) or Stop while it runs, Send to block ({@link #unsent}), Undo and Redo. */
    public static List<SimulatorPage.Slot> keys(SheetContext x, SimulatorFrame frame, SimulatorHost host, SheetEditor editor) {
        String why = host.reader() ? x.text("sizing.size_all_reader") : x.state().steady() ? null : x.text("sizing.size_all_hint");
        var second = host.running() != null ? new Column.Button("stop", x.text("frame.stop"), true, null) : new Column.Button("size_all", x.text("sizing.size_all"), host.canRun() && sizes(x), why);
        boolean narrow = frame.size() != SimulatorFrame.Size.WIDE;
        String unsent = unsent(x);
        String send = unsent != null ? unsent : x.text("sizing.send_hint", designs(x).size());
        return SimulatorPage.keys(x, frame.keys(frame.third(SimulatorFrame.Tab.SIZING)), editor, second, new Column.Button("send", x.text(narrow ? "sizing.send_short" : "sizing.send"), unsent == null, send));
    }
}
