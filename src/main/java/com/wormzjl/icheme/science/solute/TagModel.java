package com.wormzjl.icheme.science.solute;

import java.util.List;
import java.util.Objects;

/**
 * The tag axis of one fluid model (batch 2026-11-16-solute-reaction-system, WP2 decision D-g): per tag index (the catalog's
 * tag axis, {@code MaterialCatalog.tags}) and conserved index of the model (its compounds, then the water, last). Fixed for
 * the model's life.
 *
 * <p>{@code profile[t][c]}: the default content, kg of tag per kg of compound. {@code molarMass[c]}: kg/mol.
 * {@code carries[t][c]}: tag {@code t}'s carriers hold {@link TagKind.Carrier#PSEUDOCOMPONENTS} and compound {@code c} is a
 * petroleum fraction, hold {@link TagKind.Carrier#WATER} and {@code c} is the water, or (WPK-2b) hold
 * {@link TagKind.Carrier#COMPOUNDS} and {@code c} is neither. {@code cutLowerKelvin[c]}: a cut's
 * lower bound, 0 K for a cut without one, NaN for a compound that is no cut and for the water (the convention
 * {@link #heaviestCut} reads). A model without tag records has no tags and empty rows: every user takes that
 * without a special case.</p>
 */
public record TagModel(List<TagKind> tags, double[][] profile, double[] molarMass, boolean[][] carries, double[] cutLowerKelvin,
                       @org.jetbrains.annotations.Nullable SpeciationPlan speciation, @org.jetbrains.annotations.Nullable SolidPlan solids, boolean[] accounts,
                       @org.jetbrains.annotations.Nullable SaltPlan salts, @org.jetbrains.annotations.Nullable AccountPlan accountPlan,
                       @org.jetbrains.annotations.Nullable CrackingPlan cracking, double[] holdup, @org.jetbrains.annotations.Nullable BoundGasPlan boundGas) {
    /** An axis without a speciation plan, a solid plan, a salt plan, an account, an account plan or a cracking plan. */
    public TagModel(List<TagKind> tags, double[][] profile, double[] molarMass, boolean[][] carries, double[] cutLowerKelvin) {
        this(tags, profile, molarMass, carries, cutLowerKelvin, null, null, new boolean[tags.size()], null, null, null);
    }
    /** An axis whose holdup weights are all 1 (mass alone spreads a holdup tag). */
    public TagModel(List<TagKind> tags, double[][] profile, double[] molarMass, boolean[][] carries, double[] cutLowerKelvin,
                    @org.jetbrains.annotations.Nullable SpeciationPlan speciation, @org.jetbrains.annotations.Nullable SolidPlan solids, boolean[] accounts,
                    @org.jetbrains.annotations.Nullable SaltPlan salts, @org.jetbrains.annotations.Nullable AccountPlan accountPlan,
                    @org.jetbrains.annotations.Nullable CrackingPlan cracking) {
        this(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, accountPlan, cracking, ones(molarMass.length), null);
    }
    private static double[] ones(int n) { var out = new double[n]; java.util.Arrays.fill(out, 1); return out; }
    public TagModel {
        tags = List.copyOf(tags);
        molarMass = molarMass.clone(); cutLowerKelvin = cutLowerKelvin.clone();
        int n = molarMass.length;
        if (n == 0) throw new IllegalArgumentException("a model has at least the water");
        if (cutLowerKelvin.length != n) throw new IllegalArgumentException("cut bounds and molar masses differ in length");
        if (profile.length != tags.size() || carries.length != tags.size()) throw new IllegalArgumentException("profile and carriers need one row per tag");
        for (double m : molarMass) if (!(m > 0) || Double.isInfinite(m)) throw new IllegalArgumentException("molar mass: must be finite and above 0");
        var p = new double[profile.length][]; var k = new boolean[carries.length][];
        for (int t = 0; t < profile.length; t++) {
            if (profile[t].length != n || carries[t].length != n) throw new IllegalArgumentException("profile and carriers rows need one value per compound");
            p[t] = profile[t].clone(); k[t] = carries[t].clone();
            for (double value : p[t]) if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException("profile: must be finite and not negative");
        }
        profile = p; carries = k;
        if (accounts.length != tags.size()) throw new IllegalArgumentException("accounts: one flag per tag");
        accounts = accounts.clone();
        if (holdup.length != n) throw new IllegalArgumentException("holdup weights: one per compound");
        for (double h : holdup) if (!(h > 0) || Double.isInfinite(h)) throw new IllegalArgumentException("holdup weight: must be finite and above 0");
        holdup = holdup.clone();
        Objects.requireNonNull(tags);
    }

    /**
     * The same axis with its holdup weights (the holdup weight, CONTENTS_DISPLAY_REVIEW.md): per compound the weight a
     * {@link TagKind.Distribution#HOLDUP} tag is spread by beside the cut's mass ({@code MaterialCatalog.holdupWeights}).
     */
    public TagModel withHoldup(double[] holdup) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, accountPlan, cracking, holdup, boundGas);
    }
    /**
     * The same axis with its bound-gas plan ({@link BoundGasPlan}, batch 2026-12-25-amine-absorption, N1): read by the exchange
     * at an interval's start and by the tag pass, which moves no tag with it. Null: no amine.
     */
    public TagModel withBoundGas(@org.jetbrains.annotations.Nullable BoundGasPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, accountPlan, cracking, holdup, plan);
    }
    /** Compound {@code c}'s holdup weight: 1 where its record states none. */
    public double holdupAt(int c) { return holdup[c]; }
    @Override public double[] holdup() { return holdup.clone(); }

    /** The tag count. */
    public int tagCount() { return tags.size(); }
    /** The conserved axis length (the compounds and the water). */
    public int carrierCount() { return molarMass.length; }
    /** The water's index: the last of the conserved axis. */
    public int water() { return molarMass.length - 1; }
    /** Default content of tag {@code t} on compound {@code c}, kg per kg, read without a copy. */
    public double profileAt(int t, int c) { return profile[t][c]; }
    /** Molar mass of compound {@code c}, kg/mol, read without a copy. */
    public double molarMassAt(int c) { return molarMass[c]; }
    /** Whether tag {@code t} may ride on compound {@code c}, read without a copy. */
    public boolean carriesAt(int t, int c) { return carries[t][c]; }
    /** Compound {@code c}'s cut lower bound, read without a copy. */
    public double cutLowerKelvinAt(int c) { return cutLowerKelvin[c]; }
    /** The index of tag {@code id} on this axis, -1 for none. */
    public int indexOf(String id) {
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) return t;
        return -1;
    }
    /**
     * Tag {@code t}'s kg per kg of each carrier of {@code moles} in {@code held}: {@code held[t][c] / (moles[c] M_c)}, 0 where
     * {@code moles[c]} is not above 0; null for no such tag ({@code t} below 0) or no tags (WP9 P1: the one home of the stock's,
     * the wall's and the column's readings).
     */
    public double[] perKg(@org.jetbrains.annotations.Nullable TagSet held, int t, double[] moles) {
        if (held == null || t < 0) return null;
        var out = new double[moles.length];
        for (int c = 0; c < out.length; c++) out[c] = moles[c] > 0 ? held.get(t, c) / (moles[c] * molarMass[c]) : 0;
        return out;
    }
    /** {@link #perKg(TagSet, int, double[])} on raw amounts {@code kg[tag][carrier]}. */
    public double[] perKg(@org.jetbrains.annotations.Nullable double[][] kg, int t, double[] moles) {
        if (kg == null || t < 0) return null;
        var out = new double[moles.length];
        for (int c = 0; c < out.length; c++) out[c] = moles[c] > 0 ? kg[t][c] / (moles[c] * molarMass[c]) : 0;
        return out;
    }
    /** Tag {@code t}'s mol in {@code held}, signed (a debt below 0): its total over the tag's molar mass; 0 for no such tag, no tags or a value that is not finite. */
    public double mol(@org.jetbrains.annotations.Nullable TagSet held, int t) {
        if (held == null || t < 0) return 0;
        double m = held.total(t) / tags.get(t).molarMass();
        return Double.isFinite(m) ? m : 0;
    }
    /** {@link #mol(TagSet, int)} on raw amounts {@code kg[tag][carrier]}, summed in index order. */
    public double mol(@org.jetbrains.annotations.Nullable double[][] kg, int t) {
        if (kg == null || t < 0) return 0;
        double s = 0;
        for (double v : kg[t]) s += v;
        double m = s / tags.get(t).molarMass();
        return Double.isFinite(m) ? m : 0;
    }

    @Override public double[][] profile() { var out = new double[profile.length][]; for (int t = 0; t < out.length; t++) out[t] = profile[t].clone(); return out; }
    @Override public double[] molarMass() { return molarMass.clone(); }
    @Override public boolean[][] carries() { var out = new boolean[carries.length][]; for (int t = 0; t < out.length; t++) out[t] = carries[t].clone(); return out; }
    @Override public double[] cutLowerKelvin() { return cutLowerKelvin.clone(); }
    @Override public boolean[] accounts() { return accounts.clone(); }
    /**
     * Whether tag {@code t} is an account (WP4d-1, plan 7.5, D15): the ion of a speciation record of the catalog, or (WPK-2)
     * the used tag of an {@code account} record, whose amount may be below 0, a debt of its compound that a holdup settles.
     * Read without a copy.
     */
    public boolean accountAt(int t) { return accounts[t]; }
    /** {@code kg} on this axis, a negative value accepted on an account only ({@link TagSet#of(double[][], int, boolean[])}). */
    public TagSet set(double[][] kg) { return TagSet.of(kg, carrierCount(), accounts); }
    /** {@link #set} of an array made for this call and given up: not copied, a null row a row of zeros ({@link TagSet#adopt}). */
    public TagSet adopt(double[][] kg) { return TagSet.adopt(kg, carrierCount(), accounts); }
    /**
     * The heaviest cut that may carry tag {@code t} and holds {@code amounts[c] > 0} (plan 5.4, decision D-e): the compound with
     * the largest {@link #cutLowerKelvinAt} (ties: the higher index) among those; a compound without a cut bound (the water,
     * a pure compound) is none. -1 for none. Stranding in a vessel ({@code TagTransport.strand}, on its liquid moles) and a
     * column's split ({@code TagSplit}, on the bottoms' moles) share it.
     */
    public int heaviestCut(int t, double[] amounts) {
        int target = -1;
        for (int c = 0; c < amounts.length; c++) {
            double lower = cutLowerKelvin[c];
            if (!carries[t][c] || !(amounts[c] > 0) || Double.isNaN(lower)) continue;
            if (target < 0 || lower >= cutLowerKelvin[target]) target = c;
        }
        return target;
    }
    /**
     * The weights of a holdup spread of tag {@code t} over a liquid of {@code moles} (the even re-spread and the holdup
     * weight, CONTENTS_DISPLAY_REVIEW.md): {@code into[c] = moles[c] * molarMassAt(c) * holdupAt(c)}, the carrier's mass
     * times its holdup weight, on a cut (a {@link #cutLowerKelvinAt} that is a number) that carries the tag and holds moles;
     * 0 on every other carrier (the water, a pure compound). {@code into} is overwritten, so a caller may reuse it.
     */
    public void cutWeights(int t, double[] moles, double[] into) {
        for (int c = 0; c < into.length; c++)
            into[c] = carries[t][c] && moles[c] > 0 && !Double.isNaN(cutLowerKelvin[c]) ? moles[c] * molarMass[c] * holdup[c] : 0;
    }

    /**
     * Spread {@code amount} over the carriers by {@code weights} (the even re-spread): each carrier with a weight above 0
     * gets {@code amount * w[c] / W}, {@code W} the weights' sum in index order, added to {@code into[c]}; the last such
     * carrier takes {@code amount} less what the others got, never below 0, so the amount lands whole on carriers that held
     * none of it. False, and {@code into} unchanged, where no weight is above 0. Pure; allocates nothing.
     */
    public static boolean spread(double amount, double[] weights, double[] into) {
        double whole = 0;
        int last = -1;
        for (int c = 0; c < weights.length; c++) if (weights[c] > 0) { whole += weights[c]; last = c; }
        if (last < 0 || !(whole > 0)) return false;
        double given = 0;
        for (int c = 0; c < last; c++) {
            if (!(weights[c] > 0)) continue;
            double share = amount * (weights[c] / whole);
            into[c] += share;
            given += share;
        }
        into[last] += Math.max(0, amount - given);
        return true;
    }

    /**
     * {@code a} less {@code b} on this axis (WP7a): an account's row keeps its sign, every other row is never below 0 (what an
     * account gives beyond what it holds is the caller's to report).
     */
    public double[][] less(double[][] a, double[][] b) {
        var out = new double[a.length][];
        for (int t = 0; t < a.length; t++) {
            out[t] = new double[a[t].length];
            for (int c = 0; c < a[t].length; c++) { double d = a[t][c] - b[t][c]; out[t][c] = accounts[t] ? d : Math.max(0, d); }
        }
        return out;
    }

    /**
     * The same axis with the model's speciation plan ({@link SpeciationPlan}, WP4b-2): which ion tag counts the ions of which
     * compound, read by the exchange at an interval's start and by the tag pass that books it. Null: none.
     */
    public TagModel withSpeciation(@org.jetbrains.annotations.Nullable SpeciationPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, plan, solids, accounts, salts, accountPlan, cracking, holdup, boundGas);
    }
    /**
     * The same axis with its solid plan ({@link SolidPlan}, WP4c): which tag becomes which solid in a vessel, its flag and
     * its heat, read by the exchange at an interval's start and by the tag pass that books it. Null: none.
     */
    public TagModel withSolids(@org.jetbrains.annotations.Nullable SolidPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, plan, accounts, salts, accountPlan, cracking, holdup, boundGas);
    }
    /** The same axis with its accounts: per tag, whether it is one ({@link #accountAt}). */
    public TagModel withAccounts(boolean[] accounts) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, accountPlan, cracking, holdup, boundGas);
    }
    /**
     * The same axis with its salt plan ({@link SaltPlan}, WP4d-4): which salt is a solid in a vessel, its law, its accounts and
     * its two compounds, read by the exchange at an interval's start, the tag pass and the island's list. Null: none.
     */
    public TagModel withSalts(@org.jetbrains.annotations.Nullable SaltPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, plan, accountPlan, cracking, holdup, boundGas);
    }
    /**
     * The same axis with its account plan ({@link AccountPlan}, WPK-2): per {@code account} record its tag, its molar mass
     * and its compound on the model, read by the exchange at an interval's start and the tag pass that books it. Null: none.
     */
    public TagModel withAccountPlan(@org.jetbrains.annotations.Nullable AccountPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, plan, cracking, holdup, boundGas);
    }
    /**
     * The same axis with its cracking plan ({@link CrackingPlan}, T2): the thermal cracking law's yields, heats and hydrogen on
     * this model's list, read by the reaction sites, the exchange at an interval's start and the tag pass that books it.
     * Null: none.
     */
    public TagModel withCracking(@org.jetbrains.annotations.Nullable CrackingPlan plan) {
        return new TagModel(tags, profile, molarMass, carries, cutLowerKelvin, speciation, solids, accounts, salts, accountPlan, plan, holdup, boundGas);
    }
    /**
     * The accounts of the axis {@code tags} under the catalog's records {@code reactions}: each tag that an acid's or a base's
     * speciation record names as its {@code ion}, and (WPK-2) each {@code account} record's used tag, whether or not a model
     * lists the record's compound.
     */
    public static boolean[] accountsOf(List<com.wormzjl.icheme.science.reaction.Reaction> reactions, List<TagKind> tags) {
        var out = new boolean[tags.size()];
        for (var record : reactions) {
            String id;
            if (record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Ionisation law && law.kind() != com.wormzjl.icheme.science.reaction.Reaction.Ionisation.Kind.WATER) id = law.ion();
            else if (record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Account) id = record.uses().getFirst().tag();
            else continue;
            for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(id)) out[t] = true;
        }
        return out;
    }

    /** The default contents of a stock holding {@code moles} on this axis ({@link TagSet#defaults}). */
    public TagSet defaults(double[] moles) { return TagSet.defaults(profile, moles, molarMass); }

    /**
     * A model's axis from its compounds' records: {@code petroleumFraction[c]} whether compound {@code c} is a petroleum
     * fraction (false for the water, the last), {@code lowerKelvin[c]} its cut's lower bound or null for none. Builds
     * {@code carries} and {@code cutLowerKelvin} by the convention of the class comment.
     */
    public static TagModel of(List<TagKind> tags, double[][] profile, double[] molarMass, boolean[] petroleumFraction, Double[] lowerKelvin) {
        int n = molarMass.length;
        if (petroleumFraction.length != n || lowerKelvin.length != n) throw new IllegalArgumentException("compound records and molar masses differ in length");
        var cut = new double[n];
        for (int c = 0; c < n; c++) cut[c] = cutLowerKelvin(c < n - 1 && petroleumFraction[c], lowerKelvin[c]);
        var carries = new boolean[tags.size()][n];
        for (int t = 0; t < tags.size(); t++) {
            var carriers = tags.get(t).carriers();
            for (int c = 0; c < n - 1; c++) carries[t][c] = carriers.contains(petroleumFraction[c] ? TagKind.Carrier.PSEUDOCOMPONENTS : TagKind.Carrier.COMPOUNDS);
            carries[t][n - 1] = carriers.contains(TagKind.Carrier.WATER);
        }
        return new TagModel(tags, profile, molarMass, carries, cut);
    }

    /**
     * A compound's cut lower bound in the convention {@link #heaviestCut} reads: its lower bound, 0 K for a cut
     * without one, NaN for a compound that is no cut (and for the water).
     */
    public static double cutLowerKelvin(boolean petroleumFraction, Double lowerKelvin) {
        return petroleumFraction ? (lowerKelvin == null ? 0 : lowerKelvin) : Double.NaN;
    }
}
