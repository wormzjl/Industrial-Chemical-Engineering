package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.ReactionTestWorld;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Built;
import com.wormzjl.icheme.testworld.TreatingRig;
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
 * The reaction test world's own path ({@link ReactionTestWorld#build}, {@link ReactionTestWorld#set}) with all its units as a
 * world to look at (batch 2026-12-23-test-world-hydroprocessing, P7), as {@link ColumnOperationReviewWorld}'s pair is the column
 * test world's: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ReactionReviewWorld {
    private ReactionReviewWorld() {}

    /** Ticks the units may take to stand and their stations to cable: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;
    /**
     * Online ticks the fitted units are watched over with nothing set, and the last of them, in which no network may solve: a plant
     * that stands idle rests. The ticks before are for settling, whose solves depend on how soon the stations were cabled.
     */
    private static final int WATCHED = 2400, IDLE = 1200;
    /** Online ticks between two reports, and those a unit may take to its marks: twice the 5 minutes of play it is to take. */
    private static final int REPORT = 600, COMES_UP = 12000;

    /**
     * The world's first load up to the settings: every unit built, fitted and its Control station cabled, side by side; then
     * {@link #WATCHED} ticks with nothing set, and what each network takes of the solver in the last {@link #IDLE} of them.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-build")
    public static void theReactionWorldsUnitsStand(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-build")) return;
        String[] failure = {null};
        int[] ticks = {0};
        long[] stood = {-1};
        boolean[] settled = {false};
        var units = build(helper, failure);
        var fitted = new HashSet<Built<?>>();
        var watch = units.isEmpty() ? null : new RigWatch(units.getFirst().rig);
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                var first = units.getFirst().rig;
                long now = first.plant.world.onlineTick();
                watch.book();
                for (var unit : units) if (!fitted.contains(unit) && unit.rig.ready()) {
                    fitted.add(unit);
                    ReactionTestWorld.cable(unit);
                }
                if (stood[0] < 0) {
                    if (units.stream().allMatch(u -> u.cabled() && fitted.contains(u))) {
                        stood[0] = now;
                    } else if (++ticks[0] > BUILD_PATIENCE)
                        failure[0] = "still waiting for " + units.stream().filter(u -> !u.cabled() || !fitted.contains(u)).map(u -> u.unit.name() + (fitted.contains(u) ? "'s Control station" : ": " + u.rig.missing())).toList();
                } else if (now - stood[0] >= WATCHED) return;
                else if (!settled[0] && now - stood[0] >= WATCHED - IDLE) {
                    settled[0] = true;
                    watch.work.clear();
                }
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("reaction_review the build failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else wrong.addAll(loads(units, watch));
            for (var unit : units) {
                var open = failure[0] == null ? unit.rig.unjoined() : null;
                if (open != null) wrong.add(unit.unit.name() + ": " + open);
                var between = failure[0] == null && unit.lines != null ? unit.lines.unjoined() : null;
                if (between != null) wrong.add("between the units: " + between);
                IChemE.LOGGER.info("reaction_review unit={} ticks={} devices={} structures={} chunks={} sockets={} unbound={} open={}", unit.unit.name(), ticks[0], unit.rig.plant.devices.size(), unit.rig.plant.structures.size(),
                        unit.chunks().size(), unit.sockets(), unit.unbound(), open);
                unit.rig.plant.release();
            }
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** What each network did in the last {@link #IDLE} ticks, logged with the unit it lies in; the networks that solved in them or do not rest at the end. */
    private static List<String> loads(List<Built<?>> units, RigWatch watch) {
        var world = units.getFirst().rig.plant.world;
        var out = new ArrayList<String>();
        long[] solves = new long[units.size()];
        for (var s : world.diagnosticSnapshots()) {
            var ids = new HashSet<Long>();
            for (var node : s.graph().reservoirs()) ids.add(node.id());
            for (var pipe : s.graph().pipes()) ids.add(pipe.id());
            int in = 0;
            while (in < units.size() && !lies(units.get(in), ids)) in++;
            var n = watch.work.getOrDefault(s.id(), new long[4]);
            if (in < units.size()) solves[in] += n[0];
            var unit = in < units.size() ? units.get(in).unit.name() : "?";
            IChemE.LOGGER.info("reaction_review load unit={} island={} nodes={} pipes={} solves={} substeps={} rejected={} advanced_without_solve={} status={}", unit, s.id(), s.graph().reservoirs().size(),
                    s.graph().pipes().size(), n[0], n[1], n[2], n[3], s.status());
            var network = "network " + s.id() + " of " + (in < units.size() ? unit : "no unit");
            if (n[0] > 0) out.add(network + " took " + n[0] + " solves in the last " + IDLE + " ticks standing idle");
            if (s.certificate().isEmpty()) {
                IChemE.LOGGER.info("reaction_review awake island={} since={}", s.id(), world.certificationRefusal(s.id()));
                out.add(network + " does not rest: " + s.status());
            }
        }
        for (int i = 0; i < solves.length; i++) IChemE.LOGGER.info("reaction_review load unit={} solves={} in {} ticks", units.get(i).unit.name(), solves[i], IDLE);
        return out;
    }

    private static boolean lies(Built<?> unit, java.util.Set<Long> ids) {
        return unit.rig.plant.devices.stream().anyMatch(at -> unit.rig.plant.world.at(unit.rig.plant.position(at)).map(r -> ids.contains(r.device().id())).orElse(false));
    }

    /**
     * The same build, then the world's own settings: each unit's go in and it reaches all its marks by its own controls. Then the solvent goes round: within {@link UnitRun#SETTLING} ticks every
     * absorber treats its gas and U-600 stands at its sets on {@link UnitRun#REPORTS} reports in a row, and no island is held.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-world")
    public static void theReactionWorldsUnitsStart(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-world")) return;
        String[] failure = {null};
        var units = build(helper, failure);
        var ended = new LinkedHashMap<Built<?>, Boolean>();
        var left = new LinkedHashMap<Built<?>, java.util.Map<String, java.util.function.BooleanSupplier>>();
        long[] next = {0}, up = {-1};
        int[] good = {0};
        if (failure[0] == null) ReactionTestWorld.set(units, true, ended::put);
        var watch = units.isEmpty() ? null : new RigWatch(units.getFirst().rig);
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) {
                long now = units.getFirst().rig.plant.world.onlineTick();
                units.getFirst().rig.tools.paced();
                watch.keep("joined", now, units.getFirst().rig.tools.heldIslands());
                for (var unit : units) if (unit.rig.setAt() >= 0) {
                    left.computeIfAbsent(unit, u -> new LinkedHashMap<>(u.rig.marks())).entrySet().removeIf(mark -> {
                        if (!mark.getValue().getAsBoolean()) return false;
                        IChemE.LOGGER.info("reaction_review unit={} reached \"{}\" t={} since_set={}", unit.unit.name(), mark.getKey(), now, now - unit.rig.setAt());
                        return true;
                    });
                    if (now - unit.rig.setAt() > COMES_UP && !left.get(unit).isEmpty()) failure[0] = unit.unit.name() + " has not reached " + left.get(unit).keySet();
                }
                if (up[0] < 0 && left.size() == units.size() && left.values().stream().allMatch(java.util.Map::isEmpty)) up[0] = now;
                if (now >= next[0]) {
                    next[0] = now + REPORT;
                    if (up[0] >= 0) {
                        var misses = misses(units);
                        good[0] = misses.isEmpty() ? good[0] + 1 : 0;
                        IChemE.LOGGER.info("reaction_review t={} treating good={} misses={}", now, good[0], misses);
                        if (good[0] < UnitRun.REPORTS && now - up[0] > UnitRun.SETTLING) failure[0] = "the gas is not treated: " + misses;
                    }
                    for (var unit : units) IChemE.LOGGER.info("reaction_review t={} unit={} set={} {}", now, unit.unit.name(), ended.get(unit), status(unit));
                }
            }
            helper.assertTrue(failure[0] != null || ended.containsValue(false) || good[0] >= UnitRun.REPORTS, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else {
                ended.forEach((unit, reached) -> {
                    if (!reached) wrong.add(unit.unit.name() + "'s settings stopped (reaction_test_world lines in the log)");
                });
                var held = units.getFirst().rig.tools.heldIslands();
                if (!held.isEmpty()) wrong.add("held: " + held);
            }
            for (var unit : units) {
                IChemE.LOGGER.info("reaction_review end unit={} set={} {}", unit.unit.name(), ended.get(unit), status(unit));
                unit.rig.plant.release();
            }
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** What is away from the solvent's duty, each absorber's and all of U-600's, each loop's purge and what U-800 takes of them, and what a relief vents. */
    private static List<String> misses(List<Built<?>> units) {
        var out = new ArrayList<String>();
        for (var unit : units) {
            if (unit.rig.absorber != null) out.addAll(unit.rig.absorberMisses());
            out.addAll(unit.rig.ventMisses());
            out.addAll(unit.rig.purgeMisses());
            if (unit.rig instanceof TreatingRig treating) out.addAll(treating.misses());
        }
        return out;
    }

    /** The world's units on clear ground, by the world's own build; {@code failure} where not all of them, or not the lines between them, stand. */
    private static List<Built<?>> build(GameTestHelper helper, String[] failure) {
        try {
            var units = ReactionTestWorld.build(helper.getLevel(), spawn(helper), ReactionTestWorld.UNITS);
            if (units.size() < ReactionTestWorld.UNITS.size()) failure[0] = "only " + units.stream().map(u -> u.unit.name()).toList() + " built (reaction_test_world lines in the log)";
            else if (units.stream().noneMatch(u -> u.lines != null)) failure[0] = "no lines between the units (reaction_test_world lines in the log)";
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
