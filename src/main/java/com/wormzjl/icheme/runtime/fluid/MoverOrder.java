package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;

/**
 * A controller's order to an in-line pump or compressor (control system brief 9): a slice input, as a valve's planned law is,
 * never saved. It goes when its controller stops, and the mover's own settings act again. {@code enabled} null keeps the
 * mover's own run; {@code flow}, NaN for none, its set volume flow, m3/s.
 */
public record MoverOrder(Boolean enabled, double flow) {
    public MoverOrder {
        if (Double.isInfinite(flow)) throw new IllegalArgumentException("Invalid mover order flow " + flow);
    }

    /**
     * A set flow inside what the mover's own page admits ({@code FluidNetwork.Controls}: 0 to
     * {@link FlowControl.Mover#MAXIMUM_VOLUME_FLOW}), m3/s.
     */
    public static double admitted(double flow) {
        return Math.clamp(flow, 0, FlowControl.Mover.MAXIMUM_VOLUME_FLOW);
    }

    /**
     * Mover control {@code own} (its registration's) with this order over it: an in-line pump's or compressor's run and set
     * flow where the order gives them, the flow within {@link #admitted}; any other control as it is.
     */
    public FlowControl over(FlowControl own) {
        return switch (own) {
            case FlowControl.Pump p -> new FlowControl.Pump(Double.isNaN(flow) ? p.requestedVolumeFlow() : admitted(flow), p.maximumAddedPressure(),
                    enabled != null ? enabled : p.enabled());
            case FlowControl.Compressor c -> new FlowControl.Compressor(Double.isNaN(flow) ? c.requestedVolumeFlow() : admitted(flow),
                    c.maximumPressureRatio(), enabled != null ? enabled : c.enabled(), c.setFlow(), c.setPressure());
            default -> own;
        };
    }
}
