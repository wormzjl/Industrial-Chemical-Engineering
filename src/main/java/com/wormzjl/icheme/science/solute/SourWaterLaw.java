package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The chemical equilibrium of ammonia, hydrogen sulfide and carbon dioxide in water (batch 2026-12-25-amine-absorption, plan
 * D8): the constants of Edwards, Maurer, Newman and Prausnitz, AIChE J. 24 (1978) 966-976, with the ion activity
 * coefficient of {@link Speciation}. Pure: no catalog, no Minecraft class. Its reference is
 * {@code tools/amine-absorption/sour-water-law.mjs}, form {@code bromley}.
 *
 * <p>Units: mol per kg of water, Pa, K. Ten solute species ({@link Species}); {@code Kb = NH4 OH / NH3},
 * {@code Kc = NH2COO / (NH3 HCO3)}, {@code K1 = H HCO3 / CO2}, {@code K2 = H CO3 / HCO3}, {@code KS = H HS / H2S},
 * {@code Kw = H OH}, on activities. Molecules are ideal; an ion of charge z has {@code log10 g = z^2 log10 g1} with
 * {@code g1} Bromley's form at B = 0. A drum reads {@code AqueousLaw}, whose pressures over 1 mol/kg of each gas are 4 to 5 % lower at 40 °C, until the
 * stripper takes it too (stage A3). Water's activity, its mole fraction, is a result alone: the script's equilibria do not read it.</p>
 *
 * <p>The solve is {@link AmineLaw}'s: for a given ionic strength the ammonia and carbon balances leave one quadratic, every
 * molality is a closed form in {@code h = m(H+)}, and Newton in {@code ln h} inside a kept bracket solves the charge balance;
 * the passes repeat the ionic strength until no molality moves by {@link #TOLERANCE}.</p>
 */
public final class SourWaterLaw {
    /** The revision of the constants and of the form of the activity coefficients. */
    public static final String REVISION = "edwards-1978-r1";
    /** The largest relative change of a molality between two passes at which a solve has converged, and the cap on the passes. */
    static final double TOLERANCE = 1e-13;
    static final int PASSES = 200;
    /** The temperature range of the law, K: outside it the correlations extrapolate and {@link State#outsideRange} is set. */
    public static final double MINIMUM_KELVIN = 273.15, MAXIMUM_KELVIN = 423.15;

    /** Newton's cap and the step in ln h below which its next iterate is exact to rounding (the error falls as its square). */
    private static final int ROOT_STEPS = 100;
    private static final double LAST_STEP = 1e-9;
    /** The bracket and the start of the hydrogen ion's molality. */
    private static final double H_LOW = 1e-18, H_HIGH = 1e4, H_START = 1e-7;
    /** Moles of water per kg. */
    private static final double WATER_MOL_PER_KG = 55.508;

    private SourWaterLaw() {}

    /** The solute species, in the order of {@link State#molality} and {@link State#activity}. */
    public enum Species {
        AMMONIA(0), AMMONIUM(1), CARBAMATE(-1), CARBON_DIOXIDE(0), BICARBONATE(-1), CARBONATE(-2),
        HYDROGEN_SULFIDE(0), BISULFIDE(-1), HYDROGEN_ION(1), HYDROXIDE(-1);

        private final int charge;
        Species(int charge) { this.charge = charge; }
        public int charge() { return charge; }
    }

    private static final int NH3 = 0, NH4 = 1, COO = 2, CO2 = 3, HCO3 = 4, CO3 = 5, H2S = 6, HS = 7, H = 8, OH = 9, COUNT = 10;
    /** The squared charges, by species. */
    private static final int[] CHARGE_SQUARED = {0, 1, 1, 0, 1, 4, 0, 1, 1, 1};

    /** {@code ln K = a1/T + a2 ln T + a3 T + a4}, mol/kg. */
    record Constant(double a1, double a2, double a3, double a4) {
        double at(double kelvin) {
            return DeterministicMath.exp(a1 / kelvin + a2 * DeterministicMath.log(kelvin) + a3 * kelvin + a4);
        }
    }

    // Edwards 1978, Table 1.
    static final Constant WATER = new Constant(-13445.9, -22.4773, 0, 140.932);
    static final Constant CARBONIC = new Constant(-12092.1, -36.7816, 0, 235.482);
    static final Constant BICARBONATE = new Constant(-12431.7, -35.4819, 0, 220.067);
    static final Constant SULFIDE = new Constant(-12995.4, -33.5471, 0, 218.599);
    /** Ammonia with water to ammonium and hydroxide. */
    static final Constant BASE = new Constant(-3335.7, 1.4971, -.0370566, 2.76);
    /** Equation 20: ammonia with bicarbonate to carbamate, kg/mol. */
    static final Constant CARBAMATE = new Constant(2900, 0, 0, -8.6);
    // Table 3, the Henry constants, kg atm/mol.
    static final Constant HENRY_AMMONIA = new Constant(-157.552, 28.1001, -.049227, -149.006);
    static final Constant HENRY_CARBON_DIOXIDE = new Constant(-6789.04, -11.4519, -.010454, 94.4914);
    static final Constant HENRY_HYDROGEN_SULFIDE = new Constant(-13236.8, -55.0551, .0595651, 342.595);

    /**
     * A solve's result and scratch, owned by the caller and used by one thread; {@link #solve} fills every field, and no
     * result depends on what the state held before.
     */
    public static final class State {
        /** Each species' molality, mol per kg of water, and activity coefficient, by {@link Species#ordinal()}. */
        public final double[] molality = new double[COUNT], activity = new double[COUNT];
        /** Water's activity, the ionic strength (mol/kg, the strong ions' included) and {@code -log10} of the hydrogen ion's activity. */
        public double waterActivity, ionicStrength, pH;
        /** The dissolved gases' fugacities, Pa; exactly 0 for a gas whose total is 0. */
        public double ammoniaPascal, hydrogenSulfidePascal, carbonDioxidePascal;
        /** Calls of the charge function and activity passes of the last solve. */
        public int evaluations, passes;
        /** Whether the passes converged; if not, the fields hold the last pass, which may be not finite far outside the range. */
        public boolean converged;
        /** Whether the temperature lies outside {@link #MINIMUM_KELVIN} to {@link #MAXIMUM_KELVIN}. */
        public boolean outsideRange;

        private final double[] last = new double[COUNT], derivative = new double[COUNT];
        private final int[] level = new int[COUNT];
        /** The mass-action constants on molalities at the current ionic strength; {@code ka} is ammonium's acid constant. */
        private double ka, k1, k2, ks, kw, kc;
        /** {@code d ln(positive / negative) / d ln h} at the last call of the charge function. */
        private double slope;

        public State() {}

        public double molality(Species species) { return molality[species.ordinal()]; }
        public double activity(Species species) { return activity[species.ordinal()]; }
    }

    /** {@link #solve(double, double, double, double, double, double, State)} without strong ions. */
    public static void solve(double kelvin, double ammonia, double hydrogenSulfide, double carbonDioxide, State state) {
        solve(kelvin, ammonia, hydrogenSulfide, carbonDioxide, 0, 0, state);
    }

    /**
     * The equilibrium of {@code ammonia}, {@code hydrogenSulfide} and {@code carbonDioxide} (each the total in all its forms,
     * mol per kg of water, 0 allowed) at {@code kelvin} into {@code state}. {@code strongAnion} (hydrogen chloride's chloride)
     * and {@code strongCation} (caustic's sodium), mol of charge per kg of water, enter the charge balance and the ionic
     * strength and no equilibrium. Allocates nothing. Refuses only an input that is negative or not finite; a temperature
     * outside the range extrapolates.
     */
    public static void solve(double kelvin, double ammonia, double hydrogenSulfide, double carbonDioxide, double strongAnion, double strongCation, State state) {
        if (!(kelvin > 0) || Double.isInfinite(kelvin)) throw new IllegalArgumentException("kelvin: must be finite and above 0, got " + kelvin);
        requireTotal("ammonia", ammonia); requireTotal("hydrogen sulfide", hydrogenSulfide); requireTotal("carbon dioxide", carbonDioxide);
        requireTotal("strong anion", strongAnion); requireTotal("strong cation", strongCation);
        double water = WATER.at(kelvin), carbonic = CARBONIC.at(kelvin), bicarbonate = BICARBONATE.at(kelvin), sulfide = SULFIDE.at(kelvin);
        // Ion for ion of one charge: neither holds an activity coefficient.
        state.ka = water / BASE.at(kelvin);
        state.kc = CARBAMATE.at(kelvin);

        double[] m = state.molality, last = state.last;
        for (int i = 0; i < COUNT; i++) last[i] = 0;
        double ionic = 0, h = H_START;
        state.evaluations = 0; state.passes = 0; state.converged = false;
        state.outsideRange = kelvin < MINIMUM_KELVIN || kelvin > MAXIMUM_KELVIN;
        while (state.passes < PASSES) {
            state.passes++;
            double single = gamma(ionic), square = single * single;
            state.k1 = carbonic / square;
            state.k2 = bicarbonate / (square * square);
            state.ks = sulfide / square;
            state.kw = water / square;
            h = root(h, ammonia, hydrogenSulfide, carbonDioxide, strongCation - strongAnion, state);

            double moved = 0;
            ionic = .5 * (strongAnion + strongCation);
            for (int i = 0; i < COUNT; i++) {
                if (m[i] != 0) moved = Math.max(moved, Math.abs(m[i] - last[i]) / m[i]);
                last[i] = m[i];
                ionic += .5 * m[i] * CHARGE_SQUARED[i];
            }
            if (Double.isNaN(moved) || moved < TOLERANCE) {
                state.converged = moved < TOLERANCE;
                break;
            }
        }
        double solutes = 0, single = gamma(ionic), square = single * single;
        for (int i = 0; i < COUNT; i++) {
            state.activity[i] = CHARGE_SQUARED[i] == 0 ? 1 : CHARGE_SQUARED[i] == 1 ? single : square * square;
            solutes += m[i];
        }
        state.ionicStrength = ionic;
        state.waterActivity = WATER_MOL_PER_KG / (WATER_MOL_PER_KG + solutes);
        state.pH = -DeterministicMath.log10(state.activity[H] * m[H]);
        state.ammoniaPascal = fugacity(ammonia, m[NH3], HENRY_AMMONIA, kelvin);
        state.hydrogenSulfidePascal = fugacity(hydrogenSulfide, m[H2S], HENRY_HYDROGEN_SULFIDE, kelvin);
        state.carbonDioxidePascal = fugacity(carbonDioxide, m[CO2], HENRY_CARBON_DIOXIDE, kelvin);
    }

    private static void requireTotal(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }

    private static double fugacity(double total, double molecular, Constant henry, double kelvin) {
        return total == 0 ? 0 : molecular * henry.at(kelvin) * ATMOSPHERE;
    }

    /** The hydrogen ion's molality that balances the charges at the state's constants, from {@code h}; leaves the molalities at it. */
    private static double root(double h, double nitrogen, double sulfur, double carbon, double strong, State state) {
        double low = H_LOW, high = H_HIGH;
        for (int i = 0; i < ROOT_STEPS; i++) {
            double value = charge(h, nitrogen, sulfur, carbon, strong, state);
            if (value == 0) return h;
            if (value > 0) high = h; else low = h;
            double move = -value / state.slope, trial = h * DeterministicMath.exp(move);
            if (Math.abs(move) < LAST_STEP) {
                charge(trial, nitrogen, sulfur, carbon, strong, state);
                return trial;
            }
            h = trial > low && trial < high ? trial : Math.sqrt(low * high);
        }
        charge(h, nitrogen, sulfur, carbon, strong, state);
        return h;
    }

    /**
     * {@code ln(positive / negative)} of the charge balance at the hydrogen ion's molality {@code h}, whose sign rises with
     * {@code h}; fills the molalities and the slope in ln h. {@code strong} is the strong cation less the strong anion. With
     * {@code p = h/ka}, {@code a = 1 + p}, {@code c = 1 + k1/h + k1 k2/h^2} and {@code q = kc k1/h} the free ammonia {@code f}
     * is the positive root of {@code a q f^2 + (a c + q (C - N)) f - N c = 0} and the free carbon dioxide {@code C/(c + q f)}.
     *
     * <p>The balance is counted from each total's main form (its level): the totals' charges in those forms and the strong
     * ions add up first, and every other species enters with its difference from them. Where a strong ion equals a total
     * (sodium with bisulfide, chloride with ammonium) the large numbers then cancel exactly.</p>
     */
    private static double charge(double h, double nitrogen, double sulfur, double carbon, double strong, State state) {
        state.evaluations++;
        double p = h / state.ka, a = 1 + p, r1 = state.k1 / h, r2 = r1 * state.k2 / h, c = 1 + r1 + r2, cX = -r1 - 2 * r2, q = state.kc * r1;
        double f, fX;
        if (carbon == 0) {
            f = nitrogen / a;
            fX = -f * p / a;
        } else {
            double excess = q * (carbon - nitrogen), b = a * c + excess, root = Math.sqrt(b * b + 4 * a * q * nitrogen * c);
            // The form of the positive root that subtracts nothing.
            f = b >= 0 ? 2 * nitrogen * c / (b + root) : (root - b) / (2 * a * q);
            fX = (q * f * f - (p * c + a * cX - excess) * f + nitrogen * cX) / root;
        }
        double share = c + q * f, free = carbon / share, freeX = -free * (cX - q * f + q * fX) / share;
        double rs = state.ks / h, bound = sulfur * (rs / (1 + rs)), boundX = -bound / (1 + rs);
        double[] m = state.molality, x = state.derivative;
        m[NH3] = f;                    x[NH3] = fX;
        m[NH4] = f * p;                x[NH4] = (fX + f) * p;
        m[COO] = q * f * free;         x[COO] = q * (fX * free + f * freeX - f * free);
        m[CO2] = free;                 x[CO2] = freeX;
        m[HCO3] = free * r1;           x[HCO3] = (freeX - free) * r1;
        m[CO3] = free * r2;            x[CO3] = (freeX - 2 * free) * r2;
        m[H2S] = sulfur / (1 + rs);    x[H2S] = -boundX;
        m[HS] = bound;                 x[HS] = boundX;
        m[H] = h;                      x[H] = h;
        m[OH] = state.kw / h;          x[OH] = -m[OH];

        // The main forms: ammonium or ammonia; bisulfide or hydrogen sulfide; carbonate, bicarbonate with carbamate, or carbon dioxide.
        int protonated = p > 1 ? 1 : 0, sulfide = rs > 1 ? 1 : 0;
        double single = r1 + q * f;
        int carbonic = r2 > 1 && r2 > single ? 2 : single > 1 ? 1 : 0;
        int[] level = state.level;
        level[NH3] = -protonated;
        level[NH4] = 1 - protonated;
        level[COO] = carbonic - 1 - protonated;
        level[CO2] = carbonic;
        level[HCO3] = carbonic - 1;
        level[CO3] = carbonic - 2;
        level[H2S] = sulfide;
        level[HS] = sulfide - 1;
        level[H] = 1;
        level[OH] = -1;
        double net = strong + protonated * nitrogen - sulfide * sulfur - carbonic * carbon;
        double positive = Math.max(net, 0), negative = Math.max(-net, 0), positiveX = 0, negativeX = 0;
        for (int i = 0; i < COUNT; i++) {
            if (level[i] > 0) {
                positive += level[i] * m[i];
                positiveX += level[i] * x[i];
            } else {
                negative -= level[i] * m[i];
                negativeX -= level[i] * x[i];
            }
        }
        state.slope = positiveX / positive - negativeX / negative;
        return DeterministicMath.log(positive / negative);
    }

    private static final double ATMOSPHERE = 101_325;

    /** The activity coefficient of a 1-1 electrolyte at an ionic strength, Bromley's form with B 0: Debye-Hückel's A at 25 °C and his term in I. */
    private static double gamma(double ionic) {
        if (!(ionic > 0)) return 1;
        double s = Math.sqrt(ionic), d = 1 + 1.5 * ionic;
        return DeterministicMath.pow(10, -.511 * s / (1 + s) + .06 * ionic / (d * d));
    }
}
