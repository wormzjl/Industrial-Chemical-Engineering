package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.Nullable;

/** Published vessel inventory (mol, kg) or one direction of accepted nozzle transport (mol/s, kg/s). */
public record VesselComposition(Kind kind, double temperature, double pressure, Contents whole,
                                Map<CompositionPhase, Contents> phases, List<SolidAmount> solids) {
    public enum Kind { INVENTORY, STREAM }

    public record Component(String id, double moles, double mass) {
    }

    public record Contents(List<Component> components, double moles, double mass) {
        public Contents {
            components = List.copyOf(components);
        }
    }

    public record SolidAmount(String id, double mass) {
    }

    /** The published phase rows, in FluidView.State and FluidView.Port order. */
    private static final List<CompositionPhase> PHASE_ORDER = List.of(CompositionPhase.ORGANIC, CompositionPhase.AQUEOUS,
            CompositionPhase.VAPOR);

    public VesselComposition {
        phases = Map.copyOf(phases);
        solids = List.copyOf(solids);
    }

    public double mass() {
        return whole.mass() + solids.stream().mapToDouble(SolidAmount::mass).sum();
    }

    public @Nullable Contents phase(@Nullable CompositionPhase phase) {
        return phase == null ? whole : phases.get(phase);
    }

    /** Populated fluid phases in the same order as the composition card. */
    public List<CompositionPhase> availablePhases() {
        return phases.keySet().stream().sorted().toList();
    }

    public static VesselComposition inventory(FluidView.State state, List<String> components, List<Double> molecularWeights) {
        return inventoryReading(state, components, molecularWeights, DenseLabel.Reading.NONE);
    }

    public static VesselComposition inventory(FluidView.State state, List<String> components, List<Double> molecularWeights,
                                              @Nullable FluidThermodynamics model) {
        var amounts = state.phaseMoles();
        var dense = DenseLabel.read(model, components, state.temperature(), state.pressure(), state.phaseVolumes(), amounts);
        return from(Kind.INVENTORY, amounts, state.temperature(), state.pressure(), components, molecularWeights,
                state.solids(), dense.row());
    }

    /** Uses the same classification as the cutaway when the inventory has already been read. */
    public static VesselComposition inventoryReading(FluidView.State state, List<String> components, List<Double> molecularWeights,
                                                     DenseLabel.Reading dense) {
        return from(Kind.INVENTORY, state.phaseMoles(), state.temperature(), state.pressure(), components, molecularWeights,
                state.solids(), dense.row());
    }

    /** A published empty vessel has a zero inventory and no fluid conditions. */
    public static VesselComposition emptyInventory() {
        return new VesselComposition(Kind.INVENTORY, Double.NaN, Double.NaN, new Contents(List.of(), 0, 0), Map.of(), List.of());
    }

    public static VesselComposition captured(SolidInventory solids) {
        return from(Kind.INVENTORY, new double[0][], Double.NaN, Double.NaN, List.of(), List.of(), solids, -1);
    }

    public static VesselComposition stream(double[][] phaseMolarRates, @Nullable Double temperature, @Nullable Double pressure,
                                           List<String> components, List<Double> molecularWeights) {
        return stream(phaseMolarRates, temperature, pressure, components, molecularWeights, SolidInventory.EMPTY);
    }

    public static VesselComposition stream(double[][] phaseMolarRates, @Nullable Double temperature, @Nullable Double pressure,
                                           List<String> components, List<Double> molecularWeights, SolidInventory solidsPerSecond) {
        return from(Kind.STREAM, phaseMolarRates, temperature == null ? Double.NaN : temperature,
                pressure == null ? Double.NaN : pressure, components, molecularWeights, solidsPerSecond, -1);
    }

    /** The selected direction's accepted conditions and rates determine its composition and dense-fluid label. */
    public static VesselComposition stream(FluidView.Port port, List<String> components, List<Double> molecularWeights,
                                           @Nullable FluidThermodynamics model) {
        double temperature = port.temperature() == null ? Double.NaN : port.temperature();
        double pressure = port.pressure() == null ? Double.NaN : port.pressure();
        var amounts = port.phaseMoles();
        var dense = DenseLabel.read(model, components, temperature, pressure, port.phaseVolumes(), amounts);
        return from(Kind.STREAM, amounts, temperature, pressure, components, molecularWeights, port.solids(), dense.row());
    }

    private static VesselComposition from(Kind kind, double[][] phaseMoles, double temperature, double pressure,
                                          List<String> components, List<Double> weights, SolidInventory solids, int denseRow) {
        var phases = new EnumMap<CompositionPhase, Contents>(CompositionPhase.class);
        var total = new double[components.size()];
        for (int p = 0; p < PHASE_ORDER.size() && p < phaseMoles.length; p++) {
            var row = phaseMoles[p];
            var phase = contents(row, components, weights);
            if (!phase.components().isEmpty()) {
                var label = p == denseRow ? CompositionPhase.DENSE : PHASE_ORDER.get(p);
                phases.put(label, phase);
            }
            for (int c = 0; c < row.length && c < total.length; c++) total[c] += row[c];
        }
        var byMaterial = new TreeMap<String, Double>();
        for (var population : solids.populations()) byMaterial.merge(population.material().id(), population.massKg(), Double::sum);
        var solidAmounts = byMaterial.entrySet().stream().map(e -> new SolidAmount(e.getKey(), e.getValue())).toList();
        return new VesselComposition(kind, temperature, pressure, contents(total, components, weights), phases, solidAmounts);
    }

    private static Contents contents(double[] amounts, List<String> components, List<Double> weights) {
        var parts = new ArrayList<Component>();
        double moles = 0, mass = 0;
        for (int c = 0; c < amounts.length && c < components.size(); c++) {
            double amount = amounts[c];
            if (!(amount > 0)) continue;
            double weight = c < weights.size() ? weights.get(c) : Double.NaN;
            double componentMass = Double.isFinite(weight) && weight > 0 ? amount * weight : Double.NaN;
            parts.add(new Component(components.get(c), amount, componentMass));
            moles += amount;
            mass += componentMass;
        }
        return new Contents(parts, moles, mass);
    }
}
