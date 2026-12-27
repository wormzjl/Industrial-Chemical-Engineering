package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.machine.Motor;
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
        assertEquals(0, run.heatGap(), 1e-4 * run.duties(), "heat");
        assertEquals(Set.of(), HydroChecks.warnings(run));
    }

    /** The header carries what the three take, at the purity their make-ups are stated at. */
    @Test
    void theHeaderFeedsTheThreeLoops() {
        var header = at.stream(HydrogenUnit.HEADER);
        double takes = HydrogenUnit.LOOPS.stream().mapToDouble(HydrogenUnit.Loop::takes).sum();
        assertEquals(takes, header.total(), .002 * takes);
        HydrogenUnit.HYDROGEN.forEach((id, share) -> assertEquals(share, at.moles(HydrogenUnit.HEADER, id) / header.total(), 2e-5, id));
        assertEquals(1, HydrogenUnit.HYDROGEN.values().stream().mapToDouble(n -> n).sum(), 1e-9);
        HydroChecks.products(HydrogenUnit.SIZED.fresh(), HydroSizing.products(at));
    }

    /** Section 11 of PRESSURE_SWING_ADSORPTION_REVIEW.md: 75.5 % on the raw gas alone; the purges bring what the beds let go. */
    @Test
    void theAdsorbersKeepThreeQuartersOfTheHydrogen() {
        assertEquals(.9994, at.reading(HydrogenUnit.ADSORBERS, "purity"), 1e-4);
        assertEquals(.744, at.reading(HydrogenUnit.ADSORBERS, "recovery"), .005);
        assertEquals(at.moles(HydrogenUnit.FEED, "Hydrogen"), at.moles(HydrogenUnit.TAIL, "Hydrogen") + at.moles(HydrogenUnit.PRODUCT, "Hydrogen"), 1e-3 * at.moles(HydrogenUnit.FEED, "Hydrogen"));
    }

    /** No stage leaves over 135 °C, and each frame's motor turns it at its set volume with a fifth to spare. */
    @Test
    void theStagesStayCoolAndTheirMotorsTurnThem() {
        for (int k = 0; k < HydrogenUnit.COMPRESSORS.size(); k++) {
            String tag = HydrogenUnit.COMPRESSORS.get(k);
            assertTrue(at.stream("hydrogen " + (2 * k + 2)).temperature() < 408.15, tag + " leaves at " + at.stream("hydrogen " + (2 * k + 2)).temperature() + " K");
            var frame = HydrogenUnit.SIZED.shape(tag);
            double rpm = UnitRatings.compressorSpeed(frame.diameter()) * HydrogenRig.VOLUMES.get(k) / UnitDesign.displacement(frame), needs = at.reading(tag, "power");
            assertTrue(HydrogenRig.VOLUMES.get(k) <= UnitDesign.displacement(frame), tag + " turns over its rated speed");
            assertTrue(Motor.availablePower(1000 * HydrogenRig.KILOWATTS, HydrogenRig.SPEEDS.get(k), rpm) >= 1.2 * needs, () -> tag + " needs " + needs + " W at " + rpm + " rpm");
        }
    }

    @Test
    void everySizeIsGreenAndBuilt() {
        assertEquals(Map.of(), at.offGreen());
        for (String tag : HydrogenUnit.SIZED.units().keySet()) assertNotNull(HydrogenUnit.SIZED.shape(tag), tag);
        assertEquals(EquipmentShape.Kind.ADSORBER, HydrogenUnit.SIZED.shape(HydrogenUnit.ADSORBERS).kind());
    }

    /** What the simulator at spawn opens: this sheet at these sizes, with results that still stand on the catalog's data. */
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
