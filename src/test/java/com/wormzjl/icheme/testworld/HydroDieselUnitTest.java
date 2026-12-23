package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-300 on its sheet, without a world (batch 2026-12-23-test-world-hydroprocessing, P2a): the settled sheet closes its balances and
 * makes its product at the sizes the game builds, and the constants and the stored case are what the simulator gives.
 */
final class HydroDieselUnitTest {
    /** The sulfur a diesel may hold, and the most a bed may rise, K. */
    private static final double SPECIFICATION = 10e-6, RISE = 55;
    private static final HydroChecks.Edge EDGE = new HydroChecks.Edge(HydroUnit.FEED, HydroUnit.MAKEUP_FLOW, 3e-3, List.of(HydroUnit.REACTOR), List.of(HydroUnit.PRODUCT, HydroUnit.NAPHTHA, HydroUnit.OFF_GAS,
            HydroUnit.FLASH_GAS, HydroUnit.PURGE, HydroUnit.SOUR_WATER, HydroUnit.STRIPPER_WATER));

    private static HydroSizing.Case fresh;

    @BeforeAll
    static void run() {
        fresh = HydroSizing.rated(built(0));
    }

    private static Flowsheet built(double hours) {
        return HydroSizing.holding(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, hours), HydroUnit.STRIPPER, HydroUnit.SIZED);
    }

    @Test
    void theCatalystsAreInTheirRangesAndOnTheirRecords() {
        assertEquals(List.of(HydroCatalysts.GUARD, HydroCatalysts.ACTIVE_HDM, HydroCatalysts.COMO, HydroCatalysts.NIMO, HydroCatalysts.NIW_Y), List.copyOf(HydroCatalysts.DESIGNS.keySet()));
        HydroCatalysts.DESIGNS.values().forEach(CatalystDesign::checked);
        HydroCatalysts.check(HydroSizing.CATALOG.catalysts());
        assertEquals(1, HydroCatalysts.LOADED.sulfided());
    }

    @Test
    void theFeedIsTheCrudeUnitsDiesel() {
        assertEquals(22.7135, fresh.stream(HydroUnit.FEED).mass(), 1e-3);
        assertEquals(3683.08e-6, fresh.tag(HydroUnit.FEED, "sulfur") / fresh.stream(HydroUnit.FEED).mass(), 1e-7);
        assertEquals(62.735e-6, fresh.tag(HydroUnit.FEED, "nitrogen") / fresh.stream(HydroUnit.FEED).mass(), 1e-8);
    }

    @Test
    void theSheetClosesItsBalances() {
        HydroChecks.closes(fresh, EDGE);
        assertEquals(Set.of(HydroUnit.WASH_MIXER + " mixer.pressures", HydroUnit.REACTOR + " trickle_bed.quench_round"), HydroChecks.warnings(fresh.run()));
    }

    /** What the unit makes, against section 1 of HYDROPROCESSING_PLAN.md within 10 %. */
    @Test
    void theSheetMakesThePlansProducts() {
        double reacted = EDGE.reacted(fresh), purge = fresh.moles(HydroUnit.PURGE, "Hydrogen");
        assertEquals(17, reacted, 1.7, "hydrogen reacted");
        assertEquals(7, purge, .7, "hydrogen purged");
        assertEquals(6, HydroUnit.MAKEUP_FLOW - reacted - purge, .6, "hydrogen dissolved");
        assertEquals(290, fresh.stream(HydroUnit.TREAT_GAS).total(), 1, "gas to the reactor");
        assertEquals(HydroUnit.RECYCLE_FLOW, fresh.stream(HydroUnit.RECYCLE).total(), 1e-6, "the recycle is not short");
        assertEquals(.013, fresh.moles(HydroUnit.RECYCLE, "HydrogenSulfide") / HydroUnit.RECYCLE_FLOW, .0013, "hydrogen sulfide in the recycle");
        assertEquals(21.3, fresh.stream(HydroUnit.PRODUCT).mass(), 2.13);
        assertEquals(1.4, fresh.stream(HydroUnit.NAPHTHA).mass(), .14);
        assertEquals(8.4, fresh.reading(HydroUnit.REACTOR, TrickleBedUnit.zone(0, TrickleBedUnit.RISE)), .84, "the first bed's rise");
        inSpecification(fresh);
        HydroChecks.products(HydroUnit.SIZED.fresh(), HydroSizing.products(fresh));
    }

    /** The condenser is the smallest shell there is; the stripper's feed line is laid as one line of its three runs' area. */
    @Test
    void everySizeIsGreenOrNamed() {
        assertEquals(Set.of(HydroUnit.CONDENSER, HydroUnit.STRIPPER_FEED), fresh.offGreen().keySet(), () -> fresh.offGreen().toString());
        for (String tag : HydroUnit.SIZED.units().keySet())
            if (!tag.equals(HydroUnit.LETDOWN)) assertNotNull(HydroUnit.SIZED.shape(tag), tag);
        assertEquals(EquipmentShape.Kind.TRICKLE_BED_REACTOR, HydroUnit.SIZED.shape(HydroUnit.REACTOR).kind());
        assertEquals(.15, HydroUnit.SIZED.bore(HydroUnit.STRIPPER_FEED));
    }

    @Test
    void theReactorIsTheSheets() {
        var library = Map.of(HydroCatalysts.COMO, HydroCatalysts.design(HydroCatalysts.COMO));
        var unit = fresh.sheet().units().stream().filter(u -> u.id().equals(HydroUnit.REACTOR)).findFirst().orElseThrow();
        assertEquals(TrickleBedUnit.design(unit.params(), library::get), HydroUnit.reactor());
        assertEquals(new ReactorSizing.Size(HydroUnit.reactor()), fresh.sized().units().get(HydroUnit.REACTOR).size());
        var filled = TrickleBedUnit.filled(HydroUnit.reactor(), HydroSizing.CATALOG.catalysts());
        double volume = 0;
        for (var zone : filled.zones()) {
            assertTrue(zone.catalystKilograms() > 0);
            volume += zone.heightMetres() * Math.PI / 4 * HydroUnit.REACTOR_DIAMETER * HydroUnit.REACTOR_DIAMETER;
        }
        // 2.0 volumes of oil at 15 °C an hour over the beds: 22.7 kg/s at about 830 kg/m³.
        assertEquals(2.0, fresh.stream(HydroUnit.FEED).mass() / 830 * 3600 / volume, .2);
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(HydroUnit.CASE, fresh.sheet(), fresh.run());
    }

    /** The stripper's rig: every unit on its plot, and its design solves at the sheet's feed, which is under the most it takes. */
    @Test
    void theStripperIsDesignedOverItsFeed() {
        var options = HydroUnit.options(HydroSizing.CATALOG, HydroUnit.SIZED);
        assertEquals(1, options.layout().condenser().size());
        assertEquals(Set.of("offgas", "distillate", "water", CrudeUnitPlant.BOTTOMS), options.productBores().keySet());
        HydroChecks.solvesAtTheSheetsFeed(options.design().apply(HydroSizing.CATALOG), HydroUnit.SIZED.column());
    }

    /**
     * Size all on the unsized sheet, on fresh and on 1,000 h old catalyst, gives the constants; and the unit at these sizes stays in
     * specification with the old catalyst. The hydrogen's exchanger is then yellow: the effluent comes within 7.7 K of the hydrogen's
     * set, which no surface changes.
     */
    @Test
    void theUnitIsSizedAgainAndHoldsCokedCatalyst() {
        double hours = 1000;
        var young = CompletableFuture.supplyAsync(() -> HydroSizing.sizedAll(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, 0)));
        var old = HydroSizing.sizedAll(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, hours));
        var again = HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.DIESEL, young.join(), old));
        HydroChecks.sizes(HydroUnit.SIZED, again);

        var coked = HydroSizing.rated(built(hours));
        HydroChecks.closes(coked, EDGE);
        inSpecification(coked);
        assertEquals(4.1e-6, coked.tag(HydroUnit.PRODUCT, "sulfur") / coked.stream(HydroUnit.PRODUCT).mass(), .41e-6);
        assertEquals(Set.of(HydroUnit.CONDENSER, HydroUnit.STRIPPER_FEED, HydroUnit.HYDROGEN_EXCHANGER), coked.offGreen().keySet(), () -> coked.offGreen().toString());
    }

    private static void inSpecification(HydroSizing.Case at) {
        double sulfur = at.tag(HydroUnit.PRODUCT, "sulfur") / at.stream(HydroUnit.PRODUCT).mass();
        assertTrue(sulfur <= SPECIFICATION, () -> "the diesel holds " + sulfur * 1e6 + " ppm sulfur");
        HydroChecks.rises(at, HydroUnit.REACTOR, HydroUnit.BEDS.size(), RISE);
    }
}
