package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.Separation;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The salt law at entry (batch 2026-11-16-solute-reaction-system, WP6 P3b; plan 8.1) on the brief's stated desalter: 54 m²,
 * 0.184 m³/s of oil, the medium crude at 120 °C (oil 818.1 kg/m³, 1.39 mPa s; water 943.4 kg/m³) and the heavy crude at
 * 120 °C (oil 885.8 kg/m³, 3.10 mPa s), the brine drop the separator's own {@link Separation#settling} with the field's
 * 2.2 mm and without it 0.1 mm, at the constants of 2026-11-22 (wash scale 0.0125, hydrolysable 0.2 N; the brief's table had
 * 1.3 mm, 0.02 and 0.1 N: N 9.96, X_salt 83.4 % and X_hyd 45.8 % at 5 %). Each number to 1 % of a hand calculation (the same drag, five passes).
 */
class DesaltingTest {
    private static final double AREA = 54, FLOW = .184, WATER = 943.4;

    private static Desalting.Removal medium(double drop, double wash) { return Desalting.removal(Separation.settling(drop, WATER - 818.1, 1.39e-3, 818.1), AREA, FLOW, wash); }
    private static void near(double expected, double actual, String what) { assertEquals(expected, actual, .01 * expected, what); }
    private static void print(String label, Desalting.Removal r) {
        System.out.printf(Locale.ROOT, "P3B_LAW %s: N %.4f, W %.3f, E %.5f, X_salt %.4f %%, X_hyd %.4f %%%n", label, r.number(), r.wash(), r.meeting(), 100 * r.salt(), 100 * r.hydrolysable());
    }

    @Test void theMediumCrudeWithTheFieldReproducesTheTable() {
        double[] wash = {.01, .03, .05, .08}, salt = {.5195, .8578, .9261, .9418};
        for (int k = 0; k < wash.length; k++) {
            var r = medium(Separation.FIELD.brine(), wash[k]);
            print("medium 120 C, field, wash " + wash[k], r);
            near(16.66, r.number(), "N");
            near(salt[k], r.salt(), "X_salt at " + wash[k]);
        }
        near(.7551, medium(Separation.FIELD.brine(), .05).hydrolysable(), "X_hyd at 5 %");
        // The law at a given N (WP6 P5c, the process simulator's desalter) is the same law: both forms agree exactly.
        var r = medium(Separation.FIELD.brine(), .05);
        assertEquals(r, Desalting.removal(r.number(), .05), "removal(N, W) is removal(speed, area, flow, W)");
    }

    @Test void withoutTheFieldTheFineBrineBarelySettles() {
        var r = medium(Separation.NO_FIELD.brine(), .05);
        print("medium 120 C, no field, wash 0.05", r);
        near(.1423, r.number(), "N");
        near(.1223, r.salt(), "X_salt");
    }

    @Test void theHeavyCrudeSettlesSlower() {
        var r = Desalting.removal(Separation.settling(Separation.FIELD.brine(), WATER - 885.8, 3.10e-3, 885.8), AREA, FLOW, .05);
        print("heavy 120 C, field, wash 0.05", r);
        near(7.215, r.number(), "N");
        near(.8622, r.salt(), "X_salt");
    }

    @Test void aDryCrudeLosesNoSaltAndTheMeetingIsTheLaws() {
        var dry = medium(Separation.FIELD.brine(), 0);
        assertEquals(0, dry.salt()); assertEquals(0, dry.hydrolysable()); assertEquals(0, dry.meeting());
        double[] wash = {.01, .03, .05, .08}, e = {.551, .909, .982, .998};
        for (int k = 0; k < wash.length; k++) assertEquals(e[k], Desalting.meeting(wash[k]), .005, "E at " + wash[k]);
        var still = Desalting.removal(1e-3, AREA, 0, .05);
        assertEquals(Double.POSITIVE_INFINITY, still.number()); assertEquals(still.meeting(), still.salt(), 0, "no oil flow: X = E");
    }
}
