package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The fouling deposit of a heat side (batch 2026-11-16-fouling-corrosion, plan section 12). An oil's deposit is the
 * reaction module's since batch 2026-11-16-solute-reaction-system, WP4s: the threshold law of the record
 * {@code surface_coking} ({@code Reaction.ThresholdDeposit}), which {@code runtime.fluid.Reactions} evaluates at each heat side
 * and the walls add to the deposit; the oil rows of owner O1's placeholder left this class. A deposit of resistance
 * {@code Rf}, m²K/W, grows by Kern–Seaton while the side flows:
 * {@code dRf/dt = (Rf∞ − Rf)/τ}, {@code τ} {@link #DEFAULT_TIME_PROCESS_HOURS} process hours by default, so {@link #step} is the exact exponential
 * approach. {@code Rf∞} from the digest ({@link #asymptote}) is {@link #PLACEHOLDER_SHARE}, a half, of the TEMA anchor
 * (anchor, then the end value):
 * <ul>
 * <li>gas, steam, a light clean liquid: 0;</li>
 * <li>water (a wet side without oil) of the intake's hardness: anchor 0.00035, end 0.000175; above 50 °C anchor 0.0007, end 0.00035;
 * in proportion to the hardness (batch 2026-12-04-steam-generation);</li>
 * <li>oil: 0 (its coke is the threshold law's, above);</li>
 * <li>plus the anchor {@code min(0.0005, 0.02 φ)} for a liquid carrying solids (1 wt% adds anchor 0.0002, end 0.0001).</li>
 * </ul>
 * Never above {@link #CAP}. The graph sees {@code Rf} only in whole steps of {@link #STEP} ({@link #level}); the deposit's
 * thickness {@code δ = Rf k_d} narrows the passage ({@link #thickness}). The film law {@code h' = h/(1 + h Rf)} is
 * {@code HeatCurve}'s (WP5). Pure; no state.
 */
public final class FoulingLaw {
    private FoulingLaw() {}

    /**
     * The default time constant {@code τ}, process hours ({@code fouling.asymptoteProcessHours}): the owner's decision of
     * 2026-11-17 (batch 2026-11-16-solute-reaction-system, WP-TIME: "default 500h for fouling & corrosion"; D12 of 2026-11-16
     * had 100 h). 125 hours of play at the default time factor 4; a column's trays foul with it too.
     */
    public static final double DEFAULT_TIME_PROCESS_HOURS = 500;

    /**
     * The game's end deposit as a share of the TEMA anchor: the owner's decision of 2026-11-16 (D14, "Yes, halve them").
     * It was set against the game's fixed liquid film of 2000 W/m²K, about twice a real thin hydrocarbon's, against which a
     * TEMA deposit weighed about twice as heavy as in a real plant. Since the liquid film follows the liquid's viscosity,
     * conductivity and heat capacity (D13, D15: a 1 mPa·s light oil about 1460 W/m²K, warm water 5000) the owner weighed it
     * again and kept the share on 2026-11-16 (D16), with the crude sample's E-101 then needing 1.46 times its clean surface
     * on the design deposit. The anchors ({@link #WATER}, {@link #SOLIDS_CAP}) stay at their TEMA values.
     */
    public static final double PLACEHOLDER_SHARE = .5;
    /** The largest deposit, m²K/W. */
    public static final double CAP = .002;
    /**
     * The deposit step the graph sees, m²K/W: 0 to 40 steps up to {@link #CAP}; a side reaches its end value in at most
     * 23 (water 0.000175 in 3, crude 0.00025 in 5). 1e-4 before the halved end deposits (D14).
     */
    public static final double STEP = 5e-5;
    /**
     * The deposit from which a side's status line says {@code FOULED}, m²K/W (plan section 12): a 2000 W/m²K liquid
     * film down to a half. On the films of D15 a 1 mPa·s light oil's (about 1460 W/m²K) is then down to 58 %, warm
     * water's (5000) to 29 %; the heat page shows what the deposits leave of the unit's UA (D16). 0.001 (a third) before
     * the halved end deposits (D14).
     */
    public static final double FOULED = 5e-4;
    /** The deposit's thermal conductivity, W/mK: its thickness is {@code Rf k_d}. */
    public static final double DEPOSIT_CONDUCTIVITY = 1;
    /** The deposit's density, kg/m³ (batch 2026-11-16-solute-reaction-system, WP4s): a coke deposit's mass is {@code Rf k_d ρ_d} per m² of wall. */
    public static final double DEPOSIT_DENSITY = 1200;
    /** The water rows, m²K/W, and the temperature, K, above which the warm one holds. */
    public static final double WATER = .00035, WARM_WATER = .0007, WARM_WATER_FROM = 50 + Metallurgy.ZERO_CELSIUS;
    /** Particulate fouling: m²K/W per unit solid share, and its cap. */
    public static final double SOLIDS_PER_SHARE = .02, SOLIDS_CAP = .0005;

    /**
     * The intake water's hardness, kg of calcium carbonate per kg of water (batch 2026-12-04-steam-generation, plan 3.7): 110 mg/kg,
     * the hardness on which the water rows' TEMA anchors are read. A sheet's water stream with no hardness stated takes it.
     */
    public static final double INTAKE_HARDNESS = 1.1e-4;

    /**
     * The asymptotic deposit {@code Rf∞}, m²K/W, of a side carrying {@code d} with solid mass share {@code solidShare}:
     * {@link #PLACEHOLDER_SHARE} times the anchor (D14). An oil's base is 0 (WP4s): its particulate part stays.
     * <p>Batch 2026-12-04-steam-generation, plan 3.7: the water row is scaled by {@code hardness} (kg per kg of the free water
     * arriving) over {@link #INTAKE_HARDNESS}, so pure water lays no scale and intake water the row as before. The cool or the
     * warm row is picked by {@code keyTemperature}, K (S5: the side's hottest solved wall cell, else the stream's temperature).
     * A side that boils dry ({@code boilsDry}, S3: its water arrives liquid and leaves as vapour) ends at
     * {@code CAP min(1, hardness / INTAKE_HARDNESS)}; an oil side keeps the oil's rule.</p>
     */
    public static double asymptote(CorrosionDigest d, double solidShare, double hardness, boolean boilsDry, double keyTemperature) {
        double share = hardness > 0 && Double.isFinite(hardness) ? hardness / INTAKE_HARDNESS : 0;
        if (boilsDry && !d.oil()) return CAP * Math.min(1, share);
        if (!d.oil() && !d.wet()) return 0;
        double base = d.oil() ? 0 : (keyTemperature > WARM_WATER_FROM ? WARM_WATER : WATER) * share;
        double solids = solidShare > 0 ? Math.min(SOLIDS_CAP, SOLIDS_PER_SHARE * solidShare) : 0;
        return Math.min(CAP, PLACEHOLDER_SHARE * (base + solids));
    }

    /**
     * The deposit after {@code dtProcessSeconds} of flow from {@code rf} towards {@code asymptote} at time constant
     * {@code tauProcessHours}: {@code Rf∞ + (Rf − Rf∞) exp(−Δt/τ)}, between 0 and {@link #CAP}. No time, NaN or a NaN
     * time constant keeps {@code rf}; a time constant of 0 or less reaches the asymptote at once.
     */
    public static double step(double rf, double asymptote, double dtProcessSeconds, double tauProcessHours) {
        double from = clamp(rf), to = clamp(asymptote);
        if (!(dtProcessSeconds > 0) || Double.isNaN(tauProcessHours)) return from;
        if (!(tauProcessHours > 0)) return to;
        return clamp(to + (from - to) * DeterministicMath.exp(-dtProcessSeconds / (tauProcessHours * 3600)));
    }

    /** The whole steps of {@link #STEP} in {@code rf}, 0 to 40. */
    /** The salt's weight on a wall's resistance (WP4d-3, plan 7.5): a salt layer is a poor conductor laid unevenly. */
    public static final double SALT_FACTOR = 10;

    /**
     * The resistance of {@code loadKgPerM2} kg of salt per m² of wall, m²K/W: {@code SALT_FACTOR load / (density k_d)}, with
     * {@link #DEPOSIT_CONDUCTIVITY}; 0 for no load or no density.
     */
    public static double saltResistance(double loadKgPerM2, double saltDensity) {
        if (!(loadKgPerM2 > 0) || !(saltDensity > 0)) return 0;
        return SALT_FACTOR * loadKgPerM2 / (saltDensity * DEPOSIT_CONDUCTIVITY);
    }

    /**
     * The resistance of {@code loadKgPerM2} kg of coke per m² of the clean wall, m²K/W (WPK-1 of batch
     * 2026-11-16-solute-reaction-system): {@code load / (k_d rho_d)}, with {@link #DEPOSIT_CONDUCTIVITY} and
     * {@link #DEPOSIT_DENSITY}; 0 for no load. 0.06 kg/m² per {@link #STEP}, 2.4 kg/m² at {@link #CAP}.
     */
    public static double cokeResistance(double loadKgPerM2) {
        return loadKgPerM2 > 0 ? loadKgPerM2 / (DEPOSIT_CONDUCTIVITY * DEPOSIT_DENSITY) : 0;
    }

    /** The coke load of resistance {@code rf}, kg per m² of the clean wall: {@link #cokeResistance}'s inverse; 0 for none. */
    public static double cokeLoad(double rf) {
        return rf > 0 ? rf * DEPOSIT_CONDUCTIVITY * DEPOSIT_DENSITY : 0;
    }

    public static int level(double rf) {
        return (int) Math.floor(clamp(rf) / STEP + 1e-9);
    }

    /** The deposit's thickness, m: {@code Rf k_d}. */
    public static double thickness(double rf) {
        return clamp(rf) * DEPOSIT_CONDUCTIVITY;
    }

    private static double clamp(double rf) {
        return rf > 0 ? Math.min(rf, CAP) : 0;
    }
}
