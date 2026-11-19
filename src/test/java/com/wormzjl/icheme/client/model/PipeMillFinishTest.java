package com.wormzjl.icheme.client.model;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class PipeMillFinishTest {
    @Test
    void adjacentCellsShareTheirRimToneAcrossNegativeAndDistantChunkBorders() {
        for (int border : new int[]{-29_000_000, -32, 0, 32, 29_000_000}) {
            int fromLeft = PipeMillFinish.colour(0x80706050, (border - 1) + 1.0, 13.25, -2.5, false);
            int fromRight = PipeMillFinish.colour(0x80706050, border + 0.0, 13.25, -2.5, false);
            assertEquals(fromLeft, fromRight);
            assertEquals(0x80, fromLeft >>> 24);
            assertEquals(fromLeft, PipeMillFinish.colour(0x80706050, border + 1e-9, 13.25, -2.5, false));
        }
    }

    @Test
    void successivePipeBlocksAndParallelLanesHaveTheirOwnToneAndPaintGrainIsQuieter() {
        int base = 0xff808080;
        var tones = new HashSet<Integer>();
        int differingLanes = 0, bareRange = 0, paintRange = 0;
        for (int x = -16; x < 16; x++) {
            int bare = PipeMillFinish.colour(base, x + .5, 8.25, 1.5, false);
            int painted = PipeMillFinish.colour(base, x + .5, 8.25, 1.5, true);
            int nextLane = PipeMillFinish.colour(base, x + .5, 8.25, 1.875, false);
            tones.add(bare);
            if (bare != nextLane) differingLanes++;
            bareRange = Math.max(bareRange, Math.abs((bare & 255) - 128));
            paintRange = Math.max(paintRange, Math.abs((painted & 255) - 128));
        }
        assertTrue(tones.size() >= 8);
        assertTrue(differingLanes >= 16);
        assertTrue(bareRange <= 18 && paintRange < bareRange / 2);
    }
}
