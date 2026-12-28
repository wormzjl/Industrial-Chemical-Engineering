package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroDieselRig;
import com.wormzjl.icheme.testworld.HydroUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The reaction test world's units as worlds to look at and run by hand (batch 2026-12-23-test-world-hydroprocessing, P4r), as
 * {@link ColumnOperationReviewWorld}'s: {@code runReviewWorldServer -PreviewBatch=<batch>} leaves the world in
 * {@code run/review-world/world}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HydroReviewWorld {
    private HydroReviewWorld() {}

    /** U-300 with its stripper, built and joined and its controls cabled, nothing set. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-rig")
    public static void theDieselUnitJoins(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-rig")) UnitRun.joins(helper, () -> built(helper, true));
    }

    /** The high-pressure loop alone, the same way. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-rig")
    public static void theDieselLoopJoins(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-rig")) UnitRun.joins(helper, () -> built(helper, false));
    }

    /** The high-pressure loop with its reactor: it comes up by its own controls and stands; the hydrogen supply, the feed and the wash water each off and back. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-loop")
    public static void theDieselLoopRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-loop")) UnitRun.run(helper, () -> new Diesel(built(helper, false), HydroUnit.MAKEUP, HydroUnit.FEED, HydroUnit.WASH_WATER));
    }

    /** The whole unit, the stripper on the flashed oil: the hydrogen supply, the feed and the wash water's header each off and back; without its header P-302 stops. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-diesel")
    public static void theDieselUnitRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-diesel")) UnitRun.run(helper, () -> new Diesel(built(helper, true), HydroUnit.MAKEUP, HydroUnit.FEED, HydroUnit.WASH_WATER));
    }

    private static HydroDieselRig built(GameTestHelper helper, boolean stripper) {
        var rig = rig(helper, stripper);
        rig.build();
        return rig;
    }

    /** The most the low-pressure drum may reach, Pa; how far the feed's rate over a report may lie from the sheet's. */
    private static final double DRUM_LIMIT = 9e5, FEED_BAND = .05;

    private static final class Diesel extends UnitRun<HydroDieselRig> {
        private double in, taken, held, coke, diesel, naphtha;

        Diesel(HydroDieselRig rig, String... outages) {
            super("U-300", rig, java.util.stream.Stream.concat(java.util.stream.Stream.of(Outage.solvent(rig)),
                    java.util.Arrays.stream(outages).map(s -> outage(rig, s))).toList());
        }

        /** The wash header sinks to D-702's pressure, as it does without P-702; every other supply is shut. */
        private static Outage outage(HydroDieselRig rig, String s) {
            if (s.equals(HydroUnit.MAKEUP)) return Outage.hydrogen(rig, s);
            if (s.equals(HydroUnit.WASH_WATER))
                return new Outage(s, 600, HydroUnit.WASH_PUMP, () -> RigWatch.header(rig, s, com.wormzjl.icheme.testworld.SourWaterUnit.WASH_DRUM_PRESSURE), () -> RigWatch.header(rig, s, com.wormzjl.icheme.testworld.SourWaterUnit.WASH_HEADER));
            return new Outage(s, 600, null, () -> RigWatch.supply(rig, s, false), () -> RigWatch.supply(rig, s, true));
        }

        @Override
        String status() {
            return rig.status();
        }

        @Override
        List<String> reactors() {
            return List.of(HydroUnit.REACTOR);
        }

        @Override
        void limits() {
            double drum = rig.pressure(HydroUnit.LP_SEPARATOR);
            if (drum >= DRUM_LIMIT) failure = "D-302 reached " + drum / 1e5 + " bar";
        }

        @Override
        void open() {
            in = rig.imbalance();
            taken = rig.booked(HydroUnit.FEED);
            held = rig.held();
            coke = rig.coke();
            if (!rig.stripper) return;
            diesel = rig.booked(HydroDieselRig.PRODUCT);
            naphtha = rig.booked(HydroDieselRig.NAPHTHA);
        }

        /** What a report finds away from the unit's sets. */
        @Override
        List<String> misses(int report) {
            var out = new java.util.ArrayList<String>();
            double p = rig.pressure(HydroUnit.HP_SEPARATOR) / HydroUnit.SEPARATOR_PRESSURE;
            if (!(Math.abs(p - 1) <= .02)) out.add("D-301 at " + p + " of its pressure");
            out.addAll(rig.offLevels());
            out.addAll(rig.absorberMisses());
            out.addAll(rig.ventMisses());
            out.addAll(rig.washMisses());
            double rate = (rig.booked(HydroUnit.FEED) - taken) / rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened), asked = rig.feed();
            if (!(Math.abs(rate / asked - 1) <= FEED_BAND)) out.add("feed " + rate + " kg/s for " + asked);
            if (!(rig.recycled() >= .95)) out.add("K-301 at " + rig.recycled() + " of its flow");
            double hydrogen = rig.gasShare(HydroUnit.HP_SEPARATOR, "Hydrogen"), sulfur = rig.boundSulfur(HydroUnit.HP_SEPARATOR);
            if (!(hydrogen >= .95)) out.add("hydrogen " + hydrogen);
            if (!(sulfur <= 10e-6)) out.add("sulfur " + sulfur * 1e6 + " ppm");
            double closure = (rig.imbalance() - in - (rig.held() - held)) / (rig.booked(HydroUnit.FEED) - taken);
            IChemE.LOGGER.info("hydro_review closure={} of the feed, in less out {} kg, kept {} kg of which coke {} kg", closure, rig.imbalance() - in, rig.held() - held, rig.coke() - coke);
            IChemE.LOGGER.info("hydro_review holds {} kg; no stock: lines {} kg with {} kg of sulfur, booked elsewhere {} kg", rig.parts(), RigWatch.inLines(rig), RigWatch.sulfurInLines(rig), rig.elsewhere());
            if (!(Math.abs(closure) <= .01)) out.add("mass closes to " + closure);
            if (rig.stripper) {
                double seconds = rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened), diesel = (this.diesel - rig.booked(HydroDieselRig.PRODUCT)) / seconds, naphtha = (this.naphtha - rig.booked(HydroDieselRig.NAPHTHA)) / seconds;
                IChemE.LOGGER.info("hydro_review diesel={} naphtha={} kg/s over the report", diesel, naphtha);
                rig.stripperMisses(report, diesel, naphtha, out);
            }
            return out;
        }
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
