package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * A stream in a run (batch 2026-11-02-process-simulator, plan section 3.1): its temperature (K), pressure (Pa), amounts
 * (mol/s on the flowsheet's one axis, water last), enthalpy (W, on the network's datum) and mass (kg/s), and the phases the
 * stream thermo found, which a stub law leaves null. Solids ride in those phases, per second, and the enthalpy and the mass
 * count them. A stream holds its own array. Minecraft-free.
 *
 * <p>{@code tags} (batch 2026-11-16-solute-reaction-system, WP8a, plan section 11): what the stream carries of each tag, kg/s
 * per tag and carrier on the sheet's axis (the water last); a stock's {@link TagSet} holds kg, a stream's the same record as
 * a rate. Null means no contents stated: the default contents (D8), which every reader treats as before the field existed
 * (the static digest). A null is never replaced by a computed default set: the default profile is not the static standard.
 *
 * <p>{@code pH}: its free water's, read once by the run that solved the stream ({@link #read}) or by the reader of a stored run; NaN for
 * none, which every stream made anew has. Pages and walls read it, and solve no water.
 *
 * <p>An {@linkplain #empty empty} stream is what a loop's first pass reads from a tear it does not know yet. No flow in means
 * no flow out, so every law passes it on, and an exchanger with an empty side moves no heat.
 */
public record FlowStream(double temperature, double pressure, double[] amounts, double enthalpy, double mass, FluidThermodynamics.@Nullable State state,
                         @Nullable TagSet tags, double pH) {
    private static final double REFERENCE_TEMPERATURE = 298.15, REFERENCE_PRESSURE = 101325;

    public FlowStream {
        amounts = amounts.clone();
        for (double amount : amounts) if (!(amount >= 0) || !Double.isFinite(amount)) throw new IllegalArgumentException("Invalid stream amounts");
        if (!(temperature > 0) || !(pressure > 0) || !Double.isFinite(temperature + pressure + enthalpy + mass)) throw new IllegalArgumentException("Invalid stream state");
        if (tags != null && tags.carriers() != amounts.length) throw new IllegalArgumentException("Stream tags on " + tags.carriers() + " carriers, amounts on " + amounts.length);
    }

    /** A stream whose water nobody has read. */
    public FlowStream(double temperature, double pressure, double[] amounts, double enthalpy, double mass, FluidThermodynamics.@Nullable State state, @Nullable TagSet tags) {
        this(temperature, pressure, amounts, enthalpy, mass, state, tags, Double.NaN);
    }

    /** This stream with its free water's pH, solved on {@code model}, its own list's; itself without a state. */
    public FlowStream read(FluidThermodynamics model) {
        return state == null || empty() ? this : withPH(model.pH(state, amounts, tags));
    }

    /** This stream with the reading {@code value}. */
    FlowStream withPH(double value) {
        return Double.compare(value, pH) == 0 ? this : new FlowStream(temperature, pressure, amounts, enthalpy, mass, state, tags, value);
    }

    /** A stream with no contents stated. */
    public FlowStream(double temperature, double pressure, double[] amounts, double enthalpy, double mass, FluidThermodynamics.@Nullable State state) {
        this(temperature, pressure, amounts, enthalpy, mass, state, null);
    }

    /** This stream carrying {@code value} (null: no contents stated). */
    public FlowStream withTags(@Nullable TagSet value) {
        return value == tags ? this : new FlowStream(temperature, pressure, amounts, enthalpy, mass, state, value);
    }

    /** No flow, on an axis of {@code components}. */
    public static FlowStream empty(int components) {
        return new FlowStream(REFERENCE_TEMPERATURE, REFERENCE_PRESSURE, new double[components], 0, 0, null);
    }

    @Override public double[] amounts() {
        return amounts.clone();
    }

    /** The amounts themselves, for this package's laws. The caller must not change them. */
    public double[] amountsView() {
        return amounts;
    }

    public double total() {
        return Arrays.stream(amounts).sum();
    }

    public boolean empty() {
        return total() == 0;
    }

    /** The solids it carries, per second. */
    public SolidInventory solids() {
        return state == null ? SolidInventory.EMPTY : state.solids();
    }

    /** Enthalpy per mole (J/mol); 0 for an empty stream. */
    public double molarEnthalpy() {
        double total = total();
        return total == 0 ? 0 : enthalpy / total;
    }

    @Override public String toString() {
        return "FlowStream[T=" + temperature + ", P=" + pressure + ", amounts=" + Arrays.toString(amounts) + ", H=" + enthalpy + ", m=" + mass + (tags == null ? "" : ", tags=" + tags) + "]";
    }
}
