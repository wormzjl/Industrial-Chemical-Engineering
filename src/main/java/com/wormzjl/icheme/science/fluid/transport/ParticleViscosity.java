package com.wormzjl.icheme.science.fluid.transport;

import com.wormzjl.icheme.science.material.LiquidParticles;
import java.util.Objects;

/**
 * The particle factor on an oil liquid's viscosity (batch 2026-11-16-solute-reaction-system, WP5v, form A), from a method's
 * {@link LiquidParticles}: Mooney's law on the excess of the liquid's asphaltenes and cores over its cuts' default contents.
 * Pure; no state.
 */
public final class ParticleViscosity {
    private final LiquidParticles law;

    public ParticleViscosity(LiquidParticles law) {
        this.law = Objects.requireNonNull(law);
    }

    public LiquidParticles law() {
        return law;
    }

    /** Mooney's {@code L(phi, T) = [mu](T) phi / (1 - phi / phi_max)} at volume fraction {@code phi}, capped at the law's cap, and {@code kelvin}. */
    public double mooney(double phi, double kelvin) {
        double f = Math.min(law.volumeFractionCap(), Math.max(0, phi));
        double intrinsic = law.einstein() + law.amplitude() * com.wormzjl.icheme.science.math.DeterministicMath.exp(-(kelvin - law.referenceKelvin()) / law.decayKelvin());
        return intrinsic * f / (1 - f / law.maximumPacking());
    }

    /**
     * ln of the factor of a liquid of own density {@code density} kg/m3 at {@code kelvin} holding mass share {@code massShare}
     * of the law's tags where its cuts hold {@code defaultShare} by default: {@code L(phi) - L(phi_default)}, exactly 0 within
     * the default band.
     */
    public double lnFactor(double massShare, double defaultShare, double density, double kelvin) {
        if (inBand(massShare, defaultShare)) return 0;
        double k = density / law.particleDensity();
        return mooney(massShare * k, kelvin) - mooney(defaultShare * k, kelvin);
    }

    /** Whether {@code massShare} is the default {@code defaultShare} to the law's band. */
    public boolean inBand(double massShare, double defaultShare) {
        return Math.abs(massShare - defaultShare) <= law.defaultBand() * defaultShare;
    }
}
