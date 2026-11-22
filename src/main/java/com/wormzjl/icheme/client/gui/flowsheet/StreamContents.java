package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.StockAxes;
import com.wormzjl.icheme.science.solute.StockContents;
import java.util.Map;
import java.util.WeakHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * A stream's Contents (batch 2026-11-16-solute-reaction-system, WP8e, the owner's pick 2A): the rows a vessel's page shows
 * ({@link com.wormzjl.icheme.client.gui.common.ContentsTable}, the same builder, WP9 P2) on {@link StockContents} of the solved stream's tags and state.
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
        var stock = stock(model, s);
        return stock == null ? null : StockContents.of(axis(model), stock);
    }

    /**
     * {@code s}'s contents as a vessel's view holds them, with each carrier's own tags by its component id (the composition's
     * hover and the copy); null where {@link #reading} has none.
     */
    public static FluidView.@Nullable Contents contents(FluidThermodynamics model, @Nullable FlowStream s) {
        var stock = stock(model, s);
        if (stock == null) return null;
        var axis = axis(model);
        var view = FluidView.Contents.of(StockContents.of(axis, stock));
        return view == null ? null : view.withCarriers(FluidView.Contents.carriers(axis, StockContents.carriers(axis, stock), model.components()));
    }

    /** {@code s}'s stock on {@code model}'s axis, or null where it states no tags or has no state. */
    private static StockContents.@Nullable Stock stock(FluidThermodynamics model, @Nullable FlowStream s) {
        if (s == null || s.empty() || s.tags() == null || s.state() == null) return null;
        var axis = axis(model);
        if (axis == null || axis.tags().carrierCount() != s.amountsView().length) return null;
        var state = s.state();
        double oil = 0, aqueous = 0;
        for (double n : state.liquidAmountsView()) oil += n;
        var a = state.aqueousAmountsView();
        for (double n : a) aqueous += n;
        int water = axis.tags().water();
        return new StockContents.Stock(s.tags(), s.amounts(), oil, state.labelVolume(FluidThermodynamics.OIL), aqueous,
                water < 0 ? 0 : Math.max(0, a[water]) * axis.tags().molarMassAt(water), axis.kw(state.temperature()));
    }
}
