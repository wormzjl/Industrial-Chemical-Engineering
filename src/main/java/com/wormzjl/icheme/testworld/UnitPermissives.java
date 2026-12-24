package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Block.Compare;
import com.wormzjl.icheme.science.control.Block.Handle;
import com.wormzjl.icheme.science.control.Block.Timer;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Wire;

import java.util.List;
import java.util.UUID;

/**
 * The programs of the column test world's controller boxes (batch 2026-12-23-test-world-hydroprocessing, CONTROL_SCHEME.md): one box a
 * drive, let go by itself, the drive standing where its reading is bad, and an alarm that says what the box did. An alarm on a low
 * reading sounds only once the reading has been good, so none stands through a start.
 */
public final class UnitPermissives {
    private UnitPermissives() {}

    /** The basin levels, percent of its operating level, the circulation pump runs above and stops below: the water at the pump's eye. */
    public static final double BASIN_RUNS = 60, BASIN_STOPS = 50;
    /** The share of its design flow under which a pump passes nothing; the process times, s, it runs so before it stops, and stands before it tries again. */
    public static final double NO_FLOW = .1, STILL = 120, RESTS = 300;
    /** The desalter's temperatures, K: warm above the one, 110 °C, the least its crude settles well at; cold below the other, 105 °C. */
    public static final double WARM = 383.15, COLD = 378.15;
    /** The alarms' texts. */
    public static final String BASIN_LOW = "CIRCULATION OFF: BASIN LOW", PUMP_STILL = "PUMP OFF: NO FLOW", DESALTER_COLD = "DESALTER COLD";

    /** Drive {@code driver} runs while the level {@code level} stands: on above {@link #BASIN_RUNS} %, off below {@link #BASIN_STOPS} %. */
    public static ProgramDraft basin(UUID level, long driver) {
        var out = ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN);
        var draft = new ProgramDraft(true, List.of(
                node(new Block.Tag("level", level, Dimension.LEVEL_SHARE), 0, 20),
                node(new Block.Constant("low", Dimension.LEVEL_SHARE, (BASIN_RUNS + BASIN_STOPS) / 2), 0, 70),
                node(new Compare("stands", Compare.Mode.ABOVE, (BASIN_RUNS - BASIN_STOPS) / 2, false), 120, 30),
                new ProgramDraft.Node(new Handle("pump", out.id(), Handle.Fail.VALUE, 0), 340, 0, out)),
                List.of(new Wire("level", 0, "stands", 0), new Wire("low", 0, "stands", 1), new Wire("stands", 0, "pump", 0)));
        return lost(draft, "stands", "low", BASIN_LOW);
    }

    /**
     * Drive {@code driver} stands for {@link #RESTS} after its pump, whose flow is {@code flow}, passed less than {@code least} kg/s for {@link #STILL} of
     * running, then tries again: a pump against a shut line heats and wears, and a pump that stands cannot see the line open.
     */
    public static ProgramDraft noFlow(UUID flow, double least, long driver) {
        if (!(least > 0)) throw new IllegalArgumentException("No flow: " + least);
        var out = ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN);
        return new ProgramDraft(true, List.of(
                node(new Block.Tag("flow", flow, Dimension.MASS_FLOW), 0, 20),
                node(new Block.Constant("least", Dimension.MASS_FLOW, least), 0, 70),
                node(new Compare("still", Compare.Mode.BELOW, 0, false), 110, 30),
                node(new Block.And("idle"), 220, 40),
                node(new Timer("short", Timer.Mode.ON_DELAY, STILL), 330, 40),
                node(new Block.Latch("held"), 440, 50),
                node(new Timer("rested", Timer.Mode.ON_DELAY, RESTS), 330, 110),
                node(new Block.Not("runs"), 550, 40),
                // On at any flow, and bad without a reading: the pump then stands.
                node(new Compare("reads", Compare.Mode.ABOVE, 0, true), 550, 0),
                node(new Block.And("on"), 660, 20),
                new ProgramDraft.Node(new Handle("pump", out.id(), Handle.Fail.VALUE, 0), 770, 20, out),
                node(new Block.Alarm("alarm", 2, PUMP_STILL), 770, 80)),
                List.of(new Wire("flow", 0, "still", 0), new Wire("least", 0, "still", 1), new Wire("still", 0, "idle", 0), new Wire("runs", 0, "idle", 1),
                        new Wire("idle", 0, "short", 0), new Wire("short", 0, "held", 0), new Wire("held", 0, "rested", 0), new Wire("rested", 0, "held", 1),
                        new Wire("held", 0, "runs", 0), new Wire("held", 0, "alarm", 0),
                        new Wire("flow", 0, "reads", 0), new Wire("flow", 0, "reads", 1), new Wire("reads", 0, "on", 0), new Wire("runs", 0, "on", 1), new Wire("on", 0, "pump", 0)));
    }

    /** The desalter's temperature {@code temperature} fallen below {@link #COLD} after it was above {@link #WARM}: cold crude settles badly and sends its wash water on. */
    public static ProgramDraft desalter(UUID temperature) {
        var draft = new ProgramDraft(true, List.of(
                node(new Block.Tag("temperature", temperature, Dimension.TEMPERATURE), 0, 20),
                node(new Block.Constant("limit", Dimension.TEMPERATURE, (WARM + COLD) / 2), 0, 70),
                node(new Compare("warm", Compare.Mode.ABOVE, (WARM - COLD) / 2, false), 120, 30)),
                List.of(new Wire("temperature", 0, "warm", 0), new Wire("limit", 0, "warm", 1)));
        return lost(draft, "warm", "limit", DESALTER_COLD);
    }

    /** {@code draft} with the alarm {@code text} while its state {@code good} is off after it has been on once; {@code limit}, a constant of it, is never above itself: nothing resets the memory. */
    private static ProgramDraft lost(ProgramDraft draft, String good, String limit, String text) {
        draft = ControlExamples.with(draft, new Compare("never", Compare.Mode.ABOVE, 0, false), 120, 130, new Wire(limit, 0, "never", 0), new Wire(limit, 0, "never", 1));
        draft = ControlExamples.with(draft, new Block.Latch("been"), 230, 110, new Wire(good, 0, "been", 0), new Wire("never", 0, "been", 1));
        draft = ControlExamples.with(draft, new Block.Not("gone"), 230, 60, new Wire(good, 0, "gone", 0));
        draft = ControlExamples.with(draft, new Block.And("lost"), 340, 80, new Wire("been", 0, "lost", 0), new Wire("gone", 0, "lost", 1));
        return ControlExamples.with(draft, new Block.Alarm("alarm", 2, text), 450, 80, new Wire("lost", 0, "alarm", 0));
    }

    private static ProgramDraft.Node node(Block block, int x, int y) {
        return new ProgramDraft.Node(block, x, y, null);
    }
}
