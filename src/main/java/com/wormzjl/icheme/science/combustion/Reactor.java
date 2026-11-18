package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.StiffMarch;
import com.wormzjl.icheme.science.material.IdealGasThermo;

/**
 * What the plug and the stirred zone share (CK-1): the state (the species' amounts, then the carbon used by each surface
 * step), the temperature of a state, and the change of the state per unit of the reactor.
 */
final class Reactor {
    /** The temperature's Newton: rounds, relative tolerance and bounds, K. */
    static final int TEMPERATURE_ROUNDS = 50;
    static final double TEMPERATURE_TOLERANCE = 1e-13, LOWEST = 200, HIGHEST = 6000;

    final Mechanism mechanism;
    final Feed feed;
    final Energy energy;
    final double pascal;
    final int species, steps;
    /** The surface steps' indices, in step order: entry {@code species + k} of the state is the carbon used by step {@code surface[k]}. */
    final int[] surface;
    final double inert, enthalpyIn;
    final Mechanism.Tally tally = new Mechanism.Tally();
    private final double[] rates;
    private double guess;

    Reactor(Mechanism mechanism, Feed feed, double pascal, Energy energy) {
        if (feed.amounts().length != mechanism.species().size()) throw new IllegalArgumentException("feed: one amount per species of the mechanism");
        if (!(feed.totalMoles() > 0)) throw new IllegalArgumentException("feed: no gas");
        if (!(pascal > 0) || Double.isInfinite(pascal)) throw new IllegalArgumentException("pressure: above 0 and finite, got " + pascal);
        this.mechanism = mechanism; this.feed = feed; this.energy = energy; this.pascal = pascal;
        species = mechanism.species().size(); steps = mechanism.steps().size();
        int count = 0;
        for (var step : mechanism.steps()) if (step.surface()) count++;
        surface = new int[count];
        for (int j = 0, k = 0; j < steps; j++) if (mechanism.steps().get(j).surface()) surface[k++] = j;
        inert = feed.inertMoles() + feed.diluentMoles(); rates = new double[steps]; guess = feed.kelvin();
        enthalpyIn = gasEnthalpy(feed.amounts(), feed.kelvin());
    }

    int size() { return species + surface.length; }

    /** The feed as a state: its amounts, no carbon used. */
    double[] feedState() { return java.util.Arrays.copyOf(feed.amounts(), size()); }

    /** The species' and the inerts' enthalpy at {@code kelvin}, J/s. */
    private double gasEnthalpy(double[] amounts, double kelvin) {
        double h = 0;
        for (int i = 0; i < species; i++) h += amounts[i] * mechanism.thermo(i).enthalpy(kelvin);
        for (var gas : feed.inerts()) h += gas.moles() * gas.thermo().enthalpy(kelvin);
        return h;
    }

    /** The carbon used of {@code state}, mol/s. */
    double carbon(double[] state) { double c = 0; for (int k = 0; k < surface.length; k++) c += state[species + k]; return c; }

    /** The total gas moles of {@code state}: the species and the inerts, not the carbon. */
    double gasMoles(double[] state) { double n = inert; for (int i = 0; i < species; i++) n += state[i]; return n; }

    /**
     * The temperature of {@code state}: isothermal, or where {@code sum n_i H_i(T) + inerts H(T) + C (T - T_in) - carbon H_C(T)}
     * is the feed's enthalpy (the carbon used entering at the gas temperature), by Newton from the last temperature found.
     */
    double temperature(double[] state) {
        if (!energy.isAdiabatic()) return energy.kelvin();
        double t = guess;
        for (int round = 0; round < TEMPERATURE_ROUNDS; round++) {
            double h = -enthalpyIn + feed.heatCapacityFlow() * (t - feed.kelvin()), cp = feed.heatCapacityFlow();
            for (int i = 0; i < species; i++) { var g = mechanism.thermo(i); h += state[i] * g.enthalpy(t); cp += state[i] * g.cp(t); }
            for (var gas : feed.inerts()) { h += gas.moles() * gas.thermo().enthalpy(t); cp += gas.moles() * gas.thermo().cp(t); }
            for (int k = 0; k < surface.length; k++) { IdealGasThermo c = mechanism.solid(surface[k]); h -= state[species + k] * c.enthalpy(t); cp -= state[species + k] * c.cp(t); }
            double dt = -h / cp;
            t = Math.min(HIGHEST, Math.max(LOWEST, t + dt));
            if (Math.abs(dt) < TEMPERATURE_TOLERANCE * t) break;
        }
        guess = t;
        return t;
    }

    /** The change of the state, per unit of the reactor, of the step rates over {@code volume} m³ and {@code area} m² at the state's temperature. */
    void change(double[] state, double volume, double area, double[] out) {
        double t = temperature(state);
        mechanism.rates(state, inert, t, pascal, volume, area, rates, tally);
        var nu = mechanism.stoichiometry();
        java.util.Arrays.fill(out, 0);
        for (int j = 0; j < steps; j++) for (int i = 0; i < species; i++) out[i] += nu[j][i] * rates[j];
        for (int k = 0; k < surface.length; k++) out[species + k] = rates[surface[k]];
    }

    /** The result of the outlet {@code state}. */
    Result result(double[] state, StiffMarch.Outcome outcome, boolean complete) {
        var amounts = java.util.Arrays.copyOf(state, species);
        var byStep = new double[steps];
        for (int k = 0; k < surface.length; k++) byStep[surface[k]] = state[species + k];
        double heat = 0, in[] = feed.amounts();
        for (int i = 0; i < species; i++) heat -= (amounts[i] - in[i]) * mechanism.thermo(i).formationEnthalpy();
        return new Result(amounts, carbon(state), byStep, temperature(state), heat, tally.evaluations(), outcome.rejected(), outcome.forced(), outcome.steps(), complete, tally.belowFit());
    }
}
