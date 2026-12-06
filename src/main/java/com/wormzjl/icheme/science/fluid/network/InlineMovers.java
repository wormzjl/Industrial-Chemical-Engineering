package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.machine.InlineMachines;

/**
 * The network's side of the in-line machines (codebase review M-14, section 3.5): an in-line pump's or compressor's
 * {@link FlowControl.Machine} from its bore, and the shaft power and draw a mover's driver pays. The fixed ratings and the
 * motor's draw are {@link InlineMachines}' (science/machine), which reads no network type.
 */
public final class InlineMovers {
    private InlineMovers() {}

    /** The in-line machine of {@code bore} m: {@link InlineMachines#law} at its inlet flow, at most the movers' largest flow. */
    public static FlowControl.Machine design(double bore, boolean liquid) {
        double flow = Math.min(FlowControl.Mover.MAXIMUM_VOLUME_FLOW, InlineMachines.inletFlow(bore, liquid));
        return new FlowControl.Machine(InlineMachines.law(flow, liquid), 1, true);
    }

    /** A mover's rated electric draw, W: {@link InlineMachines#electricPower} of its {@link #ratedShaftPower}. */
    public static double ratedDraw(FlowControl.Mover mover) {
        return InlineMachines.electricPower(ratedShaftPower(mover));
    }

    /**
     * The shaft power, W, the driver of {@code mover} gives it at mass flow {@code massFlow} (kg/s) across {@code head} (Pa),
     * on a suction of {@code density} (kg/m³) and {@code pressure} (Pa), at the heat capacity ratio {@code kappa} and the wet
     * efficiency share {@code wetShare} the solve reads ({@code PassiveStepSolver.suctionKappa} and {@code wetShare}; code base
     * review M-01, owner decisions A2 and B1):
     * <ul>
     * <li>a machine: its law's shaft power at the suction volume flow and its speed, over {@code wetShare}. A gas machine's
     * recycle flow is in it: the recycle's heat, which the fluid does not get, is a stated loss;</li>
     * <li>a set-flow pump: its ideal work over {@link InlineMachines#SET_FLOW_PUMP_EFFICIENCY};</li>
     * <li>any other mover: its power (a set-flow compressor's is over its efficiency already; an ejector's is zero).</li>
     * </ul>
     * Nothing at no density or a stopped machine. The motor's and the drive's losses come after it
     * ({@link InlineMachines#electricPower}, the train's motor).
     */
    public static double shaftPower(FlowControl.Mover mover, double massFlow, double head, double density, double pressure, double kappa, double wetShare) {
        if (!(density > 0)) return 0;
        double flow = Math.max(0, massFlow);
        return switch (mover) {
            case FlowControl.Machine m -> m.speed() > 0 ? m.law().shaftPower(flow / density, m.speed(), density, pressure, kappa) / wetShare : 0;
            case FlowControl.Pump p -> p.power(flow, head, density, pressure, kappa) / InlineMachines.SET_FLOW_PUMP_EFFICIENCY;
            default -> mover.power(flow, head, density, pressure, kappa);
        };
    }

    /** The design liquid a rating is made on, kg/m³: water. A set-flow pump's rise limit is set for it ({@link FlowControl.Pump#riseLimit}). */
    public static final double DESIGN_LIQUID_DENSITY = 1000;

    /**
     * A mover's rated shaft power, W, a design figure shown before any slice exists ({@link #ratedDraw}): a machine's law at
     * its rated flow and full speed, another mover's {@link #shaftPower} at its set flow and its rise limit, on the design
     * fluids: water at {@link #DESIGN_LIQUID_DENSITY}, or dry air at 1 bar and 300 K, whose heat capacity ratio is 1.4 (no
     * wet share).
     */
    public static double ratedShaftPower(FlowControl.Mover mover) {
        return rated(mover, mover.liquid() ? DESIGN_LIQUID_DENSITY : mover instanceof FlowControl.Machine ? 100000 / (287.05 * 300) : 1.161);
    }

    /**
     * A liquid mover's rated shaft power, W, on the liquid it pumps, of density {@code density} kg/m³ (a held column pump
     * books it, W5 of batch 2026-11-10-column-failure-modes; owner decision D5 of the Codex GUI/runtime review): its rating
     * read on that liquid, at the same rated point, flow and head. A centrifugal pump's {@code P_r = ρ g Q_r H_r / η} scales
     * with the density ({@link com.wormzjl.icheme.science.machine.CentrifugalPump#ratedShaftPower}), {@code ρ / 1000} of its
     * figure on water, as a set-flow pump's head on what it is fed does. With no density (NaN, none yet) or for a gas mover:
     * {@link #ratedShaftPower(FlowControl.Mover)}, on the design fluid.
     */
    public static double ratedShaftPower(FlowControl.Mover mover, double density) {
        return mover.liquid() && density > 0 ? rated(mover, density) : ratedShaftPower(mover);
    }

    /** The rated point's shaft power on fluid of density {@code rho}, kg/m³, at 1 bar and a heat capacity ratio of 1.4. */
    private static double rated(FlowControl.Mover mover, double rho) {
        if (mover instanceof FlowControl.Machine machine) return machine.law().shaftPower(machine.law().ratedFlow(), 1, rho, 100000, 1.4);
        return shaftPower(mover, mover.requestedVolumeFlow() * rho, mover.riseLimit(rho, 100000, DESIGN_LIQUID_DENSITY, 1.4), rho, 100000, 1.4, 1);
    }
}
