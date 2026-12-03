package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PortPlan;

import java.util.UUID;

/**
 * Which devices may host a controller of their own (batch 2026-12-01-control-system, brief 7, package 4 part 1): one rule for
 * the server ({@link ControlHosts#hostsController}) and the valve's screen (its Control and Program tabs). No Minecraft class.
 */
public final class BuiltInHosts {
    private BuiltInHosts() {}

    /**
     * Whether a valve of {@code source} on sensor {@code sensor} may host one: an automated shutoff valve, or a control valve
     * no equipment works ({@link ValveSignal#exempt}); never a column's (its sensor {@link PortPlan#COLUMN_SENSOR}).
     */
    public static boolean valve(FlowControl.ValveSource source, UUID sensor) {
        if (source == null || PortPlan.COLUMN_SENSOR.equals(sensor)) return false;
        return source == FlowControl.ValveSource.ON_OFF || !ValveSignal.worked(source);
    }

    /**
     * Whether a heat side {@code heat} has an actuator a controller may work (brief 9, owner decision of 2026-12-02): a kettle's
     * tubes (their bypass), an air cooler (its fans and louvers), and an exchanger's side only where its bypass is fitted (the
     * two valves of its Thermal trim; an exchanger passes no part of a stream round its cells otherwise). Never a fired
     * heater's coil, a kettle's shell or an exchanger's other side. Null: none.
     */
    public static boolean heat(com.wormzjl.icheme.runtime.fluid.HeatUnit heat) {
        return heat != null && heat.controllable() && (!heat.physicalBypassOnly() || heat.fittedBypass());
    }

    /**
     * Whether a mover {@code control} may host one (brief 9): an in-line pump ({@link FlowControl.Pump}) or an in-line
     * compressor ({@link FlowControl.Compressor} with no ports of its own, {@code ported} false); never a casing's machine, a
     * constructed frame or an ejector, nor a mover that is a shaft unit's ({@code shaftUnit}: its drive's handles act there).
     */
    public static boolean mover(Object control, boolean ported, boolean shaftUnit) {
        if (shaftUnit) return false;
        return control instanceof FlowControl.Pump || control instanceof FlowControl.Compressor && !ported;
    }

    /**
     * Whether a shaft unit of {@code kind} may host one (brief 8): a motor, a creative motor, a steam turbine, a combustion
     * engine, a gas turbine and a generator; never a shaft, a gearbox, a casing or a Create coupling (no handles of its own).
     */
    public static boolean drive(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind kind) {
        return switch (kind) {
            case MOTOR, CREATIVE_MOTOR, STEAM_TURBINE, COMBUSTION_ENGINE, GAS_TURBINE, GENERATOR -> true;
            case SHAFT, GEARBOX, CASING, CREATE_COUPLING -> false;
        };
    }
}
