package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.runtime.instrument.Sensor;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The simple form's loop as the Program page's draft (batch 2026-12-01-control-system, brief 5 step 2): block for block the
 * program the server builds from the same settings ({@link ControlTemplates#of}), so "Open as diagram" changes nothing that runs.
 */
class ProgramLoopDraftTest {
    private static final ControlInput FLOW = ControlInput.builtIn(40, 40, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");
    private static final ControlInput LEVEL = ControlInput.builtIn(41, 41, "level", Sensor.Kind.LEVEL, "LEVEL");

    private static void same(ControlOutput output, ControlSettings s, ControlInput sensor) {
        var server = ControlTemplates.of(output, s, sensor);
        var draft = ProgramTemplates.loop(s.sensor(), ControlTemplates.dimension(s.unit()), s.target(), output,
                s.action() == ControlSettings.Action.INLET);
        assertEquals(server, draft.program(), output.kind() + " " + s.action());
        assertEquals(java.util.Map.of(ControlTemplates.OUT, output), draft.handles());
        assertTrue(draft.unpicked().isEmpty());
    }

    @Test
    void theFormsLoopAsADraftIsTheServersProgram() {
        var mass = ControlOutput.of(12, ControlOutput.Kind.VALVE_MASS_FLOW);
        same(mass, new ControlSettings("FIC-1", true, FLOW.instance(), 12, Sensor.Unit.KILOGRAM_PER_SECOND, 1.5, ControlSettings.Action.OUTLET), FLOW);
        var shutoff = ControlOutput.of(13, ControlOutput.Kind.VALVE_SWITCH);
        same(shutoff, new ControlSettings("LS-1", true, LEVEL.instance(), 13, Sensor.Unit.HEIGHT_PERCENT, 60, ControlSettings.Action.OUTLET), LEVEL);
        same(shutoff, new ControlSettings("LS-2", true, LEVEL.instance(), 13, Sensor.Unit.HEIGHT_PERCENT, 60, ControlSettings.Action.INLET), LEVEL);
        var diverter = ControlOutput.of(14, ControlOutput.Kind.DIVERTER_OUTLET);
        same(diverter, new ControlSettings("DV-1", true, LEVEL.instance(), 14, Sensor.Unit.METRE, 2.5, ControlSettings.Action.OUTLET), LEVEL);
        var reflux = ControlOutput.of(15, ControlOutput.Kind.STILL_REFLUX);
        same(reflux, new ControlSettings("RC-1", true, FLOW.instance(), 15, Sensor.Unit.KILOGRAM_PER_SECOND, .2, ControlSettings.Action.OUTLET), FLOW);
    }

    @Test
    void openAsDiagramTakesTheHandleTheServerResolves() {
        record Case(ControlSettings s, ControlInput sensor, com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device device) {}
        var flow = ControlOutputsTest.input(Sensor.Kind.FLOW, 40, "MOVER:OUTLET");
        var level = ControlOutputsTest.input(Sensor.Kind.LEVEL, 40, "LEVEL");
        var cases = List.of(
                new Case(ControlOutputsTest.settings(Sensor.Unit.KILOGRAM_PER_SECOND, ControlSettings.Action.OUTLET), flow, ControlOutputsTest.CONTROL_VALVE),
                new Case(ControlOutputsTest.settings(Sensor.Unit.CUBIC_METRE_PER_SECOND, ControlSettings.Action.OUTLET), flow, ControlOutputsTest.CONTROL_VALVE),
                new Case(ControlOutputsTest.settings(Sensor.Unit.ABSOLUTE_PASCAL, ControlSettings.Action.INLET),
                        ControlOutputsTest.input(Sensor.Kind.PRESSURE, 40, "MOVER:INLET"), ControlOutputsTest.CONTROL_VALVE),
                new Case(ControlOutputsTest.settings(Sensor.Unit.HEIGHT_PERCENT, ControlSettings.Action.OUTLET), level, ControlOutputsTest.CONTROL_VALVE),
                new Case(ControlOutputsTest.settings(Sensor.Unit.HEIGHT_PERCENT, ControlSettings.Action.OUTLET), level, ControlOutputsTest.SHUTOFF),
                new Case(ControlOutputsTest.settings(Sensor.Unit.METRE, ControlSettings.Action.OUTLET), level, ControlOutputsTest.DIVERTER),
                new Case(ControlOutputsTest.settings(Sensor.Unit.KELVIN, ControlSettings.Action.OUTLET),
                        ControlOutputsTest.input(Sensor.Kind.TEMPERATURE, ControlOutputsTest.HOST, "HEAT:TUBE_OUTLET"), ControlOutputsTest.FITTED),
                // Brief 9: an exchanger side has a heat handle only where its bypass is fitted, so both cases use the fitted side.
                // The review's case: a heater is offered, but the sensor reads its inlet: the law answers with a status.
                new Case(ControlOutputsTest.settings(Sensor.Unit.KELVIN, ControlSettings.Action.OUTLET),
                        ControlOutputsTest.input(Sensor.Kind.TEMPERATURE, ControlOutputsTest.HOST, "HEAT:TUBE_INLET"), ControlOutputsTest.FITTED),
                new Case(ControlOutputsTest.settings(Sensor.Unit.REVOLUTIONS_PER_MINUTE, ControlSettings.Action.OUTLET),
                        ControlOutputsTest.input(Sensor.Kind.SPEED, 40, "SPEED"), ControlOutputsTest.CONTROL_VALVE));
        int none = 0;
        for (var k : cases) {
            // The settings name the case's sensor, as a box's settings name the reading it was set on.
            var c = new Case(new ControlSettings(k.s().name(), k.s().enabled(), k.sensor().instance(), k.s().output(), k.s().unit(), k.s().target(), k.s().action()),
                    k.sensor(), k.device());
            var resolved = ControlOutputs.resolve(c.s(), c.sensor(), c.device(), 0);
            // What the view carries (ControlPublication's row "handle") and the page reads.
            var output = ProgramTemplates.loopOutput(c.s().output(), resolved == null ? "" : resolved.kind().name());
            assertEquals(resolved, output, c.toString());
            var draft = ProgramTemplates.loop(c.s().sensor(), ControlTemplates.dimension(c.s().unit()), c.s().target(), output,
                    c.s().action() == ControlSettings.Action.INLET);
            if (resolved == null) {
                none++;
                assertTrue(draft.unpicked().contains(ControlTemplates.OUT), "no handle resolved: the handle stays to pick");
            } else assertEquals(ControlTemplates.of(resolved, c.s(), c.sensor()), draft.program(), resolved.kind().name());
        }
        assertEquals(2, none, "the heater's inlet and the speed sensor resolve to none");
        assertNull(ProgramTemplates.loopOutput(12, ""));
        assertNull(ProgramTemplates.loopOutput(12, "NO_SUCH_KIND"));
    }
}
