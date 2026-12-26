import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.DerivedPairs;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TangentPlaneStability;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumRequest;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium;
import com.wormzjl.icheme.science.thermo.phase.PackageBinding;
import com.wormzjl.icheme.science.thermo.phase.PhaseAmounts;
import com.wormzjl.icheme.science.thermo.phase.PhaseCompetition;
import com.wormzjl.icheme.science.thermo.phase.PhaseKind;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The kernel measurement of batch 2026-12-25-amine-absorption: aqueous MEA, DEA and MDEA (t1), the bound-gas compounds in
 * them (t2) and the cost of the longer list in counters (t3). The records of tools/amine-absorption/records are laid over
 * the bundled catalog as package icheme:amine_probe (icheme:refinery with the amines and, with a candidate, its six bound
 * compounds); nothing under src/main changes. Every phase answer is the equilibrium engine's, every volume, enthalpy and
 * viscosity the network model's (FluidThermodynamics).
 *
 * Usage, from the repository root: java -cp ... AmineProbe t1 | t2 <candidate> [all] | t3 <candidate> | t4 (which pair term
 * splits MDEA from water and raises the heat capacity). -Dpairs=<file> lays a pair library of records/pairs/ over the method;
 * -Damines=<folder> reads the amines from another folder of records/.
 */
public final class AmineProbe {
    static final Path TOOL = Path.of("tools/amine-absorption");
    static final String PACKAGE = "icheme:amine_probe", WATER = "Water", CUT = "crude_pc06";
    static final double KELVIN = 273.15, BAR = 1.0e5, ATM = 101325.0;
    static final String[] SHORT = {"MEA", "DEA", "MDEA"};
    static final String[] AMINES = {"Monoethanolamine", "Diethanolamine", "Methyldiethanolamine"};
    static final double[] MAIN = {30, 30, 50}, SECOND = {15, Double.NaN, 35};
    /** Boiling points at 2 bar of the unloaded main solutions, t1 with records/amines and no library. */
    static final double[] STEP_1 = {123.73, 121.63, 120.15};
    static final double WATER_MASS = 0.018015268;

    /** The amines a run covers: all, or the one of -Damine=0, 1 or 2 (three runs side by side). */
    static final int[] WHICH = System.getProperty("amine") == null ? new int[] {0, 1, 2} : new int[] {Integer.getInteger("amine")};

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        switch (args.length == 0 ? "" : args[0]) {
            case "t1" -> t1();
            case "t2" -> t2(args[1], args.length > 2 && args[2].equals("all"));
            case "t3" -> t3(args[1]);
            case "t4" -> t4();
            case "scan" -> scan(args[1]);
            case "grid" -> grid(args[1]);
            case "edge" -> edge(args[1]);
            case "whole" -> { whole(); blends(); }
            case "heat" -> { heat(args[1]); fields(args[1]); }
            default -> throw new IllegalArgumentException("t1 | t2 <candidate> [all] | t3 <candidate> | t4 | scan <candidate> | grid <candidate> | edge <candidate> | heat <candidate>");
        }
    }

    // ------------------------------------------------------------------------------------------------ records and models

    static MaterialCatalog catalog(String candidate) throws Exception {
        String file = System.getProperty("pairs");
        return catalog(candidate, file == null ? null : Files.readString(TOOL.resolve("records/pairs/" + file)), Map.of());
    }

    /** With a pair library (JSON text, before the method's own libraries; null for none) and other group counts by compound. */
    static MaterialCatalog catalog(String candidate, String library, Map<String, String> counts) throws Exception {
        return catalog(candidate, library, counts, 1);
    }

    /** ... and the bound compounds' critical pressures times {@code size} (their co-volumes over it). */
    static MaterialCatalog catalog(String candidate, String library, Map<String, String> counts, double size) throws Exception {
        var resources = new LinkedHashMap<>(MaterialCatalog.bundled().resources());
        if ("bundled".equals(System.getProperty("amines"))) {
            // The shipped records as they are, under the probe's package name (no overlay, no other pair library).
            JsonObject shipped = JsonParser.parseString(resources.get(REFINERY)).getAsJsonObject();
            shipped.addProperty("id", PACKAGE);
            resources.put("data/icheme/materials/packages/amine_probe.json", shipped.toString());
            return MaterialCatalog.parse(resources);
        }
        withoutAmines(resources);
        var ids = new ArrayList<String>();
        overlay(resources, TOOL.resolve("records/" + System.getProperty("amines", "amines")), ids);
        if (candidate != null) overlay(resources, TOOL.resolve("records/bound-" + candidate), ids);
        for (var entry : counts.entrySet()) for (String path : List.copyOf(resources.keySet())) if (path.contains("/properties/")) {
            JsonObject record = JsonParser.parseString(resources.get(path)).getAsJsonObject();
            if (!record.get("component").getAsString().equals(entry.getKey())) continue;
            record.getAsJsonObject("group_counts").getAsJsonObject("modified-unifac-dortmund").add("counts", JsonParser.parseString(entry.getValue()));
            resources.put(path, record.toString());
        }
        if (size != 1) for (String path : List.copyOf(resources.keySet())) if (path.contains("/properties/bound_")) {
            JsonObject record = JsonParser.parseString(resources.get(path)).getAsJsonObject(), pr = record.getAsJsonObject("models").getAsJsonObject("pr78");
            pr.addProperty("critical_pressure_pascal", size * pr.get("critical_pressure_pascal").getAsDouble());
            resources.put(path, record.toString());
        }
        if (edit != null) for (String path : List.copyOf(resources.keySet())) if (path.contains("/properties/bound_")) {
            JsonObject record = JsonParser.parseString(resources.get(path)).getAsJsonObject();
            edit.accept(record);
            resources.put(path, record.toString());
        }
        String method = "icheme:crude_pr78";
        if (library != null) {
            String id = JsonParser.parseString(library).getAsJsonObject().get("id").getAsString();
            JsonObject record = JsonParser.parseString(resources.get("data/icheme/materials/methods/crude_pr78.json")).getAsJsonObject();
            method = "icheme:amine_probe";
            record.addProperty("id", method);
            var libraries = new JsonArray();
            libraries.add(id);
            libraries.addAll(record.getAsJsonArray("interactions"));
            record.add("interactions", libraries);
            resources.put("data/icheme/materials/interactions/amine_probe.json", library);
            resources.put("data/icheme/materials/methods/amine_probe.json", record.toString());
        }
        resources.put("data/icheme/materials/packages/amine_probe.json", "{\"schema_version\":1,\"id\":\"" + PACKAGE + "\",\"revision\":\"r1\","
                + "\"method\":\"" + method + "\",\"extends\":\"icheme:refinery\",\"components\":[" + String.join(",", ids) + "]}");
        return MaterialCatalog.parse(resources);
    }

    /** A change to every bound compound's property record before the catalog reads it (null: none). */
    static java.util.function.Consumer<JsonObject> edit;

    static final String REFINERY = "data/icheme/materials/packages/refinery.json";

    /** The bundled records as they were before the amines joined them (K1): the overlays bring the probe's own. */
    static void withoutAmines(Map<String, String> resources) {
        resources.keySet().removeIf(path -> path.contains("ethanolamine") || path.endsWith("/amine_water_pr78.json"));
        for (String[] list : new String[][] {{REFINERY, "components"}, {"data/icheme/materials/methods/crude_pr78.json", "interactions"}}) {
            JsonObject record = JsonParser.parseString(resources.get(list[0])).getAsJsonObject();
            var kept = new JsonArray();
            for (var e : record.getAsJsonArray(list[1])) if (!e.toString().contains("thanolamine") && !e.toString().contains("amine_water")) kept.add(e);
            record.add(list[1], kept);
            resources.put(list[0], record.toString());
        }
    }

    static void overlay(Map<String, String> resources, Path dir, List<String> ids) throws Exception {
        for (String kind : new String[] {"components", "properties"}) {
            try (Stream<Path> files = Files.list(dir.resolve(kind))) {
                for (Path file : files.sorted().toList()) {
                    String text = Files.readString(file);
                    if (resources.put("data/icheme/materials/" + kind + "/" + file.getFileName(), text) != null)
                        throw new IllegalStateException("The overlay replaces a bundled record: " + file);
                    if (kind.equals("components")) ids.add('"' + JsonParser.parseString(text).getAsJsonObject().get("id").getAsString() + '"');
                }
            }
        }
    }

    /** One compound list of the probe package: the network model, the engine and the derived kernel on it. */
    static final class Model {
        final FluidThermodynamics network;
        final FluidTpEquilibrium engine;
        final DerivedPairs.Result pairs;
        final PengRobinsonKernel kernel;
        final List<String> basis;
        final double[] mass;

        Model(MaterialCatalog source, List<String> compounds) {
            var order = source.requirePackage(PACKAGE).components();
            var list = order.stream().filter(compounds::contains).toList();
            if (list.size() != compounds.size()) throw new IllegalArgumentException("Unknown compound in " + compounds);
            var view = list.size() == order.size() ? source : source.restrict(PACKAGE, list);
            network = FluidThermodynamics.forNetwork(view, PACKAGE);
            basis = network.components();
            mass = network.molecularWeights();
            var wet = view.withWater(PACKAGE);
            engine = PackageBinding.derivedEquilibrium(wet, PACKAGE);
            if (!engine.contract().components().equals(basis)) throw new IllegalStateException("Basis " + engine.contract().components() + " against " + basis);
            pairs = DerivedPairs.derive(wet, PACKAGE, basis);
            kernel = pairs.kernel(1.0, 3000.0, 1.0e-6, 1.0e9);
        }

        int index(String id) { int i = basis.indexOf(id); if (i < 0) throw new IllegalArgumentException(id + " not in " + basis); return i; }

        double[] amounts(Object... pairs) {
            double[] n = new double[basis.size()];
            for (int k = 0; k < pairs.length; k += 2) n[index((String) pairs[k])] += ((Number) pairs[k + 1]).doubleValue();
            return n;
        }

        double massOf(double[] n) { double m = 0; for (int i = 0; i < n.length; i++) m += n[i] * mass[i]; return m; }

        EquilibriumResult tp(double t, double p, double[] n) {
            return engine.tp(EquilibriumRequest.tp(t, p, basis, n, PhaseCompetition.FLUID_ONLY));
        }

        double[] lnPhi(double t, double p, double[] n, Root root) {
            var out = kernel.newEvaluation();
            kernel.evaluate(t, p, normal(n), root, kernel.newWorkspace(), out);
            return out.logFugacityCoefficients();
        }

        /** The pure compound's saturation pressure on the kernel. */
        double saturation(int i, double t, double guess) {
            double[] pure = new double[basis.size()];
            pure[i] = 1;
            double p = guess;
            for (int k = 0; k < 400; k++) {
                double next = p * Math.exp(lnPhi(t, p, pure, Root.LIQUID)[i] - lnPhi(t, p, pure, Root.VAPOR)[i]);
                if (Math.abs(next / p - 1) < 1e-11) return next;
                p = next;
            }
            return Double.NaN;
        }

        /** Bubble point of liquid n at t: {pressure, y...}. */
        Bubble bubble(double t, double[] n) {
            double[] x = normal(n), y = null;
            double p = 1.0e5;
            for (int k = 0; k < 2000; k++) {
                double[] l = lnPhi(t, p, x, Root.LIQUID);
                double[] v = lnPhi(t, p, y == null ? x : y, Root.VAPOR);
                double[] next = new double[x.length];
                double sum = 0;
                for (int i = 0; i < x.length; i++) if (x[i] > 0) { next[i] = x[i] * Math.exp(l[i] - (y == null ? 0 : v[i])); sum += next[i]; }
                for (int i = 0; i < x.length; i++) next[i] /= sum;
                boolean done = y != null && Math.abs(sum - 1) < 1e-11;
                y = next;
                p *= sum;
                if (done) return new Bubble(p, y);
            }
            throw new IllegalStateException("No bubble point at " + t);
        }

        double boiling(double p, double[] n) {
            double low = 330, high = 480;
            for (int k = 0; k < 60; k++) {
                double mid = 0.5 * (low + high);
                if (bubble(mid, n).p < p) low = mid; else high = mid;
            }
            return 0.5 * (low + high);
        }

        /** The network's state of one liquid (no flash). */
        FluidThermodynamics.State liquid(double t, double p, double[] n) { return network.state(t, p, new double[n.length], new double[n.length], n); }
        double density(double t, double p, double[] n) { return massOf(n) / liquid(t, p, n).volume(); }
        /** J/(g K) at constant composition, by a central difference of the network's enthalpy. */
        double heatCapacity(double t, double p, double[] n) { return (liquid(t + 0.5, p, n).enthalpy() - liquid(t - 0.5, p, n).enthalpy()) / (1000 * massOf(n)); }
        double viscosity(double t, double[] n) { return 1000 * network.viscosity.liquid(t, n).pascalSeconds(); }
    }

    record Bubble(double p, double[] y) {}

    static double[] normal(double[] n) {
        double sum = 0;
        for (double v : n) sum += v;
        double[] x = new double[n.length];
        for (int i = 0; i < x.length; i++) x[i] = n[i] / sum;
        return x;
    }

    static List<String> list(String... ids) { return List.of(ids); }

    /** Moles of {water, amine} in 100 g of a CO2-free solution of the given mass percent. */
    static double[] solution(Model m, String amine, double percent) {
        return new double[] {(100 - percent) / 1000 / WATER_MASS, percent / 1000 / m.mass[m.index(amine)]};
    }

    static void out(String format, Object... values) { System.out.println(String.format(Locale.ROOT, format, values)); }

    // ------------------------------------------------------------------------------------------------ T1

    static void t1() throws Exception {
        var source = catalog(null);
        out("## T1.1 Pair sources and energies");
        for (int a = 0; a < 3; a++) {
            var m = new Model(source, list("Hydrogen", "HydrogenSulfide", "CarbonDioxide", "Methane", "Propane", CUT, AMINES[a]));
            for (var p : m.pairs.pairs()) if (p.first().equals(AMINES[a]) || p.second().equals(AMINES[a])) out("%s | %s / %s | %s | %s", SHORT[a], p.first(), p.second(), p.source(), p.detail());
            for (var n : m.pairs.notices()) out("%s notice | %s", SHORT[a], n);
        }
        var both = new Model(source, list(AMINES));
        for (var p : both.pairs.pairs()) if (!p.second().equals(WATER)) out("amines | %s / %s | %s | %s", p.first(), p.second(), p.source(), p.detail());
        out("%n## T1.2 Pure amines: the kernel's saturation pressure against ChemSep eq. 101");
        double[][] eq101 = {{206.7, 6946, 1.677e4, 1.0368e5, 444.15}, {0.2810, 62.46, 233.1, 1.0347e5, 542.0}, {17.51, 470.2, 1180, 1.2081e5, 520.15}};
        for (int a = 0; a < 3; a++) {
            int i = both.index(AMINES[a]);
            double[] t = {313.15, 373.15, 393.15, eq101[a][4]};
            var line = new StringBuilder(SHORT[a]);
            for (int k = 0; k < 4; k++) {
                double p = both.saturation(i, t[k], eq101[a][k]);
                line.append(String.format(" | %.2f C %.4g Pa (eq. 101 %.4g, ratio %.3f)", t[k] - KELVIN, p, eq101[a][k], p / eq101[a][k]));
            }
            out("%s", line);
        }
        out("%n## T1.3 Bubble pressure, vapour amine, activity coefficients (gamma = y P / (x Psat); in brackets the kernel's own at one pressure)");
        for (int a = 0; a < 3; a++) {
            var m = new Model(source, list(AMINES[a]));
            for (double percent : new double[] {MAIN[a], SECOND[a]}) {
                if (Double.isNaN(percent)) continue;
                double[] s = solution(m, AMINES[a], percent), n = m.amounts(WATER, s[0], AMINES[a], s[1]), x = normal(n);
                int am = m.index(AMINES[a]), w = m.index(WATER);
                for (double c : new double[] {40, 80, 100, 120, 130}) {
                    double t = c + KELVIN;
                    var b = m.bubble(t, n);
                    double ps = m.saturation(am, t, 1000), pw = m.saturation(w, t, 1e5);
                    double[] pureA = new double[x.length], pureW = new double[x.length];
                    pureA[am] = 1; pureW[w] = 1;
                    double[] l = m.lnPhi(t, b.p, x, Root.LIQUID);
                    double ga = Math.exp(l[am] - m.lnPhi(t, b.p, pureA, Root.LIQUID)[am]), gw = Math.exp(l[w] - m.lnPhi(t, b.p, pureW, Root.LIQUID)[w]);
                    int below = m.tp(t, b.p * 0.999, n).phases().size(), above = m.tp(t, b.p * 1.001, n).phases().size();
                    out("%s %.0f%% | x %.4f | %.0f C | P %.3f kPa | y amine %.3e (%.1f ppm, %.2f Pa) | gamma water %.4f (%.4f) amine %.4f (%.4f) | engine phases just below/above P: %d/%d",
                            SHORT[a], percent, x[am], c, b.p / 1000, b.y[am], 1e6 * b.y[am], b.y[am] * b.p, b.y[w] * b.p / (x[w] * pw), gw,
                            b.y[am] * b.p / (x[am] * ps), ga, below, above);
                }
                out("%s %.0f%% | boils at 1.8 bar %.2f C, 2.0 bar %.2f C, 2.1 bar %.2f C (water alone %.2f, %.2f, %.2f C)", SHORT[a], percent, m.boiling(1.8 * BAR, n) - KELVIN, m.boiling(2 * BAR, n) - KELVIN,
                        m.boiling(2.1 * BAR, n) - KELVIN, m.boiling(1.8 * BAR, m.amounts(WATER, 1)) - KELVIN, m.boiling(2 * BAR, m.amounts(WATER, 1)) - KELVIN, m.boiling(2.1 * BAR, m.amounts(WATER, 1)) - KELVIN);
            }
        }
        out("%n## T1.4 Density at 40 C against the correlation of Weiland 1998 (the paper prints no measured 40 C row; water 0.99222 g/mL)");
        double[][] fit = {{-5.35162e-7, -4.51417e-4, 1.19451, 61.09, -1.8218}, {-6.9129e-7, -2.0663e-4, 1.21708, 105.14, -2.9657}, {-4.86099e-7, -4.24935e-4, 1.20528, 119.17, -6.65}};
        for (int a = 0; a < 3; a++) {
            var m = new Model(source, list(AMINES[a]));
            for (double percent : new double[] {MAIN[a], SECOND[a]}) {
                if (Double.isNaN(percent)) continue;
                double[] s = solution(m, AMINES[a], percent), n = m.amounts(WATER, s[0], AMINES[a], s[1]);
                double t = 313.15, xa = s[1] / (s[0] + s[1]), xw = 1 - xa, va = fit[a][3] / (fit[a][0] * t * t + fit[a][1] * t + fit[a][2]);
                double paper = (xa * fit[a][3] + xw * 18.015) / (xa * va + xw * 18.015 / 0.99222 + xa * xw * fit[a][4]);
                double own = m.density(t, ATM, n) / 1000;
                out("%s %.0f%% | %.4f g/mL, correlation %.4f, %+.2f %%", SHORT[a], percent, own, paper, 100 * (own / paper - 1));
            }
        }
        out("%n## T1.5 Unloaded rows at 25 C");
        rows(source, null, false);
        out("%n## T1.6 One liquid: engine TP over amine mole fractions 0.01 to 0.99, 0 to 140 C, 2 bar (all-vapour states left out), 50 bar");
        for (int a = 0; a < 3; a++) {
            var m = new Model(source, list(AMINES[a]));
            int states = 0, split = 0, failed = 0;
            for (double c = 0; c <= 140; c += 10) for (double p : new double[] {2 * BAR, 50 * BAR}) for (int k = 0; k <= 50; k++) {
                double x = k == 0 ? 0.01 : k == 50 ? 0.99 : k / 50.0;
                var r = m.tp(c + KELVIN, p, m.amounts(WATER, 1 - x, AMINES[a], x));
                states++;
                if (!r.converged()) { failed++; out("%s x %.2f %.0f C %.0f bar: %s", SHORT[a], x, c, p / BAR, r.detail()); }
                else if (r.phases().stream().filter(q -> q.kind() == PhaseKind.LIQUID).count() > 1) { split++; out("%s x %.2f %.0f C %.0f bar: %s", SHORT[a], x, c, p / BAR, r.classification()); }
            }
            out("%s | %d states, %d with two liquids, %d without an answer", SHORT[a], states, split, failed);
        }
        out("%n## T1.7 Unbound (physical) gas over the main solutions: ratio of its Henry constant to that in water");
        for (int a = 0; a < 3; a++) {
            var m = new Model(source, list("HydrogenSulfide", "CarbonDioxide", AMINES[a]));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            for (String gas : new String[] {"CarbonDioxide", "HydrogenSulfide"}) {
                var line = new StringBuilder(SHORT[a] + " " + gas);
                for (double c : new double[] {25, 40, 100, 120}) {
                    double[] mix = m.amounts(WATER, s[0], AMINES[a], s[1]), pure = m.amounts(WATER, 1);
                    line.append(String.format(" | %.0f C %.3f", c, Math.exp(m.lnPhi(c + KELVIN, 5 * BAR, mix, Root.LIQUID)[m.index(gas)] - m.lnPhi(c + KELVIN, 5 * BAR, pure, Root.LIQUID)[m.index(gas)])));
                }
                out("%s", line);
            }
        }
    }

    /** The rows of weiland-rows.json (unloaded only, or all): the network's value against the measured one. */
    static boolean rows(MaterialCatalog source, String candidate, boolean loaded) throws Exception {
        JsonObject data = JsonParser.parseString(Files.readString(TOOL.resolve("weiland-rows.json"))).getAsJsonObject();
        boolean pass = true;
        var models = new Model[3];
        for (int a : WHICH) models[a] = new Model(source, candidate == null ? list(AMINES[a]) : list(AMINES[a], AMINES[a] + "CarbonDioxide"));
        for (String kind : new String[] {"density_g_per_ml", "heat_capacity_j_per_g_k", "viscosity_mpas"}) {
            double limit = kind.startsWith("density") ? 2 : kind.startsWith("heat") ? 5 : Double.NaN;
            for (int a : WHICH) {
                var m = models[a];
                double worst = 0, sum = 0;
                int count = 0, over = 0;
                String at = "";
                var byStrength = new TreeMap<Integer, double[]>();
                for (var element : data.getAsJsonArray(kind)) {
                    JsonArray row = element.getAsJsonArray();
                    if (!row.get(0).getAsString().equals(SHORT[a])) continue;
                    double percent = row.get(1).getAsDouble(), load = row.get(2).getAsDouble(), measured = row.get(3).getAsDouble();
                    if (!loaded && load != 0) continue;
                    double[] s = solution(m, AMINES[a], percent);
                    double[] n = load == 0 ? m.amounts(WATER, s[0], AMINES[a], s[1]) : m.amounts(WATER, s[0], AMINES[a], s[1] * (1 - load), AMINES[a] + "CarbonDioxide", s[1] * load);
                    double own = kind.startsWith("density") ? m.density(298.15, ATM, n) / 1000 : kind.startsWith("heat") ? m.heatCapacity(298.15, ATM, n) : m.viscosity(298.15, n);
                    double error = 100 * (own / measured - 1);
                    if (!loaded) out("%s | %s %.0f%% | %.4f, measured %.4f, %+.2f %%", kind, SHORT[a], percent, own, measured, error);
                    count++; sum += error;
                    if (Math.abs(error) > limit) over++;
                    if (Math.abs(error) > Math.abs(worst)) { worst = error; at = String.format("%.0f%%, loading %.2f: %.4f against %.4f", percent, load, own, measured); }
                    byStrength.merge((int) percent, new double[] {error, error, error}, (o, q) -> new double[] {o[0], q[1], Math.abs(q[2]) > Math.abs(o[2]) ? q[2] : o[2]});
                }
                if (!loaded) continue;
                var line = new StringBuilder();
                byStrength.forEach((k, v) -> line.append(String.format(" %d%%: %+.2f to %+.2f;", k, v[0], v[1])));
                out("%s | %s | %d rows, mean %+.2f %%, worst %+.2f %% (%s), over the limit %s | unloaded to most loaded:%s", kind, SHORT[a], count, sum / count, worst, at, Double.isNaN(limit) ? "no limit" : over, line);
                if (over > 0) pass = false;
            }
        }
        return pass;
    }

    // ------------------------------------------------------------------------------------------------ T2

    static final String[] CASES = {"i liquid", "ii + H2", "iii + H2/C1/C3", "iv + gas + cut", "v iv with free CO2 and H2S"};
    static final double[][] POINTS = {{40, 2}, {40, 50}, {40, 150}, {100, 2.5}, {122, 2}, {130, 1.5}};

    static void t2(String candidate, boolean all) throws Exception {
        var source = catalog(candidate);
        out("# Candidate %s", candidate);
        boolean p1 = true, p2 = true, p3 = true, p4 = true, p5 = true;
        for (int a : WHICH) {
            String c = AMINES[a] + "CarbonDioxide", h = AMINES[a] + "HydrogenSulfide";
            var m = new Model(source, list("Hydrogen", "Methane", "Propane", "HydrogenSulfide", "CarbonDioxide", CUT, AMINES[a], c, h));
            int ic = m.index(c), ih = m.index(h), ia = m.index(AMINES[a]), iw = m.index(WATER), cut = m.index(CUT);
            out("%n## %s: pairs of the bound compounds", SHORT[a]);
            for (var p : m.pairs.pairs()) if (p.first().equals(c) || p.second().equals(c) || p.first().equals(h) || p.second().equals(h)) out("%s / %s | %s | %s", p.first(), p.second(), p.source(), p.detail());
            for (var n : m.pairs.notices()) out("notice | %s", n);
            double[] s = solution(m, AMINES[a], MAIN[a]);
            double total = s[0] + s[1];
            out("## %s: boiling at 2 bar (P5)", SHORT[a]);
            double base = m.boiling(2 * BAR, m.amounts(WATER, s[0], AMINES[a], s[1]));
            double off = base - KELVIN - STEP_1[a];
            p5 &= Math.abs(off) <= 3;
            out("loading 0: %.2f C, %+.2f K from Step 1 (ChemSep records, derived pairs)%s", base - KELVIN, off, Math.abs(off) <= 3 ? "" : "  FAIL P5");
            double[][] loads = {{0, 0}, {0.1, 0}, {0.3, 0}, {0.5, 0}, {0, 0.1}, {0, 0.3}, {0, 0.5}, {0.25, 0.25}};
            for (double[] load : loads) {
                if (load[0] + load[1] == 0) continue;
                double[] n = m.amounts(WATER, s[0], AMINES[a], s[1] * (1 - load[0] - load[1]), c, s[1] * load[0], h, s[1] * load[1]);
                try {
                    double rise = m.boiling(2 * BAR, n) - base;
                    boolean ok = rise >= -3 && rise <= 8;
                    p5 &= ok;
                    out("CO2 %.2f H2S %.2f: %+.2f K%s", load[0], load[1], rise, ok ? "" : "  FAIL P5");
                } catch (RuntimeException none) { p5 = false; out("CO2 %.2f H2S %.2f: no bubble point (%s)  FAIL P5", load[0], load[1], none.getMessage()); }
            }
            out("## %s: TP flashes", SHORT[a]);
            var worst = new TreeMap<String, String>();
            double worstVapour = 0, worstOil = 0;
            String vapourAt = "-", oilAt = "-";
            int states = 0, unresolved = 0, maxKernel = 0, maxFlash = 0;
            var phaseSets = new TreeMap<String, Integer>();
            var failures = new TreeMap<String, Integer>();
            for (double[] load : loads) for (double[] point : POINTS) for (int k = 0; k < 5; k++) {
                double[] n = m.amounts(WATER, s[0] / total, AMINES[a], s[1] * (1 - load[0] - load[1]) / total, c, s[1] * load[0] / total, h, s[1] * load[1] / total);
                if (k == 1) n[m.index("Hydrogen")] = 1;
                if (k >= 2) { n[m.index("Hydrogen")] = 0.88; n[m.index("Methane")] = 0.10; n[m.index("Propane")] = 0.02; }
                if (k >= 3) n[cut] = 0.2;
                // Not in the pass lines: the same with free acid gas in the gas (5 % each, for hydrogen).
                if (k == 4) { n[m.index("Hydrogen")] = 0.78; n[m.index("CarbonDioxide")] = 0.05; n[m.index("HydrogenSulfide")] = 0.05; }
                String name = String.format("%s | %s | CO2 %.2f H2S %.2f | %.0f C %.1f bar", SHORT[a], CASES[k], load[0], load[1], point[0], point[1]);
                states++;
                EquilibriumResult r = m.tp(point[0] + KELVIN, point[1] * BAR, n);
                var d = r.diagnostics();
                maxKernel = Math.max(maxKernel, d.kernelEvaluations());
                maxFlash = Math.max(maxFlash, d.flashIterations());
                if (d.feedVerdict() == TangentPlaneStability.Verdict.UNRESOLVED) unresolved++;
                if (!r.converged()) {
                    if (k < 4) p4 = false;
                    failures.merge(k < 4 ? "P4" : "extra P4", 1, Integer::sum);
                    out("FAIL P4 | %s | %s %s | kernel %d", name, r.failureKind(), r.detail(), d.kernelEvaluations());
                    continue;
                }
                int vapours = 0, aqueous = 0, oils = 0;
                double vapourBound = 0, oilBound = 0;
                var text = new StringBuilder();
                for (PhaseAmounts q : r.phases()) {
                    double qt = q.total(), bound = q.amount(ic) + q.amount(ih);
                    boolean liquid = q.kind() == PhaseKind.LIQUID || q.kind() == PhaseKind.FLUID && q.traits().reducedDensity() > 1;
                    boolean oil = liquid && q.amount(cut) > 0.5 * (qt - q.amount(cut));
                    if (!liquid) { vapours++; vapourBound = Math.max(vapourBound, Math.max(q.amount(ic), q.amount(ih)) / qt); }
                    else if (oil) { oils++; for (int b : new int[] {ic, ih}) if (n[b] > 0) oilBound = Math.max(oilBound, q.amount(b) / n[b]); }
                    else aqueous++;
                    text.append(String.format(" [%s %s %.4f mol: water %.4f amine %.3e bCO2 %.3e bH2S %.3e cut %.3e]", q.kind(), liquid ? oil ? "oil" : "aqueous" : "gas", qt,
                            q.amount(iw) / qt, q.amount(ia) / qt, q.amount(ic) / qt, q.amount(ih) / qt, q.amount(cut) / qt));
                }
                String set = vapours + " gas, " + aqueous + " aqueous, " + oils + " oil";
                phaseSets.merge(CASES[k] + ": " + set, 1, Integer::sum);
                boolean bound = load[0] + load[1] > 0;
                // The aqueous liquid may only be missing where nothing non-volatile is in the feed; gas only where gas was added or the liquid boils.
                boolean ok = aqueous <= 1 && (aqueous == 1 || !bound && vapours == 1) && vapours <= 1 && (k == 0 || vapours == 1) && (k >= 3 ? oils <= 1 : oils == 0);
                if (k >= 3 && oils == 0 && point[0] == 40) ok = false;
                var tags = new ArrayList<String>();
                if (!ok) { if (k < 4) p1 = false; tags.add("P1"); }
                if (vapourBound >= 1e-9) { if (k < 4) p2 = false; tags.add("P2"); }
                if (oilBound > 1e-3) { if (k < 4) p3 = false; tags.add("P3"); }
                for (String tag : tags) failures.merge(k < 4 ? tag : "extra " + tag, 1, Integer::sum);
                if (vapourBound > worstVapour) { worstVapour = vapourBound; vapourAt = name; }
                if (oilBound > worstOil) { worstOil = oilBound; oilAt = name; }
                if (all || !tags.isEmpty()) out("%s | %s | %s |%s | flash %d newton %d kernel %d verdict %s", tags.isEmpty() ? "ok" : "FAIL " + String.join(" ", tags), name, r.classification(), text,
                        d.flashIterations(), d.newtonIterations(), d.kernelEvaluations(), d.feedVerdict());
            }
            out("%s summary | %d states | failures %s | unresolved feed tests %d | largest kernel evaluations %d, flash iterations %d", SHORT[a], states, failures, unresolved, maxKernel, maxFlash);
            out("%s phase sets | %s", SHORT[a], phaseSets);
            out("%s worst vapour | bound mole fraction %.2e at %s", SHORT[a], worstVapour, vapourAt);
            out("%s worst oil | share of a bound compound %.2e at %s", SHORT[a], worstOil, oilAt);
            out("%s", miscibility(m, a));
        }
        out("%n## %s: density, heat capacity, viscosity against Weiland (P6)", candidate);
        boolean p6 = rows(source, candidate, true);
        out("%n## %s: heat of taking up one mole of ideal gas that the records imply (kJ/mol, from loading 0 to 0.3), on the network's datum", candidate);
        for (int a : WHICH) for (String gas : new String[] {"CarbonDioxide", "HydrogenSulfide"}) {
            var m = new Model(source, list(gas, AMINES[a], AMINES[a] + gas));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            var line = new StringBuilder(SHORT[a] + " + " + gas);
            for (double t : new double[] {298.15, 313.15, 393.15}) {
                double before = m.liquid(t, 5 * BAR, m.amounts(WATER, s[0], AMINES[a], s[1])).enthalpy();
                double after = m.liquid(t, 5 * BAR, m.amounts(WATER, s[0], AMINES[a], 0.7 * s[1], AMINES[a] + gas, 0.3 * s[1])).enthalpy();
                double[] g = m.amounts(gas, 1);
                double gasEnthalpy = m.network.state(t, 1000, g, new double[g.length], new double[g.length]).enthalpy();
                line.append(String.format(" | %.0f C %.1f", t - KELVIN, (after - before - 0.3 * s[1] * gasEnthalpy) / (0.3 * s[1]) / 1000));
            }
            out("%s", line);
        }
        out("%nVERDICT %s | P1 %s | P2 %s | P3 %s | P4 %s | P5 %s | P6 %s", candidate, word(p1), word(p2), word(p3), word(p4), word(p5), word(p6));
    }

    /** One liquid over a wider range than the pass lines': 5 to 70 mass %, loading 0 to 1, 0 to 140 C, 50 bar. */
    static String miscibility(Model m, int a) {
        String c = AMINES[a] + "CarbonDioxide", h = AMINES[a] + "HydrogenSulfide";
        int scanned = 0, split = 0, none = 0;
        var where = new TreeMap<String, Integer>();
        for (double c0 = 0; c0 <= 140; c0 += 20) for (double w : new double[] {5, 10, 20, 30, 40, 50, 60, 70}) for (double y = 0; y <= 1; y += 0.25) for (double part : y == 0 ? new double[] {1} : new double[] {1, 0.5, 0}) {
            double[] q = solution(m, AMINES[a], w), n = m.amounts(WATER, q[0], AMINES[a], q[1] * (1 - y), c, q[1] * y * part, h, q[1] * y * (1 - part));
            var r = m.tp(c0 + KELVIN, 50 * BAR, n);
            scanned++;
            if (r.converged() && r.phases().size() == 1) continue;
            if (r.converged()) split++; else none++;
            where.merge(String.format("%3.0f C loading %.2f", c0, y), 1, Integer::sum);
        }
        return String.format("%s miscibility scan | %d states of 5 to 70 mass %%, loading 0 to 1, 0 to 140 C, 50 bar: %d with two phases, %d without an answer %s", SHORT[a], scanned, split, none, where.isEmpty() ? "" : where);
    }

    /** The miscibility scan of a candidate over the constant pair of water with the bound compounds, and their Pc factor. */
    static void scan(String candidate) throws Exception {
        String text = Files.readString(TOOL.resolve("records/pairs/" + System.getProperty("pairs")));
        for (int a : WHICH) for (double size : new double[] {1, 1.4}) for (double kij : new double[] {-0.07, -0.085, -0.10, -0.115, -0.13, -0.145}) {
            JsonObject library = JsonParser.parseString(text).getAsJsonObject();
            for (var element : library.getAsJsonArray("pairs")) {
                JsonObject pair = element.getAsJsonObject();
                if (pair.get("first").getAsString().equals(WATER) && pair.get("second").getAsString().startsWith(AMINES[a]) && !pair.get("second").getAsString().equals(AMINES[a])) pair.addProperty("kij", kij);
            }
            var m = new Model(catalog(candidate, library.toString(), Map.of(), size), list(AMINES[a], AMINES[a] + "CarbonDioxide", AMINES[a] + "HydrogenSulfide"));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            double rise = Double.NaN;
            try { rise = m.boiling(2 * BAR, m.amounts(WATER, s[0], AMINES[a], s[1] / 2, AMINES[a] + "CarbonDioxide", s[1] / 2)) - m.boiling(2 * BAR, m.amounts(WATER, s[0], AMINES[a], s[1])); } catch (RuntimeException none) { }
            out("Pc x %.1f, k water-bound %.3f, boiling rise %.2f K | %s", size, kij, rise, miscibility(m, a));
        }
    }

    /**
     * How often the engine has no answer, on a grid wider than the pass lines': 40 to 130 C by 5 K, 1.5 to 150 bar, cases i to iv, the t2 loadings,
     * the last entry of a line the same grid without any amine (water alone for the solution). The product's tangent plane distance says whether a
     * refused split is far from an equilibrium (-1e-2) or a converged one refused on rounding (-1e-8).
     */
    static void grid(String candidate) throws Exception {
        var source = catalog(candidate);
        for (int a : WHICH) {
            String c = AMINES[a] + "CarbonDioxide", h = AMINES[a] + "HydrogenSulfide";
            var m = new Model(source, list("Hydrogen", "Methane", "Propane", "HydrogenSulfide", "CarbonDioxide", CUT, AMINES[a], c, h));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            double total = s[0] + s[1];
            double[][] loads = {{0, 0}, {0.05, 0}, {0.1, 0}, {0.2, 0}, {0.3, 0}, {0.4, 0}, {0.5, 0}, {0.25, 0.25}, {-1, 0}};
            var lines = new ArrayList<String>();
            for (double[] load : loads) {
                int[] states = new int[4], failed = new int[4];
                for (double t = 40; t <= 130; t += 5) for (double p : new double[] {1.5, 2, 2.5, 5, 10, 20, 50, 100, 150}) for (int k = 0; k < 4; k++) {
                    double[] n = load[0] < 0 ? m.amounts(WATER, 1) : m.amounts(WATER, s[0] / total, AMINES[a], s[1] * (1 - load[0] - load[1]) / total, c, s[1] * load[0] / total, h, s[1] * load[1] / total);
                    if (k == 1) n[m.index("Hydrogen")] = 1;
                    if (k >= 2) { n[m.index("Hydrogen")] = 0.88; n[m.index("Methane")] = 0.10; n[m.index("Propane")] = 0.02; }
                    if (k == 3) n[m.index(CUT)] = 0.2;
                    var r = m.tp(t + KELVIN, p * BAR, n);
                    states[k]++;
                    if (r.converged()) continue;
                    failed[k]++;
                    var d = r.diagnostics();
                    lines.add(String.format("  %s | %s | CO2 %.2f H2S %.2f | %.0f C %.1f bar | %s | product tpd %.2e, fugacity residual %.2e, tie line %.2e, last ln K change %.2e, flash %d newton %d", SHORT[a], CASES[k], load[0], load[1], t, p,
                            r.failureKind(), d.productTangentPlaneDistance(), d.fugacityResidual(), d.tieLine(), d.lnKChange(), d.flashIterations(), d.newtonIterations()));
                }
                out("%s | %s | no answer in %d, %d, %d, %d of %d states each (cases i to iv)", SHORT[a], load[0] < 0 ? "water, no amine" : String.format("CO2 %.2f H2S %.2f", load[0], load[1]), failed[0], failed[1], failed[2], failed[3], states[0]);
            }
            lines.forEach(line -> out("%s", line));
        }
    }

    /** Where the bound compound is nearly alone in its liquid (a solution boiled dry) and where it is a trace in a gas, an oil or water. */
    static void edge(String candidate) throws Exception {
        var source = catalog(candidate);
        for (int a : WHICH) {
            String c = AMINES[a] + "CarbonDioxide", h = AMINES[a] + "HydrogenSulfide";
            var m = new Model(source, list("Hydrogen", "Methane", "Propane", "HydrogenSulfide", "CarbonDioxide", CUT, AMINES[a], c, h));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            double total = s[0] + s[1];
            var lines = new ArrayList<String>();
            for (double y : new double[] {0, 0.001, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5}) {
                int states = 0, failed = 0, dry = 0;
                for (double t = 100; t <= 140; t += 1) for (double p = 1.0; p < 2.55; p += 0.1) {
                    var r = m.tp(t + KELVIN, p * BAR, m.amounts(WATER, s[0] / total, AMINES[a], s[1] * (1 - y) / total, c, s[1] * y / total));
                    states++;
                    if (r.converged()) { if (r.phases().size() == 2 && r.phases().stream().anyMatch(q -> q.kind() == PhaseKind.LIQUID && q.total() < 0.2)) dry++; continue; }
                    failed++;
                    lines.add(String.format("  %s boiled dry | CO2 %.3f | %.0f C %.1f bar | %s %s | product tpd %.2e", SHORT[a], y, t, p, r.failureKind(), r.detail(), r.diagnostics().productTangentPlaneDistance()));
                }
                out("%s boiled dry | CO2 %.3f | %d states, %d of them gas over less than a fifth of liquid, %d without an answer", SHORT[a], y, states, dry, failed);
            }
            Object[][] hosts = {{WATER, 1.0}, {"Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02}, {"Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02, WATER, 0.02}, {CUT, 1.0}, {CUT, 1.0, WATER, 0.05},
                    {"Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02, CUT, 0.2, WATER, 1.0}};
            String[] names = {"water", "gas", "gas + 2 % water", "cut", "cut + 5 % water", "gas + cut + water"};
            for (int k = 0; k < hosts.length; k++) {
                int states = 0, failed = 0;
                for (int e = 2; e <= 14; e++) for (boolean amine : new boolean[] {true, false}) for (double t = 40; t <= 130; t += 10) for (double p : new double[] {1.5, 2.5, 10, 50, 150}) {
                    double[] n = m.amounts(hosts[k]);
                    n[m.index(c)] = Math.pow(10, -e);
                    if (amine) n[m.index(AMINES[a])] = 2 * n[m.index(c)];
                    var r = m.tp(t + KELVIN, p * BAR, n);
                    states++;
                    if (r.converged()) continue;
                    failed++;
                    lines.add(String.format("  %s trace in %s | 1e-%d%s | %.0f C %.1f bar | %s %s | product tpd %.2e", SHORT[a], names[k], e, amine ? " with amine" : "", t, p, r.failureKind(), r.detail(), r.diagnostics().productTangentPlaneDistance()));
                }
                out("%s trace in %s | %d states, %d without an answer", SHORT[a], names[k], states, failed);
            }
            // The same place with other compounds as the trace: superheated steam with a little of the amine alone, or of a bundled heavy cut.
            var longer = new ArrayList<>(MaterialCatalog.bundled().requirePackage("icheme:refinery").components());
            for (String own : list(AMINES[a], c)) if (!longer.contains(own)) longer.add(own);
            var w = new Model(source, longer);
            for (String trace : new String[] {c, AMINES[a], "crude_pc09", "crude_pc12"}) {
                int states = 0, failed = 0;
                var above = new TreeMap<Integer, Integer>();
                for (double p : new double[] {1.0, 1.5, 2, 2.5, 5}) {
                    double boil = w.boiling(p * BAR, w.amounts(WATER, 1));
                    for (int d = 1; d <= 40; d += 3) for (int e = 2; e <= 12; e += 2) {
                        states++;
                        if (!w.tp(boil + d, p * BAR, w.amounts(WATER, 1, trace, Math.pow(10, -e))).converged()) { failed++; above.merge(d <= 5 ? 5 : d <= 10 ? 10 : d <= 20 ? 20 : 40, 1, Integer::sum); }
                    }
                }
                out("%s superheated steam (1 to 40 K above water's boiling point, 1 to 5 bar) with 1e-2 to 1e-12 of %s | %d states, %d without an answer, by K of superheat up to %s", SHORT[a], trace, states, failed, above);
            }
            lines.forEach(line -> out("%s", line));
        }
    }

    /** Planning values of the heat of absorption, kJ/mol: by amine, for carbon dioxide and hydrogen sulfide. */
    static final double[][] TARGET = {{-85, -48}, {-68, -42}, {-55, -35}};

    /** Two amines in one solution, each bound to both gases: liquids found over strength, loading and temperature at 50 bar. */
    static void blends() throws Exception {
        System.setProperty("amines", "bundled");
        var source = catalog(null);
        for (int a = 0; a < 3; a++) for (int b = a + 1; b < 3; b++) {
            var ids = new ArrayList<String>();
            for (int k : new int[] {a, b}) for (String gas : new String[] {"", "CarbonDioxide", "HydrogenSulfide"}) ids.add(AMINES[k] + gas);
            var m = new Model(source, ids);
            int states = 0, split = 0, failed = 0;
            for (double percent : new double[] {10, 30, 50}) for (double share : new double[] {0.2, 0.5, 0.8}) for (double load : new double[] {0, 0.3, 0.6}) for (double c = 0; c <= 140; c += 20) {
                double[] n = m.amounts(WATER, (100 - percent) / 1000 / WATER_MASS);
                for (int k : new int[] {a, b}) {
                    double moles = percent * (k == a ? share : 1 - share) / 1000 / m.mass[m.index(AMINES[k])];
                    n[m.index(AMINES[k])] = moles * (1 - load); n[m.index(AMINES[k] + "CarbonDioxide")] = n[m.index(AMINES[k] + "HydrogenSulfide")] = moles * load / 2;
                }
                var r = m.tp(c + KELVIN, 50 * BAR, n);
                states++;
                if (!r.converged()) failed++;
                else if (r.phases().size() > 1) split++;
            }
            out("%s with %s | %d states, %d with two liquids, %d without an answer", SHORT[a], SHORT[b], states, split, failed);
        }
    }

    /** The shipped network list with every compound: fits, pairs by source, identities, refused pairs by exception. */
    static void whole() {
        var wet = MaterialCatalog.bundled().withWater("icheme:refinery");
        var ids = wet.requirePackage("icheme:refinery").components();
        var all = DerivedPairs.derive(wet, "icheme:refinery", ids);
        var sources = new TreeMap<String, Integer>();
        for (var p : all.pairs()) if (p.first().contains("thanolamine") || p.second().contains("thanolamine")) sources.merge(p.source().name(), 1, Integer::sum);
        out("%d compounds with water, %d pairs, %d fits, pairs of an amine or a bound compound %s", ids.size(), all.pairs().size(), all.fitsRun(), sources);
        out("identity %d characters (at most %d), fluid %d", MaterialCatalog.bundled().requirePackage("icheme:refinery").scientificRevision().length(), MaterialCatalog.MAX_IDENTITY, MaterialCatalog.bundled().fluidRevision("icheme:refinery").length());
        for (var n : all.notices()) out("notice | %s", n);
        for (var p : all.pairs()) if ((p.first() + p.second()).contains("thanolamine") && p.source() == DerivedPairs.Source.MISSING) out("missing | %s / %s | %s", p.first(), p.second(), p.detail());
    }

    /**
     * h_bound - h_amine - h_gas in the main solutions at loading 0.3 of the one gas, 5 bar: partial molar enthalpies in the liquid (central differences
     * of the network's extensive enthalpy) less the gas's ideal-gas enthalpy; beside it the change on converting 0.01 mol of 1 mol of amine; and the
     * parts of the partial one: ideal gas, and the rest (attraction, volume, mixing).
     */
    static void heat(String candidate) throws Exception {
        var source = catalog(candidate);
        for (int a = 0; a < 3; a++) for (int g = 0; g < 2; g++) {
            String gas = g == 0 ? "CarbonDioxide" : "HydrogenSulfide";
            var m = new Model(source, list(gas, AMINES[a], AMINES[a] + gas));
            double[] s = solution(m, AMINES[a], MAIN[a]);
            int ia = m.index(AMINES[a]), ib = m.index(AMINES[a] + gas), ig = m.index(gas);
            double[] n = m.amounts(WATER, s[0] / s[1], AMINES[a], 0.7, AMINES[a] + gas, 0.3);
            for (double c : new double[] {25, 40, 80, 120}) {
                double t = c + KELVIN, p = 5 * BAR, d = 1e-4;
                double[] partial = new double[2];
                for (int k = 0; k < 2; k++) {
                    double[] up = n.clone(), down = n.clone();
                    up[k == 0 ? ia : ib] += d; down[k == 0 ? ia : ib] -= d;
                    partial[k] = (m.liquid(t, p, up).enthalpy() - m.liquid(t, p, down).enthalpy()) / (2 * d);
                }
                var ideal = m.network.hydrocarbon;
                double hg = ideal.idealGasEnthalpy(ig, t), step = 0.01;
                double[] after = n.clone();
                after[ia] -= step; after[ib] += step;
                double finite = (m.liquid(t, p, after).enthalpy() - m.liquid(t, p, n).enthalpy()) / step - hg;
                double total = partial[1] - partial[0] - hg, gasPart = ideal.idealGasEnthalpy(ib, t) - ideal.idealGasEnthalpy(ia, t) - hg;
                out("%s + %s | %.0f C | h bound %.2f, h amine %.2f, h gas %.2f | difference %.2f (0.01 mol: %.2f) kJ/mol | ideal-gas part %.2f, the rest %.2f | planning value %.0f, offset that reaches it %+.1f", SHORT[a], gas, c, partial[1] / 1000,
                        partial[0] / 1000, hg / 1000, total / 1000, finite / 1000, gasPart / 1000, (total - gasPart) / 1000, TARGET[a][g], TARGET[a][g] - total / 1000);
            }
        }
    }

    /** Which record fields move h_bound - h_amine - h_gas: a formation enthalpy, the ideal-gas fit with a false range, the critical constants, the water pair. */
    static void fields(String candidate) throws Exception {
        out("%n## Record fields: difference at loading 0.3, kJ/mol at 40, 80, 120 C, and the bound compound's mole fraction in the vapour of the solution at its bubble point at 130 C");
        fieldRow(candidate, "as recorded", null, 0);
        fieldRow(candidate, "thermochemistry.formation_enthalpy_j_per_mol -500000", r -> r.add("thermochemistry",
                JsonParser.parseString("{\"formation_enthalpy_j_per_mol\":-500000,\"elements\":{\"C\":1},\"estimated\":true,\"source\":\"probe\",\"revision\":\"r1\"}")), 0);
        // A fit declared for 393.15 to 394.15 K only: its polynomial's integral from 298.15 K is free, the heat capacity is held at the range's edge.
        fieldRow(candidate, "fit range 393.15 to 394.15 K, polynomial holding -20 kJ/mol", r -> {
            double d = 393.15 - 298.15, off = -20000;
            var c = r.getAsJsonObject("ideal_gas_cp").getAsJsonArray("coefficients");
            double cp = 0;
            for (int k = 5; k >= 0; k--) cp = cp * d + c.get(k).getAsDouble();
            var held = new JsonArray();
            held.add(cp + 2 * off / d); held.add(-2 * off / (d * d));
            for (int k = 2; k < 6; k++) held.add(0);
            r.getAsJsonObject("ideal_gas_cp").add("coefficients", held);
            r.getAsJsonObject("fluid_domain").addProperty("temperature_min_kelvin", 393.15);
            r.getAsJsonObject("fluid_domain").addProperty("temperature_max_kelvin", 394.15);
        }, 0);
        fieldRow(candidate, "acentric factor + 0.1", r -> scale(r, "acentric_factor", 1, 0.1), 0);
        fieldRow(candidate, "acentric factor - 0.1", r -> scale(r, "acentric_factor", 1, -0.1), 0);
        fieldRow(candidate, "critical temperature x 1.05", r -> scale(r, "critical_temperature_kelvin", 1.05, 0), 0);
        fieldRow(candidate, "critical temperature x 0.95", r -> scale(r, "critical_temperature_kelvin", 0.95, 0), 0);
        fieldRow(candidate, "water-bound k_ij - 0.02 (library)", null, -0.02);
    }

    static void scale(JsonObject record, String key, double factor, double add) {
        var pr = record.getAsJsonObject("models").getAsJsonObject("pr78");
        pr.addProperty(key, pr.get(key).getAsDouble() * factor + add);
    }

    static void fieldRow(String candidate, String label, java.util.function.Consumer<JsonObject> change, double move) throws Exception {
        JsonObject library = JsonParser.parseString(Files.readString(TOOL.resolve("records/pairs/" + System.getProperty("pairs")))).getAsJsonObject();
        for (var element : library.getAsJsonArray("pairs")) {
            var pair = element.getAsJsonObject();
            String second = pair.get("second").getAsString();
            if (pair.get("first").getAsString().equals(WATER) && !List.of(AMINES).contains(second)) pair.addProperty("kij", pair.get("kij").getAsDouble() + move);
        }
        edit = change;
        var line = new StringBuilder(label);
        try {
            var source = catalog(candidate, library.toString(), Map.of());
            for (int a = 0; a < 3; a++) {
                String gas = "CarbonDioxide";
                var m = new Model(source, list(gas, AMINES[a], AMINES[a] + gas));
                double[] s = solution(m, AMINES[a], MAIN[a]);
                int ia = m.index(AMINES[a]), ib = m.index(AMINES[a] + gas);
                double[] n = m.amounts(WATER, s[0] / s[1], AMINES[a], 0.7, AMINES[a] + gas, 0.3), after = n.clone();
                after[ia] -= 0.01; after[ib] += 0.01;
                line.append(" | ").append(SHORT[a]);
                for (double c : new double[] {40, 80, 120}) line.append(String.format(" %.1f", ((m.liquid(c + KELVIN, 5 * BAR, after).enthalpy() - m.liquid(c + KELVIN, 5 * BAR, n).enthalpy()) / 0.01
                        - m.network.hydrocarbon.idealGasEnthalpy(m.index(gas), c + KELVIN)) / 1000));
                line.append(String.format(", y %.1e", m.bubble(403.15, n).y[ib]));
            }
        } catch (RuntimeException refused) { line.append(" | refused: ").append(refused.getMessage()); }
        edit = null;
        out("%s", line);
    }

    static String word(boolean pass) { return pass ? "pass" : "FAIL"; }

    // ------------------------------------------------------------------------------------------------ T3

    static void t3(String candidate) throws Exception {
        var source = catalog(candidate);
        var refinery = MaterialCatalog.bundled().requirePackage("icheme:refinery").components();
        out("# T3, counters of one TP flash (candidate %s); the base list is icheme:refinery, %d compounds and water", candidate, refinery.size());
        var base = new Model(source, refinery);
        for (int a = 0; a < 3; a++) {
            var longer = new ArrayList<>(refinery);
            longer.addAll(list(AMINES[a], AMINES[a] + "CarbonDioxide", AMINES[a] + "HydrogenSulfide"));
            var m = new Model(source, longer);
            for (double[] point : new double[][] {{40, 50}, {122, 2}}) {
                Object[] gas = {"Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02, WATER, 1.0, CUT, 0.2};
                double[] s = solution(m, AMINES[a], MAIN[a]);
                double sum = s[0] + s[1];
                counters("base list, no amine", base, point, base.amounts(gas));
                counters("+3 " + SHORT[a] + ", feed the same", m, point, m.amounts(gas));
                counters("+3 " + SHORT[a] + ", feed with free amine", m, point, m.amounts("Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02, CUT, 0.2, WATER, s[0] / sum, AMINES[a], s[1] / sum));
                counters("+3 " + SHORT[a] + ", feed with amine and both bound", m, point, m.amounts("Hydrogen", 0.88, "Methane", 0.10, "Propane", 0.02, CUT, 0.2, WATER, s[0] / sum,
                        AMINES[a], 0.5 * s[1] / sum, AMINES[a] + "CarbonDioxide", 0.25 * s[1] / sum, AMINES[a] + "HydrogenSulfide", 0.25 * s[1] / sum));
            }
        }
    }

    static void counters(String label, Model m, double[] point, double[] n) {
        var r = m.tp(point[0] + KELVIN, point[1] * BAR, n);
        var d = r.diagnostics();
        long present = Arrays.stream(n).filter(v -> v > 0).count();
        out("%.0f C %.0f bar | %s | list %d, present %d | %s | kernel %d, derivative %d, flash %d, newton %d, Rachford-Rice %d", point[0], point[1], label, m.basis.size(), present,
                r.converged() ? r.classification() : r.detail(), d.kernelEvaluations(), d.derivativeEvaluations(), d.flashIterations(), d.newtonIterations(), d.rachfordRiceIterations());
    }

    // ------------------------------------------------------------------------------------------------ T4: which term

    static void t4() throws Exception {
        out("# T4: the water-amine pair. dCp: the solution's heat capacity less the mass-weighted sum of the pure liquids' (J/g/K); a real aqueous amine's is small");
        var source = catalog(null, null, Map.of());
        out("%n## T4.1 The group model itself: ln gamma of the amine at x 0.02, 0.1, 0.3 and whether ln(x gamma) falls with x (two liquids)");
        var table = source.modifiedUnifacTables().values().iterator().next();
        String[][] counts = {{"{\"CH2\":1,\"OH\":1,\"CH2NH2\":1}"}, {"{\"CH2\":3,\"OH\":2,\"CH2NH\":1}", "{\"CH2\":3,\"OH\":2,\"CH2NH2\":1}"},
                {"{\"CH2\":4,\"OH\":2,\"CH3N\":1}", "{\"CH2\":3,\"CH3\":1,\"OH\":2,\"CH2NH\":1}", "{\"CH2\":3,\"CH3\":1,\"OH\":2,\"CH2NH2\":1}"}};
        for (int a = 0; a < 3; a++) for (String text : counts[a]) {
            var map = new LinkedHashMap<String, Integer>();
            JsonParser.parseString(text).getAsJsonObject().entrySet().forEach(e -> map.put(e.getKey(), e.getValue().getAsInt()));
            var mixture = table.mixture(List.of(map, Map.of("H2O", 1)), true);
            var line = new StringBuilder(SHORT[a] + " " + text);
            for (double t : new double[] {298.15, 313.15, 353.15, 373.15, 393.15}) {
                boolean falls = false;
                double last = Double.NEGATIVE_INFINITY;
                for (int k = 1; k < 100; k++) { double v = Math.log(k / 100.0) + mixture.lnGamma(t, new double[] {k / 100.0, 1 - k / 100.0})[0]; falls |= v < last; last = v; }
                line.append(String.format(" | %.0f C %.2f %.2f %.2f%s", t - KELVIN, mixture.lnGamma(t, new double[] {0.02, 0.98})[0], mixture.lnGamma(t, new double[] {0.1, 0.9})[0], mixture.lnGamma(t, new double[] {0.3, 0.7})[0], falls ? " TWO LIQUIDS" : ""));
            }
            out("%s", line);
        }
        out("%n## T4.2 Forms of the water-amine pair on the main solutions");
        for (int a = 0; a < 3; a++) {
            form(a, "derived, ChemSep counts", catalog(null, null, Map.of()));
            for (int k = 1; k < counts[a].length; k++) form(a, "derived, counts " + counts[a][k], catalog(null, null, Map.of(AMINES[a], counts[a][k])));
            for (double kij : new double[] {0, -0.05, -0.10, -0.15, -0.20, -0.25}) form(a, String.format("library k_ij %.2f", kij), catalog(null, library(AMINES[a], kij), Map.of()));
        }
    }

    static String library(String amine, double kij) {
        return "{\"schema_version\":1,\"id\":\"icheme:amine_probe\",\"model\":\"pr78\",\"revision\":\"r1\",\"source\":\"probe\",\"pairs\":[{\"first\":\"Water\",\"second\":\"" + amine + "\",\"kij\":" + kij + "}]}";
    }

    static void form(int a, String label, MaterialCatalog source) {
        try {
            var m = new Model(source, list(AMINES[a]));
            double[] s = solution(m, AMINES[a], MAIN[a]), n = m.amounts(WATER, s[0], AMINES[a], s[1]);
            int am = m.index(AMINES[a]), w = m.index(WATER), split = 0, failed = 0;
            for (double c = 0; c <= 140; c += 20) for (int k = 1; k < 25; k++) {
                var r = m.tp(c + KELVIN, 50 * BAR, m.amounts(WATER, 1 - k / 25.0, AMINES[a], k / 25.0));
                if (!r.converged()) failed++; else if (r.phases().size() > 1) split++;
            }
            double[] water = m.amounts(WATER, 1), pure = m.amounts(AMINES[a], 1);
            double cpWater = m.heatCapacity(298.15, ATM, water), cpPure = m.heatCapacity(298.15, ATM, pure), cp = m.heatCapacity(298.15, ATM, n), f = MAIN[a] / 100;
            var line = new StringBuilder();
            for (double c : new double[] {40, 120}) {
                var b = m.bubble(c + KELVIN, n);
                line.append(String.format(" | %.0f C gamma water %.3f amine %.3f, amine %.3g Pa", c, b.y[w] * b.p / (normal(n)[w] * m.saturation(w, c + KELVIN, 1e5)), b.y[am] * b.p / (normal(n)[am] * m.saturation(am, c + KELVIN, 1000)), b.y[am] * b.p));
            }
            double[] mixed = n.clone();
            double heat = (m.liquid(298.15, ATM, mixed).enthalpy() - m.liquid(298.15, ATM, m.amounts(WATER, s[0])).enthalpy() - m.liquid(298.15, ATM, m.amounts(AMINES[a], s[1])).enthalpy()) / s[1] / 1000;
            out("%s | %s | split states %d, failed %d of 192%s | boils at 2 bar %.2f C | Cp %.3f J/g/K, pure water %.3f, pure amine %.3f, dCp %+.3f | density %.4f | heat of mixing %.1f kJ/mol amine", SHORT[a], label, split, failed, line,
                    m.boiling(2 * BAR, n) - KELVIN, cp, cpWater, cpPure, cp - (1 - f) * cpWater - f * cpPure, m.density(298.15, ATM, n) / 1000, heat);
        } catch (RuntimeException refused) { out("%s | %s | refused: %s", SHORT[a], label, refused.getMessage()); }
    }
}
