package com.wormzjl.icheme.science.integrity;

import org.junit.jupiter.api.Test;

import static com.wormzjl.icheme.science.integrity.Anchors.*;
import static com.wormzjl.icheme.science.integrity.Metallurgy.*;
import static org.junit.jupiter.api.Assertions.*;

/** Plan sections 3.3 and 8: erosion of walls, trims and pumps. */
class ErosionLawTest {
    private static final double YEAR = 20;

    /** Process hours a new trim lasts at {@code share} and a drop of {@code bar} on a liquid of 800 kg/m³. */
    private static double trimHours(double share, double bar) {
        return 1 / ErosionLaw.trim(share, ErosionLaw.trimSpeed(bar * 1e5, 800), YEAR) / 3600;
    }

    @Test
    void wallAnchors() {
        formula(.015229231509727027, ErosionLaw.wall(CARBON_STEEL, .01, 2), "1 wt% at 2 m/s (the plan prints 0.015)");
        formula(.16493848884661177, ErosionLaw.wall(CARBON_STEEL, .01, 5), "1 wt% at 5 m/s (the plan prints 0.16)");
        assertEquals(1, ErosionLaw.wall(CARBON_STEEL, .01, 10), 1e-12, "the reference");
        double[] factor = {1, .8, .5, .4};
        for (var m : values()) assertEquals(factor[m.ordinal()] * ErosionLaw.wall(CARBON_STEEL, .02, 3), ErosionLaw.wall(m, .02, 3), 1e-15, m.name());
        // Section 3.3: relative loss at the same solids against a tube at 2 m/s.
        double tube = ErosionLaw.wall(CARBON_STEEL, .01, 2);
        formula(222.86094420380783, ErosionLaw.wall(CARBON_STEEL, .01, 16) / tube, "a trim at 16 m/s (the plan prints 220)");
        plan(1700, ErosionLaw.wall(CARBON_STEEL, .01, 35) / tube, "a trim at 35 m/s");
        formula(1142.450188197167, ErosionLaw.wall(CARBON_STEEL, .01, 30) / tube, "an impeller tip at 30 m/s (the plan prints 1 100)");
    }

    @Test
    void trimAnchors() {
        formula(7.0710678118654755, ErosionLaw.trimSpeed(.2e5, 800), "0.2 bar (the plan prints 7)");
        formula(15.811388300841896, ErosionLaw.trimSpeed(1e5, 800), "1 bar (the plan prints 16)");
        formula(35.35533905932738, ErosionLaw.trimSpeed(5e5, 800), "5 bar (the plan prints 35)");
        plan(71, ErosionLaw.trimSpeed(20e5, 800), "20 bar");
        plan(860, trimHours(.01, .2), "0.2 bar, 1 wt%");
        plan(105, trimHours(.01, 1), "1 bar, 1 wt%");
        plan(13, trimHours(.01, 5), "5 bar, 1 wt%");
        formula(2.152208054086233, trimHours(.01, 20), "20 bar, 1 wt% (the plan prints 2.1)");
        plan(172, trimHours(.05, .2), "0.2 bar, 5 wt%");
        plan(21, trimHours(.05, 1), "1 bar, 5 wt%");
        formula(2.6097099217244883, trimHours(.05, 5), "5 bar, 5 wt% (the plan prints 2.7)");
        formula(.43044161081724663, trimHours(.05, 20), "20 bar, 5 wt% (the plan prints 0.4)");
        assertEquals(ErosionLaw.trim(.01, 16, 20) / 2, ErosionLaw.trim(.01, 16, 40), 1e-20, "the year scales the rate");
    }

    /** Process hours a standard trim lasts in cavitation from {@code p1} to {@code p2} on a liquid of vapour pressure {@code pv} (bar), one corrosion year 500 h. */
    private static double cavitationHours(double p1, double p2, double pv) {
        return 1 / ErosionLaw.perYear(ErosionLaw.cavitation((p1 - pv) / (p1 - p2), (p1 - p2) * 1e5), 500) / 3600;
    }

    /** Process hours a trim lasts in flashing: {@code kg} kg/s at vapour mass share {@code x}, the phases at {@code rv} and {@code rl} kg/m³, an outlet bore of {@code d} m. */
    private static double flashingHours(double x, double rv, double rl, double kg, double d) {
        double vv = x / rv, vl = (1 - x) / rl, speed = kg * (vv + vl) / (Math.PI * d * d / 4);
        return 1 / ErosionLaw.perYear(ErosionLaw.flashing(vv / (vv + vl), 1 - x, speed), 500) / 3600;
    }

    /** CONTROL_VALVE_DAMAGE_PLAN.md law A on Tullis (NUREG/CR-6031): the anchor, σ_id's pressure scale effect and the services table. */
    @Test
    void cavitationAnchors() {
        formula(6.302153724070941, ErosionLaw.CAVITATION_SPEED, "V_c (the plan prints 6.30)");
        assertEquals(1, ErosionLaw.cavitation(ErosionLaw.CHOKING, 9.97e5 / ErosionLaw.CHOKING), 1e-9, "the anchor: water from 10 bar at σ_ch, one year");
        plan(1.657, ErosionLaw.incipient(1e5), "σ_id at 1 bar");
        plan(1.800, ErosionLaw.incipient(6e5), "σ_id at 6 bar");
        plan(1.847, ErosionLaw.incipient(10e5), "σ_id at 10 bar");
        plan(1.917, ErosionLaw.incipient(20.7e5), "σ_id at 20.7 bar");
        assertEquals(ErosionLaw.incipient(20.7e5), ErosionLaw.incipient(200e5), "the scale effect is read to 300 psi only");
        assertEquals(Double.POSITIVE_INFINITY, cavitationHours(4, 2.5, .042), "cooling water 30 °C, 4 → 2.5 bar: none");
        plan(610, cavitationHours(10, 2, .0317), "cold water 10 → 2 bar");
        formula(1941.5707664653241, cavitationHours(8, 3, 1.5), "pumped reflux, drum 1.5 bar, 8 → 3 bar (the plan prints 1900)");
        plan(210, cavitationHours(20, 5, 3), "pumped product, drum 3 bar, 20 → 5 bar");
        plan(14, cavitationHours(40, 10, .0317), "cold water 40 → 10 bar");
        plan(4.26, cavitationHours(150, 50, .0317), "cold water 150 → 50 bar (the plan prints 4.3)");
        plan(4.97, cavitationHours(110, 10, 4.76), "boiler feedwater 150 °C, 110 → 10 bar (the plan prints 5.0)");
        assertTrue(cavitationHours(6, 1.6, 1.5) > 100 * 500, "pumped reflux, drum 1.5 bar, 6 → 1.6 bar: more than 100 y");
    }

    /** Law A's shape: none from σ_id up, the most near σ_ch, a linear fall to none at σ = 1, none below. */
    @Test
    void cavitationPeaksNearChokingAndFallsToSuperCavitation() {
        double head = 10e5;
        assertEquals(0, ErosionLaw.cavitation(ErosionLaw.incipient(head), head / ErosionLaw.incipient(head)), "incipient damage");
        double previous = 0;
        for (double sigma = 1.84; sigma >= ErosionLaw.CHOKING; sigma -= .01) {
            double i = ErosionLaw.cavitation(sigma, head / sigma);
            assertTrue(i >= previous, "rises toward choking at σ " + sigma);
            previous = i;
        }
        double peak = ErosionLaw.cavitation(ErosionLaw.CHOKING, head / ErosionLaw.CHOKING);
        assertEquals(peak / 2, ErosionLaw.cavitation(1.15, head / 1.15), 1e-12 * peak, "half-way from σ_ch to 1 at the same P1 − Pv");
        assertEquals(0, ErosionLaw.cavitation(1, head));
        assertEquals(0, ErosionLaw.cavitation(Math.nextDown(1.0), head), "flashing is law B's");
        // At a fixed σ the damage grows as (P1 − Pv)^2.5 while σ_id does not move (above 300 psi).
        double a = ErosionLaw.cavitation(1.5, 30e5 / 1.5), b = ErosionLaw.cavitation(1.5, 60e5 / 1.5);
        assertEquals(Math.pow(2, 2.5), b / a, 1e-9, "doubled P1 − Pv");
    }

    /** Law B: the services table of the plan; a dry gas wears nothing, the liquid share weights it. */
    @Test
    void flashingAnchors() {
        formula(125.44225487741762, flashingHours(.0741, .863, 950, 5, .1023), "hot water 150 °C, 10 → 1.5 bar, DN100 (the plan prints 130)");
        plan(41, flashingHours(.32, 1.8, 420, 1, .05), "LNG 159 K, 40 bar → 1 atm, 50 mm");
        formula(1235.9337465491672, flashingHours(.0327, 1.65, 932, 5, .0779), "hot water 150 °C, 10 → 3 bar, DN80 (the plan prints 1200)");
        assertTrue(flashingHours(.005, 15, 600, 3, .0779) > 100 * 500, "drum level valve, saturated hydrocarbon: more than 100 y");
        assertEquals(0, ErosionLaw.flashing(1, 0, 90), "a dry gas");
        assertEquals(ErosionLaw.flashing(1, .02, 25) / 2, ErosionLaw.flashing(1, .01, 25), 1e-15, "in proportion to the liquid");
        assertTrue(1 / ErosionLaw.flashing(1, .01, 25) > 100, "wet gas, 1 % liquid, 25 m/s: more than 100 y");
        assertEquals(ErosionLaw.trimSolids(.01, 40), ErosionLaw.flashing(1, 1, 40) * .01 / ErosionLaw.SHARE, 1e-12, "the particle law's speed exponent and reference");
    }

    @Test
    void theTrimLawsAreZeroOutsideTheirRangeAndFinite() {
        double[] any = {Double.NaN, Double.NEGATIVE_INFINITY, -1, 0, 1e-9, .5, 1, 1.2, 1.3, 2, 50, 1e6, Double.MAX_VALUE, Double.POSITIVE_INFINITY};
        for (double x : any) for (double y : any) {
            assertFinite(ErosionLaw.cavitation(x, y));
            for (double z : any) assertFinite(ErosionLaw.flashing(x, y, z));
            assertFinite(ErosionLaw.perYear(x, y));
            if (!(y > 0)) assertEquals(0, ErosionLaw.cavitation(x, y), "drop " + y);
            if (!(x >= 1) || x == Double.POSITIVE_INFINITY) assertEquals(0, ErosionLaw.cavitation(x, y), "σ " + x);
            if (!(x > 0)) assertEquals(0, ErosionLaw.perYear(x, 500));
            if (!(y > 0)) assertEquals(0, ErosionLaw.perYear(1, y));
        }
    }

    @Test
    void thePumpsSolidsIntensity() {
        plan(.18, ErosionLaw.solidsIntensity(.01), "1 wt%");
        formula(8 / .18, 8 / ErosionLaw.solidsIntensity(.01), "process hours at the default erosion life (the plan prints 44)");
        assertEquals(0, ErosionLaw.solidsIntensity(.001));
        assertEquals(1, ErosionLaw.solidsIntensity(.051), 1e-12);
        assertEquals(1, ErosionLaw.solidsIntensity(1));
    }

    @Test
    void erosionRisesWithShareAndSpeed() {
        for (double v = .1; v < 200; v *= 1.3)
            for (double phi = 1e-4; phi < 1; phi *= 1.7) {
                for (var m : values()) {
                    double faster = ErosionLaw.wall(m, phi, v * 1.3);
                    assertTrue(faster > ErosionLaw.wall(m, phi, v) || faster == CorrosionLaw.MAX_RATE, m + " speed " + v);
                    assertTrue(ErosionLaw.wall(m, phi * 1.7, v) >= ErosionLaw.wall(m, phi, v), m + " share " + phi);
                }
                assertTrue(ErosionLaw.trim(phi, v * 1.3, YEAR) > ErosionLaw.trim(phi, v, YEAR));
                assertTrue(ErosionLaw.trim(phi * 1.7, v, YEAR) >= ErosionLaw.trim(phi, v, YEAR));
                assertTrue(ErosionLaw.solidsIntensity(phi * 1.7) >= ErosionLaw.solidsIntensity(phi));
            }
        for (double dp = 1e3; dp < 1e8; dp *= 2) assertTrue(ErosionLaw.trimSpeed(dp * 2, 800) > ErosionLaw.trimSpeed(dp, 800));
    }

    @Test
    void nothingErodesWithoutShareOrSpeedAndNothingIsNaN() {
        double[] bad = {Double.NaN, 0, -1, Double.NEGATIVE_INFINITY};
        double[] any = {Double.NaN, -1, 0, 1e-9, .01, 1, 50, 1e6, Double.MAX_VALUE, Double.POSITIVE_INFINITY};
        for (double b : bad) for (double x : any) {
            for (var m : values()) {
                assertEquals(0, ErosionLaw.wall(m, b, x), "share " + b);
                assertEquals(0, ErosionLaw.wall(m, x, b), "speed " + b);
            }
            assertEquals(0, ErosionLaw.trim(b, x, YEAR));
            assertEquals(0, ErosionLaw.trim(x, b, YEAR));
            assertEquals(0, ErosionLaw.trim(x, x, b), "year " + b);
            assertEquals(0, ErosionLaw.trimSpeed(b, x));
            assertEquals(0, ErosionLaw.trimSpeed(x, b));
            assertEquals(0, ErosionLaw.solidsIntensity(b));
        }
        for (double x : any) for (double y : any) {
            for (var m : values()) assertFinite(ErosionLaw.wall(m, x, y));
            assertFinite(ErosionLaw.trim(x, y, YEAR));
            assertFinite(ErosionLaw.trimSpeed(x, y));
            assertFinite(ErosionLaw.solidsIntensity(x));
        }
    }

    private static void assertFinite(double r) {
        assertTrue(r >= 0 && Double.isFinite(r), "got " + r);
    }
}
