package com.wormzjl.icheme.science.fluid.transport;

import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * SI transport correlations for inert particles in a liquid carrier.
 * These functions do not own material or decide which conserved populations are traces.
 */
public final class SlurryTransport {
    public static final double MAXIMUM_PACKING_FRACTION = 0.62;
    /**
     * The solid share of a slurry's condensed volume at which an outlet stops carrying it: a slush (owner decision D23,
     * PRECIPITATED_SOLIDS_PLAN section 5 item 3). One rule for every solid. It keeps the steep end of
     * {@link #effectiveViscosity} (13 times the carrier's at 0.5, 200 times at 0.6) out of every open line; the
     * viscosity law itself keeps its packing limit {@link #MAXIMUM_PACKING_FRACTION}.
     */
    public static final double SLUSH_FRACTION = 0.5;
    public static final double DEFAULT_TRACE_VOLUME_FRACTION = 1e-8;
    /**
     * The least solids flux, m/s, at which a solid lays a bed in a line (owner 2026-11-28): its share of the line's carried
     * volume (liquid and solids) times its {@link #depositionVelocity}. Below that velocity a line lays every particle it
     * receives, so a bed packed at 0.6 fills a line of length L fastest at the deposition velocity, in 0.6 L / (share V_D):
     * a 10 m line in 17 process hours at this flux. Derived from that bound, not a published figure. A solid that settles
     * slower, being small or light or in a viscous liquid, rides at a higher share: sand in water lays a bed from 0.7 % at
     * 40 µm and 11 % at 10 µm, 50 µm coke in a 5 mPa.s crude from 10 %, 0.25 mm CO2 crystals in LNG from 1e-4.
     */
    public static final double BED_FLUX = 1e-4;

    /** Captured solid transport settings; changing them never changes a material or energy basis. {@link #defaults} is the one
     * statement of their defaults: the server config and an unconfigured filter ({@code InlineFilter.empty}) read it. */
    public record Settings(double immobileViscosity,double traceVolumeFraction,double suspensionMultiplier,
                           double filterCapacity,double filterResistance) {
        private static final Settings DEFAULTS=new Settings(100,DEFAULT_TRACE_VOLUME_FRACTION,10,.01,1e6);
        public Settings {
            if(!Double.isFinite(immobileViscosity)||immobileViscosity<=0||!Double.isFinite(traceVolumeFraction)||traceVolumeFraction<0||traceVolumeFraction>=1
                    ||!Double.isFinite(suspensionMultiplier)||suspensionMultiplier<=0||!Double.isFinite(filterCapacity)||filterCapacity<=0
                    ||!Double.isFinite(filterResistance)||filterResistance<=0)throw new IllegalArgumentException("Invalid solid transport settings");
        }
        public static Settings defaults(){return DEFAULTS;}
    }
    private SlurryTransport() {}

    /**
     * Krieger-Dougherty viscosity for spherical particles. The input fraction excludes vapor.
     * Packed states are not flowing states; the caller must close transport before evaluating them.
     */
    public static double effectiveViscosity(double carrierViscosity, double solidVolumeFraction) {
        positive(carrierViscosity, "carrier viscosity");
        if (!Double.isFinite(solidVolumeFraction) || solidVolumeFraction < 0
                || solidVolumeFraction >= MAXIMUM_PACKING_FRACTION) {
            throw new IllegalArgumentException("Slurry volume fraction outside the flowing domain");
        }
        if (solidVolumeFraction == 0) return carrierViscosity;
        return positive(carrierViscosity * DeterministicMath.pow(1 - solidVolumeFraction / MAXIMUM_PACKING_FRACTION,
                -2.5 * MAXIMUM_PACKING_FRACTION), "slurry viscosity");
    }

    /**
     * Ferguson-Church terminal speed, C1=18 and C2=0.4 (smooth spheres).
     * The absolute density contrast also models rising particles; that extension is a gameplay rule.
     * Diameter zero denotes an immobile bulk phase elsewhere and is deliberately rejected here.
     */
    public static double settlingSpeed(double diameter, double particleDensity,
                                       double carrierDensity, double carrierViscosity) {
        positive(diameter, "particle diameter");
        positive(particleDensity, "particle density");
        positive(carrierDensity, "carrier density");
        positive(carrierViscosity, "carrier viscosity");
        double contrast = Math.abs(particleDensity / carrierDensity - 1);
        if (contrast == 0) return 0;
        double kinematicViscosity = carrierViscosity / carrierDensity;
        double buoyancy = contrast * PassiveStepSolver.GRAVITY;
        double speed = buoyancy * diameter * diameter
                / (18 * kinematicViscosity + Math.sqrt(0.3 * buoyancy * diameter * diameter * diameter));
        return positive(speed, "settling speed");
    }

    /** A calibrated multiplier is not claimed: this is the chosen simplified suspension rule. */
    public static double depositionVelocity(double diameter, double particleDensity,
                                            double carrierDensity, double carrierViscosity,
                                            double suspensionMultiplier) {
        positive(suspensionMultiplier, "suspension multiplier");
        double result = suspensionMultiplier * settlingSpeed(diameter, particleDensity, carrierDensity, carrierViscosity);
        if (!Double.isFinite(result)) throw new IllegalArgumentException("Nonfinite deposition velocity");
        return result;
    }

    /**
     * The Newton limit of {@link #depositionVelocity}, its value at no viscosity: an upper bound on it for every carrier
     * viscosity, which a caller can read before it evaluates one. 0 where the densities are equal.
     */
    public static double depositionVelocityLimit(double diameter, double particleDensity,
                                                 double carrierDensity, double suspensionMultiplier) {
        positive(diameter, "particle diameter");
        positive(particleDensity, "particle density");
        positive(carrierDensity, "carrier density");
        positive(suspensionMultiplier, "suspension multiplier");
        return suspensionMultiplier * Math.sqrt(Math.abs(particleDensity / carrierDensity - 1) * PassiveStepSolver.GRAVITY * diameter / 0.3);
    }

    /**
     * Whether a solid filling {@code solidVolume} of a line's carried {@code carriedVolume} (its liquid and solids, m3
     * alike) lays a bed there below its deposition velocity {@code depositionVelocity}: its share times that velocity
     * reaches {@link #BED_FLUX}. The bound counts as depositing. A solid that settles at no speed lays none.
     */
    public static boolean deposits(double solidVolume, double carriedVolume, double depositionVelocity) {
        return carriedVolume > 0 && depositionVelocity > 0 && solidVolume * depositionVelocity >= BED_FLUX * carriedVolume;
    }

    /** The agreed cutoff is strict: a phase exactly at the threshold remains mobile. */
    public static boolean immobile(double phaseViscosity, double threshold) {
        positive(phaseViscosity, "phase viscosity");
        positive(threshold, "immobility threshold");
        return phaseViscosity > threshold;
    }

    /**
     * Whether a nonzero population affects blockage. Traces are still conserved and occupy slots.
     * The denominator is occupied mixture volume, including vapor. A zero cutoff disables masking.
     */
    public static boolean activeForBlockage(double populationVolume, double occupiedVolume, double cutoff) {
        positive(occupiedVolume, "occupied volume");
        if (!Double.isFinite(populationVolume) || populationVolume < 0 || populationVolume > occupiedVolume
                || !Double.isFinite(cutoff) || cutoff < 0 || cutoff >= 1) {
            throw new IllegalArgumentException("Invalid particle presence fraction");
        }
        return populationVolume > 0 && (cutoff == 0 || populationVolume / occupiedVolume >= cutoff);
    }

    private static double positive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Positive finite " + name + " required");
        return value;
    }
}