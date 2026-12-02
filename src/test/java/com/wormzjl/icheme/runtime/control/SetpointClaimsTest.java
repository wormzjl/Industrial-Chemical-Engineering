package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.plant.column.Setpoints;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * Set points as handles (control system brief 17, step 2; the parent's ruling on claims): each set point is its own claim, so
 * one program may write a column's feed and several of its set points, two boxes may hold different set points of one column,
 * and two on one set point conflict; a still's two claims stand as they were. The writes' clamps.
 */
class SetpointClaimsTest {
    private static final String DIM = "minecraft:overworld";
    private static final long COLUMN = 30, UNIT = 5;
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final Setpoints SET = new Setpoints(10, 10, 320, 2, 5e4, new double[0], new double[]{.3}, new double[]{-4e4, -2e4});
    private static final ControlOutput FEED = ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_FEED),
            REFLUX = ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_REFLUX),
            REBOILER = ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_REBOILER),
            PUMPAROUND_2 = ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_PUMPAROUND, 2);

    /** A running column's host, wired, offering its feed and its set points. */
    private static final class Column implements ProgramRun.Plant {
        public boolean wired(UUID panel, long host) { return true; }
        public Device device(long host) { return null; }
        public long columnLoop(long host) { return host == COLUMN ? UNIT : 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) {
            return host == COLUMN ? ControlOutputs.channels(host, null, false, true, false, false, new ControlOutputs.Sets(SET, false, false)) : List.of();
        }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public Scan.Regulator nativeLaw(UUID key, ControlSettings s, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) {
            throw new AssertionError("no run at Apply");
        }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    }

    /** A program writing a constant to each of {@code handles}, block {@code h<i>} the i-th. */
    private static ProgramFacts program(List<ControlOutput> handles) {
        var blocks = new ArrayList<Block>();
        var wires = new ArrayList<Wire>();
        var places = new HashMap<String, ProgramFacts.Place>();
        var named = new HashMap<String, ControlOutput>();
        for (int i = 0; i < handles.size(); i++) {
            blocks.add(new Block.Constant("k" + i, Dimension.NUMBER, 1 + i));
            blocks.add(new Block.Handle("h" + i, handles.get(i).id(), Block.Handle.Fail.HOLD, 0));
            wires.add(new Wire("k" + i, 0, "h" + i, 0));
            places.put("k" + i, new ProgramFacts.Place(0, 40 * i));
            places.put("h" + i, new ProgramFacts.Place(60, 40 * i));
            named.put("h" + i, handles.get(i));
        }
        return new ProgramFacts(true, new Program(blocks, wires), places, named);
    }

    private static ControlFacts.Panel box(UUID id, List<ControlOutput> handles) {
        var settings = new ControlSettings("", false, new UUID(0, 9), COLUMN, Sensor.Unit.KILOGRAM_PER_SECOND, 0, ControlSettings.Action.OUTLET, null);
        return new ControlFacts.Panel(id, DIM, BlockPos.ZERO, false, 5, settings, program(handles));
    }

    @Test
    void oneProgramWritesAColumnsFeedAndSeveralOfItsSetPoints() {
        assertNull(ProgramRun.refusal(new Column(), A, program(List.of(FEED, REFLUX, PUMPAROUND_2)), Map.of()),
                "the feed is the host's claim; the reflux and a pumparound each their own");
        assertThrows(IllegalArgumentException.class, () -> program(List.of(REFLUX, REFLUX)),
                "one set point written twice: the compile refuses it (HANDLE TWICE) before any claim; two handles on one claim "
                        + "(a valve's flow and pressure) stay OUTPUT WRITTEN TWICE (ProgramEditTest)");
    }

    @Test
    void twoBoxesOnDifferentSetPointsBothHoldAndOnOneConflict() {
        var top = box(A, List.of(REFLUX));
        var bottom = box(B, List.of(REBOILER));
        var counts = ControlService.claimCounts(List.of(top, bottom), Set.of(), host -> false);
        assertEquals(1, counts.get(ControlService.Claim.of(REFLUX)));
        assertEquals(1, counts.get(ControlService.Claim.of(REBOILER)));
        var second = box(B, List.of(REFLUX));
        assertEquals(2, ControlService.claimCounts(List.of(top, second), Set.of(), host -> false).get(ControlService.Claim.of(REFLUX)),
                "two boxes on the reflux: OUTPUT CONFLICT");
        assertNotEquals(ControlService.Claim.of(PUMPAROUND_2), ControlService.Claim.of(ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_PUMPAROUND, 1)),
                "each pumparound its own claim");
        assertEquals(new ControlService.Claim(COLUMN, null), ControlService.Claim.of(FEED), "the feed stays the host's claim");
    }

    @Test
    void aStillsTwoClaimsStandAsTheyWere() {
        assertEquals(new ControlService.Claim(7, ControlSettings.Action.INLET), ControlService.Claim.of(ControlOutput.of(7, ControlOutput.Kind.STILL_FIRING)));
        assertEquals(new ControlService.Claim(7, ControlSettings.Action.OUTLET), ControlService.Claim.of(ControlOutput.of(7, ControlOutput.Kind.STILL_REFLUX)));
        assertEquals(new ControlService.Claim(7, null), ControlService.Claim.of(ControlOutput.of(7, ControlOutput.Kind.VALVE_MASS_FLOW)));
        assertEquals(ControlService.Claim.of(ControlOutput.of(7, ControlOutput.Kind.VALVE_MASS_FLOW)),
                ControlService.Claim.of(ControlOutput.of(7, ControlOutput.Kind.VALVE_PRESSURE)), "a valve's flow and pressure share one claim");
    }

    /** 4.2: a set point's write, clamped to what its fact admits; a value it cannot take refused. */
    @Test
    void aSetPointsWriteIsClampedOrRefused() {
        assertEquals(new HandleWrite.Setpoint(UNIT, 0), write(REFLUX, -1, UNIT), "a reflux of 0 or more");
        assertEquals(new HandleWrite.Setpoint(UNIT, -3e4), write(PUMPAROUND_2, -3e4, UNIT), "a pumparound keeps its sign");
        assertThrows(IllegalArgumentException.class, () -> write(PUMPAROUND_2, 0, UNIT), "a pumparound of 0");
        assertThrows(IllegalArgumentException.class, () -> write(ControlOutput.of(COLUMN, ControlOutput.Kind.COLUMN_DRAW, 1), 0, UNIT), "a draw of 0");
        assertThrows(IllegalArgumentException.class, () -> write(REFLUX, Double.NaN, UNIT), "not finite: no order");
        assertThrows(IllegalArgumentException.class, () -> write(REFLUX, 2, 0), "no column");
        var run = ControlOutput.of(40, ControlOutput.Kind.CONVERTER_RUN);
        assertEquals(new HandleWrite.Value(1), write(run, .4, 0));
        assertEquals(new HandleWrite.Value(0), write(run, 0, 0));
        assertEquals(new HandleWrite.Value(1), write(ControlOutput.of(41, ControlOutput.Kind.DESALTER_RATIO), 1.5, 0), "a share of 0 to 1");
        assertEquals(new HandleWrite.Value(0), write(ControlOutput.of(41, ControlOutput.Kind.DESALTER_FEED), -2, 0));
        assertThrows(IllegalArgumentException.class, () -> write(ControlOutput.of(41, ControlOutput.Kind.DESALTER_PRESSURE), 0, 0));
    }

    private static HandleWrite write(ControlOutput output, double value, long unit) {
        return ControlLaw.write(output, value, output.dimension(), null, new UUID(0, 9), 1, unit).write();
    }
}
