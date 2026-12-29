package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.machine.Motor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-400 on its sheet, without a world (batch 2026-12-23-test-world-hydroprocessing, P2b): the settled sheet closes its balances and
 * makes its products at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class HydroResidueUnitTest {
    /** The most a bed may rise, K. */
    private static final double RISE = 25;
    private static final HydroChecks.Edge EDGE = new HydroChecks.Edge(HydroResidueUnit.FEED, HydroResidueUnit.MAKEUP, 6e-3, List.of(HydroResidueUnit.REACTOR, HydroResidueUnit.SECOND_REACTOR), List.of(HydroResidueUnit.FUEL_OIL,
            HydroResidueUnit.DISTILLATE, HydroResidueUnit.NAPHTHA, HydroResidueUnit.OFF_GAS, HydroResidueUnit.FLASH_GAS, LoopAbsorber.PURGE, HydroResidueUnit.SOUR_WATER, HydroResidueUnit.OVERHEAD_WATER,
            HydroResidueUnit.FRACTIONATOR_WATER, LoopAbsorber.RICH));
    private static final HydroUnitSheets.Oil OIL = HydroUnitSheets.RESIDUE.times(HydroResidueUnit.FEED_SHARE);

    private static HydroSizing.Case fresh;

    @BeforeAll
    static void run() {
        fresh = HydroSizing.rated(HydroSizing.holding(sheet(0, HydroResidueUnit.REACTOR_INLET), null, HydroResidueUnit.SIZED));
    }

    private static Flowsheet sheet(double hours, double inlet) {
        return HydroUnitSheets.residue(HydroSizing.CATALOG, OIL, hours, inlet, hours > 0 ? HydroResidueUnit.COKED_MAKEUP_FLOW : HydroResidueUnit.MAKEUP_FLOW);
    }

    @Test
    void theFeedIsAThirdOfTheCrudeUnitsResidue() {
        var feed = fresh.stream(HydroResidueUnit.FEED);
        assertEquals(31.965, feed.mass(), .01);
        assertEquals(.02312, fresh.tag(HydroResidueUnit.FEED, "sulfur") / feed.mass(), 1e-4);
        assertEquals(66.5e-6, fresh.tag(HydroResidueUnit.FEED, "vanadium") / feed.mass(), .5e-6);
        assertEquals(24.9e-6, fresh.tag(HydroResidueUnit.FEED, "nickel") / feed.mass(), .5e-6);
    }

    @Test
    void theMakeupIsLiftedFromTheHeader() {
        HydroChecks.compresses(fresh, HydroResidueUnit.TRAIN, HydroResidueUnit.SIZED, HydroResidueUnit.LOOP_PRESSURE);
    }

    @Test
    void theSheetClosesItsBalances() {
        HydroChecks.closes(fresh, EDGE);
        // The make-up comes 5 % over the loop, which the plant's valve takes down.
        assertEquals(Set.of(HydroResidueUnit.MAKEUP_MIXER + " mixer.pressures", HydroResidueUnit.REACTOR + " trickle_bed.quench_round", HydroResidueUnit.REACTOR + " trickle_bed.solubility_extrapolated",
                        HydroResidueUnit.SECOND_REACTOR + " trickle_bed.quench_round", HydroResidueUnit.SECOND_REACTOR + " trickle_bed.solubility_extrapolated"),
                HydroChecks.warnings(fresh.run()));
    }

    /**
     * What the unit makes, within 10 %: HYDROPROCESSING_REALISM_PLAN.md 6.14.
     */
    @Test
    void theSheetMakesThePlansProducts() {
        removes(fresh, .996, .908, .843);
        double reacted = EDGE.reacted(fresh), purged = fresh.moles(LoopAbsorber.PURGE, "Hydrogen");
        assertEquals(162, reacted, 16, "hydrogen reacted");
        assertEquals(9.1, purged, .9, "hydrogen purged");
        assertEquals(21.9, HydroResidueUnit.MAKEUP_FLOW - reacted - purged, 2.3, "hydrogen dissolved");
        assertEquals(HydroResidueUnit.RECYCLE_FLOW, fresh.stream(HydroResidueUnit.RECYCLE).total(), .002 * HydroResidueUnit.RECYCLE_FLOW, "the compressor's set flow");
        HydroChecks.treats(fresh, HydroResidueUnit.ABSORBER, 2);
        HydroChecks.sulfide(fresh, HydroResidueUnit.TREAT_GAS);
        assertEquals(27.05, fresh.stream(HydroResidueUnit.FUEL_OIL).mass(), 2.7);
        assertEquals(2.79, fresh.stream(HydroResidueUnit.DISTILLATE).mass(), .28);
        assertEquals(1.14, fresh.stream(HydroResidueUnit.NAPHTHA).mass(), .11);
        double light = 0;
        for (String id : List.of("Methane", "Ethane", "Propane", "Isobutane", "N-butane"))
            light += EDGE.moles(fresh, id) * HydroSizing.MODEL.molecularWeights()[HydroSizing.MODEL.components().indexOf(id)];
        assertEquals(.0089, light / fresh.stream(HydroResidueUnit.FEED).mass(), .0009, "light gas");
        for (var reactor : Map.of(HydroResidueUnit.REACTOR, new double[]{12.4, 15, 13.5}, HydroResidueUnit.SECOND_REACTOR, new double[]{19.3, 11.2, 11}).entrySet())
            for (int bed = 0; bed < reactor.getValue().length; bed++) {
                double rise = reactor.getValue()[bed];
                assertEquals(rise, fresh.reading(reactor.getKey(), TrickleBedUnit.zone(bed, TrickleBedUnit.RISE)), .1 * rise, reactor.getKey() + " bed " + (bed + 1));
            }
        HydroChecks.purges(fresh, "U-400", HydroResidueUnit.RECYCLE_FLOW);
        inSpecification(fresh);
        HydroChecks.products(HydroResidueUnit.SIZED.fresh(), HydroSizing.products(fresh));
    }

    /** T-402's reflux pump is the smallest there is and T-403's condenser one size of shell over its duty; the two let-down oils boil on their way to T-402 and take two runs of pipe. */
    private static final Set<String> NAMED = Set.of(HydroResidueUnit.STRIPPER + "/reflux pump", HydroResidueUnit.FRACTIONATOR + "/condenser", "hot oil 4", "cold oil 4");

    @Test
    void everySizeIsGreenOrNamed() {
        assertEquals(NAMED, fresh.offGreen().keySet(), () -> fresh.offGreen().toString());
        HydroResidueUnit.SIZED.units().forEach((tag, size) -> {
            if (!(size instanceof ValveSizing.Size)) assertNotNull(HydroResidueUnit.SIZED.shape(tag), tag);
        });
        assertEquals(EquipmentShape.Kind.TRICKLE_BED_REACTOR, HydroResidueUnit.SIZED.shape(HydroResidueUnit.REACTOR).kind());
        assertEquals(new ReactorSizing.Size(HydroResidueUnit.reactor()), fresh.sized().units().get(HydroResidueUnit.REACTOR).size());
        assertEquals(new ReactorSizing.Size(HydroResidueUnit.secondReactor()), fresh.sized().units().get(HydroResidueUnit.SECOND_REACTOR).size());
    }

    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(HydroResidueUnit.CASE, fresh.sheet(), fresh.run());
    }

    /** K-401's motor turns the frame at its set flow with a fifth to spare: a motor based at the frame's rated 738 rpm would stall. */
    @Test
    void theCompressorsMotorTurnsItAtItsSetFlow() {
        var frame = HydroResidueUnit.SIZED.shape(HydroResidueUnit.COMPRESSOR);
        double rated = UnitRatings.compressorSpeed(frame.diameter()), rpm = rated * HydroResidueRig.RECYCLE_VOLUME / UnitDesign.displacement(frame);
        double needs = fresh.run().reports().get(HydroResidueUnit.COMPRESSOR).readings().get("power"), motor = 1000 * HydroResidueRig.COMPRESSOR_KILOWATTS;
        assertEquals(738.5, rated, .1);
        assertEquals(411.4, rpm, 1);
        assertEquals(10040, Motor.torque(needs, rpm), 200);
        assertTrue(Motor.availablePower(motor, HydroResidueRig.COMPRESSOR_SPEED, rpm) >= 1.2 * needs, () -> "needs " + needs + " W");
        assertTrue(Motor.availablePower(motor, rated, rpm) < needs, "a motor based at the rated speed");
    }

    /** Size all on the unsized sheet, on fresh and on 1,000 h old catalyst, gives the constants; and the unit at these sizes stays in specification with the old catalyst. */
    @Test
    void theUnitIsSizedAgainAndHoldsCokedCatalyst() {
        var young = CompletableFuture.supplyAsync(() -> HydroSizing.sizedAll(sheet(0, HydroResidueUnit.REACTOR_INLET)));
        var held = CompletableFuture.supplyAsync(() -> HydroSizing.rated(HydroSizing.holding(sheet(HydroResidueUnit.COKED_HOURS, HydroResidueUnit.COKED_INLET), null, HydroResidueUnit.SIZED)));
        var old = HydroSizing.sizedAll(sheet(HydroResidueUnit.COKED_HOURS, HydroResidueUnit.COKED_INLET));
        HydroChecks.sizes(HydroResidueUnit.SIZED, HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.RESIDUE, young.join(), old)));
        HydroChecks.absorber(HydroResidueUnit.ABSORBER, young.join(), old);
        assertEquals(Set.of(HydroResidueUnit.FEED_EXCHANGER), HydroResidueUnit.BYPASSES.keySet());
        HydroChecks.bypass(HydroResidueUnit.BYPASSES.get(HydroResidueUnit.FEED_EXCHANGER), HydroResidueUnit.SIZED, HydroResidueUnit.FEED_EXCHANGER, young.join(), old, "effluent 2", "feed 1", "feed 2");

        var coked = held.join();
        HydroChecks.closes(coked, EDGE);
        removes(coked, .958, .761, .573);
        HydroChecks.sulfide(coked, HydroResidueUnit.TREAT_GAS);
        inSpecification(coked);
        assertEquals(NAMED, coked.offGreen().keySet(), () -> coked.offGreen().toString());
    }

    private static void removes(HydroSizing.Case at, double sulfur, double vanadium, double nickel) {
        assertAll(Map.of("sulfur", sulfur, "vanadium", vanadium, "nickel", nickel).entrySet().stream().map(tag -> () -> assertEquals(tag.getValue(), removed(at, tag.getKey()), .02, tag.getKey())));
    }

    /** The share of the feed's tag that is in none of the oils. */
    private static double removed(HydroSizing.Case at, String tag) {
        return 1 - (at.tag(HydroResidueUnit.FUEL_OIL, tag) + at.tag(HydroResidueUnit.DISTILLATE, tag) + at.tag(HydroResidueUnit.NAPHTHA, tag)) / at.tag(HydroResidueUnit.FEED, tag);
    }

    /**
     * P5's limits; at least 85 % of the treated gas is hydrogen, the rest what a 1 % purge leaves of the light gas the beds make. The oils' limit guards that
     * the unit makes oil and not gas, so it is a share of the feed without the sulfur that left it: sulfur gone as hydrogen sulfide is no oil lost, and how
     * much there is depends on the crude.
     */
    private static void inSpecification(HydroSizing.Case at) {
        var fuel = at.stream(HydroResidueUnit.FUEL_OIL);
        assertTrue(removed(at, "sulfur") >= .75 && removed(at, "vanadium") >= .75);
        assertTrue(fuel.mass() + at.stream(HydroResidueUnit.DISTILLATE).mass() + at.stream(HydroResidueUnit.NAPHTHA).mass() >= .97 * (at.stream(HydroResidueUnit.FEED).mass() - removed(at, "sulfur") * at.tag(HydroResidueUnit.FEED, "sulfur")));
        assertTrue(at.moles(HydroResidueUnit.FUEL_OIL, "HydrogenSulfide") * .034081 / fuel.mass() < 50e-6);
        assertTrue(at.moles(LoopAbsorber.TREATED, "Hydrogen") / at.stream(LoopAbsorber.TREATED).total() > .85);
        HydroChecks.rises(at, HydroResidueUnit.REACTOR, HydroResidueUnit.BEDS.size(), RISE);
        HydroChecks.rises(at, HydroResidueUnit.SECOND_REACTOR, HydroResidueUnit.SECOND_BEDS.size(), RISE);
    }
}
