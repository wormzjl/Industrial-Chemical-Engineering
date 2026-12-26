package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Wire;

import java.util.List;
import java.util.UUID;

/**
 * A control box's one loop as a program (batch 2026-12-01-control-system, brief 1 step 3), built in memory from its saved
 * settings at each change of them; nothing of it is saved. The sensor's reading in the settings' unit is tag {@code pv}, the
 * target a constant {@code sp}, and the handle {@code out}:
 * <ul>
 * <li>an automated shutoff valve: {@code cmp}, a compare ABOVE with the on/off band ({@link ControlSettings#ON_OFF_BAND}
 * of the target), its state the valve open; with action INLET a {@code inv} (not) between;</li>
 * <li>a diverter: {@code cmp}, a compare ABOVE with no band, on at the target: its first side at or above it;</li>
 * <li>every other handle: {@code hold}, a hold with no limits, its law the engine's own ({@link HoldLaws}). A still's
 * reflux ratio fails to +Infinity, the closed reflux valve: the law answers +Infinity where no distillate is wanted, and a
 * value that is not finite is no good signal. A column's feed fails to +Infinity too, which the column reads as no plan
 * below its set rate (the law's answer where the feed's molar mass makes the rate overflow).</li>
 * </ul>
 */
final class ControlTemplates {
    private ControlTemplates() {}

    static final String PV = "pv", SP = "sp", COMPARE = "cmp", INVERT = "inv", HOLD = "hold", OUT = "out";

    /** The program of the loop settings {@code s} hold on handle {@code output}, reading {@code sensor}. */
    static Program of(ControlOutput output, ControlSettings s, ControlInput sensor) {
        var dimension = dimension(s.unit());
        var pv = new Block.Tag(PV, sensor.instance(), dimension);
        var sp = new Block.Constant(SP, dimension, s.target());
        return switch (output.kind()) {
            case VALVE_SWITCH -> {
                // The band as ControlSettings.onOff builds it, so the compare meets the same two doubles.
                var cmp = new Block.Compare(COMPARE, Block.Compare.Mode.ABOVE, ControlSettings.ON_OFF_BAND * s.target(), false);
                var out = new Block.Handle(OUT, output.id(), Block.Handle.Fail.HOLD, 0);
                if (s.action() == ControlSettings.Action.INLET)
                    yield new Program(List.of(pv, sp, cmp, new Block.Not(INVERT), out), List.of(
                            new Wire(PV, 0, COMPARE, 0), new Wire(SP, 0, COMPARE, 1), new Wire(COMPARE, 0, INVERT, 0), new Wire(INVERT, 0, OUT, 0)));
                yield new Program(List.of(pv, sp, cmp, out), List.of(
                        new Wire(PV, 0, COMPARE, 0), new Wire(SP, 0, COMPARE, 1), new Wire(COMPARE, 0, OUT, 0)));
            }
            case DIVERTER_OUTLET -> new Program(
                    List.of(pv, sp, new Block.Compare(COMPARE, Block.Compare.Mode.ABOVE, 0, true),
                            new Block.Handle(OUT, output.id(), Block.Handle.Fail.HOLD, 0)),
                    List.of(new Wire(PV, 0, COMPARE, 0), new Wire(SP, 0, COMPARE, 1), new Wire(COMPARE, 0, OUT, 0)));
            // A run handle takes a program's state wire only (briefs 8, 9 and 17): no loop resolves to one.
            case DRIVE_RUN, GENERATOR_RUN, MOVER_RUN, CONVERTER_RUN, ADSORBER_RUN -> throw new IllegalStateException("No loop acts on " + output.kind());
            default -> {
                var hold = new Block.Hold(HOLD, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, output.dimension());
                var out = output.kind() == ControlOutput.Kind.STILL_REFLUX || output.kind() == ControlOutput.Kind.COLUMN_FEED
                        ? new Block.Handle(OUT, output.id(), Block.Handle.Fail.VALUE, Double.POSITIVE_INFINITY)
                        : new Block.Handle(OUT, output.id(), Block.Handle.Fail.HOLD, 0);
                yield new Program(List.of(pv, sp, hold, out),
                        List.of(new Wire(PV, 0, HOLD, 0), new Wire(SP, 0, HOLD, 1), new Wire(HOLD, 0, OUT, 0)));
            }
        };
    }

    /**
     * An on/off loop's memory with its last switch: the valve {@code open}, which is the compare's state for action OUTLET and
     * its inverse for INLET.
     */
    static Scan.Memory switched(Scan.Memory memory, ControlSettings s, boolean open) {
        boolean above = s.action() == ControlSettings.Action.OUTLET ? open : !open;
        return memory.with(COMPARE, new double[] {above ? 1 : 0});
    }

    /** What the loop's program sees: its sensor in the settings' unit (whatever its tag block asks) and its handle. */
    static ProgramCompiler.Catalog catalog(ControlOutput output, ControlSettings s, ControlInput sensor) {
        var dimension = dimension(s.unit());
        return new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension asked) {
                return tag.equals(sensor.instance()) ? dimension : null;
            }

            @Override
            public Dimension handle(UUID handle) {
                return handle.equals(output.id()) ? output.dimension() : null;
            }
        };
    }

    /** The dimension of a reading in {@code unit}. */
    static Dimension dimension(Sensor.Unit unit) {
        return switch (unit) {
            case ABSOLUTE_PASCAL -> Dimension.PRESSURE;
            case KELVIN -> Dimension.TEMPERATURE;
            case KILOGRAM_PER_SECOND -> Dimension.MASS_FLOW;
            case CUBIC_METRE_PER_SECOND -> Dimension.VOLUME_FLOW;
            case METRE -> Dimension.LEVEL;
            case HEIGHT_PERCENT -> Dimension.LEVEL_SHARE;
            case REVOLUTIONS_PER_MINUTE -> Dimension.SPEED;
            case STATE -> Dimension.STATE;
            case INDEX -> Dimension.NUMBER;
            case WATT -> Dimension.POWER;
            case FRACTION -> Dimension.FRACTION;
        };
    }
}
