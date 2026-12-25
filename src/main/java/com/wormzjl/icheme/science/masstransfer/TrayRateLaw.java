package com.wormzjl.icheme.science.masstransfer;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.AmineLaw;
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
 * <p>Zero flows and heights have values: no gas flow leaves the gas film alone, {@code 1 - exp(-NG)}; no liquid flow leaves a
 * liquid that is renewed by the gas alone; no clear liquid gives an efficiency of 0, and so does a gas load at which the
 * AIChE's gas side falls to 0 (an F-factor far above flooding).</p>
 */
public final class TrayRateLaw {
    private static final double GAS_CONSTANT = 8.314462618;
    private static final double WATER_KG_PER_MOL = .0180153, TRIPLE_POINT = 273.16, CRITICAL_KELVIN = 647.096;
    /** The temperature of the zwitterion set of diethanolamine, K. */
    private static final double KINETICS_KELVIN = 298.15;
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
    /** Hydrogen sulfide's Henry constant over water, Pa kg/mol: the row {@link AmineLaw} holds (Weiland 1993, Table I). */
    static final AmineLaw.Constant HENRY_HYDROGEN_SULFIDE = new AmineLaw.Constant(-4778.603386, 0, 45.353452, -.028978205, 0, -1);

    private TrayRateLaw() {}

    /**
     * One amine's rate data. The rate constant of carbon dioxide, m3/(mol s), is {@code rate exp(-activation / T)} on the
     * free amine (Versteeg 1996) or, where {@code zwitterion} is above 0, the zwitterion form
     * {@code 1 / (1/zwitterion + 1/(byAmine [amine] + byWater [water]))} at 298.15 K times
     * {@code exp(-activation (1/T - 1/298.15))}. {@code amines} is the moles of amine one mole of carbon dioxide takes;
     * {@code d0, d1, d2} Snijder's (1993) {@code ln D = d0 + d1/T + d2 C}; {@code a} to {@code g} Weiland's (1998, equation 5)
     * viscosity ratio.
     */
    record Rates(double kgPerMol, double rate, double activation, double zwitterion, double byAmine, double byWater, double amines,
                 double d0, double d1, double d2, double a, double b, double c, double d, double e, double f, double g) {
        double constant(double kelvin, double freeAmine, double water) {
            return zwitterion > 0
                    ? DeterministicMath.exp(-activation * (1 / kelvin - 1 / KINETICS_KELVIN)) / (1 / zwitterion + 1 / (byAmine * freeAmine + byWater * water))
                    : rate * DeterministicMath.exp(-activation / kelvin);
        }

        /** The solution's viscosity over water's; {@code percent} the amine's mass percent without gas, {@code loading} mol/mol. */
        double viscosityRatio(double kelvin, double percent, double loading) {
            return DeterministicMath.exp(((a * percent + b) * kelvin + c * percent + d) * (loading * (e * percent + f * kelvin + g) + 1) * percent / (kelvin * kelvin));
        }
    }

    static final Rates MEA = new Rates(.06108, 4.4e8, 5400, 0, 0, 0, 2, -13.275, -2198.3, -7.8142e-5,
            0, 0, 21.186, 2373, .01015, .0093, -2.2589);
    /** Versteeg and Oyevaar's (1989) zwitterion set with monoethanolamine's temperature factor: no source gives its own. */
    static final Rates DEA = new Rates(.10514, 0, 5400, 3.24, .71e-3, 1.7e-6, 2, -13.268, -2287.7, -19.699e-5,
            -.0724, -3.4363, 54.319, 3628, -.0015, 0, .2104);
    /** Tomcej and Otto's (1989) rate: Versteeg's own equation 42 is 2.3 times his tables. */
    static final Rates MDEA = new Rates(.11916, 1.62e5, 5134, 0, 0, 0, 1, -13.088, -2360.7, -24.727e-5,
            -.1944, .4315, 80.684, 2889.1, .0106, 0, -.2141);

    static Rates rates(AmineLaw.Amine amine) {
        return switch (amine.id()) {
            case "mea" -> MEA;
            case "dea" -> DEA;
            case "mdea" -> MDEA;
            default -> throw new IllegalArgumentException("no rate data for the amine " + amine.id());
        };
    }

    /** One tray's state, filled by the caller. */
    public static final class Tray {
        public AmineLaw.Amine amine;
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
        /** The amine's share of the mass of amine and water, and the gases' moles per mole of amine. */
        public double amineMassFraction, carbonDioxideLoading, hydrogenSulfideLoading;
        /** The free (molecular) amine, mol per m3 of solution. */
        public double freeAmine;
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
        /** The solution's viscosity over water's, the gases' and the amine's diffusivity in it (m2/s), and carbon dioxide's rate constant (m3/(mol s)). */
        public double viscosityRatio, diffusivity, amineDiffusivity, rateConstant;

        private final Iapws97Region1.Liquid water = new Iapws97Region1.Liquid();

        public State() {}
    }

    /** The two efficiencies of {@code tray} into {@code state}. Allocates nothing. Refuses an input that is not finite or has no meaning. */
    public static void solve(Tray tray, State state) {
        solve(rates(tray.amine), tray, state);
    }

    static void solve(Rates rates, Tray t, State state) {
        check(t);
        double kelvin = t.temperature, fraction = t.amineMassFraction;
        state.viscosityRatio = rates.viscosityRatio(kelvin, 100 * fraction, t.carbonDioxideLoading + t.hydrogenSulfideLoading);
        // Carbon dioxide's in water (Versteeg 1996) by the viscosity ratio; hydrogen sulfide diffuses as it.
        double diffusivity = 2.35e-6 * DeterministicMath.exp(-2119 / kelvin) * DeterministicMath.pow(state.viscosityRatio, -.8);
        // Totals per m3 of solution: the mass fraction is without the gas.
        double solvent = t.liquidDensity / (1 + fraction / rates.kgPerMol
                * (t.carbonDioxideLoading * CARBON_DIOXIDE_KG_PER_MOL + t.hydrogenSulfideLoading * HYDROGEN_SULFIDE_KG_PER_MOL));
        double total = solvent * fraction / rates.kgPerMol, water = solvent * (1 - fraction) / WATER_KG_PER_MOL;
        state.diffusivity = diffusivity;
        state.amineDiffusivity = DeterministicMath.exp(rates.d0 + rates.d1 / kelvin + rates.d2 * total);
        state.rateConstant = rates.constant(kelvin, t.freeAmine, water);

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
        double gasSide = Math.max(0, .776 + 4.57 * t.weirHeight - .238 * factor + 104.8 * t.liquidFlow / t.weirLength);

        Gas carbon = state.carbonDioxide, sulfide = state.hydrogenSulfide;
        carbon.henry = 2.82e6 * DeterministicMath.exp(-2044 / kelvin);
        Iapws97Region1.liquid(TRIPLE_POINT, kelvin, t.pressure, state.water);
        sulfide.henry = HENRY_HYDROGEN_SULFIDE.at(kelvin) * state.water.specificVolume();
        double hatta = state.interfaceArea == 0 ? 0
                : Math.sqrt(state.rateConstant * t.freeAmine * diffusivity) * state.interfaceArea / liquidSide;
        carbon.hatta = hatta;
        carbon.enhancementLimit = limit(state, t.freeAmine, rates.amines, t.carbonDioxidePressure / carbon.henry);
        carbon.enhancement = enhancement(hatta, carbon.enhancementLimit);
        sulfide.hatta = Double.POSITIVE_INFINITY;
        sulfide.enhancementLimit = limit(state, t.freeAmine, 1, t.hydrogenSulfidePressure / sulfide.henry);
        sulfide.enhancement = sulfide.enhancementLimit;
        films(t, carbon, CARBON_DIOXIDE_KG_PER_MOL, CARBON_DIOXIDE_VOLUME, gasSide, gasVelocity, liquidSide);
        films(t, sulfide, HYDROGEN_SULFIDE_KG_PER_MOL, HYDROGEN_SULFIDE_VOLUME, gasSide, gasVelocity, liquidSide);
    }

    /** The film model's instantaneous limit with {@code gas} mol/m3 at the interface, the gas's own equilibrium with the vapour. */
    private static double limit(State state, double freeAmine, double amines, double gas) {
        return freeAmine == 0 ? 1 : 1 + state.amineDiffusivity * freeAmine / (amines * state.diffusivity * gas);
    }

    /** Wellek's {@code (E - 1)^-n = (limit - 1)^-n + (Ha/tanh Ha - 1)^-n}, written so that either term may be 0 and the limit infinite. */
    private static double enhancement(double hatta, double limit) {
        double square = hatta * hatta;
        double first = hatta < SMALL_HATTA ? square * (1. / 3 - square * (1. / 45 - 2 * square / 945)) : hatta / DeterministicMath.tanh(hatta) - 1;
        if (first == 0 || limit == 1) return 1;
        return 1 + first / DeterministicMath.pow(1 + DeterministicMath.pow(first / (limit - 1), WELLEK), 1 / WELLEK);
    }

    private static void films(Tray t, Gas gas, double kgPerMol, double volume, double gasSide, double gasVelocity, double liquidSide) {
        double roots = DeterministicMath.cbrt(volume) + DeterministicMath.cbrt(t.gasDiffusionVolume);
        gas.gasDiffusivity = 1.013e-2 * DeterministicMath.pow(t.temperature, 1.75) * Math.sqrt(1e-3 / kgPerMol + 1e-3 / t.gasMolarMass) / (t.pressure * roots * roots);
        gas.gasUnits = gasSide / Math.sqrt(t.gasViscosity / (t.gasDensity * gas.gasDiffusivity));
        double partition = gas.henry / (GAS_CONSTANT * t.temperature);
        gas.strippingFactor = t.gasFlow == 0 ? 0 : partition * t.gasFlow / t.liquidFlow;
        // lambda / (E NL) without the liquid flow, which cancels.
        double liquidResistance = partition * gasVelocity / (gas.enhancement * liquidSide);
        gas.overallUnits = gasSide == 0 || t.clearLiquid == 0 ? 0 : 1 / (1 / gas.gasUnits + liquidResistance);
        gas.efficiency = -DeterministicMath.expm1(-gas.overallUnits);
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
        notNegative("amine mass fraction", t.amineMassFraction);
        if (t.amineMassFraction > 1) throw new IllegalArgumentException("amine mass fraction: must be at most 1, got " + t.amineMassFraction);
        notNegative("carbon dioxide loading", t.carbonDioxideLoading); notNegative("hydrogen sulfide loading", t.hydrogenSulfideLoading);
        notNegative("free amine", t.freeAmine);
        notNegative("carbon dioxide pressure", t.carbonDioxidePressure); notNegative("hydrogen sulfide pressure", t.hydrogenSulfidePressure);
    }

    private static void positive(String name, double value) {
        if (!(value > 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and above 0, got " + value);
    }

    private static void notNegative(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }
}
