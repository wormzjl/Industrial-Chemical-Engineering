package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.client.gui.common.DenseLabel;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * What a stream's meters read (batch 2026-11-02-process-simulator, W6_SCREEN_PLAN.md section 6), from the state its run left, read only.
 *
 * @param vapour        mole % gas; NaN for one dense fluid ({@link Phases#denseFluid}), which has none
 * @param moles         mol/s
 * @param mass          kg/s
 * @param liquidVolume  m³/s as liquid at each component's reference density
 * @param density       kg/m³ of the mixture
 * @param liquidMu      Pa s, or NaN with no liquid
 * @param gasMu         Pa s, or NaN with no gas
 * @param weight        kg/kmol
 * @param enthalpy      J/kg
 */
public record StreamProps(double temperature, double pressure, double vapour, double moles, double mass, double liquidVolume, double density, double liquidMu, double gasMu, double weight, double enthalpy, Phases phases) {
    /**
     * Mole % in each phase, and the share that holds one dense fluid ({@link DenseLabel#row}: 0 organic, 1 aqueous, 2 gas), which
     * reads "Dense"; -1 for any other stream. {@code weight} is that fluid's liquid-like weight ({@link DenseLabel#weight(
     * FluidThermodynamics.State)}, NaN for none) and {@code water} whether it is at least half water (the slot rule's aqueous
     * label): the share's colour blends from the gas's to that liquid's by it (P2 of batch 2026-11-16-supercritical-followups).
     */
    public record Phases(double organic, double aqueous, double gas, double solid, int dense, double weight, boolean water) {
        public static final Phases NONE = new Phases(0, 0, 0, 0);

        /** The phases of a stream that is no dense fluid. */
        public Phases(double organic, double aqueous, double gas, double solid) {
            this(organic, aqueous, gas, solid, -1, Double.NaN, false);
        }

        /** Whether the stream reads "Dense fluid" ({@link DenseLabel#dense}). */
        public boolean denseFluid() {
            return dense >= 0;
        }
    }

    /** The world's package as the screen reads it: its thermo, its list, a component's display name. */
    /** @param packName the package as a player reads it */
    public record Fluids(FluidThermodynamics model, MaterialCatalog.Package pack, Function<String, String> names, String packName) {
        public List<String> axis() {
            return model.components();
        }

        /** The kg/mol of the axis's component {@code i}: the package's, water's for one the package lacks. */
        public double weight(int i) {
            var properties = pack.properties();
            return i >= 0 && i < properties.size() ? properties.get(i).molecularWeight() : WATER_WEIGHT;
        }
    }

    /** A component's share of a stream, with its component id. */
    public record Part(String name, double percent, double moles, double mass, String id) {
    }

    private static final double WATER_WEIGHT = .018015, WATER_DENSITY = 998;

    public static StreamProps of(FlowStream stream, Fluids fluids) {
        double[] n = stream.amounts();
        double all = stream.total(), volume = 0;
        var properties = fluids.pack().properties();
        for (int i = 0; i + 1 < n.length && i < properties.size(); i++) volume += n[i] * properties.get(i).molecularWeight() / properties.get(i).density();
        var s = stream.state();
        if (s == null) {
            volume += n.length == 0 ? 0 : n[n.length - 1] * WATER_WEIGHT / WATER_DENSITY;
            return new StreamProps(stream.temperature(), stream.pressure(), 0, all, stream.mass(), volume, Double.NaN, Double.NaN, Double.NaN, all == 0 ? 0 : stream.mass() / all * 1000, stream.mass() == 0 ? 0 : stream.enthalpy() / stream.mass(), Phases.NONE);
        }
        double[] oilAmounts = s.labelAmountsView(FluidThermodynamics.OIL), aqueousAmounts = s.labelAmountsView(FluidThermodynamics.AQUEOUS);
        double vapour = Arrays.stream(s.vaporAmountsView()).sum(), oil = Arrays.stream(oilAmounts).sum(), aqueous = Arrays.stream(aqueousAmounts).sum();
        volume += s.totals()[s.componentCount() - 1] * WATER_WEIGHT / WATER_DENSITY;
        // The liquid's viscosity: the oil's where it holds one, else the aqueous liquid's; each slot by the network's one rule
        // (FluidThermodynamics.slotViscosity: a dense fluid's follows its density).
        var model = fluids.model();
        // A sheet stream carries no contents: the default particle vector (WP5v).
        var particles = model.defaultParticles();
        double mu = oil > 0 ? model.slotViscosity(s, s.slot(FluidThermodynamics.OIL), null, null, particles) : aqueous > 0 ? model.slotViscosity(s, s.slot(FluidThermodynamics.AQUEOUS), null, null, particles) : Double.NaN;
        double gas = vapour > 0 ? model.slotViscosity(s, FluidThermodynamics.State.VAPOR, null, null, particles) : Double.NaN;
        double total = Math.max(all, Double.MIN_NORMAL);
        // One dense fluid (S5): its share reads "Dense", and it has no vapour share: the slot it sits in is the network's slot
        // rule, which moves it at reduced density 1.
        int dense = DenseLabel.row(s);
        var phases = new Phases(100 * oil / total, 100 * aqueous / total, 100 * vapour / total, 0, dense, DenseLabel.weight(s), dense >= 0 && s.waterFraction(s.oneFluidSlot()) >= .5);
        return new StreamProps(s.temperature(), s.pressure(), phases.denseFluid() ? Double.NaN : 100 * vapour / total, all, s.mass(), volume, s.volume() > 0 ? s.mass() / s.volume() : Double.NaN, mu, gas, all == 0 ? 0 : s.mass() / all * 1000, s.mass() == 0 ? 0 : s.enthalpy() / s.mass(), phases);
    }

    /** The parts a stream holds, by {@code phase}: 0 organic, 1 aqueous, 2 gas, 3 none (a door lists the solids from {@link FlowStream#solids}), any other the whole stream. */
    public static List<Part> parts(@Nullable FlowStream stream, Fluids fluids, int phase) {
        var parts = new ArrayList<Part>();
        if (stream == null) return parts;
        double[] amounts = amounts(stream, phase);
        double total = Arrays.stream(amounts).sum();
        var axis = fluids.axis();
        for (int i = 0; i < amounts.length && i < axis.size(); i++) {
            if (amounts[i] <= 0) continue;
            double weight = fluids.weight(i);
            parts.add(new Part(fluids.names().apply(axis.get(i)), 100 * amounts[i] / total, amounts[i], amounts[i] * weight, axis.get(i)));
        }
        return parts;
    }

    private static double[] amounts(FlowStream stream, int phase) {
        var s = stream.state();
        double[] whole = stream.amounts();
        if (s == null || phase < 0 || phase > 3) return whole;
        double[] out = new double[whole.length];
        int water = out.length - 1;
        switch (phase) {
            case 0 -> System.arraycopy(s.labelAmountsView(FluidThermodynamics.OIL), 0, out, 0, Math.min(out.length, s.componentCount()));
            case 1 -> System.arraycopy(s.labelAmountsView(FluidThermodynamics.AQUEOUS), 0, out, 0, Math.min(out.length, s.componentCount()));
            case 2 -> System.arraycopy(s.vaporAmountsView(), 0, out, 0, Math.min(out.length, s.componentCount()));
            default -> {
            }
        }
        return out;
    }
}
