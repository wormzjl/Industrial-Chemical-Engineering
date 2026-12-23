package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroCrackerRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * U-500, the two-stage hydrocracker, as a world to look at and run by hand (batch 2026-12-23-test-world-hydroprocessing, P6), as
 * {@link HydroReviewWorld}'s units: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HydroCrackerReviewWorld {
    private HydroCrackerReviewWorld() {}

    /** Ticks a build's step may take: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;

    /** The whole unit built and joined, its controls cabled and set, its reactors loaded; nothing started. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-rig")
    public static void theCrackerJoins(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-cracker-rig")) return;
        String[] failure = {null};
        HydroCrackerRig[] rig = {null};
        int[] ticks = {0};
        try {
            rig[0] = rig(helper, true);
            rig[0].build();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_cracker build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                if (rig[0].ready()) return;
                if (++ticks[0] > BUILD_PATIENCE) failure[0] = "still waiting for " + rig[0].missing();
            } catch (RuntimeException e) {
                failure[0] = e.getMessage();
                IChemE.LOGGER.error("hydro_cracker step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the plant");
        }).thenExecute(() -> {
            if (failure[0] == null) try {
                failure[0] = rig[0].unjoined();
                // Every loop's settings and both catalysts: what a refusal would else show late in a start.
                rig[0].controls();
                rig[0].cascades(false);
                rig[0].driveLevels(false);
                rig[0].arm(true);
                rig[0].arm(false);
                rig[0].boundaries();
                rig[0].fill();
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("hydro_cracker settings failed", e);
            }
            IChemE.LOGGER.info("hydro_cracker rig ticks={} column={} structures={} units={} lines={} valves={} pipes={} box={} steps={} failure={}", ticks[0], rig[0] == null || rig[0].plant.column == null ? "none" : rig[0].plant.column.shape().kind() + " " + com.wormzjl.icheme.science.equipment.ShapeRasterizer.layout(rig[0].plant.column.shape()).shell().stream().mapToInt(c -> c.y()).max().orElse(0) + " m", rig[0] == null ? 0 : rig[0].plant.structures.size(), rig[0] == null ? 0 : rig[0].units.size(), rig[0] == null ? 0 : rig[0].lines.size(),
                    rig[0] == null ? 0 : rig[0].valves.size(), rig[0] == null ? 0 : rig[0].plant.devices.size(), rig[0] == null ? "" : rig[0].footprint(), rig[0] == null ? 0 : rig[0].steps().size(), failure[0]);
            if (rig[0] != null) rig[0].plant.release();
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld#rig(GameTestHelper, boolean)} finds it. */
    static HydroCrackerRig rig(GameTestHelper helper, boolean column) {
        var level = helper.getLevel();
        BlockPos below = HydroCrackerRig.BELOW, above = HydroCrackerRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return HydroCrackerRig.of(level, new BlockPos(at.getX(), ground, at.getZ()), column, List.of(), List.of());
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}
