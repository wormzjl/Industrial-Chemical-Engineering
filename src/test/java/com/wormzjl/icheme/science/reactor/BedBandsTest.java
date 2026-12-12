package com.wormzjl.icheme.science.reactor;

import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** {@link BedBands} (K3.10): each band trips at its bound and not inside it; a steady bed asks nothing. */
class BedBandsTest {
    private static final BedTable.Reference REFERENCE = new BedTable.Reference(10, 50, 620, -3e5, 2600, 6e6, new double[]{.5, .3, .2}, List.of(1.0, 0.0),
            new double[][]{{.9, .8}, {1, 1}}, Set.of("Hydrogen", "crude_pc05"));
    private static final double OUT = 1 + 1e-9, IN = 1 - 1e-6;

    private static BedBands.Now steady() {
        return new BedBands.Now(Set.of("Hydrogen", "crude_pc05"), new double[]{.5, .3, .2}, 6e6, 620, 10, List.of(1.0, 0.0), new double[][]{{.9, .8}, {1, 1}}, false, false);
    }

    private static BedBands.Now with(UnaryOperator<BedBands.Now> change) {
        return change.apply(steady());
    }

    private static void band(String reason, double bound, java.util.function.DoubleFunction<BedBands.Now> at) {
        assertTrue(BedBands.check(REFERENCE, at.apply(bound * OUT)).orElse("").contains(reason), reason + " at its bound");
        assertTrue(BedBands.check(REFERENCE, at.apply(bound * IN)).isEmpty(), reason + " inside its bound");
    }

    @Test void aSteadyBedAsksNothing() {
        assertTrue(BedBands.check(REFERENCE, steady()).isEmpty());
    }

    @Test void eachBandTripsAtItsBoundAndNotInsideIt() {
        var s = steady();
        band("composition", BedBands.COMPOSITION, d -> new BedBands.Now(s.components(), new double[]{.5 + d / 2, .3 - d / 2, .2}, s.hydrogenPascal(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.sliceActivity(), false, false));
        band("hydrogen", BedBands.HYDROGEN * 6e6, d -> new BedBands.Now(s.components(), s.feedShares(), 6e6 - d, s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.sliceActivity(), false, false));
        band("inlet temperature", BedBands.INLET_KELVIN, d -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), 620 + d, s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.sliceActivity(), false, false));
        band("flow", BedBands.FLOW * 10, d -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(), 10 + d,
                s.quenchKilogramsPerSecond(), s.sliceActivity(), false, false));
        band("quench 1", BedBands.QUENCH, d -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                List.of(1 + d, 0.0), s.sliceActivity(), false, false));
        band("zone 1 slice 2", BedBands.ACTIVITY * .8, d -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), new double[][]{{.9, .8 - d}, {1, 1}}, false, false));
    }

    @Test void aNewComponentAClosedValveOpeningASetPointAndALoadAskASolve() {
        assertTrue(BedBands.check(REFERENCE, with(s -> new BedBands.Now(Set.of("Hydrogen", "crude_pc05", "Ammonia"), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.sliceActivity(), false, false))).orElse("").contains("Ammonia"));
        assertTrue(BedBands.check(REFERENCE, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), List.of(1.0, 1e-9), s.sliceActivity(), false, false))).orElse("").contains("quench 2"));
        assertTrue(BedBands.check(REFERENCE, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.sliceActivity(), true, false))).orElse("").contains("set point"));
        assertTrue(BedBands.check(REFERENCE, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.hydrogenPascal(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.sliceActivity(), false, true))).orElse("").contains("loaded"));
    }
}
