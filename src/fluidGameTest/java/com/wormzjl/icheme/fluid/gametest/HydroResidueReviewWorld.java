package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.HydroCatalysts;
import com.wormzjl.icheme.testworld.HydroResidueRig;
import com.wormzjl.icheme.testworld.HydroResidueUnit;
import com.wormzjl.icheme.testworld.HydroUnitSheets;
import com.wormzjl.icheme.testworld.HydroUnitStart;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * U-400, the residue hydrotreater, as a world to look at and run by hand (batch 2026-12-23-test-world-hydroprocessing, P5), as
 * {@link HydroReviewWorld}'s units: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class HydroResidueReviewWorld {
    private HydroResidueReviewWorld() {}

    /** Ticks a build's step may take: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;

    /** The unit built and joined, its controls cabled and set, its reactor loaded with aged catalyst; nothing started. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue-rig")
    public static void theResidueUnitJoins(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-hydro-residue-rig")) return;
        String[] failure = {null};
        HydroResidueRig[] rig = {null};
        int[] ticks = {0};
        try {
            rig[0] = rig(helper, List.of());
            rig[0].build();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_residue build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                if (rig[0].ready()) return;
                if (++ticks[0] > BUILD_PATIENCE) failure[0] = "still waiting for " + rig[0].missing();
            } catch (RuntimeException e) {
                failure[0] = e.getMessage();
                IChemE.LOGGER.error("hydro_residue step failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the plant");
        }).thenExecute(() -> {
            if (failure[0] == null) try {
                failure[0] = rig[0].unjoined();
                // The settings of the bypass's cascade and of P-402's loop, off, and the aged catalyst: what a refusal would else show late in a start.
                rig[0].cascades(false);
                rig[0].driveLevels(false);
                rig[0].load(HydroResidueUnit.REACTOR, HydroResidueUnit.reactor(), agedCatalyst());
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("hydro_residue settings failed", e);
            }
            IChemE.LOGGER.info("hydro_residue rig ticks={} units={} lines={} valves={} pipes={} box={} failure={}", ticks[0], rig[0] == null ? 0 : rig[0].units.size(), rig[0] == null ? 0 : rig[0].lines.size(),
                    rig[0] == null ? 0 : rig[0].valves.size(), rig[0] == null ? 0 : rig[0].plant.devices.size(), rig[0] == null ? "" : rig[0].footprint(), failure[0]);
            if (rig[0] != null) rig[0].plant.release();
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /**
     * Online ticks between two reports, and of the feed's outage; the reports in a row a pass takes; the ticks a pass may take to
     * give them: the oil of the start washes out of D-401, D-403 and D-405 in turn.
     */
    private static final int REPORT = 600, OUTAGE = 1200, REPORTS = 3, SETTLING = 24000, HELD_LIMIT = 600;
    /** Online ticks the plant's box may take to stop the oil once K-401 stands: one cycle it waits, and those that read, act and pass it on. How far the feed's rate may lie from the sheet's. */
    private static final int INTERLOCK = 400;
    private static final double FEED_BAND = .05;
    /** The most a bed may reach and the most D-401 may, K: 420 C, and its design's 340 C. The most a low-pressure separator may, Pa. */
    private static final double BED_LIMIT = 693.15, HOT_LIMIT = 613.15, DRUM_LIMIT = 8e5;
    /** The feed's sulfur and vanadium that must go; the feed's share its two oils make; hydrogen in D-402's gas; H2S in the fuel oil, kg/kg, and in the gas to the reactor, by moles; the closure of the mass. */
    private static final double REMOVED = .75, YIELD = .97, HYDROGEN = .95, OIL_SULFIDE = 50e-6, GAS_SULFIDE = 5e-4, CLOSURE = .01;
    /** Hydrogen sulfide's mass over its sulfur's. */
    private static final double SULFIDE_PER_SULFUR = 34.081 / 32.06;

    /** What a run does after its start. */
    private enum Run {
        /** The high-pressure loop, its reactor on all of the oil and the oils let down to D-403 and D-404: the start's steps alone, then K-401 off: the plant's own interlock stops the oil. */
        LOOP,
        /** The whole unit: three reports at its sets, the feed off and back, three again. */
        OUTAGE,
        /** The whole unit on catalyst 1,000 h old: three reports at its sets. */
        AGED
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue-loop")
    public static void theResidueLoopStarts(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue-loop")) runs(helper, Run.LOOP);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue")
    public static void theResidueUnitRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue")) runs(helper, Run.OUTAGE);
    }

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue-aged")
    public static void theResidueUnitRunsOnAgedCatalyst(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue-aged")) runs(helper, Run.AGED);
    }

    /** One run and what it watches. */
    private static final class Watch {
        final HydroResidueRig rig;
        final Run run;
        final HydroUnitStart start;
        String failure;
        /** 0 the start, 1 the first reports, 2 the feed's outage, 3 its return, 4 K-401 stopped, the oil to follow. */
        int phase;
        int good, reports;
        long next, begun, logged;
        /** Over the run: the hottest bed and D-401, K, D-403's and D-404's highest pressures, Pa. */
        double bed, hot;
        /** Since a phase began, and in the start since the loop was swept: D-402's lowest pressure, Pa, and the step and tick it stood at. */
        double lowest = Double.POSITIVE_INFINITY;
        String lowestAt = "";
        final double[] drums = new double[2];
        /** As the report began: what the plant had taken less given, what it held, the coke and the drums' oil, kg. */
        double in, held, coke, oil;
        final Map<String, Double> crossed = new HashMap<>();
        /** The tick the report began, and the one the interlock had stopped the oil at. */
        long opened, stopped = -1;
        boolean oiled;

        Watch(HydroResidueRig rig, Run run) {
            this.rig = rig;
            this.run = run;
            start = new HydroUnitStart("U-400", rig, run == Run.LOOP ? rig.loopSteps() : rig.steps(), true, reached -> {
                if (!reached) failure = "the start ended at its step: " + rig.status();
            });
        }

        /** The kg of {@code tag} (null: of everything) that crossed the boundaries {@code streams} since the report began, into the plant above 0. */
        double crossed(String tag, String... streams) {
            double sum = 0;
            for (var stream : streams) sum += total(stream, tag) - crossed.getOrDefault(stream + "/" + tag, 0.0);
            return sum;
        }

        private double total(String stream, String tag) {
            return tag == null ? rig.booked(stream) : rig.booked(stream, tag);
        }

        /** The last tick no network was held. */
        private long free;

        void open(long now) {
            in = rig.imbalance();
            held = rig.held();
            coke = rig.coke(HydroResidueUnit.REACTOR);
            oil = rig.oil(HydroResidueRig.DRUM_TAGS);
            for (var stream : List.of(HydroResidueUnit.FEED, HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE))
                for (var tag : new String[]{null, "sulfur", "vanadium"}) crossed.put(stream + "/" + tag, total(stream, tag));
            rig.work.clear();
            opened = now;
            next = now + REPORT;
        }

        void begin(int phase, long now) {
            IChemE.LOGGER.info("hydro_residue phase={} over at t={}: D-402 lowest {} bar at {}", this.phase, now, lowest / 1e5, lowestAt);
            lowest = Double.POSITIVE_INFINITY;
            this.phase = phase;
            begun = now;
            good = 0;
            open(now);
        }

        /** One tick; whether the run is over. */
        boolean tick() {
            long now = rig.plant.world.onlineTick();
            rig.book();
            if (phase == 0) {
                boolean over = start.tick();
                if (now >= logged && !start.state().startsWith("valves")) {
                    logged = now + 100;
                    IChemE.LOGGER.info("hydro_residue t={} step=\"{}\" {} held={}", now, start.state(), rig.status(), rig.tools.heldIslands());
                }
                extremes();
                if (!over || failure != null) return false;
                if (run == Run.LOOP) {
                    rig.tools.drive(rig.unit(HydroResidueUnit.COMPRESSOR), false);
                    bed = 0;
                    begin(4, now);
                } else begin(1, now);
                return false;
            }
            rig.tools.paced();
            extremes();
            // The plant's own box stops the oil: nothing here does.
            if (phase == 4) {
                if (stopped < 0 && rig.crossing(HydroResidueUnit.FEED) < .01) {
                    stopped = now;
                    IChemE.LOGGER.info("hydro_residue phase=4 the oil stopped {} ticks after K-401, the hottest bed at {} C until then", now - begun, bed - 273.15);
                }
                if (stopped < 0 && now - begun > INTERLOCK) failure = "the oil still runs " + INTERLOCK + " ticks after the hydrogen stopped: " + rig.status();
                if (now - begun >= OUTAGE) {
                    IChemE.LOGGER.info("hydro_residue phase=4 {} ticks after K-401: the hottest bed at most {} C, now {} C", now - begun, bed - 273.15, rig.hottest(HydroResidueUnit.REACTOR) - 273.15);
                    return true;
                }
                next = now + 1;
            }
            if (now < next) {
                if (now >= logged) {
                    logged = now + 100;
                    IChemE.LOGGER.info("hydro_residue t={} phase={} {} held={}", now, phase, rig.status(), rig.tools.heldIslands());
                }
                return false;
            }
            var misses = misses();
            IChemE.LOGGER.info("hydro_residue t={} phase={} report={} misses={} {}", now, phase, reports++, misses, rig.status());
            good = misses.isEmpty() ? good + 1 : 0;
            open(now);
            if (phase == 2) {
                rig.supply(HydroResidueUnit.FEED, true);
                begin(3, now);
            } else if (good == REPORTS) {
                IChemE.LOGGER.info("hydro_residue phase={} stands after {} ticks", phase, now - begun);
                if (phase == 3 || run == Run.AGED) return true;
                rig.supply(HydroResidueUnit.FEED, false);
                begin(2, now);
                next = now + OUTAGE;
            } else if (now - begun > SETTLING) failure = "phase " + phase + " did not come to its sets: " + misses;
            return false;
        }

        private void extremes() {
            bed = Math.max(bed, or(rig.hottest(HydroResidueUnit.REACTOR)));
            hot = Math.max(hot, or(rig.hotSeparatorKelvin()));
            // Once the start has its oil, only an outage takes it off: the interlock does not trip in between.
            double oil = rig.driven(HydroResidueUnit.CHARGE_PUMP);
            if (oil > 0) oiled = true;
            else if (oiled && phase < 2) failure = "the oil went off without an outage: " + rig.status();
            var low = List.of(HydroResidueUnit.HOT_FLASH, HydroResidueUnit.COLD_FLASH);
            for (int i = 0; i < 2; i++) {
                drums[i] = Math.max(drums[i], or(rig.pressure(low.get(i))));
                if (drums[i] >= DRUM_LIMIT) failure = low.get(i) + " reached " + drums[i] / 1e5 + " bar";
            }
            double p = rig.pressure(HydroResidueUnit.COLD_SEPARATOR);
            boolean filling = phase == 0 && (start.state().startsWith("valves") || start.state().startsWith("every") || start.state().startsWith("loop") || start.state().startsWith("the hot"));
            if (!filling && p < lowest) {
                lowest = p;
                lowestAt = (phase == 0 ? "step \"" + start.state() + "\"" : "phase " + phase) + " t=" + rig.plant.world.onlineTick();
            }
            var stuck = rig.tools.heldIslands();
            if (stuck.isEmpty()) free = rig.plant.world.onlineTick();
            else if (rig.plant.world.onlineTick() - free > HELD_LIMIT) failure = "a network stands held: " + stuck;
            // Without K-401 there is no quench: how hot the beds run is recorded, no limit of the unit's.
            if (phase != 4 && bed > BED_LIMIT) failure = "a bed reached " + (bed - 273.15) + " C";
            if (hot > HOT_LIMIT) failure = "D-401 reached " + (hot - 273.15) + " C";
        }

        private static double or(double value) {
            return Double.isFinite(value) ? value : 0;
        }

        /** What a report finds away from the unit's sets. */
        private List<String> misses() {
            var out = new ArrayList<>(rig.tools.heldIslands());
            double p = rig.pressure(HydroResidueUnit.COLD_SEPARATOR) / HydroResidueUnit.COLD_PRESSURE;
            if (!(Math.abs(p - 1) <= .02)) out.add("D-402 at " + p + " of its pressure");
            out.addAll(rig.offLevels());
            double feed = crossed(null, HydroResidueUnit.FEED), laid = rig.coke(HydroResidueUnit.REACTOR) - coke;
            double rate = feed / rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened), asked = rig.feed();
            if (!(Math.abs(rate / asked - 1) <= FEED_BAND)) out.add("feed " + rate + " kg/s for " + asked);
            // What the unit makes: the oil that left, without its water, and what the drums hold more.
            double oils = rig.oil(HydroResidueRig.DRUM_TAGS) - oil;
            for (var stream : List.of(HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE)) oils -= crossed(null, stream) * (1 - rig.share(stream, "Water"));
            double sulfur = 1 + crossed("sulfur", HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE) / crossed("sulfur", HydroResidueUnit.FEED);
            double vanadium = 1 + crossed("vanadium", HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE) / crossed("vanadium", HydroResidueUnit.FEED);
            double hydrogen = rig.gasShare(HydroResidueUnit.COLD_SEPARATOR, "Hydrogen"), sulfide = rig.dissolvedSulfur(HydroResidueUnit.FUEL_OIL) * SULFIDE_PER_SULFUR, gas = rig.hydrogenSulfideToReactor();
            double kept = rig.held() - held, closure = (rig.imbalance() - in - kept) / feed;
            if (!(sulfur >= REMOVED)) out.add("sulfur removed " + sulfur);
            if (!(vanadium >= REMOVED)) out.add("vanadium removed " + vanadium);
            // The coke counts with them: catalyst ages 17.5 times as fast as the process runs, so its coke is 17.5 times a real unit's share of the feed.
            if (!(oils + laid >= YIELD * feed)) out.add("oils " + oils / feed + " and coke " + laid / feed + " of the feed");
            if (!(hydrogen >= HYDROGEN)) out.add("hydrogen " + hydrogen);
            if (!(sulfide <= OIL_SULFIDE)) out.add("H2S in the fuel oil " + sulfide * 1e6 + " ppm");
            if (!(gas <= GAS_SULFIDE)) out.add("H2S to the reactor " + 100 * gas + " %");
            if (!(Math.abs(closure) <= CLOSURE)) out.add("mass closes to " + closure);
            IChemE.LOGGER.info("hydro_residue sulfur_removed={} vanadium_removed={} oils_of_feed={} H2S_oil_ppm={} H2S_gas_percent={} hydrogen={} C1_C3={} closure={} kept_kg={} coke_kg={}", sulfur, vanadium, oils / feed, sulfide * 1e6, 100 * gas,
                    hydrogen, rig.lightShare(), closure, kept, rig.coke(HydroResidueUnit.REACTOR) - coke);
            for (var s : rig.plant.world.diagnosticSnapshots()) {
                var n = rig.work.getOrDefault(s.id(), new long[4]);
                int compounds = rig.plant.world.diagnosticModel(s.id()).components().size();
                IChemE.LOGGER.info("hydro_residue island={} nodes={} pipes={} compounds={} solves={} substeps={} rejected={} advanced_without_solve={} status={}", s.id(), s.graph().reservoirs().size(), s.graph().pipes().size(), compounds, n[0], n[1], n[2], n[3], s.status());
            }
            return out;
        }
    }

    private static void runs(GameTestHelper helper, Run run) {
        String[] failure = {null};
        boolean[] done = {false};
        Watch[] watch = {null};
        HydroResidueRig[] rig = {null};
        try {
            rig[0] = rig(helper, run == Run.AGED ? agedCatalyst() : List.of());
            rig[0].build();
            watch[0] = new Watch(rig[0], run);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("hydro_residue build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null && !done[0]) try {
                done[0] = watch[0].tick();
                failure[0] = watch[0].failure;
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("hydro_residue step failed", e);
            }
            helper.assertTrue(failure[0] != null || done[0], "Waiting for the plant");
        }).thenExecute(() -> {
            if (watch[0] != null) IChemE.LOGGER.info("hydro_residue run={} phase={} D-403_max_bar={} D-404_max_bar={} bed_max_C={} D-401_max_C={} D-402_lowest_bar={} at {} failure={}", run, watch[0].phase, watch[0].drums[0] / 1e5, watch[0].drums[1] / 1e5,
                    watch[0].bed - 273.15, watch[0].hot - 273.15, watch[0].lowest / 1e5, watch[0].lowestAt, failure[0]);
            if (rig[0] != null) {
                rig[0].plant.world.observe(null);
                rig[0].plant.release();
            }
            helper.assertTrue(failure[0] == null, failure[0]);
        }).thenSucceed();
    }

    /** R-401's catalyst after 1,000 h on the stored sheet's streams, the oil at the inlet that catalyst needs: a bed solve every 100 h, as the sheet's {@code age_hours} lays it. */
    private static List<CatalystState> agedCatalyst() {
        var catalog = MaterialRuntime.active();
        try {
            var body = SheetBody.unpack(HydroResidueUnit.simulatorCase());
            var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
            var streams = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams();
            var thermo = new EngineBedThermo(model);
            var axis = thermo.axis(model.tagModel().tags());
            var design = TrickleBedUnit.filled(HydroResidueUnit.reactor(), catalog.catalysts());
            var feed = bed(model, streams.get(HydroResidueUnit.CHARGE), HydroResidueUnit.COKED_INLET, false);
            var hydrogen = bed(model, streams.get(HydroResidueUnit.HYDROGEN), Double.NaN, true);
            var quench = bed(model, streams.get(HydroResidueUnit.QUENCH), Double.NaN, true);
            double drawn = quench.mass(axis.molarMass()), step = TrickleBedUnit.AGE_STEP_HOURS;
            var takes = new ArrayList<BedStream>();
            for (double set : design.sets().quenchKilogramsPerSecond()) takes.add(quench.times(set / drawn));
            var pellets = HydroResidueUnit.reactor().zones().stream().map(zone -> Pellet.of(zone.catalyst().orElseThrow(), catalog.catalysts())).toList();
            return BedLife.run(pellets, Collections.nCopies(pellets.size(), HydroCatalysts.LOADED), (at, worn, mark) -> {
                var solved = (BedSolve.Solved) BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.catalyticReactions(), axis,
                        BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), worn, feed, hydrogen, takes, step), thermo, () -> {
                });
                return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
            }, HydroUnitSheets.COKED_HOURS - step, step, new double[0], Regeneration.freeCarrier(catalog.catalyticReactions())).states();
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet of U-400 is refused", e);
        }
    }

    /** {@code stream} as the bed takes it, at {@code kelvin} (NaN: its own); a gas carries nothing in its trace of cuts. */
    private static BedStream bed(FluidThermodynamics model, FlowStream stream, double kelvin, boolean gas) {
        var moles = stream.amounts();
        var kg = gas ? new double[model.tagModel().tagCount()][moles.length] : (stream.tags() == null ? model.tagModel().defaults(moles) : stream.tags()).kg();
        double enthalpy = Double.isNaN(kelvin) ? stream.state() == null ? stream.enthalpy() : stream.state().fluidEnthalpy() : model.equilibriumTP(kelvin, stream.pressure(), moles, () -> {
        }, null).fluidEnthalpy();
        return new BedStream(moles, kg, enthalpy);
    }

    /** The unit on clear ground north of the test's own structure block, as {@link HydroReviewWorld#rig(GameTestHelper, boolean)} finds it. */
    static HydroResidueRig rig(GameTestHelper helper, List<CatalystState> aged) {
        var level = helper.getLevel();
        BlockPos below = HydroResidueRig.BELOW, above = HydroResidueRig.ABOVE;
        var corner = helper.absolutePos(new BlockPos(-below.getX() + 48, 0, -above.getZ() - 22));
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 9));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (CrudeUnitPlant.clear(level, at.offset(below), at.offset(above), ground)) return HydroResidueRig.of(level, new BlockPos(at.getX(), ground, at.getZ()), aged);
        }
        throw new IllegalStateException("No clear ground for the unit north of " + corner.toShortString());
    }
}
