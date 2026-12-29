package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A fluid device's door column, the Overview's left pane (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md order 1,
 * GUI_TOOLKIT_PLAN.md section 14): function groups of the GUI kit in place of the old rail. First come the groups that
 * hold widgets, whose places do not move with what the plant reads: the side selector, Control (Off and On), the set
 * points (Set point, a valve's with its target first, Limit, a pipe's Size), a filter's Solids, the Phases with their basis key. Then
 * the groups whose texts change: a tank's Level, a Valve's opening, the Readings (LED meters). The status is the door's
 * message display's alone.
 *
 * <p>Widget keys: {@code power:off} and {@code power:on} (the switch), {@code recover}, {@code phase_basis}, the side
 * selector's {@code side:0} and {@code side:1}, and the fields' draft keys. Choice actions: {@code valve:mass} and
 * {@code valve:volume}. No Minecraft classes.
 */
public final class DeviceColumn {
    private DeviceColumn() {
    }

    /** Structural IDs from the host metadata; available even before its first process reading. */
    public static List<Column.Row> instrumentIds(List<String> ids,HeatControlColumn.Texts t){
        if(ids.isEmpty())return List.of();
        return List.of(new Column.Group(t.get("instrument_ids"),null,ids.stream().<Column.Row>map(id->new Column.Paragraph(id,Palette.TEXT)).toList()));
    }

    /** How a valve is set: none, not configured yet, to a pressure, or to a mass or a volume flow. */
    public enum Valve {
        NONE, UNCONFIGURED, PRESSURE, MASS_FLOW, VOLUME_FLOW
    }

    /** A reading with its label key, formatted value, unit, hover and carry-over issue state. */
    public record Meter(String key, String value, String unit, @Nullable String hint, boolean issue) {
        public Meter(String key, String value, String unit, @Nullable String hint) {
            this(key, value, unit, hint, false);
        }
    }

    /**
     * The phases' split: its basis (volume, mole or mass), the four phases' amounts, whether custom solids are left out, its
     * hover, and the phase that holds one dense fluid
     * ({@link DenseLabel#row}: 0, 1 or 2; -1 for none), which reads "Dense fluid", and that share's colour (ARGB; 0 for its
     * phase's own, {@link #PHASE_COLOURS}): the vapour's blended to the liquid's by the fluid's liquid-like weight (P2 of batch
     * 2026-11-16-supercritical-followups, item 12), one colour on both sides of the slot rule's reduced density 1.
     */
    public record Phases(String basis, double[] amounts, boolean customSolidsExcluded, String hint, int dense, int denseColour) {
        public Phases(String basis, double[] amounts, boolean customSolidsExcluded, String hint) {
            this(basis, amounts, customSolidsExcluded, hint, -1, 0);
        }
    }

    /** The phase's key suffix, or "dense" where it holds one dense fluid ({@link DenseLabel#row}). */
    public static String phaseKey(int phase, int dense) {
        return phase == dense ? "dense" : Integer.toString(phase);
    }

    /** The longest phase name that fits on the button. The hover uses the full phase name. */
    public static String phaseTab(String key, int width, Measure measure, HeatControlColumn.Texts t) {
        String full = t.get("phase." + key);
        if (measure.width(full) <= width - 6) return full;
        String shortened = t.get("phase_short." + key);
        return measure.width(shortened) <= width - 6 ? shortened : t.get("phase_tab." + key);
    }

    /**
     * A pipe's check valve (batch 2026-12-25-amine-absorption): its unit boundary mark, Off and On, with a line that says what it does; and for a valve that parts its
     * line two more, what it holds, as shown, in kilograms, and in words whether it passes and, while its flow has not come to rest, that it has not settled. One whose
     * mark was taken off and that still passes on what it holds says so. {@code asked}: the state a queued switch asks for, or null.
     */
    public static Column.Group checkValve(PhysicalFluidTopology.UnitBoundary boundary, @Nullable Boolean asked, boolean canEdit, String held, boolean passes, boolean settled, HeatControlColumn.Texts t) {
        boolean on = asked != null ? asked : boundary == PhysicalFluidTopology.UnitBoundary.MARKED;
        var rows = new java.util.ArrayList<Column.Row>();
        rows.add(new Column.Selector(t.get("unit_boundary"),
                new Column.Button(BOUNDARY_OFF, t.get("heat_switch.off"), canEdit && on, t.get("unit_boundary.off.hint"), !on),
                new Column.Button(BOUNDARY_ON, t.get("heat_switch.on"), canEdit && !on, t.get("unit_boundary.on.hint"), on)));
        rows.add(new Column.Paragraph(t.get("unit_boundary.about"), Palette.TEXT));
        if (boundary == PhysicalFluidTopology.UnitBoundary.JOINING) rows.add(new Column.Paragraph(t.get("unit_boundary.joining"), Palette.TEXT));
        if (boundary != PhysicalFluidTopology.UnitBoundary.NONE) {
            String state = passes ? settled ? "passes" : "unsettled" : "shut";
            rows.add(new Column.Reading("check:held", t.get("check_valve_holds"), held, "kg", t.get("check_valve_holds.hint")));
            rows.add(new Column.Words(t.get("check_valve_flow"), t.get("check_valve_flow." + state), t.get("check_valve_flow." + state + ".hint")));
        }
        return new Column.Group(t.get("device_group.check_valve"), t.get("device_group.check_valve.hint"), rows);
    }

    /** The keys of a check valve's unit boundary switch, sent at once. */
    public static final String BOUNDARY_OFF = "unit_boundary.off", BOUNDARY_ON = "unit_boundary.on";

    /** A sensor a control valve's Sensor group lists: its label ("FT-0012 / FLOW"), its hover (where it is), whether it is selected, its action key. */
    public record SensorChoice(String label, @Nullable String hint, boolean selected, String key) {
    }

    /** The Sensor group's action keys: {@code sensor:none} clears the selection, {@code sensor:<instance>} selects that sensor. */
    public static final String SENSOR_KEY = "sensor:", SENSOR_NONE = "sensor:none";

    /**
     * A control valve's Sensor group (batch 2026-11-16-review-plant-sizing, owner's pick A of VALVE_SENSOR_REVIEW.md: "The
     * control valve needs to select sensor first in order to function"): None, then each sensor physically linked to the
     * valve, a mark on the selected one; "No sensor linked" where none is. An editor's choices act, a reader's do not. The
     * screen leads the valve's column with it, before its set points. With {@code controllerSensor}, the input of the
     * valve's hosted controller leads the group, and no direct sensor is missing.
     */
    public static List<Column.Row> sensors(List<SensorChoice> choices, @Nullable String controllerSensor,
                                           boolean canEdit, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        if (controllerSensor != null) rows.add(new Column.Paragraph(t.get("sensor_controller", controllerSensor), Palette.TEXT, null));
        if (choices.isEmpty()) {
            if (controllerSensor == null) rows.add(new Column.Paragraph(t.get("sensor_unlinked"), Palette.WARN, t.get("sensor_unlinked.hint")));
        } else {
            boolean none = choices.stream().noneMatch(SensorChoice::selected);
            rows.add(new Column.Choice(t.get("sensor_none"), t.get("sensor_none.hint"), none, canEdit ? SENSOR_NONE : null));
            for (var c : choices) rows.add(new Column.Choice(c.label(), c.hint(), c.selected(), canEdit ? c.key() : null));
        }
        return List.of(new Column.Group(t.get("device_group.sensor"), t.get("device_group.sensor.hint"), rows));
    }

    /** A valve's opening (0 to 1) and its controller's words. */
    public record Opening(double share, String controller) {
    }

    /**
     * A tank's level: the share of its capacity filled (NaN while unknown), its contents and capacity as shown, in litres, and
     * whether it holds one dense fluid ({@link DenseLabel#dense}), which fills it with no interface: its line says so in place
     * of "% full" (S5 of batch 2026-11-15-supercritical-fluids).
     */
    public record Level(double share, String contents, String capacity, boolean dense) {
        public Level(double share, String contents, String capacity) {
            this(share, contents, capacity, false);
        }
    }

    /**
     * What the column reads: the device's kind; whether this client may edit; whether it has a switch (a generator, a
     * built mover) and where it stands; the player's pressure and temperature symbols and flow time (/s, /min, /h); how a
     * valve is set and how open it stands; whether a filter holds solids to recover; a tank's level; a junction's line;
     * the rows that lead (a heat side's side selector); the phases; the readings; what a vessel's outlets carry beside
     * their own phase (batch 2026-11-17-three-phase-separator; empty for a device the separation law does not act on).
     */
    public record Input(Kind kind, boolean canEdit, boolean switchable, boolean powerOn, String pressureUnit, String temperatureUnit, String flowTime,
                        Valve valve, @Nullable Opening opening, boolean recoverable, @Nullable Level level, @Nullable String junction,
                        List<Column.Row> lead, @Nullable Phases phases, List<Meter> readings, @Nullable Drive drive, @Nullable Power power, @Nullable Suction suction,@Nullable String fixedDuty,@Nullable Wall wall,@Nullable Trim trim,List<Meter> carried,List<Phase> separation) {
        /** A vessel without a level of separation: no Separation group (batch 2026-11-17-dynamic-settling). */
        public Input(Kind kind,boolean canEdit,boolean switchable,boolean powerOn,String pressureUnit,String temperatureUnit,String flowTime,Valve valve,@Nullable Opening opening,boolean recoverable,@Nullable Level level,@Nullable String junction,List<Column.Row> lead,@Nullable Phases phases,List<Meter> readings,@Nullable Drive drive,@Nullable Power power,@Nullable Suction suction,@Nullable String fixedDuty,@Nullable Wall wall,@Nullable Trim trim,List<Meter> carried) {this(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,fixedDuty,wall,trim,carried,List.of());}
        /** The vessel's phase separation gauges, between Readings and Gas–liquid separation. */
        public Input withSeparation(List<Phase> value){return new Input(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,fixedDuty,wall,trim,carried,value);}
        /** A device without carry-over readings. */
        public Input(Kind kind,boolean canEdit,boolean switchable,boolean powerOn,String pressureUnit,String temperatureUnit,String flowTime,Valve valve,@Nullable Opening opening,boolean recoverable,@Nullable Level level,@Nullable String junction,List<Column.Row> lead,@Nullable Phases phases,List<Meter> readings,@Nullable Drive drive,@Nullable Power power,@Nullable Suction suction,@Nullable String fixedDuty,@Nullable Wall wall,@Nullable Trim trim) {this(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,fixedDuty,wall,trim,List.of());}
        /** The vessel's outlet carry-over readings, shown under Gas–liquid separation. */
        public Input withCarried(List<Meter> value){return new Input(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,fixedDuty,wall,trim,value,separation);}
        public Input(Kind kind,boolean canEdit,boolean switchable,boolean powerOn,String pressureUnit,String temperatureUnit,String flowTime,Valve valve,@Nullable Opening opening,boolean recoverable,@Nullable Level level,@Nullable String junction,List<Column.Row> lead,@Nullable Phases phases,List<Meter> readings,@Nullable Drive drive,@Nullable Power power,@Nullable Suction suction) {this(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,null,null,null);}
        public Input withFixedDuty(String text){return new Input(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,text,wall,trim,carried,separation);}
        /** This input with a constructed device's wall and a control valve's trim (batch 2026-11-16-fouling-corrosion, WP4). */
        public Input withIntegrity(@Nullable Wall w,@Nullable Trim v){return new Input(kind,canEdit,switchable,powerOn,pressureUnit,temperatureUnit,flowTime,valve,opening,recoverable,level,junction,lead,phases,readings,drive,power,suction,fixedDuty,w,v,carried,separation);}
        public Input {
            lead = List.copyOf(lead);
            readings = List.copyOf(readings);
            carried = List.copyOf(carried);
            separation = List.copyOf(separation);
        }

        /** A device that is no pump: no Suction and Health groups. */
        public Input(Kind kind, boolean canEdit, boolean switchable, boolean powerOn, String pressureUnit, String temperatureUnit, String flowTime,
                     Valve valve, @Nullable Opening opening, boolean recoverable, @Nullable Level level, @Nullable String junction,
                     List<Column.Row> lead, @Nullable Phases phases, List<Meter> readings, @Nullable Drive drive, @Nullable Power power) {
            this(kind, canEdit, switchable, powerOn, pressureUnit, temperatureUnit, flowTime, valve, opening, recoverable, level, junction, lead, phases, readings, drive, power, null);
        }

        /** This input with a pump's readings. */
        public Input withSuction(@Nullable Suction value) {
            return new Input(kind, canEdit, switchable, powerOn, pressureUnit, temperatureUnit, flowTime, valve, opening, recoverable, level, junction, lead, phases, readings, drive, power, value,fixedDuty,wall,trim,carried,separation);
        }

        /** A device with no driver and no fans. */
        public Input(Kind kind, boolean canEdit, boolean switchable, boolean powerOn, String pressureUnit, String temperatureUnit, String flowTime,
                     Valve valve, @Nullable Opening opening, boolean recoverable, @Nullable Level level, @Nullable String junction,
                     List<Column.Row> lead, @Nullable Phases phases, List<Meter> readings) {
            this(kind, canEdit, switchable, powerOn, pressureUnit, temperatureUnit, flowTime, valve, opening, recoverable, level, junction, lead, phases, readings, null, null);
        }
    }

    /**
     * A casing's or a turbine's driver (batch 2026-11-03-rotating-machinery, W7, owner decision D31, option A): the driver
     * in one line ({@code MOTOR 30 kW 2-pole}), its state ({@code RUNNING · 2950 rpm}, null with no driver), and whether
     * Open driver opens its page (false: {@code NO DRIVER}), and whether it runs at a fixed speed (the set flow's hover then
     * says the flow follows the line).
     */
    public record Drive(String line, @Nullable String state, boolean open, boolean fixed) {
    }

    /** A fan unit's electrical draw in kW and FE per tick. */
    public record Power(String draw, String perTick) {
    }

    /**
     * A pump's readings (batch 2026-11-03-rotating-machinery W10d, owner decision D37), as shown: NPSH available and NPSH
     * required (m; an in-line pump's NPSH3 at its D21 duty speed), the suction's gas (% by volume; with {@code head}, on one
     * dense fluid, the head share the pump keeps, %), the health left (%) and
     * its life, minutes of play until it fails at its present wear (— while it does not wear; batch 2026-11-11-minecraft-time-delta).
     * The status words (FAILED, CAVITATION, GAS) stay on the message display. {@code headShare} (%, null for none) is the share
     * of its head a centrifugal pump keeps on a two-phase supply, shown beside the gas (P2 of batch
     * 2026-11-16-supercritical-followups, item 10).
     */
    public record Suction(String available, String required, String gas, String health, String life, boolean head, @Nullable String headShare) {
        public Suction(String available, String required, String gas, String health) {
            this(available, required, gas, health, "—");
        }

        public Suction(String available, String required, String gas, String health, String life) {
            this(available, required, gas, health, life, false);
        }

        public Suction(String available, String required, String gas, String health, String life, boolean head) {
            this(available, required, gas, health, life, head, null);
        }
    }

    /**
     * The Suction group (NPSH available, NPSH required, gas) and the Health group (what is left), LED meters with their hovers.
     * On one dense fluid ({@code head}: S5 of batch 2026-11-15-supercritical-fluids) the gas meter reads the head share the
     * pump keeps on that density: the fluid holds no gas.
     */
    public static List<Column.Row> suction(Suction s, HeatControlColumn.Texts t) {
        var meters = new ArrayList<Column.Row>(List.of(
                new Column.Reading("npsh:available", t.get("npsh_available"), s.available(), "m", t.get("npsh_available.hint")),
                new Column.Reading("npsh:required", t.get("npsh_required"), s.required(), "m", t.get("npsh_required.hint")),
                new Column.Reading("npsh:gas", t.get(s.head() ? "head_share" : "gas_share"), s.gas(), "%", t.get(s.head() ? "head_share.hint" : "gas_share.hint"))));
        // A two-phase supply (item 10): the head share beside the gas, on the same law the dense supply's meter reads.
        if (s.headShare() != null) meters.add(new Column.Reading("npsh:head", t.get("head_share"), s.headShare(), "%", t.get("head_share.gas_hint")));
        return List.of(
                new Column.Group(t.get("device_group.suction"), t.get("device_group.suction.hint"), meters),
                new Column.Group(t.get("device_group.health"), t.get("device_group.health.hint"), List.of(
                        new Column.Reading("health", t.get("health_left"), s.health(), "%", t.get("health_left.hint")),
                        new Column.Reading("life", t.get("life_left"), s.life(), "min", t.get("life_left.hint")))));
    }

    /**
     * A constructed device's wall (batch 2026-11-16-fouling-corrosion, WP4), as shown: the wall left (% of its corrosion
     * allowance), the rate (mm per corrosion year), its life (minutes of play; — while it does not thin), the governing
     * mechanism's and the material's names. Its words (THIN WALL, WEEPING, LEAKING, WRECKED) stay on the message display.
     */
    public record Wall(String left, String rate, String life, String mechanism, String material) {
    }

    /** A control valve's trim (WP4), as shown: its health (%), its life (minutes of play; — while it does not wear) and the
     * name of what wears it most (— while it does not wear). */
    public record Trim(String health, String life, String wear) {
        public Trim(String health, String life) {
            this(health, life, "—");
        }
    }

    /** The Integrity group: the wall left, its rate and life, LED meters, then the governing mechanism and the material. */
    public static Column.Group integrity(Wall w, HeatControlColumn.Texts t) {
        return integrity(w, t.get("device_group.integrity"), "wall:", t);
    }

    public static Column.Group integrity(Wall w, String title, String prefix, HeatControlColumn.Texts t) {
        return new Column.Group(title, t.get("device_group.integrity.hint"), List.of(
                new Column.Reading(prefix + "left", t.get("wall_left"), w.left(), "%", t.get("wall_left.hint")),
                new Column.Reading(prefix + "rate", t.get("wall_rate"), w.rate(), "mm/y", t.get("wall_rate.hint")),
                new Column.Reading(prefix + "life", t.get("wall_life"), w.life(), "min", t.get("wall_life.hint")),
                new Column.Words(t.get("wall_mechanism"), w.mechanism(), t.get("wall_mechanism.hint")),
                new Column.Words(t.get("wall_material"), w.material(), t.get("wall_material.hint"))));
    }

    /** The Trim group: the trim's health and its life, LED meters, then what wears it most. */
    public static Column.Group trim(Trim v, HeatControlColumn.Texts t) {
        return new Column.Group(t.get("device_group.trim"), t.get("device_group.trim.hint"), List.of(
                new Column.Reading("trim:health", t.get("trim_health"), v.health(), "%", t.get("trim_health.hint")),
                new Column.Reading("trim:life", t.get("trim_life"), v.life(), "min", t.get("trim_life.hint")),
                new Column.Words(t.get("trim_wear"), v.wear(), t.get("trim_wear.hint"))));
    }

    /** The Drive group: the driver's line and state, then Open driver, a push button (it opens a page; A100). */
    public static Column.Group drive(Drive d, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Line(d.line(), d.open() ? Palette.TEXT : Palette.WARN));
        if (d.state() != null) rows.add(new Column.Line(d.state(), Palette.TEXT));
        if (d.open()) rows.add(new Column.Buttons(List.of(new Column.Button("open_driver", t.get("open_driver"), true, t.get("open_driver.hint")))));
        return new Column.Group(t.get("device_group.drive"), t.get("device_group.drive.hint"), rows);
    }

    /** The electrical draw in kW and FE per tick. */
    public static Column.Group power(Power p, HeatControlColumn.Texts t) {
        return new Column.Group(t.get("device_group.power"), null, List.of(
                new Column.Reading("power:draw", t.get("power_draw"), p.draw(), "kW", null),
                new Column.Reading("power:fe", t.get("power_fe"), p.perTick(), "FE/t", t.get("power_fe.hint"))));
    }

    /** The phases' colours, as the old rail drew them: organic, aqueous, vapour, solids. */
    public static final int[] PHASE_COLOURS = {0xFFD6A65A, 0xFF549BD2, 0xFFB3C0CA, 0xFFA28565};

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<>(in.lead());
        if (in.switchable()) rows.add(runControl(in, t));
        if (in.canEdit()) rows.addAll(settings(in, t));
        if (in.canEdit() && in.kind() == Kind.FILTER)
            rows.add(new Column.Group(t.get("device_group.solids"), null, List.of(new Column.Buttons(List.of(new Column.Button("recover", t.get("recover"), in.recoverable(), t.get("recover.hint")))))));
        // The casing's driver (W7): Open driver is a widget, so the group stands before the plant's texts.
        if (in.drive() != null) rows.add(drive(in.drive(), t));
        // A pump's Suction and Health (W10d): after its set points and drive, as the owner saw them (D37); meters only, a
        // fixed height whatever they read, so the Phases' basis key keeps its slot.
        if (in.suction() != null) rows.addAll(suction(in.suction(), t));
        if (in.phases() != null) rows.add(phases(in.phases(), t));
        // From here the texts follow the plant: these groups hold no widget.
        if (in.level() != null) {
            var level = in.level();
            boolean known = Double.isFinite(level.share());
            double share = known ? Math.clamp(level.share(), 0, 1) : 0;
            rows.add(new Column.Group(t.get("device_group.level"), t.get("volume_capacity.hint"), List.of(new Column.Bar(share),
                    new Column.Line(level.dense() ? t.get("level_line_dense", level.contents(), level.capacity()) : t.get("level_line", known ? Format.number(100 * share) : "—", level.contents(), level.capacity()), Palette.TEXT))));
        }
        if (in.opening() != null) {
            var valve = new ArrayList<Column.Row>();
            valve.add(new Column.Bar(Math.clamp(in.opening().share(), 0, 1)));
            valve.add(new Column.Line(t.get("valve_open", Format.number(100 * in.opening().share())), Palette.TEXT));
            if (!in.opening().controller().isBlank()) valve.add(new Column.Paragraph(in.opening().controller(), Palette.MUTED));
            rows.add(new Column.Group(t.get("device_group.valve"), null, valve));
        }
        var readings = new ArrayList<Column.Row>();
        if (in.junction() != null) readings.add(new Column.Line(in.junction(), Palette.ACCENT));
        for (int i = 0; i < in.readings().size(); i++) {
            var m = in.readings().get(i);
            readings.add(new Column.Reading("meter:" + i, t.get(m.key()), m.value(), m.unit(), m.hint()));
        }
        if (!readings.isEmpty()) rows.add(new Column.Group(t.get("device_group.readings"), null, readings));
        if (!in.separation().isEmpty()) rows.add(separation(in.separation(), t));
        rows.addAll(carryOver(in.carried(), t));
        if (in.power() != null) rows.add(power(in.power(), t));
        // The wall (WP4) closes the column on every page (owner, 2026-12-01: "put corrosion section to the bottom"); nothing
        // follows it, so its wrapped names move no widget. A valve's trim closes it instead ({@link #closing}).
        if (in.wall() != null) rows.add(integrity(in.wall(), t));
        return rows;
    }

    /**
     * The condition groups that close a device's column, after its page's own groups and its fitted accessories: a control
     * valve's Trim (batch 2026-11-28-engine-equipment-tweaks), as a vessel Overview's Corrosion closes its pane. Meters and
     * words only, so nothing it reads moves a widget. Empty for a device with none.
     */
    /**
     * {@code rows} placed in an Overview's {@code pane} ahead of its closing wall groups (Integrity, Trim), which stay last
     * (batch 2026-11-28-old-gui-removal: a heat side's controls, a tank's valves).
     */
    public static List<Column.Row> beforeWall(List<Column.Row> pane, List<? extends Column.Row> rows, HeatControlColumn.Texts t) {
        var out = new java.util.ArrayList<>(pane);
        int at = out.size();
        while (at > 0 && out.get(at - 1) instanceof Column.Group g
                && (g.title().equals(t.get("device_group.integrity")) || g.title().equals(t.get("device_group.trim")))) at--;
        out.addAll(at, rows);
        return out;
    }

    public static List<Column.Row> closing(Input in, HeatControlColumn.Texts t) {
        return in.trim() == null ? List.of() : List.of(trim(in.trim(), t));
    }

    static Column.Group runControl(Input in, HeatControlColumn.Texts t) {
        String title = t.get("heat_group.control");
        var switchRow = new Column.Selector(title,
                position("power:off", t.get("heat_switch.off"), t.get("device_switch.off.hint"), !in.powerOn(), in.canEdit()),
                position("power:on", t.get("heat_switch.on"), t.get("device_switch.on.hint"), in.powerOn(), in.canEdit()));
        return new Column.Group(title, null, List.of(switchRow));
    }

    /**
     * A phase's level of separation in a vessel (batch 2026-11-17-dynamic-settling, law L7): the share of its volume that
     * stands in its own clear layer, 0 to 1, as shown, with its hover.
     *
     * @param key {@code separation_gas}, {@code separation_oil} or {@code separation_water}
     */
    public record Phase(String key, double share, String value, @Nullable String hint) {
        public Phase {
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("A level of separation outside 0 to 1");
        }
    }

    /**
     * A vessel's Separation group (batch 2026-11-17-dynamic-settling, decision D6 C: "bars and section"): a gauge a phase
     * it holds, filled to its level of separation in the phase's colour ({@link #PHASE_COLOURS}), the value in percent.
     */
    static Column.Group separation(List<Phase> phases, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        for (var ph : phases) rows.add(new Column.Gauge("separation:" + ph.key(), t.get(ph.key()), ph.share(), phaseColour(ph.key()), ph.value(), "%", ph.hint()));
        return new Column.Group(t.get("device_group.separation"), t.get("separation.hint"), rows);
    }

    /** A Separation gauge's colour: the vapour's for the gas, the oil's, the aqueous liquid's. */
    public static int phaseColour(String key) {
        return switch (key) {
            case "separation_gas" -> PHASE_COLOURS[2];
            case "separation_oil" -> PHASE_COLOURS[0];
            case "separation_water" -> PHASE_COLOURS[1];
            default -> throw new IllegalArgumentException("No phase " + key);
        };
    }

    /**
     * A desalter's built-in valves as its page shows them (batch 2026-11-24-test-world-desalter, D3): each set point it
     * holds (the player's, else its default); what a data-network controller holds of each while its plan stands (control system
     * brief 17), the value in force as shown, null where no plan does.
     */
    public record DesalterControls(String pressureSet, String interfaceSet, String feedSet, String ratioSet,
                                   @Nullable String heldPressure, @Nullable String heldInterface, @Nullable String heldFeed, @Nullable String heldRatio) {
        /** Every field but a controller's hold. */
        public DesalterControls(String pressureSet, String interfaceSet, String feedSet, String ratioSet) {
            this(pressureSet, interfaceSet, feedSet, ratioSet, null, null, null, null);
        }
    }

    /**
     * A desalter's Controls group (D3): its pressure control's, its interface valve's, its crude valve's and its wash
     * valve's set points, set points only (owner, 2026-12-01: the controls and the readings "shouldn't be put together";
     * the interface it reads stands in the Readings). Entries for an editor, prefilled with the set point the valve holds
     * (its default until the player sets another); meters for a reader. The set points lead, so no widget moves while
     * the readings change.
     */
    public static List<Column.Row> desalterControls(DesalterControls c, boolean canEdit, String pressureUnit, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(canEdit ? field("desalter_pressure", t, "desalter_pressure", pressureUnit)
                : new Column.Reading("meter:desalter_pressure_set", t.get("device_field.desalter_pressure"), c.pressureSet(), pressureUnit, t.get("device_field.desalter_pressure.hint")));
        held(rows, c.heldPressure(), pressureUnit, t);
        rows.add(canEdit ? field("interface_height", t, "interface_height", "m")
                : new Column.Reading("meter:interface_set", t.get("device_field.interface_height"), c.interfaceSet(), "m", t.get("device_field.interface_height.hint")));
        held(rows, c.heldInterface(), "m", t);
        // D7: its crude valve's feed rate and its wash valve's ratio.
        rows.add(canEdit ? field("feed_rate", t, "feed_rate", "kg/s")
                : new Column.Reading("meter:feed_rate", t.get("device_field.feed_rate"), c.feedSet(), "kg/s", t.get("device_field.feed_rate.hint")));
        held(rows, c.heldFeed(), "kg/s", t);
        rows.add(canEdit ? field("wash_ratio", t, "wash_ratio", "%")
                : new Column.Reading("meter:wash_ratio", t.get("device_field.wash_ratio"), c.ratioSet(), "%", t.get("device_field.wash_ratio.hint")));
        held(rows, c.heldRatio(), "%", t);
        return List.of(new Column.Group(t.get("device_group.desalter_controls"), t.get("desalter_controls.hint"), rows));
    }

    /** A controller's line under a set point while its plan stands (brief 17), the value in force {@code shown} in {@code unit}. */
    private static void held(List<Column.Row> rows, @Nullable String shown, String unit, HeatControlColumn.Texts t) {
        if (shown != null) rows.add(ControllerHeld.row(shown + " " + unit, t));
    }

    /** One percentage reading per measured outlet, with a visible warning for each carry-over issue. */
    /**
     * The outlets' carry-over in a group for what it separates, only the readings the vessel has (owner, 2026-12-01: "only
     * put equipment relevant info"): Oil–water separation for the water in the oil and the oil in the water, Gas–liquid
     * separation for the liquid in the gas. A desalter, liquid-full, has the first alone; none for a vessel without them.
     */
    static List<Column.Group> carryOver(List<Meter> carried, HeatControlColumn.Texts t) {
        var groups = new ArrayList<Column.Group>(2);
        var liquids = carried.stream().filter(m -> !m.key().equals("carried_liquid")).toList();
        var gas = carried.stream().filter(m -> m.key().equals("carried_liquid")).toList();
        if (!liquids.isEmpty()) groups.add(carryOver(liquids, "device_group.oil_water", t));
        if (!gas.isEmpty()) groups.add(carryOver(gas, "device_group.carry_over", t));
        return groups;
    }

    private static Column.Group carryOver(List<Meter> meters, String plate, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        for (var meter : meters) {
            rows.add(new Column.Reading("carried:" + meter.key(), t.get(meter.key()), meter.value(), meter.unit(), meter.hint()));
            if (meter.issue()) rows.add(new Column.Paragraph(t.get(meter.key() + ".issue"), Palette.WARN, meter.hint()));
        }
        return new Column.Group(t.get(plate), t.get("carry_over.hint"), rows);
    }

    /** What the player sets on the device: its set points, a mover's limit, a valve's target, a pipe's bore. */
    /**
     * A drum's gas blanketing valve's page (batch 2026-11-11-gas-blanketing, owner: "a dedicated accessory page so you can
     * configure it"): one group under the valve's own plate (owner: "Blanketing valve and PSV should be in obvious different
     * groups"), its set pressure, an entry for an editor and a meter for a reader, then the drum's pressure.
     */
    public static List<Column.Row> blanketValve(boolean canEdit, String pressureUnit, String set, String pressure, HeatControlColumn.Texts t) {
        return List.of(group(t.get("accessory.blanket.group"), canEdit ? field("blanket", t, "blanket", pressureUnit)
                : new Column.Reading("meter:blanket_set", t.get("device_field.blanket"), set, pressureUnit, t.get("device_field.blanket.hint")),
                new Column.Reading("meter:blanket_pressure", t.get("blanket_pressure"), pressure, pressureUnit, t.get("blanket_pressure.hint"))));
    }

    /** A drum's accessory page: the blanketing valve's group and the safety valve's, either empty, apart by a gap. */
    public static List<Column.Row> accessories(List<Column.Row> blanket, List<Column.Row> relief) {
        var rows = new ArrayList<Column.Row>(blanket);
        if (!blanket.isEmpty() && !relief.isEmpty()) rows.add(new Column.Gap(ACCESSORY_GAP));
        rows.addAll(relief);
        return rows;
    }

    /** The gap between two valves' groups on a drum's accessory page, px. */
    public static final int ACCESSORY_GAP = 8;

    /**
     * A pressure safety valve's group (batch 2026-11-11-gas-blanketing, owner: "PSV set pressure is set in its GUI"), on a
     * drum's accessory page or a pipe's valve screen: its set pressure, an entry for an editor and a meter for a reader;
     * the host's pressure where no other group shows it ({@code pressure} null: none); what it relieves and where to.
     */
    public static List<Column.Row> reliefValve(boolean canEdit, String pressureUnit, String set, @Nullable String pressure, String flow, String flowUnit, boolean open, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(canEdit ? field("relief", t, "relief", pressureUnit)
                : new Column.Reading("meter:relief_set", t.get("device_field.relief"), set, pressureUnit, t.get("device_field.relief.hint")));
        if (pressure != null) rows.add(new Column.Reading("meter:relief_pressure", t.get("relief_pressure"), pressure, pressureUnit, t.get("relief_pressure.hint")));
        rows.add(new Column.Reading("meter:relief_flow", t.get("relief_flow"), flow, flowUnit, t.get("relief_flow.hint")));
        rows.add(new Column.Reading("meter:relief_discharge", t.get("relief_discharge"), t.get(open ? "relief_discharge.open" : "relief_discharge.piped"), "", t.get("relief_discharge.hint")));
        return List.of(new Column.Group(t.get("accessory.relief.group"), null, rows));
    }

    public record TowerControl(boolean canEdit, String setPoint, String temperatureUnit) {}

    /** A fan tower regulates the temperature leaving its fill. A natural-draft tower has no control. */
    public static List<Column.Row> towerControl(@Nullable TowerControl control, HeatControlColumn.Texts t) {
        if (control == null) return List.of();
        String label = t.get("tower_auto");
        String hint = t.get("tower_auto.hint");
        Column.Row target = control.canEdit() ? new Column.Field("towerTemperature", label, control.temperatureUnit(), hint)
                : new Column.Reading("reading:tower_target", label, control.setPoint(), control.temperatureUnit(), hint);
        return List.of(group(t.get("heat_group.control"), target));
    }
    static List<Column.Row> settings(Input in, HeatControlColumn.Texts t) {
        if(in.fixedDuty()!=null)return List.of(new Column.Group(t.get("inline.rating"),null,List.of(new Column.Paragraph(in.fixedDuty(),Palette.TEXT))));
        String p = in.pressureUnit(), volume = "m³" + in.flowTime(), mass = "kg" + in.flowTime();
        var setPoint = t.get("heat_group.set_point");
        return switch (in.kind()) {
            case GENERATOR -> List.of(group(setPoint, field("pressure", t, "pressure", p), field("temperature", t, "temperature", in.temperatureUnit())));
            case PUMP -> in.drive()!=null?List.of(group(setPoint,suctionFlow(in,t,volume),field("pressure",t,"discharge_target",p))):List.of(group(setPoint, suctionFlow(in, t, volume)), group(t.get("device_group.limit"), field("maximumAddedPressure", t, "max_rise", p)));
            case COMPRESSOR -> in.drive()!=null?List.of(group(setPoint,suctionFlow(in,t,volume),field("pressure",t,"discharge_target",p))):List.of(group(setPoint, suctionFlow(in, t, volume)), group(t.get("device_group.limit"), field("maximumPressureRatio", t, "max_ratio", "")));
            case VOID -> List.of(group(setPoint, field("pressure", t, "pressure", p)));
            case PIPE -> List.of(group(t.get("device_group.size"), field("diameter", t, "bore", "m")));
            case VALVE -> switch (in.valve()) {
                // What the set point holds (mass or volume flow) and its value in one group (owner 2026-10-28, option b:
                // one plate fewer, so the valve's page fits the device screen's design height).
                case MASS_FLOW, VOLUME_FLOW -> {
                    boolean byMass = in.valve() == Valve.MASS_FLOW;
                    yield List.of(group(setPoint,
                            new Column.Choice(t.get("valve_target.mass_flow"), t.get("valve_target.mass_flow.hint"), byMass, "valve:mass"),
                            new Column.Choice(t.get("valve_target.volume_flow"), t.get("valve_target.volume_flow.hint"), !byMass, "valve:volume"),
                            field(byMass ? "massFlow" : "volumeFlow", t, "flow", byMass ? mass : volume)));
                }
                case PRESSURE -> List.of(group(setPoint, field("pressure", t, "pressure", p)));
                default -> List.of();
            };
            default -> List.of();
        };
    }

    /**
     * The Phases group: the basis key (a display key: it changes the readings, not the plant), then the split with one
     * share a line, then a warning where custom solids are left out of a mole basis.
     */
    static Column.Row phases(Phases ph, HeatControlColumn.Texts t) {
        double total = 0;
        for (double a : ph.amounts()) total += Math.max(0, a);
        var shares = new ArrayList<Column.Share>();
        for (int i = 0; i < 4; i++) {
            String label = i == 3 && ph.basis().equals("mole") ? t.get("phase_ratio.crystals") : t.get("phase_short." + phaseKey(i, ph.dense()));
            shares.add(new Column.Share(label, total > 0 ? Format.number(100 * ph.amounts()[i] / total) + " %" : "—", ph.amounts()[i], i == ph.dense() && ph.denseColour() != 0 ? ph.denseColour() : PHASE_COLOURS[i]));
        }
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(new Column.Button("phase_basis", t.get("phase_ratio." + ph.basis() + "_basis"), true, t.get("phase_ratio.basis_hint"), false, true))));
        rows.add(new Column.Split(shares, ph.hint()));
        if (ph.customSolidsExcluded()) rows.add(new Column.Line(t.get("phase_ratio.custom_solids_excluded"), Palette.WARN));
        return new Column.Group(t.get("device_group.phases"), ph.hint(), rows);
    }

    private static Column.Group group(String title, Column.Row... rows) {
        return new Column.Group(title, null, List.of(rows));
    }

    /** A mover's set flow; on a fixed-speed train (W7) its hover says the flow follows the line. */
    private static Column.Field suctionFlow(Input in, HeatControlColumn.Texts t, String unit) {
        boolean fixed = in.drive() != null && in.drive().fixed();
        return new Column.Field("volumeFlow", t.get("device_field.suction_flow"), unit, t.get("device_field.suction_flow" + (fixed ? ".fixed" : "") + ".hint"));
    }

    /** A set point's field: its label and hover under {@code device_field.}. */
    private static Column.Field field(String key, HeatControlColumn.Texts t, String label, String unit) {
        return new Column.Field(key, t.get("device_field." + label), unit, t.get("device_field." + label + ".hint"));
    }

    /** A position of a switch: latched where it stands, a click acts on the other while this client edits. */
    private static Column.Button position(String key, String text, String hint, boolean current, boolean canEdit) {
        return new Column.Button(key, text, canEdit && !current, hint, current);
    }
}
