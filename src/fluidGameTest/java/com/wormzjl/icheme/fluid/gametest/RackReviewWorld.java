package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroCrackerRig;
import com.wormzjl.icheme.testworld.HydroDieselRig;
import com.wormzjl.icheme.testworld.HydroResidueRig;
import com.wormzjl.icheme.testworld.HydroUnitRig;
import com.wormzjl.icheme.testworld.HydrogenRig;
import com.wormzjl.icheme.testworld.ReactionTestWorld;
import com.wormzjl.icheme.testworld.RefineryWorld;
import com.wormzjl.icheme.testworld.SourWaterRig;
import com.wormzjl.icheme.testworld.TreatingRig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u400")
    public static void theResidueUnitStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u400", (level, limit) -> HydroResidueRig.racked(level, limit, List.of()), HydroResidueRig::build);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-rack-u500")
    public static void theCrackerStandsBesideItsRack(GameTestHelper helper) {
        joins(helper, "review-rack-u500", (level, limit) -> HydroCrackerRig.racked(level, limit, List.of(), List.of()), HydroCrackerRig::build);
    }

    /** The check valves that part the units: one on each of the 19 lines between them, and U-800's own ahead of what it buys. */
    private static final int BOUNDARIES = 20;

    /** Every unit by its rack on the refinery plot, with its roads, the main rack, the lines between them and the control room, cabled; nothing is set. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-refinery")
    public static void theUnitsStandOnTheirPlot(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-refinery")) return;
        String[] failure = {null};
        RefineryWorld[] world = {null};
        int[] ticks = {0};
        var fitted = new HashSet<ReactionTestWorld.Built<?>>();
        try {
            world[0] = RefineryWorld.build(helper.getLevel(), spawn(helper), ReactionTestWorld.UNITS);
            if (world[0].units.size() < ReactionTestWorld.UNITS.size()) failure[0] = "only " + world[0].units.stream().map(u -> u.unit.name()).toList() + " built (refinery_world lines in the log)";
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("refinery_review build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                for (var unit : world[0].units) if (!fitted.contains(unit) && unit.rig.ready()) {
                    fitted.add(unit);
                    ReactionTestWorld.cable(unit);
                }
                if (world[0].units.stream().allMatch(u -> u.cabled() && fitted.contains(u))) return;
                if (++ticks[0] > UnitRun.BUILD_PATIENCE) failure[0] = "still waiting for " + world[0].units.stream().filter(u -> !u.cabled() || !fitted.contains(u))
                        .map(u -> u.unit.name() + (fitted.contains(u) ? "'s Control station" : ": " + u.rig.missing())).toList();
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("refinery_review step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else {
                world[0].unjoined().forEach((where, what) -> wrong.add(where + ": " + what));
                var marks = world[0].boundaries();
                if (marks.size() != BOUNDARIES) wrong.add(marks.size() + " unit boundaries of " + BOUNDARIES);
                marks.forEach((valve, marked) -> {
                    if (!marked) wrong.add(valve + " bears no unit boundary mark");
                });
            }
            if (world[0] != null) {
                for (var unit : world[0].units) {
                    UnitRun.pieces(unit.rig);
                    IChemE.LOGGER.info("refinery_review unit={} ticks={} sockets={} unbound={}", unit.unit.name(), ticks[0], unit.sockets(), unit.unbound());
                    unit.rig.plant.release();
                }
                world[0].release();
            }
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** The plot's spawn, its ground clear north of the test's own structure block. */
    static BlockPos spawn(GameTestHelper helper) {
        var level = helper.getLevel();
        var plot = RefineryWorld.ground(BlockPos.ZERO);
        var corner = helper.absolutePos(new BlockPos(-plot.x0() + 48, 0, -plot.z1() - 22));
        for (int k = 0; k <= 4; k++) {
            var at = corner.north(k * (plot.z1() - plot.z0() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(plot.low()), at.offset(plot.high()), ground)) return at.atY(ground);
        }
        throw new IllegalStateException("No clear ground for the plot north of " + corner.toShortString());
    }

    private static <R extends HydroUnitRig> void joins(GameTestHelper helper, String batch, BiFunction<ServerLevel, BlockPos, R> unit, Consumer<R> build) {
        if (!ReviewBatch.skipped(helper, batch)) UnitRun.joins(helper, () -> {
            var rig = clear(helper, unit);
            build.accept(rig);
            return rig;
        });
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld} finds it: a rig places nothing until it is built. */
    static <R extends HydroUnitRig> R clear(GameTestHelper helper, BiFunction<ServerLevel, BlockPos, R> unit) {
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
