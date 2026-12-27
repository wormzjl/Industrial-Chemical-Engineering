package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.aqueous.WaterReader;
import java.util.Collections;
import java.util.List;

/**
 * The corrosion standard of one compound list (batch 2026-11-16-fouling-corrosion, plan section 6.1), built once per
 * list as {@code HazardStandard} is: per compound its molar mass, its sulfur (wt%), acid number and fouling number, and
 * the indices of hydrogen sulfide, carbon dioxide, sulfur dioxide, ammonia, oxygen, hydrogen and water,
 * each found by its exact formula (C, H, N, O, S atoms per molecule, the
 * catalog's order, and chlorine sixth) as {@code Releases.so2Reference} finds SO2: the gases the mechanisms are named after. What the water
 * makes of them, its pH and its amines are its {@link WaterReader}'s. A
 * compound whose formula holds sulfur takes its sulfur from the formula ({@code 32.06 g/mol × S / M}); one without (a
 * crude cut, whose formula is CHx) takes its {@code corrosion} sub-record's. A list without such records reads sulfur 0.
 * An island's own list has other indices than the world's: build a standard per list, never share indices across lists.
 * Immutable; no Minecraft types.
 */
public final class CorrosionStandard {
    /** The molar mass of sulfur, kg/mol. */
    static final double SULFUR_MOLAR_MASS = 32.06e-3;
    /** The share of the total moles above which a liquid counts as present. */
    public static final double TRACE = 1e-9;
    /** Pa per bar. */
    static final double BAR = 1e5;
    private static final int C = 0, H = 1, N = 2, O = 3, S = 4;

    private final double[] molarMass, sulfur, acid, fouling;
    /** Whether compound {@code i}'s sulfur is its formula's, which a stock's contents never replace. */
    private final boolean[] formulaSulfur;
    private final int h2s, co2, so2, nh3, o2, h2, water;
    private final WaterReader chemistry;
    /** The molar mass of a strong acid's anion, chloride, kg/mol. */
    private static final double ANION_MOLAR_MASS = 35.453e-3;

    /**
     * All arrays have one length, one entry per compound, in the list's order.
     *
     * @param molarMasses kg/mol, positive and finite
     * @param formulas    atoms of C, H, N, O and S per molecule (five entries each; all 0 for a record without a formula)
     * @param sulfurMassPercent each compound's {@code corrosion} sulfur, wt% (0 where it has no sub-record); a formula with sulfur overrides it
     * @param acidNumbers each compound's acid number, mg KOH/g (0 where none)
     * @param foulingNumbers each compound's fouling number, m²K/W (0 where none)
     * @param chemistry the reader of the list's water
     */
    public CorrosionStandard(double[] molarMasses, double[][] formulas, double[] sulfurMassPercent, double[] acidNumbers,
                             double[] foulingNumbers, WaterReader chemistry) {
        this.chemistry = chemistry;
        int n = molarMasses.length;
        if (formulas.length != n || sulfurMassPercent.length != n || acidNumbers.length != n || foulingNumbers.length != n)
            throw new IllegalArgumentException("corrosion standard: every array needs " + n + " entries");
        molarMass = molarMasses.clone();
        sulfur = new double[n];
        formulaSulfur = new boolean[n];
        acid = values(acidNumbers, "acid number");
        fouling = values(foulingNumbers, "fouling number");
        var given = values(sulfurMassPercent, "sulfur");
        int ih2s = -1, ico2 = -1, iso2 = -1, inh3 = -1, io2 = -1, ih2 = -1, iwater = -1;
        for (int i = 0; i < n; i++) {
            if (!(molarMass[i] > 0) || !Double.isFinite(molarMass[i]))
                throw new IllegalArgumentException("corrosion standard: compound " + i + " needs a positive molar mass");
            var f = formulas[i];
            if (f == null || f.length < 5) throw new IllegalArgumentException("corrosion standard: compound " + i + " needs five formula atoms");
            formulaSulfur[i] = f[S] > 0;
            sulfur[i] = f[S] > 0 ? Math.min(100, 100 * SULFUR_MOLAR_MASS * f[S] / molarMass[i]) : given[i];
            if (ih2s < 0 && is(f, 0, 2, 0, 0, 1)) ih2s = i;
            if (ico2 < 0 && is(f, 1, 0, 0, 2, 0)) ico2 = i;
            if (iso2 < 0 && is(f, 0, 0, 0, 2, 1)) iso2 = i;
            if (inh3 < 0 && is(f, 0, 3, 1, 0, 0)) inh3 = i;
            if (io2 < 0 && is(f, 0, 0, 0, 2, 0)) io2 = i;
            if (ih2 < 0 && is(f, 0, 2, 0, 0, 0)) ih2 = i;
            if (iwater < 0 && is(f, 0, 2, 0, 1, 0)) iwater = i;
        }
        h2s = ih2s; co2 = ico2; so2 = iso2; nh3 = inh3; o2 = io2; h2 = ih2; water = iwater;
    }

    /** A standard without the water's chemistry: no pH, no ions and no amine. */
    public CorrosionStandard(double[] molarMasses, double[][] formulas, double[] sulfurMassPercent, double[] acidNumbers, double[] foulingNumbers) {
        this(molarMasses, formulas, sulfurMassPercent, acidNumbers, foulingNumbers, WaterReader.of(AqueousRecords.NONE, Collections.nCopies(molarMasses.length, "")));
    }

    private static boolean is(double[] f, double c, double h, double n, double o, double s) {
        // A sixth atom (chlorine, WP4b-1) matches none of the compounds named here.
        return f[C] == c && f[H] == h && f[N] == n && f[O] == o && f[S] == s && (f.length < 6 || f[5] == 0);
    }

    private static double[] values(double[] values, String label) {
        var out = values.clone();
        for (int i = 0; i < out.length; i++)
            if (!(out[i] >= 0) || !Double.isFinite(out[i]))
                throw new IllegalArgumentException("corrosion standard: " + label + " of compound " + i + " must be finite and not negative");
        return out;
    }

    /** The number of compounds. */
    public int size() { return molarMass.length; }

    /** The index of the water found by its formula, -1 for none. */
    public int water() { return water; }

    /** The reader of the list's water. */
    public WaterReader chemistry() { return chemistry; }

    /** The amines of an aqueous liquid of {@code moles} with the strong acid {@code read}; null without one. */
    private CorrosionDigest.Solvent solvent(double[] moles, WaterReader.Balance read) {
        var amines = water < 0 ? null : chemistry.amines(moles, molarMass);
        if (amines == null) return null;
        double mass = 0;
        for (int i = 0; i < moles.length; i++) mass += amount(moles[i]) * molarMass[i];
        double salts = read.anions() * ANION_MOLAR_MASS;
        double carbon = chemistry.bound(moles, co2) + held(moles, co2), sulfur = chemistry.bound(moles, h2s) + held(moles, h2s), acids = read.left() + carbon + sulfur;
        return new CorrosionDigest.Solvent(amines.primary(), amines.limit(), 100 * amines.kilograms() / (amines.kilograms() + held(moles, water) * molarMass[water]),
                carbon / amines.moles(), sulfur / amines.moles(), 100 * salts / (mass + salts), acids > amines.moles() ? 1 - amines.moles() / acids : 0);
    }

    private static double held(double[] moles, int i) {
        return i < 0 ? 0 : amount(moles[i]);
    }

    /** Compound {@code i}'s sulfur, wt%: from its formula when that holds sulfur, else from its sub-record. */
    public double sulfur(int i) { return sulfur[i]; }

    /** Compound {@code i}'s static acid number, mg KOH/g (WP7e: a part of several products weighs it with its tagged ones). */
    public double acidNumber(int i) { return acid[i]; }

    /**
     * The digest of a state (plan section 6.1): {@code p_i = y_i P} in bar on the overall {@code moles}; {@code oil} and
     * {@code wet} when {@code oilMoles} and {@code aqueousMoles} (either may be null: none) sum above {@link #TRACE} of
     * the total; the sulfur, acid and fouling numbers mass-weighted over the oil liquid. Negative, NaN and infinite
     * amounts count as 0; a non-finite temperature or pressure reads 0; an empty state is {@link CorrosionDigest#EMPTY}. It
     * solves the water, as the next one does: for who makes the state.
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles) {
        return digest(moles, temperature, pressurePa, oilMoles, aqueousMoles, null, null, WaterReader.Ions.NONE);
    }

    /**
     * {@link #digest(double[], double, double, double[], double[])} of a stock with its own contents (batch
     * 2026-11-16-solute-reaction-system, WP3a): {@code sulfurContent} and {@code acidContent} are kg of sulfur and kg of KOH
     * equivalent per kg of each compound, in the list's order, or null for the standard's static values. A compound's sulfur
     * is its formula's where that holds sulfur, else {@code 100 × sulfurContent[i]} wt%; its acid number is
     * {@code 1000 × acidContent[i]} mg KOH/g. Both are bound contents, the same in every phase, so the oil liquid's compound
     * has the stock's. A negative, NaN or infinite content counts as 0. Both null: the static digest, bit for bit.
     *
     * <p>{@code ions} are the stock's, mol on the basis of {@code moles}. A gas's partial pressure counts them, so what the water holds as
     * ions attacks as it did as a gas. The water's pH and the acid its bases leave are the {@link WaterReader}'s. {@code steam} where the
     * vapour's water (the water's moles less its oil and aqueous moles) is above {@link #TRACE} of the total.</p>
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles,
                                  double[] sulfurContent, double[] acidContent, WaterReader.Ions ions) {
        if (moles.length != size() || oilMoles != null && oilMoles.length != size() || aqueousMoles != null && aqueousMoles.length != size()) throw lists();
        double all = 0, wet = 0;
        if (aqueousMoles != null) for (int i = 0; i < size(); i++) { all += amount(moles[i]); wet += amount(aqueousMoles[i]); }
        double ph = !(wet > TRACE * (all + chemistry.ions(ions))) || water < 0 ? Double.NaN
                : chemistry.pH(moles, oilMoles, aqueousMoles, ions, amount(aqueousMoles[water]) * molarMass[water], temperature, pressurePa);
        return digest(moles, temperature, pressurePa, oilMoles, aqueousMoles, sulfurContent, acidContent, ions, ph);
    }

    private IllegalArgumentException lists() { return new IllegalArgumentException("corrosion standard: amounts on another list than its " + size() + " compounds"); }

    /** The same with the pH {@code ph} that the state's maker read (NaN for none: no acid chloride attacks): sums alone, no solve. */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles,
                                  double[] sulfurContent, double[] acidContent, WaterReader.Ions ions, double ph) {
        int n = size();
        if (moles.length != n || oilMoles != null && oilMoles.length != n || aqueousMoles != null && aqueousMoles.length != n
                || sulfurContent != null && sulfurContent.length != n || acidContent != null && acidContent.length != n)
            throw lists();
        double total = 0, oil = 0, wet = 0, mass = 0, sulfurMass = 0, acidMass = 0;
        for (int i = 0; i < n; i++) {
            total += amount(moles[i]);
            if (aqueousMoles != null) wet += amount(aqueousMoles[i]);
            if (oilMoles != null) {
                double x = amount(oilMoles[i]);
                oil += x;
                double m = x * molarMass[i];
                mass += m;
                sulfurMass += m * (sulfurContent == null || formulaSulfur[i] ? sulfur[i] : 100 * amount(sulfurContent[i]));
                acidMass += m * (acidContent == null ? acid[i] : 1000 * amount(acidContent[i]));
            }
        }
        total += chemistry.ions(ions);
        if (!(total > 0) || !Double.isFinite(total)) return CorrosionDigest.EMPTY;
        double t = Double.isFinite(temperature) && temperature > 0 ? temperature : 0;
        double p = Double.isFinite(pressurePa) && pressurePa > 0 ? pressurePa / BAR : 0;
        boolean hasOil = oil > TRACE * total && mass > 0 && Double.isFinite(mass);
        boolean isWet = wet > TRACE * total;
        boolean strongAcid = false;
        CorrosionDigest.Solvent solvent = null;
        if (isWet) {
            var read = chemistry.balance(moles, oilMoles, aqueousMoles, ions, pressurePa);
            strongAcid = read.strongAcid() > 0;
            solvent = solvent(aqueousMoles, read);
        }
        boolean steam = false;
        if (water >= 0) {
            double vapour = amount(moles[water]) - (oilMoles == null ? 0 : amount(oilMoles[water])) - (aqueousMoles == null ? 0 : amount(aqueousMoles[water]));
            steam = vapour > TRACE * total;
        }
        return new CorrosionDigest(t, isWet, hasOil,
                hasOil ? sulfurMass / mass : 0, hasOil ? acidMass / mass : 0,
                partial(moles, ions, h2s, total, p), partial(moles, ions, co2, total, p), partial(moles, ions, so2, total, p),
                partial(moles, ions, nh3, total, p), partial(moles, ions, o2, total, p), partial(moles, ions, h2, total, p), isWet ? ph : Double.NaN, steam, strongAcid, solvent);
    }

    private static double amount(double x) {
        return x > 0 && x < Double.POSITIVE_INFINITY ? x : 0;
    }

    private double partial(double[] moles, WaterReader.Ions ions, int i, double total, double pressureBar) {
        return chemistry.whole(moles, ions, i) / total * pressureBar;
    }
}
