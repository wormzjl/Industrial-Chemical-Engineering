package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.network.ReleasePressure;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.GasEntrainment;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.NumericalBox;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * The stream thermo of a run (batch 2026-11-02-process-simulator, plan section 3.2): the world's own flash, on the network's
 * package, as streams. A run's is the package's view of the sheet's compounds ({@link SheetCompounds}), whose id it keeps. Run it
 * inside {@code MaterialRuntime.with}. Minecraft-free.
 *
 * <p>A stream is what the world's TP flash says at the temperature that holds its enthalpy, and {@link #atEnthalpy} searches
 * along that flash. The engine's PH answers only on a true step of H(T). Measured: on water under its melting line it answers
 * ice, which a network state cannot carry (D23), so its enthalpy misses the target by up to the latent heat, where the TP flash
 * holds a smooth supercooled stand-in.
 */
public final class FlowThermo implements StreamThermo {
    private static final double GAS_CONSTANT = 8.314462618;
    /** Where the bubble search looks (Pa), and how close it stops. */
    private static final double LOWEST_BUBBLE = 100, HIGHEST_BUBBLE = 2e7, BUBBLE_RATIO = 1.0005;
    /** The vapour volume share a stored liquid is judged at: as much vapour as liquid, V/L = 1 ({@link #storagePressure}). */
    private static final double STORAGE_SHARE = .5;
    /** A floating roof stores a liquid whose {@link #storagePressure} is at most this (Pa); a sphere above ({@link #roofStores}). */
    public static final double ROOF_STORAGE = 76600;
    /** A trace of vapour by mole counts as boiling. */
    private static final double BOILING = 1e-7;
    /** How close a stream comes to its enthalpy, as a share of its n R T. */
    private static final double ENTHALPY_SHARE = 1e-7;
    /** The walk from the guess to a bracket (K): its first and longest steps, and how far past the line's answer it goes. */
    private static final double FIRST_STEP = 8, LONGEST_STEP = 256, PAST_THE_LINE = 1.2;
    /** A bracket this narrow (K) holds a step of H(T), and the engine's answer on that step stands this close to it. */
    private static final double STEP_WIDTH = 1e-7, ON_THE_STEP = 1e-3;

    private final FluidThermodynamics model;
    private final MaterialCatalog catalog;
    private final String packageId;
    private final Runnable checkpoint;

    public FlowThermo(FluidThermodynamics model, MaterialCatalog catalog, String packageId, Runnable checkpoint) {
        this.model = model;
        this.catalog = catalog;
        this.packageId = packageId;
        this.checkpoint = checkpoint;
    }

    public FluidThermodynamics model() {
        return model;
    }

    public MaterialCatalog catalog() {
        return catalog;
    }

    /** The sheet's package: the network package, or in a run its view of the sheet's compounds, under the same id. */
    public String packageId() {
        return packageId;
    }

    public Runnable checkpoint() {
        return checkpoint;
    }

    public List<String> axis() {
        return model.components();
    }

    /** Where {@code component} stands on the axis, by its id or the package's alias of it, or -1 if the package has it no longer. */
    public int place(String component) {
        return axis().indexOf(catalog.requirePackage(packageId).canonicalId(component));
    }

    @Override public double molarMass(int c) {
        return model.molecularWeight(c);
    }

    /** Where water stands on the axis: last, after the package's components. */
    public int water() {
        return model.componentCount() - 1;
    }

    /** Water's molar mass in the world's data, kg/mol. */
    public double waterMass() {
        return model.molecularWeight(water());
    }

    /** {@code moles} mol/s of water and nothing else, on the axis. */
    public double[] waterAlone(double moles) {
        double[] amounts = new double[model.componentCount()];
        amounts[water()] = moles;
        return amounts;
    }

    private FlowStream stream(FluidThermodynamics.State state, double[] amounts, @Nullable TagSet tags) {
        return new FlowStream(state.temperature(), state.pressure(), amounts, state.enthalpy(), state.mass(), state, tags);
    }

    /** The stream of {@code state}, which a law gave whole: a column's product stands in the phase the column gave it, which a flash at its boiling point need not find. */
    public FlowStream at(FluidThermodynamics.State state) {
        double[] amounts = state.vaporAmountsView().clone();
        for (int i = 0; i < amounts.length; i++) amounts[i] += state.liquidAmountsView()[i] + state.aqueousAmountsView()[i];
        return total(amounts) == 0 ? FlowStream.empty(amounts.length) : stream(state, amounts, null);
    }

    /**
     * The sheet's tag model (batch 2026-11-16-solute-reaction-system, WP8a): its model's, on the sheet's own compound list, built
     * once with the run's thermo ({@link FluidThermodynamics#tagModel}). A sheet whose feeds state no crude builds no tag set on it.
     */
    public TagModel tagModel() {
        return model.tagModel();
    }

    /** {@code stream}'s tags, or the default contents of its moles where it states none ({@link TagModel#defaults}); null for an empty stream. */
    public @Nullable TagSet tagsOrDefault(FlowStream stream) {
        if (stream.tags() != null) return stream.tags();
        return stream.empty() ? null : tagModel().defaults(stream.amountsView());
    }

    private static double total(double[] amounts) {
        return Arrays.stream(amounts).sum();
    }

    public FlowStream atTemperature(double temperature, double pressure, double[] amounts, SolidInventory solids) {
        return atTemperature(temperature, pressure, amounts, solids, null);
    }

    /** {@link #atTemperature(double, double, double[], SolidInventory)} carrying {@code tags} (WP8a), which ride as the solids do. */
    public FlowStream atTemperature(double temperature, double pressure, double[] amounts, SolidInventory solids, @Nullable TagSet tags) {
        if (total(amounts) == 0) return FlowStream.empty(amounts.length);
        return stream(flash(temperature, pressure, amounts, solids), amounts, tags);
    }

    private FluidThermodynamics.State flash(double temperature, double pressure, double[] amounts, SolidInventory solids) {
        return model.flashTP(temperature, pressure, amounts, checkpoint).withSolids(solids);
    }

    /** What the search along the TP flash holds still: the target, how close it counts, and what it flashes. */
    private record Search(double pressure, double enthalpy, double[] amounts, SolidInventory solids, double close) {
        double gap(FluidThermodynamics.State state) {
            return state.enthalpy() - enthalpy;
        }

        boolean found(FluidThermodynamics.State state) {
            return Math.abs(gap(state)) <= close;
        }
    }

    @Override public FlowStream atEnthalpy(double pressure, double enthalpy, double[] amounts, double temperatureGuess, SolidInventory solids) {
        return atEnthalpy(pressure, enthalpy, amounts, temperatureGuess, solids, null);
    }

    /** {@link #atEnthalpy(double, double, double[], double, SolidInventory)} carrying {@code tags} (WP8a), which ride as the solids do. */
    public FlowStream atEnthalpy(double pressure, double enthalpy, double[] amounts, double temperatureGuess, SolidInventory solids, @Nullable TagSet tags) {
        if (total(amounts) == 0) return FlowStream.empty(amounts.length);
        var search = new Search(pressure, enthalpy, amounts, solids, ENTHALPY_SHARE * total(amounts) * GAS_CONSTANT * temperatureGuess);
        try {
            return stream(found(search, flash(temperatureGuess, pressure, amounts, solids)), amounts, tags);
        } catch (CancellationException | FlowsheetFailure ended) {
            throw ended;
        } catch (RuntimeException noAnswer) {
            return stream(engine(search, temperatureGuess), amounts, tags);
        }
    }

    /** Walks out from {@code near} until a flash lands on the target's other side; each step is at least twice the last. */
    private FluidThermodynamics.State found(Search search, FluidThermodynamics.State near) {
        if (search.found(near)) return near;
        double step = search.gap(near) < 0 ? FIRST_STEP : -FIRST_STEP;
        while (true) {
            double temperature = near.temperature() + step;
            if (!NumericalBox.contains(temperature, search.pressure)) throw new FlowsheetFailure("thermo.no_state");
            var far = flash(temperature, search.pressure, search.amounts, search.solids);
            if (search.found(far)) return far;
            if (search.gap(far) * search.gap(near) < 0) return step > 0 ? between(search, near, far) : between(search, far, near);
            double line = search.gap(far) * step / (search.gap(near) - search.gap(far));
            step = Math.copySign(Math.min(LONGEST_STEP, Math.max(2 * Math.abs(step), PAST_THE_LINE * Math.abs(line))), step);
            near = far;
        }
    }

    /** The answer between two flashes: the line and the middle by turns, so a kink costs little and a step ends. */
    private FluidThermodynamics.State between(Search search, FluidThermodynamics.State low, FluidThermodynamics.State high) {
        boolean line = true;
        while (high.temperature() - low.temperature() > STEP_WIDTH) {
            double share = line ? -search.gap(low) / (search.gap(high) - search.gap(low)) : .5;
            var trial = flash(low.temperature() + share * (high.temperature() - low.temperature()), search.pressure, search.amounts, search.solids);
            if (search.found(trial)) return trial;
            if (search.gap(trial) < 0) low = trial;
            else high = trial;
            line = !line;
        }
        var answer = engine(search, low.temperature());
        if (Math.abs(answer.temperature() - low.temperature()) > ON_THE_STEP) throw new FlowsheetFailure("thermo.no_state");
        return answer;
    }

    /**
     * The engine's PH, for what the search cannot reach: no TP state holds the target where H(T) steps, as a pure component
     * boils, and a trial the flash cannot answer is a rejected step, as a gas of steam over a heavy cut, whose hydrocarbon
     * pressure of 1e-6 Pa it cannot close. Its answer must hold the enthalpy.
     */
    private FluidThermodynamics.State engine(Search search, double temperature) {
        double fluid = search.enthalpy - search.solids.moments().enthalpy(temperature, search.pressure);
        var split = model.equilibriumPH(temperature, search.pressure, fluid, search.amounts, checkpoint);
        if (split == null) throw new FlowsheetFailure("thermo.no_state");
        var answer = split.withSolids(search.solids);
        if (!search.found(answer)) throw new FlowsheetFailure("thermo.no_state");
        return answer;
    }

    /** {@code stream} with {@code watts} more heat, at {@code pressure}; its moles, solids and tags unchanged. */
    public FlowStream heated(FlowStream stream, double watts, double pressure) {
        return atEnthalpy(pressure, stream.enthalpy() + watts, stream.amountsView(), stream.temperature(), stream.solids(), stream.tags());
    }

    /** {@code stream}'s moles, solids and tags at {@code temperature} and {@code pressure}. */
    public FlowStream atTemperature(FlowStream stream, double temperature, double pressure) {
        return atTemperature(temperature, pressure, stream.amountsView(), stream.solids(), stream.tags());
    }

    /** The pressure at which {@code amounts} at {@code temperature} starts to boil (Pa): a bisection on the world's flash. */
    public double bubblePressure(double temperature, double[] amounts) {
        double low = LOWEST_BUBBLE, high = HIGHEST_BUBBLE;
        while (high / low > BUBBLE_RATIO) {
            double middle = Math.sqrt(low * high);
            if (boils(temperature, middle, amounts)) low = middle;
            else high = middle;
        }
        return high;
    }

    /**
     * p_v of a liquid stream (Pa), as the world's pump suction limit reads it ({@link ReleasePressure}): the bubble pressure of
     * {@code amounts} without the compounds above their critical temperature, searched up to the stream's {@code pressure}.
     * Positive infinity where there is none: nothing condensable, or no boiling down to the search's floor. The world gives one
     * dense fluid none; this reads no state, so a dense mixture whose heavier compounds stay below their critical temperature
     * keeps their bubble pressure here (S4b: knowing the stream dense would cost a flash this does not make).
     */
    public double vapourPressure(double temperature, double pressure, double[] amounts) {
        double[] condensable = amounts.clone();
        if ((ReleasePressure.leaveOutGases(model, temperature, condensable) & ReleasePressure.LEFT) == 0) return Double.POSITIVE_INFINITY;
        return release(temperature, condensable, at -> 0, pressure);
    }

    /**
     * The clean zone's edge E of a stream (Pa), the world's ({@link ReleasePressure}): the lowest pressure at which {@code amounts}
     * hold at most the clean share of vapour by volume; the stream's {@code pressure} where it holds more there; positive
     * infinity where there is none.
     */
    public double zoneEdge(double temperature, double pressure, double[] amounts) {
        return release(temperature, amounts, GasEntrainment::cleanShare, pressure);
    }

    /**
     * What a stored liquid's vapour pushes with (Pa; W3B_NETWORK_PLAN.md section 44): the pressure at which {@code amounts} hold
     * as much vapour as liquid by volume (V/L = 1). A trace of dissolved gas raises a liquid's bubble pressure to the pressure it
     * came from and this hardly at all; a liquid that boils as a whole reads its bubble pressure. Positive infinity where the
     * search finds none (a dead oil that holds less vapour at the floor; a top trial with no state).
     */
    public double storagePressure(double temperature, double[] amounts) {
        return release(temperature, amounts, at -> STORAGE_SHARE, HIGHEST_BUBBLE);
    }

    /** Whether a floating roof stores {@code amounts} at {@code temperature}: {@link #storagePressure} at most {@link #ROOF_STORAGE}. */
    public boolean roofStores(double temperature, double[] amounts) {
        return storagePressure(temperature, amounts) <= ROOF_STORAGE;
    }

    /** {@link ReleasePressure#lowest} on this sheet's trial, from the bubble search's floor to {@code top}, as close as it stops. */
    private double release(double temperature, double[] amounts, DoubleUnaryOperator share, double top) {
        return ReleasePressure.lowest(pressure -> releaseShare(temperature, pressure, amounts), share, LOWEST_BUBBLE, top, BUBBLE_RATIO - 1);
    }

    /**
     * The sheet's trial: the vapour volume share of the world's TP flash of {@code amounts} ({@link ReleasePressure#vapourVolumeShare}).
     * A sheet stream stands at its temperature, so the trial keeps it, where the world's keeps the enthalpy of what its line
     * throttles: on drum liquids the two readings agree to 0.3 %. A state that is all vapour has boiled away, share 1: at one
     * temperature a pure liquid has no pressure at which it holds both phases, and with no such trial it would read no pressure.
     * A trial with no state says nothing. One dense fluid reads 0 in either slot ({@link ReleasePressure#vapourVolumeShare}):
     * at its own temperature it never flashes, so a dense stream has no edge and no bubble point on the sheet (S4b of batch
     * 2026-11-15-supercritical-fluids), where the world's isenthalpic trial can flash (carbon dioxide at 320 K and 15 MPa:
     * 6.52 MPa in the world, none here).
     */
    private double releaseShare(double temperature, double pressure, double[] amounts) {
        try {
            var state = model.flashTP(temperature, pressure, amounts, checkpoint);
            double share = ReleasePressure.vapourVolumeShare(state);
            return Double.isNaN(share) && state != null && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS) ? 1 : share;
        } catch (CancellationException stop) {
            throw stop;
        } catch (RuntimeException noState) {
            return Double.NaN;
        }
    }

    /** Whether {@code amounts} at {@code temperature} and {@code pressure} hold vapour. A trial with no state does not boil. */
    public boolean boils(double temperature, double pressure, double[] amounts) {
        try {
            var state = model.flashTP(temperature, pressure, amounts, checkpoint);
            return vapourAmount(state) > BOILING * total(amounts);
        } catch (CancellationException stop) {
            throw stop;
        } catch (RuntimeException noState) {
            return false;
        }
    }

    private static double vapourAmount(FluidThermodynamics.State state) {
        return Arrays.stream(state.vaporAmountsView()).sum();
    }

    /** Vapour's share of a stream's moles, 0 to 1. */
    public double vapourShare(FlowStream stream) {
        return stream.state() == null || stream.empty() ? 0 : vapourAmount(stream.state()) / stream.total();
    }

    /** The curve of a stream's amounts at {@code pressure}, across {@code low} to {@code high} K, with the world's films. */
    public HeatCurve curve(FlowStream stream, double pressure, double low, double high) {
        // The sheet's streams carry no contents: the default particle vector (WP5v).
        return HeatCurve.sample(model, stream.amountsView(), pressure, low, high, HeatCurve.Films.DEFAULT, model.defaultParticles(), checkpoint);
    }

    /**
     * {@code stream}'s phase {@code phase} ({@link FluidThermodynamics#GAS}, {@code OIL} or {@code WATER}) as a stream of its
     * own, with its share of the state's enthalpy, so the phases add up to the whole, even at a pure stream's boiling point,
     * where a flash could land on either side. The liquids carry the solids; with no liquid the gas does.
     */
    public FlowStream phase(FlowStream stream, int phase) {
        var state = stream.state();
        if (state == null) throw new IllegalArgumentException("A phase split needs a flash");
        double[] amounts = FluidThermodynamics.phaseMoles(state, phase);
        if (total(amounts) == 0) return FlowStream.empty(amounts.length);
        boolean carried = phase == FluidThermodynamics.GAS && !(state.condensedVolume() > 0);
        double share = carried ? 1 : FluidThermodynamics.phaseSolidShare(state, phase);
        double mass = model.phaseMass(state, phase), enthalpy = model.phaseSpecificEnthalpy(state, phase, null) * mass;
        var solids = share > 0 ? state.solids().scale(share) : SolidInventory.EMPTY;
        return atEnthalpy(stream.pressure(), carried ? enthalpy + state.solidMoments().enthalpy(state.temperature(), state.pressure()) : enthalpy, amounts, stream.temperature(), solids);
    }

    /** {@code stream}'s oil and free water as one stream, as they leave a kettle over its weir. */
    public FlowStream liquid(FlowStream stream) {
        var oil = phase(stream, FluidThermodynamics.OIL);
        var water = phase(stream, FluidThermodynamics.AQUEOUS);
        double[] amounts = oil.amounts();
        for (int i = 0; i < amounts.length; i++) amounts[i] += water.amountsView()[i];
        return atEnthalpy(stream.pressure(), oil.enthalpy() + water.enthalpy(), amounts, stream.temperature(), oil.solids().plus(water.solids()));
    }
}
