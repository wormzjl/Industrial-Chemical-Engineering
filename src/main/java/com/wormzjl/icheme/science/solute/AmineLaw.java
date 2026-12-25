package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.water.Iapws97Region1;
import com.wormzjl.icheme.science.thermo.water.WagnerPruss;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The chemical equilibrium of carbon dioxide and hydrogen sulfide with an aqueous amine (batch 2026-12-25-amine-absorption,
 * plan D1): Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather, Ind. Eng. Chem. Res. 32
 * (1993) 1419-1430. Pure: no catalog, no Minecraft class. Its reference is {@code tools/amine-absorption/dm-law.mjs}.
 *
 * <p>Units: mol per kg of water, Pa, K. Ten solute species ({@link Species}); mass action on activities:
 * {@code Ka = Am H / AmH}, {@code Kc = AmH AmCOO / (Am^2 CO2)}, {@code K1 = H HCO3 / (CO2 w)}, {@code K2 = H CO3 / HCO3},
 * {@code KS = H HS / H2S}, {@code Kw = H OH / w}. Activity coefficients: extended Debye-Hückel plus binary interactions,
 * {@code ln g_i = -2.303 A z^2 sqrt(I) / (1 + B a_i sqrt(I)) + 2 sum_j beta_ij m_j}; water's activity is its mole fraction.</p>
 *
 * <p>The solve. For given activity coefficients the amine and carbon balances leave one quadratic in the free amine, so every
 * molality is a closed form in {@code h = m(H+)} and the balances hold to rounding. The charge balance is solved as
 * {@code ln(cations / anions) = 0}, nearly linear in {@code ln h}: Newton with the analytic slope inside a kept bracket, a
 * step that leaves it replaced by the bracket's middle. The outer passes repeat the activity coefficients from the molalities
 * until no molality moves by {@link #TOLERANCE}, undamped; the step is halved at every {@link #CHECK}th pass whose change is
 * no smaller than the one {@link #CHECK} passes before.</p>
 */
public final class AmineLaw {
    /** The largest relative change of a molality between two passes at which a solve has converged. */
    static final double TOLERANCE = 1e-13;
    /** The cap on the activity passes, and the passes between two checks that they converge. */
    static final int PASSES = 200, CHECK = 25;
    /** The temperature range of the law's data, K: outside it the correlations extrapolate and {@link State#outsideRange} is set. */
    public static final double MINIMUM_KELVIN = 273.15, MAXIMUM_KELVIN = 423.15;

    /** Newton's cap and the step in ln h below which its next iterate is exact to rounding (the error falls as its square). */
    private static final int ROOT_STEPS = 100;
    private static final double LAST_STEP = 1e-9;
    /** The bracket and the start of the hydrogen ion's molality. */
    private static final double H_LOW = 1e-18, H_HIGH = 1e4, H_START = 1e-9;
    private static final double WATER_KG_PER_MOL = .0180153;
    private static final double LN_1000 = DeterministicMath.log(1000);
    /** Water's triple point, critical temperature (K) and critical pressure (Pa) of the Wagner-Pruss equation. */
    private static final double TRIPLE_POINT = 273.16, CRITICAL_KELVIN = 647.096, CRITICAL_PASCAL = 22.064e6;

    private AmineLaw() {}

    /** The solute species, in the order of {@link State#molality} and {@link State#activity}. */
    public enum Species {
        AMINE(0), PROTONATED_AMINE(1), CARBAMATE(-1), CARBON_DIOXIDE(0), BICARBONATE(-1), CARBONATE(-2),
        HYDROGEN_SULFIDE(0), BISULFIDE(-1), HYDROGEN_ION(1), HYDROXIDE(-1);

        private final int charge;
        Species(int charge) { this.charge = charge; }
        public int charge() { return charge; }
    }

    private static final int AM = 0, AMH = 1, AMCOO = 2, CO2 = 3, HCO3 = 4, CO3 = 5, H2S = 6, HS = 7, H = 8, OH = 9, COUNT = 10;
    /** The squared charges, by species. */
    private static final double[] CHARGE_SQUARED = {0, 1, 1, 0, 1, 4, 0, 1, 1, 1};
    /** Ion sizes, angstrom (Weiland 1993, Table II); the protonated amine's and the carbamate's are the amine's own. */
    private static final double[] ION_SIZE = {0, Double.NaN, Double.NaN, 0, 4, 5, 0, 3, 9, 3};

    /**
     * {@code ln K = a/T + b ln T + c + d T + e T^2}, printed on a kmol basis; {@code thousands} is the power of 1000 that
     * takes the constant to mol.
     */
    public record Constant(double a, double b, double c, double d, double e, int thousands) {
        public double at(double kelvin) {
            return DeterministicMath.exp(a / kelvin + b * DeterministicMath.log(kelvin) + c + d * kelvin + e * kelvin * kelvin + thousands * LN_1000);
        }
    }

    /** One symmetric interaction parameter beta, kg/mol; a pair without one has 0. */
    public record Interaction(Species first, Species second, double beta) {
        public Interaction {
            Objects.requireNonNull(first); Objects.requireNonNull(second);
            if (!Double.isFinite(beta)) throw new IllegalArgumentException("beta: must be finite, got " + beta);
        }
    }

    /**
     * One amine's parameters: {@code acid} the acid constant of its protonated form (mol/kg), {@code carbamate} the formation
     * constant of its carbamate (kg/mol; null where it forms none), the two ion sizes (angstrom), the interactions and
     * {@code interactionCapMolality}, the amine total (mol per kg of water) up to which the interactions are used as published.
     * Above it the interaction sum takes the molalities times {@code cap / total}, those of a solution at the cap with the same
     * loadings; every other term keeps the real ones (extrapolation rule, batch plan D1).
     */
    public record Amine(String id, String revision, Constant acid, Constant carbamate, double protonatedSize, double carbamateSize,
                        double interactionCapMolality, List<Interaction> interactions) {
        public Amine {
            Objects.requireNonNull(id); Objects.requireNonNull(revision); Objects.requireNonNull(acid);
            if (!(protonatedSize >= 0) || Double.isInfinite(protonatedSize) || !(carbamateSize >= 0) || Double.isInfinite(carbamateSize))
                throw new IllegalArgumentException("ion size: must be finite and not negative, got " + protonatedSize + " and " + carbamateSize);
            if (!(interactionCapMolality > 0)) throw new IllegalArgumentException("interaction cap: must be above 0, got " + interactionCapMolality);
            interactions = List.copyOf(interactions);
            Set<Integer> seen = new HashSet<>();
            for (Interaction pair : interactions) {
                int first = pair.first().ordinal(), second = pair.second().ordinal();
                if (!seen.add(Math.min(first, second) * COUNT + Math.max(first, second)))
                    throw new IllegalArgumentException("interaction stated twice: " + pair.first() + ", " + pair.second());
            }
        }
    }

    /** The revision of the constants every amine shares: the carbonic, sulfide and Henry rows and water's ion product, density and dielectric constant. */
    public static final String SHARED_REVISION = "weiland-1993-shared-r1";

    // Weiland 1993, Table I (kmol basis). The scan prints the sulfide row's ln T coefficient in the d column and drops the
    // minus sign of a on the two carbonic rows (both read against Edwards 1978); the Henry rows' d is printed times 1000.
    static final Constant CARBONIC = new Constant(-17262.0, -67.3414, 406.8207, .04431786, 0, 1);
    static final Constant BICARBONATE = new Constant(-6433.628, -2.245836, 16.961285, -.04458435, 0, 1);
    static final Constant SULFIDE = new Constant(-13919.6, -37.744, 238.709, 0, 0, 1);
    /** The Henry constants, Pa kg/mol. */
    static final Constant HENRY_CARBON_DIOXIDE = new Constant(-4379.847741, 0, 43.643503, -.0238734888, 0, -1);
    static final Constant HENRY_HYDROGEN_SULFIDE = new Constant(-4778.603386, 0, 45.353452, -.028978205, 0, -1);
    /** Water's ion product, (mol/kg)^2: Edwards, Maurer, Newman and Prausnitz, AIChE J. 24 (1978) 966-976, Table 1 (mol basis). */
    static final Constant WATER = new Constant(-13445.9, -22.4773, 140.932, 0, 0, 0);

    // The amines: Weiland 1993, Table I (constants), Table II (sizes; it prints none for a protonated amine, the carbamate's
    // is taken), Tables IV, VII and XIII (interactions, printed in kg/kmol). The caps are 35 wt%
    // of MEA (8.82 mol/kg), 40 of DEA (6.34) and 50 of MDEA (8.39), rounded up.
    public static final Amine MEA = new Amine("mea", "weiland-1993-r1",
            new Constant(-6166.11565, 0, -7.7986250, -.0009848156, 0, 1),
            new Constant(9124.36, 0, -34.2088, .1314939, -1.99991e-4, -1), 4.5, 4.5, 9, List.of(
            printed(Species.PROTONATED_AMINE, Species.BISULFIDE, 26.6175), printed(Species.PROTONATED_AMINE, Species.BICARBONATE, 7.9786),
            printed(Species.PROTONATED_AMINE, Species.CARBONATE, .2238), printed(Species.PROTONATED_AMINE, Species.CARBAMATE, -5.7057),
            printed(Species.AMINE, Species.BISULFIDE, -18.4323), printed(Species.AMINE, Species.BICARBONATE, -.9027),
            printed(Species.AMINE, Species.CARBAMATE, -1.7020), printed(Species.AMINE, Species.AMINE, 13.7760)));
    public static final Amine DEA = new Amine("dea", "weiland-1993-r1",
            new Constant(-4214.07610, 0, -16.1876337, .0099612100, 0, 1),
            new Constant(6801.72909, 0, -8.5022397, 0, 0, -1), 6, 6, 6.35, List.of(
            printed(Species.PROTONATED_AMINE, Species.BISULFIDE, 27.1859), printed(Species.PROTONATED_AMINE, Species.BICARBONATE, 7.0973),
            printed(Species.PROTONATED_AMINE, Species.CARBONATE, .4542), printed(Species.PROTONATED_AMINE, Species.CARBAMATE, 2.7478),
            printed(Species.AMINE, Species.BISULFIDE, -21.2732), printed(Species.AMINE, Species.BICARBONATE, .6493),
            printed(Species.AMINE, Species.CARBAMATE, -1.6789), printed(Species.AMINE, Species.AMINE, 4.3115)));
    /** A tertiary amine: no carbamate. */
    public static final Amine MDEA = new Amine("mdea", "weiland-1993-r1",
            new Constant(0, 0, -39.16697, .04236757, 0, 1), null, 6, 6, 8.4, List.of(
            printed(Species.PROTONATED_AMINE, Species.HYDROGEN_SULFIDE, -26.1265), printed(Species.PROTONATED_AMINE, Species.BISULFIDE, -58.6444),
            printed(Species.PROTONATED_AMINE, Species.CARBON_DIOXIDE, 67.8732), printed(Species.PROTONATED_AMINE, Species.BICARBONATE, -98.1594),
            printed(Species.AMINE, Species.BISULFIDE, -76.6213), printed(Species.AMINE, Species.BICARBONATE, -1.4492),
            printed(Species.AMINE, Species.CARBONATE, 185.5448), printed(Species.AMINE, Species.AMINE, -82.8487)));

    /** An interaction as the paper prints it, kg/kmol. */
    private static Interaction printed(Species first, Species second, double kgPerKmol) {
        return new Interaction(first, second, kgPerKmol * 1e-3);
    }

    /**
     * A solve's result and scratch, owned by the caller and used by one thread; {@link #solve} fills every field, and no
     * result depends on what the state held before.
     */
    public static final class State {
        /** Each species' molality, mol per kg of water, and activity coefficient, by {@link Species#ordinal()}. */
        public final double[] molality = new double[COUNT], activity = new double[COUNT];
        /** Water's activity, the ionic strength (mol/kg) and {@code -log10} of the hydrogen ion's activity. */
        public double waterActivity, ionicStrength, pH;
        /** The dissolved gases' fugacities, Pa; exactly 0 for a gas whose total is 0. */
        public double carbonDioxidePascal, hydrogenSulfidePascal;
        /** Calls of the charge function and activity passes of the last solve. */
        public int evaluations, passes;
        /** Whether the passes converged; if not, the fields hold the last pass, which may be not finite far outside the range. */
        public boolean converged;
        /**
         * Whether the temperature lies outside {@link #MINIMUM_KELVIN} to {@link #MAXIMUM_KELVIN} or the amine total above
         * {@link Amine#interactionCapMolality}.
         */
        public boolean outsideRange;

        private final Iapws97Region1.Liquid water = new Iapws97Region1.Liquid();
        private final double[] logActivity = new double[COUNT], next = new double[COUNT], last = new double[COUNT];
        /** The mass-action constants on molalities at the current activity coefficients. */
        private double ka, k1, k2, ks, kw, kc;
        /** {@code d ln(cations / anions) / d ln h} at the last call of the charge function. */
        private double slope;

        public State() {}

        public double molality(Species species) { return molality[species.ordinal()]; }
        public double activity(Species species) { return activity[species.ordinal()]; }
    }

    /**
     * The equilibrium of {@code amineTotal}, {@code carbonDioxide} and {@code hydrogenSulfide} (each the total in all its
     * forms, mol per kg of water, 0 allowed) at {@code kelvin} into {@code state}. {@code strongAnion} is the anion of a strong
     * acid (a heat stable salt), mol of charge per kg of water: it enters the charge balance and the ionic strength and no
     * equilibrium, and may exceed the amine. Allocates nothing. Refuses only an input that is negative or not finite; a
     * temperature outside the data extrapolates.
     */
    public static void solve(Amine amine, double kelvin, double amineTotal, double carbonDioxide, double hydrogenSulfide, double strongAnion, State state) {
        if (!(kelvin > 0) || Double.isInfinite(kelvin)) throw new IllegalArgumentException("kelvin: must be finite and above 0, got " + kelvin);
        requireTotal("amine", amineTotal); requireTotal("carbon dioxide", carbonDioxide); requireTotal("hydrogen sulfide", hydrogenSulfide);
        requireTotal("strong anion", strongAnion);
        double acid = amine.acid.at(kelvin), carbamate = amine.carbamate == null ? 0 : amine.carbamate.at(kelvin);
        double carbonic = CARBONIC.at(kelvin), bicarbonate = BICARBONATE.at(kelvin), sulfide = SULFIDE.at(kelvin), water = WATER.at(kelvin);
        // Debye-Hückel's A and B from water's density (g/cm3) and dielectric constant.
        double root = Math.sqrt(waterDensity(kelvin, state.water)), et = dielectric(kelvin) * kelvin, rootEt = Math.sqrt(et);
        double debyeA = 1.8248e6 * root / (et * rootEt), debyeB = 50.29 * root / rootEt;

        double[] m = state.molality, g = state.activity, ln = state.logActivity, next = state.next, last = state.last;
        for (int i = 0; i < COUNT; i++) { ln[i] = 0; last[i] = 0; }
        double waterActivity = 1, h = H_START, step = 1, checked = Double.POSITIVE_INFINITY;
        state.evaluations = 0; state.passes = 0; state.converged = false;
        state.outsideRange = kelvin < MINIMUM_KELVIN || kelvin > MAXIMUM_KELVIN || amineTotal > amine.interactionCapMolality;
        double scale = amineTotal > amine.interactionCapMolality ? amine.interactionCapMolality / amineTotal : 1;
        while (state.passes < PASSES) {
            state.passes++;
            for (int i = 0; i < COUNT; i++) g[i] = DeterministicMath.exp(ln[i]);
            state.ka = acid * g[AMH] / (g[AM] * g[H]);
            state.kc = carbamate * g[AM] * g[AM] * g[CO2] / (g[AMH] * g[AMCOO]);
            state.k1 = carbonic * waterActivity * g[CO2] / (g[H] * g[HCO3]);
            state.k2 = bicarbonate * g[HCO3] / (g[H] * g[CO3]);
            state.ks = sulfide * g[H2S] / (g[H] * g[HS]);
            state.kw = water * waterActivity / (g[H] * g[OH]);
            h = root(h, amineTotal, carbonDioxide, hydrogenSulfide, strongAnion, state);

            double moved = 0;
            for (int i = 0; i < COUNT; i++) {
                if (m[i] != 0) moved = Math.max(moved, Math.abs(m[i] - last[i]) / m[i]);
                last[i] = m[i];
            }
            double nextWater = activities(amine, scale, debyeA, debyeB, strongAnion, state);
            if (Double.isNaN(moved) || moved < TOLERANCE) {
                state.converged = moved < TOLERANCE;
                waterActivity = nextWater;
                for (int i = 0; i < COUNT; i++) ln[i] = next[i];
                break;
            }
            if (state.passes % CHECK == 0) {
                if (!(moved < checked)) step *= .5;
                checked = moved;
            }
            for (int i = 0; i < COUNT; i++) ln[i] += step * (next[i] - ln[i]);
            waterActivity += step * (nextWater - waterActivity);
        }
        for (int i = 0; i < COUNT; i++) g[i] = DeterministicMath.exp(ln[i]);
        state.waterActivity = waterActivity;
        state.pH = -DeterministicMath.log10(g[H] * m[H]);
        state.carbonDioxidePascal = carbonDioxide == 0 ? 0 : g[CO2] * m[CO2] * HENRY_CARBON_DIOXIDE.at(kelvin);
        state.hydrogenSulfidePascal = hydrogenSulfide == 0 ? 0 : g[H2S] * m[H2S] * HENRY_HYDROGEN_SULFIDE.at(kelvin);
    }

    /** {@link #solve(Amine, double, double, double, double, double, State)} without a strong acid's anion. */
    public static void solve(Amine amine, double kelvin, double amineTotal, double carbonDioxide, double hydrogenSulfide, State state) {
        solve(amine, kelvin, amineTotal, carbonDioxide, hydrogenSulfide, 0, state);
    }

    private static void requireTotal(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }

    /** The hydrogen ion's molality that balances the charges at the state's constants, from {@code h}; leaves the molalities at it. */
    private static double root(double h, double amine, double carbon, double sulfur, double strongAnion, State state) {
        double low = H_LOW, high = H_HIGH;
        for (int i = 0; i < ROOT_STEPS; i++) {
            double value = charge(h, amine, carbon, sulfur, strongAnion, state);
            if (value == 0) return h;
            if (value > 0) high = h; else low = h;
            double move = -value / state.slope, trial = h * DeterministicMath.exp(move);
            if (Math.abs(move) < LAST_STEP) {
                charge(trial, amine, carbon, sulfur, strongAnion, state);
                return trial;
            }
            h = trial > low && trial < high ? trial : Math.sqrt(low * high);
        }
        charge(h, amine, carbon, sulfur, strongAnion, state);
        return h;
    }

    /**
     * {@code ln(cations / anions)} at the hydrogen ion's molality {@code h}, whose sign rises with {@code h}; fills the molalities
     * and the slope in ln h. With {@code p = h/ka}, {@code a = 1 + p}, {@code c = 1 + k1/h + k1 k2/h^2} and {@code q = kc/p}
     * the free amine {@code f} is the positive root of {@code a q f^2 + (a c + q (C - A)) f - A c = 0} and the free carbon
     * dioxide {@code C / (c + q f)}. A name ending in {@code X} is a derivative in ln h.
     */
    private static double charge(double h, double amine, double carbon, double sulfur, double strongAnion, State state) {
        state.evaluations++;
        double p = h / state.ka, a = 1 + p, r1 = state.k1 / h, r2 = r1 * state.k2 / h, c = 1 + r1 + r2, cX = -r1 - 2 * r2, q = state.kc / p;
        double f, fX;
        if (q == 0 || carbon == 0) {
            f = amine / a;
            fX = -f * p / a;
        } else {
            double excess = q * (carbon - amine), b = a * c + excess, root = Math.sqrt(b * b + 4 * a * q * amine * c);
            // The form of the positive root that subtracts nothing.
            f = b >= 0 ? 2 * amine * c / (b + root) : (root - b) / (2 * a * q);
            fX = (q * f * f - (p * c + a * cX - excess) * f + amine * cX) / root;
        }
        double share = c + q * f, free = carbon / share, freeX = -free * (cX - q * f + q * fX) / share;
        double rs = state.ks / h, bound = sulfur * (rs / (1 + rs));
        double[] m = state.molality;
        m[AM] = f;
        m[AMH] = f * p;
        m[AMCOO] = q * f * free;
        m[CO2] = free;
        m[HCO3] = free * r1;
        m[CO3] = free * r2;
        m[H2S] = sulfur / (1 + rs);
        m[HS] = bound;
        m[H] = h;
        m[OH] = state.kw / h;
        double carbamate = m[AMCOO], carbamateX = q * (fX * free + f * freeX - f * free);
        double cations = h, anions = m[HCO3] + 2 * m[CO3] + bound + m[OH];
        double cationsX = h, anionsX = (freeX - free) * r1 + 2 * (freeX - 2 * free) * r2 - bound / (1 + rs) - m[OH];
        if (p > 1) {
            // Mostly protonated: AmH = A - Am - AmCOO, so that A and the strong anion, which may be equal, cancel exactly.
            double net = amine - strongAnion;
            if (net > 0) cations += net; else anions -= net;
            anions += f + 2 * carbamate;
            anionsX += fX + 2 * carbamateX;
        } else {
            cations += m[AMH];
            cationsX += (fX + f) * p;
            anions += carbamate + strongAnion;
            anionsX += carbamateX;
        }
        state.slope = cationsX / cations - anionsX / anions;
        return DeterministicMath.log(cations / anions);
    }

    /** The logarithms of the activity coefficients at the state's molalities into its {@code next}, and the ionic strength; returns water's activity. {@code scale} multiplies the interactions' molalities. */
    private static double activities(Amine amine, double scale, double debyeA, double debyeB, double strongAnion, State state) {
        double[] m = state.molality, next = state.next;
        double ionic = .5 * strongAnion, solutes = 0;
        for (int i = 0; i < COUNT; i++) { ionic += .5 * m[i] * CHARGE_SQUARED[i]; solutes += m[i]; }
        state.ionicStrength = ionic;
        double root = Math.sqrt(ionic);
        for (int i = 0; i < COUNT; i++) {
            double size = i == AMH ? amine.protonatedSize : i == AMCOO ? amine.carbamateSize : ION_SIZE[i];
            next[i] = CHARGE_SQUARED[i] == 0 ? 0 : -2.303 * debyeA * CHARGE_SQUARED[i] * root / (1 + debyeB * size * root);
        }
        List<Interaction> interactions = amine.interactions;
        for (int k = 0; k < interactions.size(); k++) {
            Interaction pair = interactions.get(k);
            int i = pair.first.ordinal(), j = pair.second.ordinal();
            next[i] += 2 * pair.beta * (scale * m[j]);
            if (i != j) next[j] += 2 * pair.beta * (scale * m[i]);
        }
        return 1 / (1 + WATER_KG_PER_MOL * solutes);
    }

    /**
     * The saturated liquid's density, g/cm3: the water module's Region 1 at the Wagner-Pruss pressure, continued below the
     * triple point and held above Region 1's 623.15 K, where water has all but reached its critical point.
     */
    static double waterDensity(double kelvin, Iapws97Region1.Liquid water) {
        double liquid = Math.min(kelvin, Iapws97Region1.MAXIMUM_TEMPERATURE), saturated = Math.max(liquid, TRIPLE_POINT);
        // The Wagner-Pruss coefficients of the catalog's water record.
        double pressure = CRITICAL_PASCAL * DeterministicMath.exp(CRITICAL_KELVIN / saturated * WagnerPruss.polynomial(
                -7.85951783, 1.84408259, -11.7866497, 22.6807411, -15.9618719, 1.80122502, 1 - saturated / CRITICAL_KELVIN));
        Iapws97Region1.liquid(TRIPLE_POINT, liquid, pressure, water);
        return 1e-3 / water.specificVolume();
    }

    /**
     * Water's dielectric constant: Akerlof and Oshry, J. Am. Chem. Soc. 72 (1950) 2844, the source Edwards 1978 names. Held
     * above 623.15 K, as the density: the polynomial falls through 0 near 700 K.
     */
    static double dielectric(double kelvin) {
        double t = Math.min(kelvin, Iapws97Region1.MAXIMUM_TEMPERATURE);
        return 5321 / t + 233.76 - .9297 * t + .1417e-2 * t * t - .8292e-6 * t * t * t;
    }
}
