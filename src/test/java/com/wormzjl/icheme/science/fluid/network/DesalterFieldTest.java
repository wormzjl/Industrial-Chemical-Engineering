package com.wormzjl.icheme.science.fluid.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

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
        assertSame(Separation.DROPS, DesalterField.drops(false, true, null));
        assertSame(Separation.NO_FIELD, DesalterField.drops(true, true, null));
        assertSame(Separation.NO_FIELD, DesalterField.drops(true, false, null));
    }
}
