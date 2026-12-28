package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-600 on its sheet, without a world (batch 2026-12-25-amine-absorption, T1.1), as {@link HydroDieselUnitTest} is U-300: the settled sheet closes its
 * balances and gives the three absorbers their solvent at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class TreatingUnitTest {
    private static final List<String> AXIS = HydroSizing.MODEL.components();
    private static final WaterTrays SOLVENT = WaterTrays.on(HydroSizing.CATALOG, AXIS);

    private static HydroSizing.Case at;

    @BeforeAll
    static void run() {
        at = HydroSizing.rated(HydroSizing.holding(sheet(), TreatingUnit.REGENERATOR, TreatingUnit.SIZED));
    }

    private static Flowsheet sheet() {
        return TreatingUnitSheets.treating(HydroSizing.CATALOG);
    }

    /** mol/s of {@code component} in {@code stream}, free and bound. */
    private static double apparent(FlowStream stream, String component) {
        return stream.empty() ? 0 : SOLVENT.apparent(stream.amounts())[AXIS.indexOf(component)];
    }

    @Test
    void theSheetClosesItsBalances() {
        var run = at.run();
        assertEquals(0, run.massGap(), 1e-9 * run.massIn(), "mass");
        assertEquals(0, run.heatGap(), 1e-4 * run.duties(), "heat");
        for (String component : List.of(TreatingUnit.AMINE, "HydrogenSulfide", "Hydrogen")) {
            double in = apparent(at.stream(TreatingUnit.RICH), component), out = apparent(at.stream(TreatingUnit.FLASH_GAS), component) + apparent(at.stream(TreatingUnit.ACID_GAS), component);
            for (var pump : TreatingUnit.LEAN_PUMPS) out += apparent(at.stream(pump.lean()), component);
            assertEquals(in, out, 1e-9 * in, component);
        }
        assertEquals(Set.of(TreatingUnit.MAKEUP_MIXER + " mixer.pressures"), HydroChecks.warnings(run));
    }

    /** What goes back to the absorbers: the flow each asks for, 45 wt% of amine, at the loading of TEST_WORLD_TREATING_PLAN.md's table for 300 kJ/kg and 16 trays. */
    @Test
    void theAbsorbersGetTheirLeanSolvent() {
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            var lean = at.stream(pump.lean());
            assertEquals(pump.flow(), lean.mass(), .01 * pump.flow(), pump.lean());
            assertEquals(pump.discharge(), lean.pressure(), 1, pump.lean());
            assertEquals(TreatingUnit.LEAN_LOADING, SOLVENT.loading(lean.amounts()), .1 * TreatingUnit.LEAN_LOADING, pump.lean());
            assertEquals(TreatingUnit.AMINE_SHARE, apparent(lean, TreatingUnit.AMINE) * .119163 / lean.mass(), .002, pump.lean() + "'s strength");
            assertEquals(TreatingUnit.LEAN_TEMPERATURE, lean.temperature(), 5, pump.lean() + " leaves its pump");
            // The rich solvent states no contents and no ion is made: what is not stated is not stated as none, which would read as softened water.
            assertNull(lean.tags(), pump.lean());
        }
        HydroChecks.products(TreatingUnit.SIZED.fresh(), HydroSizing.products(at));
    }

    /** The flow a lean pump's drive holds is a volume: a fifth over its absorber's solvent, at the density the solvent has at its suction. */
    @Test
    void theLeanPumpsGiveAFifthOverTheirAbsorbers() {
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            var suction = at.stream(pump.suction());
            double density = suction.state().mass() / suction.state().volume();
            assertEquals(TreatingUnit.SOLVENT_DENSITY, density, .005 * density, pump.suction());
            assertEquals(1.2 * pump.flow(), pump.set() * density, .006 * pump.flow(), pump.tag());
        }
    }

    /** The acid gas: the sulfide the loops gave, saturated with water at the condenser's 60 °C; at 1.8 bar water is a ninth of it. */
    @Test
    void theAcidGasTakesMoreWaterThanTheAbsorbersBring() {
        var gas = at.stream(TreatingUnit.ACID_GAS);
        assertEquals(TreatingUnit.SULFIDE_TAKEN, gas.amounts()[AXIS.indexOf("HydrogenSulfide")], .02 * TreatingUnit.SULFIDE_TAKEN);
        assertEquals(.11, gas.amounts()[AXIS.indexOf("Water")] / gas.total(), .01);
        assertTrue(gas.amounts()[AXIS.indexOf("Water")] > TreatingUnit.WATER_TAKEN, "the loop loses water");
    }

    @Test
    void theFlashDrumLetsTheHydrogenGo() {
        assertTrue(at.moles(TreatingUnit.FLASH_GAS, "Hydrogen") > .9 * TreatingUnit.HYDROGEN_TAKEN);
        assertTrue(at.stream(TreatingUnit.SKIMMED_OIL).empty(), "no oil at the set points");
    }

    /** The kettle's steam: what the valve on its condensate passes at most is over what the design's 8 MW take. */
    @Test
    void theSteamValvePassesTheDesignsDuty() {
        assertTrue(HydroUnit.DESIGN_MARGIN * at.stream(TreatingUnit.STEAM).mass() < TreatingUnit.STEAM_MOST, () -> at.stream(TreatingUnit.STEAM).mass() + " kg/s of steam");
    }

    /**
     * Five are off the green, and stay so. The condenser is the smallest shell there is, as {@link HydroDieselUnitTest}'s. D-601's boot rows ask 5 minutes for a little water under oil: here the solvent itself leaves by the boot, and the drum's body gives it its
     * time. The plunger pumps come in five models, and the reflux pump is the smallest there is: they run under 70 % of what they are rated for.
     */
    @Test
    void everySizeIsGreenAndBuilt() {
        assertEquals(Set.of(TreatingUnit.FLASH_DRUM, "P-602", "P-603", TreatingUnit.CONDENSER, TreatingUnit.REFLUX_PUMP), at.offGreen().keySet(), () -> at.offGreen().toString());
        for (String tag : TreatingUnit.SIZED.units().keySet()) assertNotNull(TreatingUnit.SIZED.shape(tag), tag);
        for (var pump : TreatingUnit.LEAN_PUMPS) assertEquals(EquipmentShape.Kind.PLUNGER_PUMP, TreatingUnit.SIZED.shape(pump.tag()).kind(), pump.tag());
        assertEquals(EquipmentShape.Kind.KETTLE, TreatingUnit.SIZED.shape(TreatingUnit.KETTLE).kind());
    }

    /** The regenerator's rig: a kettle and two products, a receiver without a boot; its design solves at the sheet's feed to the sheet's lean solvent. */
    @Test
    void theRegeneratorIsDesignedOverItsFeed() {
        var options = TreatingUnit.options(HydroSizing.CATALOG, TreatingUnit.SIZED);
        assertNotNull(options.layout().kettle());
        assertNotNull(options.kettleUnit());
        assertEquals(Set.of("offgas", CrudeUnitPlant.BOTTOMS), options.productBores().keySet());
        var design = options.design().apply(HydroSizing.CATALOG);
        var set = Setpoints.of(ColumnOperatingPoint.of(design));
        var feed = at.stream(TreatingUnit.COLUMN_FEED);
        assertEquals(HydroUnit.DESIGN_MARGIN * feed.total(), set.designFeedRate(), .005 * set.designFeedRate());
        assertEquals(TreatingUnit.REBOILER_DUTY, set.reboilerPerFeed() * feed.total(), .005 * TreatingUnit.REBOILER_DUTY);
        var job = new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set.withFeedRate(feed.total()), new ColumnSolve.Taken(feed.amounts(), feed.enthalpy() / feed.total(), List.of(), 0), null,
                ColumnComponents.Condenser.EXCHANGER);
        var outcome = HydroSizing.on(() -> ColumnSolve.run(job, HydroSizing.MODEL.on(List.of(TreatingUnit.AMINE, TreatingUnit.AMINE + "HydrogenSulfide")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
        }));
        var table = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString).table();
        double[] lean = table.split(feed.amounts())[table.product(Port.BOTTOMS, 0)];
        assertEquals(SOLVENT.loading(at.stream("lean 1").amounts()), WaterTrays.on(HydroSizing.CATALOG, table.axis()).loading(lean), 1e-4);
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(TreatingUnit.CASE, at.sheet(), at.run());
    }

    /** Size all on the unsized sheet gives the constants, but for E-601, whose need stands at the edge of its size: it holds 19.9 % to spare where Auto asks 20 % and takes the next shell. */
    @Test
    void theUnitIsSizedAgain() {
        var again = HydroSizing.sizedAll(sheet());
        var now = HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.TREATING, again, again));
        var surface = at.sized().units().get(TreatingUnit.EXCHANGER).rating().readings().stream().filter(r -> r.limit() == Limit.EXCHANGER_SURFACE).findFirst().orElseThrow();
        assertTrue(surface.value() > 1.19 * surface.low(), surface::toString);
        var units = new LinkedHashMap<>(now.units());
        units.put(TreatingUnit.EXCHANGER, TreatingUnit.SIZED.size(TreatingUnit.EXCHANGER));
        HydroChecks.sizes(TreatingUnit.SIZED, new HydroUnit.Sized(units, now.pumps(), now.lines(), now.fires(), now.column(), now.fresh(), now.coked()));
    }
}
