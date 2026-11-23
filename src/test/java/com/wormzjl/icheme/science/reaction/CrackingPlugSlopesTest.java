package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.LightCrackingPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The cracking plug's exact slopes (batch 2026-11-23-cracking-still-pipe, EXACT_SLOPES_PLAN.md section 3.6): the light
 * plan's slopes against central differences of its rates, the plug field's against differences of the field, and the
 * marches on a captured pass (a refinery exchanger side, 1.6e22 s, 12 cuts and 9 gas steps; its numbers inline at full
 * digits), on its gas alone and on a held coil. The step counts are pins.
 */
class CrackingPlugSlopesTest {
    private static final CrackingPlan PLAN = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").tagModel().cracking();
    private static final LightCrackingPlan LIGHT = PLAN.light();

    // The captured pass (CRACK_PASS, kind run-HeatSide).
    private static final double T_IN = 458.52610300147325, CP = 2447.8547749535996, INERT = 0.03190371663218316, PASCAL = 663037.8398012134;
    private static final List<String> REACTANTS = List.of("crude_pc01", "crude_pc02", "crude_pc03", "crude_pc04", "crude_pc05", "crude_pc06",
            "crude_pc07", "crude_pc08", "crude_pc09", "crude_pc10", "crude_pc11", "crude_pc12");
    private static final double[] W = {0.024104133722766895, 0.05781671132190014, 0.07644316343055906, 0.08940128440340889,
            0.09558679713660612, 0.09551223308060448, 0.10127007319415243, 0.11325688862891142, 0.10985950530769549,
            0.06701371997780323, 0.03039355493645098, 0.014341917076130075};
    /** Eight even segments of the residence time, each this long, s, at these wall powers, W/kg. */
    private static final double SEGMENT_SECONDS = 2.0518379868649305E21;
    private static final double[] SEGMENT_POWER = {3.879487568743469E-18, -1.802972022183407E-17, -7.68556541054586E-18, -3.302177749692106E-18,
            -1.366238647979304E-18, -4.728872657262098E-19, -5.759306234696029E-20, 1.381559653983283E-19};
    private static final List<String> GAS_SPECIES = List.of("Butene-1", "Ethane", "Ethylene", "Hydrogen", "Isobutane", "Isobutene", "Methane",
            "N-butane", "Propane", "Propylene");
    private static final double[] GAS_AMOUNTS = {0.0, 0.008349027017732272, 0.0, 0.0, 0.004369794722697285, 0.0, 0.0068582552897859484,
            0.008307177897799705, 0.0126847282468009, 0.0};
    /** Per cut, the methane and the n-butane its cracking makes, mol per kg cracked; every other species 0. */
    private static final double[] MADE_METHANE = {1.308998429201885, 1.4140689432475149, 1.394002980272892, 1.506219998061694,
            1.4068522287244443, 1.399522669862147, 1.4296439286197924, 1.4384990823217325, 1.4935980996400968, 1.532278233898505,
            1.5201915664033627, 1.5844549747813148};
    private static final double[] MADE_BUTANE = {0.216784636507221, 0.23418547724688224, 0.2308623315558112, 0.24944671245999778,
            0.23299030939964951, 0.23177645328013513, 0.23676486731123325, 0.23823137883154205, 0.24735638629893028,
            0.25376224489906024, 0.25176055890688104, 0.26240329102568394};

    private static double[][] made() {
        int methane = GAS_SPECIES.indexOf("Methane"), butane = GAS_SPECIES.indexOf("N-butane");
        var made = new double[W.length][GAS_SPECIES.size()];
        for (int t = 0; t < W.length; t++) { made[t][methane] = MADE_METHANE[t]; made[t][butane] = MADE_BUTANE[t]; }
        return made;
    }
    private static CrackingPlug.Gas gas(double[] amounts, double[][] made) {
        assertEquals(GAS_SPECIES, LIGHT.species(), "the captured gas species are the plan's");
        return new CrackingPlug.Gas(LIGHT, LIGHT.nu(), LIGHT.heats(), amounts, INERT, PASCAL, made, LIGHT.reversible(), LIGHT.atoms());
    }
    /** The captured cuts with the gas amounts {@code amounts}. */
    private static CrackingPlug.Feed captured(double[] amounts) {
        var table = PLAN.table();
        var reactants = new int[REACTANTS.size()];
        for (int i = 0; i < reactants.length; i++) { reactants[i] = table.reactantOf(REACTANTS.get(i)); assertTrue(reactants[i] >= 0, REACTANTS.get(i)); }
        return new CrackingPlug.Feed(table, reactants, W, gas(amounts, made()));
    }
    /** The captured gas alone: no cut. */
    private static CrackingPlug.Feed gasAlone() { return new CrackingPlug.Feed(PLAN.table(), new int[0], new double[0], gas(GAS_AMOUNTS, new double[0][])); }
    private static List<CrackingPlug.Segment> segments() {
        var out = new ArrayList<CrackingPlug.Segment>();
        for (double p : SEGMENT_POWER) out.add(new CrackingPlug.Segment(SEGMENT_SECONDS, p));
        return out;
    }
    private static double largest(double[] row) { double m = 0; for (double v : row) m = Math.max(m, Math.abs(v)); return m; }

    /** The plan's slopes against central differences of its rates, every amount at least 1e-3 mol/kg: 1e-6 of each row's largest. */
    @Test void thePlansSlopesAreItsRatesDifferences() {
        int species = GAS_SPECIES.size(), steps = LIGHT.steps();
        var amounts = GAS_AMOUNTS.clone();
        for (int k = 0; k < species; k++) amounts[k] += 1e-3 * (k + 1);
        for (double t : new double[]{458.5, 600, 900}) {
            double[] rates = new double[steps], plain = new double[steps], up = new double[steps], down = new double[steps];
            double[][] slopes = new double[steps][species];
            LIGHT.slopes(amounts, INERT, t, PASCAL, rates, slopes);
            LIGHT.rates(amounts, INERT, t, PASCAL, plain);
            assertArrayEquals(plain, rates, 0, "the slopes' rates are the plan's at " + t + " K");
            var difference = new double[steps][species];
            for (int i = 0; i < species; i++) {
                double e = 1e-5 * amounts[i];
                var shifted = amounts.clone();
                double plus = shifted[i] = amounts[i] + e;
                LIGHT.rates(shifted, INERT, t, PASCAL, up);
                double minus = shifted[i] = amounts[i] - e;
                LIGHT.rates(shifted, INERT, t, PASCAL, down);
                for (int j = 0; j < steps; j++) difference[j][i] = (up[j] - down[j]) / (plus - minus);
            }
            for (int j = 0; j < steps; j++) {
                double bound = 1e-6 * largest(slopes[j]);
                assertTrue(bound > 0, "step " + j + " has slopes at " + t + " K");
                for (int i = 0; i < species; i++)
                    assertEquals(difference[j][i], slopes[j][i], bound, "d r_" + j + " / d n_" + GAS_SPECIES.get(i) + " at " + t + " K");
            }
        }
    }

    /**
     * The plug field's slopes at a state with every gas amount at least 1e-3 of the scale: by the shares and the extents
     * against central differences of the field, 1e-5 of each row's largest slope; the temperature column is the field's
     * forward difference at the march's step (exact), within 1e-4 of the row's largest of the central difference (the
     * forward difference's own error, about half its step times the Arrhenius term's {@code d ln / d theta}, 2e-5 here).
     */
    @Test void thePlugsSlopesAreItsFieldsDifferences() {
        var base = GAS_AMOUNTS.clone();
        for (int k = 0; k < base.length; k++) base[k] += .01;
        var feed = captured(base);
        int n = feed.size(), g = feed.gasSteps(), m = n + g + 1, last = m - 1;
        assertEquals(LIGHT.steps(), g, "every gas step marches");
        double[] most = feed.held();
        double scale = 0;
        for (double v : most) scale += v;
        var room = new double[g];
        for (int j = 0; j < g; j++) room[j] = feed.room(j, most);
        long[] evaluations = new long[1];
        var field = CrackingPlug.field(feed, T_IN, CP, new CrackingPlug.Segment(10, 0), scale, room, evaluations);
        double xi = 1e-3;
        var z = new double[m];
        for (int i = 0; i < n; i++) z[i] = .2 + .05 * i;
        for (int j = 0; j < g; j++) z[n + j] = (xi + room[j]) / scale;
        z[last] = 1.5;
        var amounts = base.clone(); var made = made(); var nu = LIGHT.nu();
        for (int i = 0; i < n; i++) for (int k = 0; k < amounts.length; k++) amounts[k] += W[i] * z[i] * made[i][k];
        for (int j = 0; j < g; j++) for (int k = 0; k < amounts.length; k++) amounts[k] += nu[j][k] * xi;
        for (int k = 0; k < amounts.length; k++) assertTrue(amounts[k] >= 1e-3 * scale, GAS_SPECIES.get(k) + " at least 1e-3 of the scale: " + amounts[k]);

        double[] f = new double[m], jacobian = new double[m * m], up = new double[m], down = new double[m];
        field.apply(z, f);
        long before = evaluations[0];
        field.slopes(z, f, jacobian);
        assertEquals(before + 1, evaluations[0], "the slopes evaluate the field once more, for the temperature column");
        var difference = new double[m * m];
        for (int k = 0; k < m; k++) {
            double e = k == last ? 1e-5 * z[last] : 1e-6;
            var shifted = z.clone();
            double plus = shifted[k] = z[k] + e;
            field.apply(shifted, up);
            double minus = shifted[k] = z[k] - e;
            field.apply(shifted, down);
            for (int i = 0; i < m; i++) difference[i * m + k] = (up[i] - down[i]) / (plus - minus);
        }
        double e = Math.max(1e-11, Math.abs(z[last]) * 1e-6);
        var shifted = z.clone(); shifted[last] += e;
        field.apply(shifted, up);
        for (int i = 0; i < m; i++) {
            double row = 0;
            for (int k = 0; k < m; k++) row = Math.max(row, Math.abs(jacobian[i * m + k]));
            assertTrue(row > 0, "row " + i + " has slopes");
            for (int k = 0; k < last; k++) assertEquals(difference[i * m + k], jacobian[i * m + k], 1e-5 * row, "d f_" + i + " / d z_" + k);
            assertEquals((up[i] - f[i]) / e, jacobian[i * m + last], 1e-12 * row, "d f_" + i + " / d theta: the march's forward difference");
            assertEquals(difference[i * m + last], jacobian[i * m + last], 1e-4 * row, "d f_" + i + " / d theta near the central difference");
        }
    }

    /** The captured pass completes. */
    @Test void theCapturedPassCompletes() {
        var r = CrackingPlug.run(captured(GAS_AMOUNTS), T_IN, CP, segments());
        double theta = r.outlet() / T_IN;
        System.out.printf(Locale.ROOT, "SLOPES_PASS captured steps=%d evaluations=%d outlet=%.9f complete=%b%n", r.steps(), r.evaluations(), theta, r.complete());
        assertTrue(r.complete(), "the captured pass completes");
        assertEquals(0.659569, theta, 1e-5, "the captured pass's T_out / T_in");
        assertEquals(4255, r.steps(), "the captured pass's steps (pin)");
        assertTrue(r.evaluations() < 200_000, "the captured pass's field evaluations: " + r.evaluations());
    }

    /** The captured gas alone (no cut) completes. */
    @Test void theCapturedGasAloneCompletes() {
        var r = CrackingPlug.run(gasAlone(), T_IN, CP, segments());
        double theta = r.outlet() / T_IN;
        System.out.printf(Locale.ROOT, "SLOPES_PASS gas-alone steps=%d evaluations=%d outlet=%.9f complete=%b%n", r.steps(), r.evaluations(), theta, r.complete());
        assertTrue(r.complete(), "the captured gas alone completes");
        assertEquals(0.948271, theta, 1e-5, "the captured gas's T_out / T_in");
        assertEquals(1807, r.steps(), "the captured gas's steps (pin)");
    }

    /** The captured feed held from 673.15 K to 733.15 K over 1e4 s completes. */
    @Test void aHeldCoilOnTheCapturedFeedCompletes() {
        var held = CrackingPlug.hold(captured(GAS_AMOUNTS), 673.15, CP, 1e4, CP * (733.15 - 673.15), Double.POSITIVE_INFINITY);
        System.out.printf(Locale.ROOT, "SLOPES_HOLD rounds=%d steps=%d evaluations=%d complete=%b%n", held.rounds(), held.steps(), held.evaluations(), held.pass().complete());
        assertTrue(held.pass().complete(), "the held coil completes");
        assertTrue(held.evaluations() < 400_000, "the held coil's field evaluations: " + held.evaluations());
    }
}
