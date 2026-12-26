package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.BoundGas;
import com.wormzjl.icheme.science.solute.SpeciationPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Amine solvent between the network and a column (package C6 of batch 2026-12-25-amine-absorption): the network's streams carry
 * the acid gas an amine holds as two bound compounds of that amine, a column's axis carries apparent components only (water, the
 * amine, all of the carbon dioxide, all of the hydrogen sulfide). One instance reads one amine on one list of compounds.
 *
 * <p>{@link #apparent} takes each bound compound apart into one amine and one gas; {@link #network} puts a liquid together again
 * by the law ({@link BoundGas}); {@link #bind} does it with shares a solved table holds. A bound compound's molar mass is the sum
 * of its parts', so every conversion keeps the mass, the amine, the carbon dioxide and the hydrogen sulfide. The heat of absorption
 * stands in the bound compounds' own enthalpies.</p>
 *
 * <p>One amine: a solvent that holds a second one above {@link #SECOND_AMINE} of the first is refused, since the law reads no blend.</p>
 */
public class SolventService {
    /** The gases an amine binds, by their ids. */
    public static final String CARBON_DIOXIDE = "CarbonDioxide", HYDROGEN_SULFIDE = "HydrogenSulfide";
    /** The least share of a feed's moles that is a solvent's amine, or its water. */
    public static final double LEAST_AMINE = 1e-3;
    /** The most a second amine may be of the first, mole per mole. */
    public static final double SECOND_AMINE = 1e-3;

    private final String amineId;
    private final AmineLaw.Amine law;
    private final int size, water, amine, carbon, sulfur, boundCarbon, boundSulfur;

    /** @throws IllegalArgumentException where {@code axis} lacks water, the amine, a gas or a bound compound */
    public SolventService(String amineId, List<String> axis) {
        this.amineId = Objects.requireNonNull(amineId, "amineId");
        law = BoundGas.amine(amineId);
        if (law == null) throw new IllegalArgumentException("Amine service knows no amine " + amineId);
        size = axis.size();
        water = place(axis, SplitTable.WATER);
        amine = place(axis, amineId);
        carbon = place(axis, CARBON_DIOXIDE);
        sulfur = place(axis, HYDROGEN_SULFIDE);
        boundCarbon = place(axis, V3Chemistry.boundCarbonDioxide(amineId));
        boundSulfur = place(axis, V3Chemistry.boundHydrogenSulfide(amineId));
    }

    private static int place(List<String> axis, String id) {
        int i = axis.indexOf(id);
        if (i < 0) throw new IllegalArgumentException("Amine service needs " + id + " among the compounds");
        return i;
    }

    /** The compounds of amine {@code amineId}'s service, water left out: the amine, the two gases and the two bound compounds. */
    public static List<String> compounds(String amineId) {
        return List.of(amineId, CARBON_DIOXIDE, HYDROGEN_SULFIDE, V3Chemistry.boundCarbonDioxide(amineId), V3Chemistry.boundHydrogenSulfide(amineId));
    }

    /**
     * The amine of a feed, free and bound: the largest.
     *
     * @throws IllegalArgumentException the refusal a column shows: a feed without amine or water, or with a second amine
     */
    public static String amineOf(List<String> axis, double[] feed) {
        double total = 0, first = 0, second = 0;
        for (double n : feed) total += n;
        String found = null, other = null;
        for (String id : V3Chemistry.AMINES) {
            double n = 0;
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) {
                int i = axis.indexOf(held);
                if (i >= 0) n += feed[i];
            }
            if (n > first) {
                second = first;
                other = found;
                first = n;
                found = id;
            } else if (n > second) {
                second = n;
                other = id;
            }
        }
        if (!(first > LEAST_AMINE * total)) throw new IllegalArgumentException("The column is set to amine solvent; its feed holds no amine");
        int water = axis.indexOf(SplitTable.WATER);
        if (water < 0 || !(feed[water] > LEAST_AMINE * total)) throw new IllegalArgumentException("The column is set to amine solvent; its feed holds no water");
        if (second > SECOND_AMINE * first)
            throw new IllegalArgumentException("The column's solvent holds two amines, " + found + " and " + other + "; it runs on one");
        return found;
    }

    /** The note of a column in hydrocarbon service whose feed holds more than {@link #LEAST_AMINE} of an amine: its solve releases no bound gas. */
    static final String UNSERVED = "Warning: the feed holds amine solvent; a column in hydrocarbon service releases no bound gas";

    /** Whether {@code feed} holds a solvent's worth of any amine, free or bound. */
    static boolean holdsAmine(List<String> axis, double[] feed) {
        double total = 0, amine = 0;
        for (double n : feed) total += n;
        for (String id : V3Chemistry.AMINES)
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) {
                int i = axis.indexOf(held);
                if (i >= 0) amine += feed[i];
            }
        return amine > LEAST_AMINE * total;
    }

    /** The amine this service reads. */
    public String amineId() {
        return amineId;
    }

    /** Which of {@code axis} are other amines and their bound compounds: a trace of one is carried as the solvent's own amine, down the column. */
    boolean[] others(List<String> axis) {
        boolean[] out = new boolean[axis.size()];
        for (String id : V3Chemistry.AMINES) {
            if (id.equals(amineId)) continue;
            for (String held : List.of(id, V3Chemistry.boundCarbonDioxide(id), V3Chemistry.boundHydrogenSulfide(id))) if (axis.contains(held)) out[axis.indexOf(held)] = true;
        }
        return out;
    }

    /** The place of the amine. */
    public int amine() {
        return amine;
    }

    /** Whether {@code c} is the solvent itself: water, the amine or a bound compound. */
    boolean solvent(int c) {
        return c == water || c == amine || c == boundCarbon || c == boundSulfur;
    }

    /** Whether {@code held} holds the parts of the bound compound at {@code c}; false for any other compound. */
    boolean partsHeld(int c, boolean[] held) {
        return held[amine] && (c == boundCarbon && held[carbon] || c == boundSulfur && held[sulfur]);
    }

    /** The shares of the carbon dioxide and of the hydrogen sulfide of {@code moles}, as the network carries them, that are bound. */
    double[] arrived(double[] moles) {
        double c = moles[boundCarbon] + moles[carbon], s = moles[boundSulfur] + moles[sulfur];
        return new double[] {c > 0 ? moles[boundCarbon] / c : 0, s > 0 ? moles[boundSulfur] / s : 0};
    }

    /** {@code moles} with each bound compound as one amine and one gas. */
    public double[] apparent(double[] moles) {
        if (moles.length != size) throw new IllegalArgumentException("Moles on the service's list");
        double[] out = moles.clone();
        double c = out[boundCarbon], s = out[boundSulfur];
        out[amine] += c + s;
        out[carbon] += c;
        out[sulfur] += s;
        out[boundCarbon] = 0;
        out[boundSulfur] = 0;
        return out;
    }

    /** The liquid of apparent amounts {@code apparent} at {@code kelvin} as the network carries it, with {@code anionPerAmine} mol of a strong acid's anion per mol of amine; its gas stays molecular where the law does not settle. */
    public double[] network(double[] apparent, double kelvin, double anionPerAmine) {
        return network(apparent, kelvin, anionPerAmine, new double[2]);
    }

    /** The same, with the shares {@code otherwise} where the law does not settle. */
    double[] network(double[] apparent, double kelvin, double anionPerAmine, double[] otherwise) {
        double[] share = shares(apparent, kelvin, anionPerAmine), out = apparent.clone();
        if (share == null) share = otherwise;
        bind(out, share[0], share[1]);
        return out;
    }

    /** The shares of the carbon dioxide and of the hydrogen sulfide of a liquid of apparent amounts {@code apparent} that its amine binds; null where the law does not settle. */
    @Nullable double[] shares(double[] apparent, double kelvin, double anionPerAmine) {
        double a = apparent[amine], c = apparent[carbon], s = apparent[sulfur];
        if (!(a > 0) || !(apparent[water] > 0) || !(c > 0 || s > 0)) return new double[2];
        var split = BoundGas.split(law, kelvin, apparent[water], a, c, s, anionPerAmine * a);
        if (!split.settled()) return null;
        return new double[] {c > 0 ? Math.min(1, split.boundCarbonDioxide() / c) : 0, s > 0 ? Math.min(1, split.boundHydrogenSulfide() / s) : 0};
    }

    /** Binds the shares {@code c} and {@code s} of {@code moles}' gases to its amine, in place, never more than the amine there is. */
    void bind(double[] moles, double c, double s) {
        double nc = c * moles[carbon], ns = s * moles[sulfur], both = nc + ns;
        if (!(both > 0)) return;
        if (both > moles[amine]) {
            double fit = moles[amine] / both;
            nc *= fit;
            ns *= fit;
        }
        moles[boundCarbon] += nc;
        moles[boundSulfur] += ns;
        moles[carbon] = Math.max(0, moles[carbon] - nc);
        moles[sulfur] = Math.max(0, moles[sulfur] - ns);
        moles[amine] = Math.max(0, moles[amine] - nc - ns);
    }

    /** {@code plan} without its strong acids, null where no other is left: in an amine solvent a strong acid is the amine's salt and never leaves as its gas. */
    public static @Nullable SpeciationPlan weak(SpeciationPlan plan) {
        var weak = plan.entries().stream().filter(e -> !e.law().strong()).toList();
        return weak.isEmpty() ? null : new SpeciationPlan(weak, plan.water(), plan.caustic(), plan.causticMolarMass(), plan.waterComponent());
    }

    /** The compounds of {@code axis} a feed in amine service brings: those of {@code feed} above 0 and the amine's own. */
    static List<String> carried(List<String> axis, double[] feed, String amineId) {
        var out = new ArrayList<>(compounds(amineId));
        for (int i = 0; i < feed.length; i++) if (feed[i] > 0 && !axis.get(i).equals(SplitTable.WATER) && !out.contains(axis.get(i))) out.add(axis.get(i));
        return out;
    }
}
