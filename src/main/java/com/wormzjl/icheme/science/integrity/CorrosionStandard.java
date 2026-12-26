package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.solute.Speciation;

/**
 * The corrosion standard of one compound list (batch 2026-11-16-fouling-corrosion, plan section 6.1), built once per
 * list as {@code HazardStandard} is: per compound its molar mass, its sulfur (wt%), acid number and fouling number, and
 * the indices of hydrogen sulfide, carbon dioxide, sulfur dioxide, ammonia, oxygen, hydrogen, water and hydrogen chloride
 * (WP5: H 1 and the sixth atom, chlorine, 1), each found by its exact formula (C, H, N, O, S atoms per molecule, the
 * catalog's order, and chlorine sixth) as {@code Releases.so2Reference} finds SO2. A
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
    private final int h2s, co2, so2, nh3, o2, h2, water, hcl;
    /** The formulas (C, H, N, O, S) of each amine of {@link CorrosionDigest.Amine}: free, with carbon dioxide bound, with hydrogen sulfide bound. */
    private static final double[][][] AMINES = {{{2, 7, 1, 1, 0}, {3, 7, 1, 3, 0}, {2, 9, 1, 1, 1}}, {{4, 11, 1, 2, 0}, {5, 11, 1, 4, 0}, {4, 13, 1, 2, 1}},
            {{5, 13, 1, 2, 0}, {6, 13, 1, 4, 0}, {5, 15, 1, 2, 1}}};
    /** Per amine the places of its three compounds, -1 for none on the list; null where the list holds no amine. */
    private final int[][] amines;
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
     */
    public CorrosionStandard(double[] molarMasses, double[][] formulas, double[] sulfurMassPercent, double[] acidNumbers,
                             double[] foulingNumbers) {
        int n = molarMasses.length;
        if (formulas.length != n || sulfurMassPercent.length != n || acidNumbers.length != n || foulingNumbers.length != n)
            throw new IllegalArgumentException("corrosion standard: every array needs " + n + " entries");
        molarMass = molarMasses.clone();
        sulfur = new double[n];
        formulaSulfur = new boolean[n];
        acid = values(acidNumbers, "acid number");
        fouling = values(foulingNumbers, "fouling number");
        var given = values(sulfurMassPercent, "sulfur");
        int ih2s = -1, ico2 = -1, iso2 = -1, inh3 = -1, io2 = -1, ih2 = -1, iwater = -1, ihcl = -1;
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
            if (ihcl < 0 && f.length >= 6 && f[5] == 1 && f[C] == 0 && f[H] == 1 && f[N] == 0 && f[O] == 0 && f[S] == 0) ihcl = i;
        }
        var places = new int[AMINES.length][3];
        boolean any = false;
        for (int a = 0; a < places.length; a++) for (int part = 0; part < 3; part++) {
            places[a][part] = -1;
            var f = AMINES[a][part];
            for (int i = 0; i < n && places[a][part] < 0; i++) if (is(formulas[i], f[C], f[H], f[N], f[O], f[S])) places[a][part] = i;
            any |= part == 0 && places[a][0] >= 0;
        }
        amines = any ? places : null;
        h2s = ih2s; co2 = ico2; so2 = iso2; nh3 = inh3; o2 = io2; h2 = ih2; water = iwater; hcl = ihcl;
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

    /** The index of hydrogen chloride found by its formula, -1 for none (WP5). */
    public int hydrogenChloride() { return hcl; }

    /** The index of ammonia found by its formula, -1 for none. */
    public int ammonia() { return nh3; }

    /**
     * The part of a liquid of {@code moles} that is its amine solvent: the water, the amine with its bound compounds and the two
     * molecular gases; null where it holds no amine, or of water and amine no more than a trace ({@link #TRACE}).
     */
    public double[] solventPart(double[] moles) {
        if (solvent(moles, 0) == null) return null;
        var out = new double[size()];
        double total = 0, solvent = held(moles, water);
        out[water] = moles[water];
        for (double n : moles) total += amount(n);
        for (var a : amines) for (int i : a) if (i >= 0) { out[i] = moles[i]; solvent += held(moles, i); }
        if (!(solvent > TRACE * total)) return null;
        for (int i : new int[] {co2, h2s}) if (i >= 0) out[i] = moles[i];
        return out;
    }

    /** {@link #solvent(double[], double, double)} of an acid no base takes. */
    private CorrosionDigest.Solvent solvent(double[] moles, double anion) {
        return solvent(moles, anion, anion);
    }

    /**
     * The amine solvent of an aqueous liquid of {@code moles} with {@code anion} mol of a strong acid's anion, of which
     * {@code acid} mol is left to the amine after the liquid's other bases: its largest amine; null without amine.
     */
    private CorrosionDigest.Solvent solvent(double[] moles, double anion, double acid) {
        if (amines == null || water < 0 || moles == null) return null;
        int best = -1;
        double most = 0;
        for (int a = 0; a < amines.length; a++) {
            if (amines[a][0] < 0) continue;
            double held = held(moles, amines[a][0]) + held(moles, amines[a][1]) + held(moles, amines[a][2]);
            if (held > most) { most = held; best = a; }
        }
        if (best < 0) return null;
        double amine = most * molarMass[amines[best][0]], strength = 100 * amine / (amine + held(moles, water) * molarMass[water]);
        double mass = 0;
        for (int i = 0; i < moles.length; i++) mass += amount(moles[i]) * molarMass[i];
        double salts = amount(anion) * ANION_MOLAR_MASS;
        double carbon = held(moles, amines[best][1]) + held(moles, co2), sulfur = held(moles, amines[best][2]) + held(moles, h2s), acids = amount(acid) + carbon + sulfur;
        return new CorrosionDigest.Solvent(CorrosionDigest.Amine.values()[best], strength, carbon / most, sulfur / most, 100 * salts / (mass + salts),
                acids > most ? 1 - most / acids : 0);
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
     * amounts count as 0; a non-finite temperature or pressure reads 0; an empty state is {@link CorrosionDigest#EMPTY}.
     * Allocates the record only.
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles) {
        return digest(moles, temperature, pressurePa, oilMoles, aqueousMoles, null, null);
    }

    /**
     * {@link #digest(double[], double, double, double[], double[])} of a stock with its own contents (batch
     * 2026-11-16-solute-reaction-system, WP3a): {@code sulfurContent} and {@code acidContent} are kg of sulfur and kg of KOH
     * equivalent per kg of each compound, in the list's order, or null for the standard's static values. A compound's sulfur
     * is its formula's where that holds sulfur, else {@code 100 × sulfurContent[i]} wt%; its acid number is
     * {@code 1000 × acidContent[i]} mg KOH/g. Both are bound contents, the same in every phase, so the oil liquid's compound
     * has the stock's. A negative, NaN or infinite content counts as 0. Both null: the static digest, bit for bit.
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles,
                                  double[] sulfurContent, double[] acidContent) {
        return digest(moles, temperature, pressurePa, oilMoles, aqueousMoles, sulfurContent, acidContent, Double.NaN, 0, 0, 0);
    }

    /**
     * {@link #digest(double[], double, double, double[], double[], double[], double[])} with the pH of the aqueous liquid
     * (batch 2026-11-16-solute-reaction-system, WP5): {@code acidAccountMol}, {@code baseAccountMol} and
     * {@code causticMol} the stock's ion accounts and caustic, mol on the basis of {@code moles} (the caller's: they are tags,
     * which the standard does not know), signed; {@code kw} water's product at {@code temperature}. {@code A} is hydrogen
     * chloride's moles plus the acid account, {@code B} ammonia's plus the base account, {@code W} the aqueous liquid's
     * water, kg ({@link Speciation#acidSidePh}). {@code kw} NaN: no pH. {@code steam} where the vapour's water (the water's
     * moles less its oil and aqueous moles) is above {@link #TRACE} of the total.
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles,
                                  double[] sulfurContent, double[] acidContent, double kw, double acidAccountMol, double baseAccountMol,
                                  double causticMol) {
        return digest(moles, temperature, pressurePa, oilMoles, aqueousMoles, sulfurContent, acidContent, kw, acidAccountMol, baseAccountMol, causticMol, 0);
    }

    /**
     * {@link #digest(double[], double, double, double[], double[], double[], double[], double, double, double, double)} with the
     * stock's hardness, {@code hardnessMol} on the basis of {@code moles} (batch 2026-12-04-steam-generation, plan 3.1a): the
     * aqueous liquid's bicarbonate alkalinity, {@link Speciation#ALKALINITY_PER_HARDNESS} eq per mole, in the pH
     * ({@link Speciation#acidSidePh(double, double, double, double, double, double, double)} at {@code temperature}). 0: the
     * digest before it, bit for bit.
     */
    public CorrosionDigest digest(double[] moles, double temperature, double pressurePa, double[] oilMoles, double[] aqueousMoles,
                                  double[] sulfurContent, double[] acidContent, double kw, double acidAccountMol, double baseAccountMol,
                                  double causticMol, double hardnessMol) {
        int n = size();
        if (moles.length != n || oilMoles != null && oilMoles.length != n || aqueousMoles != null && aqueousMoles.length != n
                || sulfurContent != null && sulfurContent.length != n || acidContent != null && acidContent.length != n)
            throw new IllegalArgumentException("corrosion standard: amounts on another list than its " + n + " compounds");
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
        if (!(total > 0) || !Double.isFinite(total)) return CorrosionDigest.EMPTY;
        double t = Double.isFinite(temperature) && temperature > 0 ? temperature : 0;
        double p = Double.isFinite(pressurePa) && pressurePa > 0 ? pressurePa / BAR : 0;
        boolean hasOil = oil > TRACE * total && mass > 0 && Double.isFinite(mass);
        boolean isWet = wet > TRACE * total;
        double ph = Double.NaN;
        boolean strongAcid = false;
        double a = (hcl < 0 ? 0 : amount(moles[hcl])) + finite(acidAccountMol), b = (nh3 < 0 ? 0 : amount(moles[nh3])) + finite(baseAccountMol);
        // In an amine that holds all the acid, a strong one is the amine's salt: no pH of a water without the amine.
        var solvent = isWet ? solvent(aqueousMoles, a, Speciation.netStrongAcid(a, b, finite(causticMol))) : null;
        if ((solvent == null || solvent.unheld() > 0) && isWet && water >= 0 && aqueousMoles != null && kw > 0) {
            ph = Speciation.acidSidePh(a, b, finite(causticMol), Speciation.ALKALINITY_PER_HARDNESS * amount(hardnessMol),
                    amount(aqueousMoles[water]) * molarMass[water], kw, t);
            // Q7 B: the same netting (the caustic, then the base up to the acid); hot neutral water reads under the onset.
            strongAcid = Speciation.netStrongAcid(a, b, finite(causticMol)) > 0;
        }
        boolean steam = false;
        if (water >= 0) {
            double vapour = amount(moles[water]) - (oilMoles == null ? 0 : amount(oilMoles[water])) - (aqueousMoles == null ? 0 : amount(aqueousMoles[water]));
            steam = vapour > TRACE * total;
        }
        return new CorrosionDigest(t, isWet, hasOil,
                hasOil ? sulfurMass / mass : 0, hasOil ? acidMass / mass : 0,
                partial(moles, h2s, total, p), partial(moles, co2, total, p), partial(moles, so2, total, p),
                partial(moles, nh3, total, p), partial(moles, o2, total, p), partial(moles, h2, total, p), ph, steam, strongAcid, solvent);
    }

    private static double finite(double x) {
        return Double.isFinite(x) ? x : 0;
    }

    private static double amount(double x) {
        return x > 0 && x < Double.POSITIVE_INFINITY ? x : 0;
    }

    private static double partial(double[] moles, int i, double total, double pressureBar) {
        return i < 0 ? 0 : amount(moles[i]) / total * pressureBar;
    }
}
