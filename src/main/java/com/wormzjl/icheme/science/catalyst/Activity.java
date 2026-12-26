package com.wormzjl.icheme.science.catalyst;

import java.util.function.DoubleUnaryOperator;

/**
 * What a bed section's wear leaves of its pellet (batch 2026-12-12-catalyst-records, K2.5; CATALYST_REACTOR_PLAN.md 3.3): the law
 * check's bed state in {@code life} ({@code tools/catalyst-law/law.mjs}). SI.
 *
 * <ul>
 * <li>{@code cokeActivity}: what the coke leaves, {@code (1 − 0.4 min(1.5, coke / covering coke)) (1 − hardened)}: the held coke's
 * cover by its amount on the pellet's surface ({@link CokeLaw#covered}) and the share it has hardened on; one for every function (K0.4).</li>
 * <li>{@code mouthFill}: the share of the mouth layer's mesopores (after coke) the metals' deposit fills, at most 1.</li>
 * <li>{@code corePore}, {@code mouthPore}: the mesopores' diameter (m) narrowed by the coke, and in the mouth layer by the deposit too.</li>
 * <li>{@code mouthShare}: the mouth layer's share of the pellet (1 before the first step).</li>
 * <li>{@code covered}: the share of the open pore volume the metals fill, in the whole pellet and at least the mouth layer's.</li>
 * <li>{@code sites}: the share of the fresh sites that work for sulfur, nitrogen, saturation and cracking: coke activity × (1 −
 * covered) × sulfided × (1 − sintered).</li>
 * <li>{@code metalSites}: the sites the metals' and the asphaltenes' laws read, as the pellet's {@code demetallation}: its
 * sites × coke activity × (1 − 0.7 mouth fill) × sulfided × (1 − sintered) (the deposit keeps 30 % of a site, FIT).</li>
 * </ul>
 */
public record Activity(double cokeActivity, double mouthFill, double corePore, double mouthPore, double mouthShare, double covered, double sites,
                       double metalSites) {
    /** The held coke's cover at {@link CokeLaw#covered}, and the ratio's cap (FIT on READ: a residue's activity to 60 to 80 % in 100 h). */
    public static final double COVER = .4, COVER_CAP = 1.5;
    /** The share of a site's activity the metals' deposit takes in the mouth layer (FIT). */
    public static final double DEPOSIT_LOSS = .7;
    /** The least open volume a share is taken against, m³/kg (the law check's 1e-6 cm³/g). */
    public static final double LEAST_VOLUME = 1e-9;

    /** The activity of {@code pellet} worn to {@code state}. */
    public static Activity of(Pellet pellet, CatalystState state) {
        double meso = pellet.poreVolume() * (1 - pellet.macroporeShare());
        double mesoLeft = Math.max(LEAST_VOLUME, meso - state.coke() / Wear.COKE_DENSITY);
        double core = pellet.poreDiameter() * Math.sqrt(mesoLeft / meso);
        double mouth = state.mouthShare() > 0 ? state.mouthShare() : 1;
        double fill = Math.min(1, state.mouthMetal() * Wear.SULFIDE_VOLUME / (mouth * mesoLeft));
        double mouthPore = core * Math.sqrt(1 - fill);
        double coke = (1 - COVER * Math.min(COVER_CAP, state.coke() / CokeLaw.covered(pellet.surface()))) * (1 - state.hardened());
        double covered = Math.min(1, Math.max(mouth * fill, state.metal() * Wear.SULFIDE_VOLUME / Math.max(LEAST_VOLUME, pellet.poreVolume() - state.coke() / Wear.COKE_DENSITY)));
        double kept = state.sulfided() * (1 - state.sintered());
        return new Activity(coke, fill, core, mouthPore, mouth, covered, coke * (1 - covered) * kept, pellet.demetallation() * coke * (1 - DEPOSIT_LOSS * fill) * kept);
    }

    /**
     * The effective diffusivity (m²/s) of a molecule of {@code diameter} with bulk diffusivity {@code bulk} through this bed section:
     * the mouth layer's and the core's in series, each by its share of the pellet.
     */
    public double effective(double bulk, Pellet pellet, double diameter) {
        return effective(pellet, diameter).applyAsDouble(bulk);
    }

    /** {@link #effective(double, Pellet, double)} as a function of the bulk diffusivity, the pores' hindrance taken once. */
    public DoubleUnaryOperator effective(Pellet pellet, double diameter) {
        double mouth = PoreDiffusion.open(pellet, diameter, mouthPore), core = PoreDiffusion.open(pellet, diameter, corePore);
        return bulk -> {
            double a = PoreDiffusion.effective(bulk, mouth), b = PoreDiffusion.effective(bulk, core);
            return a <= 0 ? 1e-30 : 1 / (mouthShare / a + (1 - mouthShare) / b);
        };
    }
}
