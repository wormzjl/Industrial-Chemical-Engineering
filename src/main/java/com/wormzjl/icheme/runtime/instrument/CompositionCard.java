package com.wormzjl.icheme.runtime.instrument;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A composition sensor's card, its Analyser page's glass (batch 2026-12-01-control-system, brief 12): what the sensor sees
 * now, by phase, in the three bases, with the sensor's identity, revision and channels. Every number is a
 * {@link CompositionReading#value} of a channel the sensor could hold: a compound's share in the oil, the water and the gas,
 * each phase's share of all, the water cut. One source: the client calculates none of it. Display data, never saved.
 *
 * @param instance the sensor's instance, {@code mount} its mount, {@code revision} its host's accessory revision (the
 *                 edit's base), {@code label} its ID ({@code AT-0003}; empty where it has none yet)
 * @param channels the sensor's channels, {@code readBy} per channel who reads its tag (the controllers by name) and
 *                 {@code plottedOn} the consoles that plot it, by name
 * @param availability {@code AVAILABLE}, {@code NO_FLOW} (a pipe's last card) or {@code UNAVAILABLE}; {@code tick} the
 *                     committed tick the numbers are of
 * @param compounds the compounds the contents hold, in the axis's order; {@code bases} one table a basis, MOLE, MASS,
 *                  VOLUME
 */
public record CompositionCard(UUID instance, String mount, long revision, String label, List<Sensor.Channel> channels,
                              List<List<String>> readBy, List<List<String>> plottedOn, String availability, long tick,
                              List<String> compounds, List<Table> bases) {
    /**
     * One basis's numbers, fractions from 0 to 1, null where unavailable: {@code cells} a row a compound of its shares in
     * the oil, the water and the gas; {@code shares} each phase's share of all; {@code waterCut} the aqueous liquid's share
     * of the two liquids.
     */
    public record Table(List<List<Double>> cells, List<Double> shares, Double waterCut) {
        public Table {
            cells = cells.stream().map(r -> java.util.Collections.unmodifiableList(new ArrayList<>(r))).toList();
            shares = java.util.Collections.unmodifiableList(new ArrayList<>(shares));
        }
    }

    /** The phases of a card's columns, in order: the oil, the water, the gas. */
    public static final List<Sensor.Phase> PHASES = List.of(Sensor.Phase.OIL, Sensor.Phase.AQUEOUS, Sensor.Phase.GAS);

    public CompositionCard {
        Objects.requireNonNull(instance);
        Objects.requireNonNull(mount);
        Objects.requireNonNull(label);
        Objects.requireNonNull(availability);
        channels = List.copyOf(channels);
        readBy = readBy.stream().map(List::copyOf).toList();
        plottedOn = plottedOn.stream().map(List::copyOf).toList();
        compounds = List.copyOf(compounds);
        bases = List.copyOf(bases);
        if (readBy.size() != channels.size() || plottedOn.size() != channels.size() || !bases.isEmpty() && bases.size() != Sensor.Basis.values().length)
            throw new IllegalArgumentException("Invalid composition card");
    }

    /** This card's numbers with another sensor record's identity, revision, channels and readers, and {@code availability}. */
    CompositionCard with(Sensor.Installed sensor, long revision, String label, List<List<String>> readBy, List<List<String>> plottedOn, String availability) {
        return new CompositionCard(sensor.instance(), sensor.key().mount(), revision, label, sensor.channels(), readBy, plottedOn, availability, tick,
                compounds, bases);
    }

    /**
     * Sensor {@code sensor}'s card off {@code view}, as its channels read ({@link Sensor#readComposition}): a vessel's state
     * at its temperature and pressure, a pipe's passing contents at the pipe reading's. A pipe without flow shows its last
     * card ({@code last}) marked {@code NO_FLOW}. The same committed tick keeps {@code last}'s numbers; a volume cell's
     * partial volumes come from {@code cache}, the one the channels use, so one committed state is evaluated once a row.
     */
    public static CompositionCard of(Sensor.Installed sensor, long revision, String label, List<List<String>> readBy, List<List<String>> plottedOn,
                                     FluidView view, FluidWorldAuthority.InstrumentReading pipe, FluidThermodynamics model, List<String> axis,
                                     PartialVolumes.Cache cache, CompositionCard last) {
        long tick = view.committedTick();
        String mount = sensor.key().mount();
        double[][] moles = null;
        double[] volumes = null;
        double t = 0, p = 0;
        if (mount.startsWith("pipe_")) {
            var info = view.pipeInfo();
            if (pipe == null || !pipe.flowing() || info == null)
                return last != null && !last.availability().equals("UNAVAILABLE")
                        ? last.with(sensor, revision, label, readBy, plottedOn, "NO_FLOW")
                        : new CompositionCard(sensor.instance(), mount, revision, label, sensor.channels(), readBy, plottedOn, "UNAVAILABLE", tick,
                        List.of(), List.of());
            moles = info.contents().phaseMoles();
            volumes = info.contents().phaseVolumes();
            t = pipe.temperature();
            p = pipe.pressure();
        } else if (view.state() != null) {
            var state = view.state();
            moles = state.phaseMoles();
            volumes = state.phaseVolumes();
            t = state.temperature();
            p = state.pressure();
        }
        if (last != null && last.tick() == tick && last.availability().equals("AVAILABLE"))
            return last.with(sensor, revision, label, readBy, plottedOn, "AVAILABLE");
        if (moles == null || moles.length != 3 || moles[0].length != axis.size() || volumes == null || volumes.length != 3)
            return new CompositionCard(sensor.instance(), mount, revision, label, sensor.channels(), readBy, plottedOn, "UNAVAILABLE", tick,
                    List.of(), List.of());
        double[] weights = model.molecularWeights();
        var partial = cache.rows(model, tick, t, p, moles);
        var held = new ArrayList<Integer>();
        for (int c = 0; c < axis.size(); c++) {
            double sum = 0;
            for (var row : moles) sum += row[c];
            if (sum > 0) held.add(c);
        }
        var compounds = held.stream().map(axis::get).toList();
        var bases = new ArrayList<Table>();
        for (var basis : Sensor.Basis.values()) {
            var cells = new ArrayList<List<Double>>();
            for (var compound : compounds) {
                var row = new ArrayList<Double>();
                for (var phase : PHASES)
                    row.add(cell(new Sensor.Channel(Sensor.Subject.COMPOUND, phase, basis, compound), moles, volumes, weights, axis, partial));
                cells.add(row);
            }
            var shares = new ArrayList<Double>();
            for (var phase : PHASES) shares.add(cell(new Sensor.Channel(Sensor.Subject.PHASE, phase, basis, ""), moles, volumes, weights, axis, partial));
            bases.add(new Table(cells, shares, cell(new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, basis, ""), moles, volumes,
                    weights, axis, partial)));
        }
        return new CompositionCard(sensor.instance(), mount, revision, label, sensor.channels(), readBy, plottedOn, "AVAILABLE", tick, compounds, bases);
    }

    private static Double cell(Sensor.Channel channel, double[][] moles, double[] volumes, double[] weights, List<String> axis,
                               java.util.function.IntFunction<double[]> partial) {
        double v = CompositionReading.value(channel, moles, volumes, weights, axis, partial);
        return Double.isFinite(v) ? v : null;
    }
}
