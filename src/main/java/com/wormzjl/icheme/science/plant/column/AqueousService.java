package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What stands between the network's streams and a column whose liquid is water with a chemistry of its own (batch
 * 2026-12-25-amine-absorption): a column's axis carries apparent components, all of each gas in all its forms. Where the network
 * keeps what the liquid holds of a gas is each kind's own: in bound compounds of an amine ({@link SolventService}), or as ions, which are
 * tags without moles ({@link SourWaterService}). One instance reads one list of compounds.
 */
public abstract sealed class AqueousService permits SolventService, SourWaterService {
    /** Kg per mole of water. */
    static final double WATER_KILOGRAMS = .0180153;

    final int size, water;

    AqueousService(int size, int water) {
        this.size = size;
        this.water = water;
    }

    /** The service on {@code axis} of a column's request, which runs on water trays. */
    public static AqueousService of(V3ColumnInput input, List<String> axis) {
        return named(amineOf(input), axis);
    }

    /** The amine a request on water trays feeds, or null. */
    public static @Nullable String amineOf(V3ColumnInput input) {
        List<String> axis = input.componentBasis().componentIds();
        double[] feed = input.feedComponentMolarFlowsMolPerSecond();
        String found = null;
        double most = SolventService.holdsAmine(axis, feed) ? 0 : Double.POSITIVE_INFINITY;
        for (String id : V3Chemistry.AMINES) {
            int i = axis.indexOf(id);
            if (i >= 0 && feed[i] > most) {
                most = feed[i];
                found = id;
            }
        }
        return found;
    }

    /** The service of amine {@code amineId}, or of sour water where that is null or empty: how a table's saved state names it. */
    public static AqueousService named(@Nullable String amineId, List<String> axis) {
        return amineId == null || amineId.isEmpty() ? new SourWaterService(axis) : new SolventService(amineId, axis);
    }

    /** The service of {@code design}'s kind that fits {@code feed}, moles on {@code axis}. @throws IllegalArgumentException the refusal a column shows for a feed that fits none */
    static AqueousService serving(V3ColumnInput design, List<String> axis, double[] feed) {
        if (amineOf(design) != null) return new SolventService(SolventService.amineOf(axis, feed), axis);
        SourWaterService.require(axis, feed);
        return new SourWaterService(axis);
    }

    static int place(List<String> axis, String id) {
        int i = axis.indexOf(id);
        if (i < 0) throw new IllegalArgumentException("A column's water service needs " + id + " among the compounds");
        return i;
    }

    /** This service on another list. */
    public final AqueousService on(List<String> axis) {
        return named(amineId(), axis);
    }

    /** The amine it reads; null for sour water. */
    public abstract @Nullable String amineId();

    /** Why its column takes no side draws, as a player reads it. */
    abstract String noDraws();

    /** What a player reads of a sump that does not boil: the heat, and the liquid it leaves cold. */
    abstract String unboiled();

    /** The heat a condenser's departure is a share of, as a player reads it. */
    abstract String heat();

    /** Whether its column takes live steam into the sump, whose water leaves with its own. */
    abstract boolean takesSteam();

    /** The chemistry its column solves with {@code anion} and {@code cation} mol of strong charge per {@link #basis}. */
    abstract V3Chemistry chemistry(double anion, double cation);

    /** What strong ions are counted per, in {@code moles}: the moles of an amine, free or bound, or a sour water's kg of water. */
    public abstract double basis(double[] moles);

    /** The share of its capacity a clean column keeps, whose water foams by what it is. */
    abstract double cleanFactor();

    /** Whether what its water holds beside its gases foams it further. */
    abstract boolean foamsByDirt();

    /** {@code moles} as a column's axis counts them: each gas whole. */
    public abstract double[] apparent(double[] moles);

    /** The liquid of apparent amounts {@code apparent} at {@code kelvin} in the network's compounds, with {@code anion} per {@link #basis}; gas stays molecular where the law does not settle. */
    public final double[] network(double[] apparent, double kelvin, double anion) {
        return network(apparent, kelvin, anion, new double[2]);
    }

    /** The same, with the shares {@code otherwise} where the law does not settle. */
    abstract double[] network(double[] apparent, double kelvin, double anion, double[] otherwise);

    /** The shares of the carbon dioxide and of the hydrogen sulfide of a liquid that stand in bound compounds; null where the law does not settle. */
    abstract double @Nullable [] shares(double[] apparent, double kelvin, double anion);

    /** The same of {@code moles} as the network carries them. */
    abstract double[] arrived(double[] moles);

    /** Binds the shares {@code c} and {@code s} of {@code moles}' two gases, in place. */
    abstract void bind(double[] moles, double c, double s);

    /** Whether the network keeps what its water holds of a gas as ions, which its table then has ({@link SplitTable.Solvent.Ions}). */
    boolean ionises() {
        return false;
    }

    /** The temperature, K, under which an off gas of {@code moles} on {@code axis} at {@code pascal} drops a salt; 0 for one that drops none. */
    double salt(List<String> axis, double[] moles, double pascal) {
        return 0;
    }

    /** Whether {@code c} is the liquid itself, which no flash calls an oil. */
    abstract boolean solvent(int c);

    /** Whether {@code held} holds the parts of the bound compound at {@code c}; false for any other compound. */
    abstract boolean partsHeld(int c, boolean[] held);

    /** Which of {@code axis} its column's model does not take: a trace of one goes the way of {@link #follows}. */
    public abstract boolean[] others(List<String> axis);

    /** The place of the compound those traces follow. */
    abstract int follows();

    /** The compounds of {@code axis} a feed brings: those of {@code feed} above 0 and the service's own. */
    abstract List<String> carried(List<String> axis, double[] feed);

    /** The compounds of {@code feed} above 0, water left out, after {@code own}. */
    static List<String> carried(List<String> own, List<String> axis, double[] feed) {
        var out = new ArrayList<>(own);
        for (int i = 0; i < feed.length; i++) if (feed[i] > 0 && !axis.get(i).equals(SplitTable.WATER) && !out.contains(axis.get(i))) out.add(axis.get(i));
        return out;
    }

    /** Mol of a strong acid's anion per {@link #basis} in a feed of {@code moles} with {@code held} tags of {@code plan}; 0 without either. */
    public final double strongAnion(@Nullable AqueousPlan plan, double[] moles, @Nullable TagSet held) {
        double salts = 0;
        if (plan != null && held != null) {
            for (int m : plan.tagged()) if (plan.strong(m)) salts += held.total(plan.tag(m)) / plan.molarMass(m);
            for (int i = 0; i < plan.strongIons(); i++) if (plan.strongCharge(i) < 0) salts += held.total(plan.strongTag(i)) / plan.strongMolarMass(i);
        }
        double n = basis(moles);
        return n > 0 && salts > 0 ? salts / n : 0;
    }

    /** Mol of caustic's cation the same way: 0 for an amine, whose strong acid salts it has taken before ({@code caustic_in_water}). */
    public double strongCation(@Nullable AqueousPlan plan, double[] moles, @Nullable TagSet held) {
        return 0;
    }

    /**
     * What stays dissolved in the bottoms of a column that boils its liquid, kg per tag, taken out of {@code pooled} ({@code [tag][carrier]},
     * water last): a strong acid whole, on whatever it came, and what else the water holds (degraded amine, neutral salts) but a weak
     * acid's or base's ion, which {@link TopSplit} strips. It stands in the bottoms' water.
     */
    public static double[] salts(TagModel tags, double[][] pooled) {
        return salts(tags, pooled, false);
    }

    /** The same with a weak acid's or base's ion among it: an absorber strips none, and of a sour water only the debt of one is left. */
    public static double[] dissolved(TagModel tags, double[][] pooled) {
        return salts(tags, pooled, true);
    }

    private static double[] salts(TagModel tags, double[][] pooled, boolean weak) {
        double[] salts = new double[tags.tagCount()];
        var volatiles = new HashSet<Integer>();
        var plan = tags.aqueous();
        if (plan != null) for (int m : plan.tagged()) {
            int tag = plan.tag(m);
            if (!plan.strong(m) && !weak) {
                volatiles.add(tag);
                continue;
            }
            salts[tag] = Arrays.stream(pooled[tag]).sum();
            Arrays.fill(pooled[tag], 0);
        }
        for (int t = 0; t < salts.length; t++) {
            int water = pooled[t].length - 1;
            if (tags.tags().get(t).tagClass() != TagKind.TagClass.DISSOLVED || tags.accountAt(t) || volatiles.contains(t)) continue;
            salts[t] += pooled[t][water];
            pooled[t][water] = 0;
        }
        return salts;
    }
}
