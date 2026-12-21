package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A driver's own groups on the device page its right-click opens (owner 2026-12-12: "the switch/control needs to be in the
 * main GUI"; 2026-12-21: the steam turbine too), for a machine that is its own driver: a steam turbine, a gas turbine or a
 * combustion engine. Control (a steam turbine's Trip and Run, a prime mover's Off and On), Regulate (a steam turbine's Speed,
 * Flow or Pressure; a prime mover's Speed or Duty; then the set speed in rpm in Speed mode, or the duty in % of the rated net
 * shaft power), and for a prime mover its Supply (the fuel's pressure at its inlet and the supply full fuel needs). The
 * switch, the mode and the entry are drafts until Apply, which sends them as the shaft unit's settings
 * ({@code MachineNetwork.EditPayload}). The machine page keeps the readings. No Minecraft classes.
 *
 * <p>Widget keys: {@link #OFF}, {@link #ON} (both kinds' switch, so one help tour serves them) and the mode keys
 * {@code driver_mode:<mode>} ({@link #modeKey}); the fields' draft keys {@link #SPEED} (rpm) and {@link #DUTY} (%). Texts
 * are keys under {@code gui.icheme.}.</p>
 */
public final class DriverDoor {
    public static final String OFF = "driver:off", ON = "driver:on", MODE = "driver_mode:";
    public static final String SPEED = "driverSpeed", DUTY = "driverDuty";
    private static final String KEY = MachineColumn.KEY;

    private DriverDoor() {
    }

    /** The drivers with a door of their own: a steam turbine, and a gas turbine or a combustion engine. */
    public enum Kind {
        STEAM_TURBINE, PRIME_MOVER;

        /** The kind of the driver named {@code driver} ({@code FluidView.Drive.driver}), or null for one with no door. */
        public static @Nullable Kind of(String driver) {
            return switch (driver) {
                case "STEAM_TURBINE" -> STEAM_TURBINE;
                case "GAS_TURBINE", "COMBUSTION_ENGINE" -> PRIME_MOVER;
                default -> null;
            };
        }

        /** The modes its Regulate keys offer, in their order. */
        public List<ShaftTrain.Mode> modes() {
            return this == STEAM_TURBINE ? List.of(ShaftTrain.Mode.SPEED, ShaftTrain.Mode.REGULATE_FLOW, ShaftTrain.Mode.REGULATE_PRESSURE)
                    : List.of(ShaftTrain.Mode.SPEED, ShaftTrain.Mode.DUTY);
        }

        /** The machine page's kind, whose speed entry this door's follows ({@code MachineColumn.setPoint}). */
        public MachineColumn.Kind machine() {
            return this == STEAM_TURBINE ? MachineColumn.Kind.STEAM_TURBINE : MachineColumn.Kind.PRIME_MOVER;
        }

        /** Its key in the texts: {@code steam_turbine}, {@code prime_mover}. */
        String key() {
            return this == STEAM_TURBINE ? "steam_turbine" : "prime_mover";
        }
    }

    /**
     * What the groups read: the driver's kind; whether this client may edit; the drafted switch at Run or On; the drafted mode
     * (one of {@link Kind#modes}); for a prime mover the fuel's supply and the supply full fuel needs, as shown, in
     * {@code pressureUnit} (the player's), and the latter in bar for the supply's hover, as the machine page's (all null for a
     * steam turbine).
     */
    public record Input(Kind kind, boolean canEdit, boolean running, ShaftTrain.Mode mode, @Nullable String supply, @Nullable String required,
                        @Nullable String pressureUnit, @Nullable String requiredBar) {
        public Input {
            if (!kind.modes().contains(mode)) throw new IllegalArgumentException("A " + kind + " holds no " + mode);
        }
    }

    /** The mode key of {@code mode}: {@code driver_mode:speed}, {@code driver_mode:duty}, {@code driver_mode:flow}, {@code driver_mode:pressure}. */
    public static String modeKey(ShaftTrain.Mode mode) {
        return MODE + word(mode);
    }

    /** The mode a mode key names, or null for another key. */
    public static ShaftTrain.@Nullable Mode mode(String key) {
        if (!key.startsWith(MODE)) return null;
        for (var mode : ShaftTrain.Mode.values()) if (key.equals(modeKey(mode))) return mode;
        return null;
    }

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        // A turbine's switch is its trip and run (rotating-machinery plan section 3); a prime mover's Off and On.
        boolean turbine = in.kind() == Kind.STEAM_TURBINE;
        String off = turbine ? "trip" : "off", on = turbine ? "run" : "on", control = t.get(KEY + "control");
        rows.add(new Column.Group(control, null, List.of(new Column.Selector(control,
                position(OFF, t.get(KEY + off), t.get(KEY + off + ".hint"), !in.running(), in.canEdit()),
                position(ON, t.get(KEY + on), t.get(KEY + on + ".hint"), in.running(), in.canEdit())))));
        if (in.canEdit()) {
            var regulate = new ArrayList<Column.Row>();
            var keys = new ArrayList<Column.Button>();
            // A turbine's Flow and Pressure follow the casing on its shaft, not a casing over a data cable as a motor's do.
            for (var mode : in.kind().modes())
                keys.add(position(modeKey(mode), t.get(KEY + "regulate." + word(mode)),
                        t.get(KEY + "regulate." + word(mode) + (turbine && mode != ShaftTrain.Mode.SPEED ? ".steam_turbine" : "") + ".hint"), in.mode() == mode, true));
            regulate.add(new Column.Buttons(keys));
            if (in.mode() == ShaftTrain.Mode.DUTY) regulate.add(new Column.Field(DUTY, t.get(KEY + "duty"), "%", t.get(KEY + "duty.hint")));
            // The machine page's hint for each kind's speed (MachineColumn.speedField): rpm for a turbine, at most rated for a prime mover.
            else if (in.mode() == ShaftTrain.Mode.SPEED)
                regulate.add(new Column.Field(SPEED, t.get(KEY + "speed"), "rpm", t.get(KEY + "speed." + (turbine ? "rpm" : "prime_mover") + ".hint")));
            rows.add(new Column.Group(t.get(KEY + "regulate"), t.get(KEY + "regulate." + in.kind().key() + ".hint"), regulate));
        }
        if (in.kind() == Kind.PRIME_MOVER) rows.add(new Column.Group(t.get(KEY + "supply"), null, List.of(
                new Column.Reading("driver:fuel_supply", t.get(KEY + "fuel_supply"), in.supply(), in.pressureUnit(), t.get(KEY + "fuel_supply.hint", in.requiredBar())),
                new Column.Reading("driver:fuel_required", t.get(KEY + "fuel_required"), in.required(), in.pressureUnit(), t.get(KEY + "fuel_required.hint")))));
        return rows;
    }

    /** A mode's word in keys: {@code speed}, {@code duty}, {@code flow}, {@code pressure}, {@code head}. */
    private static String word(ShaftTrain.Mode mode) {
        return switch (mode) {
            case SPEED -> "speed";
            case DUTY -> "duty";
            case REGULATE_FLOW -> "flow";
            case REGULATE_PRESSURE -> "pressure";
            case REGULATE_HEAD -> "head";
        };
    }

    /** A position of a selector or a mode key: latched where it stands, a click acts on another while this client edits. */
    private static Column.Button position(String key, String text, String hint, boolean current, boolean canEdit) {
        return new Column.Button(key, text, canEdit && !current, hint, current);
    }
}
