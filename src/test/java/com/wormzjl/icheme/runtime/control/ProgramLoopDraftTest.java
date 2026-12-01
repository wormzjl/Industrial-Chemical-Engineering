package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Dimension;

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
    void theLoopsHandleIsTheOneTheServerResolves() {
        var valve = List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutput.Kind.VALVE_PRESSURE);
        assertEquals(ControlOutput.Kind.VALVE_MASS_FLOW, ProgramTemplates.loopHandle(valve, "FLOW", Dimension.MASS_FLOW, false));
        assertEquals(ControlOutput.Kind.VALVE_VOLUME_FLOW, ProgramTemplates.loopHandle(valve, "FLOW", Dimension.VOLUME_FLOW, false));
        assertEquals(ControlOutput.Kind.VALVE_PRESSURE, ProgramTemplates.loopHandle(valve, "PRESSURE", Dimension.PRESSURE, true));
        assertEquals(ControlOutput.Kind.VALVE_VOLUME_FLOW, ProgramTemplates.loopHandle(valve, "LEVEL", Dimension.LEVEL_SHARE, false));
        assertNull(ProgramTemplates.loopHandle(valve, "SPEED", Dimension.SPEED, false));
        assertEquals(ControlOutput.Kind.VALVE_SWITCH, ProgramTemplates.loopHandle(List.of(ControlOutput.Kind.VALVE_SWITCH), "LEVEL", Dimension.LEVEL, false));
        assertEquals(ControlOutput.Kind.STILL_FIRING, ProgramTemplates.loopHandle(List.of(ControlOutput.Kind.STILL_FIRING), "TEMPERATURE", Dimension.TEMPERATURE, true));
        assertEquals(ControlOutput.Kind.STILL_REFLUX, ProgramTemplates.loopHandle(List.of(ControlOutput.Kind.STILL_FIRING, ControlOutput.Kind.STILL_REFLUX), "FLOW", Dimension.MASS_FLOW, false));
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, ProgramTemplates.loopHandle(List.of(ControlOutput.Kind.HEAT_OUTLET), "TEMPERATURE", Dimension.TEMPERATURE, false));
        assertEquals(ControlOutput.Kind.COLUMN_FEED, ProgramTemplates.loopHandle(List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.COLUMN_FEED), "FLOW", Dimension.MASS_FLOW, false));
        // The same choice as the server's resolve on a control valve's device: flow by its unit, pressure, level by volume.
        for (var unit : List.of(Sensor.Unit.KILOGRAM_PER_SECOND, Sensor.Unit.CUBIC_METRE_PER_SECOND))
            assertEquals(ProgramTemplates.loopHandle(valve, "FLOW", ControlTemplates.dimension(unit), false),
                    unit == Sensor.Unit.CUBIC_METRE_PER_SECOND ? ControlOutput.Kind.VALVE_VOLUME_FLOW : ControlOutput.Kind.VALVE_MASS_FLOW);
    }
}
