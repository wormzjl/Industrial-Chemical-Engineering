package com.wormzjl.icheme.science.aqueous;

import com.wormzjl.icheme.science.thermo.water.Iapws97Region1;

/**
 * A solve's result and scratch ({@link AqueousLaw#solve}), owned by the thread that calls and used by it alone: a unit keeps
 * the numbers it needs, never a state. It takes any plan and grows to the largest it met; then a solve allocates nothing. A
 * solve fills every field, and no result depends on what the state held before.
 *
 * <p>A master is named by its place in the plan, a species by its place among the plan's species. Amounts are mol per kg of
 * water. A master or species the water does not hold reads 0, and its activity coefficient 1.</p>
 */
public final class AqueousState {
    /** Water's activity, the ionic strength (mol/kg, the strong ions' included) and {@code -log10} of the hydrogen ion's activity. */
    public double waterActivity, ionicStrength, pH;
    /**
     * The passes over the activity coefficients, the balances solved (one a hydrogen ion tried), and the steps inside those
     * that have no closed form.
     */
    public int passes, evaluations, innerSteps;
    /** Whether the passes converged and the charges are balanced; if not, the fields hold the last pass, which may be not finite far outside the range. */
    public boolean converged;
    /**
     * Whether the answer extrapolates: the temperature lies outside the range that the model of a master it holds states, a master above its pair
     * terms' cap, or an ion above the molality its pair terms hold to.
     */
    public boolean outsideRange;

    /** The masters of the plan last solved. */
    int masters;
    /** By place, the masters first: molality and activity coefficient; by master: its activity. */
    double[] molality = {}, activity = {}, masterActivity = {};
    /** By master: the fugacity of its molecule, Pa; the homes of what it holds. */
    double[] pressure = {}, molecular = {}, tagged = {}, bound = {};

    // Scratch. By place: ln of the activity coefficients, their next values, the last pass's molalities; the share of a step a
    // coefficient takes, and how far the last pass found it from its next value.
    double[] logActivity = {}, next = {}, last = {}, pace = {}, off = {};
    // By constant and by species: ln K; the species' molality over its masters' free amounts and the hydrogen ion's power; the same at a hydrogen ion.
    double[] logConstant = {}, logProduct = {}, factor = {}, ratio = {};
    // By master: total, capacity of the molecule over its free amount, free amount and its slope in ln h, charge level, pair scale.
    double[] total = {}, capacity = {}, free = {}, slope = {}, level = {}, scale = {};
    // By master of a part: a leaf's own sum, its links' sum, the same times the protons; the general algebra's vectors and matrix.
    double[] own = {}, link = {}, ownProtons = {}, linkProtons = {}, step = {}, trial = {}, gradient = {}, matrix = {};
    int[] local = {};
    double strong, chargeSlope;
    /** Whether the last charge balance was solved. */
    boolean closed;
    final Iapws97Region1.Liquid water = new Iapws97Region1.Liquid();

    public AqueousState() {}

    /** The molality of a master's molecule in the water; 0 for one that has none there. */
    public double molecule(int master) { return molality[master]; }
    /** The activity of a master's molecule: its molality's, or its fugacity in atm where it has no molecule in the water. */
    public double masterActivity(int master) { return masterActivity[master]; }
    public double molality(int species) { return molality[masters + species]; }
    public double activityCoefficient(int species) { return activity[masters + species]; }
    public double masterActivityCoefficient(int master) { return activity[master]; }
    /** The fugacity of a master's molecule, Pa; 0 for a master that stays in the water. */
    public double pressure(int master) { return pressure[master]; }

    /**
     * The homes ({@link AqueousPlan}): what a master holds as its own compound, unionised or, for an amine, bound to no gas
     * (protonated or not). With a capacity given by the caller this counts the molecule in every phase.
     */
    public double molecular(int master) { return molecular[master]; }
    /** What a master holds as the ions its tag counts. */
    public double tagged(int master) { return tagged[master]; }
    /** What gas {@code gas} holds in its compound with amine {@code amine}. */
    public double bound(int gas, int amine) { return bound[gas * masters + amine]; }

    void fit(AqueousPlan plan) {
        masters = plan.size();
        int species = plan.species.size(), places = plan.places(), k = plan.constants.length;
        if (molality.length < places) {
            molality = new double[places]; activity = new double[places]; logActivity = new double[places]; next = new double[places]; last = new double[places];
            pace = new double[places]; off = new double[places];
        }
        if (logProduct.length < species) { logProduct = new double[species]; factor = new double[species]; ratio = new double[species]; }
        if (logConstant.length < k) logConstant = new double[k];
        if (total.length < masters) {
            int n = masters;
            masterActivity = new double[n]; pressure = new double[n]; molecular = new double[n]; tagged = new double[n]; bound = new double[n * n];
            total = new double[n]; capacity = new double[n]; free = new double[n]; slope = new double[n]; level = new double[n]; scale = new double[n];
            own = new double[n]; link = new double[n]; ownProtons = new double[n]; linkProtons = new double[n];
            step = new double[n]; trial = new double[n]; gradient = new double[n]; matrix = new double[n * n]; local = new int[n];
        }
    }
}
