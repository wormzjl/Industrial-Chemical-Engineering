package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a stock holds, as a player reads a crude that has no name (batch 2026-11-16-solute-reaction-system, WP9 P1, plan 5.6
 * item 5; WP9_SURVEY.md section 2): its sulfur, metals, asphaltenes, resins, salt and the free water's pH, from its tags. A
 * pure function of the stock's amounts, so a vessel's page and (later) a sheet's stream read the same numbers. Plain
 * arithmetic in a stated order; it changes nothing the engine computes or saves.
 *
 * <p>The oil is the stock's hydrocarbon carriers (formula with carbon and no N, O, S or Cl; the water left out), by their
 * whole moles, liquid and vapour: a bound tag rides both. Every oil row is a sum over the oil carriers of the tag's kg, over
 * the oil's kg. Salt is PTB, pounds of sodium chloride per thousand barrels: the chlorine of {@code salt} and
 * {@code hydrolysable_chloride} on the oil carriers over the oil's standard volume (each carrier's standard liquid density
 * from its property record, at 60 °F), at {@link #CHLORINE_PER_PTB}; where a carrier has no standard density, the oil liquid's
 * own volume at the stock's state.</p>
 *
 * <p>The water's pH is {@link Speciation#acidSidePh} on the inputs the wall's digest takes (Integrity.digest,
 * CorrosionStandard.digest): the strong acid's compound moles plus its ion tag, the base's, the caustic, the aqueous liquid's
 * water. A row is NaN where its tag is not on the axis, the oil (or the free water, for the pH) is below {@link #TRACE} of
 * the stock's moles, or its basis is 0.</p>
 */
public final class StockContents {
    private StockContents() {
    }

    /** kg of chlorine per m³ of oil in one PTB: 1 lb of NaCl per 1 000 bbl (0.45359237 kg / 158.987 m³) times 35.453 / 58.443 (plan 5.1). */
    public static final double CHLORINE_PER_PTB = 0.45359237 / 158.987295 * 35.453 / 58.443;
    /** The share of the stock's moles below which its oil liquid or its free water counts as none (CorrosionStandard.TRACE). */
    public static final double TRACE = 1e-9;

    /**
     * A tag axis with what the readings need, built once per model: the oil carriers, each carrier's standard liquid density
     * (kg/m³; NaN for none), the rows' tag indices (-1 where the axis lacks one), and the speciation plan's strong acid, its
     * base and the caustic (-1 for none).
     */
    public record Axis(TagModel tags, boolean[] oil, double[] standardDensity, int sulfur, int nickel, int vanadium, int asphaltenes, int resins,
                       int cracked, int salt, int hydrolysable, int fines, int acid, int acidCompound, int acidIon, int baseCompound, int baseIon, int caustic) {
        public Axis {
            Objects.requireNonNull(tags);
            if (oil.length != tags.carrierCount() || standardDensity.length != tags.carrierCount()) throw new IllegalArgumentException("stock contents: arrays on another axis than the tags'");
            oil = oil.clone(); standardDensity = standardDensity.clone();
        }

        /**
         * The axis of {@code tags} with {@code formulas} (atoms of C, H, N, O, S and optionally Cl per molecule, on its conserved
         * order) and {@code standardDensities} (kg/m³, NaN for none).
         */
        public static Axis of(TagModel tags, double[][] formulas, double[] standardDensities) {
            int n = tags.carrierCount();
            if (formulas.length != n || standardDensities.length != n) throw new IllegalArgumentException("stock contents: " + n + " carriers, " + formulas.length + " formulas and " + standardDensities.length + " densities");
            var oil = new boolean[n];
            for (int c = 0; c < n; c++) {
                var f = formulas[c];
                oil[c] = c != tags.water() && f != null && f.length >= 5 && f[0] > 0 && f[2] == 0 && f[3] == 0 && f[4] == 0 && (f.length < 6 || f[5] == 0);
            }
            int acidCompound = -1, acidIon = -1, baseCompound = -1, baseIon = -1, caustic = -1;
            var plan = tags.speciation();
            if (plan != null) {
                for (var e : plan.entries()) {
                    var kind = e.law().kind();
                    if (kind == Reaction.Ionisation.Kind.ACID && e.law().strong() && acidIon < 0) { acidIon = e.tag(); acidCompound = e.compound(); }
                    else if (kind == Reaction.Ionisation.Kind.BASE && baseIon < 0) { baseIon = e.tag(); baseCompound = e.compound(); }
                }
                caustic = plan.caustic();
            }
            return new Axis(tags, oil, standardDensities, tags.indexOf("sulfur"), tags.indexOf("nickel"), tags.indexOf("vanadium"), tags.indexOf("asphaltenes"),
                    tags.indexOf("resins"), tags.indexOf("cracked"), tags.indexOf("salt"), tags.indexOf("hydrolysable_chloride"), tags.indexOf("coke_fines"),
                    tags.indexOf("acid"), acidCompound, acidIon, baseCompound, baseIon, caustic);
        }

        /** Water's ionisation constant at {@code kelvin} from the speciation plan; NaN where the axis has none (then no pH). */
        public double kw(double kelvin) {
            var plan = tags.speciation();
            return plan == null ? Double.NaN : plan.water().constant(kelvin);
        }
    }

    /**
     * One stock: its tags (null: its default contents, {@code tags.defaults(moles)}), its moles on the conserved axis (the water
     * last), its oil liquid's moles and volume (m³, the fallback basis of PTB), its aqueous liquid's moles and water (kg), and
     * water's ionisation constant at its temperature (NaN: no pH).
     */
    public record Stock(@Nullable TagSet tags, double[] moles, double oilLiquidMoles, double oilLiquidVolume, double aqueousMoles, double aqueousWaterKg, double kw) {
        public Stock { Objects.requireNonNull(moles); }
    }

    /**
     * The readings (NaN for none): sulfur, asphaltenes, resins and {@code cracked} (with {@code cracked_paid}), wt% of the oil; nickel, vanadium,
     * hydrolysable chloride (as Cl) and coke fines, mg per kg of oil; the acid number, mg KOH per g; salt, PTB; {@code ph}, the free
     * water's pH on the law's acid side ({@link #ph}: the wall's pH, not the full speciation's). {@code stated} is false where the stock had no tags and its default contents were read.
     */
    public record Reading(double sulfur, double nickel, double vanadium, double asphaltenes, double resins, double cracked, double hydrolysableChloride,
                          double cokeFines, double acidNumber, double salt, double ph, boolean stated) {
        /** Whether the stock showed an oil (its rows are numbers). */
        public boolean oil() { return !Double.isNaN(sulfur) || !Double.isNaN(asphaltenes) || !Double.isNaN(salt); }
    }

    /**
     * The standard volume of the oil carriers in {@code moles} (m³ at 60 °F, each carrier's standard liquid density): the
     * basis of PTB. NaN where an oil carrier present has no standard density (a stock then takes its oil liquid's own volume).
     */
    public static double standardVolume(Axis axis, double[] moles) {
        var model = axis.tags();
        double volume = 0;
        for (int c = 0; c < moles.length && c < axis.oil().length; c++) {
            if (!axis.oil()[c]) continue;
            double kg = amount(moles[c]) * model.molarMassAt(c), rho = axis.standardDensity()[c];
            if (rho > 0 && Double.isFinite(rho)) volume += kg / rho;
            else if (kg > 0) return Double.NaN;
        }
        return volume;
    }

    /** {@code chlorine} kg on the oil carriers of {@code moles} in PTB, as the Contents' salt row states it; NaN where the standard volume is none. */
    public static double ptb(Axis axis, double chlorine, double[] moles) {
        double volume = standardVolume(axis, moles);
        return volume > 0 ? chlorine / volume / CHLORINE_PER_PTB : Double.NaN;
    }

    /** The readings of {@code stock} on {@code axis}; null where it holds no moles, or neither an oil liquid nor free water above {@link #TRACE}. */
    public static @Nullable Reading of(Axis axis, Stock stock) {
        var model = axis.tags();
        var moles = stock.moles();
        if (moles.length != model.carrierCount()) throw new IllegalArgumentException("stock contents: " + moles.length + " moles on " + model.carrierCount() + " carriers");
        double total = 0;
        for (double m : moles) total += amount(m);
        if (!(total > 0) || !Double.isFinite(total)) return null;
        boolean oil = amount(stock.oilLiquidMoles()) > TRACE * total;
        boolean wet = amount(stock.aqueousMoles()) > TRACE * total;
        if (!oil && !wet) return null;
        boolean stated = stock.tags() != null;
        var held = stated ? stock.tags() : model.defaults(moles);
        double oilKg = 0;
        for (int c = 0; c < moles.length; c++) if (axis.oil()[c]) oilKg += amount(moles[c]) * model.molarMassAt(c);
        boolean basis = oil && oilKg > 0 && Double.isFinite(oilKg);
        double standardVolume = standardVolume(axis, moles);
        double volume = Double.isNaN(standardVolume) ? stock.oilLiquidVolume() : standardVolume;
        double chlorine = sum(axis, held, axis.salt()) + sum(axis, held, axis.hydrolysable());
        double salt = !basis || axis.salt() < 0 || !(volume > 0) ? Double.NaN : chlorine / volume / CHLORINE_PER_PTB;
        double ph = wet ? ph(axis, held, moles, stock.aqueousWaterKg(), stock.kw()) : Double.NaN;
        // T3 stage 2: the cracked row counts what a hot coil cracked and paid the heat of too (cracked_paid).
        double cracked = axis.cracked() < 0 || !basis ? Double.NaN : 100 * (sum(axis, held, axis.cracked()) + sum(axis, held, model.indexOf(CrackingPlan.PAID))) / oilKg;
        return new Reading(row(axis, held, axis.sulfur(), oilKg, basis, 100), row(axis, held, axis.nickel(), oilKg, basis, 1e6), row(axis, held, axis.vanadium(), oilKg, basis, 1e6),
                row(axis, held, axis.asphaltenes(), oilKg, basis, 100), row(axis, held, axis.resins(), oilKg, basis, 100), cracked,
                row(axis, held, axis.hydrolysable(), oilKg, basis, 1e6), row(axis, held, axis.fines(), oilKg, basis, 1e6),
                // kg of KOH per kg of oil is g per g; mg KOH per g is 1000 times it.
                row(axis, held, axis.acid(), oilKg, basis, 1e3), salt, ph, stated);
    }

    /**
     * The free water's pH on the law's acid side, the one place the readings take it (owner, 2026-11-18: "Keep wall's pH"):
     * {@link Speciation#acidSidePh} on the strong acid's compound moles plus its ion tag, the base's, the caustic and the free
     * water's kg, the inputs the wall's digest takes. Exact while the acid is in excess; at exact neutralisation it reads 7.00
     * where the full speciation gives 5.90 (plan 7.4). NaN where the axis has no acid, base or caustic, or {@code kw} is NaN.
     */
    static double ph(Axis axis, TagSet held, double[] moles, double waterKg, double kw) {
        if (axis.acidIon() < 0 && axis.baseIon() < 0 && axis.caustic() < 0) return Double.NaN;
        var model = axis.tags();
        double a = (axis.acidCompound() < 0 ? 0 : amount(moles[axis.acidCompound()])) + finite(model.mol(held, axis.acidIon()));
        double b = (axis.baseCompound() < 0 ? 0 : amount(moles[axis.baseCompound()])) + finite(model.mol(held, axis.baseIon()));
        return Speciation.acidSidePh(a, b, finite(model.mol(held, axis.caustic())), waterKg, kw);
    }

    /** Tag {@code t}'s kg on the oil carriers of {@code held}, times {@code scale}, over {@code oilKg}; NaN without the tag or a basis. */
    private static double row(Axis axis, TagSet held, int t, double oilKg, boolean basis, double scale) {
        if (t < 0 || !basis) return Double.NaN;
        return scale * sum(axis, held, t) / oilKg;
    }

    /** Tag {@code t}'s kg on the oil carriers of {@code held}, in index order; 0 without the tag. A debt counts as 0. */
    private static double sum(Axis axis, TagSet held, int t) {
        if (t < 0) return 0;
        double s = 0;
        for (int c = 0; c < held.carriers(); c++) if (axis.oil()[c]) s += amount(held.get(t, c));
        return s;
    }

    /**
     * One carrier's own tags (the composition's hover and the copy, batch 2026-11-16-solute-reaction-system): {@code carrier} on
     * the axis, and per tag of the model kg of tag per kg of the carrier (0 where it carries none).
     */
    public record Carried(int carrier, double[] kgPerKg) {
        public Carried { kgPerKg = kgPerKg.clone(); }
        @Override public double[] kgPerKg() { return kgPerKg.clone(); }
        /** Tag {@code t}'s kg per kg of the carrier. */
        public double at(int t) { return kgPerKg[t]; }
    }

    /**
     * Each carrier's own tags in {@code stock}, as {@link #of} reads them (its default contents where it states no tags): the
     * carriers above {@link #TRACE} of the stock's mass that carry a tag, in axis order. Account tags are bookkeeping and stay
     * out (0). Empty where {@link #of} would read nothing.
     */
    public static List<Carried> carriers(Axis axis, Stock stock) {
        if (of(axis, stock) == null) return List.of();
        var model = axis.tags();
        var moles = stock.moles();
        var held = stock.tags() != null ? stock.tags() : model.defaults(moles);
        double mass = 0;
        for (int c = 0; c < moles.length; c++) mass += amount(moles[c]) * model.molarMassAt(c);
        var out = new ArrayList<Carried>();
        for (int c = 0; c < moles.length; c++) {
            double kg = amount(moles[c]) * model.molarMassAt(c);
            if (!(kg > TRACE * mass)) continue;
            var per = new double[model.tagCount()];
            boolean any = false;
            for (int t = 0; t < per.length && t < held.tags(); t++) {
                if (model.accountAt(t)) continue;
                double v = amount(held.get(t, c)) / kg;
                if (v > 0 && Double.isFinite(v)) { per[t] = v; any = true; }
            }
            if (any) out.add(new Carried(c, per));
        }
        return List.copyOf(out);
    }

    private static double amount(double x) {
        return x > 0 && x < Double.POSITIVE_INFINITY ? x : 0;
    }

    private static double finite(double x) {
        return Double.isFinite(x) ? x : 0;
    }
}
