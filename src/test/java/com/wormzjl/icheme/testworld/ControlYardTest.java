package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

/** The control yard's place rule on made boxes, its layout and its signs (batch 2026-12-01-control-system, brief 21, step 1). */
final class ControlYardTest {
    private static final BlockPos SPAWN = new BlockPos(100, -60, 200);

    /** The plant's box as the world builds it: its north edge 4 blocks south of the spawn; the simulator 2 east and 2 south. */
    private static ControlYard.Box plant(int northEdge) {
        return new ControlYard.Box(40, -60, northEdge, 160, -30, northEdge + 60);
    }

    @Test
    void theYardStandsNorthOfTheSpawnWhereNothingMeetsIt() {
        var layout = ControlYard.place(SPAWN, ControlYard.meets(plant(SPAWN.getZ() + 4), SPAWN.offset(2, 0, 2)));
        assertEquals(0, layout.shift());
        assertEquals(new BlockPos(100, -60, 196), layout.station());
        assertEquals(new BlockPos(101, -60, 196), layout.displayGuide());
        assertTrue(layout.yard().contains(layout.displayGuide()));
        assertEquals(new BlockPos(100, -60, 197), layout.operator());
        assertEquals(new BlockPos(97, -56, 190), layout.wall(), "the main wall's origin: its west end, 10 north of the spawn, on its base");
        assertTrue(layout.yard().z1() < SPAWN.getZ(), "the yard stays north of the spawn");
    }

    @Test
    void aPlantThatReachesTheYardMovesTheWholeYardNorth() {
        var plain = ControlYard.at(SPAWN, 0);
        // The plant's north edge 2 blocks into the yard's south row.
        var layout = ControlYard.place(SPAWN, ControlYard.meets(plant(plain.yard().z1() - 2), SPAWN.offset(2, 0, 2)));
        assertEquals(4, layout.shift(), "two blocks of overlap, one of margin, and the edge itself");
        assertFalse(layout.yard().grown(1).intersects(plant(plain.yard().z1() - 2)));
        // The whole yard moved by the same blocks: every part keeps its place against the station.
        for (var e : ControlYard.Example.values()) {
            assertEquals(plain.pad(e).box().z0() - 4, layout.pad(e).box().z0());
            assertEquals(plain.pad(e).box().x0(), layout.pad(e).box().x0());
        }
        assertEquals(plain.wall().north(4), layout.wall());
        assertEquals(plain.station().north(4), layout.station());
    }

    @Test
    void aSimulatorInTheYardMovesItNorthToo() {
        var plain = ControlYard.at(SPAWN, 0);
        var inside = plain.pad(ControlYard.Example.RATIO).at(3, 0, 5);
        var layout = ControlYard.place(SPAWN, ControlYard.meets(plant(SPAWN.getZ() + 4), inside));
        assertFalse(layout.yard().grown(1).contains(inside));
        assertTrue(layout.shift() > 0);
        assertTrue(ControlYard.at(SPAWN, layout.shift() - 1).yard().grown(1).contains(inside), "the least move that clears it: one block less still meets it");
    }

    @Test
    void aYardWithNoFreePlaceIsRefused() {
        assertThrows(IllegalStateException.class, () -> ControlYard.place(SPAWN, yard -> true));
    }

    @Test
    void thePadsStandInOneRowFourOnEachSideOfTheWallThreeBlocksApart() {
        var layout = ControlYard.at(SPAWN, 0);
        int wallWest = layout.wall().getX(), wallEast = wallWest + ControlYard.WALL_COLUMNS - 1;
        var cells = new HashSet<Long>();
        for (var e : ControlYard.Example.values()) {
            var box = layout.pad(e).box();
            assertEquals(ControlYard.PAD_WIDTH, box.x1() - box.x0() + 1);
            assertEquals(ControlYard.PAD_DEPTH, box.z1() - box.z0() + 1);
            assertEquals(layout.wall().getZ(), box.z1(), e + ": the pad's front on the wall's line");
            int gap = e.east ? box.x0() - wallEast - 1 - e.slot * (ControlYard.PAD_WIDTH + ControlYard.GAP)
                    : wallWest - box.x1() - 1 - e.slot * (ControlYard.PAD_WIDTH + ControlYard.GAP);
            assertEquals(ControlYard.GAP, gap, e + ": three blocks from its neighbour");
            for (int x = box.x0(); x <= box.x1(); x++) for (int z = box.z0(); z <= box.z1(); z++) assertTrue(cells.add(BlockPos.asLong(x, 0, z)), e + " overlaps a pad");
            var pad = layout.pad(e);
            assertTrue(box.contains(pad.sign()) && box.contains(pad.station()) && box.contains(pad.operator()) && box.contains(pad.wall()));
            assertEquals(box.z1(), pad.operator().getZ(), e + ": the operator at the pad's south edge");
        }
        // West of the wall outward: 1, 2, 3, 8; east: 4, 5, 6, 7.
        assertTrue(layout.pad(ControlYard.Example.LEVEL_HOLD).box().x0() > layout.pad(ControlYard.Example.PRESSURE_HOLD).box().x0());
        assertTrue(layout.pad(ControlYard.Example.HIGH_LEVEL_CUTOFF).box().x0() > layout.pad(ControlYard.Example.FILL_AND_DRAIN).box().x0());
        assertTrue(layout.pad(ControlYard.Example.RATIO).box().x0() < layout.pad(ControlYard.Example.FILTER_CHANGEOVER).box().x0());
    }

    @Test
    void everySignLineFitsTheSign() {
        for (var e : ControlYard.Example.values()) {
            var lines = e.sign();
            assertTrue(lines.size() <= 4, e + ": a sign has four lines");
            for (var line : lines) assertTrue(ControlYard.signWidth(line) <= ControlYard.SIGN_WIDTH, e + ": \"" + line + "\" is " + ControlYard.signWidth(line) + " px");
            for (var line : e.hints) assertTrue(line.length() <= ControlYard.SIGN_CHARACTERS, e + ": \"" + line + "\"");
            assertTrue(e.title.length() <= 32, e + ": a wall's title");
        }
        assertTrue(ControlYard.DISPLAY_GUIDE.size() <= 4, "the pairing guide: a sign has four lines");
        for (var line : ControlYard.DISPLAY_GUIDE) {
            assertTrue(line.length() <= ControlYard.SIGN_CHARACTERS, line);
            assertTrue(ControlYard.signWidth(line) <= ControlYard.SIGN_WIDTH, line);
        }
        // The brief's measures: "High-level cutoff" fits on one line, "Filter changeover" does not.
        assertEquals(86, ControlYard.signWidth("High-level cutoff"));
        assertTrue(ControlYard.signWidth("Filter changeover") > ControlYard.SIGN_WIDTH);
    }
}
