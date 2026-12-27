package com.wormzjl.icheme.science.masstransfer;

import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.water.Iapws97Region1;

/**
 * The rate law of an amine absorber's sieve tray (batch 2026-12-25-amine-absorption, plan D6): a Murphree vapour efficiency
 * for hydrogen sulfide and one for carbon dioxide from one tray's state. Pure: no column type, no catalog. Its reference is
 * {@code tools/amine-absorption/tray-rate-law.mjs}; the sources as read are the batch's {@code TRAY_MASS_TRANSFER_DATA.md},
 * {@code VERSTEEG_KINETICS_DATA.md} and {@code WEILAND_PROPERTIES_DATA.md}. SI units.
 *
 * <p>Two films with the liquid mixed on the tray: {@code 1/NOG = 1/NG + lambda / (E NL)}, {@code E_MV = 1 - exp(-NOG)},
 * {@code lambda = (He / RT) (QG / QL)}. NG and NL are the AIChE's (1958), the interface area Zuiderweg's (1982), the
 * enhancement E Wellek's (1978). The interface area enters through the Hatta number alone: the liquid side's {@code kL a} is
 * the AIChE's whole. Hydrogen sulfide only passes a proton, so its reaction is at its instantaneous limit.</p>
 *
 * <p>Several amines react side by side: {@code Ha^2 = D sum k[B]}, the instantaneous limit sums over them, and the logarithm of the
 * solution's viscosity is theirs by mass. A gas that the water takes up as an ion, whatever stands in it (ammonia, a strong
 * acid), meets the gas film alone ({@link #gasFilm}, S51).</p>
 *
 * <p>Zero flows and heights have values: no gas flow leaves the gas film alone, {@code 1 - exp(-NG)}; no liquid flow leaves a
 * liquid that is renewed by the gas alone; no clear liquid gives an efficiency of 0, and so does a gas load at which the
 * AIChE's gas side falls to 0 (an F-factor far above flooding).</p>
 */
public final class TrayRateLaw {
    private static final double GAS_CONSTANT = 8.314462618;
    private static final double WATER_KG_PER_MOL = .0180153, TRIPLE_POINT = 273.16, CRITICAL_KELVIN = 647.096;
    /** The gases the law has a reaction for, by compound. */
    public static final java.util.List<String> GASES = java.util.List.of("CarbonDioxide", "HydrogenSulfide");
    /** The one an amine reacts with. */
    public static final String CARBON_DIOXIDE = GASES.get(0);
    private static final double WELLEK = 1.35;
    /** Zuiderweg's factors of the interface area, with the exponents .37 and .53. */
    private static final double SPRAY = 40, FROTH = 43;
    /** The blend's width in the logarithm of the switch ratio: from a half to 2. */
    private static final double LN_4 = DeterministicMath.log(4);
    /** Below this Hatta number {@code Ha / tanh Ha - 1} is taken from its series (the difference loses its digits). */
    private static final double SMALL_HATTA = .05;

    private static final double CARBON_DIOXIDE_KG_PER_MOL = .04401, HYDROGEN_SULFIDE_KG_PER_MOL = .03408;
    /** Fuller's diffusion volumes, cm3/mol; hydrogen sulfide's from its atoms. */
    private static final double CARBON_DIOXIDE_VOLUME = 26.9, HYDROGEN_SULFIDE_VOLUME = 27.52;
    private static final double LN_1000 = DeterministicMath.log(1000);
    /** Hydrogen sulfide's Henry constant over water, Pa kg/mol: {@code ln K = a/T + c + d T} in Pa kg/kmol (Weiland 1993, Table I). */
    static double henryHydrogenSulfide(double kelvin) {
        return DeterministicMath.exp(-4778.603386 / kelvin + 45.353452 + -.028978205 * kelvin - LN_1000);
    }

    private TrayRateLaw() {}

    /** One tray's state, filled by the caller. */
    public static final class Tray {
        /** The amines' rates, each with its share of the mass of amines and water, and its free (molecular) moles per m3 of solution. */
        public AqueousRecords.Rate[] amines;
        public double[] massFraction, free;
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
        /** The gases' moles per mole of all amines. */
        public double carbonDioxideLoading, hydrogenSulfideLoading;
        /** The gases' partial pressures in the tray's vapour, Pa. */
        public double carbonDioxidePressure, hydrogenSulfidePressure;

        public Tray() {}
    }

    /** One gas's result. */
    public static final class Gas {
        /** The Murphree vapour efficiency, 0 to 1. */
        public double efficiency;
        /** The gas side's and the overall transfer units, and the stripping factor lambda (infinite without a liquid flow). */
        public double gasUnits, overallUnits, strippingFactor;
        /** The Hatta number (infinite for hydrogen sulfide: its reaction is instantaneous). */
        public double hatta;
        /** The enhancement and its instantaneous limit; the limit is 1 without free amine and infinite at no partial pressure. */
        public double enhancement, enhancementLimit;
        /** The molecular gas's Henry constant, Pa m3/mol, and its diffusivity in the gas, m2/s. */
        public double henry, gasDiffusivity;

        private Gas() {}
    }

    /** A solve's result, owned by the caller and used by one thread; {@link #solve} fills every field. */
    public static final class State {
        public final Gas carbonDioxide = new Gas(), hydrogenSulfide = new Gas();
        /**
         * The interface area per bubbling area, the flow parameter over its value at the spray and froth switch (infinite
         * without a gas flow) and the froth form's share of the area's logarithm: 0 below half the switch, 1 above twice it.
         */
        public double interfaceArea, switchRatio, frothShare;
        /** The liquid's residence time (s), its transfer units without reaction (both infinite without a flow) and its film coefficient (m/s, infinite without an area). */
        public double liquidTime, liquidUnits, filmCoefficient;
        /** The solution's viscosity over water's, the gases' and the first amine's diffusivity in it (m2/s), and carbon dioxide's rate constant with that amine (m3/(mol s)). */
        public double viscosityRatio, diffusivity, amineDiffusivity, rateConstant;

        private final Iapws97Region1.Liquid water = new Iapws97Region1.Liquid();

        public State() {}
    }

    /** The two efficiencies of {@code tray} into {@code state}. Allocates nothing. Refuses an input that is not finite or has no meaning. */
    public static void solve(Tray t, State state) {
        check(t);
        double kelvin = t.temperature, fraction = 0, molar = 0;
        for (int a = 0; a < t.amines.length; a++) {
            fraction += t.massFraction[a];
            molar += t.massFraction[a] / t.amines[a].kilogramsPerMole();
        }
        double loading = t.carbonDioxideLoading + t.hydrogenSulfideLoading, viscosity = 0;
        for (int a = 0; a < t.amines.length && fraction > 0; a++) viscosity += t.massFraction[a] / fraction * t.amines[a].viscosity(kelvin, 100 * fraction, loading);
        state.viscosityRatio = DeterministicMath.exp(viscosity);
        // Carbon dioxide's in water (Versteeg 1996) by the viscosity ratio; hydrogen sulfide diffuses as it.
        double diffusivity = 2.35e-6 * DeterministicMath.exp(-2119 / kelvin) * DeterministicMath.pow(state.viscosityRatio, -.8);
        // Totals per m3 of solution: the mass fraction is without the gas.
        double solvent = t.liquidDensity / (1 + molar * (t.carbonDioxideLoading * CARBON_DIOXIDE_KG_PER_MOL + t.hydrogenSulfideLoading * HYDROGEN_SULFIDE_KG_PER_MOL));
        double total = 0, water = solvent * (1 - fraction) / WATER_KG_PER_MOL;
        for (int a = 0; a < t.amines.length; a++) total += solvent * t.massFraction[a] / t.amines[a].kilogramsPerMole();
        state.diffusivity = diffusivity;
        // The rate, 1/s, at which all amines take carbon dioxide; and what they bring to the film's reaction plane, for a gas that takes them as their records say and for one that takes one.
        double rate = 0, slow = 0, fast = 0;
        for (int a = 0; a < t.amines.length; a++) {
            double free = t.free[a], own = t.amines[a].at(kelvin, free, water), moves = t.amines[a].diffusivity(kelvin, total);
            if (a == 0) {
                state.rateConstant = own;
                state.amineDiffusivity = moves;
            }
            rate += own * free;
            slow += moves * free / t.amines[a].perMole();
            fast += moves * free;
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

        // The liquid side's kL a per second on the clear liquid (AIChE), and over the tray's area the coefficient kL A' in m/s.
        double liquidRate = 19700 * Math.sqrt(diffusivity) * (.4 * factor + .17), liquidSide = liquidRate * t.clearLiquid;
        state.liquidTime = t.clearLiquid == 0 ? 0 : t.clearLiquid * t.bubblingArea / t.liquidFlow;
        state.liquidUnits = liquidRate * state.liquidTime;
        state.filmCoefficient = state.interfaceArea == 0 ? Double.POSITIVE_INFINITY : liquidSide / state.interfaceArea;
        double gasSide = gasSide(t, factor);

        Gas carbon = state.carbonDioxide, sulfide = state.hydrogenSulfide;
        carbon.henry = 2.82e6 * DeterministicMath.exp(-2044 / kelvin);
        Iapws97Region1.liquid(TRIPLE_POINT, kelvin, t.pressure, state.water);
        sulfide.henry = henryHydrogenSulfide(kelvin) * state.water.specificVolume();
        double hatta = state.interfaceArea == 0 ? 0
                : Math.sqrt(rate * diffusivity) * state.interfaceArea / liquidSide;
        carbon.hatta = hatta;
        carbon.enhancementLimit = limit(slow, diffusivity * (t.carbonDioxidePressure / carbon.henry));
        carbon.enhancement = enhancement(hatta, carbon.enhancementLimit);
        sulfide.hatta = Double.POSITIVE_INFINITY;
        sulfide.enhancementLimit = limit(fast, diffusivity * (t.hydrogenSulfidePressure / sulfide.henry));
        sulfide.enhancement = sulfide.enhancementLimit;
        films(t, carbon, CARBON_DIOXIDE_KG_PER_MOL, CARBON_DIOXIDE_VOLUME, gasSide, gasVelocity, liquidSide);
        films(t, sulfide, HYDROGEN_SULFIDE_KG_PER_MOL, HYDROGEN_SULFIDE_VOLUME, gasSide, gasVelocity, liquidSide);
    }

    /** The AIChE's gas side at the F-factor {@code factor}: the transfer units times the root of the Schmidt number. */
    private static double gasSide(Tray t, double factor) {
        return Math.max(0, .776 + 4.57 * t.weirHeight - .238 * factor + 104.8 * t.liquidFlow / t.weirLength);
    }

    /**
     * The efficiency on {@code t} of a gas of {@code kgPerMol} and Fuller's {@code volume}, cm3/mol, that the water takes up as an ion: the
     * gas film alone, {@code 1 - exp(-NG)}; 0 without clear liquid. It reads no amine of the tray.
     */
    public static double gasFilm(Tray t, double kgPerMol, double volume) {
        if (t.clearLiquid == 0) return 0;
        double side = gasSide(t, t.gasFlow / t.bubblingArea * Math.sqrt(t.gasDensity));
        return -DeterministicMath.expm1(-gasUnits(t, gasDiffusivity(t, kgPerMol, volume), side));
    }

    /** The film model's instantaneous limit: what {@code amines} bring over what {@code gas}, at the interface in its own equilibrium with the vapour, does. */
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

    private static void films(Tray t, Gas gas, double kgPerMol, double volume, double gasSide, double gasVelocity, double liquidSide) {
        gas.gasDiffusivity = gasDiffusivity(t, kgPerMol, volume);
        gas.gasUnits = gasUnits(t, gas.gasDiffusivity, gasSide);
        double partition = gas.henry / (GAS_CONSTANT * t.temperature);
        gas.strippingFactor = t.gasFlow == 0 ? 0 : partition * t.gasFlow / t.liquidFlow;
        // lambda / (E NL) without the liquid flow, which cancels.
        double liquidResistance = partition * gasVelocity / (gas.enhancement * liquidSide);
        gas.overallUnits = gasSide == 0 || t.clearLiquid == 0 ? 0 : 1 / (1 / gas.gasUnits + liquidResistance);
        gas.efficiency = -DeterministicMath.expm1(-gas.overallUnits);
    }

    private static double gasDiffusivity(Tray t, double kgPerMol, double volume) {
        double roots = DeterministicMath.cbrt(volume) + DeterministicMath.cbrt(t.gasDiffusionVolume);
        return 1.013e-2 * DeterministicMath.pow(t.temperature, 1.75) * Math.sqrt(1e-3 / kgPerMol + 1e-3 / t.gasMolarMass) / (t.pressure * roots * roots);
    }

    private static double gasUnits(Tray t, double diffusivity, double gasSide) {
        return gasSide / Math.sqrt(t.gasViscosity / (t.gasDensity * diffusivity));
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
        if (t.amines.length == 0) throw new IllegalArgumentException("amines: the law needs one with a rate");
        double fraction = 0;
        for (int a = 0; a < t.amines.length; a++) {
            java.util.Objects.requireNonNull(t.amines[a], "rate");
            notNegative("amine mass fraction", t.massFraction[a]);
            notNegative("free amine", t.free[a]);
            fraction += t.massFraction[a];
        }
        if (fraction > 1) throw new IllegalArgumentException("amine mass fraction: must be at most 1, got " + fraction);
        notNegative("carbon dioxide loading", t.carbonDioxideLoading); notNegative("hydrogen sulfide loading", t.hydrogenSulfideLoading);
        notNegative("carbon dioxide pressure", t.carbonDioxidePressure); notNegative("hydrogen sulfide pressure", t.hydrogenSulfidePressure);
    }

    private static void positive(String name, double value) {
        if (!(value > 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and above 0, got " + value);
    }

    private static void notNegative(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }
}
