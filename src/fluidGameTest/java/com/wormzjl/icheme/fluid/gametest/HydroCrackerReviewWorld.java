package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroCrackerRig;
import com.wormzjl.icheme.testworld.HydroCrackerUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * U-500, the two-stage hydrocracker, as a world to look at and run by hand (batch 2026-12-23-test-world-hydroprocessing, P6), as
 * {@link HydroReviewWorld}'s units: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HydroCrackerReviewWorld {
    private HydroCrackerReviewWorld() {}

    /** The whole unit built and joined, its controls cabled, nothing set. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-rig")
    public static void theCrackerJoins(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker-rig")) UnitRun.joins(helper, () -> built(rig(helper, true, List.of(), List.of())));
    }

    /** Both reactors and their loops, no column. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-loops")
    public static void bothLoopsRun(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker-loops")) UnitRun.run(helper, () -> new Cracker(built(rig(helper, false, List.of(), List.of())), false));
    }

    /** The whole unit comes up by its own controls and stands; the hydrogen supply off and back, then P-502. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker")
    public static void theWholeCrackerRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker")) UnitRun.run(helper, () -> new Cracker(built(rig(helper, true, List.of(), List.of())), true));
    }

    /** The whole unit on catalyst 7,000 h old. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-aged")
    public static void theAgedCrackerRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker-aged")) UnitRun.run(helper, () -> new Cracker(built(aged(helper)), false));
    }

    private static HydroCrackerRig built(HydroCrackerRig rig) {
        rig.build();
        return rig;
    }

    /** The most D-502 and D-504 may reach at any time, Pa. */
    private static final double GAS_DRUM_LIMIT = 3e5, FLASH_DRUM_LIMIT = 10e5;
    /** Organic nitrogen in R-502's oil, kg/kg; the gases' ammonia and hydrogen sulfide, by moles; the fresh and the aged catalyst's conversion; the closure of the mass. */
    private static final double NITROGEN = 3e-6, AMMONIA = 10e-6, SULFIDE = 5e-4, LEAST_CONVERSION = .45, LEAST_AGED_CONVERSION = .25, MOST_CONVERSION = .70, CLOSURE = .01;

    private static final class Cracker extends UnitRun<HydroCrackerRig> {
        /** As the report began: what the plant had taken less given, what it held and the feed, kg. */
        private double in, held, fed;

        Cracker(HydroCrackerRig rig, boolean outages) {
            super("U-500", rig, !outages ? List.of() : List.of(Outage.solvent(rig), new Outage(HydroCrackerUnit.MAKEUP, 600, null, () -> RigWatch.supply(rig, HydroCrackerUnit.MAKEUP, false), () -> RigWatch.supply(rig, HydroCrackerUnit.MAKEUP, true)),
                    new Outage(HydroCrackerUnit.OIL_PUMP, 1200, HydroCrackerUnit.OIL_PUMP, () -> new RigWatch(rig).permitted(HydroCrackerUnit.OIL_PUMP, false), () -> new RigWatch(rig).permitted(HydroCrackerUnit.OIL_PUMP, true)),
                    // Long enough that the loops run down and the oil trips on its hydrogen.
                    new Outage(HydroCrackerUnit.MAKEUP + ", LONG", 3000, HydroCrackerUnit.CHARGE_PUMP, () -> RigWatch.supply(rig, HydroCrackerUnit.MAKEUP, false), () -> RigWatch.supply(rig, HydroCrackerUnit.MAKEUP, true))));
        }

        @Override
        String status() {
            return rig.status() + String.format(java.util.Locale.ROOT, " conversion %.3f H-502 burns %.4f kg/s", rig.conversion(), rig.gasFired());
        }

        @Override
        List<String> reactors() {
            return List.of(HydroCrackerUnit.TREATER, HydroCrackerUnit.CRACKER);
        }

        @Override
        void limits() {
            if (rig.pressure(HydroCrackerUnit.GAS_DRUM) >= GAS_DRUM_LIMIT) failure = "D-502 reached " + rig.pressure(HydroCrackerUnit.GAS_DRUM) / 1e5 + " bar";
            if (rig.pressure(HydroCrackerUnit.FLASH_DRUM) >= FLASH_DRUM_LIMIT) failure = "D-504 reached " + rig.pressure(HydroCrackerUnit.FLASH_DRUM) / 1e5 + " bar";
        }

        @Override
        void open() {
            in = rig.imbalance();
            held = rig.held();
            fed = rig.booked(HydroCrackerUnit.FEED);
        }

        /** What a report finds away from the unit's sets. */
        @Override
        List<String> misses(int report) {
            var out = new ArrayList<String>();
            near(out, HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.TREATER_SEPARATOR_PRESSURE);
            near(out, HydroCrackerUnit.CRACKER_SEPARATOR, HydroCrackerUnit.CRACKER_SEPARATOR_PRESSURE);
            out.addAll(rig.offLevels());
            out.addAll(rig.absorberMisses());
            out.addAll(rig.ventMisses());
            double n = rig.bound(HydroCrackerUnit.GAS_DRUM, "nitrogen"), kept = rig.held() - held, closure = (rig.imbalance() - in - kept) / (rig.booked(HydroCrackerUnit.FEED) - fed);
            double[] sulfide = rig.sulfideToReactors(), recycled = rig.recycled();
            if (!(n <= NITROGEN)) out.add("nitrogen " + 1e6 * n + " ppm");
            if (!(sulfide[0] <= SULFIDE)) out.add("H2S to R-501 " + 100 * sulfide[0] + " %");
            if (!(Math.abs(closure) <= CLOSURE)) out.add("mass closes to " + closure);
            double conversion = rig.conversion(), ammonia = rig.gasShare(HydroCrackerUnit.CRACKER_SEPARATOR, "Ammonia");
            if (!(sulfide[1] <= SULFIDE)) out.add("H2S to R-502 " + 100 * sulfide[1] + " %");
            if (!(ammonia <= AMMONIA)) out.add("ammonia " + 1e6 * ammonia + " ppm");
            if (!(conversion >= (rig.aged ? LEAST_AGED_CONVERSION : LEAST_CONVERSION) && conversion <= MOST_CONVERSION)) out.add("conversion " + conversion);
            if (rig.column) rig.columnMisses(report, out);
            IChemE.LOGGER.info("hydro_cracker rest D-501 {} bar D-503 {} bar make-up {} bleed {} purge {} kg/s K-501 {} K-502 {} of their flows; nitrogen {} ppm conversion {} H2S {} {} percent ammonia {} ppm closure {}",
                    rig.pressure(HydroCrackerUnit.TREATER_SEPARATOR) / 1e5, rig.pressure(HydroCrackerUnit.CRACKER_SEPARATOR) / 1e5, rig.crossing(HydroCrackerUnit.MAKEUP), rig.bled(), rig.crossing(com.wormzjl.icheme.testworld.LoopAbsorber.PURGE), recycled[0], recycled[1],
                    1e6 * n, conversion, 100 * sulfide[0], 100 * sulfide[1], 1e6 * ammonia, closure);
            IChemE.LOGGER.info("hydro_cracker holds {} kg; no stock: lines {} kg, junctions {} kg", rig.parts(), RigWatch.inLines(rig), rig.buffers());
            return out;
        }

        private void near(List<String> out, String tag, double set) {
            double p = rig.pressure(tag) / set;
            if (!(Math.abs(p - 1) <= .02)) out.add(tag + " at " + p + " of its pressure");
        }
    }

    /** The whole unit on both reactors' catalyst after 7,000 h, at the inlets that catalyst needs. */
    private static HydroCrackerRig aged(GameTestHelper helper) {
        var model = AgedCatalyst.model();
        var streams = AgedCatalyst.streams(HydroCrackerUnit.simulatorCase(), model);
        var treater = AgedCatalyst.of(HydroCrackerUnit.treater(), model, streams.get(HydroCrackerUnit.CHARGE), HydroCrackerUnit.COKED_INLET, streams.get(HydroCrackerUnit.TREATER_HYDROGEN), Double.NaN,
                streams.get(HydroCrackerUnit.TREATER_QUENCH), HydroCrackerUnit.COKED_HOURS);
        var cracker = AgedCatalyst.of(HydroCrackerUnit.cracker(), model, streams.get(HydroCrackerUnit.CLEAN_CHARGE), Double.NaN, streams.get(HydroCrackerUnit.CRACKER_HYDROGEN), HydroCrackerUnit.COKED_HYDROGEN_INLET,
                streams.get(HydroCrackerUnit.CRACKER_QUENCH), HydroCrackerUnit.COKED_HOURS);
        IChemE.LOGGER.info("hydro_cracker aged R-501 {} R-502 {}", treater, cracker);
        return rig(helper, true, treater, cracker);
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld#rig(GameTestHelper, boolean)} finds it. */
    static HydroCrackerRig rig(GameTestHelper helper, boolean column, List<CatalystState> treater, List<CatalystState> cracker) {
        var level = helper.getLevel();
        BlockPos below = HydroCrackerRig.BELOW, above = HydroCrackerRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return HydroCrackerRig.of(level, new BlockPos(at.getX(), ground, at.getZ()), column, treater, cracker);
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}
