package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.SearchLaw;
import com.wormzjl.icheme.science.control.Signal;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A control box's loop as a program (batch 2026-12-01-control-system, brief 1 step 3): each handle's template compiles; the
 * on/off template gives {@link ControlSettings#onOff} at and around its band's edges, from both prior states, for both
 * actions; the diverter's switches at its target; a hold's answer, refusal and fail value reach its handle as the law gave.
 */
class ControlTemplatesTest {
    private static final long HOST = 12;
    private static final ControlInput SENSOR = ControlInput.builtIn(40, 40, "level", Sensor.Kind.LEVEL, "LEVEL");

    private static ControlSettings settings(Sensor.Unit unit, double target, ControlSettings.Action action) {
        return new ControlSettings("LC-1", true, SENSOR.instance(), HOST, unit, target, action);
    }

    private static ProgramCompiler.Compiled compile(ControlOutput output, ControlSettings s) {
        return ProgramCompiler.compile(ControlTemplates.of(output, s, SENSOR), ControlTemplates.catalog(output, s, SENSOR));
    }

    /** One scan of a template on reading {@code x}, from {@code memory}, with {@code regulator}. */
    private static Scan.Result scan(ProgramCompiler.Compiled compiled, ControlSettings s, double x, Scan.Memory memory, Scan.Regulator regulator) {
        var pv = Signal.of(x, ControlTemplates.dimension(s.unit()));
        return Scan.run(compiled, new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return tag.equals(SENSOR.instance()) ? pv : null; }
            public Scan.Regulator regulator() { return regulator; }
        }, memory, 5);
    }

    @Test
    void everyHandlesTemplateCompiles() {
        for (var kind : ControlOutput.Kind.values())
            for (var action : ControlSettings.Action.values()) {
                var output = ControlOutput.of(HOST, kind, kind.indexed() ? 1 : 0);
                var s = settings(Sensor.Unit.METRE, 2, action);
                if (kind == ControlOutput.Kind.DRIVE_RUN || kind == ControlOutput.Kind.GENERATOR_RUN || kind == ControlOutput.Kind.MOVER_RUN
                        || kind == ControlOutput.Kind.CONVERTER_RUN || kind == ControlOutput.Kind.ADSORBER_RUN) {
                    assertThrows(IllegalStateException.class, () -> compile(output, s), kind + ": a run handle takes a program's state wire only");
                    continue;
                }
                var compiled = compile(output, s);
                var ids = compiled.order().stream().map(i -> compiled.program().blocks().get(i).id()).toList();
                var expected = switch (kind) {
                    case VALVE_SWITCH -> action == ControlSettings.Action.INLET ? List.of("pv", "sp", "cmp", "inv", "out") : List.of("pv", "sp", "cmp", "out");
                    case DIVERTER_OUTLET -> List.of("pv", "sp", "cmp", "out");
                    default -> List.of("pv", "sp", "hold", "out");
                };
                assertEquals(expected, ids, kind + " " + action);
                assertTrue(compiled.delayed().isEmpty());
            }
        var hold = (Block.Hold) ControlTemplates.of(ControlOutput.of(HOST, ControlOutput.Kind.VALVE_PRESSURE),
                settings(Sensor.Unit.ABSOLUTE_PASCAL, 2e5, ControlSettings.Action.OUTLET), SENSOR).blocks().get(2);
        assertEquals(Block.Hold.Action.AUTO, hold.action());
        assertEquals(Double.NEGATIVE_INFINITY, hold.low());
        assertEquals(Double.POSITIVE_INFINITY, hold.high(), "the engine's laws take no limits");
        assertEquals(Dimension.PRESSURE, hold.out());
        assertEquals(Dimension.LEVEL_SHARE, ControlTemplates.dimension(Sensor.Unit.HEIGHT_PERCENT));
        assertEquals(Dimension.VOLUME_FLOW, ControlTemplates.dimension(Sensor.Unit.CUBIC_METRE_PER_SECOND));
    }

    /** The on/off template at target 10 (band 0.2), and at target 0 (no band), is ControlSettings.onOff, scan for scan. */
    @Test
    void theOnOffTemplateIsTheOnOffRule() {
        var output = ControlOutput.of(HOST, ControlOutput.Kind.VALVE_SWITCH);
        for (var action : ControlSettings.Action.values())
            for (boolean prior : new boolean[] {false, true}) {
                for (double x : new double[] {9.79, 9.8, 9.81, 10, 10.19, 10.2, 10.21}) {
                    var s = settings(Sensor.Unit.HEIGHT_PERCENT, 10, action);
                    var result = scan(compile(output, s), s, x, ControlTemplates.switched(Scan.Memory.EMPTY, s, prior), SearchLaw.LAW);
                    assertEquals(Signal.state(s.onOff(prior, x)), result.handles().get(output.id()), action + " from " + prior + " at " + x);
                }
                for (double x : new double[] {-1e-9, 0, 1e-9}) {
                    var s = settings(Sensor.Unit.METRE, 0, action);
                    var result = scan(compile(output, s), s, x, ControlTemplates.switched(Scan.Memory.EMPTY, s, prior), SearchLaw.LAW);
                    assertEquals(Signal.state(s.onOff(prior, x)), result.handles().get(output.id()), "target 0, " + action + " from " + prior + " at " + x);
                }
            }
        // The switch carries from scan to scan in the compare's cell, as the old loop's last switch did.
        var s = settings(Sensor.Unit.HEIGHT_PERCENT, 50, ControlSettings.Action.INLET);
        var compiled = compile(output, s);
        var memory = ControlTemplates.switched(Scan.Memory.EMPTY, s, false);
        boolean open = false;
        for (double x : new double[] {50, 48.9, 50.9, 51.1, 50, 49.1}) {
            var result = scan(compiled, s, x, memory, SearchLaw.LAW);
            open = s.onOff(open, x);
            assertEquals(Signal.state(open), result.handles().get(output.id()), "INLET at " + x);
            memory = result.memory();
        }
    }

    @Test
    void theDiverterTemplateTakesItsSideAtAndAboveTheTarget() {
        var output = ControlOutput.of(HOST, ControlOutput.Kind.DIVERTER_OUTLET);
        var s = settings(Sensor.Unit.METRE, 2, ControlSettings.Action.OUTLET);
        var compiled = compile(output, s);
        var memory = Scan.Memory.EMPTY;
        for (double x : new double[] {Math.nextDown(2.0), 2, Math.nextUp(2.0), 1, 3, 2, 0}) {
            var result = scan(compiled, s, x, memory, SearchLaw.LAW);
            assertEquals(Signal.state(!(x < s.target())), result.handles().get(output.id()), "at " + x);
            memory = result.memory();
        }
    }

    /** A hold's law answers through the handle; a refusal writes nothing and is the status; a reflux of +Infinity is its fail value. */
    @Test
    void aHoldsAnswerRefusalAndFailValueReachItsHandle() {
        var valve = ControlOutput.of(HOST, ControlOutput.Kind.VALVE_VOLUME_FLOW);
        var s = settings(Sensor.Unit.METRE, 2, ControlSettings.Action.OUTLET);
        var seen = new double[2];
        Scan.Regulator answer = (block, pv, sp, cells, seconds) -> {
            seen[0] = pv.value();
            seen[1] = sp.value();
            return Scan.Regulated.of(Signal.of(.25, Dimension.VOLUME_FLOW));
        };
        var result = scan(compile(valve, s), s, 1.5, Scan.Memory.EMPTY, answer);
        assertArrayEquals(new double[] {1.5, 2}, seen, "the reading in the settings' unit and the target, the doubles the laws read");
        assertEquals(Signal.of(.25, Dimension.VOLUME_FLOW), result.handles().get(valve.id()));
        assertNull(result.status());
        var refused = scan(compile(valve, s), s, 1.5, Scan.Memory.EMPTY, (block, pv, sp, cells, seconds) -> Scan.Regulated.refusal("NO LEVEL BALANCE", Dimension.VOLUME_FLOW));
        assertTrue(refused.handles().isEmpty());
        assertEquals("NO LEVEL BALANCE", refused.status());
        var corrected = scan(compile(valve, s), s, 1.5, Scan.Memory.EMPTY, (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(3, Dimension.MASS_FLOW)));
        assertEquals(Dimension.MASS_FLOW, corrected.handles().get(valve.id()).dimension(), "the series correction's mass flow passes as the law gave it");

        var reflux = ControlOutput.of(HOST, ControlOutput.Kind.STILL_REFLUX);
        var closed = scan(compile(reflux, s), s, 1.5, Scan.Memory.EMPTY, (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(Double.POSITIVE_INFINITY, Dimension.NUMBER)));
        assertFalse(closed.handles().get(reflux.id()).good(), "+Infinity is no good signal");
        var handle = (Block.Handle) ControlTemplates.of(reflux, s, SENSOR).blocks().get(3);
        assertEquals(Block.Handle.Fail.VALUE, handle.fail());
        assertEquals(Double.POSITIVE_INFINITY, handle.failValue(), "the reflux valve closed");
        var feed = (Block.Handle) ControlTemplates.of(ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_FEED), s, SENSOR).blocks().get(3);
        assertEquals(Double.POSITIVE_INFINITY, feed.failValue(), "no plan below the column's set rate");
    }
}
