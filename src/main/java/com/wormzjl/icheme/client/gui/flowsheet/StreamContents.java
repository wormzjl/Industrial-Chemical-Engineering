package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.StockAxes;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.solute.StockContents;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * A stream's Contents (batch 2026-11-16-solute-reaction-system, WP8e, the owner's pick 2A): the rows a vessel's page shows
 * ({@link DeviceMeters#contents}, the same builder, WP9 P2) on {@link StockContents} of the solved stream's tags and state.
 * A stream with no tags has none: a sheet's null means "not stated", never the default contents. The client reads them from
 * the run it already holds; nothing crosses the wire. Minecraft-free.
 */
public final class StreamContents {
    private static final Map<FluidThermodynamics, StockContents.Axis> AXES = new WeakHashMap<>();

    private StreamContents() {
    }

    /** {@code model}'s stock axis, once per model; null where its catalog cannot give it. */
    static synchronized StockContents.@Nullable Axis axis(FluidThermodynamics model) {
        if (model.catalog() == null) return null;
        return AXES.computeIfAbsent(model, m -> {
            try {
                return StockAxes.contents(m.catalog(), m);
            } catch (RuntimeException refused) {
                return null;
            }
        });
    }

    /** {@code s}'s readings, or null where it states no tags, has no state, or holds neither an oil liquid nor free water. */
    public static StockContents.@Nullable Reading reading(FluidThermodynamics model, @Nullable FlowStream s) {
        if (s == null || s.empty() || s.tags() == null || s.state() == null) return null;
        var axis = axis(model);
        if (axis == null || axis.tags().carrierCount() != s.amountsView().length) return null;
        var state = s.state();
        double oil = 0, aqueous = 0;
        for (double n : state.liquidAmountsView()) oil += n;
        var a = state.aqueousAmountsView();
        for (double n : a) aqueous += n;
        int water = axis.tags().water();
        var stock = new StockContents.Stock(s.tags(), s.amounts(), oil, state.labelVolume(FluidThermodynamics.OIL), aqueous,
                water < 0 ? 0 : Math.max(0, a[water]) * axis.tags().molarMassAt(water), axis.kw(state.temperature()));
        return StockContents.of(axis, stock);
    }

    /** {@code s}'s Contents rows as a vessel's page builds them; empty where {@link #reading} has none. */
    public static List<DeviceColumn.Meter> meters(FluidThermodynamics model, @Nullable FlowStream s, HeatControlColumn.Texts t) {
        var contents = FluidView.Contents.of(reading(model, s));
        if (contents == null) return List.of();
        // DeviceMeters reads a vessel's contents from its view: the stream's stand in a view of a vessel that holds them.
        var tank = new FluidView.Tank(2, false, 0, 0, 1, 101325.0, 101325.0);
        var view = new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank).withContents(contents);
        var meters = new DeviceMeters(new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, view, List.of(), List.of(), true, null, false, List.of()), null,
                DeviceMeters.PhaseRatioBasis.VOLUME, DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR, true, (key, args) -> t.get("fluid." + key, args));
        return meters.contents();
    }
}
