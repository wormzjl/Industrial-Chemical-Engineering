package com.wormzjl.icheme.science.integrity;

import org.jetbrains.annotations.Nullable;

/**
 * The digest of a device's fluid that the corrosion and fouling laws read (batch 2026-11-16-fouling-corrosion, plan
 * section 6.1), from its node's last committed state ({@link CorrosionStandard#digest}).
 *
 * @param temperature the state's temperature, K
 * @param wet         a free aqueous liquid is present (its moles above a trace)
 * @param oil         a hydrocarbon liquid is present (its moles above a trace)
 * @param sulfur      the oil liquid's sulfur, wt%, mass-weighted over its compounds
 * @param acid        the oil liquid's acid number, mg KOH/g, mass-weighted
 * @param h2s         partial pressures {@code y_i P} on the overall moles, bar: hydrogen sulfide,
 * @param co2         carbon dioxide,
 * @param so2         sulfur dioxide,
 * @param nh3         ammonia,
 * @param o2          oxygen,
 * @param h2          hydrogen
 * @param ph          the aqueous liquid's pH on the law's acid side ({@code Speciation.acidSidePh}, batch
 *                    2026-11-16-solute-reaction-system, WP5); NaN for none (no aqueous liquid, or no amounts given)
 * @param steam       the vapour holds water (its moles above a trace of the total, WP5)
 * @param strongAcid  the aqueous liquid holds strong acid after its caustic and base ({@code Speciation.netStrongAcid}
 *                    above 0; batch 2026-12-04-steam-generation, Q7 B): the acid chloride attack needs it, so hot neutral
 *                    water, whose pH reads under the onset above 157 °C with the mod's Kw, draws none
 * @param solvent     the aqueous liquid's amine solvent, null where it holds none (batch 2026-12-25-amine-absorption, L1). Where
 *                    its amine holds all the acid ({@link Solvent#unheld} 0) {@code ph} is NaN: the pH laws read a water
 *                    without the amine
 * (The oil liquid's fouling number left with FoulingLaw's oil rows, batch 2026-11-16-solute-reaction-system, WP4s.)
 */
public record CorrosionDigest(double temperature, boolean wet, boolean oil, double sulfur, double acid, double h2s,
                              double co2, double so2, double nh3, double o2, double h2, double ph, boolean steam,
                              boolean strongAcid, @Nullable Solvent solvent) {
    /** The amines the law knows. */
    public enum Amine { MONOETHANOLAMINE, DIETHANOLAMINE, METHYLDIETHANOLAMINE }

    /**
     * An amine solvent as a wall meets it: {@code strength} wt% of amine, free and bound, in the amine and water alone;
     * {@code carbon} and {@code sulfur} mol of carbon dioxide and of hydrogen sulfide, bound and molecular, per mol of amine;
     * {@code salts} wt% of a strong acid's anion in the liquid; {@code unheld} the share of the liquid's acid, 0 to 1, that its amine
     * is too little to hold: 0 where the amine is as many moles as the strong acid and the two gases together, or there is no
     * acid, towards 1 where the amine is a trace. By that share the water's own mechanisms act, the amine's by the rest.
     */
    public record Solvent(Amine amine, double strength, double carbon, double sulfur, double salts, double unheld) {}

    /** The digest of nothing: every rate 0. */
    public static final CorrosionDigest EMPTY = new CorrosionDigest(0, false, false, 0, 0, 0, 0, 0, 0, 0, 0);

    /** A digest without an amine solvent. */
    public CorrosionDigest(double temperature, boolean wet, boolean oil, double sulfur, double acid, double h2s,
                           double co2, double so2, double nh3, double o2, double h2, double ph, boolean steam, boolean strongAcid) {
        this(temperature, wet, oil, sulfur, acid, h2s, co2, so2, nh3, o2, h2, ph, steam, strongAcid, null);
    }

    /** A digest with a pH given by hand and no amounts behind it: the acid chloride law reads the pH alone, as before Q7 B. */
    public CorrosionDigest(double temperature, boolean wet, boolean oil, double sulfur, double acid, double h2s,
                           double co2, double so2, double nh3, double o2, double h2, double ph, boolean steam) {
        this(temperature, wet, oil, sulfur, acid, h2s, co2, so2, nh3, o2, h2, ph, steam, true);
    }

    /** The digest before WP5: no pH (NaN) and no steam. */
    public CorrosionDigest(double temperature, boolean wet, boolean oil, double sulfur, double acid, double h2s,
                           double co2, double so2, double nh3, double o2, double h2) {
        this(temperature, wet, oil, sulfur, acid, h2s, co2, so2, nh3, o2, h2, Double.NaN, false);
    }
}
