package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.StreamNames;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.DeviceMeters.quantity;

/** Boundary screen data comes from local equipment facts and the installed interval's exact pipe samples. */
final class BoundaryOverviewData {
    record Overview(BoundaryFigure.Input figure, List<OverviewSample> sources) {}

    static @Nullable BoundaryFigure.Kind kind(Block block, @Nullable EquipmentStructure.Vessel equipment) {
        if (equipment != null) return switch (equipment.shape().kind()) {
            case FLARE_STACK -> BoundaryFigure.Kind.FLARE;
            case STEEL_STACK -> BoundaryFigure.Kind.STEEL_CHIMNEY;
            case BRICK_CHIMNEY -> BoundaryFigure.Kind.BRICK_CHIMNEY;
            default -> null;
        };
        if (!(block instanceof FluidDeviceBlock device)) return null;
        if (device.ambient()) return BoundaryFigure.Kind.GAS_INTAKE;
        if (device.waterIntake()) return BoundaryFigure.Kind.WATER_INTAKE;
        if (device.hopper()) return BoundaryFigure.Kind.LIQUID_HOPPER;
        if (device.outfall()) return BoundaryFigure.Kind.WASTE_OUTFALL;
        if (device.kind() == TopologyCompiler.Kind.GENERATOR) return BoundaryFigure.Kind.GENERATOR;
        return device.kind() == TopologyCompiler.Kind.VOID ? BoundaryFigure.Kind.VOID : null;
    }

    static Overview view(BoundaryFigure.Kind kind, @Nullable FluidNetwork.MenuData data, TemperatureUnit temperature,
                         PressureUnit pressure, FlowRateUnit time, HeatControlColumn.Texts texts) {
        var sources = new ArrayList<OverviewSample>();
        var connections = new ArrayList<BoundaryFigure.Connection>();
        var instruments = new ArrayList<BoundaryFigure.Instrument>();
        boolean active = false;
        var view = data == null ? null : data.view();
        // The streams by what they carry, a face only where two share a name (owner, 2026-12-01).
        var streams = new ArrayList<StreamNames.Stream>();
        if (view != null) for (var nozzle : view.boundaryNozzles()) {
            if (!nozzle.connected()) continue;
            var cell = nozzle.cell();
            String key = cell.x() + "," + cell.y() + "," + cell.z() + "/" + nozzle.face().name();
            String where = texts.get("face." + nozzle.face().name().toLowerCase(Locale.ROOT));
            var weights = data.molecularWeights();
            if (nozzle.entering() != null)
                streams.add(new StreamNames.Stream(key + "/in", StreamNames.fluid(nozzle.entering().phaseMoles(), weights), true, where));
            if (nozzle.leaving() != null)
                streams.add(new StreamNames.Stream(key + "/out", StreamNames.fluid(nozzle.leaving().phaseMoles(), weights), false, where));
        }
        var named = StreamNames.names(streams, texts);
        if (view != null) {
            for (var nozzle : view.boundaryNozzles()) {
                if (!nozzle.connected()) continue;
                var incoming = nozzle.entering();
                var outgoing = nozzle.leaving();
                var cell = nozzle.cell();
                var direction = nozzle.face().name();
                String key = cell.x() + "," + cell.y() + "," + cell.z() + "/" + direction;
                String faceName = texts.get("overview.face." + direction.toLowerCase(Locale.ROOT));
                String inlet = texts.get("overview.boundary_inlet", faceName);
                String outlet = texts.get("overview.boundary_outlet", faceName);
                var hint = new ArrayList<String>();
                if (incoming != null) {
                    String name = named.get(key + "/in");
                    sources.add(new OverviewSample(key + "/in", key, name, false, true, incoming));
                    hint.add(texts.get("overview.boundary_reading", name, quantity(time.display(incoming.massFlow()), time.unit("kg"))));
                }
                if (outgoing != null) {
                    String name = named.get(key + "/out");
                    sources.add(new OverviewSample(key + "/out", key, name, false, true, outgoing));
                    hint.add(texts.get("overview.boundary_reading", name, quantity(time.display(outgoing.massFlow()), time.unit("kg"))));
                }
                if (hint.isEmpty()) {
                    String name = source(kind) ? outlet : inlet;
                    sources.add(new OverviewSample(key, key, name, false, nozzle.sampled(), null));
                    hint.add(name);
                    hint.add(texts.get(nozzle.sampled() ? "overview.no_flow" : "overview.waiting"));
                } else {
                    active = true;
                }
                var flow = incoming == null ? outgoing != null ? BoundaryFigure.Flow.OUT
                        : nozzle.sampled() ? BoundaryFigure.Flow.IDLE : BoundaryFigure.Flow.UNAVAILABLE
                        : outgoing == null ? BoundaryFigure.Flow.IN : BoundaryFigure.Flow.BOTH;
                connections.add(new BoundaryFigure.Connection(key, BoundaryFigure.Face.valueOf(direction), flow, direction.substring(0, 1), hint));
            }
            for (var reading : data.sensors()) {
                // A composition channel has no row here (brief 6): the sensor's own page shows it.
                if (reading.kind() == com.wormzjl.icheme.runtime.instrument.Sensor.Kind.COMPOSITION) continue;
                var tag = reading.kind().symbol() + "T";
                String number = reading.availability() != Instrument.Availability.AVAILABLE ? texts.get("overview.waiting")
                        : switch (reading.kind()) {
                            case PRESSURE -> pressure.format(reading.value());
                            case TEMPERATURE -> quantity(temperature.display(reading.value()), temperature.symbol());
                            case FLOW -> quantity(time.display(reading.value()), time.unit("kg"));
                            case LEVEL -> quantity(reading.value(), "m");
                            case SPEED -> quantity(reading.value(), "rpm");
                            case ALARM, ANALYSER, COMPOSITION -> quantity(reading.value(), "");
                            // As a machine page prints its powers (MachineColumn): kW.
                            case POWER -> quantity(reading.value() / 1000, "kW");
                        };
                instruments.add(new BoundaryFigure.Instrument(tag, List.of(tag + " " + number)));
            }
            if (view.flare() != null) active = view.flare().heat() > 0;
            if (view.chimney() != null) active = view.chimney().massFlow() > 0 || view.chimney().solids() > 0;
        }
        var figure = new BoundaryFigure.Input(kind, connections, instruments, active, activity(view, temperature, time, texts));
        return new Overview(figure, List.copyOf(sources));
    }

    private static boolean source(BoundaryFigure.Kind kind) {
        return switch (kind) {
            case GENERATOR, GAS_INTAKE, WATER_INTAKE, LIQUID_HOPPER -> true;
            default -> false;
        };
    }

    private static List<String> activity(@Nullable FluidView view, TemperatureUnit temperature, FlowRateUnit time,
                                         HeatControlColumn.Texts texts) {
        if (view == null) return List.of();
        var flare = view.flare();
        if (flare != null) return List.of(texts.get("flare_heat") + " " + quantity(flare.heat() / 1e6, "MW"),
                texts.get("flare_flame") + " " + quantity(temperature.display(flare.flameTemperature()), temperature.symbol()));
        var chimney = view.chimney();
        if (chimney != null) return List.of(texts.get("chimney_flow") + " " + quantity(time.display(chimney.massFlow()), time.unit("kg")),
                texts.get("overview.exit_temperature") + " " + quantity(temperature.display(chimney.temperature()), temperature.symbol()));
        return List.of();
    }
}
