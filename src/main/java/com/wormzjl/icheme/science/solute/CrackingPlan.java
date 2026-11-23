package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.reaction.Cracking;
import java.util.ArrayList;
import java.util.List;

/**
 * A model's cracking plan (batch 2026-11-16-solute-reaction-system, THERMAL_CRACKING_PLAN.md 5 and 7, T2): the thermal
 * cracking law's table ({@link Cracking.Table}, on the whole package's species) mapped onto one model's conserved list by
 * compound id, and the tags the law reads. Pure: no Minecraft type. Null on an axis without the tag {@code cracked} or a
 * catalog without the law.
 *
 * <ul>
 * <li>Per carrier {@code c} of the model: its reactant index in the table ({@link #reactant}, -1 for none), its products on
 * the model ({@link #products}, {@link #yields}: kg per kg cracked, the row of the table where the model lists the product),
 * and whether the model lists every product of its row ({@link #ready}): a carrier that is not ready keeps its
 * {@code cracked} as a tag until its island grows them (the island's list, {@code IslandSets}).</li>
 * <li>Where the axis holds {@code sulfur}, a carrier is ready only where the model lists hydrogen sulfide too: the sulfur
 * of the gas products and n-pentane (the products that carry no sulfur) becomes it ({@link #apply}).</li>
 * <li>{@link #spent}: the tags whose mass is not the cut's reacting oil (plan 5.1): {@code asphaltenes}, {@code resins},
 * {@code asphaltene_cores}, {@code coke_fines}, and (T3 stage 2) {@code cracked_paid}, those the axis holds. {@code cracked}
 * itself is the last.</li>
 * <li>{@link #paid} (T3 stage 2): the tag {@code cracked_paid}, what a hot coil cracked and whose heat its pipe took. Every
 * reader of {@code cracked}'s mass counts it too ({@link #due}, {@link #apply}); only {@code cracked} takes heat in the
 * exchange.</li>
 * </ul>
 */
public final class CrackingPlan {
    /** A vessel's {@code cracked} over its carriers above this share of its liquid's mass turns into products (owner's X3). */
    public static final double FLAG = 1e-3;
    /** kg/mol of sulfur: the sulfur of the gas products becomes hydrogen sulfide, one mole per mole of sulfur. */
    public static final double SULFUR_MOLAR_MASS = 0.032065;
    /** The tags of plan 5.1 whose mass does not crack, by id. */
    public static final List<String> SPENT = List.of("asphaltenes", "resins", "asphaltene_cores", "coke_fines");
    /** The paid tag's id (T3 stage 2). */
    public static final String PAID = "cracked_paid";
    /** The hydrogen sulfide's compound id. */
    public static final String HYDROGEN_SULFIDE = "HydrogenSulfide";

    private final Cracking.Table table;
    private final int cracked, paid, given, sulfur, hydrogenSulfide;
    private final int[] spent, reactant;
    private final int[][] products;
    private final double[][] yields;
    private final boolean[] ready;
    private final double[] heat, hydrogen;
    /** T4: the light compounds' gas steps on the same model, null without them. */
    private final LightCrackingPlan light;

    private CrackingPlan(Cracking.Table table, int cracked, int paid, int given, int sulfur, int hydrogenSulfide, int[] spent, int[] reactant, int[][] products, double[][] yields,
                         boolean[] ready, double[] heat, double[] hydrogen) {
        this(table, cracked, paid, given, sulfur, hydrogenSulfide, spent, reactant, products, yields, ready, heat, hydrogen, null);
    }
    private CrackingPlan(Cracking.Table table, int cracked, int paid, int given, int sulfur, int hydrogenSulfide, int[] spent, int[] reactant, int[][] products, double[][] yields,
                         boolean[] ready, double[] heat, double[] hydrogen, LightCrackingPlan light) {
        this.table = table; this.cracked = cracked; this.paid = paid; this.given = given; this.sulfur = sulfur; this.hydrogenSulfide = hydrogenSulfide; this.spent = spent; this.reactant = reactant;
        this.products = products; this.yields = yields; this.ready = ready; this.heat = heat; this.hydrogen = hydrogen; this.light = light;
    }

    /** T4: {@code plan} with the light compounds' steps {@code light}; null where {@code plan} is null. */
    public static CrackingPlan withLight(CrackingPlan plan, LightCrackingPlan light) {
        if (plan == null) return null;
        return new CrackingPlan(plan.table, plan.cracked, plan.paid, plan.given, plan.sulfur, plan.hydrogenSulfide, plan.spent, plan.reactant, plan.products, plan.yields,
                plan.ready, plan.heat, plan.hydrogen, light);
    }
    /** T4: the light compounds' gas steps on this model ({@link LightCrackingPlan}), null without them. */
    public LightCrackingPlan light() { return light; }

    /**
     * The plan of {@code table} on a model's list {@code components} (its compounds, then the water) and tag axis {@code tags}:
     * null without a table or without the tag {@code cracked} on the axis. {@code hydrogen_given} and {@code cracked_paid} are
     * -1 where the axis lacks them.
     */
    public static CrackingPlan of(Cracking.Table table, List<String> components, List<TagKind> tags) {
        if (table == null) return null;
        int cracked = index(tags, "cracked");
        if (cracked < 0) return null;
        int given = index(tags, "hydrogen_given"), sulfur = index(tags, "sulfur"), paid = index(tags, PAID);
        var spent = new ArrayList<Integer>();
        for (var id : SPENT) { int t = index(tags, id); if (t >= 0) spent.add(t); }
        if (paid >= 0) spent.add(paid);
        int n = components.size(), hs = components.indexOf(HYDROGEN_SULFIDE);
        var species = table.species();
        var at = new int[species.size()];
        for (int j = 0; j < at.length; j++) at[j] = components.indexOf(species.get(j).id());
        var reactant = new int[n]; var products = new int[n][]; var yields = new double[n][]; var ready = new boolean[n]; var heat = new double[n]; var hydrogen = new double[n];
        for (int c = 0; c < n; c++) {
            int r = c < n - 1 ? table.reactantOf(components.get(c)) : -1;
            reactant[c] = r;
            if (r < 0 || !(table.kept(r) > 0)) { reactant[c] = -1; products[c] = new int[0]; yields[c] = new double[0]; continue; }
            var row = table.yield(r);
            var p = new ArrayList<Integer>(); var y = new ArrayList<Double>(); boolean all = sulfur < 0 || hs >= 0;
            for (int j = 0; j < row.length; j++) {
                if (row[j] == 0) continue;
                if (at[j] < 0) { all = false; continue; }
                p.add(at[j]); y.add(row[j]);
            }
            products[c] = p.stream().mapToInt(Integer::intValue).toArray();
            yields[c] = y.stream().mapToDouble(Double::doubleValue).toArray();
            ready[c] = all;
            heat[c] = table.heatPerKg(r); hydrogen[c] = table.hydrogenGivenPerKg(r);
        }
        return new CrackingPlan(table, cracked, paid, given, sulfur, hs, spent.stream().mapToInt(Integer::intValue).toArray(), reactant, products, yields, ready, heat, hydrogen);
    }

    private static int index(List<TagKind> tags, String id) {
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) return t;
        return -1;
    }

    /** The law's table, on the whole package's species. */
    public Cracking.Table table() { return table; }
    /** The tag {@code cracked}'s index on the axis. */
    public int cracked() { return cracked; }
    /** The tag {@code cracked_paid}'s index on the axis (T3 stage 2), -1 for none. */
    public int paid() { return paid; }
    /** Carrier {@code c}'s cracked mass on {@code held}, kg: {@code cracked} and {@code cracked_paid} (T3 stage 2). */
    public double crackedOn(TagSet held, int c) { return held.get(cracked, c) + (paid >= 0 ? held.get(paid, c) : 0); }
    /** The tag {@code hydrogen_given}'s index on the axis, -1 for none. */
    public int given() { return given; }
    /** The tag {@code sulfur}'s index on the axis, -1 for none. */
    public int sulfur() { return sulfur; }
    /** Hydrogen sulfide's index on the model, -1 where it does not list it. */
    public int hydrogenSulfide() { return hydrogenSulfide; }
    /** The spent tags' indices on the axis (plan 5.1; {@code cracked_paid} the last where the axis holds it), a copy. */
    public int[] spent() { return spent.clone(); }
    /** Carrier {@code c}'s reactant index in the table, -1 for a carrier that does not crack. */
    public int reactant(int c) { return reactant[c]; }
    /** Carrier {@code c}'s products on the model, a copy. */
    public int[] products(int c) { return products[c].clone(); }
    /** Carrier {@code c}'s yields, kg per kg cracked, by {@link #products}, a copy. */
    public double[] yields(int c) { return yields[c].clone(); }
    /** Whether the model lists every product of carrier {@code c}'s row (and hydrogen sulfide where the axis holds sulfur). */
    public boolean ready(int c) { return ready[c]; }
    /** J taken per kg of carrier {@code c} cracked. */
    public double heatPerKg(int c) { return heat[c]; }
    /** kg of hydrogen given per kg of carrier {@code c} cracked. */
    public double hydrogenGivenPerKg(int c) { return hydrogen[c]; }
    /** The rate of carrier {@code c} at {@code kelvin}, 1/s ({@link Cracking.Table#rate}); 0 for a carrier that does not crack. */
    public double rate(int c, double kelvin) { return reactant[c] < 0 ? 0 : table.rate(reactant[c], kelvin); }
    /** The carrier count. */
    public int carriers() { return reactant.length; }

    /**
     * The cracked mass of a stock, kg: {@code cracked} and {@code cracked_paid} over its ready carriers, each carrier's at most
     * its mass; the base of the exchange's flag ({@link #FLAG}).
     */
    public double due(double[] moles, double[] molarMass, TagSet held) {
        if (held == null) return 0;
        double sum = 0;
        for (int c = 0; c < reactant.length; c++) {
            if (!ready[c]) continue;
            double on = crackedOn(held, c);
            if (on > 0) sum += Math.min(on, moles[c] * molarMass[c]);
        }
        return sum;
    }

    /**
     * What turning a stock's {@code cracked} into products does (plan 7.2): {@code moles} after, its tags {@code kg} after
     * ({@code [tag][carrier]}), the heat it takes ({@code heat}, J), the mass cracked ({@code crackedKg}) and the hydrogen
     * sulfide made ({@code hydrogenSulfideMoles}).
     */
    public record Applied(double[] moles, double[][] kg, double heat, double crackedKg, double hydrogenSulfideMoles) {}

    /**
     * The exchange of a stock holding {@code moles} (mol, the model's list) and tags {@code kg} ({@code [tag][carrier]}, not
     * changed), {@code molarMass} kg/mol, on {@code axis}: per ready carrier {@code c} with {@code cracked} or
     * {@code cracked_paid} above 0, the mass {@code x = min(cracked_c + paid_c, moles_c M_c)} cracks, {@code cracked} first:
     * <ul>
     * <li>{@code c} loses {@code x / M_c} moles (all of them where {@code x} is its mass); each product {@code j} of its row
     * gains {@code x y_cj / M_j}; mass is exact as the row sums to 1;</li>
     * <li>{@code cracked} on {@code c} loses {@code x_u = min(cracked_c, x)} and {@code cracked_paid} the rest; the heat is
     * {@code x_u heatPerKg(c)}, the paid part's taken by its coil's pipe already (T3 stage 2); {@code hydrogen_given} on
     * {@code c} gains {@code x hydrogenGivenPerKg(c)};</li>
     * <li>each bound tag on {@code c} that is no account and not {@code cracked} has a share {@code kg x / m_c} in the mass
     * that cracked: what lands on a product that carries the tag goes there in proportion to the mass it gets; of
     * {@code sulfur}, the share of the products that do not carry it becomes hydrogen sulfide, {@code kg / 0.032065} mol,
     * its mass taken from those products in proportion to their yields; of any other tag, that share stays on {@code c}
     * (plan 5.6);</li>
     * <li>dissolved and acid-gas tags and the accounts stay on {@code c}.</li>
     * </ul>
     * Products do not crack again inside one exchange. Null where nothing cracks.
     */
    public Applied apply(double[] moles, double[][] kg, double[] molarMass, TagModel axis) {
        double[] after = null; double[][] tags = null; double heat = 0, mass = 0, h2s = 0;
        int count = axis.tagCount();
        for (int c = 0; c < reactant.length; c++) {
            if (!ready[c]) continue;
            double unpaid = kg[cracked][c], on = unpaid + (paid >= 0 ? kg[paid][c] : 0);
            if (!(on > 0)) continue;
            double m = moles[c] * molarMass[c], x = Math.min(on, m);
            if (!(x > 0)) continue;
            if (after == null) { after = moles.clone(); tags = new double[count][]; for (int t = 0; t < count; t++) tags[t] = kg[t].clone(); }
            double share = x / m;
            var p = products[c]; var y = yields[c];
            // The products' mass, kg: x y_j, less the hydrogen sulfide's where the sulfur of the uncarried share becomes it.
            var gained = new double[p.length];
            for (int k = 0; k < p.length; k++) gained[k] = x * y[k];
            for (int t = 0; t < count; t++) {
                var kind = axis.tags().get(t);
                if (t == cracked || t == paid || axis.accountAt(t) || kind.tagClass() != TagKind.TagClass.BOUND) continue;
                double held = kg[t][c];
                if (held == 0) continue;
                double moved = held * share, landed = 0, uncarried = 0;
                int last = -1;
                for (int k = 0; k < p.length; k++) {
                    if (axis.carriesAt(t, p[k])) { double part = moved * y[k]; tags[t][p[k]] += part; landed += part; last = p[k]; }
                    else uncarried += y[k];
                }
                double removed = landed;
                if (t == sulfur && uncarried > 0 && hydrogenSulfide >= 0) {
                    double s = moved * uncarried, n = s / SULFUR_MOLAR_MASS, h = n * molarMass[hydrogenSulfide];
                    after[hydrogenSulfide] += n; h2s += n; removed += s;
                    for (int k = 0; k < p.length; k++) if (!axis.carriesAt(t, p[k])) gained[k] -= h * (y[k] / uncarried);
                }
                // The parts sum to the whole only to roundoff: where a carrier cracks whole, what they exceed it by is taken
                // back from the last product that carries the tag, and the carrier keeps exactly 0.
                double left = held - removed;
                if (left < 0) { if (last >= 0) tags[t][last] += left; left = 0; }
                tags[t][c] = left;
            }
            after[c] = x == m ? 0 : moles[c] - x / molarMass[c];
            for (int k = 0; k < p.length; k++) after[p[k]] += gained[k] / molarMass[p[k]];
            // The two parts of x, never by a difference of the sum: where all of cracked and cracked_paid cracks (x is
            // their sum) each tag ends at exactly 0; where the carrier's mass limits x, cracked first and the rest of paid.
            double xu = Math.min(unpaid, x);
            tags[cracked][c] = unpaid - xu;
            if (paid >= 0) tags[paid][c] = x == on ? 0 : kg[paid][c] - Math.min(kg[paid][c], x - xu);
            if (given >= 0) tags[given][c] += x * hydrogen[c];
            heat += xu * this.heat[c]; mass += x;
        }
        return after == null ? null : new Applied(after, tags, heat, mass, h2s);
    }

    @Override public boolean equals(Object o) { return this == o; }
    @Override public int hashCode() { return System.identityHashCode(this); }
    @Override public String toString() { return "CrackingPlan[cracked " + cracked + ", given " + given + ", carriers " + reactant.length + "]"; }
}
