package com.wormzjl.icheme.science.reactor;

import java.util.List;

/**
 * The trickle bed's only door to properties (batch 2026-12-11-catalyst-trickle-bed, K3.2): a flash at a temperature and a
 * pressure, a flash at a pressure and an enthalpy, and the liquid's standard density for the solubility law. Amounts are
 * moles on {@link #components()}'s axis; energies are J on the property model's datum. A flash answers {@link Phases} or
 * {@link Refused}, never a guess: the solve that asked it is refused with the reason. {@code checkpoint} is the worker's cancel
 * and budget: it runs before a flash and in it, and what it throws passes through.
 *
 * <p>The production form is {@link EngineBedThermo} (the fluid engine); tests use a fixed-property form. No other class of
 * {@code science/reactor} calls a property.
 */
public interface BedThermo {
    /** The component axis of every amount this thermo takes and gives. */
    List<String> components();

    /** The equilibrium of {@code moles} at {@code kelvin} and {@code pascal}. */
    Flash tp(double kelvin, double pascal, double[] moles, Runnable checkpoint);

    /** The equilibrium of {@code moles} at {@code pascal} and the enthalpy {@code joule}; {@code guessKelvin} starts the search. */
    Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint);

    /**
     * The standard liquid density, kg/m³, of the cuts in {@code moles} mixed by volume (each cut's standard density on its
     * mass, as the law check's {@code sgOf}); the solubility law's density ({@link Solubility}). 0 where {@code moles} hold no cut.
     */
    double standardDensity(double[] moles);

    /**
     * The heat capacity of the flash's stream, J/K, where the property model gives one; NaN where it does not, and the bed solve
     * takes its stated estimate ({@link BedSolve#estimatedHeatCapacity}). It serves the march's rise in the first half of the
     * top zone only: the energy of every zone is closed by its outlet's flash.
     */
    default double heatCapacity(Phases phases) {
        return Double.NaN;
    }

    /** A flash's answer. */
    sealed interface Flash permits Phases, Refused {
    }

    /** A flash the property model refused or did not converge, with its reason. */
    record Refused(String reason) implements Flash {
    }
}
