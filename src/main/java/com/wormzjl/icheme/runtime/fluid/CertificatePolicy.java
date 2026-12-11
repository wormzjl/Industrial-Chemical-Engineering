package com.wormzjl.icheme.runtime.fluid;

/**
 * The rest and steady-flow certificate settings of plan section 4, captured once at server start like the
 * other fluid options. Every value is configurable; the defaults are the ones the owner accepted.
 *
 * @param enabled             {@code restDetection}; off disables certificates entirely
 * @param stationaryTolerance {@code eps_s}: the interval-to-interval change of any conserved quantity, relative
 *                            to its inventory, that still counts as stationary, and the share of its inventory a pipe
 *                            may move per interval and still be quiet; 0 admits only intervals that repeat exactly
 * @param inventoryBudget     {@code B_inv}: the largest relative inventory change replay may extrapolate
 *                            within one certificate window
 * @param stateBudget         {@code B_state}: the largest relative temperature or pressure change of a finite node replay
 *                            may hold stale within one window (slow-drift plan T1)
 * @param flowBudget          {@code B_flow}: the largest relative change of a pipe's flow, over the pipes that are not
 *                            quiet, replay may hold fixed within one window (T1)
 * @param maximumIntervals    {@code K_max}: the most intervals one window may replay
 * @param confirmIntervals    consecutive qualifying intervals before an island certifies, and again after a hold
 * @param recheckSeconds      periodic re-solve of an exact-zero rest; 0 means never
 */
public record CertificatePolicy(boolean enabled,double stationaryTolerance,double inventoryBudget,int maximumIntervals,
                                int confirmIntervals,int recheckSeconds,double stateBudget,double flowBudget) {
    /** The state and flow budgets' default (owner, 2026-12-09: 1e-4). */
    public static final double DEFAULT_DRIFT_BUDGET=1e-4;
    /** The policy with the default state and flow budgets. */
    public CertificatePolicy(boolean enabled,double stationaryTolerance,double inventoryBudget,int maximumIntervals,int confirmIntervals,int recheckSeconds) {
        this(enabled,stationaryTolerance,inventoryBudget,maximumIntervals,confirmIntervals,recheckSeconds,DEFAULT_DRIFT_BUDGET,DEFAULT_DRIFT_BUDGET);
    }
    public CertificatePolicy {
        if(!Double.isFinite(stationaryTolerance)||stationaryTolerance<0||stationaryTolerance>1e-6
                ||!Double.isFinite(inventoryBudget)||inventoryBudget<1e-12||inventoryBudget>1e-3
                ||!Double.isFinite(stateBudget)||stateBudget<1e-12||stateBudget>1e-3
                ||!Double.isFinite(flowBudget)||flowBudget<1e-12||flowBudget>1e-3
                ||maximumIntervals<1||maximumIntervals>1_000_000||confirmIntervals<1||confirmIntervals>10
                ||recheckSeconds<0||recheckSeconds>86_400)throw new IllegalArgumentException("Invalid certificate policy");
    }
    public static CertificatePolicy defaults(){return new CertificatePolicy(true,1e-7,1e-6,17_280,2,0,DEFAULT_DRIFT_BUDGET,DEFAULT_DRIFT_BUDGET);}
    /** The same values with certificates off: the scheduling of an island that solves every interval. */
    public static CertificatePolicy disabled(){return defaults().withEnabled(false);}
    public CertificatePolicy withEnabled(boolean value){return new CertificatePolicy(value,stationaryTolerance,inventoryBudget,maximumIntervals,confirmIntervals,recheckSeconds,stateBudget,flowBudget);}
}
