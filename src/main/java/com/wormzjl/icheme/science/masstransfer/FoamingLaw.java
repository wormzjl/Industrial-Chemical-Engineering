package com.wormzjl.icheme.science.masstransfer;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The foaming of an amine solvent on a column's trays (batch 2026-12-25-amine-absorption, plan D10; the sources as read are the
 * batch's {@code FOAMING_SOURCES.md}). A clean solvent does not foam. Liquid oil, salts and degraded amine do, and solids hold
 * the foam; the froth stands higher, the trays flood at a lower gas load, and near flood the gas carries solvent out. Pure and
 * without state: every number follows from the amounts of one moment.
 */
public final class FoamingLaw {
    /** Declared: a change of any number here bumps it. The digest of a column with foaming holds it. */
    public static final String REVISION = "foaming-r1";
    /** The system factor of a clean solvent's trays. A sour water stripper's is its table value, which holds its dirt already. */
    public static final double ABSORBER = 0.90, REGENERATOR = 0.95, SOUR_WATER_STRIPPER = 0.60;
    /** The factors a column is sized on. */
    public static final double ABSORBER_DESIGN = 0.80, REGENERATOR_DESIGN = 0.85, SOUR_WATER_STRIPPER_DESIGN = 0.60;
    /** Foam takes at most half of a column's capacity. */
    public static final double LEAST = 0.50;
    private static final double FOAM_SPAN = 0.40;
    /** The oil that doubles a clean solvent's foam height, and the oil above which more adds none, mg per kg of solvent. */
    private static final double OIL_SCALE = 850.0, MOST_OIL = 3000.0;
    private static final double BY_SALTS = 0.375, BY_DEGRADED = 0.3, MOST_SOLIDS = 200.0;
    /** Normal boiling points, K, at which an oil begins to foam a solvent and from which it foams it whole (C5 and C10). */
    private static final double LIGHT_OIL = 300.0, HEAVY_OIL = 445.0, LIGHT_OIL_WEIGHT = 0.2;
    /** The fraction of flood up to which a mist pad holds and a tray's liquid stands as in clean service. */
    public static final double ONSET = 0.85;
    private static final double PAD_HOLDS = 0.98, MOST_HEAD = 3.0;
    /** The span of the entrainment chart's flow parameter. */
    private static final double LEAST_FLOW_PARAMETER = 0.01, MOST_FLOW_PARAMETER = 1.0;
    /** The two halves of the entrainment fit meet here. */
    private static final double FIT_CHANGE = 0.6;

    private FoamingLaw() {}

    /** How much a hydrocarbon's liquid foams a solvent, per kg, against heavy oil: by its normal boiling point in K, and all of it for an aromatic. */
    public static double oilWeight(double normalBoilingPoint, boolean aromatic) {
        if (aromatic || normalBoilingPoint >= HEAVY_OIL) return 1.0;
        return normalBoilingPoint >= LIGHT_OIL ? LIGHT_OIL_WEIGHT : 0.0;
    }

    /**
     * The foam F, 0 for none to 1: weighted liquid oil and solids in mg per kg of solvent, the anions of heat stable salts and
     * degraded amine in percent of its mass.
     */
    public static double foam(double oil, double salts, double degraded, double solids) {
        double tendency = (Math.min(oil, MOST_OIL) / OIL_SCALE + BY_SALTS * salts + BY_DEGRADED * degraded)
                * (1.0 + Math.min(solids, MOST_SOLIDS) / MOST_SOLIDS);
        return tendency / (1.0 + tendency);
    }

    /** What foams a solvent, with the words a player reads. */
    public enum Cause {
        OIL("oil"), SALTS("heat stable salts"), DEGRADED("degraded amine"), SOLIDS("particles");

        public final String words;

        Cause(String words) {
            this.words = words;
        }
    }

    /** The largest of {@link #foam}'s four terms: solids count by what they add to the foam of the other three. */
    public static Cause cause(double oil, double salts, double degraded, double solids) {
        double[] terms = {Math.min(oil, MOST_OIL) / OIL_SCALE, BY_SALTS * salts, BY_DEGRADED * degraded, 0};
        terms[3] = (terms[0] + terms[1] + terms[2]) * Math.min(solids, MOST_SOLIDS) / MOST_SOLIDS;
        int most = 0;
        for (int i = 1; i < terms.length; i++) if (terms[i] > terms[most]) most = i;
        return Cause.values()[most];
    }

    /**
     * The system factor of an amine column's trays whose clean solvent has {@code clean}: percent of flood is the clean column's
     * over it. Not for a sour water stripper, whose factor is {@link #SOUR_WATER_STRIPPER} whatever its water holds.
     */
    public static double systemFactor(double clean, double foam) {
        // Foam that is the water's own is not foamed twice: the least factor goes from an amine's to a sour water's own.
        double own = Math.clamp((ABSORBER_DESIGN - clean) / (ABSORBER_DESIGN - SOUR_WATER_STRIPPER), 0, 1);
        return Math.max(LEAST * (1 - own) + SOUR_WATER_STRIPPER * own, clean - FOAM_SPAN * foam);
    }

    /** The amines' share of a liquid's moles from which it is an amine solvent (S50): the one floor of the columns, half of which is a water's. */
    public static final double SOLVENT = 1e-3;

    /**
     * The clean system factor of a column that strips a water of which {@code amines}, by moles, is amine: from a sour water stripper's
     * without any to a regenerator's at a thousandth, so that a trace changes nothing by a jump (S50).
     */
    public static double stripper(double amines) {
        double share = Math.clamp(amines / SOLVENT, 0, 1);
        return SOUR_WATER_STRIPPER * (1 - share) + REGENERATOR * share;
    }

    /** The factor a stripper of the clean factor {@code clean} is sized on. */
    public static double stripperDesign(double clean) {
        double share = Math.clamp((clean - SOUR_WATER_STRIPPER) / (REGENERATOR - SOUR_WATER_STRIPPER), 0, 1);
        return SOUR_WATER_STRIPPER_DESIGN * (1 - share) + REGENERATOR_DESIGN * share;
    }

    /**
     * The share of a tray's whole liquid that its gas throws up, by the fraction of flood and the flow parameter
     * {@code (L/G) sqrt(rho_G/rho_L)}: Fair's chart (1961) in the fit of Souza et al. (2025, equation 12). The chart ends at 0.9
     * of flood; above flood its value there is held. The fit's two halves do not meet at 0.6 of flood, and the lower one is held
     * under the upper one's start, so that more gas never throws up less.
     */
    public static double entrainedShare(double flood, double flowParameter) {
        double f = Math.clamp(flood, 0.0, 1.0), flow = Math.clamp(flowParameter, LEAST_FLOW_PARAMETER, MOST_FLOW_PARAMETER);
        double upper = flow <= 0.05 ? fit(Math.max(f, FIT_CHANGE), flow, 3.377, 8.327, -0.211, 0.773)
                : flow <= 0.1 ? fit(Math.max(f, FIT_CHANGE), flow, 3.896, 4.551, -0.273, 0.734)
                : fit(Math.max(f, FIT_CHANGE), flow, 7.758, -0.175, -0.062, 0.478);
        if (f >= FIT_CHANGE) return upper;
        double lower = flow <= 0.05 ? fit(f, flow, 3.862, 9.567, -0.233, 0.916)
                : flow <= 0.1 ? fit(f, flow, 7.028, 1.145, -0.098, 0.563)
                : fit(f, flow, 7.434, 0.267, -0.071, 0.503);
        return Math.min(lower, upper);
    }

    private static double fit(double f, double flow, double a1, double a2, double a3, double a4) {
        return DeterministicMath.exp(-(a1 + a2 * f) * DeterministicMath.pow(flow, a3 + a4 * f));
    }

    /** The share of the thrown-up liquid a mist pad returns to the tray: all but 2 % up to {@link #ONSET}, none from flood on. */
    public static double padHolds(double flood) {
        return PAD_HOLDS * Math.clamp((1.0 - flood) / (1.0 - ONSET), 0.0, 1.0);
    }

    /**
     * The share of the top tray's net liquid (what runs down from it and what leaves with the gas) that leaves with the gas. The
     * gas throws up {@code e = L psi/(1 - psi)}, L what runs down, which holds what the pad returns; the rest of e leaves.
     */
    public static double carriedShare(double flood, double flowParameter, boolean mistPad) {
        double share = entrainedShare(flood, flowParameter);
        double leaving = (mistPad ? 1.0 - padHolds(flood) : 1.0) * share / (1.0 - share);
        return leaving / (1.0 + leaving);
    }

    /** The liquid head of a foaming tray over the clean one's: 1 up to {@link #ONSET}, 2 at flood and at most 3 beyond. */
    public static double liquidHead(double flood) {
        return Math.clamp(1.0 + (flood - ONSET) / (1.0 - ONSET), 1.0, MOST_HEAD);
    }
}
