package com.wormzjl.icheme.science.pollution;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The published ground (batch 2026-12-04-steam-generation, WP12, plan section 3.13): a column holding a tag the pH reads
 * publishes its soil water pH, one without publishes none, and the index stays the amount's (Q8 A).
 */
class GroundSnapshotTest {
    private static final GroundSettings S = GroundSettings.DEFAULT;

    @Test void aColumnWithAcidPublishesItsPhAndTheIndexIsTheAmounts() {
        long acid = MapColumns.column(0, 0), plain = MapColumns.column(1, 0), faint = MapColumns.column(2, 0);
        double amount = 2250 / SoilWater.ACID_REFERENCE * GroundField.GROUND_REFERENCE;
        var field = GroundField.of(new long[] {acid, plain, faint}, new double[] {amount, 0.5 * S.reference(), 1e-4 * S.reference()},
                List.of(new GroundField.Entry(acid, "tag:acid_chloride", 2250), new GroundField.Entry(plain, "HydrogenSulfide", 4),
                        new GroundField.Entry(faint, "tag:acid_chloride", 1)));
        var snapshot = GroundSnapshot.of(field, S);
        assertEquals(4.51, snapshot.ph(acid), 0.01);
        assertEquals(MapColumns.quantise(field.index(acid, S)), snapshot.value(acid), "the index is the amount's");
        assertEquals(0.3118, field.index(acid, S), 0.002, "plan 3.13: 2.25 kmol of acid, index 0.31");
        assertEquals(MapColumns.dequantise(MapColumns.quantise(field.index(acid, S))), snapshot.index(acid), 0.0);
        assertTrue(Double.isNaN(snapshot.ph(plain)), "no entry the pH reads");
        assertTrue(Double.isNaN(snapshot.ph(faint)), "an unpublished column carries none");
        assertTrue(Double.isNaN(snapshot.ph(MapColumns.column(9, 9))));
        assertTrue(Double.isNaN(GroundSnapshot.EMPTY.ph(acid)));
    }
}
