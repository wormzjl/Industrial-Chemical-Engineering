package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

/**
 * What a worker's table states of a unit's one mixed holdup (batch 2026-12-25-amine-absorption, out of {@link DesalterTable}): its state at a pressure
 * and its internal energy, and the numbers a cycle's arithmetic reads on the server thread. Shared by the desalter's table and the storage tank's
 * ({@link StorageTable}). Pure, as they are.
 */
public final class HoldupTable {
    private HoldupTable() {
    }

    /** The (P, U) state is settled when the internal energy it states is within this share of the scale (|U| + P V + 1 J). */
    static final double SETTLED = 1e-12;
    /** The PH flashes the (P, U) state may take before the table is refused. */
    static final int PASSES = 12;

    /**
     * The phases of a holdup. {@code share}, {@code enthalpy} (J/mol) and {@code volume} (m³/mol) are indexed by phase
     * ({@link FluidThermodynamics#GAS}, {@link FluidThermodynamics#OIL}, {@link FluidThermodynamics#AQUEOUS}) then by
     * component: the share of the component in the phase, its price (the phase's enthalpy per kg times the molar mass, a column
     * solve's pricing, C2: exact at the table's composition) and its volume per mole (the phase's volume per kg times the
     * molar mass). A phase the state does not hold has zero rows. {@code density}: each phase's own, kg/m³, 0 where not held.
     */
    public record Phases(double[][] share, double[][] enthalpy, double[][] volume, double[] density) {
    }

    /** The phases of {@code fluid}, {@code moles} on {@code model}'s list. */
    static Phases phases(FluidThermodynamics model, FluidThermodynamics.State fluid, double[] moles) {
        int n = moles.length;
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
        return new Phases(share, enthalpy, volume, density);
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
    static final class Unsettled extends Exception {
        Unsettled() { super(null, null, false, false); }
    }

    /**
     * The fluid of {@code moles} at {@code p} Pa whose internal energy, with the {@code solids}' at its temperature, is {@code u} J, from a guess of {@code t} K:
     * PH flashes on the fluid's enthalpy, moved each pass by the secant of the energy's residual (the first pass by the
     * residual alone: dU/dH is 1 less the pressure's share of the expansion and plus the solids' share of the heat
     * capacity, both small). Null where a flash is not found.
     */
    static FluidThermodynamics.State atEnergy(FluidThermodynamics model, double[] moles, double u, SolidInventory solids, double p, double t, Runnable checkpoint) throws Unsettled {
        var moments = solids.moments();
        double h = u - moments.internalEnergy(t), lastH = Double.NaN, lastResidual = Double.NaN;
        for (int pass = 0; pass < PASSES; pass++) {
            var fluid = model.equilibriumPH(t, p, h, moles.clone(), checkpoint);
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
