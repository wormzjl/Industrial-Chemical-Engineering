package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.solute.Desalting;
import com.wormzjl.icheme.science.solute.TagSet;

import java.util.Objects;

/**
 * A desalter unit's table (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md} section 3.2): the one property
 * call of a unit cycle, made on a worker. It states the vessel's contents at the unit's pressure and their own internal
 * energy, and the numbers the cycle's arithmetic reads on the server thread:
 *
 * <ul>
 * <li>per phase (gas, oil, aqueous) and component, the share of the component in the phase, its price (the phase's
 *     enthalpy per kg times the molar mass, a column solve's pricing, C2: exact at the table's composition) and its
 *     volume per mole (the phase's volume per kg times the molar mass);</li>
 * <li>the field's power ({@link DesalterField#power} where the store is powered and the contents hold no gas,
 *     {@link DesalterField#holds}) and the drops it leaves ({@link DesalterField#field} at the oil's carrier viscosity,
 *     {@link Separation#NO_FIELD} without it): {@code Separators}' rule;</li>
 * <li>the carry-over, {@link Separation#of} on the contents' two layers ({@link Separation#layer}) with the cycle's
 *     flows: the separators' law;</li>
 * <li>the salt at entry, {@link Desalting#removal} on the oil layer's settling number for the brine drop
 *     ({@link Separation#numbers}' first, as the sheet's desalter takes it), its flow the oil that left, or the oil that
 *     entered where none left ({@code SaltEntry.plan}'s rule); none where no oil entered or the contents hold no oil or no
 *     free water.</li>
 * </ul>
 *
 * Pure: no world, no network state, no Minecraft type. The model is the one the contents are on, their own compound list
 * (the caller's view of the world model, {@link FluidThermodynamics#on}).
 */
public final class DesalterTable {
    private DesalterTable() {
    }

    /** The (P, U) state is settled when the internal energy it states is within this share of the scale (|U| + P V + 1 J). */
    static final double SETTLED = 1e-12;
    /** The PH flashes the (P, U) state may take before the table is refused. */
    static final int PASSES = 12;

    /** Why a table was refused. */
    public static final String EMPTY = "empty", NO_FLASH = "no flash", UNSETTLED = "unsettled";

    /**
     * What a table is solved from: the contents (moles on the model's list, internal energy U on the network's datum, J,
     * inert solids, tags or null for their default contents), the unit's pressure, Pa, and a temperature to start from, K;
     * the vessel's geometry and its grids' plan area, m²; whether the field's store is powered; the last cycle's flows,
     * m³/s, of the oil and the water into and out of the vessel; and the wash water ratio W of what entered, kg/kg.
     */
    public record Job(double[] moles, double energy, SolidInventory solids, TagSet tags, double pressure, double temperatureGuess,
                      VesselGeometry geometry, double gridArea, boolean powered,
                      double oilIn, double oilOut, double waterIn, double waterOut, double wash) {
        public Job {
            moles = moles.clone();
            for (double n : moles) if (!(n >= 0) || Double.isInfinite(n)) throw new IllegalArgumentException("Invalid desalter contents");
            Objects.requireNonNull(solids);
            Objects.requireNonNull(geometry);
            if (!Double.isFinite(energy) || !(pressure > 0) || !Double.isFinite(pressure) || !(temperatureGuess > 0) || !Double.isFinite(temperatureGuess)
                    || !(gridArea >= 0) || !Double.isFinite(gridArea)) throw new IllegalArgumentException("Invalid desalter job");
            for (double q : new double[]{oilIn, oilOut, waterIn, waterOut, wash})
                if (!(q >= 0) || Double.isInfinite(q)) throw new IllegalArgumentException("Invalid desalter flow");
        }
        @Override public double[] moles() { return moles.clone(); }
    }

    /** A table's outcome: a {@link Table}, or {@link Refused}. */
    public sealed interface Outcome permits Table, Refused {
    }

    /** No table: the contents are empty, or their state was not found (a capability limit; the cycle keeps its last table). */
    public record Refused(String reason) implements Outcome {
        public Refused { Objects.requireNonNull(reason); }
    }

    /**
     * A solved table. {@code state}: the contents at the unit's pressure and their internal energy, solids included.
     * {@code share}, {@code enthalpy} (J/mol) and {@code volume} (m³/mol) are indexed by phase
     * ({@link FluidThermodynamics#GAS}, {@link FluidThermodynamics#OIL}, {@link FluidThermodynamics#AQUEOUS}) then by
     * component; a phase the state does not hold has zero rows. {@code density}: each phase's own density, kg/m³, 0 where
     * not held. {@code fieldPower}: W. {@code pH}: its free water's, NaN for none.
     */
    public record Table(FluidThermodynamics.State state, double[][] share, double[][] enthalpy, double[][] volume, double[] density,
                        Separation.Drops drops, double fieldPower, Separation.Carried carried, Desalting.Removal removal, double pH) implements Outcome {
        public Table {
            Objects.requireNonNull(state);
            Objects.requireNonNull(drops);
            Objects.requireNonNull(carried);
            Objects.requireNonNull(removal);
        }
        /** The contents' temperature, K. */
        public double temperature() { return state.temperature(); }
        /** The contents' pressure, Pa. */
        public double pressure() { return state.pressure(); }
    }

    /** The table of {@code job} on {@code model}, the contents' own list; {@code checkpoint} as for a flash. */
    public static Outcome solve(FluidThermodynamics model, Job job, Runnable checkpoint) {
        int n = model.componentCount();
        double[] moles = job.moles();
        if (moles.length != n) throw new IllegalArgumentException("A desalter job on another basis: " + moles.length + " of " + n);
        double total = 0;
        for (double x : moles) total += x;
        if (!(total > 0)) return new Refused(EMPTY);
        FluidThermodynamics.State fluid;
        try {
            fluid = atEnergy(model, job, checkpoint);
        } catch (Unsettled unsettled) {
            return new Refused(UNSETTLED);
        }
        if (fluid == null) return new Refused(NO_FLASH);

        // The phases: each component's share, its price and its volume per mole, by the phase's per-kg values.
        int[] phases = {FluidThermodynamics.GAS, FluidThermodynamics.OIL, FluidThermodynamics.AQUEOUS};
        double[][] share = new double[3][n], enthalpy = new double[3][n], volume = new double[3][n];
        double[] density = new double[3];
        double[] mw = model.molecularWeights();
        var prepared = model.prepare(fluid.temperature());
        for (int p : phases) {
            if (!FluidThermodynamics.holdsPhase(fluid, p)) continue;
            double[] held = FluidThermodynamics.phaseMoles(fluid, p);
            double mass = model.phaseMass(fluid, p);
            if (!(mass > 0)) continue;
            double specific = model.phaseSpecificEnthalpy(fluid, p, prepared), perKg = FluidThermodynamics.phaseVolume(fluid, p) / mass;
            density[p] = PortStreams.phaseDensity(model, fluid, p);
            for (int i = 0; i < n; i++) {
                if (moles[i] > 0) share[p][i] = held[i] / moles[i];
                enthalpy[p][i] = specific * mw[i];
                volume[p][i] = perKg * mw[i];
            }
        }

        // The layers, the field and its drops, the carry-over and the salt at entry: the separators' and the desalter's laws.
        var scratch = new MixtureViscosity.Workspace();
        double[] particles = model.particles(job.tags(), moles);
        var oil = Separation.layer(model, fluid, FluidThermodynamics.OIL, job.oilOut(), job.oilIn(), scratch, particles);
        var water = Separation.layer(model, fluid, FluidThermodynamics.AQUEOUS, job.waterOut(), job.waterIn(), scratch, particles);
        double power = job.powered() && DesalterField.holds(fluid) ? DesalterField.power(job.gridArea(), fluid.temperature()) : 0;
        var drops = power > 0 ? oil.held() ? DesalterField.field(oil.viscosity()) : Separation.FIELD : Separation.NO_FIELD;
        var carried = Separation.of(job.geometry(), drops, oil, water, true, 0, 0);
        var removal = Desalting.Removal.NONE;
        if (oil.held() && water.held() && job.oilIn() > 0) {
            var flowing = oil.outflow() > 0 ? oil : new Separation.Layer(oil.volume(), oil.density(), oil.viscosity(), oil.inflow(), oil.inflow());
            removal = Desalting.removal(Separation.numbers(job.geometry(), drops, flowing, water)[0], job.wash());
        }
        var state = job.solids().empty() ? fluid : fluid.withSolids(job.solids());
        return new Table(state, share, enthalpy, volume, density, drops, power, carried, removal, WaterReadings.of(state, moles, job.tags(), model));
    }

    /** The bisections the gas's share of the moles takes to its last bit. */
    private static final int HALVINGS = 60;

    /**
     * The share of each component of {@code moles} in each phase, by a table whose phases held the shares {@code share} of
     * {@code asked}: a cycle reads a table two cycles old, on contents that have moved since. A gas over a liquid keeps its
     * concentrations, not its share: each component's ratio between them (its K-value, from the table) holds, and the gas
     * they leave of {@code moles} is Rachford and Rice's root. So the gas a feed brings leaves with each cycle's draw and the
     * liquid keeps what it dissolves. Taken by its old share instead, the draw answered two cycles late: the gas came and
     * went over eight cycles, from none to twice its mean (measured, batch 2026-12-23-desalter-rest). The liquid's share
     * divides between oil and water as the table's; a table of one of the two alone states its shares.
     */
    public static double[][] split(double[][] share, double[] asked, double[] moles) {
        int n = moles.length, gas = FluidThermodynamics.GAS, oil = FluidThermodynamics.OIL, aq = FluidThermodynamics.AQUEOUS;
        double g = 0, l = 0;
        for (int w = 0; w < n; w++) {
            g += share[gas][w] * asked[w];
            l += (share[oil][w] + share[aq][w]) * asked[w];
        }
        if (!(g > 0) || !(l > 0)) return share;
        double[] excess = new double[n];
        for (int w = 0; w < n; w++) {
            double in = share[oil][w] + share[aq][w];
            excess[w] = (in > 0 ? Math.min(1e12, share[gas][w] / g / (in / l)) : 1e12) - 1;
        }
        double low = 0, high = 1;
        if (!(rachfordRice(moles, excess, 0) > 0)) high = 0;
        else if (!(rachfordRice(moles, excess, 1) < 0)) low = 1;
        else for (int k = 0; k < HALVINGS; k++) {
            double middle = .5 * (low + high);
            if (rachfordRice(moles, excess, middle) > 0) low = middle;
            else high = middle;
        }
        double vapour = .5 * (low + high);
        double[][] out = new double[3][n];
        for (int w = 0; w < n; w++) {
            double in = share[oil][w] + share[aq][w];
            out[gas][w] = vapour * (1 + excess[w]) / (1 + vapour * excess[w]);
            double left = 1 - out[gas][w];
            out[oil][w] = in > 0 ? left * (share[oil][w] / in) : left;
            out[aq][w] = in > 0 ? left * (share[aq][w] / in) : 0;
        }
        return out;
    }

    /** Rachford and Rice's sum at a gas share {@code v} of the moles, {@code excess} each component's K less one: it falls from above 0 to below 0 where both stand. */
    private static double rachfordRice(double[] moles, double[] excess, double v) {
        double sum = 0;
        for (int w = 0; w < moles.length; w++) if (moles[w] > 0) sum += moles[w] * excess[w] / (1 + v * excess[w]);
        return sum;
    }

    /** The PH flashes did not settle on the contents' internal energy within {@link #PASSES}. */
    private static final class Unsettled extends Exception {
        Unsettled() { super(null, null, false, false); }
    }

    /**
     * The contents' fluid at the job's pressure whose internal energy, with the solids' at its temperature, is the job's:
     * PH flashes on the fluid's enthalpy, moved each pass by the secant of the energy's residual (the first pass by the
     * residual alone: dU/dH is 1 less the pressure's share of the expansion and plus the solids' share of the heat
     * capacity, both small). Null where a flash is not found.
     */
    static FluidThermodynamics.State atEnergy(FluidThermodynamics model, Job job, Runnable checkpoint) throws Unsettled {
        double p = job.pressure(), u = job.energy(), t = job.temperatureGuess();
        var moments = job.solids().moments();
        double h = u - moments.internalEnergy(t), lastH = Double.NaN, lastResidual = Double.NaN;
        for (int pass = 0; pass < PASSES; pass++) {
            var fluid = model.equilibriumPH(t, p, h, job.moles(), checkpoint);
            if (fluid == null) return null;
            t = fluid.temperature();
            double residual = u - (fluid.internalEnergy() + moments.internalEnergy(t));
            if (Math.abs(residual) <= SETTLED * (Math.abs(u) + p * fluid.volume() + 1)) return fluid;
            double step = Double.isNaN(lastH) || residual == lastResidual ? residual : residual * (h - lastH) / (lastResidual - residual);
            lastH = h;
            lastResidual = residual;
            h += step;
        }
        throw new Unsettled();
    }
}
