package com.wormzjl.icheme.science.thermo.qualification;

import static com.wormzjl.icheme.science.thermo.qualification.G3Support.f;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumRequest;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium;
import com.wormzjl.icheme.science.thermo.phase.PackageBinding;
import com.wormzjl.icheme.science.thermo.phase.PhaseAmounts;
import com.wormzjl.icheme.science.thermo.phase.PhaseCompetition;
import com.wormzjl.icheme.science.thermo.phase.PhaseKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * G3 fixture family F12 (batch 2026-12-12-pressure-limit-20-mpa, package P0 of the catalyst work plan): the hydroprocessing
 * region of the bundled network model ({@link G3Support#bundledNetwork}), the qualification the largest operating pressure's
 * rise from ambient + 10 MPa to ambient + 20 MPa rests on. The twelve crude cuts' and hydrogen sulfide's records name this
 * test and state the limit as their pressure top ({@code fluid_domain}, package P0b; 2 MPa before it). Outside a record's range
 * the properties extrapolate on PR78, never a hold (rules/physics.md, thermo validity).
 *
 * <p>Feeds: the medium and the heavy crude's naphtha ({@code crude_pc01} to {@code 04}, package P0b), diesel ({@code crude_pc05}
 * to {@code 07}), vacuum gas oil ({@code 08} to {@code 10}) and residue ({@code 10} to {@code 12}), so that all twelve cuts are
 * carried, each cut in its preset's proportions, one mole of oil, with hydrogen at
 * 300, 800 and 1500 Nm³ per m³ of oil and hydrogen sulfide at 1 mol% of the gas. Conventions: a normal cubic metre at 0 °C
 * and 1 atm (44.615 mol); the oil's volume from each cut's standard liquid density (15.6 °C); every hydrogen pair is zero (the
 * owner's rule), as the package derives it.</p>
 *
 * <ul>
 *   <li>A TP flash at 573.15, 623.15, 673.15 and 703.15 K and 2, 5, 10, 15 and 20 MPa and at the largest operating pressure
 *   itself ({@code EquipmentShape.MAX_OPERATING_PRESSURE}, 20.101325 MPa, package P0b), and a PH flash back at each state's
 *   enthalpy: every flash converges, and the PH flash returns the TP temperature within {@link #PH_TOLERANCE}.</li>
 *   <li>Continuity across 2 MPa, where the cuts' data ended before package P0b: TP at 1.8 to 2.2 MPa in steps of 0.1 MPa. Per step the phase
 *   amounts (each phase's share of the feed, percentage points), the oil phase's mass density (a feed all vaporised: its
 *   density over its pressure, {@link State#judgedDensity}) and its molar enthalpy (percent of the value) move by no more
 *   than {@link #STEP_BOUND} %, and no phase appears or goes.</li>
 *   <li>A comparison, printed and not asserted: the hydrogen the engine dissolves in the oil phase, Nl per kg of oil per MPa
 *   of hydrogen partial pressure, beside Korsten and Hoffmann's correlation (AIChE J. 42 (1996) 1350):
 *   {@code -0.559729 - 0.42947e-3 T + 3.07539e-3 T / rho20 + 1.94593e-6 T^2 + 0.835783 / rho20^2}, T in °C, rho20 the oil's
 *   density at 20 °C in g/cm³ (the standard density less 0.065 % per kelvin). No rate law reads the engine's value.</li>
 * </ul>
 *
 * <p>The worst values hold their declared bounds ({@link #DECLARED}, from the first run, rounded up to the next whole unit of
 * the key's unit).</p>
 */
class G3F12HydroprocessingRegionTest {
    static final String PACKAGE = FluidMaterialCatalog.NETWORK_PACKAGE;
    static final double[] T = {573.15, 623.15, 673.15, 703.15};
    static final double[] P = {2e6, 5e6, 10e6, 15e6, 20e6, com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE};
    static final double[] EDGE = {1.8e6, 1.9e6, 2.0e6, 2.1e6, 2.2e6};
    static final double[] HYDROGEN = {300, 800, 1500};
    /** Moles in a normal cubic metre, 0 °C and 1 atm. */
    static final double NORMAL_MOLES = 101325 / (8.314462618 * 273.15);
    static final double PH_TOLERANCE = 0.01, STEP_BOUND = 1.0;
    static final String[] CRUDES = {"icheme:medium_crude", "icheme:heavy_crude"};

    record Cut(String label, int first, int last) {}

    static final List<Cut> CUTS = List.of(new Cut("naphtha", 1, 4), new Cut("diesel", 5, 7), new Cut("vacuum gas oil", 8, 10), new Cut("residue", 10, 12));

    static final Map<String, Double> DECLARED = declared();

    private static Map<String, Double> declared() {
        Map<String, Double> m = new HashMap<>();
        // Run of 2026-12-12 (P0.1), |worst| rounded up to the next whole unit of the key's unit. The steps are worst at
        // 1.8-1.9 MPa and shrink with the pressure: none at the cuts' 2 MPa edge.
        m.put("PH back temperature mK", 1.0);
        m.put("edge phase share step, hundredths of a percentage point", 65.0);
        m.put("edge oil density step, hundredths of a percent", 21.0);
        m.put("edge oil enthalpy step, hundredths of a percent", 88.0);
        return m;
    }

    private final List<String> undeclared = new ArrayList<>();
    private final List<String> beyond = new ArrayList<>();

    /** Holds a summary's worst value against its declared bound (see {@link #DECLARED}). */
    private void hold(String key, double worst) {
        assertTrue(Double.isFinite(worst), key + " worst is not finite");
        Double bound = DECLARED.get(key);
        String line;
        if (bound == null) {
            undeclared.add(f("m.put(\"%s\", %s);", key, G3Support.number(Math.ceil(Math.abs(worst)))));
            line = "UNDECLARED";
        } else {
            line = f("declared %s: %s", G3Support.number(bound), Math.abs(worst) <= bound ? "held" : "BEYOND");
            if (Math.abs(worst) > bound) beyond.add(key + " " + f("%.4f", worst) + " beyond " + bound);
        }
        System.out.println(f("G3 F12 bound | %s | worst %.4f | %s", key, worst, line));
    }

    static FluidTpEquilibrium networkEngine(FluidThermodynamics model) {
        var evaluator = model.hydrocarbon.evaluator();
        return new FluidTpEquilibrium(PackageBinding.derivedContract(model.catalog(), PACKAGE, evaluator), evaluator,
                FluidTpEquilibrium.Settings.DEFAULT);
    }

    /** Korsten and Hoffmann's hydrogen solubility, Nl per kg of oil per MPa; {@code t} in °C, {@code rho20} in g/cm³. */
    static double korstenHoffmann(double t, double rho20) {
        return -0.559729 - 0.42947e-3 * t + 3.07539e-3 * t / rho20 + 1.94593e-6 * t * t + 0.835783 / (rho20 * rho20);
    }

    /**
     * One converged TP state, read: the oil phase (the most cut-rich fluid phase) and the rest as gas. The oil phase is a
     * liquid where a gas stands beside it or the engine names it one; a single phase of another kind is a gas, all of the
     * feed vaporised.
     */
    record State(int phases, boolean liquid, double pressure, double gasShare, double oilShare, double oilDensity, double oilEnthalpy,
                 double xHydrogen, double solubility, String coverage) {
        /**
         * The density the continuity judges: a liquid's own, kg/m³; a gas's over its pressure, kg/(m³ MPa), the measure of
         * its compressibility (a gas's density rises with its pressure, 1/19 at the step from 1.9 to 2.0 MPa).
         */
        double judgedDensity() { return liquid ? oilDensity : oilDensity / (pressure / 1e6); }

        String describe() {
            return f("%d phase(s), %s, gas %.4f, oil %.4f of the feed, oil %.3f kg/m3, h %.1f J/mol, x_H2 %.4f", phases,
                    liquid ? "liquid" : "gas only", gasShare, oilShare, oilDensity, oilEnthalpy, xHydrogen);
        }
    }

    static State read(EquilibriumResult result, CubicPhaseEvaluator evaluator, List<Integer> cuts, int hydrogen, double feedTotal,
                      double pressure) {
        List<PhaseAmounts> fluid = result.phases().stream().filter(a -> a.kind() != PhaseKind.SOLID).toList();
        PhaseAmounts oil = null;
        double most = -1;
        for (var phase : fluid) {
            double share = 0;
            for (int c : cuts) share += phase.state().moleFraction(c);
            if (share > most) { most = share; oil = phase; }
        }
        double gasAmount = 0, gasHydrogen = 0;
        for (var phase : fluid) {
            if (phase == oil) continue;
            gasAmount += phase.total();
            gasHydrogen += phase.amount(hydrogen);
        }
        var state = oil.state();
        double solubility = Double.NaN;
        if (fluid.size() >= 2 && gasAmount > 0) {
            double oilMass = 0;
            for (int c : cuts) oilMass += oil.amount(c) * evaluator.component(c).molarMassKilogramPerMol();
            double partial = gasHydrogen / gasAmount * pressure / 1e6;
            solubility = oil.amount(hydrogen) / NORMAL_MOLES * 1e3 / oilMass / partial;
        }
        boolean liquid = fluid.size() >= 2 || oil.kind() == PhaseKind.LIQUID;
        return new State(fluid.size(), liquid, pressure, gasAmount / feedTotal, oil.total() / feedTotal, evaluator.massDensity(state),
                state.molarEnthalpy(), state.moleFraction(hydrogen), solubility, result.coverage().grade().name());
    }

    @Test
    void hydroprocessingRegionOfTheCuts() {
        var catalog = MaterialCatalog.bundled();
        var model = G3Support.bundledNetwork();
        var evaluator = model.hydrocarbon.evaluator();
        var basis = evaluator.components();
        var engine = networkEngine(model);
        assertEquals(basis, engine.evaluator().components(), "engine basis");
        var envelope = model.domain().envelope();
        System.out.println(f("G3 F12 package envelope %s: %.2f .. %.2f K, %.0f .. %.0f Pa (%s)", PACKAGE, envelope.minimumTemperature(),
                envelope.maximumTemperature(), envelope.minimumPressure(), envelope.maximumPressure(), envelope.evidence()));
        int hydrogen = basis.indexOf("Hydrogen"), sulfide = basis.indexOf("HydrogenSulfide");
        assertTrue(hydrogen >= 0 && sulfide >= 0, "hydrogen and hydrogen sulfide in the basis");
        var presets = FluidPresetCatalog.resolve(catalog);
        List<String> failures = new ArrayList<>();
        double worstPh = 0, worstShare = 0, worstDensity = 0, worstEnthalpy = 0;
        String worstPhAt = "-", worstShareAt = "-", worstDensityAt = "-", worstEnthalpyAt = "-";
        int requests = 0;
        var coverage = new TreeMap<String, Integer>();
        var states = new G3Support.Table("G3 F12 TP", "Crude", "Cut", "H2 Nm3/m3", "T K", "P MPa", "Phases", "Gas share",
                "Oil kg/m3", "x_H2 oil", "Coverage", "PH back mK");
        var solubility = new G3Support.Table("G3 F12 H2", "Crude", "Cut", "rho20 g/cm3", "H2 Nm3/m3", "T K", "P MPa",
                "Engine Nl/(kg MPa)", "Korsten-Hoffmann", "Ratio");
        var edges = new G3Support.Table("G3 F12 edge", "Crude", "Cut", "H2 Nm3/m3", "T K", "Worst share step pp",
                "Worst oil density step %", "Worst oil enthalpy step %");
        double ratioLow = Double.POSITIVE_INFINITY, ratioHigh = 0, ratioSum = 0;
        int ratioCount = 0;
        for (String crudeId : CRUDES) {
            var preset = presets.stream().filter(p -> p.id().equals(crudeId)).findFirst().orElseThrow();
            double[] crude = preset.moleFractions();
            assertEquals(basis.size(), crude.length, "preset axis");
            String crudeLabel = crudeId.substring(crudeId.indexOf(':') + 1);
            for (Cut cut : CUTS) {
                List<Integer> cuts = new ArrayList<>();
                double oilMoles = 0;
                for (int k = cut.first(); k <= cut.last(); k++) {
                    int i = basis.indexOf(f("crude_pc%02d", k));
                    assertTrue(i >= 0, "cut " + k + " in the basis");
                    cuts.add(i);
                    oilMoles += crude[i];
                }
                assertTrue(oilMoles > 0, crudeId + " carries " + cut.label());
                double[] oil = new double[basis.size()];
                double volume = 0, mass = 0;
                for (int i : cuts) {
                    oil[i] = crude[i] / oilMoles;
                    double m = oil[i] * evaluator.component(i).molarMassKilogramPerMol();
                    var record = JsonParser.parseString(catalog.resources().get(
                            "data/icheme/materials/properties/" + basis.get(i) + ".json")).getAsJsonObject();
                    double rho = record.get("standard_liquid_density_kg_per_m3").getAsDouble();
                    double tStandard = record.get("standard_temperature_kelvin").getAsDouble();
                    mass += m;
                    volume += m / (rho * (1 - 6.5e-4 * (293.15 - tStandard)));
                }
                double rho20 = mass / volume / 1e3;
                double volumeStandard = 0;
                for (int i : cuts) {
                    var record = JsonParser.parseString(catalog.resources().get(
                            "data/icheme/materials/properties/" + basis.get(i) + ".json")).getAsJsonObject();
                    volumeStandard += oil[i] * evaluator.component(i).molarMassKilogramPerMol()
                            / record.get("standard_liquid_density_kg_per_m3").getAsDouble();
                }
                for (double nm3 : HYDROGEN) {
                    double[] feed = oil.clone();
                    feed[hydrogen] = nm3 * volumeStandard * NORMAL_MOLES;
                    feed[sulfide] = feed[hydrogen] / 99;
                    double total = 0;
                    for (double a : feed) total += a;
                    String where = f("%s %s %s Nm3/m3", crudeLabel, cut.label(), G3Support.number(nm3));
                    for (double t : T) {
                        for (double p : P) {
                            String at = f("%s %.2f K %s MPa", where, t, G3Support.number(p / 1e6));
                            var result = engine.tp(EquilibriumRequest.tp(t, p, basis, feed, PhaseCompetition.FLUID_ONLY), engine.newWorkspace());
                            requests++;
                            if (!result.converged()) {
                                failures.add("TP " + at + ": " + result.failureKind() + " " + result.detail());
                                states.row(crudeLabel, cut.label(), G3Support.number(nm3), G3Support.number(t), G3Support.number(p / 1e6),
                                        result.failureKind(), "-", "-", "-", "-", "-");
                                continue;
                            }
                            var s = read(result, evaluator, cuts, hydrogen, total, p);
                            coverage.merge(f("%s MPa %s", G3Support.number(p / 1e6), s.coverage()), 1, Integer::sum);
                            var back = engine.ph(EquilibriumRequest.ph(p, result.enthalpy(), basis, feed, PhaseCompetition.FLUID_ONLY),
                                    engine.newWorkspace());
                            requests++;
                            String miss = "-";
                            if (!back.converged()) {
                                failures.add("PH " + at + ": " + back.failureKind() + " " + back.detail());
                            } else {
                                double dt = back.phases().get(0).temperature() - t;
                                miss = f("%.3f", dt * 1e3);
                                if (Math.abs(dt) > Math.abs(worstPh)) { worstPh = dt; worstPhAt = at; }
                                if (!(Math.abs(dt) <= PH_TOLERANCE)) failures.add(f("PH %s: back at %.5f K", at, t + dt));
                            }
                            states.row(crudeLabel, cut.label(), G3Support.number(nm3), G3Support.number(t), G3Support.number(p / 1e6),
                                    s.phases(), f("%.4f", s.gasShare()), f("%.2f", s.oilDensity()), f("%.4f", s.xHydrogen()),
                                    s.coverage(), miss);
                            if (Double.isFinite(s.solubility())) {
                                double kh = korstenHoffmann(t - 273.15, rho20), ratio = s.solubility() / kh;
                                ratioLow = Math.min(ratioLow, ratio);
                                ratioHigh = Math.max(ratioHigh, ratio);
                                ratioSum += ratio;
                                ratioCount++;
                                solubility.row(crudeLabel, cut.label(), f("%.4f", rho20), G3Support.number(nm3), G3Support.number(t),
                                        G3Support.number(p / 1e6), f("%.3f", s.solubility()), f("%.3f", kh), f("%.3f", ratio));
                            }
                        }
                        // Continuity across 2 MPa.
                        List<State> line = new ArrayList<>();
                        for (double p : EDGE) {
                            var result = engine.tp(EquilibriumRequest.tp(t, p, basis, feed, PhaseCompetition.FLUID_ONLY), engine.newWorkspace());
                            requests++;
                            if (!result.converged()) {
                                failures.add(f("edge TP %s %.2f K %.1f MPa: %s %s", where, t, p / 1e6, result.failureKind(), result.detail()));
                                line = null;
                                break;
                            }
                            line.add(read(result, evaluator, cuts, hydrogen, total, p));
                        }
                        if (line == null) continue;
                        double share = 0, density = 0, enthalpy = 0;
                        boolean jump = false;
                        for (int k = 1; k < line.size(); k++) {
                            var a = line.get(k - 1);
                            var b = line.get(k);
                            String step = f("%s %.2f K %.1f-%.1f MPa", where, t, EDGE[k - 1] / 1e6, EDGE[k] / 1e6);
                            double ds = 100 * Math.max(Math.abs(b.gasShare() - a.gasShare()), Math.abs(b.oilShare() - a.oilShare()));
                            double dr = 100 * Math.abs(b.judgedDensity() - a.judgedDensity()) / Math.abs(a.judgedDensity());
                            double dh = 100 * Math.abs(b.oilEnthalpy() - a.oilEnthalpy()) / Math.abs(a.oilEnthalpy());
                            share = Math.max(share, ds);
                            density = Math.max(density, dr);
                            enthalpy = Math.max(enthalpy, dh);
                            if (ds > worstShare) { worstShare = ds; worstShareAt = step; }
                            if (dr > worstDensity) { worstDensity = dr; worstDensityAt = step; }
                            if (dh > worstEnthalpy) { worstEnthalpy = dh; worstEnthalpyAt = step; }
                            if (a.phases() != b.phases() || a.liquid() != b.liquid() || !(ds <= STEP_BOUND && dr <= STEP_BOUND && dh <= STEP_BOUND)) {
                                failures.add(f("edge %s: share %.3f pp, density %.3f %%, enthalpy %.3f %%, phases %d to %d", step, ds, dr, dh,
                                        a.phases(), b.phases()));
                                jump = true;
                            }
                        }
                        if (jump) {
                            for (int k = 0; k < line.size(); k++) {
                                System.out.println(f("G3 F12 edge points %s %.2f K %.1f MPa: %s", where, t, EDGE[k] / 1e6, line.get(k).describe()));
                            }
                        }
                        edges.row(crudeLabel, cut.label(), G3Support.number(nm3), G3Support.number(t), f("%.4f", share),
                                f("%.4f", density), f("%.4f", enthalpy));
                    }
                }
            }
        }
        states.print("TP states and the PH flash back (" + requests + " requests)");
        edges.print("steps of 0.1 MPa from 1.8 to 2.2 MPa, the worst of the four per row");
        solubility.print("hydrogen dissolved in the oil phase: the engine beside Korsten and Hoffmann (1996), printed, not asserted");
        System.out.println(f("G3 F12 H2 ratio engine / Korsten-Hoffmann over %d two-phase states: %.3f .. %.3f, mean %.3f", ratioCount,
                ratioLow, ratioHigh, ratioSum / Math.max(1, ratioCount)));
        System.out.println("G3 F12 coverage by pressure: " + coverage);
        System.out.println("G3 F12 worst PH miss at " + worstPhAt + "; worst share step at " + worstShareAt
                + "; worst density step at " + worstDensityAt + "; worst enthalpy step at " + worstEnthalpyAt);
        hold("PH back temperature mK", worstPh * 1e3);
        hold("edge phase share step, hundredths of a percentage point", worstShare * 100);
        hold("edge oil density step, hundredths of a percent", worstDensity * 100);
        hold("edge oil enthalpy step, hundredths of a percent", worstEnthalpy * 100);
        failures.forEach(x -> System.out.println("G3 F12 FAILURE " + x));
        undeclared.forEach(u -> System.out.println("G3 F12 UNDECLARED " + u));
        assertEquals(List.of(), failures, "flashes that fail, PH misses over " + PH_TOLERANCE + " K, steps over " + STEP_BOUND + " %");
        assertEquals(List.of(), undeclared, "undeclared summaries");
        assertEquals(List.of(), beyond, "summaries beyond their bound");
    }
}
