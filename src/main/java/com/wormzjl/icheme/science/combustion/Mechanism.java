package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.ReactionEquilibrium;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The combustion and gasification mechanism (batch 2026-11-16-solute-reaction-system, CK-1, COMBUSTION_PLAN.md section 3):
 * the catalog's {@code kinetic} records with the species' thermochemistry of CK-0. Pure and immutable.
 *
 * <p>Its species are the gas compounds its steps name, in the order of their component ids sorted; its steps are the
 * records sorted by id, a branch of a surface step counted as a step. A step's rate is in mol/s (a gas step's per m³ times
 * the volume, a surface step's per m² times the exposed surface, in moles of carbon); see {@link #rates}.</p>
 */
public final class Mechanism {
    /** The standard pressure of the equilibrium constants, Pa. */
    public static final double STANDARD_PASCAL = 1e5;
    /** A fractional order is linear below this concentration, mol/m³, so a rate and its slope stay finite at 0. */
    public static final double ORDER_FLOOR = 1e-9;
    /** Under the root of a surface step's equilibrium pressure (a driving coefficient other than 1) a product's pressure is not below this, bar. */
    public static final double ROOT_FLOOR_BAR = 1e-12;

    /** One step: a gas step, or a surface step's branch ({@code branch} -1 for a step of one branch, else 0 or 1). */
    public record Step(String id, int branch, Reaction.Kinetic law, double[] coefficients) {
        public boolean surface() { return law.phase() == Reaction.Kinetic.Phase.SURFACE; }
        @Override public double[] coefficients() { return coefficients.clone(); }
    }

    private final List<String> species;
    private final IdealGasThermo[] thermo;
    private final Map<String, Double>[] formulas;
    private final List<Step> steps;
    private final double[][] nu;
    // Per step: its K's species (the solid first on a surface) and coefficients, its orders' species and values, its
    // reactants' and products' species and coefficients, its driving species.
    private final List<List<IdealGasThermo>> kSpecies = new ArrayList<>();
    private final double[][] kCoefficients;
    private final int[][] orderIndex; private final double[][] orderValue, orderFloor;
    private final int[][] productIndex; private final double[][] productCoefficient;
    private final int[] driving; private final double[] drivingCoefficient;
    private final IdealGasThermo[] solid;
    private final double fittedFrom;

    @SuppressWarnings("unchecked")
    private Mechanism(List<Reaction> records, MaterialCatalog catalog) {
        var ids = new TreeSet<String>();
        for (var r : records) for (var branch : ((Reaction.Kinetic) r.law()).branches()) for (var s : branch) ids.add(s.compound());
        species = List.copyOf(ids);
        thermo = new IdealGasThermo[species.size()]; formulas = new Map[species.size()];
        for (int i = 0; i < thermo.length; i++) {
            String id = species.get(i);
            thermo[i] = catalog.idealGasThermo(id).orElseThrow(() -> new IllegalArgumentException(id + ": no ideal-gas thermochemistry"));
            formulas[i] = catalog.idealGasElements(id).orElseThrow(() -> new IllegalArgumentException(id + ": no formula"));
        }
        var list = new ArrayList<Step>();
        for (var r : records) {
            var law = (Reaction.Kinetic) r.law();
            for (int b = 0; b < law.branches().size(); b++) {
                var c = new double[species.size()];
                for (var s : law.branches().get(b)) c[species.indexOf(s.compound())] = s.coefficient();
                list.add(new Step(r.id(), law.branches().size() > 1 ? b : -1, law, c));
            }
        }
        steps = List.copyOf(list);
        int m = steps.size();
        nu = new double[m][]; kCoefficients = new double[m][]; orderIndex = new int[m][]; orderValue = new double[m][]; orderFloor = new double[m][];
        productIndex = new int[m][]; productCoefficient = new double[m][]; driving = new int[m]; drivingCoefficient = new double[m]; solid = new IdealGasThermo[m];
        double fitted = Double.NEGATIVE_INFINITY;
        for (int j = 0; j < m; j++) {
            var step = steps.get(j); var law = step.law(); nu[j] = step.coefficients;
            var ks = new ArrayList<IdealGasThermo>(); var kc = new ArrayList<Double>();
            if (step.surface()) {
                solid[j] = catalog.idealGasThermo(law.solid()).orElseThrow(() -> new IllegalArgumentException(law.solid() + ": no thermochemistry"));
                ks.add(solid[j]); kc.add(-1.0);
                driving[j] = species.indexOf(law.driving()); drivingCoefficient[j] = -nu[j][driving[j]];
            } else {
                driving[j] = -1;
                fitted = Math.max(fitted, law.fittedFromKelvin());
            }
            var pi = new ArrayList<Integer>();
            for (int i = 0; i < species.size(); i++) if (nu[j][i] != 0) {
                ks.add(thermo[i]); kc.add(nu[j][i]);
                if (nu[j][i] > 0) pi.add(i);
            }
            kSpecies.add(List.copyOf(ks));
            kCoefficients[j] = kc.stream().mapToDouble(Double::doubleValue).toArray();
            productIndex[j] = pi.stream().mapToInt(Integer::intValue).toArray();
            productCoefficient[j] = new double[productIndex[j].length];
            for (int k = 0; k < productIndex[j].length; k++) productCoefficient[j][k] = nu[j][productIndex[j][k]];
            var orders = law.orders();
            orderIndex[j] = new int[orders.size()]; orderValue[j] = new double[orders.size()]; orderFloor[j] = new double[orders.size()];
            for (int k = 0; k < orders.size(); k++) {
                orderIndex[j][k] = species.indexOf(orders.get(k).compound()); orderValue[j][k] = orders.get(k).order();
                orderFloor[j][k] = power(ORDER_FLOOR, orders.get(k).order() - 1);
            }
        }
        fittedFrom = fitted;
    }

    /** The mechanism of {@code catalog}'s {@code kinetic} records (sorted by id); refused when it has none. */
    public static Mechanism of(MaterialCatalog catalog) { return of(catalog, Reaction.Kinetic.Mechanism.COMBUSTION); }

    /**
     * The mechanism of {@code catalog}'s {@code kinetic} records of the set {@code set} (sorted by id; T4: the light
     * compounds' thermal cracking steps are a set of their own, which no combustion reader sees); refused when it has none.
     */
    public static Mechanism of(MaterialCatalog catalog, Reaction.Kinetic.Mechanism set) {
        var records = catalog.reactions().stream().filter(r -> r.law() instanceof Reaction.Kinetic k && k.mechanism() == set).toList();
        if (records.isEmpty()) throw new IllegalArgumentException("the catalog has no kinetic record of the set " + set);
        return new Mechanism(records, catalog);
    }

    /** The species, component ids in sorted order. */
    public List<String> species() { return species; }
    /** Species {@code id}'s index, -1 when it is not one. */
    public int index(String id) { return species.indexOf(id); }
    public IdealGasThermo thermo(int i) { return thermo[i]; }
    /** Species {@code i}'s formula, atoms per molecule. */
    public Map<String, Double> formula(int i) { return formulas[i]; }
    /** The steps, a surface step's branch counted as a step. */
    public List<Step> steps() { return steps; }
    /** Step {@code j}'s solid's thermochemistry; null for a gas step. */
    public IdealGasThermo solid(int j) { return solid[j]; }
    /** The highest {@code fitted_from_kelvin} of the gas steps: a gas step runs below its fit below this. */
    public double fittedFromKelvin() { return fittedFrom; }

    /** Step {@code j}'s {@code ln K} at {@code kelvin}: 1 bar for each gas, the solid at unit activity. */
    public double lnK(int j, double kelvin) { return ReactionEquilibrium.lnK(kSpecies.get(j), kCoefficients[j], kelvin); }

    /** The rate evaluations of a reactor run, and whether a gas step ran below its fit (the caller's notice). */
    public static final class Tally {
        long evaluations; boolean belowFit;
        public long evaluations() { return evaluations; }
        public boolean belowFit() { return belowFit; }
    }

    /**
     * The step rates, mol/s, into {@code out} (one per step), of the species' amounts {@code amounts} (mol, or mol/s; the
     * first entries, one per species, any after them not read) beside
     * {@code inertMoles} of inert gas, at {@code kelvin} and {@code pascal}, over {@code volume} m³ and {@code surface} m²
     * of exposed carbon. A concentration is {@code max(0, n_i) / N P / (R T)}, a partial pressure {@code max(0, n_i) / N P},
     * {@code N} the amounts' sum and the inert moles.
     */
    public void rates(double[] amounts, double inertMoles, double kelvin, double pascal, double volume, double surface, double[] out, Tally tally) {
        tally.evaluations++;
        if (kelvin < fittedFrom) tally.belowFit = true;
        // The species' entries only: a reactor's state may carry its carbon used after them, which is no gas.
        double total = inertMoles;
        for (int i = 0; i < species.size(); i++) total += amounts[i];
        double perMole = pascal / (IdealGasThermo.R * kelvin) / total, barPerMole = pascal / STANDARD_PASCAL / total;
        for (int j = 0; j < steps.size(); j++) {
            var law = steps.get(j).law();
            double k = law.constant() * power(kelvin, law.temperatureExponent()) * DeterministicMath.exp(-law.activationKelvin() / kelvin);
            if (!steps.get(j).surface()) {
                double forward = 1;
                for (int o = 0; o < orderIndex[j].length; o++) forward *= order(Math.max(0, amounts[orderIndex[j][o]]) * perMole, orderValue[j][o], orderFloor[j][o]);
                double rate = forward;
                if (law.reversible()) {
                    double products = 1, change = 0;
                    for (int p = 0; p < productIndex[j].length; p++) products *= power(Math.max(0, amounts[productIndex[j][p]]) * perMole, productCoefficient[j][p]);
                    for (double v : nu[j]) change += v;
                    double kc = DeterministicMath.exp(lnK(j, kelvin)) * power(STANDARD_PASCAL / (IdealGasThermo.R * kelvin), change);
                    rate -= products / kc;
                }
                out[j] = k * rate * volume;
            } else {
                double p = Math.max(0, amounts[driving[j]]) * barPerMole, equilibrium = 0;
                if (law.reversible()) {
                    double products = 1; boolean root = drivingCoefficient[j] != 1;
                    for (int q = 0; q < productIndex[j].length; q++) {
                        double pq = Math.max(0, amounts[productIndex[j][q]]) * barPerMole;
                        products *= power(root ? Math.max(pq, ROOT_FLOOR_BAR) : pq, productCoefficient[j][q]);
                    }
                    double x = products / DeterministicMath.exp(lnK(j, kelvin));
                    equilibrium = !root ? x : drivingCoefficient[j] == 2 ? Math.sqrt(x) : DeterministicMath.pow(x, 1 / drivingCoefficient[j]);
                }
                double rate = k * Math.max(0, p - equilibrium) * surface;
                int branch = steps.get(j).branch();
                if (branch >= 0) {
                    double b = law.branchConstant() * DeterministicMath.exp(-law.branchKelvin() / kelvin), first = b / (1 + b);
                    rate *= branch == 0 ? first : 1 - first;
                }
                out[j] = rate;
            }
        }
    }

    /**
     * The gas steps' rates into {@code rates}, as {@link #rates} gives them, and their slopes by the amounts
     * {@code slopes[j][i] = d r_j / d n_i} (1/s, the first entries of each row, one per species) at the fixed {@code volume}:
     * {@code r_j = k_j (F_j - B_j) V}, {@code F_j} the orders' product and {@code B_j} the products' over {@code K_c} (0 for an
     * irreversible step). A concentration {@code c_s = max(0, n_s) P / (R T N)} moves with its own amount and with the total
     * {@code N}: {@code d c_s / d n_i = P / (R T N) (delta_si - max(0, n_s) / N)}. The slope of {@code max(0, n)} is taken as 1
     * at and below 0 (the right-hand slope: a trial state rounds an amount to just below 0, and no solution holds one below
     * 0). A surface step is refused: the cracking plug, the one caller, has none.
     */
    public void slopes(double[] amounts, double inertMoles, double kelvin, double pascal, double volume, double[] rates, double[][] slopes) {
        for (var step : steps) if (step.surface()) throw new IllegalStateException("no slopes of the surface step " + step.id());
        rates(amounts, inertMoles, kelvin, pascal, volume, 0, rates, new Tally());
        int n = species.size();
        double total = inertMoles;
        for (int i = 0; i < n; i++) total += amounts[i];
        double perMole = pascal / (IdealGasThermo.R * kelvin) / total;
        // Per species, d (F_j - B_j) / d c_s.
        double[] own = new double[n];
        for (int j = 0; j < steps.size(); j++) {
            var law = steps.get(j).law();
            double k = law.constant() * power(kelvin, law.temperatureExponent()) * DeterministicMath.exp(-law.activationKelvin() / kelvin);
            java.util.Arrays.fill(own, 0);
            int orders = orderIndex[j].length;
            for (int o = 0; o < orders; o++) {
                double d = orderSlope(Math.max(0, amounts[orderIndex[j][o]]) * perMole, orderValue[j][o], orderFloor[j][o]);
                for (int q = 0; q < orders; q++) if (q != o) d *= order(Math.max(0, amounts[orderIndex[j][q]]) * perMole, orderValue[j][q], orderFloor[j][q]);
                own[orderIndex[j][o]] += d;
            }
            if (law.reversible()) {
                double change = 0;
                for (double v : nu[j]) change += v;
                double kc = DeterministicMath.exp(lnK(j, kelvin)) * power(STANDARD_PASCAL / (IdealGasThermo.R * kelvin), change);
                int products = productIndex[j].length;
                for (int p = 0; p < products; p++) {
                    double a = productCoefficient[j][p], d = a * power(Math.max(0, amounts[productIndex[j][p]]) * perMole, a - 1);
                    for (int q = 0; q < products; q++) if (q != p) d *= power(Math.max(0, amounts[productIndex[j][q]]) * perMole, productCoefficient[j][q]);
                    own[productIndex[j][p]] -= d / kc;
                }
            }
            // d (F - B) / d n_i = P / (R T N) (own_i - sum_s own_s max(0, n_s) / N): every species moves N.
            double shared = 0;
            for (int s = 0; s < n; s++) shared += own[s] * Math.max(0, amounts[s]);
            for (int i = 0; i < n; i++) slopes[j][i] = k * volume * perMole * (own[i] - shared / total);
        }
    }

    /** {@code c^a}, linear below {@link #ORDER_FLOOR} ({@code floor} = {@code ORDER_FLOOR^(a - 1)}); 0 at and below 0. */
    private static double order(double c, double a, double floor) {
        if (c <= 0) return 0;
        if (c < ORDER_FLOOR) return c * floor;
        return a == 1 ? c : DeterministicMath.pow(c, a);
    }
    /** {@link #order}'s slope by {@code c}: {@code floor} below {@link #ORDER_FLOOR} (at 0 the right-hand slope), else {@code a c^(a - 1)}. */
    private static double orderSlope(double c, double a, double floor) {
        if (c < ORDER_FLOOR) return floor;
        return a == 1 ? 1 : a * power(c, a - 1);
    }
    /** {@code x^a}: by products for a whole {@code a}, else {@link DeterministicMath#pow}. */
    static double power(double x, double a) {
        if (a == 0) return 1;
        if (a == Math.rint(a) && Math.abs(a) <= 8) {
            double r = 1; for (int k = 0; k < Math.abs(a); k++) r *= x;
            return a > 0 ? r : 1 / r;
        }
        return DeterministicMath.pow(x, a);
    }

    /** The change of the species per unit of each step: {@code nu[step][species]}. */
    double[][] stoichiometry() { return nu; }
}
