package com.wormzjl.icheme.science.aqueous;

import java.util.List;

/** The water of one amine and its two gases by the one law, on the bundled records: what tests of its callers compare with. */
public final class OneAmine {
    private static final int AMINE = 0, CARBON = 1, SULFUR = 2;
    private final AqueousPlan plan;
    private final AqueousState state = new AqueousState();

    public OneAmine(String amine) {
        plan = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of(amine, "CarbonDioxide", "HydrogenSulfide", "Water"), AqueousPlanTest.TAGS);
    }

    /** Solves the totals, mol per kg of water, at {@code kelvin} beside {@code anion} mol/kg of a strong acid's charge. */
    public OneAmine solve(double kelvin, double amine, double carbon, double sulfur, double anion) {
        AqueousLaw.solve(plan, kelvin, new double[] {amine, carbon, sulfur}, null, anion, 0, state);
        return this;
    }

    public OneAmine solve(double kelvin, double amine, double carbon, double sulfur) { return solve(kelvin, amine, carbon, sulfur, 0); }

    public boolean converged() { return state.converged; }
    /** Pa over the water, and mol/kg of the molecule in it. */
    public double carbonDioxidePascal() { return state.pressure(CARBON); }
    public double hydrogenSulfidePascal() { return state.pressure(SULFUR); }
    public double carbonDioxide() { return state.molecule(CARBON); }
    public double hydrogenSulfide() { return state.molecule(SULFUR); }
    /** Mol/kg that the amine holds. */
    public double boundCarbonDioxide() { return state.bound(CARBON, AMINE); }
}
