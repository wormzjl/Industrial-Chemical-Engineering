package com.wormzjl.icheme.science.reaction;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.*;

/**
 * The thermal cracking law's table (batch 2026-11-16-solute-reaction-system, T1, THERMAL_CRACKING_PLAN.md section 5): per
 * reacting cut its products, its rate, its heat and the hydrogen its products take, on a model's conserved compounds. Pure:
 * no Minecraft type, no catalog ({@code MaterialCatalog.crackingTable} builds it from the record).
 *
 * <ul>
 * <li>The <b>ladder</b> is the law's lightest liquid, where the list holds it, and every cut, by carbon number ascending. The
 * <b>reactants</b> are the cuts. A cut with no formula (a datapack cut, carbon 0) is no reactant and no rung.</li>
 * <li>A reactant of carbon number {@code n} cracks into fragments {@code j = 5 .. round(n) - 1} of weight {@code j^p}: fragment
 * {@code j} takes {@code (1 - gamma) w_j / sum w} kg and lands on the ladder (at or below the first rung on it; at or above
 * the last on it; else on the two rungs that bracket {@code j} by the lever rule on carbon number). {@code gamma} kg go to
 * the gas compounds by their shares; a gas compound the list lacks gives its share to the others in proportion, and with
 * none in the list {@code gamma} is 0. A reactant with no fragment ({@code round(n) <= 5}) has {@code gamma} 1.</li>
 * <li>What lands on the reactant or on a rung at or above its carbon number is no reaction: it is dropped, the rest is
 * divided by what is kept (the largest entry takes {@code 1 - sum of the others}, so the row sums to 1 to the bit) and the
 * rate is multiplied by {@code kept}.</li>
 * <li>Heat: {@code heat (sum_j y_j / M_j - 1 / M_c)} J per kg cracked. Hydrogen given (X5 (b)): {@code sum_j y_j w_j - w_c}
 * kg per kg cracked, {@code w} the formula's hydrogen mass fraction over carbon and hydrogen, with {@link #CARBON_MASS} and
 * {@link #HYDROGEN_MASS} (the catalog has no atomic masses).</li>
 * </ul>
 */
public final class Cracking {
    /** kg/kmol of carbon and of hydrogen: the catalog holds no atomic masses. */
    public static final double CARBON_MASS = 12.011, HYDROGEN_MASS = 1.008;
    /** The lightest fragment's carbon number. */
    public static final int FIRST_FRAGMENT = 5;

    private Cracking() {}

    /**
     * A conserved compound of a model: its id, the carbon and hydrogen atoms of its formula (0 where it has none), its molar
     * mass in kg/mol and whether it is a cut.
     */
    public record Species(String id, double carbon, double hydrogen, double molarMass, boolean cut) {
        public Species {
            Objects.requireNonNull(id);
            if (!(carbon >= 0) || Double.isInfinite(carbon)) throw new IllegalArgumentException("carbon: finite and not negative, got " + carbon);
            if (!(hydrogen >= 0) || Double.isInfinite(hydrogen)) throw new IllegalArgumentException("hydrogen: finite and not negative, got " + hydrogen);
            if (!(molarMass > 0) || Double.isInfinite(molarMass)) throw new IllegalArgumentException("molar mass: finite and above 0, got " + molarMass);
        }
        /** The formula's hydrogen mass fraction over carbon and hydrogen; 0 with neither. */
        public double hydrogenShare() {
            double c = carbon * CARBON_MASS, h = hydrogen * HYDROGEN_MASS;
            return c + h > 0 ? h / (c + h) : 0;
        }
    }

    /** The table of {@code law} on {@code species}. */
    public static Table of(Reaction.Cracking law, List<Species> species) {
        Objects.requireNonNull(law);
        var list = List.copyOf(species);
        int n = list.size();
        var ids = new HashSet<String>();
        for (var s : list) if (!ids.add(s.id())) throw new IllegalArgumentException("species: " + s.id() + " twice");
        // The ladder: the lightest liquid and the cuts with a formula, by carbon number (ties in list order).
        var ladder = new ArrayList<Integer>();
        for (int s = 0; s < n; s++) {
            var x = list.get(s);
            if (x.carbon() > 0 && (x.cut() || x.id().equals(law.lightestLiquid()))) ladder.add(s);
        }
        ladder.sort(Comparator.comparingDouble(s -> list.get(s).carbon()));
        // The gas compounds the list holds and their shares, renormalised over them.
        var gasIndex = new ArrayList<Integer>(); var gasShare = new ArrayList<Double>(); double present = 0;
        for (var g : law.gas()) for (int s = 0; s < n; s++) if (list.get(s).id().equals(g.compound())) { gasIndex.add(s); gasShare.add(g.share()); present += g.share(); }
        var reactants = new ArrayList<Integer>();
        for (int s = 0; s < n; s++) if (list.get(s).cut() && list.get(s).carbon() > 0) reactants.add(s);
        int r = reactants.size();
        var yield = new double[r][]; var kept = new double[r]; var kRef = new double[r]; var heat = new double[r]; var given = new double[r];
        for (int c = 0; c < r; c++) {
            int self = reactants.get(c); var reactant = list.get(self); double carbon = reactant.carbon();
            var y = new double[n];
            long top = Math.round(carbon);
            double weight = 0;
            for (long j = FIRST_FRAGMENT; j <= top - 1; j++) weight += DeterministicMath.pow(j, law.sizeExponent());
            double gamma = weight == 0 ? 1 : law.gasShare();
            if (gasIndex.isEmpty()) gamma = 0;
            if (weight > 0) for (long j = FIRST_FRAGMENT; j <= top - 1; j++) {
                double share = (1 - gamma) * DeterministicMath.pow(j, law.sizeExponent()) / weight;
                land(y, list, ladder, j, share);
            }
            // Every gas compound present: the record's shares as they stand (they sum to 1 within Reaction.Cracking.SHARE_SUM).
            boolean all = gasIndex.size() == law.gas().size();
            for (int g = 0; g < gasIndex.size(); g++) y[gasIndex.get(g)] += all ? gamma * gasShare.get(g) : gamma * gasShare.get(g) / present;
            // What lands on the reactant or on a rung at or above its carbon number is no reaction.
            double lost = y[self]; y[self] = 0;
            for (int s : ladder) if (s != self && list.get(s).carbon() >= carbon) { lost += y[s]; y[s] = 0; }
            double k = 1 - lost;
            if (!(k > 0)) { k = 0; Arrays.fill(y, 0); }
            else {
                int largest = -1;
                for (int s = 0; s < n; s++) { y[s] /= k; if (y[s] > 0 && (largest < 0 || y[s] > y[largest])) largest = s; }
                double others = 0;
                for (int s = 0; s < n; s++) if (s != largest) others += y[s];
                y[largest] = 1 - others;
            }
            yield[c] = y; kept[c] = k; kRef[c] = law.kRef(carbon);
            double moles = 0, hydrogen = 0;
            for (int s = 0; s < n; s++) if (y[s] != 0) { moles += y[s] / list.get(s).molarMass(); hydrogen += y[s] * list.get(s).hydrogenShare(); }
            heat[c] = k > 0 ? law.heatJoulePerMoleMade() * (moles - 1 / reactant.molarMass()) : 0;
            given[c] = k > 0 ? hydrogen - reactant.hydrogenShare() : 0;
        }
        return new Table(law, list, reactants.stream().mapToInt(Integer::intValue).toArray(), ladder.stream().mapToInt(Integer::intValue).toArray(), yield, kept, kRef, heat, given);
    }

    /** Puts {@code share} kg of fragment {@code j} on the ladder. */
    private static void land(double[] y, List<Species> list, List<Integer> ladder, long j, double share) {
        if (ladder.isEmpty()) throw new IllegalArgumentException("ladder: no rung for a fragment of " + j + " carbons");
        int first = ladder.getFirst(), last = ladder.getLast();
        if (j <= list.get(first).carbon()) { y[first] += share; return; }
        if (j >= list.get(last).carbon()) { y[last] += share; return; }
        int k = 0;
        while (list.get(ladder.get(k + 1)).carbon() <= j) k++;
        int a = ladder.get(k), b = ladder.get(k + 1);
        double ca = list.get(a).carbon(), f = (j - ca) / (list.get(b).carbon() - ca);
        y[a] += share * (1 - f); y[b] += share * f;
    }

    /** The table: per reactant (a cut, by its index in {@link #reactants}) its yields, kept share, rates, heat and hydrogen given. */
    public static final class Table {
        private final Reaction.Cracking law;
        private final List<Species> species;
        private final int[] reactants, ladder;
        private final double[][] yield;
        private final double[] kept, kRef, heat, given;

        private Table(Reaction.Cracking law, List<Species> species, int[] reactants, int[] ladder, double[][] yield, double[] kept, double[] kRef, double[] heat, double[] given) {
            this.law = law; this.species = species; this.reactants = reactants; this.ladder = ladder; this.yield = yield; this.kept = kept; this.kRef = kRef; this.heat = heat; this.given = given;
        }
        public Reaction.Cracking law() { return law; }
        public List<Species> species() { return species; }
        /** The reactants' indices in {@link #species}, in list order. */
        public int[] reactants() { return reactants.clone(); }
        /** The ladder's indices in {@link #species}, by carbon number. */
        public int[] ladder() { return ladder.clone(); }
        public int reactantCount() { return reactants.length; }
        /** Reactant {@code c}'s index in {@link #species}. */
        public int reactant(int c) { return reactants[c]; }
        /** Reactant {@code c}'s index, or -1 for a species that is no reactant. */
        public int reactantOf(String id) { for (int c = 0; c < reactants.length; c++) if (species.get(reactants[c]).id().equals(id)) return c; return -1; }
        /** kg of species {@code j} per kg of reactant {@code c} cracked. */
        public double yield(int c, int j) { return yield[c][j]; }
        /** Reactant {@code c}'s yields over {@link #species}, a copy. */
        public double[] yield(int c) { return yield[c].clone(); }
        /** The share of {@code kRef} that is reaction: what the kernel does not put back on the reactant or above. */
        public double kept(int c) { return kept[c]; }
        /** {@code kRef(n)} of reactant {@code c}, 1/s at the reference, before the scale and {@code kept}. */
        public double kRef(int c) { return kRef[c]; }
        /** The rate of reactant {@code c} at {@code kelvin}, 1/s: {@code scale kRef kept exp(-E (1/T - 1/Tref))}. */
        public double rate(int c, double kelvin) { return law.scale() * kRef[c] * kept[c] * law.arrhenius(kelvin); }
        /** J taken per kg of reactant {@code c} cracked (endothermic above 0). */
        public double heatPerKg(int c) { return heat[c]; }
        /** kg of hydrogen the products hold beyond the reactant's, per kg of reactant {@code c} cracked. */
        public double hydrogenGivenPerKg(int c) { return given[c]; }
    }
}
