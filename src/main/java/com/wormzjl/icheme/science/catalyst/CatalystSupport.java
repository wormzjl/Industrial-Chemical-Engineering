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
    /**
     * The kernel's rate parameter {@code a} (0 to 1), shape {@code b} (-2 to 1, where it is a distribution) and butane parameter
     * {@code c}; and the acid function's activity relative to Mohanty's amorphous silica-alumina (1): {@code activity} at the
     * zeolite share {@code referenceShare}, times {@code (share / referenceShare)^sharePower} (CATALYST_COMPOSITION_PLAN.md 3.8).
     * Absent in a record: activity 1, reference share 0.2, power 0.
     */
    public record Kernel(double a, double b, double c, double activity, double referenceShare, double sharePower) {
        /** The record's defaults for the three activity fields. */
        public static final double ACTIVITY = 1, REFERENCE_SHARE = .2, SHARE_POWER = 0;

        public Kernel {
            if (!(a >= 0 && a <= 1)) throw new IllegalArgumentException("kernel.a: in 0 to 1, got " + a);
            if (!(b >= -2 && b <= 1)) throw new IllegalArgumentException("kernel.b: in -2 to 1, got " + b);
            if (!(c > 0) || Double.isInfinite(c)) throw new IllegalArgumentException("kernel.c: above 0 and finite, got " + c);
            if (!(activity > 0) || Double.isInfinite(activity)) throw new IllegalArgumentException("kernel.activity: above 0 and finite, got " + activity);
            if (!(referenceShare > 0 && referenceShare <= 1)) throw new IllegalArgumentException("kernel.reference_share: above 0 and at most 1, got " + referenceShare);
            if (!Double.isFinite(sharePower)) throw new IllegalArgumentException("kernel.share_power: finite, got " + sharePower);
        }

        /** A kernel with the default activity. */
        public Kernel(double a, double b, double c) {
            this(a, b, c, ACTIVITY, REFERENCE_SHARE, SHARE_POWER);
        }
    }

    /**
     * The cracking activity of {@code design} on this support, relative to amorphous silica-alumina: 0 with no kernel (no
     * cracking); else the kernel's activity times {@code (zeolite share / reference share)^power}. A share power on a design
     * without its zeolite block is refused, naming {@code zeolite} ({@link CatalystCatalog#check} already refuses that design).
     */
    public double crackingActivity(CatalystDesign design) {
        if (kernel.isEmpty()) return 0;
        var k = kernel.get();
        if (k.sharePower() == 0) return k.activity();
        double share = design.zeolite().orElseThrow(() -> new IllegalArgumentException("zeolite: the support " + id + " needs its zeolite block")).share();
        return k.activity() * com.wormzjl.icheme.science.math.DeterministicMath.pow(share / k.referenceShare(), k.sharePower());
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
