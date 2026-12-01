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
