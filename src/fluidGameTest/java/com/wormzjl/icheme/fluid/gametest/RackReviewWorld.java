package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroDieselRig;
import com.wormzjl.icheme.testworld.HydroUnitRig;
import com.wormzjl.icheme.testworld.HydrogenRig;
import com.wormzjl.icheme.testworld.SourWaterRig;
import com.wormzjl.icheme.testworld.TreatingRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The reaction test world's units beside their pipe racks (batch 2026-12-25-amine-absorption, {@code TEST_WORLD_LAYOUT_PLAN.md}, step L3), each alone on clear ground: it stands, its lines join by their racks'
 * lanes, its controls are cabled; nothing is set. The world itself builds the row until every unit stands so.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class RackReviewWorld {
    private RackReviewWorld() {}

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u800")
    public static void theHydrogenUnitStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u800", HydrogenRig::racked, HydrogenRig::build);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u700")
    public static void theSourWaterUnitStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u700", SourWaterRig::racked, SourWaterRig::build);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u600")
    public static void theAmineUnitStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u600", TreatingRig::racked, TreatingRig::build);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u300")
    public static void theDieselUnitStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u300", HydroDieselRig::racked, HydroDieselRig::build);
    }

    private static <R extends HydroUnitRig> void joins(GameTestHelper helper, String batch, BiFunction<ServerLevel, BlockPos, R> unit, Consumer<R> build) {
        if (!ReviewBatch.skipped(helper, batch)) UnitRun.joins(helper, () -> {
            var rig = clear(helper, unit);
            build.accept(rig);
            return rig;
        });
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld} finds it: a rig places nothing until it is built. */
    private static <R extends HydroUnitRig> R clear(GameTestHelper helper, BiFunction<ServerLevel, BlockPos, R> unit) {
        var level = helper.getLevel();
        var from = helper.absolutePos(new BlockPos(48, 0, -80));
        for (int k = 0; k <= 16; k++) {
            var at = from.north(96 * k);
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            var rig = unit.apply(level, at.atY(ground));
            if (CrudeUnitPlant.clear(level, rig.plant.low, rig.plant.high, ground)) return rig;
        }
        throw new IllegalStateException("No clear ground for the unit north of " + from.toShortString());
    }
}
