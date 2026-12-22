package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.InlineMovers;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.machine.InlineMachines;
import com.wormzjl.icheme.science.machine.VacuumPump;
import java.util.Objects;

/**
 * A running column's members' power over the world's electric stores and shaft trains (W5 of batch
 * 2026-11-10-column-failure-modes, {@code MEMBER_POWER_NOTE.md}): a held member books at the column's cycle what its island's
 * commit would have booked, and the store or train says whether it has power for the next cycle. On the server thread.
 */
public final class ColumnPower implements ColumnOperation.Power {
    private final WorldTopologyLedger topology;
    private final ElectricStores electric;
    private final ShaftTrains shafts;

    public ColumnPower(WorldTopologyLedger topology, ElectricStores electric, ShaftTrains shafts) {
        this.topology = Objects.requireNonNull(topology);
        this.electric = Objects.requireNonNull(electric);
        this.shafts = Objects.requireNonNull(shafts);
    }

    @Override
    public boolean needed() {
        return electric.settings().needPower();
    }

    @Override
    public double surface(long side) {
        var r = topology.active().get(side);
        return r == null || r.device().heat() == null ? 0 : r.device().heat().area();
    }

    @Override
    public boolean fans(long side, double fans, long tick) {
        var r = topology.active().get(side);
        if (r == null || r.device().heat() == null) return true;
        return electric.member(side, ElectricStores.fanDraw(r.device().heat(), fans), tick);
    }

    @Override
    public boolean pump(long mover, double share, double volumeFlow, double density, long tick) {
        var r = topology.active().get(mover);
        // A steam ejector has no shaft: its motive steam is the column's own inlet.
        if (r == null || !(r.device().control() instanceof FlowControl.Mover m) || m instanceof FlowControl.Ejector) return true;
        // A held casing has no slice of its own: its column books its rated shaft power at the share it runs, read on the
        // liquid it pumps (owner decision D5 of the Codex GUI/runtime review: rho g Q_r H_r / eta at the rated head and flow,
        // InlineMovers.ratedShaftPower, through the shaft power function every driver's charge reads); with no density yet
        // (NaN, no inspection), on the design water.
        // A vacuum pump turns at its speed whatever the column feeds: the largest power on its curve, what its motor is sized for.
        double shaft = m instanceof FlowControl.Machine gas && gas.law() instanceof VacuumPump vacuum ? vacuum.maximumShaftPower()
                : InlineMovers.ratedShaftPower(m, density) * Math.max(0, share);
        // A casing books on its train, whose motor draws from its own store; an in-line pump draws through its integral motor.
        if (shafts.unitOf(mover)) {
            double flow = volumeFlow;
            // A restored column can book power before it has a new inspection: no loop estimate to share among its casings
            // (ColumnOperation.pumps). Each casing then takes its own rated flow at that load.
            if ((!Double.isFinite(flow) || flow < 0) && m instanceof FlowControl.Machine machine
                    && machine.law() instanceof CentrifugalPump pump) flow = pump.ratedFlow() * Math.max(0, share);
            return shafts.held(mover, shaft, flow);
        }
        return electric.member(mover, InlineMachines.electricPower(shaft), tick);
    }

    /**
     * The first of {@code members}' pumps that has no driver at all, by name ({@code reflux pump}, {@code pumparound N pump}, {@code vacuum pump}, ...),
     * or null: a casing whose train has no driver (W5, step 4). An in-line pump carries its own motor.
     */
    public String undriven(ColumnUnit.Members members) {
        for (long p : members.reflux()) if (undriven(p)) return "reflux pump";
        for (int j = 0; j < members.pumparounds().size(); j++)
            for (long p : members.pumparound(j)) if (undriven(p)) return "pumparound " + (j + 1) + " pump";
        for (var product : members.products())
            for (long p : product.movers()) if (undriven(p)) return name(product);
        return null;
    }

    private static String name(ColumnUnit.ProductPump pump) {
        return switch (pump.port()) {
            case OFF_GAS -> "vacuum pump";
            case SOUR_WATER -> "water pump";
            case DRAW -> "side draw " + (pump.index() + 1) + " pump";
            default -> "bottoms pump";
        };
    }

    private boolean undriven(long mover) {
        return shafts.unitOf(mover) && shafts.driverOf(mover) == null;
    }
}
