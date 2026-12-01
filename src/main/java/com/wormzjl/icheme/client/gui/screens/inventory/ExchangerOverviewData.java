package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.ExchangerFigure;
import com.wormzjl.icheme.client.gui.common.ExchangerOverview;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts.Id;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.DeviceMeters.quantity;

/** Exchanger cards and schematic read the published tie-ins. Nozzle samples only describe the body. */
final class ExchangerOverviewData {
    private static final Id[] PORTS = Id.values();
    private final @Nullable EquipmentShape shape;

    record Overview(ExchangerFigure.Input figure, List<OverviewSample> sources) {}

    ExchangerOverviewData(@Nullable EquipmentShape shape) {
        this.shape = shape;
    }

    ExchangerBypass bypass(@Nullable FluidView.Heat heat) {
        if (heat != null && heat.exchanger() != null) return heat.exchanger().bypass();
        return shape == null ? ExchangerBypass.NONE : shape.exchangerBypass();
    }

    @Nullable Side fittedSide(@Nullable FluidView.Heat heat) {
        var bypass = bypass(heat);
        return bypass.fitted() ? bypass.tube() ? Side.TUBE : Side.SHELL : null;
    }

    static Side side(String role) {
        return role.startsWith("SHELL_") ? Side.SHELL : Side.TUBE;
    }

    static String portKey(Side side, boolean inlet) {
        return side.name() + (inlet ? "_INLET" : "_OUTLET");
    }

    static @Nullable FluidView.ExchangerSide publishedSide(@Nullable FluidView.Heat heat, Side side) {
        return heat == null || heat.exchanger() == null ? null : heat.exchanger().side(side.name());
    }

    Overview view(@Nullable FluidView.Heat heat, TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit flow,
                  Texts texts, Texts names) {
        var connections = new ArrayList<ExchangerFigure.Connection>(PORTS.length);
        var sources = new ArrayList<OverviewSample>(PORTS.length);
        var installed = fittedSide(heat);
        boolean paired = bypass(heat).fitted();
        for (var id : PORTS) {
            String key = id.role().name();
            String shortKey = key.toLowerCase(Locale.ROOT);
            Side side = id.side();
            boolean inlet = id.inlet();
            String label = paired ? id.name() + " · " + texts.get("overview.exchanger." + shortKey)
                    : names.get("vessel.role." + shortKey);
            var port = port(heat, side, inlet);
            var direction = direction(port, inlet);
            var tooltip = tip(label, port, inlet, temperature, pressure, flow, texts);
            connections.add(new ExchangerFigure.Connection(key, side, inlet, direction,
                    paired ? label : names.get("heat.port." + shortKey), tooltip, paired));

            var sample = direction != ExchangerFigure.Flow.IDLE && port != null && port.temperature() != null ? port : null;
            sources.add(new OverviewSample(key, key, label, false, direction == ExchangerFigure.Flow.IDLE || sample != null, sample));
        }

        ExchangerFigure.Branch branch = null;
        if (installed != null) {
            var reading = publishedSide(heat, installed);
            var bypassFlow = reading == null ? null : reading.bypassFlow();
            var state = bypassFlow == null ? ExchangerFigure.Flow.UNAVAILABLE : bypassFlow == 0 ? ExchangerFigure.Flow.IDLE
                    : bypassFlow > 0 ? ExchangerFigure.Flow.IN : ExchangerFigure.Flow.OUT;
            var nozzleIn = tip(texts.get("overview.exchanger.body_inlet"), reading == null ? null : reading.nozzleInlet(),
                    true, temperature, pressure, flow, texts);
            var nozzleOut = tip(texts.get("overview.exchanger.body_outlet"), reading == null ? null : reading.nozzleOutlet(),
                    false, temperature, pressure, flow, texts);
            var split = tip(texts.get("overview.exchanger.splitter"), reading == null ? null : reading.inlet(),
                    true, temperature, pressure, flow, texts);
            var mix = tip(texts.get("overview.exchanger.mixer"), reading == null ? null : reading.outlet(),
                    false, temperature, pressure, flow, texts);
            var valve = new ArrayList<String>();
            valve.add(texts.get("overview.exchanger.bypass_valve"));
            if (reading != null) {
                String status = trimStatus(reading, texts);
                if (status != null) valve.add(status);
                if (reading.valvePosition() != null) valve.add(quantity(reading.valvePosition() * 100, "%"));
            }
            var meter = List.of(texts.get("overview.exchanger.meter"),
                    bypassFlow == null ? texts.get("overview.waiting") : quantity(flow.display(bypassFlow), flow.unit("kg")));
            var exchangerValve = new ArrayList<String>();
            exchangerValve.add(texts.get("overview.exchanger.exchanger_valve"));
            if (reading != null && reading.exchangerValvePosition() != null)
                exchangerValve.add(quantity(reading.exchangerValvePosition() * 100, "%"));
            branch = new ExchangerFigure.Branch(installed, state, nozzleIn, nozzleOut, split, mix, valve, meter, exchangerValve);
        }
        return new Overview(new ExchangerFigure.Input(List.copyOf(connections), branch), List.copyOf(sources));
    }

    /**
     * Side {@code side} read at its own nozzles (owner, 2026-12-01: "Individual tube/shell/bypass sections"): what passes its
     * tubes or its shell, the bypassed share not counted; the published nozzle samples, else the body's ports.
     */
    ExchangerOverview.Readings readings(@Nullable FluidView view, Side side) {
        var heat = view == null ? null : view.heat();
        var published = publishedSide(heat, side);
        var inlet = nozzle(heat, side, true);
        var outlet = nozzle(heat, side, false);
        Double pressureDrop = null;
        if (inlet != null && outlet != null && inlet.pressure() != null && outlet.pressure() != null) {
            pressureDrop = inlet.massFlow() < 0 ? outlet.pressure() - inlet.pressure() : inlet.pressure() - outlet.pressure();
        }
        boolean openedSide = heat != null && heat.side().equals(side.name());
        var flowing = inlet != null ? inlet : outlet;
        return new ExchangerOverview.Readings(inlet == null ? null : inlet.temperature(), outlet == null ? null : outlet.temperature(),
                flowing == null ? null : Math.abs(flowing.massFlow()),
                published == null ? openedSide ? Double.valueOf(heat.heatWatt()) : null : published.heatWatt(), pressureDrop,
                published == null ? openedSide ? heat.fouling() : null : published.fouling(),
                published == null ? openedSide ? view.integrity() : null : published.wall());
    }

    /** The fitted side's whole stream: its flow at the inlet tee and its mixed product at the outlet tee; null without a bypass. */
    ExchangerOverview.@Nullable Stream stream(@Nullable FluidView view) {
        var heat = view == null ? null : view.heat();
        var fitted = fittedSide(heat);
        var reading = fitted == null ? null : publishedSide(heat, fitted);
        if (fitted == null) return null;
        var feed = reading == null ? null : reading.inlet();
        var mixed = reading == null ? null : reading.outlet();
        return new ExchangerOverview.Stream(feed == null ? null : Math.abs(feed.massFlow()),
                mixed == null || mixed.massFlow() == 0 ? null : mixed.temperature());
    }

    /** A side's nozzle sample: the published one, else the body's port. */
    private static @Nullable FluidView.Port nozzle(@Nullable FluidView.Heat heat, Side side, boolean inlet) {
        if (heat == null) return null;
        var reading = publishedSide(heat, side);
        if (reading != null) return inlet ? reading.nozzleInlet() : reading.nozzleOutlet();
        return heat.port(portKey(side, inlet));
    }

    static @Nullable String trimStatus(@Nullable FluidView.ExchangerSide reading, Texts texts) {
        if (reading == null) return texts.get("overview.waiting");
        return switch (reading.trimStatus()) {
            case "UNAVAILABLE", "DRY", "REVERSED", "FULLY_OPEN", "FULLY_CLOSED" ->
                    texts.get("overview.exchanger.status." + reading.trimStatus().toLowerCase(Locale.ROOT));
            default -> null;
        };
    }

    private @Nullable FluidView.Port port(@Nullable FluidView.Heat heat, Side side, boolean inlet) {
        if (heat == null) return null;
        var reading = publishedSide(heat, side);
        if (reading != null) return inlet ? reading.inlet() : reading.outlet();
        // An installed bypass cannot borrow the premixing body sample while the tee reading is unavailable.
        return fittedSide(heat) == side ? null : heat.port(portKey(side, inlet));
    }

    private static ExchangerFigure.Flow direction(@Nullable FluidView.Port port, boolean inlet) {
        return ExchangerFigure.Flow.at(inlet, port == null ? null : port.massFlow());
    }

    private static List<String> tip(String name, @Nullable FluidView.Port port, boolean inlet, TemperatureUnit temperature,
                                    PressureUnit pressure, FlowRateUnit flow, Texts texts) {
        var direction = direction(port, inlet);
        var lines = new ArrayList<String>();
        lines.add(name);
        lines.add(switch (direction) {
            case UNAVAILABLE -> texts.get("overview.waiting");
            case IDLE -> texts.get("overview.no_flow");
            case IN, OUT -> texts.get(direction == ExchangerFigure.Flow.IN ? "overview.direction_in" : "overview.direction_out",
                    quantity(flow.display(Math.abs(port.massFlow())), flow.unit("kg")));
        });
        if (port != null && direction != ExchangerFigure.Flow.IDLE) {
            if (port.temperature() != null) lines.add(quantity(temperature.display(port.temperature()), temperature.symbol()));
            if (port.pressure() != null) lines.add(pressure.format(port.pressure()));
        }
        return List.copyOf(lines);
    }
}
