package com.wormzjl.icheme.science.material;

import java.util.List;

/**
 * A reaction's equilibrium constant from its species' thermochemistry (batch 2026-11-16-solute-reaction-system, CK-0): pure.
 * Standard state 1 bar for a gas; a solid at unit activity (its own {@link IdealGasThermo} block, at 1 bar).
 */
public final class ReactionEquilibrium {
    private ReactionEquilibrium() {}

    /**
     * {@code ln K(T) = -sum nu_i G_i(T) / (R T)}, {@code nu} the stoichiometric coefficients (products above 0, reactants
     * below), {@code G} each species' Gibbs energy at 1 bar ({@link IdealGasThermo#gibbs}).
     */
    public static double lnK(List<IdealGasThermo> species, double[] coefficients, double kelvin) {
        if (species.size() != coefficients.length) throw new IllegalArgumentException("one coefficient per species: " + species.size() + " species, " + coefficients.length + " coefficients");
        double sum = 0;
        for (int i = 0; i < coefficients.length; i++) sum += coefficients[i] * species.get(i).gibbs(kelvin);
        return -sum / (IdealGasThermo.R * kelvin);
    }
}
