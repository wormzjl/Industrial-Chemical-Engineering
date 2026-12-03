package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The control yard's example plans (batch 2026-12-01-control-system, brief 21): the vessels' volumes, and each plan's cells
 * on its pad: inside the pad, one block a cell, clear of the sign, the station, the operator's spot, the box, the wall and its
 * base, and of the sockets' cells behind the station, the box and the wall; nothing raised west of x 4 (the operator's view of
 * the wall) and nothing in the walkway from the operator's spot to the wall; every line a chain of pipes from its nozzle or tee to its ends, no pipe beside another line's but at a tee, every
 * fitting on a straight pipe.
 */
final class ControlExamplesTest {
    @Test
    void theVesselsHoldTheBriefsVolumes() {
        assertEquals(1.047, ControlExamples.TANK.volume(), .005, "the tank of examples 1, 3, 6 and 8: the smallest at or above 1 m³");
        assertEquals(4.42, ControlExamples.STANDING.volume(), .05, "example 2's standing drum, about 4 m³");
    }

    /**
     * The pad's own blocks: the station (two high) at the south-west corner, the sign beside it, the operator's spot (two high,
     * kept clear), the wall (4 by 2) on its base along the north edge, each plan's box and beacon; and the cells kept free for
     * the cables: behind the station, east of the box (its socket), the base's lowest cell under the wall's origin and the cells
     * behind that origin down to the ground.
     */
    private static Map<BlockPos, String> fixed(ControlExamples.Plan plan) {
        var out = new HashMap<BlockPos, String>();
        int front = ControlYard.PAD_DEPTH - 1;
        out.put(new BlockPos(0, 0, front), "station");
        out.put(new BlockPos(0, 1, front), "station");
        out.put(new BlockPos(0, 0, front - 1), "station socket");
        out.put(new BlockPos(1, 0, front), "sign");
        out.put(new BlockPos(2, 0, front), "operator");
        out.put(new BlockPos(2, 1, front), "operator");
        for (int c = 0; c < ControlYard.PAD_WALL_COLUMNS; c++)
            for (int r = 0; r < ControlYard.PAD_WALL_BASE + ControlYard.PAD_WALL_ROWS; r++)
                out.put(new BlockPos(c, r, 1), c == 0 && r == 0 ? "wall cable" : r < ControlYard.PAD_WALL_BASE ? "wall base" : "wall");
        for (int r = 0; r <= ControlYard.PAD_WALL_BASE; r++) out.put(new BlockPos(0, r, 0), "wall socket");
        if (plan.box() != null) {
            out.put(plan.box(), "box");
            out.put(plan.box().east(), "box socket");
        }
        if (plan.beacon() != null) out.put(plan.beacon(), "beacon");
        return out;
    }

    /**
     * Nothing raised west of x 4: the operator at (2, 11) sees the wall over the ground's row only; and nothing in the walkway
     * (x 0 to 3, z 2 to 10, below 3 blocks), so the operator walks to the wall.
     */
    private static void inView(ControlYard.Example e, String what, BlockPos p) {
        assertFalse(p.getY() >= 1 && p.getX() < 4, e + ": " + what + " stands in the operator's view at " + p);
        assertFalse(ControlExamples.walkway(p), e + ": " + what + " stands in the walkway at " + p);
    }

    @Test
    void theWalkwayIsTheWestStripBetweenTheOperatorAndTheWall() {
        assertTrue(ControlExamples.walkway(new BlockPos(0, 0, 10)) && ControlExamples.walkway(new BlockPos(3, 2, 2)));
        assertFalse(ControlExamples.walkway(new BlockPos(4, 0, 6)), "the rig's first column");
        assertFalse(ControlExamples.walkway(new BlockPos(2, 0, 11)), "the operator's spot");
        assertFalse(ControlExamples.walkway(new BlockPos(1, 0, 1)), "the wall's base");
        assertFalse(ControlExamples.walkway(new BlockPos(1, 3, 6)), "three blocks up");
    }

    private static boolean inside(BlockPos p) {
        return p.getX() >= 0 && p.getX() < ControlYard.PAD_WIDTH && p.getZ() >= 0 && p.getZ() < ControlYard.PAD_DEPTH && p.getY() >= 0 && p.getY() <= ControlYard.HEIGHT;
    }

    private static boolean beside(BlockPos a, BlockPos b) {
        return a.distManhattan(b) == 1;
    }

    @Test
    void everyPlanFitsItsPad() {
        int plans = 0;
        for (var e : ControlYard.Example.values()) {
            var plan = ControlExamples.plan(e);
            if (plan == null) continue;
            plans++;
            var taken = fixed(plan);
            var pipeLine = new HashMap<BlockPos, String>();
            var ends = new HashMap<BlockPos, String>();
            for (var u : plan.units())
                for (var c : u.cells()) {
                    assertTrue(inside(c), e + ": " + u.name() + " leaves the pad at " + c);
                    inView(e, u.name(), c);
                    assertNull(taken.put(c, u.name()), e + ": " + u.name() + " meets another block at " + c);
                }
            for (var line : plan.lines()) {
                var pipes = line.pipes();
                for (int i = 0; i < pipes.size(); i++) {
                    var p = pipes.get(i);
                    assertTrue(inside(p), e + ": line " + line.name() + " leaves the pad at " + p);
                    inView(e, "line " + line.name(), p);
                    assertNull(taken.put(p, line.name()), e + ": line " + line.name() + " meets another block at " + p);
                    pipeLine.put(p, line.name());
                    if (i > 0) assertTrue(beside(pipes.get(i - 1), p), e + ": line " + line.name() + " breaks at " + p);
                    for (int j = 0; j < i - 1; j++) assertFalse(beside(pipes.get(j), p), e + ": line " + line.name() + " touches itself at " + p);
                }
                for (var end : new ControlExamples.End[] {line.start(), line.finish()}) {
                    if (end == null) continue;
                    assertTrue(inside(end.at()), e + ": the end of " + line.name() + " leaves the pad");
                    inView(e, "the end of " + line.name(), end.at());
                    assertNull(taken.put(end.at(), line.name() + " end"), e + ": the end of " + line.name() + " meets another block at " + end.at());
                    ends.put(end.at(), line.name());
                }
                if (line.start() != null) assertTrue(beside(line.start().at(), pipes.getFirst()), e + ": " + line.name() + "'s start");
                if (line.finish() != null) assertTrue(beside(line.finish().at(), pipes.getLast()), e + ": " + line.name() + "'s finish");
            }
            Set<BlockPos> joins = new HashSet<>(plan.joins());
            for (var a : pipeLine.entrySet())
                for (var d : Direction.values()) {
                    var n = a.getKey().relative(d);
                    var other = pipeLine.get(n);
                    if (other != null && !other.equals(a.getValue()))
                        assertTrue(joins.contains(a.getKey()) || joins.contains(n), e + ": " + a.getValue() + " at " + a.getKey() + " touches " + other + " at " + n);
                    var end = ends.get(n);
                    if (end != null && !end.equals(a.getValue())) fail(e + ": " + a.getValue() + " at " + a.getKey() + " touches the end of " + end);
                }
            for (var f : plan.fittings()) {
                var line = plan.lines().stream().filter(l -> l.pipes().contains(f.at())).findFirst().orElseThrow(() -> new AssertionError(e + ": " + f.name() + " on no line"));
                int i = line.pipes().indexOf(f.at());
                var before = i > 0 ? line.pipes().get(i - 1) : null;
                var after = i + 1 < line.pipes().size() ? line.pipes().get(i + 1) : null;
                if (before == null || after == null) {
                    var end = before == null ? line.start() : line.finish();
                    assertNotNull(end, e + ": " + f.name() + " at a line's open end");
                    if (before == null) before = end.at();
                    else after = end.at();
                }
                assertEquals(f.at().subtract(before), after.subtract(f.at()), e + ": " + f.name() + " is not on a straight pipe");
                var flow = after.subtract(f.at());
                var along = Direction.fromDelta(flow.getX(), flow.getY(), flow.getZ());
                assertTrue(f.outlet() == along || f.outlet() == along.getOpposite(), e + ": " + f.name() + "'s outlet is off its line");
            }
            for (var p : plan.probes()) if (p.at() != null) assertTrue(pipeLine.containsKey(p.at()), e + ": probe " + p.name() + " on no pipe");
        }
        assertTrue(plans > 0, "no plan checked");
    }
}
