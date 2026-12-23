package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.ReactionTestWorld;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Built;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * The reaction test world's own path ({@link ReactionTestWorld#build}, {@link ReactionTestWorld#start}) with all its units as a
 * world to look at (batch 2026-12-23-test-world-hydroprocessing, P7), as {@link ColumnOperationReviewWorld}'s pair is the column
 * test world's: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ReactionReviewWorld {
    private ReactionReviewWorld() {}

    /** Ticks the units may take to stand and their stations to cable: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;
    /** Online ticks between two reports. */
    private static final int REPORT = 600;

    /** Every unit built, joined, its controls and its Control station cabled; nothing started. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-build")
    public static void theReactionWorldsUnitsStand(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-build")) return;
        String[] failure = {null};
        int[] ticks = {0};
        var units = build(helper, failure);
        var standing = new HashSet<Built<?>>();
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                for (var unit : units)
                    if (!standing.contains(unit) && unit.rig.ready()) {
                        standing.add(unit);
                        ReactionTestWorld.cable(unit);
                    }
                if (units.stream().allMatch(Built::cabled)) return;
                if (++ticks[0] > BUILD_PATIENCE) failure[0] = "still waiting for " + units.stream().filter(u -> !u.cabled()).map(u -> u.unit.name() + (standing.contains(u) ? "'s Control station" : ": " + u.rig.missing())).toList();
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("reaction_review step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            for (var unit : units) {
                var open = failure[0] == null ? unit.rig.unjoined() : null;
                if (open != null) wrong.add(unit.unit.name() + ": " + open);
                IChemE.LOGGER.info("reaction_review unit={} ticks={} devices={} structures={} chunks={} sockets={} unbound={} open={}", unit.unit.name(), ticks[0], unit.rig.plant.devices.size(), unit.rig.plant.structures.size(),
                        unit.chunks().size(), unit.sockets(), unit.unbound(), open);
                unit.rig.plant.release();
            }
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** The same build, then the world's starts to their end: each reaches its last step, and no island is held then. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-world")
    public static void theReactionWorldsUnitsStart(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-world")) return;
        String[] failure = {null};
        var units = build(helper, failure);
        var ended = new LinkedHashMap<Built<?>, Boolean>();
        long[] next = {0};
        if (failure[0] == null) ReactionTestWorld.start(units, true, ended::put);
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) {
                long now = units.getFirst().rig.plant.world.onlineTick();
                if (now >= next[0]) {
                    next[0] = now + REPORT;
                    for (var unit : units) IChemE.LOGGER.info("reaction_review t={} unit={} ended={} {}", now, unit.unit.name(), ended.get(unit), status(unit));
                }
            }
            helper.assertTrue(failure[0] != null || ended.size() == units.size(), "Waiting for the starts");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else {
                ended.forEach((unit, reached) -> {
                    if (!reached) wrong.add(unit.unit.name() + "'s start stopped (reaction_test_world lines in the log)");
                });
                var held = units.getFirst().rig.tools.heldIslands();
                if (!held.isEmpty()) wrong.add("held: " + held);
            }
            for (var unit : units) {
                IChemE.LOGGER.info("reaction_review end unit={} started={} {}", unit.unit.name(), ended.get(unit), status(unit));
                unit.rig.plant.release();
            }
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** The world's units on clear ground, by the world's own build; {@code failure} where not all of them stand. */
    private static List<Built<?>> build(GameTestHelper helper, String[] failure) {
        try {
            var units = ReactionTestWorld.build(helper.getLevel(), spawn(helper), ReactionTestWorld.UNITS);
            if (units.size() < ReactionTestWorld.UNITS.size()) failure[0] = "only " + units.stream().map(u -> u.unit.name()).toList() + " built (reaction_test_world lines in the log)";
            return units;
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("reaction_review build failed", e);
            return List.of();
        }
    }

    /** A unit's readings; one that has none yet says so. */
    private static String status(Built<?> unit) {
        try {
            return unit.status();
        } catch (RuntimeException none) {
            return "no reading: " + none;
        }
    }

    /** The spawn of a row of the world's units on clear ground north of the test's own structure block, as {@link HydroReviewWorld#rig} finds one unit's. */
    private static BlockPos spawn(GameTestHelper helper) {
        var level = helper.getLevel();
        var row = ReactionTestWorld.ground(ReactionTestWorld.UNITS, BlockPos.ZERO);
        var corner = helper.absolutePos(new BlockPos(-row.x0() + 48, 0, -row.z1() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (row.z1() - row.z0() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(row.low()), at.offset(row.high()), ground)) return new BlockPos(at.getX(), ground, at.getZ());
        }
        throw new IllegalStateException("No clear ground for the units north of " + corner.toShortString());
    }
}
