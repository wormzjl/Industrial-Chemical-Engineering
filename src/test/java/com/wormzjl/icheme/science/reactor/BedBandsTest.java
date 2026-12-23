package com.wormzjl.icheme.science.reactor;

import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** {@link BedBands} (K3.10): each band trips at its bound and not inside it; a steady bed asks nothing. */
class BedBandsTest {
    private static final BedTable.Reference REFERENCE = new BedTable.Reference(10, 50, 620, 6e6, new double[]{.5, .3, .2}, new double[]{1, 0},
            new double[]{.9, 1}, List.of("Hydrogen", "crude_pc05"), new long[]{3});
    /** The hydrogen stream the table was solved on: hydrogen and 2 % hydrogen sulfide, by moles. */
    private static final double[] GAS = {.98, .02};
    /** What the nitrogen left of the cracking rate where the table was solved: 0.19 ppm. */
    private static final double[] CRACKING = {.9};
    /** The oil's sulfur where the table was solved, kg/kg. */
    private static final double SULFUR = .03;
    private static final double OUT = 1 + 1e-9, IN = 1 - 1e-6;

    private static BedBands.Now steady() {
        return new BedBands.Now(Set.of("Hydrogen", "crude_pc05"), new double[]{.5, .3, .2}, GAS, 5, 620, 10, List.of(1.0, 0.0), new double[]{.9, 1}, CRACKING, SULFUR, false);
    }

    private static BedBands.Now with(UnaryOperator<BedBands.Now> change) {
        return change.apply(steady());
    }

    private static void band(String reason, double bound, java.util.function.DoubleFunction<BedBands.Now> at) {
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, at.apply(bound * OUT)).orElse("").contains(reason), reason + " at its bound");
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, at.apply(bound * IN)).isEmpty(), reason + " inside its bound");
    }

    @Test void aSteadyBedAsksNothing() {
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, steady()).isEmpty());
    }

    @Test void eachBandTripsAtItsBoundAndNotInsideIt() {
        var s = steady();
        band("composition", BedBands.COMPOSITION, d -> new BedBands.Now(s.components(), new double[]{.5 + d / 2, .3 - d / 2, .2}, s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("hydrogen stream's composition", BedBands.COMPOSITION, d -> new BedBands.Now(s.components(), s.feedShares(), new double[]{.98 - d / 2, .02 + d / 2}, s.hydrogenPerKilogram(),
                s.inletKelvin(), s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("hydrogen moved", BedBands.HYDROGEN * 5, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), 5 - d, s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("inlet temperature", BedBands.INLET_KELVIN, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), 620 + d, s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("flow", BedBands.FLOW * 10, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), 10 + d,
                s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("quench 1", BedBands.QUENCH, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                List.of(1 + d, 0.0), s.zoneActivity(), s.cracking(), s.sulfur(), false));
        band("zone 1's activity", BedBands.ACTIVITY * .9, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), new double[]{.9 - d, 1}, s.cracking(), s.sulfur(), false));
        band("nitrogen", BedBands.NITROGEN * .9, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.zoneActivity(), new double[]{.9 - d}, s.sulfur(), false));
        band("sulfur", BedBands.SULFUR * SULFUR, d -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), SULFUR - d, false));
    }

    /** A table solved with no hydrogen: any that comes asks one. */
    @Test void hydrogenOnATableSolvedWithNoneAsksASolve() {
        var none = new BedTable.Reference(10, 0, 620, 0, new double[]{.5, .3, .2}, new double[]{1, 0}, new double[]{.9, 1}, REFERENCE.names(), REFERENCE.present());
        assertTrue(BedBands.check(none, GAS, CRACKING, SULFUR, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), 1e-6, s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false))).orElse("").contains("hydrogen moved"));
    }

    @Test void aNewComponentAClosedValveOpeningAndASetPointAskASolve() {
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, with(s -> new BedBands.Now(Set.of("Hydrogen", "crude_pc05", "Ammonia"), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), false))).orElse("").contains("Ammonia"));
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), List.of(1.0, 1e-9), s.zoneActivity(), s.cracking(), s.sulfur(), false))).orElse("").contains("quench 2"));
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, SULFUR, with(s -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(),
                s.feedKilogramsPerSecond(), s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), s.sulfur(), true))).orElse("").contains("set point"));
    }

    /** The first sulfur of an oil that had none asks a table; a bed that treats nothing never does. */
    @Test void sulfurAsksOnlyWhereABedTreats() {
        var s = steady();
        java.util.function.DoubleFunction<BedBands.Now> at = v -> new BedBands.Now(s.components(), s.feedShares(), s.gasShares(), s.hydrogenPerKilogram(), s.inletKelvin(), s.feedKilogramsPerSecond(),
                s.quenchKilogramsPerSecond(), s.zoneActivity(), s.cracking(), v, false);
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, 0, at.apply(BedBands.SULFUR_FLOOR)).orElse("").contains("sulfur"));
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, 1e-7, at.apply(9e-6)).isEmpty(), "a move under the floor makes no heat");
        assertTrue(BedBands.check(REFERENCE, GAS, CRACKING, Double.NaN, at.apply(Double.NaN)).isEmpty());
    }

    /** The factor at a reactor's inlet: organic nitrogen whole, the ammonia's at a tenth, whichever stream brings it; by the oil's mass. */
    @Test void nitrogenSlowsCrackingByWhatBothStreamsBring() {
        double k = 6e5, atom = .014007;
        assertEquals(1, RateTerms.nitrogenInhibition(k, .1, 0, 0, atom, 26), 0);
        assertEquals(1 / (1 + .6 * .19), RateTerms.nitrogenInhibition(k, .1, .19e-6 * 26, 0, atom, 26), 1e-12);
        assertEquals(1 / (1 + .6 * (.19 + .1 * 40)), RateTerms.nitrogenInhibition(k, .1, .19e-6 * 26, 40e-6 * 26 / atom, atom, 26), 1e-12);
        assertEquals(1, RateTerms.nitrogenInhibition(k, .1, 1, 1, atom, 0), 0, "no oil, nothing to slow");
    }
}
