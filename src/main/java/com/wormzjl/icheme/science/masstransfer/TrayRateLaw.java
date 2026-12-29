package com.wormzjl.icheme.science.masstransfer;

import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.water.Iapws97Region1;

/**
 * The rate law of a sieve tray that holds water (batch 2026-12-25-amine-absorption, plan D6): a Murphree vapour efficiency
 * for each gas the water takes up, from one tray's state, whatever bases stand in the water, or none. Pure: no column type, no catalog, no compound's name:
 * a gas is what its record says ({@link AqueousRecords.Absorption}). Its reference is
 * {@code tools/amine-absorption/tray-rate-law.mjs}; the sources as read are the batch's {@code TRAY_MASS_TRANSFER_DATA.md},
 * {@code VERSTEEG_KINETICS_DATA.md} and {@code WEILAND_PROPERTIES_DATA.md}. SI units.
 *
 * <p>Two films with the liquid mixed on the tray: {@code 1/NOG = 1/NG + lambda / (E NL)}, {@code E_MV = 1 - exp(-NOG)},
 * {@code lambda = (He / RT) (QG / QL)}. NG and NL are the AIChE's (1958), the interface area Zuiderweg's (1982). The interface area enters
 * through the Hatta number alone: the liquid side's {@code kL a} is the AIChE's whole.</p>
 *
 * <p>The enhancement E of a gas that reacts at a rate is Wellek's (1978). Several bases react side by side: {@code Ha^2 = D sum k[B]}, the instantaneous limit sums
 * over them, and the logarithm of the solution's viscosity is theirs by mass. A gas that only passes a proton does it at once and in both directions: its E is the
 * film model's for a reversible reaction (Olander 1960, {@link #reversible}), 1 in a water that has no capacity for it. A gas without a record of its own absorption
 * (ammonia, a strong acid) meets the gas film alone (S51).</p>
 *
 * <p>Zero flows and heights have values: no gas flow leaves the gas film alone, {@code 1 - exp(-NG)}; no liquid flow leaves a
 * liquid that is renewed by the gas alone; no clear liquid gives an efficiency of 0, and so does a gas load at which the
 * AIChE's gas side falls to 0 (an F-factor far above flooding).</p>
 */
public final class TrayRateLaw {
    private static final double GAS_CONSTANT = 8.314462618;
    private static final double WATER_KG_PER_MOL = .0180153, TRIPLE_POINT = 273.16, CRITICAL_KELVIN = 647.096;
    private static final double WELLEK = 1.35;
    /** Zuiderweg's factors of the interface area, with the exponents .37 and .53. */
    private static final double SPRAY = 40, FROTH = 43;
    /** The blend's width in the logarithm of the switch ratio: from a half to 2. */
    private static final double LN_4 = DeterministicMath.log(4);
    /** Below this Hatta number {@code Ha / tanh Ha - 1} is taken from its series (the difference loses its digits). */
    private static final double SMALL_HATTA = .05;

    /** The steps of {@link #reversible}'s root: from the left each at most doubles it, and near it the digits double. */
    private static final int STEPS = 200;

    private TrayRateLaw() {}

    /** One tray's state, filled by the caller. */
    public static final class Tray {
        /** The bases' rates, each with its share of the mass of bases and water, and its free (molecular) and its protonated moles per m3 of solution. */
        public AqueousRecords.Rate[] amines;
        public double[] massFraction, free, protonated;
        /** Water's own anion, mol/m3 of solution: the base of a caustic water. */
        public double hydroxide;
        /** The gases the water takes up, each with how it does; null for one that meets the gas film alone. */
        public AqueousRecords.Absorption[] gases;
        /**
         * By gas: the molar mass (kg/mol), Fuller's diffusion volume (cm3/mol) and the partial pressure in the tray's vapour (Pa). Of one that reacts also the water
         * chemistry's Henry constant (Pa kg/mol, read for a gas at once), what the bases hold of it (mole per mole of the bases; 0 without one), its molecule in the
         * liquid (mol/m3 of solution) and the moles of its ions beside a mole of that molecule: what it is in this water, whatever its amount.
         */
        public double[] kilogramsPerMole, diffusionVolume, partialPressure, henry, loading, molecule, ionised;
        /** K and Pa. */
        public double temperature, pressure;
        /** The bubbling area (m2), the weir's length and height (m) and the holes' share of the bubbling area. */
        public double bubblingArea, weirLength, weirHeight, freeArea;
        /** The clear liquid on the bubbling area, m, from the column's hydraulics. */
        public double clearLiquid;
        /** Volume flows, m3/s, at the tray's state. */
        public double liquidFlow, gasFlow;
        /** The gas's density (kg/m3) and viscosity (Pa s): the F-factor and the Schmidt number. */
        public double gasDensity, gasViscosity;
        /** The gas the two diffuse in, for Fuller's diffusivity: its molar mass (kg/mol) and diffusion volume (cm3/mol, by moles for a mixture). */
        public double gasMolarMass, gasDiffusionVolume;
        /** kg/m3. */
        public double liquidDensity;
        public Tray() {}
    }

    /** One gas's result. */
    public static final class Gas {
        /** The Murphree vapour efficiency, 0 to 1. */
        public double efficiency;
        /** The gas side's and the overall transfer units, and the stripping factor lambda (infinite without a liquid flow). */
        public double gasUnits, overallUnits, strippingFactor;
        /** The Hatta number; infinite for a gas at once. */
        public double hatta;
        /** The enhancement and its instantaneous limit; infinite for a gas that meets the gas film alone. */
        public double enhancement, enhancementLimit;
        /** The molecular gas's Henry constant, Pa m3/mol (0 where the gas film stands alone), and its diffusivity in the gas, m2/s. */
        public double henry, gasDiffusivity;
        /** Its diffusivity in the solution (m2/s), the liquid's transfer units without reaction (infinite without a flow) and its film coefficient (m/s, infinite without an area). */
        public double diffusivity, liquidUnits, filmCoefficient;

        private Gas() {}
    }

    /** A solve's result, owned by the caller and used by one thread; {@link #solve} fills every field. */
    public static final class State {
        private Gas[] gases = {};
        /**
         * The interface area per bubbling area, the flow parameter over its value at the spray and froth switch (infinite
         * without a gas flow) and the froth form's share of the area's logarithm: 0 below half the switch, 1 above twice it.
         */
        public double interfaceArea, switchRatio, frothShare;
        /** The liquid's residence time (s), infinite without a flow. */
        public double liquidTime;
        /** The solution's viscosity over water's, the first base's diffusivity in it (m2/s) and its rate constant (m3/(mol s)). */
        public double viscosityRatio, amineDiffusivity, rateConstant;
        /** By base: its diffusivity times its free moles, m2/s mol/m3. */
        private double[] carried = {};

        private final Iapws97Region1.Liquid water = new Iapws97Region1.Liquid();

        public State() {}

        /** The result of the tray's gas at {@code g}. */
        public Gas gas(int g) { return gases[g]; }

        private void fit(int count, int bases) {
            if (carried.length < bases) carried = new double[bases];
            if (gases.length >= count) return;
            int had = gases.length;
            gases = java.util.Arrays.copyOf(gases, count);
            for (int g = had; g < count; g++) gases[g] = new Gas();
        }
    }

    /** The efficiencies of {@code tray} into {@code state}. Allocates nothing once the state has met as many gases and bases. Refuses an input that is not finite or has no meaning. */
    public static void solve(Tray t, State state) {
        check(t);
        state.fit(t.gases.length, t.amines.length);
        double kelvin = t.temperature, fraction = 0, molar = 0;
        for (int a = 0; a < t.amines.length; a++) {
            fraction += t.massFraction[a];
            molar += t.massFraction[a] / t.amines[a].kilogramsPerMole();
        }
        double loading = 0, held = 0, viscosity = 0;
        for (int g = 0; g < t.gases.length; g++) if (t.gases[g] != null) {
            loading += t.loading[g];
            held += t.loading[g] * t.kilogramsPerMole[g];
        }
        for (int a = 0; a < t.amines.length && fraction > 0; a++) viscosity += t.massFraction[a] / fraction * t.amines[a].viscosity(kelvin, 100 * fraction, loading);
        state.viscosityRatio = DeterministicMath.exp(viscosity);
        double thickened = DeterministicMath.pow(state.viscosityRatio, -.8);
        // Totals per m3 of solution: the mass fraction is without the gas.
        double solvent = t.liquidDensity / (1 + molar * held);
        double total = 0, water = solvent * (1 - fraction) / WATER_KG_PER_MOL;
        for (int a = 0; a < t.amines.length; a++) total += solvent * t.massFraction[a] / t.amines[a].kilogramsPerMole();
        state.rateConstant = state.amineDiffusivity = 0;
        // The rate, 1/s, at which all bases take a gas that reacts at a rate; and what they bring to its reaction plane in the film.
        double rate = 0, slow = 0;
        for (int a = 0; a < t.amines.length; a++) {
            double free = t.free[a], own = t.amines[a].at(kelvin, free, water), moves = t.amines[a].diffusivity(kelvin, total);
            if (a == 0) {
                state.rateConstant = own;
                state.amineDiffusivity = moves;
            }
            rate += own * free;
            slow += moves * free / t.amines[a].perMole();
            state.carried[a] = moves * free;
        }

        // Zuiderweg's group X = us^2 rhoG hL FP / sigma with FP = (QL/QG) sqrt(rhoL/rhoG), free of a division by a flow.
        double gasVelocity = t.gasFlow / t.bubblingArea, factor = gasVelocity * Math.sqrt(t.gasDensity);
        double group = factor * (t.liquidFlow / t.bubblingArea) * Math.sqrt(t.liquidDensity) * t.clearLiquid / surfaceTension(kelvin);
        // FP over its value at the spray and froth switch, 3 Wl hL / Ab. The two fits do not meet there, so between half and
        // twice the switch the logarithm of the area goes from one to the other: a lagged efficiency must not jump.
        double atSwitch = 3 * t.weirLength * t.clearLiquid / t.bubblingArea * t.gasFlow * Math.sqrt(t.gasDensity);
        state.switchRatio = atSwitch == 0 ? Double.POSITIVE_INFINITY : t.liquidFlow * Math.sqrt(t.liquidDensity) / atSwitch;
        double share = Math.min(1, Math.max(0, .5 + DeterministicMath.log(state.switchRatio) / LN_4));
        state.frothShare = share * share * (3 - 2 * share);
        state.interfaceArea = SPRAY * DeterministicMath.pow(FROTH / SPRAY, state.frothShare) * DeterministicMath.pow(t.freeArea, -.3)
                * DeterministicMath.pow(group, .37 + .16 * state.frothShare);

        state.liquidTime = t.clearLiquid == 0 ? 0 : t.clearLiquid * t.bubblingArea / t.liquidFlow;
        double gasSide = gasSide(t, factor);

        Iapws97Region1.liquid(TRIPLE_POINT, kelvin, t.pressure, state.water);
        for (int g = 0; g < t.gases.length; g++) {
            Gas gas = state.gases[g];
            var by = t.gases[g];
            gas.gasDiffusivity = gasDiffusivity(t, t.kilogramsPerMole[g], t.diffusionVolume[g]);
            gas.gasUnits = gasSide / Math.sqrt(t.gasViscosity / (t.gasDensity * gas.gasDiffusivity));
            double liquidResistance = 0;
            if (by == null) {
                gas.henry = gas.strippingFactor = gas.diffusivity = gas.liquidUnits = gas.filmCoefficient = 0;
                gas.hatta = gas.enhancement = gas.enhancementLimit = Double.POSITIVE_INFINITY;
            } else {
                // In water by the solution's viscosity ratio; the liquid side's kL a per second on the clear liquid (AIChE), and over the tray's area the coefficient kL A' in m/s.
                double diffusivity = gas.diffusivity = by.diffusivity(kelvin) * thickened;
                double liquidRate = 19700 * Math.sqrt(diffusivity) * (.4 * factor + .17), liquidSide = liquidRate * t.clearLiquid;
                gas.liquidUnits = liquidRate * state.liquidTime;
                gas.filmCoefficient = state.interfaceArea == 0 ? Double.POSITIVE_INFINITY : liquidSide / state.interfaceArea;
                gas.henry = by.atOnce() ? t.henry[g] * state.water.specificVolume() : by.henry(kelvin);
                double atInterface = t.partialPressure[g] / gas.henry;
                if (by.atOnce()) {
                    gas.hatta = Double.POSITIVE_INFINITY;
                    gas.enhancement = gas.enhancementLimit = reversible(t, state.carried, t.molecule[g], t.ionised[g], atInterface, diffusivity);
                } else {
                    gas.hatta = state.interfaceArea == 0 ? 0 : Math.sqrt(rate * diffusivity) * state.interfaceArea / liquidSide;
                    gas.enhancementLimit = limit(slow, diffusivity * atInterface);
                    gas.enhancement = enhancement(gas.hatta, gas.enhancementLimit);
                }
                double partition = gas.henry / (GAS_CONSTANT * kelvin);
                gas.strippingFactor = t.gasFlow == 0 ? 0 : partition * t.gasFlow / t.liquidFlow;
                // lambda / (E NL) without the liquid flow, which cancels.
                liquidResistance = partition * gasVelocity / (gas.enhancement * liquidSide);
            }
            gas.overallUnits = gasSide == 0 || t.clearLiquid == 0 ? 0 : 1 / (1 / gas.gasUnits + liquidResistance);
            gas.efficiency = -DeterministicMath.expm1(-gas.overallUnits);
        }
    }

    /** The AIChE's gas side at the F-factor {@code factor}: the transfer units times the root of the Schmidt number. */
    private static double gasSide(Tray t, double factor) {
        return Math.max(0, .776 + 4.57 * t.weirHeight - .238 * factor + 104.8 * t.liquidFlow / t.weirLength);
    }

    /**
     * The film model's enhancement of a gas that gives its proton at once and may take it back (Olander 1960): {@code 1 + (what its ions carry) / (D (Ai - A0))}, the gas at
     * {@code atInterface} and its {@code molecule} in the liquid, mol/m3. All bases and the gas stand on their equilibria at both ends of the film, each base with its whole amount,
     * and as many protons cross with the bases as ions with the gas. With {@code s} the hydrogen ion at the interface over the liquid's, a base's protonated part goes from
     * {@code F} to {@code F s (B + F) / (B + s F)} and the ions beside a molecule of the gas from {@code r} to {@code r / s}, so the tray's own ions say every constant:
     * {@code (s - 1) P(s) / Dc + r A0 = r Ai / s} with {@code P(s) = sum D B F / (B + s F)}, and {@code E - 1 = P / (D (A0 + s P / (Dc r)))}, which has a value at {@code Ai = A0} too.
     * The left side less the right rises and is concave, so Newton from the left of the root stays there. The gas's ions diffuse as the bases do on the mean ({@code Dc}),
     * water's anion as the gas.
     *
     * <p>It is 1 without a base or an ion, {@code 1 + Dc r / D} for a trace, and falls with the driving force to the irreversible limit, {@code 1 + sum D B / (D Ai)}: the free
     * base is all there is to bring.</p>
     */
    private static double reversible(Tray t, double[] carried, double molecule, double r, double atInterface, double diffusivity) {
        double all = diffusivity * t.hydroxide, free = t.hydroxide;
        for (int a = 0; a < t.amines.length; a++) if (t.protonated[a] > 0) {
            all += carried[a];
            free += t.free[a];
        }
        if (!(all > 0) || !(r > 0)) return 1;
        double ions = all / free, liquid = r * molecule, gas = r * Math.max(atInterface, 1e-12 * molecule);
        double s = gas < liquid ? gas / liquid : 1, moved = 0;
        for (int step = 0; step < STEPS; step++) {
            // P and the slope of (s - 1) P.
            double slope = diffusivity * t.hydroxide / (s * s);
            moved = diffusivity * t.hydroxide / s;
            for (int a = 0; a < t.amines.length; a++) if (t.protonated[a] > 0) {
                double over = t.free[a] + s * t.protonated[a], share = carried[a] * t.protonated[a] / over;
                moved += share;
                slope += share * (t.free[a] + t.protonated[a]) / over;
            }
            double by = (gas / s - liquid - (s - 1) * moved / ions) / (slope / ions + gas / (s * s));
            if (!(by > 1e-15 * s)) break;
            s += by;
        }
        return 1 + moved / (diffusivity * (molecule + s * moved / (ions * r)));
    }

    /** The film model's instantaneous limit of an irreversible reaction: what {@code amines} bring over what {@code gas}, at the interface in its own equilibrium with the vapour, does. */
    private static double limit(double amines, double gas) {
        return amines == 0 ? 1 : 1 + amines / gas;
    }

    /** Wellek's {@code (E - 1)^-n = (limit - 1)^-n + (Ha/tanh Ha - 1)^-n}, written so that either term may be 0 and the limit infinite. */
    private static double enhancement(double hatta, double limit) {
        double square = hatta * hatta;
        double first = hatta < SMALL_HATTA ? square * (1. / 3 - square * (1. / 45 - 2 * square / 945)) : hatta / DeterministicMath.tanh(hatta) - 1;
        if (first == 0 || limit == 1) return 1;
        return 1 + first / DeterministicMath.pow(1 + DeterministicMath.pow(first / (limit - 1), WELLEK), 1 / WELLEK);
    }

    private static double gasDiffusivity(Tray t, double kgPerMol, double volume) {
        double roots = DeterministicMath.cbrt(volume) + DeterministicMath.cbrt(t.gasDiffusionVolume);
        return 1.013e-2 * DeterministicMath.pow(t.temperature, 1.75) * Math.sqrt(1e-3 / kgPerMol + 1e-3 / t.gasMolarMass) / (t.pressure * roots * roots);
    }

    /** Water's surface tension, N/m (IAPWS R1-76(2014)); held above 623.15 K, as the water module's liquid. */
    static double surfaceTension(double kelvin) {
        double t = 1 - Math.min(kelvin, Iapws97Region1.MAXIMUM_TEMPERATURE) / CRITICAL_KELVIN;
        return .2358 * DeterministicMath.pow(t, 1.256) * (1 - .625 * t);
    }

    private static void check(Tray t) {
        positive("temperature", t.temperature); positive("pressure", t.pressure);
        positive("bubbling area", t.bubblingArea); positive("weir length", t.weirLength); notNegative("weir height", t.weirHeight);
        positive("free area", t.freeArea);
        if (t.freeArea > 1) throw new IllegalArgumentException("free area: must be at most 1, got " + t.freeArea);
        notNegative("clear liquid", t.clearLiquid); notNegative("liquid flow", t.liquidFlow); notNegative("gas flow", t.gasFlow);
        positive("gas density", t.gasDensity); positive("gas viscosity", t.gasViscosity);
        positive("gas molar mass", t.gasMolarMass); positive("gas diffusion volume", t.gasDiffusionVolume);
        positive("liquid density", t.liquidDensity);
        double fraction = 0;
        for (int a = 0; a < t.amines.length; a++) {
            java.util.Objects.requireNonNull(t.amines[a], "rate");
            notNegative("amine mass fraction", t.massFraction[a]);
            notNegative("free amine", t.free[a]);
            notNegative("protonated amine", t.protonated[a]);
            fraction += t.massFraction[a];
        }
        if (fraction > 1) throw new IllegalArgumentException("amine mass fraction: must be at most 1, got " + fraction);
        notNegative("water's anion", t.hydroxide);
        for (int g = 0; g < t.gases.length; g++) {
            positive("molar mass", t.kilogramsPerMole[g]); positive("diffusion volume", t.diffusionVolume[g]); notNegative("partial pressure", t.partialPressure[g]);
            if (t.gases[g] == null) continue;
            notNegative("loading", t.loading[g]); notNegative("molecule", t.molecule[g]); notNegative("ions beside a molecule", t.ionised[g]);
            if (t.gases[g].atOnce()) positive("Henry constant", t.henry[g]);
        }
    }

    private static void positive(String name, double value) {
        if (!(value > 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and above 0, got " + value);
    }

    private static void notNegative(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }
}
