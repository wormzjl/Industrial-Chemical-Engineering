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
}
