package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.model.PipeRackModel;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PipeReflectionIndexTest {
    private static final RackGeometry.Rack RACK = new RackGeometry.Rack(Direction.NORTH.ordinal(), RackGeometry.STRAIGHT);
    private static final int ARMS = (1 << Direction.NORTH.ordinal()) | (1 << Direction.SOUTH.ordinal());
    private static final RackGeometry.Lane LANE = new RackGeometry.Lane(0, 1, ARMS, 0, 8);

    @Test
    void onlyModelChangesInvalidateTheAffectedRegion() {
        var cells = new PipeReflectionIndex.LevelCells();
        var west = cell(-1, false, 0);
        var east = cell(0, false, 0);
        var westOwner = new Object();
        var eastOwner = new Object();
        cells.put(westOwner, west);
        cells.put(eastOwner, east);
        long westId = id(west.pos());
        long eastId = id(east.pos());
        assertNotEquals(westId, eastId);
        var westRegion = cells.region(westId);
        var eastRegion = cells.region(eastId);
        assertEquals(List.of(west), westRegion.cells());
        assertEquals(List.of(east), eastRegion.cells());

        long revision = cells.revision();
        cells.put(westOwner, cell(-1, false, 0));
        assertEquals(revision, cells.revision());
        assertSame(westRegion, cells.region(westId));

        var newSpool = cell(-1, true, 0);
        cells.put(westOwner, newSpool);
        var spoolRegion = cells.region(westId);
        assertEquals(revision + 1, cells.revision());
        assertNotSame(westRegion, spoolRegion);
        assertEquals(List.of(newSpool), spoolRegion.cells());

        var paintedBody = cell(-1, true, 1 << Paint.BODY);
        cells.put(westOwner, paintedBody);
        var paintedBodyRegion = cells.region(westId);
        assertEquals(revision + 2, cells.revision());
        assertNotSame(spoolRegion, paintedBodyRegion);

        var paintedFlange = cell(-1, true, (1 << Paint.BODY) | (1 << Paint.STRUCTURE));
        cells.put(westOwner, paintedFlange);
        assertEquals(revision + 3, cells.revision());
        assertNotSame(paintedBodyRegion, cells.region(westId));
        assertEquals(List.of(paintedFlange), cells.region(westId).cells());
        assertSame(eastRegion, cells.region(eastId));
    }

    @Test
    void replacementKeepsOwnershipAndUnloadingOneLevelLeavesTheOtherAlone() {
        var firstLevel = new PipeReflectionIndex.LevelCells();
        var secondLevel = new PipeReflectionIndex.LevelCells();
        var first = cell(32, true, 0);
        var otherLevel = cell(32, false, 0);
        var oldOwner = new Object();
        var replacement = new Object();
        var otherLevelOwner = new Object();
        firstLevel.put(oldOwner, first);
        secondLevel.put(otherLevelOwner, otherLevel);
        long id = id(first.pos());
        var firstRegion = firstLevel.region(id);
        var otherLevelRegion = secondLevel.region(id);
        long revision = firstLevel.revision();

        firstLevel.put(replacement, first);
        firstLevel.remove(oldOwner, first.pos());
        assertEquals(revision, firstLevel.revision());
        assertSame(firstRegion, firstLevel.region(id));

        firstLevel.remove(replacement, first.pos());
        firstLevel.remove(replacement, first.pos());
        assertEquals(revision + 1, firstLevel.revision());
        assertNull(firstLevel.region(id));
        assertSame(otherLevelRegion, secondLevel.region(id));

        firstLevel.put(replacement, first);
        assertEquals(revision + 2, firstLevel.revision());
        assertEquals(List.of(first), firstLevel.region(id).cells());
    }

    private static PipeReflectionIndex.Cell cell(int x, boolean spool, int painted) {
        return new PipeReflectionIndex.Cell(new BlockPos(x, 64, 0), List.of(new PipeRackModel.LineLook(RACK, LANE, spool, painted)));
    }

    private static long id(BlockPos pos) {
        return ReflectionMesh.region(pos.getX(), pos.getZ());
    }
}
