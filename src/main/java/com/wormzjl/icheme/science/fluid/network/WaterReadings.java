package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

/**
 * What each node's free water read (batch 2026-12-25-amine-absorption, the cures of stage A4): its pH and what its chemistry had to say, made once an
 * interval by the engine and kept with the node ({@link PassiveNetwork.Reservoir#water}). Views, walls and controls read it, and
 * none of them solves a water. It is state: no save holds it, and the first interval after a load, or the restore of a certificate,
 * makes it again.
 *
 * <p>The water is the one the interval starts from, after its exchanges: where the network's own closure
 * ({@link AqueousExchange}) solved it, its answer is the reading; any other wet node (a fitting, a boundary, a vessel that
 * asked for no closure, or one of hard water, whose alkalinity the closure does not count) is read here. A node without free water, and
 * one whose solve did not settle, has none.</p>
 */
public final class WaterReadings {
    private WaterReadings() {}

    /**
     * One water: its {@code pH}, not a number for none; whether the law stood outside its data there ({@code outside}); and whether the interval's start asked the vessel,
     * which kept its split and still shows itself off its balance ({@code kept}): such a vessel is not due again before the next interval
     * ({@link AqueousExchange#pending}).
     */
    public record Reading(double pH, boolean outside, boolean kept) {
        public static final Reading NONE = new Reading(Double.NaN, false, false);

        public static Reading of(double pH, boolean outside, boolean kept) { return Double.isNaN(pH) && !outside && !kept ? NONE : new Reading(pH, outside, kept); }
        /** A water read by who made its state, which no network's closure asked. */
        public static Reading of(double pH) { return of(pH, false, false); }

        Reading keeping(boolean kept) { return kept == this.kept ? this : of(pH, outside, kept); }
    }

    /** A reading of none for each node of {@code graph}. */
    static Reading[] none(PassiveNetwork graph) {
        var out = new Reading[graph.reservoirs().size()];
        Arrays.fill(out, Reading.NONE);
        return out;
    }

    /** Fills {@code closure}, the closures' answers by node of {@code graph}, with a reading of every other wet node. */
    static void complete(PassiveNetwork graph, FluidThermodynamics model, Reading[] closure) {
        for (int i = 0; i < closure.length; i++) {
            var node = graph.reservoirs().get(i);
            if (!Double.isNaN(closure[i].pH()) && !model.hardWater(node.inventory().tags())) continue;
            boolean kept = closure[i].kept();
            var tags = node.inventory().tags();
            closure[i] = (node.empty() ? Reading.NONE : model.water(node.state(), node.inventory().molesView(), tags != null ? tags : model.tagModel().defaults(node.inventory().molesView()))).keeping(kept);
        }
    }

    /** One node's reading, solved: for who makes its state. */
    public static double of(PassiveNetwork.Reservoir node, FluidThermodynamics model) {
        return of(node.state(), node.inventory().molesView(), node.inventory().tags(), model);
    }

    /** The reading of a holdup of {@code moles} and {@code tags} (null: its default contents) in {@code state}. */
    public static double of(FluidThermodynamics.State state, double[] moles, @Nullable TagSet tags, FluidThermodynamics model) {
        return model.pH(state, moles, tags != null ? tags : model.tagModel().defaults(moles));
    }

    /**
     * {@code graph} with each node's reading, solved: a certificate's base after a load. A certificate is issued only where nothing is due at its base, so a vessel that
     * shows itself off its balance there is one its interval asked: no save need say so.
     */
    public static PassiveNetwork read(PassiveNetwork graph, FluidThermodynamics model) {
        var readings = none(graph);
        Arrays.fill(readings, Reading.NONE.keeping(true));
        complete(graph, model, readings);
        return on(graph, readings, model);
    }

    /** {@code graph} at an interval's end with the {@code readings} of its start by its nodes, itself where each holds its own already: a vessel is kept as asked only while it shows itself off its balance. */
    static PassiveNetwork on(PassiveNetwork graph, Reading[] readings, FluidThermodynamics model) {
        ArrayList<PassiveNetwork.Reservoir> nodes = null;
        for (int i = 0; i < readings.length; i++) {
            var node = graph.reservoirs().get(i);
            var read = node.withWater(readings[i].keeping(readings[i].kept() && SoluteExchange.exchanges(node) && model.tagModel().aqueous() != null
                    && AqueousExchange.pending(node.withWater(Reading.NONE), model, model.tagModel())));
            if (read == node) continue;
            if (nodes == null) nodes = new ArrayList<>(graph.reservoirs());
            nodes.set(i, read);
        }
        return nodes == null ? graph : new PassiveNetwork(nodes, graph.pipes(), graph.scheduledTransfers());
    }
}
