package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.Npsh;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-500 on its sheet, without a world (batch 2026-12-23-test-world-hydroprocessing, P2b): the settled sheet closes its balances and
 * makes its products at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class HydroCrackerUnitTest {
    /** The most a bed may rise, K: the treater's, and the cracker's, which would run away on more. */
    private static final double RISE = 55, CRACKER_RISE = 20;
    private static final HydroChecks.Edge EDGE = new HydroChecks.Edge(HydroCrackerUnit.FEED, HydroCrackerUnit.MAKEUP, 6e-3, List.of(HydroCrackerUnit.TREATER, HydroCrackerUnit.CRACKER),
            List.of(HydroCrackerUnit.PURGE, HydroCrackerUnit.PURIFIER_OFF_GAS, HydroCrackerUnit.SOUR_WATER, HydroCrackerUnit.SOUR_WATER_2, HydroCrackerUnit.DRUM_GAS, HydroCrackerUnit.FLASH_GAS, HydroCrackerUnit.OFF_GAS, HydroCrackerUnit.NAPHTHA,
                    HydroCrackerUnit.COLUMN_WATER, HydroCrackerUnit.JET, HydroCrackerUnit.DIESEL, HydroCrackerUnit.UNCONVERTED, LoopAbsorber.RICH));

    private static HydroSizing.Case fresh;

    @BeforeAll
    static void run() {
        fresh = HydroSizing.rated(HydroSizing.holding(young(), HydroCrackerUnit.COLUMN, HydroCrackerUnit.SIZED));
    }

    private static Flowsheet young() {
        return HydroUnitSheets.cracker(HydroSizing.CATALOG, HydroUnitSheets.GAS_OIL, 0, HydroCrackerUnit.TREATER_INLET, HydroCrackerUnit.CRACKER_HYDROGEN_INLET, HydroCrackerUnit.MAKEUP_FLOW);
    }

    private static Flowsheet old() {
        return HydroUnitSheets.cracker(HydroSizing.CATALOG, HydroUnitSheets.GAS_OIL, HydroCrackerUnit.COKED_HOURS, HydroCrackerUnit.COKED_INLET, HydroCrackerUnit.COKED_HYDROGEN_INLET, HydroCrackerUnit.COKED_MAKEUP_FLOW);
    }

    @Test
    void theFeedIsTheVacuumUnitsGasOils() {
        var feed = fresh.stream(HydroCrackerUnit.FEED);
        assertEquals(26.395, feed.mass(), .01);
        assertEquals(.01385, fresh.tag(HydroCrackerUnit.FEED, "sulfur") / feed.mass(), 1e-4);
        assertEquals(753e-6, fresh.tag(HydroCrackerUnit.FEED, "nitrogen") / feed.mass(), 5e-6);
    }

    /** Each frame's motor turns it at its set flow with a fifth to spare, at the sheet's torque; based at the frame's rated speed it would stall. */
    @Test
    void theCompressorsMotorsTurnThemAtTheirSetFlows() {
        turns(HydroCrackerUnit.TREATER_COMPRESSOR, "suction gas", HydroCrackerRig.TREATER_VOLUME, HydroCrackerRig.TREATER_KILOWATTS, HydroCrackerRig.TREATER_SPEED, 420, 7900);
        turns(HydroCrackerUnit.CRACKER_COMPRESSOR, HydroCrackerUnit.RECYCLE_2, HydroCrackerRig.CRACKER_VOLUME, HydroCrackerRig.CRACKER_KILOWATTS, HydroCrackerRig.CRACKER_SPEED, 642, 5821);
    }

    private static void turns(String tag, String suction, double volume, double kilowatts, double base, double speed, double newtonMetres) {
        var frame = HydroCrackerUnit.SIZED.shape(tag);
        double rated = UnitRatings.compressorSpeed(frame.diameter()), rpm = rated * volume / UnitDesign.displacement(frame);
        double sheet = rated * fresh.stream(suction).state().volume() / UnitDesign.displacement(frame), torque = Motor.torque(fresh.run().reports().get(tag).readings().get("power"), sheet);
        assertEquals(speed, rpm, 2, tag);
        assertEquals(newtonMetres, torque, .02 * newtonMetres, tag);
        double needs = torque * rpm * Math.PI / 30;
        assertTrue(Motor.availablePower(1000 * kilowatts, base, rpm) >= 1.2 * needs, () -> tag + " needs " + needs + " W");
        assertTrue(Motor.availablePower(1000 * kilowatts, rated, rpm) < needs, () -> tag + "'s motor based at the rated speed");
    }

    /** P-502 lifts boiling oil: what it needs over its suction stands under the height its rig asserts. */
    @Test
    void theOilPumpsSuctionStandsUnderItsDrum() {
        var duty = HydroCrackerUnit.SIZED.shape(HydroCrackerUnit.OIL_PUMP).duty();
        assertEquals(3.8, Npsh.rated(duty.flow() / 3600, Motor.ratedSpeed(2), 1).required(HydroCrackerRig.OIL_VOLUME), .3);
        assertTrue(Npsh.rated(duty.flow() / 3600, Motor.ratedSpeed(2), 1).required(HydroCrackerRig.OIL_VOLUME) < HydroCrackerRig.SUCTION_HEAD);
    }

    @Test
    void theSheetClosesItsBalances() {
        HydroChecks.closes(fresh, EDGE);
        // The wash waters enter below their lines' pressure on the sheet, D-502's oil boils, the quench lines carry more than the valves take.
        assertEquals(Set.of(HydroCrackerUnit.WASH_MIXER + " mixer.pressures", HydroCrackerUnit.WASH_MIXER_2 + " mixer.pressures", HydroCrackerUnit.OIL_PUMP + " pump.bubble_point",
                HydroCrackerUnit.TREATER + " trickle_bed.quench_round", HydroCrackerUnit.TREATER + " trickle_bed.solubility_extrapolated", HydroCrackerUnit.CRACKER + " trickle_bed.quench_round"),
                HydroChecks.warnings(fresh.run()));
    }

    /** What the unit makes, against section 1 of HYDROPROCESSING_PLAN.md within 10 %; the cracker's first bed, 7 K there, rises 7.3 K: D-501's water holds the ammonia as ammonium bisulfide, so nothing slows the bed and its hydrogen comes at 405 °C, not 460 (2026-12-26). */
    @Test
    void theSheetMakesThePlansProducts() {
        assertEquals(.58, fresh.reading(HydroCrackerUnit.CRACKER, TrickleBedUnit.CONVERSION), .058, "conversion");
        double reacted = EDGE.reacted(fresh), purged = fresh.moles(HydroCrackerUnit.PURGE, "Hydrogen"), off = fresh.moles(HydroCrackerUnit.PURIFIER_OFF_GAS, "Hydrogen");
        assertEquals(278, reacted, 27.8, "hydrogen reacted");
        assertEquals(10.5, purged, 1.05, "hydrogen purged");
        assertEquals(10.1, off, 1.01, "hydrogen in the purifier's off gas");
        assertEquals(34, HydroCrackerUnit.MAKEUP_FLOW - reacted - purged - off, 3.4, "hydrogen dissolved");
        assertEquals(HydroCrackerUnit.RECYCLE_FLOW, fresh.stream(HydroCrackerUnit.RECYCLE).total(), .002 * HydroCrackerUnit.RECYCLE_FLOW, "the treating loop's set flow");
        HydroChecks.treats(fresh, HydroCrackerUnit.ABSORBER, HydroCrackerUnit.PURIFIER_FEED, HydroCrackerUnit.PURIFIER_FLOW, 3);
        assertEquals(.00025, fresh.moles(HydroCrackerUnit.RECYCLE_2, "HydrogenSulfide") / HydroCrackerUnit.RECYCLE_FLOW_2, .00003, "hydrogen sulfide in the cracking loop");
        assertEquals(4.9, fresh.stream(HydroCrackerUnit.NAPHTHA).mass(), .49);
        assertEquals(4.3, fresh.stream(HydroCrackerUnit.JET).mass(), .43);
        assertEquals(5.4, fresh.stream(HydroCrackerUnit.DIESEL).mass(), .54);
        assertEquals(11.5, fresh.stream(HydroCrackerUnit.UNCONVERTED).mass(), 1.15);
        assertEquals(48, fresh.reading(HydroCrackerUnit.TREATER, TrickleBedUnit.zone(1, TrickleBedUnit.RISE)), 4.8);
        assertEquals(7.3, fresh.reading(HydroCrackerUnit.CRACKER, TrickleBedUnit.zone(0, TrickleBedUnit.RISE)), .73);
        HydroChecks.loses(fresh, HydroCrackerUnit.PURGE, HydroCrackerUnit.PURIFIER_OFF_GAS, 24.5);
        inSpecification(fresh, .45);
        HydroChecks.products(HydroCrackerUnit.SIZED.fresh(), HydroSizing.products(fresh));
    }

    /** The feed exchanger and the condenser are the smallest shells there are; R-501's beds rise over the lamp's 30 K; the half-boiled column feed takes two lines. */
    @Test
    void everySizeIsGreenOrNamed() {
        assertEquals(Set.of(HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.TREATER, HydroCrackerUnit.COLUMN + "/condenser", "product oil 2"), fresh.offGreen().keySet(), () -> fresh.offGreen().toString());
        HydroCrackerUnit.SIZED.units().forEach((tag, size) -> {
            if (!(size instanceof ValveSizing.Size)) assertNotNull(HydroCrackerUnit.SIZED.shape(tag), tag);
        });
        // Each heater holds what it fires at most, on fresh or on aged catalyst, with 20 % spare.
        HydroCrackerUnit.SIZED.fires().forEach((tag, fire) -> assertTrue(((HeaterSizing.Size) HydroCrackerUnit.SIZED.size(tag)).held() * 1e6 >= 1.2 * fire.duty(), tag));
        assertEquals(EquipmentShape.Kind.TRICKLE_BED_REACTOR, HydroCrackerUnit.SIZED.shape(HydroCrackerUnit.CRACKER).kind());
        assertEquals(new ReactorSizing.Size(HydroCrackerUnit.treater()), fresh.sized().units().get(HydroCrackerUnit.TREATER).size());
        assertEquals(new ReactorSizing.Size(HydroCrackerUnit.cracker()), fresh.sized().units().get(HydroCrackerUnit.CRACKER).size());
    }

    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(HydroCrackerUnit.CASE, fresh.sheet(), fresh.run());
    }

    /** The column's rig: every unit on its plot, both side draws on their lines, and its design solves at the sheet's feed, which is under the most it takes. */
    @Test
    void theColumnIsDesignedOverItsFeed() {
        var options = HydroCrackerUnit.options(HydroSizing.CATALOG, HydroCrackerUnit.SIZED);
        assertEquals(1, options.layout().condenser().size());
        assertEquals(Set.of("offgas", "distillate", "water", "draw1", "draw2", CrudeUnitPlant.BOTTOMS), options.productBores().keySet());
        HydroChecks.solvesAtTheSheetsFeed(options.design().apply(HydroSizing.CATALOG), HydroCrackerUnit.SIZED.column());
    }

    /**
     * At the built sizes the unit stays in specification on 7,000 h old catalyst, both reactors' temperatures raised; and Size all on the unsized
     * sheet, on fresh and on that catalyst, gives the constants and the bypasses' shares.
     */
    @Test
    void theUnitHoldsCokedCatalystAndIsSizedAgain() {
        var coked = HydroSizing.rated(HydroSizing.holding(old(), HydroCrackerUnit.COLUMN, HydroCrackerUnit.SIZED));
        HydroChecks.closes(coked, EDGE);
        HydroChecks.loses(coked, HydroCrackerUnit.PURGE, HydroCrackerUnit.PURIFIER_OFF_GAS, 51.5);
        inSpecification(coked, .25);
        // A third less naphtha turns the reflux pump down to 52 % of its rating; the feed of H-503 takes two lines, as on fresh catalyst.
        assertEquals(Set.of(HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.TREATER, HydroCrackerUnit.COLUMN + "/condenser", HydroCrackerUnit.COLUMN + "/reflux pump", "product oil 2"),
                coked.offGreen().keySet(), () -> coked.offGreen().toString());

        var first = CompletableFuture.supplyAsync(() -> HydroSizing.sizedAll(young()));
        var second = HydroSizing.sizedAll(old(), coked.run());
        HydroChecks.sizes(HydroCrackerUnit.SIZED, HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.CRACKER, first.join(), second)));
        HydroChecks.absorber(HydroCrackerUnit.ABSORBER, first.join(), second);
        assertEquals(Set.of(HydroCrackerUnit.FEED_EXCHANGER, HydroCrackerUnit.LETDOWN_EXCHANGER, HydroCrackerUnit.OIL_EXCHANGER), HydroCrackerUnit.BYPASSES.keySet());
        bypass(HydroCrackerUnit.FEED_EXCHANGER, first.join(), second, HydroCrackerUnit.TREATED, "feed 1", "feed 2");
        bypass(HydroCrackerUnit.LETDOWN_EXCHANGER, first.join(), second, "treated 5", "flashing oil 1", HydroCrackerUnit.DRUM_FEED);
        bypass(HydroCrackerUnit.OIL_EXCHANGER, first.join(), second, HydroCrackerUnit.CRACKED, "clean oil 2", HydroCrackerUnit.CLEAN_CHARGE);
    }

    private static void bypass(String tag, HydroSizing.Case fresh, HydroSizing.Case coked, String hot, String in, String out) {
        HydroChecks.bypass(HydroCrackerUnit.BYPASSES.get(tag), HydroCrackerUnit.SIZED, tag, fresh, coked, hot, in, out);
    }

    /** P6's limits, the conversion as the reactor reads it: the column's side draws are set flows, so its bottoms do not show it. At least 2.5 % of the make-up leaves in the purge, and neither reactor's gas holds over 0.05 % of hydrogen sulfide. */
    private static void inSpecification(HydroSizing.Case at, double conversion) {
        double reached = at.reading(HydroCrackerUnit.CRACKER, TrickleBedUnit.CONVERSION);
        assertTrue(reached >= conversion && reached <= .7, () -> "R-502 converts " + reached);
        double nitrogen = at.tag(HydroCrackerUnit.CLEAN_OIL, "nitrogen") / at.stream(HydroCrackerUnit.CLEAN_OIL).mass();
        assertTrue(nitrogen <= 3e-6, () -> "R-502's oil holds " + nitrogen * 1e6 + " ppm nitrogen");
        assertTrue(at.moles(HydroCrackerUnit.RECYCLE_2, "Ammonia") / HydroCrackerUnit.RECYCLE_FLOW_2 <= 10e-6);
        assertTrue(at.moles(HydroCrackerUnit.PURGE, "Hydrogen") >= .025 * at.moles(HydroCrackerUnit.MAKEUP, "Hydrogen"));
        HydroChecks.sulfide(at, HydroCrackerUnit.TREAT_GAS);
        HydroChecks.sulfide(at, HydroCrackerUnit.TREAT_GAS_2);
        HydroChecks.rises(at, HydroCrackerUnit.TREATER, HydroCrackerUnit.TREATER_BEDS.size(), RISE);
        HydroChecks.rises(at, HydroCrackerUnit.CRACKER, HydroCrackerUnit.CRACKER_BEDS.size(), CRACKER_RISE);
    }
}
