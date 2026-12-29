package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U-700 on its sheet, without a world (batch 2026-12-25-amine-absorption, T1.8b), as {@link TreatingUnitTest} is U-600: the settled sheet closes its balances and
 * strips the three units' sour waters at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class SourWaterUnitTest {
    private static HydroSizing.Case at;

    @BeforeAll
    static void run() {
        at = HydroSizing.rated(HydroSizing.holding(sheet(), SourWaterUnit.STRIPPER, SourWaterUnit.SIZED));
    }

    private static Flowsheet sheet() {
        return SourWaterUnitSheets.stripping(HydroSizing.CATALOG);
    }

    /** mol/s of ammonia in {@code stream}, its ammonium with it. */
    private static double ammonia(HydroSizing.Case at, String stream) {
        return at.moles(stream, SourWaterUnit.AMMONIA) + at.tag(stream, "ammonium") / SourWaterUnitSheets.NITROGEN;
    }

    /** mol/s of hydrogen sulfide in {@code stream}, its bisulfide with it. */
    private static double sulfide(HydroSizing.Case at, String stream) {
        return at.moles(stream, SourWaterUnit.SULFIDE) + at.tag(stream, "bisulfide") / SourWaterUnitSheets.SULFUR;
    }

    @Test
    void theSheetClosesItsBalances() {
        var run = at.run();
        assertEquals(0, run.massGap(), 1e-9 * run.massIn(), "mass");
        assertEquals(0, run.heatGap(), 1e-4 * run.duties(), "heat");
        var out = List.of(SourWaterUnit.DRUM_GAS, SourWaterUnit.SOUR_GAS, SourWaterUnit.WASH, SourWaterUnit.STRIPPED);
        double ammonia = ammonia(at, SourWaterUnit.FEED), sulfide = sulfide(at, SourWaterUnit.FEED);
        assertEquals(6.445, ammonia, .01);
        assertEquals(6.313, sulfide, .01);
        assertEquals(ammonia, out.stream().mapToDouble(s -> ammonia(at, s)).sum(), 1e-6 * ammonia, "ammonia");
        assertEquals(sulfide, out.stream().mapToDouble(s -> sulfide(at, s)).sum(), 1e-6 * sulfide, "hydrogen sulfide");
        assertEquals(Set.of(), HydroChecks.warnings(run));
    }

    /** The water leaves with 51 mg/kg of ammonia in all its forms and 2 of hydrogen sulfide, and the off gas over the 40 °C its salt falls out at. */
    @Test
    void theWaterIsStripped() {
        double ammonia = at.reading(SourWaterUnit.STRIPPER, "stripped/Ammonia"), sulfide = at.reading(SourWaterUnit.STRIPPER, "stripped/HydrogenSulfide");
        assertEquals(51e-6, ammonia, 4e-6);
        assertEquals(2e-6, sulfide, .5e-6);
        assertTrue(ammonia < .6 * SourWaterUnit.STRIPPED_AMMONIA);
        var gas = at.stream(SourWaterUnit.SOUR_GAS);
        assertEquals(SourWaterUnit.CONDENSER_TEMPERATURE, gas.temperature(), .1);
        assertEquals(.34, at.moles(SourWaterUnit.SOUR_GAS, "Water") / gas.total(), .02, "saturated at the condenser");
        assertTrue(at.moles(SourWaterUnit.DRUM_GAS, "Hydrogen") > .95 * SourWaterUnit.HYDROGEN, "the drum lets the hydrogen go");
        HydroChecks.products(SourWaterUnit.SIZED.fresh(), HydroSizing.products(at));
    }

    /** The stripped water washes the three units' effluents again: they take what their sheets do, at their sheets' temperature, and 0.96 kg/s is left over. */
    @Test
    void theWaterGoesBackToTheUnits() {
        var wash = at.stream(SourWaterUnit.WASH);
        assertEquals(SourWaterUnit.washed(), wash.total(), 1e-6 * SourWaterUnit.washed());
        assertEquals(SourWaterUnit.WASHES.stream().mapToDouble(SourWaterUnit.Wash::mass).sum(), wash.mass(), 1e-3 * wash.mass());
        assertEquals(SourWaterUnit.WASH_HEADER, wash.pressure(), 1);
        assertEquals(HydroUnit.SUPPLY_TEMPERATURE, wash.temperature(), .2, "the units' sheets");
        assertEquals(.96, at.stream(SourWaterUnit.STRIPPED).mass(), .02, "the columns' steam that condensed in U-400");
        double less = at.stream("stripped 3").pressure() - SourWaterUnit.WASH_DRUM_PRESSURE;
        assertTrue(less > 0, () -> "the column's pressure brings the water to D-702: " + less + " Pa");
    }

    /** The valve on the condensate passes what the design's duty takes at most. */
    @Test
    void theSteamValvePassesTheDesignsDuty() {
        assertTrue(HydroUnit.DESIGN_MARGIN * at.stream(SourWaterUnit.STEAM).mass() < SourWaterUnit.STEAM_MOST, () -> at.stream(SourWaterUnit.STEAM).mass() + " kg/s of steam");
    }

    /** The waters are the ones the three units' stored cases give, whose results hold their compounds; the ions stand on their sheets alone. */
    @Test
    void theWatersAreTheUnits() throws Exception {
        for (var unit : Map.of("U-300", HydroUnit.CASE, "U-400", HydroResidueUnit.CASE, "U-500", HydroCrackerUnit.CASE).entrySet()) {
            var body = SheetBody.unpack(HydroUnit.simulatorCase(unit.getValue()));
            var stored = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), HydroSizing.MODEL);
            for (var water : SourWaterUnit.WATERS) {
                if (!water.unit().equals(unit.getKey())) continue;
                var amounts = stored.run().streams().get(water.stream()).amounts();
                var axis = HydroSizing.MODEL.components();
                assertEquals(water.water(), amounts[axis.indexOf("Water")], .01 * water.water(), water.stream());
                assertEquals(water.ammonia(), amounts[axis.indexOf(SourWaterUnit.AMMONIA)], .02 * water.ammonia() + 1e-4, water.stream());
                assertEquals(water.sulfide(), amounts[axis.indexOf(SourWaterUnit.SULFIDE)], .02 * water.sulfide() + 1e-4, water.stream());
            }
        }
    }

    /**
     * Four are off the green, and stay so. The two exchangers and the reflux pump are the smallest there are; E-701's and the kettle's water leaves over 45 °C, as it is meant to: its row is a cooling water's.
     */
    @Test
    void everySizeIsGreenAndBuilt() {
        assertEquals(Set.of(SourWaterUnit.EXCHANGER, SourWaterUnit.CONDENSER, SourWaterUnit.KETTLE, SourWaterUnit.REFLUX_PUMP), at.offGreen().keySet(), () -> at.offGreen().toString());
        for (String tag : SourWaterUnit.SIZED.units().keySet()) assertNotNull(SourWaterUnit.SIZED.shape(tag), tag);
        assertEquals(EquipmentShape.Kind.KETTLE, SourWaterUnit.SIZED.shape(SourWaterUnit.KETTLE).kind());
    }

    /** The stripper's rig: a kettle and two products; its design, 1.2 times the sheet, solves at the sheet's feed to the sheet's water. */
    @Test
    void theStripperIsDesignedOverItsFeed() {
        var options = SourWaterUnit.options(HydroSizing.CATALOG, SourWaterUnit.SIZED);
        assertNotNull(options.layout().kettle());
        assertEquals(Set.of("offgas", CrudeUnitPlant.BOTTOMS), options.productBores().keySet());
        var design = options.design().apply(HydroSizing.CATALOG);
        var set = Setpoints.of(ColumnOperatingPoint.of(design));
        double feed = SourWaterUnit.SIZED.column().feed().values().stream().mapToDouble(n -> n).sum();
        assertEquals(HydroUnit.DESIGN_MARGIN * feed, set.designFeedRate(), .005 * set.designFeedRate());
        assertEquals(SourWaterUnit.REBOILER_DUTY, set.reboilerPerFeed() * feed, .005 * SourWaterUnit.REBOILER_DUTY);
        var axis = HydroSizing.MODEL.components();
        double[] moles = new double[axis.size()];
        SourWaterUnit.SIZED.column().feed().forEach((id, n) -> moles[axis.indexOf(id)] = n);
        var stream = at.stream(SourWaterUnit.COLUMN_FEED);
        var job = new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set.withFeedRate(feed), new ColumnSolve.Taken(moles, stream.enthalpy() / stream.total(), List.of(), 0), null, ColumnComponents.Condenser.EXCHANGER);
        var outcome = HydroSizing.on(() -> ColumnSolve.run(job, HydroSizing.MODEL, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
        }));
        var table = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString).table();
        double[] water = table.split(moles)[table.product(Port.BOTTOMS, 0)];
        double left = water[axis.indexOf(SourWaterUnit.AMMONIA)] * .0170305 / (water[axis.indexOf("Water")] * SourWaterUnitSheets.WATER_MASS);
        assertTrue(left < SourWaterUnit.STRIPPED_AMMONIA, () -> left + " of ammonia");
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(SourWaterUnit.CASE, at.sheet(), at.run());
    }

    /** Size all on the unsized sheet gives the constants. */
    @Test
    void theUnitIsSizedAgain() {
        var again = HydroSizing.sizedAll(sheet());
        HydroChecks.sizes(SourWaterUnit.SIZED, HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.SOUR_WATER, again, again)));
    }

    /** As U-600's: 2.5 MW stood at 96 % of the smaller kettle's flux. */
    @Test
    void theHeatSurfacesHaveTheirSpare() {
        HydroChecks.spare(at, SourWaterUnit.KETTLE, SourWaterUnit.CONDENSER, SourWaterUnit.EXCHANGER, SourWaterUnit.WASH_COOLER);
    }
}
