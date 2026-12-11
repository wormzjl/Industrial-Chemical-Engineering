package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.DeviceName;

import net.minecraft.nbt.CompoundTag;

import java.util.*;

/**
 * Operator facts. A DCS edits these same settings on a connected local controller. {@code hand} (batch 2026-12-01-control-system,
 * brief 15, appended): the output a switched-off loop holds, null where it holds nothing (its output's own setting acts); a loop
 * in Auto ({@code enabled}) holds none.
 */
public record ControlSettings(
        String name,
        boolean enabled,
        UUID sensor,
        long output,
        Sensor.Unit unit,
        double target,
        Action action,
        Hand hand) {
    public enum Action {
        INLET,
        OUTLET
    }

    /**
     * The output a switched-off loop holds (brief 15): the handle's kind on its settings' output and the value in the handle's
     * unit (SI). Not a number is refused, and an infinite value but a still's reflux at +Infinity (its reflux valve closed, as
     * the law writes it).
     */
    public record Hand(ControlOutput.Kind kind, double value) {
        public Hand {
            Objects.requireNonNull(kind);
            if (Double.isNaN(value) || Double.isInfinite(value) && !(kind == ControlOutput.Kind.STILL_REFLUX && value > 0))
                throw new IllegalArgumentException("Invalid hand value");
        }

        /**
         * The hand value a loop's last write {@code write} to handle {@code key} gives: a valve's law by its source's kind
         * ({@link ControlOutputs#valveKind}) and the target that source sets, any other write its value ({@link
         * #value(ControlOutput.Kind, HandleWrite)}); null where {@code Hand} refuses it.
         */
        static Hand of(ControlOutput key, HandleWrite write) {
            var kind = write instanceof HandleWrite.Valve v ? ControlOutputs.valveKind(v.law()) : key.kind();
            double value = value(kind, write);
            try {
                return new Hand(kind, value);
            } catch (IllegalArgumentException refused) {
                return null;
            }
        }

        /**
         * The value write {@code write} sets on a handle of kind {@code kind}, in the handle's unit: a valve's pressure, volume or
         * mass target (an automated shutoff valve 1 open, 0 closed), a value, a diverter's outlet, a column's feed. The rule the
         * console's faceplate reads its Output by (brief 10, {@code DcsView.value}) and a captured hand value takes.
         */
        static double value(ControlOutput.Kind kind, HandleWrite write) {
            return switch (write) {
                case HandleWrite.Valve v -> switch (kind) {
                    case VALVE_PRESSURE -> v.law().targetPressure();
                    case VALVE_VOLUME_FLOW -> v.law().volumeTarget();
                    case VALVE_SWITCH -> v.law().massTarget() > 0 ? 1 : 0;
                    default -> v.law().massTarget();
                };
                case HandleWrite.Value v -> v.value();
                case HandleWrite.Outlet o -> o.outlet();
                case HandleWrite.Feed f -> f.molPerSecond();
                case HandleWrite.Setpoint s -> s.value();
            };
        }

        CompoundTag save() {
            var t = new CompoundTag();
            t.putString("kind", kind.name());
            t.putDouble("value", value);
            return t;
        }

        static Hand load(CompoundTag t) {
            if (!t.getAllKeys().equals(Set.of("kind", "value")) || !t.contains("kind", 8) || !t.contains("value", 6))
                throw new IllegalArgumentException("Damaged controller hand value");
            return new Hand(ControlOutput.Kind.valueOf(t.getString("kind")), t.getDouble("value"));
        }
    }

    public static final ControlSettings EMPTY =
            new ControlSettings("", false, null, 0, Sensor.Unit.METRE, 0, Action.OUTLET);

    public ControlSettings {
        name = DeviceName.clean(Objects.requireNonNull(name));
        Objects.requireNonNull(unit);
        Objects.requireNonNull(action);
        // Auto holds no hand value (brief 15); a hand value needs an output, never a sensor's checks.
        if (enabled) hand = null;
        if (output < 0
                || !Double.isFinite(target)
                || target < 0
                || unit == Sensor.Unit.HEIGHT_PERCENT && target > 100
                || hand != null && output == 0
                || enabled
                        && (sensor == null
                                || output == 0
                                || (unit == Sensor.Unit.KELVIN
                                                || unit == Sensor.Unit.ABSOLUTE_PASCAL)
                                        && target == 0))
            throw new IllegalArgumentException("Invalid controller settings");
    }

    /** Settings that hold no hand value: the form before brief 15. */
    public ControlSettings(String name, boolean enabled, UUID sensor, long output, Sensor.Unit unit, double target, Action action) {
        this(name, enabled, sensor, output, unit, target, action, null);
    }

    /** These settings with hand value {@code next} (null: none). */
    public ControlSettings withHand(Hand next) {
        return new ControlSettings(name, enabled, sensor, output, unit, target, action, next);
    }

    /** An on/off loop's band on each side of its target, as a share of the target (decision D4). */
    public static final double ON_OFF_BAND = .02;

    /**
     * An automated shutoff valve's loop (batch 2026-11-15-fluid-interfaces, W7, decision D4): whether the valve stands open
     * after reading {@code measured}, in this unit, when it stood {@code open}. With action OUTLET it opens above the target
     * plus the band and closes below the target less the band; with INLET the reverse; inside the band it stays as it was.
     */
    public boolean onOff(boolean open, double measured) {
        double band = ON_OFF_BAND * target;
        if (measured > target + band) return action == Action.OUTLET;
        if (measured < target - band) return action == Action.INLET;
        return open;
    }

    public CompoundTag save() {
        var t = new CompoundTag();
        t.putString("name", name);
        t.putBoolean("enabled", enabled);
        if (sensor != null) t.putUUID("sensor", sensor);
        t.putLong("output", output);
        t.putString("unit", unit.name());
        t.putDouble("target", target);
        t.putString("action", action.name());
        if (hand != null) t.put("hand", hand.save());
        return t;
    }

    /** Settings' saved tag: {@code sensor} and {@code hand} (brief 15) are its only optional keys; a damaged hand value throws. */
    public static ControlSettings load(CompoundTag t) {
        var keys = new HashSet<>(t.getAllKeys());
        keys.remove("sensor");
        keys.remove("hand");
        if (t.contains("hand") && !t.contains("hand", 10)) throw new IllegalArgumentException("Damaged controller settings");
        if (!keys.equals(Set.of("name", "enabled", "output", "unit", "target", "action"))
                || !t.contains("name", 8)
                || !t.contains("enabled", 1)
                || !t.contains("output", 4)
                || !t.contains("unit", 8)
                || !t.contains("target", 6)
                || !t.contains("action", 8)
                || t.contains("sensor") && !t.hasUUID("sensor"))
            throw new IllegalArgumentException("Damaged controller settings");
        if (!DeviceName.clean(t.getString("name")).equals(t.getString("name")))
            throw new IllegalArgumentException("Damaged controller name");
        return new ControlSettings(
                t.getString("name"),
                t.getBoolean("enabled"),
                t.hasUUID("sensor") ? t.getUUID("sensor") : null,
                t.getLong("output"),
                Sensor.Unit.valueOf(t.getString("unit")),
                t.getDouble("target"),
                Action.valueOf(t.getString("action")),
                t.contains("hand") ? hand(t) : null);
    }

    /** A saved hand value; one of an output that no longer exists ({@link ControlOutput#RETIRED}) is dropped and logged. */
    private static Hand hand(CompoundTag t) {
        var hand = t.getCompound("hand");
        if (ControlOutput.RETIRED.contains(hand.getString("kind"))) {
            com.wormzjl.icheme.IChemE.LOGGER.warn("control_facts status=DROPPED detail=controller {} hand value of the removed output {} of equipment {}",
                    t.getString("name"), hand.getString("kind"), t.getLong("output"));
            return null;
        }
        return Hand.load(hand);
    }
}
