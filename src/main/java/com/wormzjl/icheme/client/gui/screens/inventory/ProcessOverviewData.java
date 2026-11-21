package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Kind;
import com.wormzjl.icheme.client.gui.common.RotatingOverview;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/** Uses the built pipe contacts and the menu's last publication. */
final class ProcessOverviewData {
    record Overview(ProcessEquipmentFigure.Input figure, List<OverviewSample> sources) {}

    private record Connection(String key, Role role, @Nullable BlockPos cell, @Nullable Direction face) {
        boolean inlet() {
            return switch (role) {
                case SUCTION, STEAM, FUEL, FEEDWATER, PROCESS_INLET -> true;
                default -> false;
            };
        }

        boolean matches(FluidView.VesselNozzle sample) {
            var at = sample.cell();
            return cell != null && face != null && cell.getX() == at.x() && cell.getY() == at.y() && cell.getZ() == at.z()
                    && face.name().equals(sample.face().name());
        }
    }

    private final Kind kind;
    private final List<Connection> connections;
    private final double designSpeed;

    private ProcessOverviewData(Kind kind, List<Connection> connections, double designSpeed) {
        this.kind = kind;
        this.connections = List.copyOf(connections);
        this.designSpeed = designSpeed;
    }

    static @Nullable ProcessOverviewData of(EquipmentStructure.Vessel vessel) {
        var shape = vessel.shape();
        var kind = switch (shape.kind()) {
            case FLUID_CONVERTER, GAS_CONVERTER -> Kind.CONVERTER;
            case PUMP, PLUNGER_PUMP -> Kind.PUMP;
            case STEAM_TURBINE -> Kind.EXPANDER;
            case COMBUSTION_ENGINE, GAS_TURBINE -> Kind.ENGINE;
            default -> shape.kind().mover() ? Kind.COMPRESSOR : null;
        };
        if (kind == null) return null;
        var nozzles = shape.nozzles();
        var connections = new ArrayList<Connection>();
        for (var port : ShapeRasterizer.ports(shape)) {
            var cell = port.cell();
            var at = vessel.origin().offset(cell.x(), cell.y(), cell.z());
            var face = Direction.fromDelta(port.dx(), port.dy(), port.dz());
            if (face != null) connections.add(new Connection(port.nozzle() + "/" + face.name(),
                    nozzles.get(port.nozzle()).role(), at, face));
        }
        return new ProcessOverviewData(kind, connections, kind == Kind.CONVERTER ? 0 : UnitDesign.designSpeed(shape));
    }

    static @Nullable ProcessOverviewData of(TopologyCompiler.Kind topology) {
        var kind = switch (topology) {
            case PUMP -> Kind.PUMP;
            case COMPRESSOR -> Kind.COMPRESSOR;
            default -> null;
        };
        return kind == null ? null : new ProcessOverviewData(kind, List.of(
                new Connection("suction", Role.SUCTION, null, null),
                new Connection("discharge", Role.DISCHARGE, null, null)), 0);
    }

    static ProcessOverviewData converter() {
        return new ProcessOverviewData(Kind.CONVERTER, List.of(), 0);
    }

    boolean isConverter() {
        return kind == Kind.CONVERTER;
    }

    boolean isMover() {
        return kind == Kind.PUMP || kind == Kind.COMPRESSOR;
    }

    double designSpeed() {
        return designSpeed;
    }

    Overview view(@Nullable FluidNetwork.MenuData data, @Nullable ConverterDoor.Input tanks, Texts texts, Texts names) {
        var view = data == null ? null : data.view();
        var sources = new ArrayList<OverviewSample>();
        if (isConverter()) {
            sources.add(new OverviewSample(VesselOverviewData.INVENTORY, VesselOverviewData.INVENTORY,
                    texts.get("overview.process_inventory"), true, view != null && view.tank() != null, null));
        } else if (view != null) {
            var stream = throughFlow(view);
            if (stream != null) sources.add(new OverviewSample("throughput", "throughput", texts.get("throughput"), false, true, stream));
        }

        var readings = view == null ? List.<FluidView.VesselNozzle>of()
                : isConverter() && view.tank() != null ? view.tank().nozzles() : view.boundaryNozzles();
        var ports = new ArrayList<ProcessEquipmentFigure.Port>();
        for (var connection : connections) {
            var reading = readings.stream().filter(connection::matches).findFirst().orElse(null);
            String label = names.get("vessel.role." + connection.role().name().toLowerCase(Locale.ROOT));
            VesselOverviewData.addSources(sources, connection.key(), label, reading, texts);
            boolean flowing = reading != null && (reading.entering() != null || reading.leaving() != null);
            String status = texts.get(flowing ? "flowing" : reading == null ? "overview.waiting"
                    : !reading.connected() ? "overview.unconnected" : reading.sampled() ? "overview.no_flow" : "overview.waiting");
            String shortLabel = texts.get("overview.process." + switch (connection.role()) {
                case DRAIN, BOTTOM -> "drain";
                case VAPOUR_OUTLET -> "gas";
                case FUEL -> "fuel";
                case FEEDWATER -> "water";
                case STEAM -> "steam";
                default -> connection.inlet() ? "inlet" : "outlet";
            });
            ports.add(new ProcessEquipmentFigure.Port(connection.key(), shortLabel, label, connection.inlet(), flowing, status));
        }

        ProcessEquipmentFigure.Tank forge = null, process = null;
        int direction = 0;
        if (isConverter()) {
            forge = tank("forge", tanks == null ? null : tanks.forge(), tanks == null ? null : tanks.fluid(), texts);
            process = tank("process", tanks == null ? null : tanks.process(), null, texts);
            if (tanks != null) direction = switch (tanks.direction()) {
                case "to_icheme" -> 1;
                case "to_forge" -> -1;
                default -> 0;
            };
        }
        String rpm = RotatingOverview.speed(view, designSpeed);
        String speed = "—".equals(rpm) ? null : rpm + " rpm";
        return new Overview(new ProcessEquipmentFigure.Input(kind, ports, forge, process, direction, speed), List.copyOf(sources));
    }

    private static ProcessEquipmentFigure.Tank tank(String key, @Nullable ConverterDoor.Tank tank, @Nullable String fluid, Texts texts) {
        var details = new ArrayList<String>();
        details.add(texts.get("converter_tank." + key));
        details.add(tank == null ? texts.get("overview.waiting") : texts.get("converter_tank.line", tank.fill(), tank.amount()));
        if (fluid != null) details.add(fluid);
        double share = tank == null ? Double.NaN : tank.share();
        return new ProcessEquipmentFigure.Tank(texts.get("overview.process." + key), share,
                Double.isFinite(share) ? Math.round(100 * share) + "%" : "—", details);
    }

    private static @Nullable FluidView.Port throughFlow(FluidView view) {
        var transport = view.pipeInfo();
        double seconds = view.intervalSeconds();
        if (transport == null || transport.connections().isEmpty() || !(seconds > 0)) return null;
        var contents = transport.contents();
        var moles = contents.phaseMoles();
        var volumes = contents.phaseVolumes();
        for (int phase = 0; phase < moles.length; phase++) {
            for (int component = 0; component < moles[phase].length; component++) moles[phase][component] /= seconds;
            volumes[phase] /= seconds;
        }
        // This aggregate is not a sample at any single port.
        return new FluidView.Port("throughput", null, null, contents.massKg() / seconds, moles, volumes,
                contents.solids().scale(1 / seconds));
    }
}
