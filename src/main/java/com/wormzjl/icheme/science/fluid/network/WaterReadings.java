package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

/**
 * The pH of each node's free water (batch 2026-12-25-amine-absorption, the cures of stage A4): one number a node, read once an
 * interval by the engine and kept with the node ({@link PassiveNetwork.Reservoir#pH}). Views, walls and controls read that number, and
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

    /** A reading of none for each node of {@code graph}. */
    static double[] none(PassiveNetwork graph) {
        var out = new double[graph.reservoirs().size()];
        Arrays.fill(out, Double.NaN);
        return out;
    }

    /** Fills {@code closure}, the closures' answers by node of {@code graph}, with a reading of every other wet node. */
    static void complete(PassiveNetwork graph, FluidThermodynamics model, double[] closure) {
        for (int i = 0; i < closure.length; i++) {
            var node = graph.reservoirs().get(i);
            if (!Double.isNaN(closure[i]) && !model.hardWater(node.inventory().tags())) continue;
            closure[i] = node.empty() ? Double.NaN : of(node, model);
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

    /** {@code graph} with each node's reading, solved: a certificate's base after a load. */
    public static PassiveNetwork read(PassiveNetwork graph, FluidThermodynamics model) {
        var pH = none(graph);
        complete(graph, model, pH);
        return on(graph, pH);
    }

    /** {@code graph} with the readings {@code pH} by its nodes; itself where each holds its own already. */
    static PassiveNetwork on(PassiveNetwork graph, double[] pH) {
        ArrayList<PassiveNetwork.Reservoir> nodes = null;
        for (int i = 0; i < pH.length; i++) {
            var node = graph.reservoirs().get(i);
            var read = node.withPH(pH[i]);
            if (read == node) continue;
            if (nodes == null) nodes = new ArrayList<>(graph.reservoirs());
            nodes.set(i, read);
        }
        return nodes == null ? graph : new PassiveNetwork(nodes, graph.pipes(), graph.scheduledTransfers());
    }
}
