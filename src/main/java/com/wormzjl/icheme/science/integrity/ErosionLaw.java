package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * Erosion by particles (batch 2026-11-16-fouling-corrosion, plan section 8; DNV RP O501 for steel): metal loss in
 * proportion to the solid mass share {@code φ} of the stream and to its speed to the power 2.6. Every inert solid alike;
 * crystals do not count (they melt).
 * <ul>
 * <li><b>Wall</b> (a heat side, by its passage speed): {@code (φ/0.01) (v/10 m/s)^2.6} mm/y on carbon steel, times the
 * material's erosion factor (1, 0.8, 0.5, 0.4). At 1 wt%: 0.015 mm/y at 2 m/s, 0.16 at 5 m/s.</li>
 * <li><b>Control valve trim</b>: speed {@code sqrt(2 Δp/ρ)} from its own drop (16 m/s at 1 bar, 800 kg/m³); health lost
 * per process second {@code (φ/0.01) (v/30 m/s)^2.6 / (year)}, the year {@code corrosion.yearProcessHours} (500 h by default): at 1
 * wt% 21500 process hours at 0.2 bar, 2650 at 1 bar, 325 at 5 bar, 55 at 20 bar.</li>
 * <li><b>Pump</b> ({@code Wear.Fault.SOLIDS}, the erosion class): intensity {@code clamp((φ − 0.001)/0.05, 0, 1)}; 1 wt%
 * reads 0.18, 44 process hours at the default erosion life.</li>
 * <li><b>Control valve trim, cavitation</b> (batch 2026-11-28-engine-equipment-tweaks, CONTROL_VALVE_DAMAGE_PLAN.md law A;
 * Tullis, NUREG/CR-6031, 1993): at σ = (P1 − Pv)/(P1 − P2) the intensity {@code ((V − V_id)/V_c)^5} per corrosion year
 * from σ_ch = 1.3 to σ_id ({@link #cavitation}); V the water speed of the drop, V_id the same at incipient damage,
 * {@code σ_id = 1 + 0.8 (min(P1 − Pv, 20.7 bar)/5.97 bar)^0.11}; below σ_ch a linear fall to 0 at σ = 1.</li>
 * <li><b>Control valve trim, flashing</b> (law B): {@code α w_l (v_m/30 m/s)^2.6} per corrosion year ({@link #flashing}),
 * α the vapour volume share and w_l the liquid mass share of the stream at P2, v_m its speed in the valve's outlet bore.</li>
 * </ul>
 * A trim books the sum of its three intensities over the corrosion year ({@link #perYear}). 0 for a share, speed, drop or
 * density that is 0, negative or NaN; every result finite. Pure; no state.
 */
public final class ErosionLaw {
    private ErosionLaw() {}

    /** The speed exponent (DNV RP O501, steel). */
    public static final double EXPONENT = 2.6;
    /** The reference solid share, the wall's reference speed (m/s) and the trim's reference speed (m/s). */
    public static final double SHARE = .01, WALL_SPEED = 10, TRIM_SPEED = 30;
    /** A pump's solids fault: the share at and below which it does not erode, and the span above it to full intensity. */
    public static final double SOLIDS_ONSET = .001, SOLIDS_SPAN = .05;
    /** The largest speed read, m/s: keeps every result finite (far above the network's 100 m/s cap). */
    static final double MAX_SPEED = 1000;

    /** A {@code material} wall's erosion, mm/y, at solid mass share {@code solidShare} and speed {@code speed}, m/s. */
    public static double wall(Metallurgy material, double solidShare, double speed) {
        return Math.min(CorrosionLaw.MAX_RATE, intensity(solidShare, speed, WALL_SPEED) * material.factor(Mechanism.EROSION, false));
    }

    /** A valve trim's speed, m/s, at its pressure drop {@code dropPa} and density {@code density}, kg/m³: {@code sqrt(2 Δp/ρ)}. */
    public static double trimSpeed(double dropPa, double density) {
        if (!(dropPa > 0) || !(density > 0)) return 0;
        double v = Math.sqrt(2 * dropPa / density);
        return Double.isFinite(v) ? v : MAX_SPEED;
    }

    /** A valve trim's health lost per process second at {@code solidShare} and trim {@code speed}, the corrosion year {@code yearProcessHours} long. */
    public static double trim(double solidShare, double speed, double yearProcessHours) {
        return perYear(trimSolids(solidShare, speed), yearProcessHours);
    }

    /** A valve trim's particle erosion intensity, health per corrosion year: {@code (φ/0.01) (v/30 m/s)^2.6}. */
    public static double trimSolids(double solidShare, double speed) {
        return intensity(solidShare, speed, TRIM_SPEED);
    }

    /** Health lost per process second at {@code intensity} (health per corrosion year), the year {@code yearProcessHours} long; 0 for none. */
    public static double perYear(double intensity, double yearProcessHours) {
        if (!(yearProcessHours > 0) || !(intensity > 0)) return 0;
        return Math.min(intensity, 1e12) / (Math.min(yearProcessHours, 1e9) * 3600);
    }

    /** Law A's damage exponent n (Tullis eq. 4.1 measured 4 to 8; a candidate inside that range). */
    public static final double CAVITATION_EXPONENT = 5;
    /** σ_ch, a single-stage globe valve's choking (Tullis fig. 6.8: 1.0 to 1.5), with no scale effect. */
    public static final double CHOKING = 1.3;
    /** σ_id of a single-stage globe valve at mid opening, 1.8, at P1 − Pv = 5.97 bar (87 psia; Tullis figs. 6.7, 6.9). */
    static final double INCIPIENT = 1.8, INCIPIENT_HEAD = 5.97e5;
    /** The pressure scale effect's exponent X for a globe valve (Tullis table 5.3), and the largest P1 − Pv it is read at (300 psi, Pa). */
    static final double SCALE_EXPONENT = .11, SCALE_CAP = 20.7e5;
    /** The density the drop's speed is read at: water's (kg/m³), so the damage is a matter of pressures for every liquid. */
    static final double WATER = 1000;
    /** The largest drop read, Pa: keeps every result finite. */
    static final double MAX_DROP = 1e9;
    /** The anchor's P1 − Pv (Pa): water from 10 bar at about 3 kPa, at σ_ch, lasts one corrosion year. */
    static final double ANCHOR_HEAD = 9.97e5;
    /** V_c, m/s: the speed above incipient damage at which a standard trim loses its health in one corrosion year (6.30). */
    public static final double CAVITATION_SPEED = waterSpeed(ANCHOR_HEAD / CHOKING) - waterSpeed(ANCHOR_HEAD / incipient(ANCHOR_HEAD));
    /** The highest σ_id, from 300 psi up (1.917): a valve above it cavitates without damage at any pressure. */
    public static final double INCIPIENT_LIMIT = incipient(SCALE_CAP);

    /** σ_id, incipient cavitation damage, at {@code head} = P1 − Pv (Pa): {@code 1 + 0.8 (min(head, 20.7 bar)/5.97 bar)^0.11}; 1 for none. */
    public static double incipient(double head) {
        if (!(head > 0)) return 1;
        return 1 + (INCIPIENT - 1) * DeterministicMath.pow(Math.min(head, SCALE_CAP) / INCIPIENT_HEAD, SCALE_EXPONENT);
    }

    /**
     * Law A: a standard trim's cavitation intensity, health per corrosion year, at σ = (P1 − Pv)/(P1 − P2) and its own drop
     * {@code dropPa} = P1 − P2. {@code ((V − V_id)/V_c)^5} from σ_ch up to σ_id and 0 above; from σ = 1 to σ_ch the
     * intensity at σ_ch at the same P1 and Pv times {@code (σ − 1)/(σ_ch − 1)}: the cavities collapse ever further downstream.
     * 0 below σ = 1 (flashing, law B), and for a σ or drop that is NaN or not above 0.
     */
    public static double cavitation(double sigma, double dropPa) {
        if (!(sigma >= 1) || !(dropPa > 0) || !Double.isFinite(sigma)) return 0;
        double drop = Math.min(dropPa, MAX_DROP), head = sigma * drop;
        if (sigma >= CHOKING) return damage(sigma, head);
        return damage(CHOKING, head) * (sigma - 1) / (CHOKING - 1);
    }

    /** {@code ((V − V_id)/V_c)^5} at σ and P1 − Pv = {@code head}: 0 from σ_id up. */
    private static double damage(double sigma, double head) {
        double onset = incipient(head);
        if (!(sigma < onset)) return 0;
        double excess = waterSpeed(head / sigma) - waterSpeed(head / onset);
        return excess > 0 ? DeterministicMath.pow(excess / CAVITATION_SPEED, CAVITATION_EXPONENT) : 0;
    }

    /** The water speed of a drop, m/s: {@code sqrt(2 Δp / 1000 kg/m³)}. */
    private static double waterSpeed(double dropPa) {
        return dropPa > 0 ? Math.sqrt(2 * dropPa / WATER) : 0;
    }

    /**
     * Law B: a trim's flashing intensity, health per corrosion year, {@code α w_l (v_m/30 m/s)^2.6}: the droplets of the
     * stream that leaves it wear it, at the mixture's speed {@code mixtureSpeed} (m/s) in its outlet bore. α the vapour
     * volume share and w_l the liquid mass share at the outlet, each 0 to 1. A dry gas wears nothing. 0 for NaN.
     */
    public static double flashing(double vapourShare, double liquidShare, double mixtureSpeed) {
        if (!(vapourShare > 0) || !(liquidShare > 0) || !(mixtureSpeed > 0)) return 0;
        return Math.min(vapourShare, 1) * Math.min(liquidShare, 1) * DeterministicMath.pow(Math.min(mixtureSpeed, MAX_SPEED) / TRIM_SPEED, EXPONENT);
    }

    /** A pump's solids erosion intensity, 0 to 1: {@code clamp((φ − 0.001)/0.05, 0, 1)}; 0 for NaN. */
    public static double solidsIntensity(double solidShare) {
        if (!(solidShare > SOLIDS_ONSET)) return 0;
        return Math.min(1, (solidShare - SOLIDS_ONSET) / SOLIDS_SPAN);
    }

    /** {@code (φ/0.01) (v/reference)^2.6}, the share at most 1 and the speed at most {@link #MAX_SPEED}. */
    private static double intensity(double solidShare, double speed, double reference) {
        if (!(solidShare > 0) || !(speed > 0)) return 0;
        return Math.min(solidShare, 1) / SHARE * DeterministicMath.pow(Math.min(speed, MAX_SPEED) / reference, EXPONENT);
    }
}
