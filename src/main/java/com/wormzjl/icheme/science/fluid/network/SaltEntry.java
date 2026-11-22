package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.Desalting;

/**
 * The salt law at entry at a vessel (batch 2026-11-16-solute-reaction-system, WP6 P3b; plan 8.1): its inputs read from the
 * vessel's last committed state and the last interval's links ({@link #plan}), and what the tag pass did with it over that
 * interval ({@link #reading}), for the desalter's page and the simulator's unit. The law itself is
 * {@link Desalting#removal}; the brine drop's speed is the separator's own {@link Separation#settling}.
 *
 * <ul>
 * <li>A vessel is a reservoir with a geometry, not fixed, not open, no kettle, pot or tower basin, whose committed state
 * holds an oil phase.</li>
 * <li>{@code W}: the aqueous phase's water over the oil phase's mass (its water left out) of every link into the vessel over
 * the interval; {@code Q}: the oil phase's volume that left the vessel over the interval per second (what entered where
 * nothing left).</li>
 * <li>The oil's viscosity (with the vessel's particles) and density at the committed state; the water's density there, or
 * the entering free water's where the vessel holds none yet; the oil layer's plan area at its mid-height, as the
 * separator's ({@link Separation#numbers}).</li>
 * </ul>
 */
public final class SaltEntry {
    private SaltEntry() {
    }

    /**
     * What the law did at a vessel over an interval, kg: the {@code salt} and {@code hydrolysable_chloride} that entered on the
     * oil carriers, what of each left the oil for the water, the wash water ratio {@code W}, and the moles of each carrier the
     * same links moved in (index by carrier, the water's left 0; empty for {@link #NONE}): the oil a page states the salt on
     * ({@code StockContents.oilKg}).
     */
    public record Reading(double saltIn, double saltRemoved, double hydrolysableIn, double hydrolysableRemoved, double wash, double[] oilIn) {
        public static final Reading NONE = new Reading(0, 0, 0, 0, 0, new double[0]);
    }

    /**
     * The removal at vessel {@code node} (index {@code at} in {@code last}'s graph, whose committed state it is) from the last
     * interval {@code last}, its brine drop {@code drops.apply(mu).brine()} at the oil's carrier viscosity {@code mu} in that
     * state; null where it is no vessel, holds no oil, or nothing moved.
     */
    public static Desalting.Removal plan(FluidThermodynamics model, PassiveIntervalSolver.Result last, int at, java.util.function.DoubleFunction<Separation.Drops> drops) {
        if (last == null || !(last.advancedSeconds() > 0)) return null;
        var graph = last.graph(); var node = graph.reservoirs().get(at);
        var inventory = node.inventory(); var state = node.state();
        if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || node.fixed() || inventory.geometry() == null || inventory.open() || inventory.pool() != null || inventory.tower() != null) return null;
        if (!FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return null;
        var mw = model.molecularWeights(); int water = mw.length - 1;
        double oilIn = 0, freeIn = 0, oilOut = 0, oilVolumeIn = 0, freeVolumeIn = 0;
        var transfers = transfers(last);
        for (var pipe : graph.pipes()) {
            var moved = transfers.get(pipe.id());
            if (moved == null) continue;
            for (int d = 0; d < 2; d++) {
                var stream = d == 0 ? moved.forward() : moved.reverse();
                int from = d == 0 ? pipe.first() : pipe.second(), to = d == 0 ? pipe.second() : pipe.first();
                if (from == at && to != at) oilOut += stream.phaseVolumes()[0];
                if (to != at || from == at) continue;
                var rows = stream.phaseMoles();
                for (int c = 0; c < water; c++) oilIn += rows[0][c] * mw[c];
                freeIn += rows[1][water] * mw[water];
                oilVolumeIn += stream.phaseVolumes()[0]; freeVolumeIn += stream.phaseVolumes()[1];
            }
        }
        if (!(oilIn > 0)) return null;
        double seconds = last.advancedSeconds(), flow = (oilOut > 0 ? oilOut : oilVolumeIn) / seconds;
        double oilDensity = PortStreams.phaseDensity(model, state, FluidThermodynamics.OIL);
        boolean wet = FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS);
        double waterDensity = wet ? PortStreams.phaseDensity(model, state, FluidThermodynamics.AQUEOUS) : freeVolumeIn > 0 ? freeIn / freeVolumeIn : 0;
        double wash = freeIn / oilIn;
        if (!(waterDensity > 0)) return Desalting.removal(0, 0, flow, wash);
        double viscosity = model.phaseCarrierViscosity(state, FluidThermodynamics.OIL, new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace(),
                model.particles(inventory.tags(), inventory.moles()));
        // The oil layer's plan area at its mid-height (Separation.numbers' form), the water below where it is the heavier.
        var geometry = inventory.geometry();
        double oilVolume = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL), waterVolume = wet ? FluidThermodynamics.phaseVolume(state, FluidThermodynamics.AQUEOUS) : 0;
        boolean heavyWater = waterDensity >= oilDensity;
        double lower = heavyWater ? waterVolume : oilVolume, split = geometry.heightAt(lower), top = geometry.heightAt(waterVolume + oilVolume);
        double area = heavyWater ? geometry.planArea((Math.max(split, 0) + Math.max(top, 0)) / 2) : geometry.planArea((-geometry.bootDepth() + split) / 2);
        double speed = Separation.settling(drops.apply(viscosity).brine(), waterDensity - oilDensity, viscosity, oilDensity);
        return Desalting.removal(speed, area, flow, wash);
    }

    /** The last interval's pipe transfers by pipe id. */
    private static java.util.Map<Long, PipeTransfer> transfers(PassiveIntervalSolver.Result last) {
        var out = new java.util.HashMap<Long, PipeTransfer>();
        for (var t : last.pipeTransfers()) out.putIfAbsent(t.pipeId(), t);
        return out;
    }

    /**
     * What the law did at vessel {@code vessel} over the interval {@code last} under {@code plan}: per link into it, the two
     * tags' kg on the oil carriers it moved (the donor's end amount over its liquid moles of the carrier, times the liquid
     * moles moved: the tag pass's own upwind flux), and of it the plan's share where the vessel ends with free water.
     * {@link Reading#NONE} where the plan has no entry there.
     */
    public static Reading reading(FluidThermodynamics model, PassiveIntervalSolver.Result last, TagPlan plan, long vessel) {
        var entry = plan == null ? null : plan.entry(vessel);
        if (entry == null || last == null) return Reading.NONE;
        var graph = last.graph(); var axis = model.tagModel();
        int at = -1;
        for (int i = 0; i < graph.reservoirs().size(); i++) if (graph.reservoirs().get(i).id() == vessel) at = i;
        if (at < 0) return Reading.NONE;
        int salt = axis.indexOf("salt"), hydrolysable = axis.indexOf("hydrolysable_chloride"), water = model.molecularWeights().length - 1;
        var end = graph.reservoirs().get(at).state(); int aqueous = end.slot(FluidThermodynamics.AQUEOUS);
        boolean free = aqueous >= 0 && end.amountsView(aqueous)[water] > 0;
        double saltIn = 0, hydIn = 0;
        var oilIn = new double[water + 1];
        var transfers = transfers(last);
        for (var pipe : graph.pipes()) {
            var moved = transfers.get(pipe.id());
            if (moved == null) continue;
            for (int d = 0; d < 2; d++) {
                int from = d == 0 ? pipe.first() : pipe.second(), to = d == 0 ? pipe.second() : pipe.first();
                if (to != at || from == at) continue;
                var donor = graph.reservoirs().get(from); var tags = donor.inventory().tags();
                if (tags == null) tags = axis.defaults(donor.inventory().moles());
                var state = donor.state(); var rows = (d == 0 ? moved.forward() : moved.reverse()).phaseMoles();
                int oil = state.slot(FluidThermodynamics.OIL), aq = state.slot(FluidThermodynamics.AQUEOUS);
                var total = state.totals(); var moles = donor.inventory().moles();
                for (int c = 0; c < water; c++) {
                    if (!(total[c] > 0)) continue;
                    double liquid = moles[c] * (((oil < 0 ? 0 : state.amountsView(oil)[c]) + (aq < 0 ? 0 : state.amountsView(aq)[c])) / total[c]);
                    double share = liquid > 0 ? (rows[0][c] + rows[1][c]) / liquid : 0;
                    oilIn[c] += rows[0][c] + rows[1][c];
                    if (salt >= 0) saltIn += tags.get(salt, c) * share;
                    if (hydrolysable >= 0) hydIn += tags.get(hydrolysable, c) * share;
                }
            }
        }
        double xs = free ? entry.salt() : 0, xh = free ? entry.hydrolysable() : 0;
        return new Reading(saltIn, xs * saltIn, hydIn, xh * hydIn, entry.wash(), oilIn);
    }
}
