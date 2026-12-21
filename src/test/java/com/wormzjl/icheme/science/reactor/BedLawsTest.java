package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.solute.TagKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A table is checked where it is born (review K3R-01 and K3R-13): {@link BedCycle.Laws} names what a record needs that the
 * axis lacks, a solve on such laws is refused (no exception), and a cycle never reads index -1. The laws are shared, and the
 * shared axis hands out copies of its arrays (K3R-07).
 */
class BedLawsTest {
    private static BedTable.Axis without(String component, String tag) {
        var full = BedCycleConservationTest.axis();
        var names = new ArrayList<String>();
        var mass = new ArrayList<Double>();
        var cuts = new ArrayList<Boolean>();
        for (int i = 0; i < full.components().size(); i++) {
            if (full.components().get(i).equals(component)) continue;
            names.add(full.components().get(i));
            mass.add(full.molarMass(i));
            cuts.add(full.cut(i));
        }
        var m = new double[names.size()];
        var c = new boolean[names.size()];
        for (int i = 0; i < m.length; i++) {
            m[i] = mass.get(i);
            c[i] = cuts.get(i);
        }
        List<TagKind> tags = BedCycleConservationTest.CATALOG.tags().stream().filter(t -> !t.id().equals(tag)).toList();
        return BedTable.Axis.of(names, m, c, tags);
    }

    @Test void theWholeAxisRefusesNothingAndItsLawsAreShared() {
        var axis = BedCycleConservationTest.axis();
        var records = BedCycleConservationTest.records();
        var laws = BedCycle.Laws.of(axis, records);
        assertNull(laws.refusal());
        assertSame(laws, BedCycle.Laws.of(axis, List.copyOf(records)), "one laws object for an axis and its records");
    }

    @Test void anAxisWithoutPentaneRefusesTheCrackingRecords() {
        var refusal = BedCycle.Laws.of(without("N-pentane", null), BedCycleConservationTest.records()).refusal();
        assertNotNull(refusal);
        assertTrue(refusal.contains("N-pentane"), refusal);
    }

    @Test void anAxisWithoutATagARecordConsumesRefusesIt() {
        var refusal = BedCycle.Laws.of(without(null, "nitrogen"), BedCycleConservationTest.records()).refusal();
        assertNotNull(refusal);
        assertTrue(refusal.contains("nitrogen"), refusal);
    }

    @Test void aSolveOnRefusedLawsIsRefusedNotThrown() {
        var axis = without("N-pentane", null);
        var design = BedCycleConservationTest.design(0);
        var catalysts = BedSolve.Catalysts.of(design, BedCycleConservationTest.CATALOG.catalysts());
        int n = axis.components().size(), tags = axis.tags().size();
        var thermo = new IsothermalBedThermo(axis, 600, 800, 1e-3, 30, 1.6e-5, new double[axis.cutIndices().length]);
        var inputs = new BedSolve.Inputs(design, catalysts, BedCycleConservationTest.records(), axis,
                BedSolve.Cuts.of(BedCycleConservationTest.CATALOG, BedCycleConservationTest.PACKAGE, axis),
                Collections.nCopies(design.zones().size(), CatalystState.fresh(1)), BedStream.empty(n, tags), BedStream.empty(n, tags), List.of(), 1);
        var outcome = assertDoesNotThrow(() -> BedSolve.solve(inputs, thermo, () -> { }));
        var refused = assertInstanceOf(BedSolve.Refused.class, outcome);
        assertTrue(refused.reason().contains("N-pentane"), refused.reason());
    }

    @Test void theSharedAxisHandsOutCopies() {
        var axis = BedCycleConservationTest.axis();
        double before = axis.molarMass(0);
        axis.molarMass()[0] = -1;
        axis.cut()[0] = !axis.cut(0);
        axis.tagMolarMass()[0] = -1;
        assertEquals(before, axis.molarMass(0));
        assertNotEquals(-1, axis.tagMolarMass(0));
        var row = StangelandKernel.row(StangelandKernel.cuts(new double[]{400, 500, 600}, new Double[]{null, null, null}, new Double[]{null, null, null}), 2, 0, 0,
                StangelandKernel.Form.STANGELAND);
        row.ifPresent(r -> {
            double first = r.entry(2);
            r.cuts()[0] = -1;
            assertEquals(first, r.entry(2), "a kernel row hands out a copy of its shares");
        });
    }
}
