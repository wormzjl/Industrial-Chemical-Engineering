package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The pH of a wet stock as the walls, the readings and the soil take it (batch 2026-11-16-solute-reaction-system, plan section 9): a strong acid,
 * a base and caustic netted, with the water's hardness. What a holdup's water really holds is the water chemistry's
 * ({@code com.wormzjl.icheme.science.aqueous}), which takes this place too in its stage A4.
 */
public final class Speciation {
    static final double PH_LOW = -2, PH_HIGH = 15;
    static final int HALVINGS = 80;

    private Speciation() {}

    /**
     * Water's own product {@code h oh}, mol2 kg-2, that {@link #acidSidePh} is read with: 1e-14 at 298.15 K with the slope -6710 K (pKw 13.24 at
     * 50 C, 12.04 at 100 C), recalled (batch 2026-11-16-solute-reaction-system, plan 7.4). It goes with that pH (stage A4 of the one water
     * chemistry, whose law has water's constant of Edwards).
     */
    public static double waterProduct(double kelvin) {
        return 1e-14 * DeterministicMath.exp(-6710 * (1 / kelvin - 1 / 298.15));
    }

    /**
     * The pH of a wet stock on the law's acid side (WP5, plan section 9): {@code acidMol} the strong acid in all its forms
     * (compound and account), {@code baseMol} the base's, {@code causticMol} the caustic's, {@code waterKg} the water of the
     * aqueous liquid, {@code kw} water's product at the stock's temperature. All the acid counts as ions; the base is ions up
     * to the acid the caustic leaves, {@code b = min(B, max(0, A - C))}; the net acid molality {@code c = (A - C - b)/W} and
     * {@code h = (c + sqrt(c^2 + 4 Kw))/2}, {@code pH = -log10 h}. Exact below pH 7, where the base is all ions and the
     * molecular acid a trace. An amount below 0 (a debt) counts as 0. NaN where {@code waterKg} is not above 0 or {@code kw}
     * not above 0.
     */
    public static double acidSidePh(double acidMol, double baseMol, double causticMol, double waterKg, double kw) {
        if (!(waterKg > 0) || Double.isInfinite(waterKg) || !(kw > 0) || Double.isInfinite(kw)) return Double.NaN;
        double a = amount(acidMol), caustic = amount(causticMol), b = baseIons(acidMol, baseMol, causticMol);
        double c = (a - caustic - b) / waterKg, root = Math.sqrt(c * c + 4 * kw);
        // Above pH 7 (c below 0) the same root without the cancellation: h = 2 Kw / (root - c).
        double h = c >= 0 ? (c + root) / 2 : 2 * kw / (root - c);
        return -DeterministicMath.log10(h);
    }

    /**
     * The netting of {@link #acidSidePh(double, double, double, double, double)}: the base's moles that are ions,
     * {@code b = min(B, max(0, A - C))}, the caustic taking the acid first. An amount below 0 (a debt), NaN or infinite
     * counts as 0.
     */
    static double baseIons(double acidMol, double baseMol, double causticMol) {
        double a = amount(acidMol), caustic = amount(causticMol);
        return Math.min(amount(baseMol), Math.max(0, a - caustic));
    }

    /**
     * The strong acid a wet stock holds after its bases, mol: {@code A - C - b} of
     * {@link #acidSidePh(double, double, double, double, double)}'s netting, 0 where the caustic and the base take all of it
     * (batch 2026-12-04-steam-generation, Q7 B: the acid chloride attack needs it). The bicarbonate alkalinity is not netted.
     */
    public static double netStrongAcid(double acidMol, double baseMol, double causticMol) {
        double net = amount(acidMol) - amount(causticMol) - baseIons(acidMol, baseMol, causticMol);
        return net > 0 ? net : 0;
    }

    private static double amount(double x) {
        return x > 0 && x < Double.POSITIVE_INFINITY ? x : 0;
    }

    /**
     * Equivalents of bicarbonate alkalinity per mole of the {@code hardness} tag (as calcium carbonate): carbonate hardness
     * (batch 2026-12-04-steam-generation, plan 3.1a).
     */
    public static final double ALKALINITY_PER_HARDNESS = 2;
    /**
     * PHREEQC's analytic expressions ({@code phreeqc.dat}, USGS, public domain; Plummer and Busenberg 1982), read 2026-12-08:
     * {@code log K = A1 + A2 T + A3/T + A4 log10 T + A5/T^2}. CO3-2 + H+ = HCO3- (log_k 10.329 at 25 C): pK2 is its log K.
     * CO3-2 + 2 H+ = CO2 + H2O (log_k 16.681): pK1 is its log K less pK2. Kept beside the law rather than in an ionisation
     * record: one slope from 25 C gives pK1 5.81 at 180 C against 7.04 (plan 3.1a), and a CO2 record would enrol CO2 as a
     * volatile acid wherever it meets water.
     */
    static final double[] BICARBONATE = {107.8871, .03252849, -5151.79, -38.92561, 563713.9};
    static final double[] CARBON_DIOXIDE = {464.1965, .09344813, -26986.16, -165.75951, 2248628.9};

    private static double analytic(double[] a, double kelvin) {
        return a[0] + a[1] * kelvin + a[2] / kelvin + a[3] * DeterministicMath.log10(kelvin) + a[4] / (kelvin * kelvin);
    }

    /** Carbonic acid's first dissociation constant, mol/kg, at {@code kelvin} (PHREEQC's analytic form): pK1 6.35 at 25 C. */
    public static double carbonicK1(double kelvin) {
        return DeterministicMath.pow(10, -(analytic(CARBON_DIOXIDE, kelvin) - analytic(BICARBONATE, kelvin)));
    }

    /** Bicarbonate's dissociation constant, mol/kg, at {@code kelvin} (PHREEQC's analytic form): pK2 10.33 at 25 C. */
    public static double carbonicK2(double kelvin) {
        return DeterministicMath.pow(10, -analytic(BICARBONATE, kelvin));
    }

    /**
     * The pH of a wet stock on the law's acid side with its carbonate (batch 2026-12-04-steam-generation, plan 3.1a, the
     * owner's yes of 2026-12-08): {@link #acidSidePh(double, double, double, double, double)}'s netting first (the caustic,
     * then the base up to the acid), which leaves {@code s}, the net strong base per kg of water (below 0 for acid);
     * {@code alkalinityEq} the water's bicarbonate alkalinity, eq ({@link #ALKALINITY_PER_HARDNESS} per mole of hardness),
     * {@code A} per kg. A closed water keeps its own carbonate: its dissolved inorganic carbon equals {@code A}, and the pH
     * solves {@code h + A + s - Kw/h - A (K1 h + 2 K1 K2)/(h^2 + K1 h + K1 K2) = 0}, whose left side rises with {@code h}:
     * bisection on pH from -2 to 15, 80 halvings, with K1 and K2 at {@code kelvin}
     * ({@link #carbonicK1}, {@link #carbonicK2}). No alkalinity (not above 0): today's closed form, bit for bit. NaN where
     * {@code waterKg} or {@code kw} is not above 0, the alkalinity is infinite, or (with alkalinity) {@code kelvin} is not a
     * temperature. 110 mg/kg of hardness reads 8.32 at 25 C, 7.99 at 80 C and 7.45 at 180 C.
     */
    public static double acidSidePh(double acidMol, double baseMol, double causticMol, double alkalinityEq, double waterKg, double kw, double kelvin) {
        if (!(alkalinityEq > 0)) return acidSidePh(acidMol, baseMol, causticMol, waterKg, kw);
        if (Double.isInfinite(alkalinityEq) || !(waterKg > 0) || Double.isInfinite(waterKg) || !(kw > 0) || Double.isInfinite(kw)
                || !(kelvin > 0) || Double.isInfinite(kelvin)) return Double.NaN;
        double a = amount(acidMol), caustic = amount(causticMol), b = baseIons(acidMol, baseMol, causticMol);
        double s = (caustic + b - a) / waterKg, alkalinity = alkalinityEq / waterKg;
        double k1 = carbonicK1(kelvin), k2 = carbonicK2(kelvin);
        double low = PH_LOW, high = PH_HIGH;
        for (int i = 0; i < HALVINGS; i++) {
            double mid = (low + high) / 2;
            if (bicarbonate(DeterministicMath.pow(10, -mid), alkalinity, s, kw, k1, k2) > 0) low = mid; else high = mid;
        }
        return (low + high) / 2;
    }

    /** The closed bicarbonate balance's left side at {@code h} (plan 3.1a), every amount per kg of water. */
    static double bicarbonate(double h, double alkalinity, double s, double kw, double k1, double k2) {
        return h + alkalinity + s - kw / h - alkalinity * (k1 * h + 2 * k1 * k2) / (h * h + k1 * h + k1 * k2);
    }
}
