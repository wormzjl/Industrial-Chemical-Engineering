package com.wormzjl.icheme.science.solute;

import com.wormzjl.icheme.science.solute.AmineLaw.Species;

/**
 * How much of the carbon dioxide and the hydrogen sulfide in an aqueous amine is bound to the amine: the one conversion between
 * a liquid's totals and the network's compounds (the amine, its two bound compounds and the molecular gases). The equilibrium is
 * {@link AmineLaw}'s; this class states which of its species make a bound compound.
 *
 * <p>A bound compound is one amine and one gas. With {@code s = (AmH + AmCOO) / (AmH + AmCOO + H)} the bound carbon dioxide is
 * {@code s (HCO3 + CO3 + AmCOO)}, the bound sulfide {@code s HS} and the free amine {@code Am + s (AmCOO + CO3 + OH + strong
 * anion)}; the charge balance makes the free and the bound amine the whole of it. No term is a difference, so none is ever
 * negative and the bound gas never exceeds the amine: without amine it is 0. An ion that only the hydrogen ion balances (a gas in water without amine)
 * counts as molecular gas. {@code s} is 1 to about 1e-8 wherever there is amine.</p>
 *
 * <p>Amounts are mol or mol/s, in and out alike. Pure; the calls that take a {@link State} allocate nothing. Outside the law's
 * data the split extrapolates ({@link State#outsideRange()}).</p>
 */
public final class BoundGas {
    private static final double WATER_KG_PER_MOL = 0.0180153;
    /**
     * The least water the law reads: this share of the liquid's moles, and so much that a gas is at most this molality, ten times
     * what any solution holds (the interactions grow with the molality without bound). Under it {@link State#littleWater()}.
     */
    public static final double MINIMUM_WATER_FRACTION = 1.0e-6, MAXIMUM_GAS_MOLALITY = 100.0;
    /** A gas below this share of the amine, and an amine below this molality, is read there: their coefficients stay finite. */
    private static final double TRACE = 1.0e-14;
    /** The amount of a gas that a caller of {@link #splitWithTraces} does not name at all. */
    public static final double ABSENT = -1.0;

    private BoundGas() {}

    /** A split's result and scratch, owned by the caller and used by one thread; no result depends on what it held before. */
    public static final class State {
        private final AmineLaw.State law = new AmineLaw.State();
        private double boundCarbonDioxide, boundHydrogenSulfide, molecularCarbonDioxide, molecularHydrogenSulfide, freeAmine;
        private double carbonDioxidePascal, hydrogenSulfidePascal;
        private double freeAmineShare, waterKilograms, carbonDioxideMolality, hydrogenSulfideMolality;
        private boolean littleWater;

        public double boundCarbonDioxide() { return boundCarbonDioxide; }
        public double boundHydrogenSulfide() { return boundHydrogenSulfide; }
        public double molecularCarbonDioxide() { return molecularCarbonDioxide; }
        public double molecularHydrogenSulfide() { return molecularHydrogenSulfide; }
        /** The amine that stands in neither bound compound; a strong acid's salt is part of it. */
        public double freeAmine() { return freeAmine; }
        /** The gases' fugacities over the liquid, Pa; 0 for a gas the liquid holds none of. */
        public double carbonDioxidePascal() { return carbonDioxidePascal; }
        public double hydrogenSulfidePascal() { return hydrogenSulfidePascal; }
        /** Whether the law settled. If not, the fields hold its last pass, which may be not finite: the caller decides. */
        public boolean settled() { return law.converged; }
        /** Whether the temperature or the amine lies outside the law's data. */
        public boolean outsideRange() { return law.outsideRange; }
        /** Whether the liquid holds less water than the law reads. */
        public boolean littleWater() { return littleWater; }

        /** The law's own result, on molalities in {@link #waterKilograms()} of water. */
        public AmineLaw.State law() { return law; }
        public double waterKilograms() { return waterKilograms; }
        /** The free amine per mole of amine, also where the liquid holds none. */
        public double freeAmineShare() { return freeAmineShare; }
        /** Each gas's molality as the law read it: a trace's is that of the least it reads. */
        public double carbonDioxideMolality() { return carbonDioxideMolality; }
        public double hydrogenSulfideMolality() { return hydrogenSulfideMolality; }
    }

    /** The law's amine for a compound id; null for any other compound. */
    public static AmineLaw.Amine amine(String amineId) {
        return switch (amineId) {
            case "Monoethanolamine" -> AmineLaw.MEA;
            case "Diethanolamine" -> AmineLaw.DEA;
            case "Methyldiethanolamine" -> AmineLaw.MDEA;
            default -> null;
        };
    }

    /**
     * Splits an aqueous liquid. {@code amineMoles} is the free and the bound amine together, each gas its bound and its molecular
     * part together, and {@code strongAnion} the charge of a strong acid's anion (a heat stable salt). Any of them may be 0.
     *
     * @throws IllegalArgumentException for an amount that is negative or not finite, or a temperature that is not above 0
     */
    public static void split(AmineLaw.Amine amine, double kelvin, double water, double amineMoles, double carbonDioxide,
            double hydrogenSulfide, double strongAnion, State state) {
        requireAmount("water", water);
        requireAmount("amine", amineMoles);
        requireAmount("carbon dioxide", carbonDioxide);
        requireAmount("hydrogen sulfide", hydrogenSulfide);
        requireAmount("strong anion", strongAnion);
        double total = water + amineMoles + carbonDioxide + hydrogenSulfide;
        // An empty liquid splits into nothing; the law still needs water to read.
        double leastWater = total == 0.0 ? 1.0 : MINIMUM_WATER_FRACTION * total;
        double kilograms = kilograms(water, carbonDioxide, hydrogenSulfide, leastWater);
        solve(amine, kelvin, water, amineMoles, carbonDioxide == 0.0 ? ABSENT : carbonDioxide,
                hydrogenSulfide == 0.0 ? ABSENT : hydrogenSulfide, amineMolality(amineMoles, kilograms), strongAnion / kilograms, kilograms, state);
    }

    /** {@link #split(AmineLaw.Amine, double, double, double, double, double, double, State)} into a new state. */
    public static State split(AmineLaw.Amine amine, double kelvin, double water, double amineMoles, double carbonDioxide,
            double hydrogenSulfide, double strongAnion) {
        State state = new State();
        split(amine, kelvin, water, amineMoles, carbonDioxide, hydrogenSulfide, strongAnion, state);
        return state;
    }

    /**
     * The split for a property model, whose fugacity coefficients need a value for a gas and an amine of amount 0 too: the law
     * reads those as traces. A gas the model's list does not name is {@link #ABSENT}.
     *
     * @param strongAnionPerAmine charge of the strong acid's anion per mole of amine
     * @param leastWater the least water the law reads, mol: {@link #MINIMUM_WATER_FRACTION} of the whole liquid, other components
     *        included
     */
    public static void splitWithTraces(AmineLaw.Amine amine, double kelvin, double water, double amineMoles, double carbonDioxide,
            double hydrogenSulfide, double strongAnionPerAmine, double leastWater, State state) {
        double kilograms = kilograms(water, carbonDioxide < 0 ? 0.0 : carbonDioxide, hydrogenSulfide < 0 ? 0.0 : hydrogenSulfide, leastWater);
        double amineTotal = amineMolality(amineMoles, kilograms);
        solve(amine, kelvin, water, amineMoles, carbonDioxide, hydrogenSulfide, amineTotal, strongAnionPerAmine * amineTotal, kilograms, state);
    }

    private static double kilograms(double water, double carbonDioxide, double hydrogenSulfide, double leastWater) {
        return Math.max(Math.max(water, leastWater) * WATER_KG_PER_MOL, Math.max(carbonDioxide, hydrogenSulfide) / MAXIMUM_GAS_MOLALITY);
    }

    private static double amineMolality(double amineMoles, double kilograms) {
        return Math.max(amineMoles / kilograms, TRACE);
    }

    private static void solve(AmineLaw.Amine amine, double kelvin, double water, double amineMoles, double carbonDioxide,
            double hydrogenSulfide, double amineTotal, double strongAnion, double kilograms, State state) {
        double trace = TRACE * Math.max(amineTotal, 1.0);
        double carbon = carbonDioxide < 0 ? 0.0 : Math.max(carbonDioxide / kilograms, trace);
        double sulfur = hydrogenSulfide < 0 ? 0.0 : Math.max(hydrogenSulfide / kilograms, trace);
        AmineLaw.State law = state.law;
        AmineLaw.solve(amine, kelvin, amineTotal, carbon, sulfur, strongAnion, law);

        double paired = law.molality(Species.PROTONATED_AMINE) + law.molality(Species.CARBAMATE);
        double hydrogen = law.molality(Species.HYDROGEN_ION), s = paired / (paired + hydrogen), rest = hydrogen / (paired + hydrogen);
        double carbamate = law.molality(Species.CARBAMATE), carbonate = law.molality(Species.CARBONATE);
        double carbonIons = law.molality(Species.BICARBONATE) + carbonate + carbamate, sulfurIons = law.molality(Species.BISULFIDE);
        state.freeAmineShare = (law.molality(Species.AMINE)
                + s * (carbamate + carbonate + law.molality(Species.HYDROXIDE) + strongAnion)) / amineTotal;
        state.freeAmine = amineMoles * state.freeAmineShare;
        // An amine below the least the law reads binds in proportion to what there is; what it does not bind is molecular.
        double held = amineMoles / kilograms < TRACE ? amineMoles / (TRACE * kilograms) : 1.0;
        rest += (1.0 - held) * s;
        s *= held;
        // Moles per molality: the water's kilograms, and less for a trace, which the law read at more than there is.
        double gas = carbon == 0.0 ? 0.0 : carbonDioxide / carbon;
        state.boundCarbonDioxide = gas * s * carbonIons;
        state.molecularCarbonDioxide = gas * (law.molality(Species.CARBON_DIOXIDE) + rest * carbonIons);
        state.carbonDioxidePascal = law.carbonDioxidePascal * Math.min(gas / kilograms, 1.0);
        gas = sulfur == 0.0 ? 0.0 : hydrogenSulfide / sulfur;
        state.boundHydrogenSulfide = gas * s * sulfurIons;
        state.molecularHydrogenSulfide = gas * (law.molality(Species.HYDROGEN_SULFIDE) + rest * sulfurIons);
        state.hydrogenSulfidePascal = law.hydrogenSulfidePascal * Math.min(gas / kilograms, 1.0);
        state.carbonDioxideMolality = carbon;
        state.hydrogenSulfideMolality = sulfur;
        state.waterKilograms = kilograms;
        state.littleWater = kilograms > water * WATER_KG_PER_MOL;
    }

    private static void requireAmount(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }
}
