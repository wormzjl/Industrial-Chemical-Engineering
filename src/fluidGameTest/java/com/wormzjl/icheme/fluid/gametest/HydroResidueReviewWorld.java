package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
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

    /** The unit built and joined, its controls cabled, nothing set. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue-rig")
    public static void theResidueUnitJoins(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue-rig")) UnitRun.joins(helper, () -> built(helper, List.of()));
    }

    /** The unit comes up by its own controls and stands; the hydrogen supply off and back, then the feed. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue")
    public static void theResidueUnitRuns(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue")) UnitRun.run(helper, () -> new Residue(built(helper, List.of()), HydroResidueUnit.MAKEUP, HydroResidueUnit.FEED));
    }

    /** The unit on catalyst 1,000 h old. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-hydro-residue-aged")
    public static void theResidueUnitRunsOnAgedCatalyst(GameTestHelper helper) {
        if (!ReviewBatch.skipped(helper, "review-hydro-residue-aged")) UnitRun.run(helper, () -> new Residue(built(helper, agedCatalyst())));
    }

    private static HydroResidueRig built(GameTestHelper helper, List<CatalystState> aged) {
        var rig = rig(helper, aged);
        rig.build();
        return rig;
    }

    private static final double FEED_BAND = .05;
    /**
     * The most D-401 may show at rest, K: 340 C, from where the thermal cracking record runs, for the drum holds residue for minutes. On the way up more ends the run; in a report it
     * is a finding; in an outage and its return it is neither (a short upset cracks a thousandth of the oil, and no wall, hold or trip hangs on it): the peak and what cracks are logged.
     * The most a low-pressure separator may, Pa.
     */
    private static final double HOT_LIMIT = 613.15, DRUM_LIMIT = 8e5;
    /** The feed's sulfur and vanadium that must go; the feed's share its two oils make; hydrogen in D-402's gas (91 % on the sheet: the loop is purged of its light gas, not purified); H2S in the fuel oil, kg/kg, and in the gas to the reactor, by moles; the closure of the mass. */
    private static final double REMOVED = .75, YIELD = .97, HYDROGEN = .90, OIL_SULFIDE = 50e-6, GAS_SULFIDE = 5e-4, CLOSURE = .01;
    /** Hydrogen sulfide's mass over its sulfur's. */
    private static final double SULFIDE_PER_SULFUR = 34.081 / 32.06;

    private static final class Residue extends UnitRun<HydroResidueRig> {
        /** As the report began: what the plant had taken less given, what it held, the coke and the drums' oil, kg. */
        private double in, held, coke, oil;
        private final Map<String, Double> crossed = new HashMap<>();

        Residue(HydroResidueRig rig, String... outages) {
            super("U-400", rig, outages.length == 0 ? List.of() : java.util.stream.Stream.concat(java.util.stream.Stream.of(Outage.solvent(rig)),
                    java.util.Arrays.stream(outages).map(s -> s.equals(HydroResidueUnit.MAKEUP) ? Outage.hydrogen(rig, s) : new Outage(s, 600, null, () -> RigWatch.supply(rig, s, false), () -> RigWatch.supply(rig, s, true)))).toList());
        }

        @Override
        String status() {
            return rig.status();
        }

        @Override
        List<String> reactors() {
            return List.of(HydroResidueUnit.REACTOR, HydroResidueUnit.SECOND_REACTOR);
        }

        @Override
        void limits() {
            for (var tag : List.of(HydroResidueUnit.HOT_FLASH, HydroResidueUnit.COLD_FLASH)) if (rig.pressure(tag) >= DRUM_LIMIT) failure = tag + " reached " + rig.pressure(tag) / 1e5 + " bar";
            double kelvin = rig.hotSeparatorKelvin();
            long now = rig.plant.world.onlineTick();
            if (phase == 0 && kelvin > HOT_LIMIT) failure = "D-401 reached " + (kelvin - 273.15) + " C";
            if (kelvin > peak) {
                peak = kelvin;
                peakAt = now;
            }
            if (kelvin > HOT_LIMIT) {
                double[] hot = rig.hotOil();
                double seconds = seen < 0 ? 0 : rig.plant.world.time().seconds(now - seen);
                if (over == 0) through = hot[0];
                over += seen < 0 ? 0 : now - seen;
                through += hot[1] * seconds;
                cracked += hot[0] * hot[2] * seconds;
            }
            seen = now;
        }

        /** D-401 since the phase began: its peak, K, and when; the ticks over {@link #HOT_LIMIT}, the oil it held and passed in them and what of it cracked, kg. The last look's tick. */
        private double peak, through, cracked;
        private long peakAt, over, seen = -1;

        @Override
        void summary(long now) {
            super.summary(now);
            IChemE.LOGGER.info("unit_run U-400 phase={} D-401 peak {} C at t={}, over {} C for {} ticks; at most {} kg of the {} kg of oil it held and passed in them cracked, {} %", phase, peak - 273.15, peakAt, HOT_LIMIT - 273.15, over, cracked, through,
                    through > 0 ? 100 * cracked / through : 0);
            peak = through = cracked = 0;
            peakAt = over = 0;
        }

        @Override
        void open() {
            in = rig.imbalance();
            held = rig.held();
            coke = laidCoke();
            oil = rig.oil(HydroResidueRig.DRUM_TAGS);
            for (var stream : List.of(HydroResidueUnit.FEED, HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE))
                for (var tag : new String[]{null, "sulfur", "vanadium"}) crossed.put(stream + "/" + tag, total(stream, tag));
        }

        /** The coke on both reactors' catalyst, kg. */
        private double laidCoke() {
            return rig.coke(HydroResidueUnit.REACTOR) + rig.coke(HydroResidueUnit.SECOND_REACTOR);
        }

        /** The kg of {@code tag} (null: of everything) that crossed the boundaries {@code streams} since the report began, into the plant above 0. */
        private double crossed(String tag, String... streams) {
            double sum = 0;
            for (var stream : streams) sum += total(stream, tag) - crossed.getOrDefault(stream + "/" + tag, 0.0);
            return sum;
        }

        private double total(String stream, String tag) {
            return tag == null ? rig.booked(stream) : rig.booked(stream, tag);
        }

        /** What a report finds away from the unit's sets. */
        @Override
        List<String> misses(int report) {
            var out = new ArrayList<String>();
            double p = rig.pressure(HydroResidueUnit.COLD_SEPARATOR) / HydroResidueUnit.COLD_PRESSURE;
            if (!(Math.abs(p - 1) <= .02)) out.add("D-402 at " + p + " of its pressure");
            out.addAll(rig.offLevels());
            out.addAll(rig.absorberMisses());
            out.addAll(rig.ventMisses());
            out.addAll(rig.washMisses());
            if (rig.hotSeparatorKelvin() > HOT_LIMIT) out.add("D-401 at " + (rig.hotSeparatorKelvin() - 273.15) + " C");
            double feed = crossed(null, HydroResidueUnit.FEED), laid = laidCoke() - coke;
            double rate = feed / rig.plant.world.time().seconds(rig.plant.world.onlineTick() - opened), asked = rig.feed();
            if (!(Math.abs(rate / asked - 1) <= FEED_BAND)) out.add("feed " + rate + " kg/s for " + asked);
            // What the unit makes: the oil that left, without its water, and what the drums hold more.
            double oils = rig.oil(HydroResidueRig.DRUM_TAGS) - oil;
            for (var stream : List.of(HydroResidueUnit.FUEL_OIL, HydroResidueUnit.DISTILLATE)) oils -= crossed(null, stream) * (1 - RigWatch.share(rig, stream, "Water"));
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
                    hydrogen, rig.lightShare(), closure, kept, laidCoke() - coke);
            return out;
        }
    }

    /** R-401's catalyst, then R-402's, after {@link HydroResidueUnit#COKED_HOURS} on the stored sheet's streams, the oil at the inlet that catalyst needs, into R-402 as much hotter as into R-401: as the sheet's {@code age_hours} lays it ({@link BedLife#aged}). */
    private static List<CatalystState> agedCatalyst() {
        var catalog = MaterialRuntime.active();
        try {
            var body = SheetBody.unpack(HydroResidueUnit.simulatorCase());
            var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
            var streams = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams();
            var thermo = new EngineBedThermo(model);
            var axis = thermo.axis(model.tagModel().tags());
            var between = streams.get(HydroResidueUnit.BETWEEN);
            var out = new ArrayList<CatalystState>();
            for (boolean second : new boolean[]{false, true}) {
                var sheet = second ? HydroResidueUnit.secondReactor() : HydroResidueUnit.reactor();
                var design = TrickleBedUnit.filled(sheet, catalog.catalysts());
                var feed = second ? bed(model, between, between.temperature() + HydroResidueUnit.COKED_INLET - HydroResidueUnit.REACTOR_INLET, false) : bed(model, streams.get(HydroResidueUnit.CHARGE), HydroResidueUnit.COKED_INLET, false);
                var hydrogen = bed(model, streams.get(second ? HydroResidueUnit.INTERSTAGE : HydroResidueUnit.HYDROGEN), Double.NaN, true);
                var quench = bed(model, streams.get(second ? HydroResidueUnit.QUENCH_2 : HydroResidueUnit.QUENCH), Double.NaN, true);
                double[] sets = design.sets().quenchKilogramsPerSecond();
                // The sheet's quench line carries what its valves pass together: each takes its share of it.
                double all = java.util.Arrays.stream(sets).sum();
                var takes = new ArrayList<BedStream>();
                for (double set : sets) takes.add(quench.times(set / all));
                var pellets = sheet.zones().stream().map(zone -> Pellet.of(zone.catalyst().orElseThrow(), catalog.catalysts())).toList();
                out.addAll(BedLife.aged(pellets, Collections.nCopies(pellets.size(), HydroCatalysts.LOADED), HydroResidueUnit.COKED_HOURS, (span, worn) -> {
                    var solved = (BedSolve.Solved) BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.bedReactions(), axis,
                            BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), worn, feed, hydrogen, takes, span), thermo, () -> {
                    });
                    return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
                }));
            }
            return List.copyOf(out);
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
