package com.wormzjl.icheme.science.reactor;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The oxygen's law: its measured rate, what burns first, and the elements' and energy's balance of what it makes. */
class OxidationTest {
    private static final List<String> IDS = List.of("Hydrogen", "Oxygen", "Nitrogen", "CarbonDioxide", "SulfurDioxide", "HydrogenSulfide", "Cut", "Chloride", "Water");
    /** C, H, N, O, S, Cl. */
    private static final double[][] FORMULAS = {{0, 2, 0, 0, 0, 0}, {0, 0, 0, 2, 0, 0}, {0, 0, 2, 0, 0, 0}, {1, 0, 0, 2, 0, 0}, {0, 0, 0, 2, 1, 0}, {0, 2, 0, 0, 1, 0},
            {14, 26, 0, 0, 0, 0}, {1, 3, 0, 0, 0, 1}, {0, 2, 0, 1, 0, 0}};
    private static final double[] ATOMS = {.012011, .001008, .014007, .015999, .03206, .03545};
    private static final double[] HEAT = {0, 0, 0, -393500, -296800, -20600, -308600, -82000, -241814};

    private static double[] weights() {
        var out = new double[IDS.size()];
        for (int i = 0; i < out.length; i++) for (int e = 0; e < ATOMS.length; e++) out[i] += FORMULAS[i][e] * ATOMS[e];
        return out;
    }

    private static Oxidation law() {
        var cut = new boolean[IDS.size()];
        cut[6] = true;
        return new Oxidation(IDS, weights(), cut, FORMULAS, id -> HEAT[IDS.indexOf(id)], List.of("sulfur", "nitrogen", "nickel"));
    }

    private static double[] moles(double hydrogen, double oxygen, double sulfide, double oil) {
        return new double[]{hydrogen, oxygen, 5, 0, 0, sulfide, oil, 1, 0};
    }

    private static BedStream stream(double[] moles, double[][] tags) {
        return new BedStream(moles, tags == null ? new double[0][] : tags, 0);
    }

    /** The published point: 75 % at 250 °C and 22 500 an hour; at a hydrotreater's 500 an hour none is left at 300 °C, and a cold bed burns nothing. */
    @Test
    void theRateIsThePublishedOne() {
        var law = law();
        double gas = 1 / Oxidation.NORMAL_VOLUME / 3600;
        assertEquals(.75, law.conversion(523.15, 1, 22500 * gas), 1e-12);
        assertEquals(1, law.conversion(573.15, 1, 500 * gas), 1e-12);
        assertTrue(law.conversion(298.15, 1, 500 * gas) < .003, "a cold bed: " + law.conversion(298.15, 1, 500 * gas));
        assertEquals(0, law.conversion(Double.NaN, 1, gas));
        assertEquals(0, law.conversion(600, 0, gas));
    }

    @Test
    void hydrogenBurnsFirst() {
        var in = moles(10, 1, .5, 2);
        var b = law().burn(in, null, 1);
        var out = b.of(stream(in, null), 1).moles();
        assertEquals(8, out[0], 1e-15);
        assertEquals(0, out[1], 0, "all the oxygen");
        assertEquals(2, out[8], 1e-15);
        assertEquals(in[6], out[6], 0, "the oil is not touched");
        assertEquals(2 * 241814, b.heat(), 1e-9);
        // a third of it, half gone
        assertEquals(.5, law().burn(in, null, .5).of(stream(in, null), 1).moles()[1], 1e-15);
    }

    /** Oxygen beyond the hydrogen burns the rest in proportion to its need, the oil with its tags; the elements balance. */
    @Test
    void theRestBurnsWithItsTagsAndTheElementsBalance() {
        double[] weights = weights();
        for (double oxygen : new double[]{3, 12, 80}) {
            var in = moles(2, oxygen, .5, 2);
            double oil = 2 * weights[6];
            var tags = new double[3][IDS.size()];
            tags[0][6] = .02 * oil;
            tags[1][6] = .003 * oil;
            tags[2][6] = 1e-5 * oil;
            var b = law().burn(in, tags, 1);
            var burnt = b.of(stream(in, tags), 1);
            var out = burnt.moles();
            var left = burnt.tags();
            assertEquals(b.heat(), burnt.enthalpy(), 0, "the heat is the stream's");
            double before = 0, after = 0;
            for (int i = 0; i < in.length; i++) {
                before += in[i] * weights[i];
                after += out[i] * weights[i];
                assertTrue(out[i] >= 0, IDS.get(i) + " " + out[i]);
            }
            assertEquals(before, after, 1e-9 * before, "the mass at " + oxygen);
            double sulfur = in[5] + tags[0][6] / .03206, stays = out[5] + out[4] + left[0][6] / .03206;
            assertEquals(sulfur, stays, 1e-12 * sulfur, "the sulfur at " + oxygen);
            assertEquals(out[6] / in[6], left[2][6] / tags[2][6], 1e-12, "a tag goes with its oil");
            assertEquals(0, out[0], 0, "the hydrogen is gone");
            assertEquals(1, out[7], 0, "a chloride does not burn");
            if (oxygen < 50) assertEquals(0, out[1], 0, "the oxygen is gone at " + oxygen);
            else {
                assertEquals(0, out[6], 0, "the oil is gone");
                assertEquals(law().spare(in, tags), out[1], 1e-9, "what oxygen it spares");
            }
        }
    }

    @Test
    void nothingBurnsWithoutOxygenOrFuel() {
        assertNull(law().burn(moles(10, 0, 0, 1), null, 1));
        assertNull(law().burn(moles(0, 1, 0, 0), null, 1));
        assertNull(law().burn(moles(10, 1, 0, 1), null, 0));
        assertEquals(1, law().spare(moles(0, 1, 0, 0), null), 0);
    }

    /** The feed's and the hydrogen's oxygen burn as one stream; a quench with no fuel keeps its own, and burns the effluent's hydrogen at the foot. */
    @Test
    void anIntakeBurnsAtTheTopAndAQuenchAtTheFoot() {
        var law = law();
        var feed = stream(moles(0, 1, 0, 2), null);
        var hydrogen = stream(moles(10, 0, 0, 0), null);
        var air = stream(new double[]{0, 1, 4, 0, 0, 0, 0, 0, 0}, null);
        var fired = law.fire(feed, hydrogen, air, 1);
        assertEquals(0, fired.feed().moles()[1], 0);
        assertEquals(8, fired.hydrogen().moles()[0], 1e-15);
        assertEquals(2, fired.hydrogen().moles()[8], 1e-15, "the water rides the hydrogen");
        assertEquals(fired.topHeat(), fired.hydrogen().enthalpy(), 0);
        assertTrue(fired.spare());
        assertSame(air, fired.quench());
        var foot = law.foot(fired.feed().plus(fired.hydrogen()).plus(air), 1);
        assertEquals(6, foot.moles()[0], 1e-15);
        assertEquals(0, foot.moles()[1], 0);
        assertNull(law.fire(stream(moles(0, 0, 0, 1), null), hydrogen, hydrogen, 1), "no oxygen");
    }
}
