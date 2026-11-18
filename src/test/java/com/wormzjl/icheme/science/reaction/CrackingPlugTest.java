package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The hot coil's plug (batch 2026-11-16-solute-reaction-system, T3 stage 2) on the medium crude's residue with the brief's
 * heat capacity, 2.9 kJ/kg K: the brief's four rows and the isothermal march. The references are the main thread's plug
 * script (an RK4 march of the same law in 4 000 steps, read from the same records), printed at full digits; the brief's
 * table rounds them. Each number to 0.5 %.
 */
class CrackingPlugTest {
    private static final String PACKAGE = "icheme:refinery";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final double CP = 2900;

    private static Cracking.Table table() { return CATALOG.crackingTable(PACKAGE).orElseThrow(); }
    private static void relative(double expected, double actual, double bound, String what) { assertEquals(expected, actual, bound * Math.abs(expected), what); }

    /** The residue's reacting oil (crude_pc10 to crude_pc12 less their resins and asphaltenes), kg per kg of the residue. */
    private static CrackingPlug.Feed residue() {
        var t = table(); var species = t.species(); var assay = CATALOG.requirePackage(PACKAGE).assays().get("icheme:medium_crude");
        double[][] content = CATALOG.contentProfile(PACKAGE); int resins = CATALOG.tagIndex("resins"), asphaltenes = CATALOG.tagIndex("asphaltenes");
        var ids = List.of("crude_pc10", "crude_pc11", "crude_pc12");
        double total = 0; for (String id : ids) total += assay.amounts().get(assay.components().indexOf(id));
        var reactants = new int[ids.size()]; var w = new double[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i); int s = -1;
            for (int k = 0; k < species.size(); k++) if (species.get(k).id().equals(id)) s = k;
            reactants[i] = t.reactantOf(id);
            w[i] = assay.amounts().get(assay.components().indexOf(id)) * (1 - content[resins][s] - content[asphaltenes][s]) / total;
        }
        return new CrackingPlug.Feed(t, reactants, w);
    }
    private static double cracked(CrackingPlug.Feed feed, CrackingPlug.Result r) { double sum = 0; for (int i = 0; i < feed.size(); i++) sum += feed.w()[i] * r.x()[i]; return sum; }
    /** The march's energy: cp (T_out - T_in) = Q + q, exact to the Newton rounds. */
    private static void closes(double inlet, double wall, CrackingPlug.Result r, String what) {
        assertEquals(wall + r.heat(), CP * (r.outlet() - inlet), 1e-9 * Math.abs(wall + r.heat()) + 1e-9, what + ": cp (T_out - T_in) = Q + q");
    }
    private static void print(String label, double wall, CrackingPlug.Feed feed, CrackingPlug.Result r) {
        System.out.printf(Locale.ROOT, "T3_PLUG %s: wall %.6f kJ/kg, outlet %.5f K, reaction heat %.6f kJ/kg, cracked %.6f %%, largest X %.6f %%, %d steps%n",
                label, wall / 1000, r.outlet(), r.heat() / 1000, 100 * cracked(feed, r), 100 * r.largest(), r.steps());
    }

    /** The visbreaker coil, 673.15 K in, set 733.15 K, 120 s, fired to hold its outlet: the wall heat that holds it. */
    @Test void theVisbreakerHeldAtItsSetPoint() {
        var feed = residue();
        var held = CrackingPlug.hold(feed, 673.15, CP, 120, CP * 60, Double.POSITIVE_INFINITY);
        var r = held.pass();
        print("visbreaker held", held.wall(), feed, r);
        assertTrue(r.complete()); assertFalse(held.capped());
        relative(217.762029e3, held.wall(), .005, "wall heat 217.8 kJ/kg");
        assertEquals(733.15, r.outlet(), 1e-6, "the outlet holds its set point");
        relative(-43.762029e3, r.heat(), .005, "reaction heat 43.76 kJ/kg");
        relative(.09897811, cracked(feed, r), .005, "maltenes cracked 9.90 %");
        relative(.43644768, r.largest(), .005, "largest X 43.6 %");
        assertEquals(r.largest(), r.x()[2], 0, "the largest is pc12's");
        closes(673.15, held.wall(), r, "held");
        assertTrue(held.rounds() <= 8, held.rounds() + " secant rounds");
    }

    /** The same coil at the duty of no reaction, 174.0 kJ/kg: its outlet falls short of the set point. */
    @Test void theVisbreakerAtTheDutyOfNoReaction() {
        var feed = residue();
        double wall = CP * 60;
        var r = CrackingPlug.fired(feed, 673.15, CP, 120, wall);
        print("visbreaker at 174 kJ/kg", wall, feed, r);
        relative(722.68226, r.outlet(), .005, "outlet 722.68 K");
        assertEquals(722.68226, r.outlet(), .01, "outlet 722.68 K, to 0.01 K");
        relative(-30.356432e3, r.heat(), .005, "reaction heat 30.36 kJ/kg");
        relative(.06876225, cracked(feed, r), .005, "maltenes cracked 6.88 %");
        relative(.31606873, r.largest(), .005, "largest X 31.6 %");
        closes(673.15, wall, r, "at 174 kJ/kg");
    }

    /** A vacuum heater, 613.15 to 683.15 K in 30 s, and a crude heater, 563.15 to 643.15 K in 60 s, on the residue's shares. */
    @Test void theHeatersHeldAtTheirSetPoints() {
        var feed = residue();
        double[][] rows = {{613.15, 683.15, 30, 203.679767e3, .679767e3, .00154463, .00771011}, {563.15, 643.15, 60, 232.106907e3, .106907e3, .00024294, .00121443}};
        for (double[] row : rows) {
            var held = CrackingPlug.hold(feed, row[0], CP, row[2], CP * (row[1] - row[0]), Double.POSITIVE_INFINITY);
            var r = held.pass(); String label = row[0] + " K to " + row[1] + " K";
            print(label, held.wall(), feed, r);
            relative(row[3], held.wall(), .005, label + ": wall heat");
            assertEquals(row[1], r.outlet(), 1e-6, label + ": the set point");
            relative(-row[4], r.heat(), .005, label + ": reaction heat");
            relative(row[5], cracked(feed, r), .005, label + ": maltenes cracked");
            relative(row[6], r.largest(), .005, label + ": largest X");
            closes(row[0], held.wall(), r, label);
        }
    }

    /**
     * Isothermal at 733.15 K for 120 s (a heat capacity without bound): the maltene part of {@code tools/cracking-law/law.mjs}'s
     * law at constant temperature, 96.27 kJ/kg and 21.63 % of the stream, each share exactly {@code 1 - exp(-k tau)}.
     */
    @Test void isothermalIsTheLawsExponential() {
        var feed = residue();
        var r = CrackingPlug.run(feed, 733.15, 1e30, List.of(new CrackingPlug.Segment(120, 0)));
        print("isothermal 733.15 K", 0, feed, r);
        relative(-96.269663e3, r.heat(), .005, "96.27 kJ/kg");
        relative(.21633134, cracked(feed, r), .005, "21.63 % of the stream");
        for (int i = 0; i < feed.size(); i++) {
            double x = -Math.expm1(-feed.table().rate(feed.reactants()[i], 733.15) * 120);
            relative(x, r.x()[i], 1e-4, "term " + i + ": 1 - exp(-k tau)");
        }
    }

    /** A duty that caps the coil: the wall heat is the cap and the outlet stays below the set point. */
    @Test void aCappedCoilFiresAtItsCap() {
        var feed = residue();
        var held = CrackingPlug.hold(feed, 673.15, CP, 120, CP * 60, 200e3);
        assertTrue(held.capped());
        assertEquals(200e3, held.wall(), 0);
        assertTrue(held.pass().outlet() < 733.15, "below the set point: " + held.pass().outlet());
        closes(673.15, held.wall(), held.pass(), "capped");
    }

    /**
     * An exchanger side against a 748 K wall (NTU 1.61), the visbreaker's inlet and residence time: each cell gives the heat
     * its own march gives the stream without reaction, {@code cp (T_k - T_k-1)} with {@code T_k = T_w - (T_w - T_k-1)
     * exp(-NTU / cells)}, even over its share of the residence time; in 1 cell and in 6. Without reaction the outlet is
     * 733.04 K and the wall gives 173.7 kJ/kg; the reaction's heat comes off it: {@code cp (T_out - T_in) = Q + q}. One cell
     * is the coil at its duty of no reaction (6.86 % cracked); six put the heat in early and crack more.
     */
    @Test void anExchangerSideAgainstAHotWall() {
        var feed = residue();
        double tau = 120, ntu = 1.61, wall = 748, inlet = 673.15;
        double dry = wall - (wall - inlet) * Math.exp(-ntu);
        double previous = Double.NaN;
        for (int cells : new int[] {1, 6}) {
            var segments = new ArrayList<CrackingPlug.Segment>();
            double t = inlet, q = 0;
            for (int k = 0; k < cells; k++) {
                double next = wall - (wall - t) * Math.exp(-ntu / cells);
                segments.add(new CrackingPlug.Segment(tau / cells, CP * (next - t) / (tau / cells)));
                q += CP * (next - t); t = next;
            }
            var r = CrackingPlug.run(feed, inlet, CP, segments);
            print("exchanger 748 K, NTU 1.61, " + cells + " cells", q, feed, r);
            assertEquals(dry, t, 1e-9, "the cells' march without reaction");
            closes(inlet, q, r, cells + " cells");
            assertTrue(cracked(feed, r) > .06 && cracked(feed, r) < .099, "between the duty of no reaction and the held coil: " + cracked(feed, r));
            if (cells == 6) assertTrue(cracked(feed, r) > previous, "the heat put in early cracks more");
            previous = cracked(feed, r);
        }
    }
}
