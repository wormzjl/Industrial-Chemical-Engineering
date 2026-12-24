package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroDieselRig;
import com.wormzjl.icheme.testworld.HydroUnit;
import com.wormzjl.icheme.testworld.HydroUnitStart;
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

    /** Online ticks between two reports, and of an outage; reports a pass takes; ticks the loop may take to come back, and the whole unit, whose oil washes out three vessels in turn. */
    private static final int REPORT = 600, OUTAGE = 1200, REPORTS = 3, RETURN = 12000, WASHING = 24000;
    /** The most a bed may reach, K: 420 C. The most the low-pressure drum may, Pa. */
    private static final double BED_LIMIT = 693.15, DRUM_LIMIT = 9e5;
    /** How far the feed's rate over a report may lie from the sheet's. */
    private static final double FEED_BAND = .05;

    /** The high-pressure loop with its reactor: started, three reports at its sets; the feed off and back, three reports again; the wash water's supply off and back, and three more. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-loop")
    public static void theDieselLoopRuns(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-loop")) return;
        runs(helper, false);
    }

    /** The whole unit, the stripper on the flashed oil: the same run, and the products. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-diesel")
    public static void theDieselUnitRuns(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-diesel")) return;
        runs(helper, true);
    }

    /** What a run watches between its reports. */
    private static final class Watch {
        double in, taken, held, highest, hottest, coke, diesel, naphtha;
        int good, reports;
        long next, begun, logged, opened;
        /** 0 the start, 1 the first reports, 2 the feed's outage, 3 its return, 4 the wash water's outage, 5 its return. */
        int phase;
        /** Since an outage began: D-301's lowest pressure, Pa, K-301's duty there and its least flow, m³/s, and the last tick D-301 stood under 98.5 % of its set: X-301's inlet holds it at 99 % where the purge is shut. */
        double lowest, least;
        String duty = "";
        long back;
        boolean oiled;
        /** Since the phase began: the last tick K-301 took under 98 % of its flow, the make-up's most, kg/s, the diesel's highest sulfur and the ticks it stood over its limit. */
        long starved, over, seen;
        double makeup, sulfur;

        void watch(HydroDieselRig rig, long now) {
            if (rig.recycled() < .98) starved = now;
            makeup = Math.max(makeup, rig.crossing(HydroUnit.MAKEUP));
            if (rig.stripper) {
                double ppm = 1e6 * rig.sulfur(HydroDieselRig.PRODUCT);
                if (ppm > sulfur) sulfur = ppm;
                if (ppm > 10 && seen > 0) over += now - seen;
            }
            seen = now;
        }

        void begin(int phase, long now) {
            this.phase = phase;
            begun = now;
            good = 0;
            if (phase % 2 == 0) {
                starved = now;
                over = 0;
                makeup = sulfur = 0;
                lowest = least = Double.POSITIVE_INFINITY;
                back = now;
            }
        }

        void open(HydroDieselRig rig, long now) {
            in = rig.imbalance();
            taken = rig.booked(HydroUnit.FEED);
            held = rig.held();
            coke = rig.coke();
            if (rig.stripper) {
                diesel = rig.booked(HydroDieselRig.PRODUCT);
                naphtha = rig.booked(HydroDieselRig.NAPHTHA);
            }
            opened = now;
            rig.work.clear();
            next = now + REPORT;
        }
    }

    private static void runs(GameTestHelper helper, boolean stripper) {
        String[] failure = {null};
        boolean[] done = {false};
        HydroDieselRig[] rig = {null};
        HydroUnitStart[] start = {null};
        var w = new Watch();
        try {
            rig[0] = rig(helper, stripper);
            rig[0].build();
            start[0] = new HydroUnitStart("U-300", rig[0], rig[0].steps(), true, reached -> {
                if (!reached) failure[0] = "the start ended at its step: " + rig[0].status();
            });
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_review build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null && !done[0]) try {
                done[0] = watch(rig[0], start[0], w, failure);
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("hydro_review step failed", e);
            }
            helper.assertTrue(failure[0] != null || done[0], "Waiting for the plant");
        }).thenExecute(() -> {
            IChemE.LOGGER.info("hydro_review run stripper={} phase={} drum_max_bar={} bed_max_C={} failure={}", stripper, w.phase, w.highest / 1e5, w.hottest - 273.15, failure[0]);
            if (rig[0] != null) rig[0].plant.release();
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /** One tick of a run; whether it is over. */
    private static boolean watch(HydroDieselRig rig, HydroUnitStart start, Watch w, String[] failure) {
        long now = rig.plant.world.onlineTick();
        rig.book();
        if (w.phase == 0) {
            boolean over = start.tick();
            if (now >= w.next && !start.state().startsWith("valves")) {
                w.next = now + 100;
                IChemE.LOGGER.info("hydro_review t={} step=\"{}\" {} held={}", now, start.state(), rig.status(), rig.tools.heldIslands());
            }
            extremes(rig, w, failure);
            if (!over || failure[0] != null) return false;
            w.phase = 1;
            w.open(rig, now);
            return false;
        }
        rig.tools.paced();
        w.watch(rig, now);
        extremes(rig, w, failure);
        if (now < w.next) {
            if (now >= w.logged) {
                w.logged = now + 100;
                IChemE.LOGGER.info("hydro_review t={} phase={} {} held={}", now, w.phase, rig.status(), rig.tools.heldIslands());
            }
            return false;
        }
        var misses = misses(rig, w);
        IChemE.LOGGER.info("hydro_review rest t={} D-301 {} bar make-up {} purge {} kg/s hydrogen {} C1-C3 {} percent, K-301 at {} of its flow", now, rig.pressure(HydroUnit.HP_SEPARATOR) / 1e5, rig.crossing(HydroUnit.MAKEUP),
                rig.crossing(HydroUnit.PURGE), rig.gasShare(HydroUnit.HP_SEPARATOR, "Hydrogen"), 100 * rig.lightShare(), rig.recycled());
        for (var s : rig.plant.world.diagnosticSnapshots()) {
            var n = rig.work.getOrDefault(s.id(), new long[4]);
            IChemE.LOGGER.info("hydro_review island={} nodes={} pipes={} solves={} substeps={} rejected={} advanced_without_solve={} certificate={} status={}", s.id(), s.graph().reservoirs().size(), s.graph().pipes().size(), n[0], n[1], n[2], n[3],
                    s.certificate().isPresent(), s.status());
        }
        IChemE.LOGGER.info("hydro_review t={} phase={} report={} misses={} {} held={}", now, w.phase, w.reports++, misses, rig.status(), rig.tools.heldIslands());
        w.open(rig, now);
        w.good = misses.isEmpty() ? w.good + 1 : 0;
        switch (w.phase) {
            case 1 -> {
                if (!misses.isEmpty()) failure[0] = "a report after the start: " + misses;
                else if (w.good == REPORTS) {
                    rig.supply(HydroUnit.FEED, false);
                    w.begin(2, now);
                    w.next = now + OUTAGE;
                }
            }
            case 2, 4 -> {
                rig.supply(w.phase == 2 ? HydroUnit.FEED : HydroUnit.WASH_WATER, true);
                w.begin(w.phase + 1, now);
            }
            default -> {
                if (w.good == REPORTS) {
                    IChemE.LOGGER.info("hydro_review outage of {}: D-301 lowest {} bar with K-301 at {}, its least flow {} m3/s, D-301 back at its set {} ticks after the supply's return",
                            w.phase == 3 ? HydroUnit.FEED : HydroUnit.WASH_WATER, w.lowest / 1e5, w.duty, w.least, Math.max(0, w.back - w.begun));
                    IChemE.LOGGER.info("hydro_review outage: K-301 at its flow {} ticks after the return, make-up at most {} kg/s, diesel at most {} ppm S and {} ticks over 10", Math.max(0, w.starved - w.begun), w.makeup, w.sulfur, w.over);
                    if (w.phase == 5) return true;
                    rig.supply(HydroUnit.WASH_WATER, false);
                    w.begin(4, now);
                    w.next = now + OUTAGE;
                    return false;
                }
                if (now - w.begun > (rig.stripper ? WASHING : RETURN)) failure[0] = "the loop did not come back: " + misses;
            }
        }
        return false;
    }

    private static void extremes(HydroDieselRig rig, Watch w, String[] failure) {
        double drum = rig.pressure(HydroUnit.LP_SEPARATOR), bed = rig.hottest();
        if (drum > w.highest) w.highest = drum;
        if (bed > w.hottest) w.hottest = bed;
        // Once the start has its oil, only an outage takes it off: the interlock does not trip in between.
        double oil = rig.driven(HydroUnit.CHARGE_PUMP);
        if (oil > 0) w.oiled = true;
        else if (w.oiled && w.phase < 2) failure[0] = "the oil went off without an outage: " + rig.status();
        if (w.phase > 1) {
            double p = rig.pressure(HydroUnit.HP_SEPARATOR);
            if (p < w.lowest) {
                w.lowest = p;
                w.duty = rig.duty(HydroUnit.COMPRESSOR);
            }
            w.least = Math.min(w.least, rig.driven(HydroUnit.COMPRESSOR));
            if (!(p / HydroUnit.SEPARATOR_PRESSURE >= .985)) w.back = rig.plant.world.onlineTick();
        }
        if (w.highest >= DRUM_LIMIT) failure[0] = "D-302 reached " + w.highest / 1e5 + " bar";
        if (w.hottest > BED_LIMIT) failure[0] = "a bed reached " + (w.hottest - 273.15) + " C";
    }

    /** What a report finds away from the unit's sets. */
    private static java.util.List<String> misses(HydroDieselRig rig, Watch w) {
        var out = new java.util.ArrayList<>(rig.tools.heldIslands());
        double p = rig.pressure(HydroUnit.HP_SEPARATOR) / HydroUnit.SEPARATOR_PRESSURE;
        if (!(Math.abs(p - 1) <= .02)) out.add("D-301 at " + p + " of its pressure");
        out.addAll(rig.offLevels());
        double rate = (rig.booked(HydroUnit.FEED) - w.taken) / rig.plant.world.time().seconds(rig.plant.world.onlineTick() - w.opened), asked = rig.feed();
        if (!(Math.abs(rate / asked - 1) <= FEED_BAND)) out.add("feed " + rate + " kg/s for " + asked);
        if (!(rig.recycled() >= .95)) out.add("K-301 at " + rig.recycled() + " of its flow");
        double hydrogen = rig.gasShare(HydroUnit.HP_SEPARATOR, "Hydrogen"), sulfur = rig.boundSulfur(HydroUnit.HP_SEPARATOR);
        if (!(hydrogen >= .95)) out.add("hydrogen " + hydrogen);
        if (!(sulfur <= 10e-6)) out.add("sulfur " + sulfur * 1e6 + " ppm");
        double closure = (rig.imbalance() - w.in - (rig.held() - w.held)) / (rig.booked(HydroUnit.FEED) - w.taken);
        IChemE.LOGGER.info("hydro_review closure={} of the feed, in less out {} kg, kept {} kg of which coke {} kg", closure, rig.imbalance() - w.in, rig.held() - w.held, rig.coke() - w.coke);
        IChemE.LOGGER.info("hydro_review holds {} kg; no stock: lines {} kg with {} kg of sulfur, booked elsewhere {} kg", rig.parts(), rig.inLines(), rig.sulfurInLines(), rig.elsewhere());
        if (!(Math.abs(closure) <= .01)) out.add("mass closes to " + closure);
        if (rig.stripper) {
            double seconds = rig.plant.world.time().seconds(rig.plant.world.onlineTick() - w.opened), diesel = (w.diesel - rig.booked(HydroDieselRig.PRODUCT)) / seconds, naphtha = (w.naphtha - rig.booked(HydroDieselRig.NAPHTHA)) / seconds;
            IChemE.LOGGER.info("hydro_review diesel={} naphtha={} kg/s over the report", diesel, naphtha);
            rig.stripperMisses(w.reports, diesel, naphtha, out);
        }
        return out;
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
