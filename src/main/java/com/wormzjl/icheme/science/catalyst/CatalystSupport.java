package com.wormzjl.icheme.science.catalyst;

import java.util.Objects;
import java.util.Optional;

/**
 * A catalyst support record (kind {@code catalyst_supports}, batch 2026-12-12-catalyst-records, K1; CATALYST_REACTOR_PLAN.md
 * 3.1, CATALYST_COMPOSITION_PLAN.md 3.1 and 3.8). Pure data, SI: the skeleton density (kg/m³), the acid sites of the support
 * itself (mol/kg; a zeolite's own sites follow its unit cell in K2), the largest surface it is made with (m²/kg), the largest
 * temperature it stands (K), the base metal atoms one layer holds (per m²), whether it carries a zeolite, and for an acid
 * support the hydrocracking kernel's {@code A}, {@code B}, {@code C} (Stangeland 1974). Its {@code revision} names its values.
 */
public record CatalystSupport(String id, String revision, String source, double skeletonDensity, double acidSites, double largestSurface,
                              double largestKelvin, double monolayerAtomsPerSquareMetre, boolean zeolite, Optional<Kernel> kernel) {
    /** The kernel's rate parameter {@code a} (0 to 1), shape {@code b} (-2 to 1, where it is a distribution) and butane parameter {@code c}. */
    public record Kernel(double a, double b, double c) {
        public Kernel {
            if (!(a >= 0 && a <= 1)) throw new IllegalArgumentException("kernel.a: in 0 to 1, got " + a);
            if (!(b >= -2 && b <= 1)) throw new IllegalArgumentException("kernel.b: in -2 to 1, got " + b);
            if (!(c > 0) || Double.isInfinite(c)) throw new IllegalArgumentException("kernel.c: above 0 and finite, got " + c);
        }
    }

    public CatalystSupport {
        CatalystJson.record(id, revision, source);
        Objects.requireNonNull(kernel);
        CatalystJson.positive("skeleton_density_kg_per_m3", skeletonDensity);
        if (!(acidSites >= 0) || Double.isInfinite(acidSites)) throw new IllegalArgumentException("acid_sites_mol_per_kg: not negative and finite, got " + acidSites);
        CatalystJson.positive("largest_surface_m2_per_kg", largestSurface);
        CatalystJson.positive("largest_kelvin", largestKelvin);
        CatalystJson.positive("monolayer_atoms_per_m2", monolayerAtomsPerSquareMetre);
    }
}
