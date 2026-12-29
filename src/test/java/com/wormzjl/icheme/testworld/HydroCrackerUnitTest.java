package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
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
    private static final double RISE = 30, CRACKER_RISE = 22;
    private static final HydroChecks.Edge EDGE = new HydroChecks.Edge(HydroCrackerUnit.FEED, HydroCrackerUnit.MAKEUP, 6e-3, List.of(HydroCrackerUnit.TREATER, HydroCrackerUnit.CRACKER),
            List.of(LoopAbsorber.PURGE, HydroCrackerUnit.SOUR_WATER, HydroCrackerUnit.FLASH_GAS, HydroCrackerUnit.OFF_GAS, HydroCrackerUnit.NAPHTHA,
                    HydroCrackerUnit.COLUMN_WATER, HydroCrackerUnit.JET, HydroCrackerUnit.DIESEL, HydroCrackerUnit.UNCONVERTED, LoopAbsorber.RICH));

    private static HydroSizing.Case fresh;

    @BeforeAll
    static void run() {
        fresh = HydroSizing.rated(HydroSizing.holding(young(), HydroCrackerUnit.COLUMN, HydroCrackerUnit.SIZED));
    }

    private static Flowsheet young() {
        return HydroCrackerSheet.sheet(HydroSizing.CATALOG, HydroUnitSheets.GAS_OIL, 0, HydroCrackerUnit.MAKEUP_FLOW);
    }

    private static Flowsheet old() {
        return HydroCrackerSheet.sheet(HydroSizing.CATALOG, HydroUnitSheets.GAS_OIL, HydroCrackerUnit.COKED_HOURS, HydroCrackerUnit.COKED_MAKEUP_FLOW);
    }

    @Test
    void theFeedIsTheVacuumUnitsGasOils() {
        var feed = fresh.stream(HydroCrackerUnit.FEED);
        assertEquals(26.395, feed.mass(), .01);
        assertEquals(.01385, fresh.tag(HydroCrackerUnit.FEED, "sulfur") / feed.mass(), 1e-4);
        assertEquals(753e-6, fresh.tag(HydroCrackerUnit.FEED, "nitrogen") / feed.mass(), 5e-6);
    }

    /** P-502 lifts boiling oil: what it needs over its suction stands under T-501's skirt, with the line's loss to spare. */
    @Test
    void theOilPumpsSuctionStandsUnderItsColumn() {
        var duty = HydroCrackerUnit.SIZED.shape(HydroCrackerUnit.OIL_PUMP).duty();
        double needs = Npsh.rated(duty.flow() / 3600, Motor.ratedSpeed(2), 1).required(fresh.stream(HydroCrackerUnit.RECYCLE_OIL).state().volume());
        assertTrue(needs < .8 * HydroCrackerRig.SKIRT, () -> "P-502 needs " + needs + " m");
    }

    /** D-501's wash water leaves the oil of both stages at the level the rig holds, at the design flow its size is rated at, by the law the running drum follows. */
    @Test
    void theWashWaterSettlesAtTheSeparatorsLevel() {
        var oil = fresh.stream("separator oil 1");
        var water = fresh.stream(HydroCrackerUnit.SOUR_WATER);
        var size = (DrumSizing.Size) HydroCrackerUnit.SIZED.size(HydroCrackerUnit.TREATER_SEPARATOR);
        var load = HydroSizing.on(() -> DrumSizing.Load.of(fresh.stream(LoopAbsorber.GAS), oil, water, null, DesignBasis.DEFAULT, HydroSizing.thermo(), new MixtureViscosity.Workspace()));
        var drum = size.shape().fluidGeometry();
        double held = drum.volumeAt(size.diameter() * HydroCrackerRig.SEPARATOR_LEVEL / 100) - drum.bootCapacity();
        double[] numbers = Separation.numbers(drum, Separation.DROPS, new Separation.Layer(held, load.oilDensity(), load.oilViscosity(), load.oil(), load.oil()),
                new Separation.Layer(drum.bootCapacity(), load.waterDensity(), load.waterViscosity(), load.water(), load.water()));
        assertTrue(numbers[0] >= 1, () -> "the drops need " + 1 / numbers[0] + " times the oil's area");
    }

    @Test
    void theMakeupIsLiftedFromTheHeader() {
        HydroChecks.compresses(fresh, HydroCrackerUnit.TRAIN, HydroCrackerUnit.SIZED, HydroCrackerUnit.SUCTION_PRESSURE);
    }

    @Test
    void theSheetClosesItsBalances() {
        HydroChecks.closes(fresh, EDGE);
        // The wash water and the make-up enter under their lines' pressure on the sheet. The quench valves' sets add up to a little under the gas the quench splitter gives: the rest goes round.
        assertEquals(Set.of(HydroCrackerUnit.EFFLUENT_MIXER + " mixer.pressures", HydroCrackerUnit.SUCTION_MIXER + " mixer.pressures", HydroCrackerUnit.CRACKER + " trickle_bed.solubility_extrapolated",
                        HydroCrackerUnit.TREATER + " trickle_bed.quench_round", HydroCrackerUnit.CRACKER + " trickle_bed.quench_round"),
                HydroChecks.warnings(fresh.run()));
    }

    /** What the unit makes (HYDROPROCESSING_REALISM_PLAN.md 6.13), within 10 %. */
    @Test
    void theSheetMakesThePlansProducts() {
        assertEquals(.303, fresh.reading(HydroCrackerUnit.CRACKER, TrickleBedUnit.CONVERSION), .03, "conversion a pass");
        double reacted = EDGE.reacted(fresh), purged = fresh.moles(LoopAbsorber.PURGE, "Hydrogen");
        assertEquals(210, reacted, 21, "hydrogen reacted");
        assertEquals(HydroCrackerUnit.RECYCLE_FLOW, fresh.stream(HydroCrackerUnit.RECYCLE).total(), .002 * HydroCrackerUnit.RECYCLE_FLOW, "the loop's set flow");
        assertEquals(26, purged, 2.6, "hydrogen purged");
        HydroChecks.treats(fresh, HydroCrackerUnit.ABSORBER, 3);
        assertEquals(5.2, fresh.stream(HydroCrackerUnit.NAPHTHA).mass(), .52);
        assertEquals(8.6, fresh.stream(HydroCrackerUnit.JET).mass(), .86);
        assertEquals(11.6, fresh.stream(HydroCrackerUnit.DIESEL).mass(), 1.16);
        HydroChecks.purges(fresh, "U-500", HydroCrackerUnit.RECYCLE_FLOW);
        inSpecification(fresh);
        HydroChecks.products(HydroCrackerUnit.SIZED.fresh(), HydroSizing.products(fresh));
    }

    /** The condenser is the smallest shell its flow goes through; the plunger pump runs over its rated speed. */
    @Test
    void everySizeIsGreenOrNamed() {
        assertEquals(Set.of(HydroCrackerUnit.COLUMN + "/condenser", HydroCrackerUnit.WASH_PUMP), fresh.offGreen().keySet(), () -> fresh.offGreen().toString());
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
     * At the built sizes the unit stays in specification on 1,000 h old catalyst, both reactors' temperatures raised; and Size all on the unsized
     * sheet, on fresh and on that catalyst, gives the constants and the bypass's shares.
     */
    @Test
    void theUnitHoldsCokedCatalystAndIsSizedAgain() {
        var coked = HydroSizing.rated(HydroSizing.holding(old(), HydroCrackerUnit.COLUMN, HydroCrackerUnit.SIZED));
        HydroChecks.closes(coked, EDGE);
        inSpecification(coked);
        assertEquals(Set.of(HydroCrackerUnit.COLUMN + "/condenser", HydroCrackerUnit.WASH_PUMP), coked.offGreen().keySet(), () -> coked.offGreen().toString());

        var first = CompletableFuture.supplyAsync(() -> HydroSizing.sizedAll(young()));
        var second = HydroSizing.sizedAll(old(), coked.run());
        HydroChecks.sizes(HydroCrackerUnit.SIZED, HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.CRACKER, first.join(), second)));
        HydroChecks.absorber(HydroCrackerUnit.ABSORBER, first.join(), second);
        assertEquals(Set.of(HydroCrackerUnit.FEED_EXCHANGER), HydroCrackerUnit.BYPASSES.keySet());
        // The set goes up with H-501's as the catalyst ages.
        assertEquals(HydroCrackerUnit.COKED_INLET - HydroCrackerUnit.FEED_BELOW_INLET, second.stream("feed 2").temperature(), .01);
        HydroChecks.bypass(HydroCrackerUnit.BYPASSES.get(HydroCrackerUnit.FEED_EXCHANGER), HydroCrackerUnit.SIZED, HydroCrackerUnit.FEED_EXCHANGER, first.join(), second, HydroCrackerUnit.TREATED, "feed 1", "feed 2",
                HydroCrackerUnit.COKED_INLET - HydroCrackerUnit.TREATER_INLET);
    }

    /** The unit's limits: a bleed of 2.5 to 3 % of the feed, nitrogen the zeolite stands, no more than 0.05 % of hydrogen sulfide in either reactor's gas, the beds' rises. */
    private static void inSpecification(HydroSizing.Case at) {
        double bleed = at.stream(HydroCrackerUnit.UNCONVERTED).mass() / at.stream(HydroCrackerUnit.FEED).mass(), round = at.stream(HydroCrackerUnit.RECYCLE_OIL).mass() / at.stream(HydroCrackerUnit.FEED).mass();
        assertTrue(bleed >= .024 && bleed <= .031, () -> "the bleed is " + bleed + " of the feed");
        assertTrue(round >= .5 && round <= 2, () -> "the oil round R-502 is " + round + " of the feed");
        double nitrogen = at.tag(HydroCrackerUnit.RECYCLE_OIL, "nitrogen") / at.stream(HydroCrackerUnit.RECYCLE_OIL).mass();
        assertTrue(nitrogen <= 20e-6, () -> "R-502's oil holds " + nitrogen * 1e6 + " ppm nitrogen");
        HydroChecks.sulfide(at, HydroCrackerUnit.TREAT_GAS);
        HydroChecks.rises(at, HydroCrackerUnit.TREATER, HydroCrackerUnit.TREATER_BEDS.size(), RISE);
        HydroChecks.rises(at, HydroCrackerUnit.CRACKER, HydroCrackerUnit.CRACKER_BEDS.size(), CRACKER_RISE);
    }
}
