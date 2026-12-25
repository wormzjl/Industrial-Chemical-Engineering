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
 * the oil's kg. Salt is mg of sodium chloride per kg of oil: the chlorine of {@code salt} and {@code hydrolysable_chloride} on
 * the oil carriers over the oil's kg, times {@link TagUnits#SODIUM_CHLORIDE_PER_CHLORINE} (the owner, 2026-11-22: no imperial
 * units, one unit per tag; no density enters). Every row's unit and scale is {@link TagUnits}'.</p>
 *
 * <p>The free water's rows are mg per kg of the aqueous liquid's water: its salt (the water carrier's {@code salt} and
 * {@code hydrolysable_chloride} as sodium chloride, the oil's basis), the strong acid and the base (each its compound's moles
 * plus its ion tag's, times the compound's molar mass) and the caustic; its hardness (as calcium carbonate), its neutral
 * dissolved salts (as sodium chloride), their total dissolved solids (the hardness, the dissolved salts and the salt row) and
 * its conductivity, µS/cm (batch 2026-12-04-steam-generation, WP1, plan 3.1: {@link TagUnits#CONDUCTIVITY_PER_TDS}). Its pH is {@link Speciation#acidSidePh} on the same
 * amounts, the inputs the wall's digest takes (Integrity.digest, CorrosionStandard.digest), so the pH follows from the rows.
 * A row is NaN where its tag is not on the axis, the oil (or the free water, for the water's rows) is below {@link #TRACE} of
 * the stock's moles, or its basis is 0.</p>
 */
public final class StockContents {
    private StockContents() {
    }

    /** The share of the stock's moles below which its oil liquid or its free water counts as none (CorrosionStandard.TRACE). */
    public static final double TRACE = 1e-9;

    /**
     * A tag axis with what the readings need, built once per model: the oil carriers, the rows' tag indices (-1 where the axis
     * lacks one), and the speciation plan's strong acid, its base and the caustic (-1 for none). {@code carbon} and
     * {@code hydrogen}: the atoms per molecule the H/C ratio counts, 0 for every carrier it leaves out ({@link #RATIO_CARBON}).
     */
    public record Axis(TagModel tags, boolean[] oil, int sulfur, int nickel, int vanadium, int asphaltenes, int resins,
                       int cracked, int salt, int hydrolysable, int fines, int acid, int acidCompound, int acidIon, int baseCompound, int baseIon, int caustic,
                       int hardness, int dissolvedSalts, int nitrogen, double[] carbon, double[] hydrogen, int taken, int given) {
        public Axis {
            Objects.requireNonNull(tags);
            if (oil.length != tags.carrierCount() || carbon.length != oil.length || hydrogen.length != oil.length) throw new IllegalArgumentException("stock contents: arrays on another axis than the tags'");
            oil = oil.clone();
            carbon = carbon.clone();
            hydrogen = hydrogen.clone();
        }

        /** An axis without the water's hardness and dissolved salts, the oil's nitrogen and its H/C ratio. */
        public Axis(TagModel tags, boolean[] oil, int sulfur, int nickel, int vanadium, int asphaltenes, int resins,
                    int cracked, int salt, int hydrolysable, int fines, int acid, int acidCompound, int acidIon, int baseCompound, int baseIon, int caustic) {
            this(tags, oil, sulfur, nickel, vanadium, asphaltenes, resins, cracked, salt, hydrolysable, fines, acid, acidCompound, acidIon, baseCompound, baseIon, caustic, -1, -1, -1, new double[oil.length], new double[oil.length], -1, -1);
        }

        /**
         * The axis of {@code tags} with {@code formulas} (atoms of C, H, N, O, S and optionally Cl per molecule, on its conserved
         * order).
         */
        public static Axis of(TagModel tags, double[][] formulas) {
            int n = tags.carrierCount();
            if (formulas.length != n) throw new IllegalArgumentException("stock contents: " + n + " carriers, " + formulas.length + " formulas");
            var oil = new boolean[n];
            double[] carbon = new double[n], hydrogen = new double[n];
            for (int c = 0; c < n; c++) {
                var f = formulas[c];
                oil[c] = c != tags.water() && f != null && f.length >= 5 && f[0] > 0 && f[2] == 0 && f[3] == 0 && f[4] == 0 && (f.length < 6 || f[5] == 0);
                if (oil[c] && f[0] >= RATIO_CARBON) { carbon[c] = f[0]; hydrogen[c] = f[1]; }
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
            return new Axis(tags, oil, tags.indexOf("sulfur"), tags.indexOf("nickel"), tags.indexOf("vanadium"), tags.indexOf("asphaltenes"),
                    tags.indexOf("resins"), tags.indexOf("cracked"), tags.indexOf("salt"), tags.indexOf("hydrolysable_chloride"), tags.indexOf("coke_fines"),
                    tags.indexOf("acid"), acidCompound, acidIon, baseCompound, baseIon, caustic, tags.indexOf("hardness"), tags.indexOf("dissolved_salts"), tags.indexOf("nitrogen"),
                    carbon, hydrogen, tags.indexOf("hydrogen_taken"), tags.indexOf("hydrogen_given"));
        }

        /** Water's ionisation constant at {@code kelvin} from the speciation plan; NaN where the axis has none (then no pH). */
        public double kw(double kelvin) {
            var plan = tags.speciation();
            return plan == null ? Double.NaN : plan.water().constant(kelvin);
        }
    }

    /**
     * One stock: its tags (null: its default contents, {@code tags.defaults(moles)}), its moles on the conserved axis (the water
     * last), its oil liquid's moles, its aqueous liquid's moles and water (kg), water's ionisation constant at its
     * temperature (NaN: no pH), and that temperature, K (batch 2026-12-04-steam-generation, plan 3.1a: the carbonate's constants
     * of a hard water's pH; NaN: a hard water reads no pH).
     */
    public record Stock(@Nullable TagSet tags, double[] moles, double oilLiquidMoles, double aqueousMoles, double aqueousWaterKg, double kw, double kelvin) {
        public Stock { Objects.requireNonNull(moles); }
        /** A stock without its temperature: a water with hardness reads no pH. */
        public Stock(@Nullable TagSet tags, double[] moles, double oilLiquidMoles, double aqueousMoles, double aqueousWaterKg, double kw) {
            this(tags, moles, oilLiquidMoles, aqueousMoles, aqueousWaterKg, kw, Double.NaN);
        }
    }

    /**
     * The readings (NaN for none): sulfur, asphaltenes, resins and {@code cracked} (with {@code cracked_paid}), wt% of the oil; nickel, vanadium,
     * hydrolysable chloride (as Cl) and coke fines, mg per kg of oil; the acid number, mg KOH per g; salt, mg of sodium chloride
     * per kg of oil (the chlorine of the salt and the hydrolysable chloride, {@link TagUnits#salt}); {@code ph}, the free
     * water's pH on the law's acid side ({@link #ph}: the wall's pH, not the full speciation's), a result of the free water's
     * rows; the free water's rows, mg per kg of the free water: {@code waterSalt} (the water's salt and hydrolysable chloride
     * as sodium chloride, the oil's salt basis), {@code waterAcid} (the strong acid as its compound, its molecules and its
     * ions), {@code waterBase} (the base likewise) and {@code waterCaustic}. {@code stated} is false where the stock had no tags
     * and its default contents were read. Then the free water's {@code waterHardness} (as calcium carbonate),
     * {@code waterDissolvedSalts} (as sodium chloride) and {@code waterTds} (their sum with {@code waterSalt}), mg per kg of the
     * free water, and {@code waterConductivity}, µS/cm (batch 2026-12-04-steam-generation, WP1). Last the oil's bound
     * {@code nitrogen}, wt% of the oil, and {@code hydrogenCarbon}, its hydrogen atoms per carbon atom ({@link #hydrogenCarbon};
     * batch 2026-12-25-reactor-readings).
     */
    public record Reading(double sulfur, double nickel, double vanadium, double asphaltenes, double resins, double cracked, double hydrolysableChloride,
                          double cokeFines, double acidNumber, double salt, double ph, double waterSalt, double waterAcid, double waterBase,
                          double waterCaustic, boolean stated, double waterHardness, double waterDissolvedSalts, double waterTds, double waterConductivity,
                          double nitrogen, double hydrogenCarbon) {
        /** Readings without the water's hardness, dissolved salts, total dissolved solids and conductivity, and the oil's nitrogen and H/C ratio (NaN: none). */
        public Reading(double sulfur, double nickel, double vanadium, double asphaltenes, double resins, double cracked, double hydrolysableChloride,
                       double cokeFines, double acidNumber, double salt, double ph, double waterSalt, double waterAcid, double waterBase,
                       double waterCaustic, boolean stated) {
            this(sulfur, nickel, vanadium, asphaltenes, resins, cracked, hydrolysableChloride, cokeFines, acidNumber, salt, ph, waterSalt, waterAcid, waterBase,
                    waterCaustic, stated, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
        /** Whether the stock showed an oil (its rows are numbers). */
        public boolean oil() { return !Double.isNaN(sulfur) || !Double.isNaN(asphaltenes) || !Double.isNaN(salt); }
        /** Whether the stock showed free water (a water row or the pH is a number). */
        public boolean water() {
            return !Double.isNaN(ph) || !Double.isNaN(waterSalt) || !Double.isNaN(waterAcid) || !Double.isNaN(waterBase) || !Double.isNaN(waterCaustic)
                    || !Double.isNaN(waterHardness) || !Double.isNaN(waterDissolvedSalts) || !Double.isNaN(waterTds);
        }
        /** These readings with {@code value} as the free water's pH (a column's sour water reads the column's own). */
        public Reading withPh(double value) {
            return new Reading(sulfur, nickel, vanadium, asphaltenes, resins, cracked, hydrolysableChloride, cokeFines, acidNumber, salt, value,
                    waterSalt, waterAcid, waterBase, waterCaustic, stated, waterHardness, waterDissolvedSalts, waterTds, waterConductivity, nitrogen, hydrogenCarbon);
        }
        /** These readings as a stock's default contents ({@code stated} false). */
        public Reading asDefault() {
            return new Reading(sulfur, nickel, vanadium, asphaltenes, resins, cracked, hydrolysableChloride, cokeFines, acidNumber, salt, ph,
                    waterSalt, waterAcid, waterBase, waterCaustic, false, waterHardness, waterDissolvedSalts, waterTds, waterConductivity, nitrogen, hydrogenCarbon);
        }
    }

    /** The kg of the oil carriers in {@code moles}: the basis of every oil row. */
    public static double oilKg(Axis axis, double[] moles) {
        var model = axis.tags();
        double kg = 0;
        for (int c = 0; c < moles.length && c < axis.oil().length; c++) if (axis.oil()[c]) kg += amount(moles[c]) * model.molarMassAt(c);
        return kg;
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
        double oilKg = oilKg(axis, moles);
        boolean basis = oil && oilKg > 0 && Double.isFinite(oilKg);
        double chlorine = sum(axis, held, axis.salt()) + sum(axis, held, axis.hydrolysable());
        double salt = !basis || axis.salt() < 0 ? Double.NaN : TagUnits.salt(chlorine, oilKg);
        // The free water's rows and its pH from one count of the acid, the base and the caustic (owner, 2026-12-07: the pH a
        // result of the contents).
        double waterKg = stock.aqueousWaterKg();
        boolean water = wet && waterKg > 0 && Double.isFinite(waterKg);
        var ions = water ? ions(axis, held, moles) : null;
        double ph = ions == null ? Double.NaN : ions.ph(waterKg, stock.kw(), stock.kelvin());
        int w = model.water();
        double waterChlorine = (axis.salt() < 0 ? 0 : amount(held.get(axis.salt(), w))) + (axis.hydrolysable() < 0 ? 0 : amount(held.get(axis.hydrolysable(), w)));
        double waterSalt = !water || axis.salt() < 0 && axis.hydrolysable() < 0 ? Double.NaN : TagUnits.WATER_SALT.scale() * TagUnits.SODIUM_CHLORIDE_PER_CHLORINE * waterChlorine / waterKg;
        double waterAcid = ions == null || axis.acidCompound() < 0 ? Double.NaN : TagUnits.WATER_ACID.scale() * model.molarMassAt(axis.acidCompound()) * ions.acid() / waterKg;
        double waterBase = ions == null || axis.baseCompound() < 0 ? Double.NaN : TagUnits.WATER_BASE.scale() * model.molarMassAt(axis.baseCompound()) * ions.base() / waterKg;
        double waterCaustic = ions == null || axis.caustic() < 0 ? Double.NaN : TagUnits.WATER_CAUSTIC.scale() * ions.causticKg() / waterKg;
        // WP1 (plan 3.1): the hardness, the neutral salts, and the total dissolved solids, which the salt row joins.
        double hardnessKg = axis.hardness() < 0 ? 0 : amount(held.get(axis.hardness(), w)), dissolvedKg = axis.dissolvedSalts() < 0 ? 0 : amount(held.get(axis.dissolvedSalts(), w));
        double waterHardness = !water || axis.hardness() < 0 ? Double.NaN : TagUnits.WATER_HARDNESS.scale() * hardnessKg / waterKg;
        double waterDissolved = !water || axis.dissolvedSalts() < 0 ? Double.NaN : TagUnits.WATER_DISSOLVED_SALTS.scale() * dissolvedKg / waterKg;
        boolean solids = water && (axis.salt() >= 0 || axis.hydrolysable() >= 0 || axis.hardness() >= 0 || axis.dissolvedSalts() >= 0);
        double tdsKg = hardnessKg + dissolvedKg + TagUnits.SODIUM_CHLORIDE_PER_CHLORINE * waterChlorine;
        double waterTds = solids ? TagUnits.WATER_TDS.scale() * tdsKg / waterKg : Double.NaN;
        double waterConductivity = solids ? TagUnits.WATER_CONDUCTIVITY.scale() * tdsKg / waterKg : Double.NaN;
        // T3 stage 2: the cracked row counts what a hot coil cracked and paid the heat of too (cracked_paid).
        double cracked = axis.cracked() < 0 || !basis ? Double.NaN : TagUnits.CRACKED.scale() * (sum(axis, held, axis.cracked()) + sum(axis, held, model.indexOf(CrackingPlan.PAID))) / oilKg;
        return new Reading(row(axis, held, axis.sulfur(), oilKg, basis, TagUnits.SULFUR), row(axis, held, axis.nickel(), oilKg, basis, TagUnits.NICKEL),
                row(axis, held, axis.vanadium(), oilKg, basis, TagUnits.VANADIUM), row(axis, held, axis.asphaltenes(), oilKg, basis, TagUnits.ASPHALTENES),
                row(axis, held, axis.resins(), oilKg, basis, TagUnits.RESINS), cracked,
                row(axis, held, axis.hydrolysable(), oilKg, basis, TagUnits.HYDROLYSABLE), row(axis, held, axis.fines(), oilKg, basis, TagUnits.FINES),
                row(axis, held, axis.acid(), oilKg, basis, TagUnits.ACID), salt, ph, waterSalt, waterAcid, waterBase, waterCaustic, stated,
                waterHardness, waterDissolved, waterTds, waterConductivity, row(axis, held, axis.nitrogen(), oilKg, basis, TagUnits.NITROGEN),
                basis ? hydrogenCarbon(axis, held, moles) : Double.NaN);
    }

    /** The H/C ratio counts the oil's molecules from this many carbons up, as an analysis of a stabilised liquid does: the gases dissolved in it or over it would raise it. */
    public static final int RATIO_CARBON = 5;
    /** Kg per mole of hydrogen atoms. */
    private static final double HYDROGEN_ATOM = com.wormzjl.icheme.science.reaction.Cracking.HYDROGEN_MASS / 1000;

    /**
     * Hydrogen atoms per carbon atom of the oil from {@link #RATIO_CARBON} carbons up: its formulas' atoms, with the hydrogen it
     * holds above them ({@code hydrogen_taken}, over a catalyst) and less what its cracking gave ({@code hydrogen_given}). NaN
     * where the oil has no such molecule.
     */
    static double hydrogenCarbon(Axis axis, TagSet held, double[] moles) {
        double c = 0, h = 0;
        for (int i = 0; i < moles.length; i++) {
            if (!(axis.carbon()[i] > 0)) continue;
            c += amount(moles[i]) * axis.carbon()[i];
            h += amount(moles[i]) * axis.hydrogen()[i];
            if (axis.taken() >= 0) h += amount(held.get(axis.taken(), i)) / HYDROGEN_ATOM;
            if (axis.given() >= 0) h -= amount(held.get(axis.given(), i)) / HYDROGEN_ATOM;
        }
        return c > 0 ? Math.max(0, h) / c : Double.NaN;
    }

    /**
     * The free water's acid, base and caustic as the pH takes them: {@code acid} the strong acid's compound moles plus its ion
     * tag's (a debt taken off), never below 0, mol; {@code base} likewise; {@code caustic} the caustic tag's mol and
     * {@code causticKg} its kg, a debt counting 0; {@code alkalinity} the water's bicarbonate alkalinity, eq: its hardness in any
     * form, {@link Speciation#ALKALINITY_PER_HARDNESS} per mole (batch 2026-12-04-steam-generation, plan 3.1a).
     */
    record Ions(double acid, double base, double caustic, double causticKg, double alkalinity) {
        /**
         * The free water's pH on the law's acid side, the one place the readings take it (owner, 2026-11-18: "Keep wall's
         * pH"): {@link Speciation#acidSidePh(double, double, double, double, double, double, double)} on these amounts, the free
         * water's kg and its temperature, the inputs the wall's digest takes. Without alkalinity exact while the acid is in
         * excess; at exact neutralisation it reads 7.00 where the full speciation gives 5.90 (plan 7.4). NaN where {@code kw} is
         * NaN.
         */
        double ph(double waterKg, double kw, double kelvin) {
            return Speciation.acidSidePh(acid, base, caustic, alkalinity, waterKg, kw, kelvin);
        }
    }

    /** The free water's {@link Ions} in {@code held} and {@code moles}; null where the axis has no acid, base, caustic or hardness. */
    static @Nullable Ions ions(Axis axis, TagSet held, double[] moles) {
        if (axis.acidIon() < 0 && axis.baseIon() < 0 && axis.caustic() < 0 && axis.hardness() < 0) return null;
        var model = axis.tags();
        double a = (axis.acidCompound() < 0 ? 0 : amount(moles[axis.acidCompound()])) + finite(model.mol(held, axis.acidIon()));
        double b = (axis.baseCompound() < 0 ? 0 : amount(moles[axis.baseCompound()])) + finite(model.mol(held, axis.baseIon()));
        double caustic = amount(finite(model.mol(held, axis.caustic())));
        double causticKg = axis.caustic() < 0 ? 0 : amount(held.total(axis.caustic()));
        double alkalinity = Speciation.ALKALINITY_PER_HARDNESS * amount(finite(model.mol(held, axis.hardness())));
        return new Ions(amount(a), amount(b), caustic, causticKg, alkalinity);
    }

    /** Tag {@code t}'s kg on the oil carriers of {@code held}, times {@code scale}, over {@code oilKg}; NaN without the tag or a basis. */
    private static double row(Axis axis, TagSet held, int t, double oilKg, boolean basis, TagUnits.Unit unit) {
        if (t < 0 || !basis) return Double.NaN;
        return unit.scale() * sum(axis, held, t) / oilKg;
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
