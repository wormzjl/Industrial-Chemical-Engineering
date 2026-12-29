package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-800 on its sheet, without a world (batch 2026-12-25-amine-absorption, package T), as {@link TreatingUnitTest} is U-600: it gives the three loops the hydrogen they take, pure enough, at the sizes
 * the game builds, and the constants and the stored case are what the simulator gives.
 */
final class HydrogenUnitTest {
    private static HydroSizing.Case at;

    @BeforeAll
    static void run() {
        at = HydroSizing.rated(HydroSizing.holding(sheet(), null, HydrogenUnit.SIZED));
    }

    private static Flowsheet sheet() {
        return HydrogenUnitSheets.hydrogen(HydroSizing.CATALOG);
    }

    @Test
    void theSheetClosesItsBalances() {
        var run = at.run();
        assertEquals(0, run.massGap(), 1e-6 * run.massIn(), "mass");
        // No machine and no heater on the sheet: no duty to measure the gap by.
        assertEquals(0, run.heatGap(), 1, "heat, W");
        assertEquals(Set.of(), HydroChecks.warnings(run));
    }

    /** The header carries what the three take, at the purity their make-ups are stated at. */
    @Test
    void theHeaderFeedsTheThreeLoops() {
        var header = at.stream(HydrogenUnit.HEADER);
        double takes = HydrogenUnit.LOOPS.stream().mapToDouble(HydrogenUnit.Loop::takes).sum();
        assertEquals(takes, header.total(), .002 * takes);
        assertEquals(HydrogenUnit.HEADER_TEMPERATURE, header.temperature(), .1, "the make-ups' temperature on their units' sheets");
        HydrogenUnit.HYDROGEN.forEach((id, share) -> assertEquals(share, at.moles(HydrogenUnit.HEADER, id) / header.total(), 2e-5, id));
        assertEquals(1, HydrogenUnit.HYDROGEN.values().stream().mapToDouble(n -> n).sum(), 1e-9);
        HydroChecks.products(HydrogenUnit.SIZED.fresh(), HydroSizing.products(at));
    }

    /** Section 11 of PRESSURE_SWING_ADSORPTION_REVIEW.md: 75.5 % on the raw gas alone; the purges bring what the beds let go. */
    @Test
    void theAdsorbersKeepThreeQuartersOfTheHydrogen() {
        assertEquals(.99963, at.reading(HydrogenUnit.ADSORBERS, "purity"), 1e-4);
        assertEquals(.744, at.reading(HydrogenUnit.ADSORBERS, "recovery"), .005);
        assertEquals(at.moles(HydrogenUnit.FEED, "Hydrogen"), at.moles(HydrogenUnit.TAIL, "Hydrogen") + at.moles(HydrogenUnit.HEADER, "Hydrogen"), 1e-3 * at.moles(HydrogenUnit.FEED, "Hydrogen"));
    }

    @Test
    void everySizeIsGreenAndBuilt() {
        assertEquals(Map.of(), at.offGreen());
        for (String tag : HydrogenUnit.SIZED.units().keySet()) assertNotNull(HydrogenUnit.SIZED.shape(tag), tag);
        assertEquals(EquipmentShape.Kind.ADSORBER, HydrogenUnit.SIZED.shape(HydrogenUnit.ADSORBERS).kind());
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
    /** The purges' relief stands over all the raw gas's supply can bring its line to, under the loops' pressures, and passes every purge with the spare at under 60 m/s where the adsorbers take none. */
    @Test
    void theReliefTakesEveryPurge() {
        assertTrue(HydrogenRig.RELIEF_PRESSURE > HydrogenRig.RAW_SUPPLY && HydrogenRig.RELIEF_PRESSURE < HydroUnit.ABSORBER.pressure());
        double moles = HydroUnitRig.SPARE * HydrogenRig.purges().values().stream().mapToDouble(Double::doubleValue).sum();
        double speed = moles * 8.314462618 * TreatingUnit.LEAN_TEMPERATURE / HydrogenRig.FUEL_MAIN / (Math.PI / 4 * HydrogenRig.RELIEF_BORE * HydrogenRig.RELIEF_BORE);
        assertTrue(speed < 60, () -> "the relief's line at " + speed + " m/s");
    }

    @Test
    void theStoredCaseIsTheSettledSheet() throws Exception {
        HydroChecks.stored(HydrogenUnit.CASE, at.sheet(), at.run());
    }

    /** Size all on the unsized sheet gives the constants. */
    @Test
    void theUnitIsSizedAgain() {
        var again = HydroSizing.sizedAll(sheet());
        HydroChecks.sizes(HydrogenUnit.SIZED, HydroSizing.on(() -> HydroSizing.sized(HydroSizing.Plant.HYDROGEN, again, again)));
    }
}
