package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.combustion.Mechanism;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.LightCrackingPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The light compounds' thermal cracking (batch 2026-11-16-solute-reaction-system, T4; THERMAL_CRACKING_PLAN.md section 5.4):
 * Sundaram and Froment's primary steps of ethane, propane, n-butane and isobutane in the hot coil's plug. The constants
 * against the paper's fits; pure isothermal plugs at 2 atm with 0.4 kg of steam per kg: conversion against residence time,
 * the long-time limit of each reversible step on the mod's own equilibrium, products mole for mole, each atom, the heat as
 * the moles converted times the Hess heat; the parallel steps' split; a 50/50 ethane-propane mix; and what a visbreaker's
 * coil does with the n-butane its cuts make.
 */
class LightCrackingTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String PACKAGE = "icheme:refinery";
    /** cal/(mol K), the paper's. */
    private static final double R_CAL = 1.98720;
    private static final double ATM2 = 2 * 101325, STEAM = 0.4, WATER_MOLAR_MASS = 0.018015268;
    /** A heat capacity so large the march is isothermal: the plug's temperature moves by its heat over this. */
    private static final double ISOTHERMAL = 1e30;
    /** The Hess heats, kJ/mol, the pins (T4): Sigma nu_i Hf_i on the records' formation enthalpies. */
    private static final Map<String, Double> HESS = Map.of(
            "ethane_dehydrogenation", 136.33, "propane_to_ethylene", 82.67, "propane_dehydrogenation", 124.91,
            "n_butane_to_propylene", 71.50, "n_butane_to_ethylene", 94.48, "n_butane_to_ethylene_hydrogen", 230.81,
            "n_butane_dehydrogenation", 125.29, "isobutane_dehydrogenation", 117.89, "isobutane_to_propylene", 80.70);

    private static final Mechanism MECHANISM = Mechanism.of(CATALOG, Reaction.Kinetic.Mechanism.CRACKING);
    private static final LightCrackingPlan LIGHT = LightCrackingPlan.of(MECHANISM, MECHANISM.species(), CATALOG.tags(), CATALOG.reactions());

    /** The equilibrium constant of step {@code j} in concentrations, mol/m³ to the power of its change of moles (the mod's own: {@link Mechanism#lnK}). */
    private static double concentrationConstant(int j, double kelvin) {
        double change = 0;
        for (double v : MECHANISM.steps().get(j).coefficients()) change += v;
        double kp = DeterministicMath.exp(MECHANISM.lnK(j, kelvin));
        return kp * DeterministicMath.pow(Mechanism.STANDARD_PASCAL / (IdealGasThermo.R * kelvin), change);
    }

    private static int step(String id) {
        for (int j = 0; j < MECHANISM.steps().size(); j++) if (MECHANISM.steps().get(j).id().equals(id)) return j;
        throw new AssertionError(id);
    }
    private static int species(String id) { int i = MECHANISM.index(id); assertTrue(i >= 0, id); return i; }
    private static double molarMass(int i) {
        double m = 0;
        for (var e : MECHANISM.formula(i).entrySet()) m += e.getValue() * switch (e.getKey()) { case "C" -> 0.012011; case "H" -> 0.001008; default -> throw new AssertionError(e.getKey()); };
        return m;
    }
    private static double kelvin(double celsius) { return celsius + 273.15; }
    private static void relative(double expected, double actual, double bound, String what) { assertEquals(expected, actual, bound * Math.abs(expected), what); }

    /** A pure plug's gas: kg-fractions {@code kg} of the species per kg of hydrocarbon, with {@code STEAM} kg of steam per kg, on the steps {@code steps}. */
    private static CrackingPlug.Gas gas(Map<String, Double> kg, List<Integer> steps) {
        int m = MECHANISM.species().size();
        var amounts = new double[m];
        double stream = 1 + STEAM;
        for (var e : kg.entrySet()) { int i = species(e.getKey()); amounts[i] = e.getValue() / stream / molarMass(i); }
        var nu = new double[steps.size()][]; var heat = new double[steps.size()];
        for (int s = 0; s < steps.size(); s++) { nu[s] = LIGHT.nu(steps.get(s)); heat[s] = LIGHT.heat(steps.get(s)); }
        int all = LIGHT.steps();
        CrackingPlug.Rates rates = new CrackingPlug.Rates() {
            @Override public void apply(double[] n, double inert, double t, double p, double[] out) {
                var full = new double[all];
                LIGHT.rates(n, inert, t, p, full);
                for (int s = 0; s < steps.size(); s++) out[s] = full[steps.get(s)];
            }
            @Override public void slopes(double[] n, double inert, double t, double p, double[] out, double[][] slopes) {
                var full = new double[all]; var rows = new double[all][m];
                LIGHT.slopes(n, inert, t, p, full, rows);
                for (int s = 0; s < steps.size(); s++) { out[s] = full[steps.get(s)]; System.arraycopy(rows[steps.get(s)], 0, slopes[s], 0, m); }
            }
        };
        return new CrackingPlug.Gas(rates, nu, heat, amounts, STEAM / stream / WATER_MOLAR_MASS, ATM2, new double[0][], reversible(steps), LIGHT.atoms());
    }
    private static boolean[] reversible(List<Integer> steps) { var all = LIGHT.reversible(); var out = new boolean[steps.size()]; for (int s = 0; s < out.length; s++) out[s] = all[steps.get(s)]; return out; }
    private static List<Integer> stepsOf(String reactant) {
        var out = new ArrayList<Integer>();
        for (int j = 0; j < LIGHT.steps(); j++) if (MECHANISM.species().get(LIGHT.reactant(j)).equals(reactant)) out.add(j);
        return out;
    }
    private static CrackingPlug.Result isothermal(CrackingPlug.Gas gas, double celsius, double seconds) {
        var feed = new CrackingPlug.Feed(CATALOG.crackingTable(PACKAGE).orElseThrow(), new int[0], new double[0], gas);
        var r = CrackingPlug.run(feed, kelvin(celsius), ISOTHERMAL, List.of(new CrackingPlug.Segment(seconds, 0)));
        assertTrue(r.complete(), "the march completes");
        return r;
    }
    /** The species' change, mol/kg: Sigma_s nu_s xi_s on the gas's steps. */
    private static double[] change(CrackingPlug.Gas gas, double[] xi) {
        var out = new double[gas.amounts().length];
        var nu = gas.nu();
        for (int s = 0; s < xi.length; s++) for (int i = 0; i < out.length; i++) out[i] += nu[s][i] * xi[s];
        return out;
    }
    /** Each atom's change is 0 (to 1e-12 of the moles moved), and the heat is the steps' Hess heats on the moles converted (1e-9). */
    private static void conserves(CrackingPlug.Gas gas, CrackingPlug.Result r, String what) {
        var xi = r.extents(); var d = change(gas, xi);
        double scale = 0; for (double v : d) scale += Math.abs(v);
        for (String atom : List.of("C", "H")) {
            double sum = 0;
            for (int i = 0; i < d.length; i++) sum += d[i] * MECHANISM.formula(i).getOrDefault(atom, 0.0);
            assertEquals(0, sum, 1e-12 * scale + 1e-300, what + ": " + atom + " exact");
        }
        double hess = 0;
        for (int s = 0; s < xi.length; s++) hess += xi[s] * gas.heat()[s];
        relative(-hess, r.heat(), 1e-9, what + ": heat = moles converted x Hess heat");
    }

    @Test void theHessHeatsAreThePins() {
        for (int j = 0; j < LIGHT.steps(); j++) {
            String id = MECHANISM.steps().get(j).id();
            System.out.printf(Locale.ROOT, "T4_HESS %s: %.4f kJ/mol%n", id, LIGHT.heat(j) / 1000);
            assertEquals(HESS.get(id), LIGHT.heat(j) / 1000, .005, id);
        }
        assertEquals(9, LIGHT.steps());
    }

    @Test void theConstantsAreThePapers() {
        // The record's k against A exp(-E/RT) with the paper's A, E and R, and against the paper's fitted values (2 %).
        Object[][] rows = {
                {"ethane_dehydrogenation", 4.652e13, 65.20}, {"propane_to_ethylene", 4.692e10, 50.60}, {"propane_dehydrogenation", 5.888e10, 51.29},
                {"n_butane_to_propylene", 5.822e12, 59.64}, {"n_butane_to_ethylene", 4.099e12, 61.31}, {"n_butane_to_ethylene_hydrogen", 4.459e14, 70.68},
                {"n_butane_dehydrogenation", 1.637e12, 62.36}, {"isobutane_dehydrogenation", 3.046e11, 54.40}, {"isobutane_to_propylene", 4.245e11, 54.43}};
        for (var row : rows) {
            int j = step((String) row[0]);
            for (double c : new double[]{775, 800, 825}) {
                double t = kelvin(c), expected = (double) row[1] * Math.exp(-(double) row[2] * 1000 / (R_CAL * t)), k = LIGHT.forward(j, t);
                System.out.printf(Locale.ROOT, "T4_K %s at %.0f C: %.5f 1/s%n", row[0], c, k);
                relative(expected, k, 1e-8, row[0] + " at " + c + " C");
            }
        }
        Object[][] fits = {{"ethane_dehydrogenation", 800., 2.4160}, {"ethane_dehydrogenation", 825., 4.9375}, {"propane_to_ethylene", 800., 2.3409},
                {"propane_dehydrogenation", 800., 2.1265}, {"isobutane_dehydrogenation", 775., 1.3988}, {"isobutane_to_propylene", 775., 1.9199}};
        for (var fit : fits) relative((double) fit[2], LIGHT.forward(step((String) fit[0]), kelvin((double) fit[1])), .02, fit[0] + " at " + fit[1] + " C against the paper's fit");
        System.out.printf(Locale.ROOT, "T4_K ethane at 650 C: %.5f 1/s%n", LIGHT.forward(step("ethane_dehydrogenation"), kelvin(650)));
    }

    @Test void eachFeedConvertsAlongThePlug() {
        for (String feed : List.of("Ethane", "Propane", "N-butane", "Isobutane")) {
            var gas = gas(Map.of(feed, 1.0), stepsOf(feed));
            int r = species(feed);
            for (double c : new double[]{800, 825}) {
                double last = 0;
                var line = new StringBuilder();
                for (double tau : new double[]{.1, .3, .6, 1}) {
                    var result = isothermal(gas, c, tau);
                    double x = -change(gas, result.extents())[r] / gas.amounts()[r];
                    assertTrue(x > last && x < 1, feed + " converts further at " + tau + " s");
                    last = x;
                    conserves(gas, result, feed + " at " + c + " C, " + tau + " s");
                    line.append(String.format(Locale.ROOT, " %.1f s %.4f %%", tau, 100 * x));
                }
                System.out.printf(Locale.ROOT, "T4_PLUG %s at %.0f C, 2 atm, 0.4 kg steam/kg:%s%n", feed, c, line);
            }
        }
    }

    @Test void ethaneMakesEthyleneAndHydrogenMoleForMole() {
        var gas = gas(Map.of("Ethane", 1.0), stepsOf("Ethane"));
        var d = change(gas, isothermal(gas, 825, .6).extents());
        double made = d[species("Ethylene")];
        assertTrue(made > 0);
        relative(made, d[species("Hydrogen")], 1e-12, "hydrogen as ethylene");
        relative(made, -d[species("Ethane")], 1e-12, "ethane converted as ethylene made");
    }

    /** Each reversible step alone, at long time: the limit is the mod's own equilibrium (K_c from the records), to 1e-6 in conversion. */
    @Test void theLongTimeLimitIsTheModsEquilibrium() {
        for (String id : List.of("ethane_dehydrogenation", "propane_dehydrogenation", "n_butane_dehydrogenation", "isobutane_dehydrogenation")) {
            int j = step(id), r = LIGHT.reactant(j);
            var gas = gas(Map.of(MECHANISM.species().get(r), 1.0), List.of(j));
            for (double c : new double[]{800, 825}) {
                double t = kelvin(c), kc = concentrationConstant(j, t), n0 = gas.amounts()[r], inert = gas.inert();
                // K_c = n0 x^2 / ((1 - x) V), V = (n0 (1 + x) + inert) R T / P: bisection.
                double lo = 0, hi = 1;
                for (int it = 0; it < 200; it++) {
                    double x = (lo + hi) / 2, v = (n0 * (1 + x) + inert) * IdealGasThermo.R * t / ATM2;
                    if (n0 * x * x / ((1 - x) * v) < kc) lo = x; else hi = x;
                }
                double expected = (lo + hi) / 2;
                var result = isothermal(gas, c, 1e4);
                double x = -change(gas, result.extents())[r] / n0;
                System.out.printf(Locale.ROOT, "T4_EQ %s at %.0f C: K_c %.6e mol/m3, conversion %.8f (equilibrium %.8f)%n", id, c, kc, x, expected);
                assertEquals(expected, x, 1e-6, id + " at " + c + " C");
                conserves(gas, result, id + " at equilibrium");
            }
        }
    }

    /** At low conversion the parallel steps split as their constants. */
    @Test void parallelStepsSplitAsTheirConstants() {
        for (String feed : List.of("Propane", "N-butane", "Isobutane")) {
            var steps = stepsOf(feed);
            var gas = gas(Map.of(feed, 1.0), steps);
            var xi = isothermal(gas, 800, 1e-4).extents();
            double sum = 0, ksum = 0;
            for (int s = 0; s < steps.size(); s++) { sum += xi[s]; ksum += LIGHT.forward(steps.get(s), kelvin(800)); }
            var line = new StringBuilder();
            for (int s = 0; s < steps.size(); s++) {
                double share = xi[s] / sum, k = LIGHT.forward(steps.get(s), kelvin(800)) / ksum;
                line.append(String.format(Locale.ROOT, " %s %.4f %% (k %.4f %%)", MECHANISM.steps().get(steps.get(s)).id(), 100 * share, 100 * k));
                assertEquals(k, share, 1e-3, feed + ": " + MECHANISM.steps().get(steps.get(s)).id());
            }
            System.out.printf(Locale.ROOT, "T4_SPLIT %s at 800 C:%s%n", feed, line);
        }
        var propane = stepsOf("Propane");
        var xi = isothermal(gas(Map.of("Propane", 1.0), propane), 800, 1e-4).extents();
        double toEthylene = xi[propane.indexOf(step("propane_to_ethylene"))] / (xi[0] + xi[1]);
        assertTrue(toEthylene > .51 && toEthylene < .53, "propane splits near 52 to 48: " + toEthylene);
    }

    @Test void aHalfAndHalfMixOfEthaneAndPropaneConvertsBoth() {
        var steps = new ArrayList<Integer>(stepsOf("Ethane")); steps.addAll(stepsOf("Propane"));
        var gas = gas(Map.of("Ethane", .5, "Propane", .5), steps);
        for (double tau : new double[]{.3, 1}) {
            var result = isothermal(gas, 825, tau);
            var d = change(gas, result.extents());
            double ethane = -d[species("Ethane")] / gas.amounts()[species("Ethane")], propane = -d[species("Propane")] / gas.amounts()[species("Propane")];
            System.out.printf(Locale.ROOT, "T4_MIX 50/50 at 825 C, %.1f s: ethane %.4f %%, propane %.4f %%, ethylene made %.6f mol/kg%n", tau, 100 * ethane, 100 * propane, d[species("Ethylene")]);
            assertTrue(ethane > 0 && propane > 0, "both convert");
            conserves(gas, result, "the mix at " + tau + " s");
        }
    }

    /**
     * The visbreaker's coil (673.15 K in, held at 733.15 K, 120 s; the residue's reacting oil, cp 2.9 kJ/kg K): the n-butane,
     * propane and ethane its cuts make crack in the same march. Printed; the cuts' result moves only by the gas steps' heat.
     */
    @Test void theVisbreakersCutsNButaneCracksInTheSameMarch() {
        var t = CATALOG.crackingTable(PACKAGE).orElseThrow(); var tableSpecies = t.species(); var assay = CATALOG.requirePackage(PACKAGE).assays().get("icheme:medium_crude");
        double[][] content = CATALOG.contentProfile(PACKAGE); int resins = CATALOG.tagIndex("resins"), asphaltenes = CATALOG.tagIndex("asphaltenes");
        var ids = List.of("crude_pc10", "crude_pc11", "crude_pc12");
        double total = 0; for (String id : ids) total += assay.amounts().get(assay.components().indexOf(id));
        var reactants = new int[ids.size()]; var w = new double[ids.size()];
        int m = MECHANISM.species().size();
        var made = new double[ids.size()][m];
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i); int s = -1;
            for (int k = 0; k < tableSpecies.size(); k++) if (tableSpecies.get(k).id().equals(id)) s = k;
            reactants[i] = t.reactantOf(id);
            w[i] = assay.amounts().get(assay.components().indexOf(id)) * (1 - content[resins][s] - content[asphaltenes][s]) / total;
            var row = t.yield(reactants[i]);
            for (int k = 0; k < row.length; k++) { int l = MECHANISM.index(tableSpecies.get(k).id()); if (l >= 0 && row[k] > 0) made[i][l] = row[k] / tableSpecies.get(k).molarMass(); }
        }
        int all = LIGHT.steps();
        var nu = LIGHT.nu(); var heat = LIGHT.heats();
        var gas = new CrackingPlug.Gas(LIGHT, nu, heat, new double[m], 0, 10 * 101325, made, LIGHT.reversible(), LIGHT.atoms());
        var withGas = new CrackingPlug.Feed(t, reactants, w, gas);
        var without = new CrackingPlug.Feed(t, reactants, w);
        double cp = 2900;
        var held = CrackingPlug.hold(withGas, 673.15, cp, 120, cp * 60, Double.POSITIVE_INFINITY);
        var plain = CrackingPlug.hold(without, 673.15, cp, 120, cp * 60, Double.POSITIVE_INFINITY);
        var r = held.pass(); var xi = r.extents();
        assertTrue(r.complete()); assertEquals(all, xi.length);
        double butane = 0; int nb = species("N-butane");
        for (int i = 0; i < ids.size(); i++) butane += w[i] * r.x()[i] * made[i][nb];
        double cracked = 0;
        for (int j = 0; j < all; j++) cracked -= nu[j][nb] * xi[j];
        System.out.printf(Locale.ROOT, "T4_VISBREAKER 733.15 K, 120 s: the cuts make %.6e mol/kg of n-butane; the gas steps crack %.6e mol/kg of it (%.6e of what they make); gas heat %.6e J/kg; wall %.6f kJ/kg (%.6f without the steps); %d rounds, %d steps (%d, %d without)%n",
                butane, cracked, butane > 0 ? cracked / butane : 0, -r.heat() - withGas.taken(r.x()), held.wall() / 1000, plain.wall() / 1000, held.rounds(), held.steps(), plain.rounds(), plain.steps());
        assertTrue(butane > 0, "the cuts make n-butane");
        assertTrue(cracked > 0 && cracked < butane, "the steps crack some of it");
    }
}
