package com.wormzjl.icheme.science.aqueous;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What the free water of a stock is, for whatever reads one that it does not solve: a wall, a stock's contents, a column's product
 * (batch 2026-12-25-amine-absorption, stage A4). The one law ({@link AqueousLaw}) on all the masters of the records, so a list
 * that names none of them reads the pH of its water too. It moves nothing.
 *
 * <p>The water holds each master's ions and what its molecule has in the water, by the stock's flash. A strong acid goes whole to
 * the water, from every phase. A gas over the water counts too: its molecule stands between the vapour, at its partial pressure,
 * and the water by its Henry constant, so a stock whose water was never solved reads as the vessel that would solve it. What an
 * oil dissolved stays there. A vessel's own closure takes each fugacity from the equation of state; this one takes the vapour as
 * ideal.</p>
 *
 * <p>Hardness is calcium bicarbonate ({@link AqueousRecords.Hardness}), {@link #ALKALINITY_PER_HARDNESS} a mole, and a closed water keeps its carbonate (batch
 * 2026-12-04-steam-generation, plan 3.1a).</p>
 *
 * <p>Immutable, of one compound list; {@link #on} gives the reader of another.</p>
 */
public final class WaterReader {
    /** Mol of bicarbonate per mole of hardness, as calcium carbonate. */
    public static final double ALKALINITY_PER_HARDNESS = 2;
    /** The share of a stock's moles above which it has a vapour. */
    private static final double TRACE = 1e-9;
    /** Mol of strong acid, or of what does not react, per kg of water, above which a water is read as one at it: concentrated acid. */
    static final double MOST_STRONG = 12;
    /** Mol of vapour over a kilogram of water that the water does not change. */
    private static final double PLENTY = 1e7;
    private static final double WATER_KG_PER_MOL = .0180153;
    private static final ThreadLocal<AqueousState> LAW = ThreadLocal.withInitial(AqueousState::new);

    private final AqueousRecords records;
    private final AqueousPlan plan;
    private final int carbonate, water;
    /** By master: the place of its compound on the list; by gas and amine: of their bound compound; -1 for none. */
    private final int[] own;
    private final int[][] bound;
    /** By place of the list: its master, or -1. */
    private final int[] master;
    private final AqueousRecords.Attack[] attack;

    private WaterReader(AqueousRecords records, AqueousPlan plan, List<String> compounds) {
        this.records = records;
        this.plan = plan;
        int n = plan == null ? 0 : plan.size();
        water = compounds.indexOf(AqueousPlan.WATER);
        own = new int[n]; bound = new int[n][n]; attack = new AqueousRecords.Attack[n];
        master = new int[compounds.size()];
        java.util.Arrays.fill(master, -1);
        for (int m = 0; m < n; m++) {
            var record = records.masters().get(plan.master(m));
            own[m] = compounds.indexOf(record.compound());
            if (own[m] >= 0) master[own[m]] = m;
            attack[m] = records.attacks().get(plan.master(m));
            for (int a = 0; a < n; a++) {
                String held = record.bound().get(records.masters().get(plan.master(a)).compound());
                bound[m][a] = held == null ? -1 : compounds.indexOf(held);
            }
        }
        int carbon = -1;
        if (records.hardness() != null) for (int m = 0; m < n; m++) if (plan.master(m).equals(records.hardness().master())) carbon = m;
        carbonate = carbon;
    }

    /** The reader of {@code compounds} on {@code records}; without any record it reads no water. */
    public static WaterReader of(AqueousRecords records, List<String> compounds) {
        var all = new ArrayList<>(List.of(AqueousPlan.WATER));
        for (var m : records.masters().values()) { all.add(m.compound()); all.addAll(m.bound().values()); }
        return new WaterReader(records, AqueousPlan.of(records, all, List.of()), compounds);
    }

    /** This reader on another list of compounds. */
    public WaterReader on(List<String> compounds) { return new WaterReader(records, plan, compounds); }

    /** Where the ions stand on a tag axis: by master, the strong ions with their charges, and the hardness; -1 for none. */
    public record Tags(TagModel model, int[] ion, int[] strong, int[] charge, int hardness) {
        /** The ions {@code held} (null: none), {@code scale} times, mol. */
        public Ions ions(@Nullable TagSet held, double scale) { return ions(t -> model.mol(held, t), scale); }
        /** The same of raw amounts, {@code kg[tag][carrier]}. */
        public Ions ions(double @Nullable [][] kg) { return ions(t -> model.mol(kg, t), 1); }

        private Ions ions(java.util.function.IntToDoubleFunction mol, double scale) {
            var out = new double[ion.length];
            for (int m = 0; m < out.length; m++) if (ion[m] >= 0) out[m] = scale * mol.applyAsDouble(ion[m]);
            double anions = 0, cations = 0;
            for (int i = 0; i < strong.length; i++) {
                double q = amount(scale * mol.applyAsDouble(strong[i]));
                if (charge[i] > 0) cations += q; else anions += q;
            }
            return new Ions(out, anions, cations, hardness < 0 ? 0 : amount(scale * mol.applyAsDouble(hardness)));
        }
    }

    /** The places of the ions on {@code model}'s axis. */
    public Tags tags(TagModel model) {
        var ion = new int[own.length];
        for (int m = 0; m < ion.length; m++) {
            String tag = records.masters().get(plan.master(m)).ionTag();
            ion[m] = tag == null ? -1 : model.indexOf(tag);
        }
        var ions = records.strongIons().values().stream().filter(s -> s.tag() != null && model.indexOf(s.tag()) >= 0).toList();
        return new Tags(model, ion, ions.stream().mapToInt(s -> model.indexOf(s.tag())).toArray(), ions.stream().mapToInt(AqueousRecords.StrongIon::charge).toArray(),
                records.hardness() == null ? -1 : model.indexOf(records.hardness().tag()));
    }

    /**
     * A stock's ions, mol: by master, signed (a debt below 0); those that do not react, by their charge; and the hardness. The
     * masters are those of every reader of the same records.
     */
    public record Ions(double[] held, double anions, double cations, double hardness) {
        public static final Ions NONE = new Ions(new double[0], 0, 0, 0);

        double at(int m) { return m < held.length && Double.isFinite(held[m]) ? held[m] : 0; }

        public Ions plus(Ions other) {
            var sum = held.length >= other.held.length ? held.clone() : other.held.clone();
            var less = held.length >= other.held.length ? other.held : held;
            for (int m = 0; m < less.length; m++) sum[m] += less[m];
            return new Ions(sum, anions + other.anions, cations + other.cations, hardness + other.hardness);
        }
    }

    /**
     * What a free water has of strong acid, from its amounts alone. {@code strongAcid}: the acid left after all its bases, mol, below 0 where
     * a base is; {@code anions}: the strong acids' whole, mol, and {@code left}: what the bases that are no amine leave of it, at least 0.
     */
    public record Balance(double strongAcid, double anions, double left) {}

    /** What the water of a stock holds of each master, mol, and what is above it: {@code others} the bases that are no amine. */
    private record Held(double[] totals, boolean gas, double vapour, double anions, double others, double amines) {}

    /** The amines of a liquid: mol and kg, free and bound; how a wall meets them ({@link AqueousRecords.Attack}), the mean over their moles. */
    public record Amines(double moles, double kilograms, double primary, double limit) {}

    /** Whether the records name any master: without, there is no pH. */
    public boolean reads() { return plan != null; }

    /** Compound {@code c}'s moles in {@code moles} with its ions; what they are where it has none. Never below 0. */
    public double whole(double[] moles, Ions ions, int c) {
        return c < 0 ? 0 : master[c] < 0 ? amount(moles[c]) : amount((Double.isFinite(moles[c]) ? moles[c] : 0) + ions.at(master[c]));
    }

    /** Mol of the ions of the list's compounds. */
    public double ions(Ions ions) {
        double sum = 0;
        for (int m = 0; m < own.length; m++) if (own[m] >= 0) sum += ions.at(m);
        return sum;
    }

    /** What the amines of {@code liquid} hold bound of compound {@code gas}, mol. */
    public double bound(double[] liquid, int gas) {
        double sum = 0;
        if (gas >= 0 && master[gas] >= 0) for (int c : bound[master[gas]]) if (c >= 0) sum += amount(liquid[c]);
        return sum;
    }

    /** The amines of {@code liquid}, {@code molarMass} by the list; null where it holds none. */
    public @Nullable Amines amines(double[] liquid, double[] molarMass) {
        double moles = 0, kilograms = 0, primary = 0, limit = 0;
        for (int a = 0; a < own.length; a++) {
            if (attack[a] == null || own[a] < 0) continue;
            double held = amount(liquid[own[a]]);
            for (int g = 0; g < own.length; g++) if (bound[g][a] >= 0) held += amount(liquid[bound[g][a]]);
            moles += held;
            kilograms += held * molarMass[own[a]];
            primary += held * attack[a].primary();
            limit += held * attack[a].loadingLimit();
        }
        return moles > 0 ? new Amines(moles, kilograms, primary / moles, limit / moles) : null;
    }

    /** Whether a liquid of {@code moles} is a water: that and what its chemistry has in it outweigh the rest in moles. */
    public boolean waters(double[] moles) {
        if (water < 0 || !(moles[water] > 0)) return false;
        double in = amount(moles[water]), all = 0;
        for (double n : moles) all += amount(n);
        for (int m = 0; m < own.length; m++) {
            if (own[m] >= 0) in += amount(moles[own[m]]);
            for (int c : bound[m]) if (c >= 0) in += amount(moles[c]);
        }
        return 2 * in > all;
    }

    /**
     * The aqueous part of a liquid of {@code moles} that no flash has parted: its water, and in a water ({@link #waters})
     * what the chemistry has in it; zeros where it has no water. An oil's trace of water leaves the oil its gases.
     */
    public double[] part(double[] moles) {
        var out = new double[moles.length];
        if (water < 0) return out;
        out[water] = amount(moles[water]);
        if (!waters(moles)) return out;
        for (int m = 0; m < own.length; m++) {
            if (own[m] >= 0) out[own[m]] = amount(moles[own[m]]);
            for (int c : bound[m]) if (c >= 0) out[c] = amount(moles[c]);
        }
        return out;
    }

    private Held held(double[] moles, double @Nullable [] oil, double[] aqueous, Ions ions, double pascal) {
        double anions = ions.anions(), others = ions.cations(), amines = 0;
        int n = own.length;
        double[] totals = new double[n];
        double vapour = 0, all = 0;
        for (int c = 0; c < moles.length; c++) {
            all += amount(moles[c]);
            vapour += amount(moles[c]) - (oil == null ? 0 : amount(oil[c])) - amount(aqueous[c]);
        }
        boolean gas = vapour > TRACE * all && pascal > 0 && Double.isFinite(pascal);
        for (int m = 0; m < n; m++) {
            double held = own[m] < 0 ? 0 : plan.binder(m) || !gas && !plan.strong(m) ? amount(aqueous[own[m]])
                    : amount(moles[own[m]]) - (oil == null || plan.strong(m) ? 0 : amount(oil[own[m]]));
            held = amount(held + ions.at(m));
            for (int k = 0; k < n; k++) for (int c : new int[] {bound[m][k], bound[k][m]}) if (c >= 0) held += amount(aqueous[c]);
            totals[m] = held;
            if (plan.strong(m) && !plan.base(m)) anions += held;
            else if (plan.binder(m)) amines += held;
            else if (plan.base(m)) others += held;
        }
        return new Held(totals, gas, vapour, anions, others, amines);
    }

    /** The strong acid of the water of a stock of {@code moles} at {@code pascal}, of which {@code oil} (null: none) and {@code aqueous} are its liquids, with {@code ions}: a sum, no solve. */
    public Balance balance(double[] moles, double @Nullable [] oil, double[] aqueous, Ions ions, double pascal) {
        var held = held(moles, oil, aqueous, ions, pascal);
        return new Balance(held.anions() - held.others() - held.amines(), held.anions(), amount(held.anions() - held.others()));
    }

    /** What the law says of one water: its pH, and whether it stood outside its data. */
    public record Reading(double pH, boolean outside) {
        public static final Reading NONE = new Reading(Double.NaN, false);
    }

    /**
     * The reading of that water at {@code kelvin}, {@code kilograms} the water of {@code aqueous}: one solve of the law, for the maker of the state, who
     * keeps it. None without water, records or a temperature, and where the solve did not settle.
     */
    public Reading read(double[] moles, double @Nullable [] oil, double[] aqueous, Ions ions, double kilograms, double kelvin, double pascal) {
        if (plan == null || !(kilograms > 0) || Double.isInfinite(kilograms) || !(kelvin > 0) || Double.isInfinite(kelvin)) return Reading.NONE;
        var held = held(moles, oil, aqueous, ions, pascal);
        int n = own.length;
        double[] totals = held.totals(), capacities = new double[n];
        boolean gas = held.gas();
        double vapour = held.vapour();
        double alkalinity = carbonate < 0 ? 0 : ALKALINITY_PER_HARDNESS * ions.hardness(), free = carbonate < 0 ? 0 : totals[carbonate];
        // A concentrated acid is read in as much water as makes it one of the most the law is asked of.
        double strong = ions.anions(), base = ions.cations() + alkalinity, most = Math.max(strong, base);
        for (int m = 0; m < n; m++) if (plan.strong(m)) most = Math.max(most, totals[m]);
        double kg = Math.max(kilograms, most / MOST_STRONG);
        for (int m = 0; m < n; m++) {
            capacities[m] = AqueousLaw.IN_WATER;
            if (!gas || !(totals[m] > 0) || plan.strong(m) || plan.stays(m)) continue;
            // The molecule's place in the water, and in the vapour at pascal / vapour of its partial pressure per mole.
            capacities[m] = 1 + plan.capacity(m, pascal / vapour, kg, kelvin) * (m == carbonate && alkalinity > 0 ? free / (free + alkalinity) : 1);
            if (!(capacities[m] < Double.POSITIVE_INFINITY)) return Reading.NONE;
        }
        if (alkalinity > 0) totals[carbonate] += alkalinity;
        for (int m = 0; m < n; m++) totals[m] /= kg;
        var law = LAW.get();
        SolverDiagnostics.count(SolverDiagnostics.waterReadings);
        AqueousLaw.solve(plan, kelvin, totals, capacities, strong / kg, base / kg, law);
        return law.converged && Double.isFinite(law.pH) ? new Reading(law.pH, law.outsideRange) : Reading.NONE;
    }

    /** The pH of {@link #read}. */
    public double pH(double[] moles, double @Nullable [] oil, double[] aqueous, Ions ions, double kilograms, double kelvin, double pascal) {
        return read(moles, oil, aqueous, ions, kilograms, kelvin, pascal).pH();
    }

    /**
     * What a kilogram of water holds under {@code vapour}, of which it takes nothing: mol by the list, with every gas whole, at
     * {@code kelvin} and {@code pascal}. A strong acid and an amine are in no vapour that has left water. Zeros but for the water where nothing
     * reads.
     */
    public double[] under(double[] vapour, double kelvin, double pascal) {
        var out = new double[vapour.length];
        if (water < 0) return out;
        out[water] = 1 / WATER_KG_PER_MOL;
        double all = 0;
        for (double n : vapour) all += amount(n);
        if (plan == null || !(all > 0) || !(kelvin > 0) || !(pascal > 0)) return out;
        double[] totals = new double[own.length], capacities = new double[own.length];
        for (int m = 0; m < own.length; m++) {
            capacities[m] = AqueousLaw.IN_WATER;
            if (own[m] < 0 || plan.strong(m) || plan.stays(m)) continue;
            totals[m] = amount(vapour[own[m]]) / all * PLENTY;
            capacities[m] = 1 + plan.capacity(m, pascal / PLENTY, 1, kelvin);
        }
        var law = LAW.get();
        SolverDiagnostics.count(SolverDiagnostics.waterReadings);
        AqueousLaw.solve(plan, kelvin, totals, capacities, 0, 0, law);
        for (int m = 0; m < own.length; m++) {
            if (!(totals[m] > 0)) continue;
            double held = law.molecule(m) + law.tagged(m);
            for (int a = 0; a < own.length; a++) if (a != m) held += law.bound(m, a);
            out[own[m]] = amount(held);
        }
        return out;
    }

    private static double amount(double x) { return x > 0 && x < Double.POSITIVE_INFINITY ? x : 0; }
}
