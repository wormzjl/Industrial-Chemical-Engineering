package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroCrackerRig;
import com.wormzjl.icheme.testworld.HydroCrackerUnit;
import com.wormzjl.icheme.testworld.HydroUnitStart;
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

    /** Online ticks between two reports; the reports in a row a pass takes; the ticks a pass may take to give them. */
    private static final int REPORT = 600, REPORTS = 3, SETTLING = 24000;
    /** The most a bed may reach, K: 420 °C. The most D-502 and D-504 may at any time, Pa. */
    private static final double BED_LIMIT = 693.15, GAS_DRUM_LIMIT = 3e5, FLASH_DRUM_LIMIT = 10e5;
    /** Organic nitrogen in R-502's oil, kg/kg, at the start's end and at the unit's sets; the gases' ammonia and hydrogen sulfide, by moles; the fresh catalyst's conversion; the closure of the mass. */
    private static final double RUN_IN_NITROGEN = 5e-6, NITROGEN = 3e-6, AMMONIA = 10e-6, SULFIDE = 5e-4, LEAST_CONVERSION = .45, MOST_CONVERSION = .70, CLOSURE = .01;

    /** What a run brings up. */
    private enum Run {
        /** Both loops on hydrogen and R-501 on half its oil, led off after D-502. */
        TREATING,
        /** Both reactors on all of their oil, no column. */
        LOOPS
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-treating")
    public static void theTreatingStageRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker-treating")) runs(helper, Run.TREATING);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-cracker-loops")
    public static void bothLoopsRun(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-cracker-loops")) runs(helper, Run.LOOPS);
    }

    /** One run and what it watches. */
    private static final class Watch {
        final HydroCrackerRig rig;
        final Run run;
        final HydroUnitStart start;
        String failure, step = "";
        boolean started;
        int good, reports;
        long next, begun, logged;
        /** Over the run: the hottest bed, K, D-502's and D-504's highest pressures, Pa, and where each stood. */
        double bed;
        final double[] drums = new double[2];
        final String[] at = {"", ""};
        /** Since the step began: D-501's level, percent, least and most, and the nitrogen in D-502's oil, ppm, most. */
        double low = Double.POSITIVE_INFINITY, high, nitrogen;
        /** As the report began: what the plant had taken less given, what it held and the feed, kg. */
        double in, held, fed;

        Watch(HydroCrackerRig rig, Run run) {
            this.rig = rig;
            this.run = run;
            start = new HydroUnitStart("U-500", rig, run == Run.TREATING ? rig.treatingSteps() : rig.steps(), true, reached -> {
                if (!reached) failure = "the start ended at its step: " + rig.status();
            });
        }

        void open(long now) {
            in = rig.imbalance();
            held = rig.held();
            fed = rig.booked(HydroCrackerUnit.FEED);
            rig.work.clear();
            next = now + REPORT;
        }

        /** One tick; whether the run is over. */
        boolean tick() {
            long now = rig.plant.world.onlineTick();
            rig.book();
            if (!started) {
                boolean over = start.tick();
                if (start.state().startsWith("valves")) return false;
                if (!start.state().equals(step)) {
                    if (high > 0) IChemE.LOGGER.info("hydro_cracker step=\"{}\" over t={} D-501 level {} to {} %, D-502 at most {} ppm nitrogen", step, now, low, high, nitrogen);
                    step = start.state();
                    low = Double.POSITIVE_INFINITY;
                    high = nitrogen = 0;
                }
                log(now, "step=\"" + step + "\"");
                extremes(now);
                if (!over || failure != null) return false;
                started = true;
                begun = now;
                open(now);
                return false;
            }
            rig.tools.paced();
            extremes(now);
            if (now < next) {
                log(now, "running");
                return false;
            }
            var misses = misses();
            IChemE.LOGGER.info("hydro_cracker t={} report={} misses={} {}", now, reports++, misses, rig.status());
            good = misses.isEmpty() ? good + 1 : 0;
            open(now);
            if (good == REPORTS) {
                IChemE.LOGGER.info("hydro_cracker {} stands after {} ticks", run, now - begun);
                return true;
            }
            if (now - begun > SETTLING) failure = "the unit did not come to its sets: " + misses;
            return false;
        }

        private void log(long now, String where) {
            if (now < logged) return;
            logged = now + 100;
            IChemE.LOGGER.info("hydro_cracker t={} {} {} buffers={} conversion={} held={}", now, where, rig.status(), rig.buffers(), rig.conversion(), rig.tools.heldIslands());
        }

        private void extremes(long now) {
            bed = Math.max(bed, Math.max(or(rig.hottest(HydroCrackerUnit.TREATER)), or(rig.hottest(HydroCrackerUnit.CRACKER))));
            var tags = List.of(HydroCrackerUnit.GAS_DRUM, HydroCrackerUnit.FLASH_DRUM);
            for (int i = 0; i < 2; i++) {
                double p = or(rig.pressure(tags.get(i)));
                if (p > drums[i]) {
                    drums[i] = p;
                    at[i] = "t=" + now + " " + (started ? "running" : step);
                }
                if (p >= (i == 0 ? GAS_DRUM_LIMIT : FLASH_DRUM_LIMIT)) failure = tags.get(i) + " reached " + p / 1e5 + " bar";
            }
            if (bed > BED_LIMIT) failure = "a bed reached " + (bed - 273.15) + " C";
            double level = or(rig.levelPercent(HydroCrackerUnit.TREATER_SEPARATOR, false));
            low = Math.min(low, level);
            high = Math.max(high, level);
            nitrogen = Math.max(nitrogen, 1e6 * or(rig.bound(HydroCrackerUnit.GAS_DRUM, "nitrogen")));
        }

        private static double or(double value) {
            return Double.isFinite(value) ? value : 0;
        }

        /** What a report finds away from the unit's sets. */
        private List<String> misses() {
            boolean both = run != Run.TREATING;
            var out = new ArrayList<>(rig.tools.heldIslands());
            near(out, HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.TREATER_SEPARATOR_PRESSURE);
            near(out, HydroCrackerUnit.CRACKER_SEPARATOR, HydroCrackerUnit.CRACKER_SEPARATOR_PRESSURE);
            for (var tag : both ? HydroCrackerRig.DRUM_TAGS : List.of(HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.GAS_DRUM)) if (!rig.atLevel(tag)) out.add(tag + " level " + rig.levelPercent(tag, false));
            double n = rig.bound(HydroCrackerUnit.GAS_DRUM, "nitrogen"), kept = rig.held() - held, closure = (rig.imbalance() - in - kept) / (rig.booked(HydroCrackerUnit.FEED) - fed);
            double[] sulfide = rig.sulfideToReactors(), recycled = rig.recycled();
            if (!(n <= (both ? NITROGEN : RUN_IN_NITROGEN))) out.add("nitrogen " + 1e6 * n + " ppm");
            if (!(sulfide[0] <= SULFIDE)) out.add("H2S to R-501 " + 100 * sulfide[0] + " %");
            if (!(Math.abs(closure) <= CLOSURE)) out.add("mass closes to " + closure);
            double conversion = rig.conversion(), ammonia = rig.gasShare(HydroCrackerUnit.CRACKER_SEPARATOR, "Ammonia");
            if (both) {
                if (!(sulfide[1] <= SULFIDE)) out.add("H2S to R-502 " + 100 * sulfide[1] + " %");
                if (!(ammonia <= AMMONIA)) out.add("ammonia " + 1e6 * ammonia + " ppm");
                if (!(conversion >= LEAST_CONVERSION && conversion <= MOST_CONVERSION)) out.add("conversion " + conversion);
            }
            IChemE.LOGGER.info("hydro_cracker rest D-501 {} bar D-503 {} bar make-up {} bleed {} purge {} kg/s K-501 {} K-502 {} of their flows; nitrogen {} ppm conversion {} H2S {} {} percent ammonia {} ppm closure {}",
                    rig.pressure(HydroCrackerUnit.TREATER_SEPARATOR) / 1e5, rig.pressure(HydroCrackerUnit.CRACKER_SEPARATOR) / 1e5, rig.crossing(HydroCrackerUnit.MAKEUP), rig.bled(), rig.crossing(HydroCrackerUnit.PURGE), recycled[0], recycled[1],
                    1e6 * n, conversion, 100 * sulfide[0], 100 * sulfide[1], 1e6 * ammonia, closure);
            IChemE.LOGGER.info("hydro_cracker holds {} kg; no stock: lines {} kg, junctions {} kg", rig.parts(), rig.inLines(), rig.buffers());
            for (var s : rig.plant.world.diagnosticSnapshots()) {
                var w = rig.work.getOrDefault(s.id(), new long[4]);
                IChemE.LOGGER.info("hydro_cracker island={} nodes={} pipes={} compounds={} solves={} substeps={} rejected={} advanced_without_solve={} certificate={} status={}", s.id(), s.graph().reservoirs().size(), s.graph().pipes().size(),
                        rig.plant.world.diagnosticModel(s.id()).components().size(), w[0], w[1], w[2], w[3], s.certificate().isPresent(), s.status());
            }
            return out;
        }

        private void near(List<String> out, String tag, double set) {
            double p = rig.pressure(tag) / set;
            if (!(Math.abs(p - 1) <= .02)) out.add(tag + " at " + p + " of its pressure");
        }
    }

    private static void runs(GameTestHelper helper, Run run) {
        String[] failure = {null};
        boolean[] done = {false};
        HydroCrackerRig[] rig = {null};
        Watch[] watch = {null};
        try {
            rig[0] = rig(helper, false);
            rig[0].build();
            watch[0] = new Watch(rig[0], run);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_cracker build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null && !done[0]) try {
                done[0] = watch[0].tick();
                failure[0] = watch[0].failure;
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("hydro_cracker step failed", e);
            }
            helper.assertTrue(failure[0] != null || done[0], "Waiting for the plant");
        }).thenExecute(() -> {
            var w = watch[0];
            if (w != null) IChemE.LOGGER.info("hydro_cracker run={} started={} reports={} D-502_max_bar={} at {} D-504_max_bar={} at {} bed_max_C={} failure={}", run, w.started, w.reports, w.drums[0] / 1e5, w.at[0], w.drums[1] / 1e5, w.at[1],
                    w.bed - 273.15, failure[0]);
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
