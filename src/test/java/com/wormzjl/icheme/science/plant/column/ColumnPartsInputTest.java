package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.aqueous.WaterReader;
import com.wormzjl.icheme.science.aqueous.Waters;
import com.wormzjl.icheme.science.integrity.ColumnParts.Product;
import com.wormzjl.icheme.science.integrity.ColumnParts.Stream;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The top of water trays read from the products (S55 of batch 2026-12-25-amine-absorption). */
class ColumnPartsInputTest {
    private static final WaterReader READER = Waters.reader("Ammonia", "HydrogenSulfide", "Nitrogen", "Water");
    private static final double[] WEIGHTS = {.017031, .034081, .028014, .018015};

    /**
     * A sour water still's overhead: the distillate of 40 mol of water with 2 of ammonia and 1.2 of sulfide, of which 1.1 of each stand as ions that the
     * tags count. The top's vapour and its water are those of the whole gases, whichever way the distillate holds them.
     */
    @Test
    void theDistillatesIonsAreOfTheTopsVapour() {
        double[] gas = {.5, .8, 1, .4}, whole = {2, 1.2, 0, 40}, left = {.9, .1, 0, 40};
        var ions = Waters.ions(Map.of("ammonia", 1.1, "hydrogen_sulfide", 1.1), 0, 0);
        double[] vapour = null, tray = null;
        for (int k = 0; k < 2; k++) {
            var products = List.of(new Product(Stream.OFF_GAS, 0, gas, 323.15, 1.5e5),
                    new Product(Stream.DISTILLATE, 0, k == 0 ? whole : left, 323.15, 1.5e5, null, null, k == 0 ? WaterReader.Ions.NONE : ions));
            var top = ColumnPartsInput.overhead(READER, products, 378, 1.6e5, 323.15, 1.5e5, 2, WEIGHTS);
            assertNotNull(top);
            if (k == 0) {
                vapour = top.vapour();
                tray = top.tray();
                System.out.printf(Locale.ROOT, "S55_TOP vapour %.4f of ammonia, %.4f of sulfide a mole of water%n", vapour[0] / vapour[3], vapour[1] / vapour[3]);
            }
            assertArrayEquals(vapour, top.vapour(), 1e-12);
            assertArrayEquals(tray, top.tray(), 1e-12);
        }
        // The reflux's ammonia, 2 kg of the distillate, over the products'.
        assertEquals(gas[0] + 2 + 2 * 2 / (2 * .017031 + 1.2 * .034081 + 40 * .018015), vapour[0], 1e-9);
    }
}
