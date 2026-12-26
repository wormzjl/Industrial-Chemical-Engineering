package com.wormzjl.icheme.science.flowsheet.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.wormzjl.icheme.science.plant.column.SolventService;
import org.junit.jupiter.api.Test;

/**
 * What a column's solve says of its solvent, as the sheet's warning. The bound gas law settles over all of its tested range
 * ({@code BoundGasTest}), so no column of a player's reaches the second; the seam is what stands between them.
 */
final class ColumnNoticeTest {
    @Test
    void whatTheSolveSaysIsTheSheetsWarning() {
        assertNull(ColumnBlockSolve.notice("T", null));
        assertEquals("column.unserved", ColumnBlockSolve.notice("T", SolventService.UNSERVED).key());
        assertEquals("column.unsettled", ColumnBlockSolve.notice("T", "Warning: the bound gas of the bottoms did not settle; it keeps the feed's share").key());
    }
}
