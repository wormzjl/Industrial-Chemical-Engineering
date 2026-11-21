package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.FurnaceFigure;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Connection;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Flow;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.DeviceMeters.quantity;

/** Joins placed furnace connections to accepted stream publications by nozzle role. */
final class FurnaceOverviewData {
    private final @Nullable Kind kind;
    private final List<Tap> taps;

    record Overview(FurnaceFigure.Input figure, List<OverviewSample> sources) {}
    private record Tap(Role role, String label) {}

    FurnaceOverviewData(@Nullable EquipmentShape shape, Texts names) {
        kind = shape == null ? null : shape.kind();
        taps = FurnaceFigure.roles(shape).stream().map(role ->
                new Tap(role, names.get("vessel.role." + role.name().toLowerCase(Locale.ROOT)))).toList();
    }

    Overview view(@Nullable FluidView view, FlowRateUnit time, Texts texts) {
        var heat = view == null ? null : view.heat();
        var connections = new ArrayList<Connection>(taps.size());
        var sources = new ArrayList<OverviewSample>(taps.size());
        for (var tap : taps) {
            var role = tap.role();
            String key = role.name();
            // Both coils' ports are published from their own intervals. The menu's interval is only the opened side's.
            var port = heat == null ? null : heat.port(key);
            var flow = port == null ? Flow.UNAVAILABLE : Flow.at(role, port.massFlow());
            String status = switch (flow) {
                case UNAVAILABLE -> texts.get("overview.waiting");
                case IDLE -> texts.get("overview.no_flow");
                case IN, OUT -> texts.get(flow == Flow.IN ? "overview.direction_in" : "overview.direction_out",
                        quantity(time.display(Math.abs(port.massFlow())), time.unit("kg")));
            };
            connections.add(new Connection(role, flow, List.of(tap.label(), status)));

            // Flow can be accepted even when the endpoint has no populated state to describe its composition.
            var sample = port != null && flow != Flow.IDLE && port.temperature() != null ? port : null;
            boolean sampled = flow == Flow.IDLE || sample != null;
            if (sampled || (role != Role.FUEL && role != Role.FLUE_GAS)) {
                sources.add(new OverviewSample(key, key, tap.label(), false, sampled, sample));
            }
        }
        return new Overview(new FurnaceFigure.Input(kind, connections), List.copyOf(sources));
    }
}
