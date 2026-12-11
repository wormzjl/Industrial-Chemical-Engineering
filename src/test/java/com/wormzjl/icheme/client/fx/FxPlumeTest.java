package com.wormzjl.icheme.client.fx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mixing-line excess against CUSTOM_SHADER_SYSTEM_PLAN.md section 2's table, in g water per kg dry air. */
class FxPlumeTest {
    /** Tower exhaust at the calibration point: saturated at 28.51 °C. */
    private static final double TOWER = 28.51, TOWER_W = FxPlume.saturationRatio(TOWER);
    /** Gas-fired heater stack: 180 °C flue, 12 % water by mass of dry gas. */
    private static final double STACK = 180, STACK_W = .1217;

    private static double grams(double exhaust, double w, double ambient, double rh) {
        return 1000 * FxPlume.excess(exhaust, w, ambient, rh);
    }

    @Test
    void saturationMatchesBuck() {
        assertEquals(3169.2, FxPlume.saturationPressure(25), 2);
        assertEquals(611.21, FxPlume.saturationPressure(0), 1e-9);
        assertEquals(.0249, TOWER_W, 2e-4);
    }

    @Test
    void humidityRatioGuardsTheBoilingPoint() {
        assertEquals(Double.POSITIVE_INFINITY, FxPlume.humidityRatio(FxPlume.PRESSURE, FxPlume.PRESSURE));
        assertEquals(Double.POSITIVE_INFINITY, FxPlume.saturationRatio(120));
    }

    @Test
    void towerAtTheModsAmbientShowsNoPlume() {
        assertTrue(grams(TOWER, TOWER_W, 25, .5) <= 1e-3);
        assertTrue(Double.isNaN(FxPlume.visibleEnd(TOWER, TOWER_W, 25, .5)) || FxPlume.visibleEnd(TOWER, TOWER_W, 25, .5) > .99);
    }

    @Test
    void towerPlumeGrowsInColdHumidAir() {
        assertEquals(.28, grams(TOWER, TOWER_W, 15, .7), .02);
        assertEquals(2.76, grams(TOWER, TOWER_W, 5, .8), .05);
        double cool = FxPlume.visibleEnd(TOWER, TOWER_W, 15, .7), cold = FxPlume.visibleEnd(TOWER, TOWER_W, 5, .8);
        assertTrue(cold < cool, "a colder day carries the plume to a further dilution");
        assertTrue(FxPlume.excessAt(cold * 1.01, TOWER, TOWER_W, 5, FxPlume.ambientRatio(5, .8)) > 0);
        assertTrue(FxPlume.excessAt(cold * .99, TOWER, TOWER_W, 5, FxPlume.ambientRatio(5, .8)) <= 0);
    }

    @Test
    void gasStackShowsOnlyInTheCold() {
        assertEquals(.38, grams(STACK, STACK_W, 5, .8), .03);
        assertTrue(grams(STACK, STACK_W, 25, .5) < 0);
    }

    /**
     * The column test world's tower at its loaded steady point (batch 2026-12-11-minor-tasks, item 5; the stored review
     * run: three 12 m cells on a 2 m fill, 822.9 kg/s back at 307.95 K, the fans at 0.765 holding 298.15 K) in its plains
     * air ({@link FxAmbient}: 25 °C and 54 % by day, 20 °C by night, 22 °C and 91 % in rain). Its exhaust leaves a little
     * under saturation, so the mixing line stays under the saturation curve in dry plains air, day and night: no white plume,
     * as the plan's table and owner decision X2 (A, the mixing line in the biome's air) have it. Rain at night shows one.
     */
    @Test
    void theTestWorldTowerShowsNoPlumeInDryPlainsAir() {
        var model = com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel();
        var tower = com.wormzjl.icheme.science.fluid.network.CoolingTower.induced(12, 2, 3, 1);
        var fill = com.wormzjl.icheme.science.fluid.network.TowerTransfer.fill(model, tower, 822.9, 307.95, .765);
        var exhaust = com.wormzjl.icheme.science.fluid.network.TowerTransfer.exhaust(model, fill);
        double t = exhaust.temperature() - 273.15, w = exhaust.humidity();
        var day = FxAmbient.of(.8, .4, -50, 0, 1);
        var night = FxAmbient.of(.8, .4, -50, 0, -1);
        var rainyNight = FxAmbient.of(.8, .4, -50, 1, -1);
        System.out.printf(java.util.Locale.ROOT, "test world tower: outlet %.2f K, air %.1f kg/s, exhaust %.2f °C, w %.5f, %.1f %% of saturation;"
                        + " excess g/kg day %.2f, night %.2f, rainy night %.2f; saturated exhaust day %.2f%n",
                fill.outletTemperature(), fill.dryAirFlow(), t, w, 100 * exhaust.saturation(), grams(t, w, day.celsius(), day.humidity()),
                grams(t, w, night.celsius(), night.humidity()), grams(t, w, rainyNight.celsius(), rainyNight.humidity()),
                grams(t, FxPlume.saturationRatio(t), day.celsius(), day.humidity()));
        assertEquals(25, day.celsius(), 1e-9);
        assertEquals(.54, day.humidity(), 1e-9);
        assertTrue(exhaust.saturation() < 1, "the fill's exhaust leaves under saturation: " + exhaust.saturation());
        assertTrue(Double.isNaN(FxPlume.visibleEnd(t, w, day.celsius(), day.humidity())), "no plume by day");
        assertTrue(Double.isNaN(FxPlume.visibleEnd(t, w, night.celsius(), night.humidity())), "no plume by night");
    }

    @Test
    void visibleLengthFollowsTheJetDilution() {
        assertEquals(0, FxPlume.visibleLength(3, Double.NaN, 200));
        assertEquals(200, FxPlume.visibleLength(3, 0, 200));
        assertEquals(5 * 3 / .5, FxPlume.visibleLength(3, .5, 200), 1e-9);
    }
}
