package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroDieselRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The reaction test world's units as worlds to look at and run by hand (batch 2026-12-23-test-world-hydroprocessing, P4r), as
 * {@link ColumnOperationReviewWorld}'s: {@code runReviewWorldServer -PreviewBatch=<batch>} leaves the world in
 * {@code run/review-world/world}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HydroReviewWorld {
    private HydroReviewWorld() {}

    /** Ticks a build's step may take: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;

    /** U-300 with its stripper, built and joined and its controls cabled, nothing started. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-rig")
    public static void theDieselUnitJoins(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-rig")) return;
        joins(helper, true);
    }

    /** The high-pressure loop alone, the same way. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-rig")
    public static void theDieselLoopJoins(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-rig")) return;
        joins(helper, false);
    }

    private static void joins(GameTestHelper helper, boolean stripper) {
        String[] failure = {null};
        HydroDieselRig[] rig = {null};
        int[] ticks = {0};
        try {
            rig[0] = rig(helper, stripper);
            rig[0].build();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_review build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                if (rig[0].ready()) return;
                if (++ticks[0] > BUILD_PATIENCE) failure[0] = "still waiting for " + rig[0].missing();
            } catch (RuntimeException e) {
                failure[0] = e.getMessage();
                IChemE.LOGGER.error("hydro_review step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the plant");
        }).thenExecute(() -> {
            if (failure[0] == null) failure[0] = rig[0].unjoined();
            IChemE.LOGGER.info("hydro_review rig stripper={} ticks={} units={} lines={} valves={} pipes={} failure={}", stripper, ticks[0], rig[0] == null ? 0 : rig[0].units.size(), rig[0] == null ? 0 : rig[0].lines.size(),
                    rig[0] == null ? 0 : rig[0].valves.size(), rig[0] == null ? 0 : rig[0].plant.devices.size(), failure[0]);
            if (rig[0] != null) rig[0].plant.release();
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /** The unit on clear ground north of the test's own structure block, as {@link ColumnOperationReviewWorld#rig(GameTestHelper)} finds it. */
    static HydroDieselRig rig(GameTestHelper helper, boolean stripper) {
        var level = helper.getLevel();
        BlockPos below = HydroDieselRig.BELOW, above = HydroDieselRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return HydroDieselRig.of(level, new BlockPos(at.getX(), ground, at.getZ()), stripper);
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}
