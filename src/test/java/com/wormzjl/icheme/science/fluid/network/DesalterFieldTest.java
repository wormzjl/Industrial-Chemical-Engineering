package com.wormzjl.icheme.science.fluid.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The desalter's field (batch 2026-11-16-solute-reaction-system, WP6 P2): 0.3 kW per m² of plan area at 100 °C, doubling
 * every 40 K: 54 m² (the brief's and the survey's area) draw 8.1, 13.6, 22.9 and 38.5 kW at 60, 90, 120 and 150 °C, a
 * transformer rated at the last. The default 3.5 by 16 m vessel has 56 m²: 8.4 to 40.0 kW. The drops a node takes by its field.
 */
class DesalterFieldTest {
    @Test void theFieldsPowerDoublesEveryFortyKelvin() {
        double area = 54;
        double[] temperatures = {333.15, 363.15, 393.15, 423.15}, kilowatts = {8.1, 13.6, 22.9, 38.5};
        for (int i = 0; i < temperatures.length; i++)
            assertEquals(kilowatts[i], DesalterField.power(area, temperatures[i]) / 1e3, .05, temperatures[i] + " K");
        assertEquals(38.5, DesalterField.rated(area) / 1e3, .05);
        assertEquals(.7135, DesalterField.rated(1) / 1e3, 5e-5);
        assertEquals(8.4, DesalterField.power(3.5 * 16, 333.15) / 1e3, .05);
        assertEquals(39.96, DesalterField.rated(3.5 * 16) / 1e3, .05);
        assertEquals(2 * DesalterField.power(area, 400), DesalterField.power(area, 440), 1e-9);
        assertEquals(0, DesalterField.power(0, 393.15));
    }

    @Test void aNodesDropsFollowItsField() {
        assertSame(Separation.DROPS, DesalterField.drops(false, true, null, Double.NaN));
        assertSame(Separation.NO_FIELD, DesalterField.drops(true, true, null, Double.NaN));
        assertSame(Separation.NO_FIELD, DesalterField.drops(true, false, null, Double.NaN));
    }

    /**
     * The coalescence law: the field's drop shrinks as the oil thickens, d = 50 µm exp(G (1.47 mPa s / mu)^0.968), the full
     * 2.2 mm at the design viscosity and below, the 0.1 mm drop without a field as its floor; one drop for the water and the
     * brine.
     */
    @Test void theFieldsDropFollowsTheOilsViscosity() {
        double[][] rows = {{4.07e-3, .2052e-3}, {2.63e-3, .4313e-3}, {1.86e-3, 1.0178e-3}, {1.60e-3, 1.6330e-3}, {1.47e-3, 2.2e-3}, {1.39e-3, 2.2e-3}, {7.9e-3, .1051e-3}, {9e-3, 1e-4}};
        for (double[] row : rows) {
            var d = DesalterField.field(row[0]);
            assertEquals(row[1], d.water(), 1e-6, "water drop at " + row[0] + " Pa s");
            assertEquals(d.water(), d.brine(), "one drop for the water and the brine");
            assertEquals(Separation.FIELD.oil(), d.oil(), "the oil drop");
        }
        assertSame(Separation.FIELD, DesalterField.field(DesalterField.DESIGN_VISCOSITY * .99), "below the design viscosity: the full drop");
        assertEquals(Separation.NO_FIELD.water(), DesalterField.field(1).water(), "floor: the drop without a field");
        double last = Double.POSITIVE_INFINITY;
        for (double mu = 1e-3; mu < 2e-2; mu *= 1.05) {
            double d = DesalterField.field(mu).water();
            assertTrue(d <= last, "no larger drop in a thicker oil at " + mu);
            last = d;
        }
        for (double bad : new double[]{0, -1e-3, Double.NaN, Double.POSITIVE_INFINITY}) assertSame(Separation.FIELD, DesalterField.field(bad), "no viscosity: " + bad);
    }
}
