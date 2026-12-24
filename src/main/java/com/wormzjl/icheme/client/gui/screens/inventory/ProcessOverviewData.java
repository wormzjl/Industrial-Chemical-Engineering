package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.StreamNames;
import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.DeviceTour;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Kind;
import com.wormzjl.icheme.client.gui.common.RotatingOverview;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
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
    static final String CAPTURED = "captured_solids";
    static final String THROUGHFLOW = "throughput";

    record Overview(ProcessEquipmentFigure.Input figure, List<OverviewSample> sources) {}

    private record Connection(String key, Role role, @Nullable BlockPos cell, @Nullable Direction face) {
        boolean inlet() {
            return switch (role) {
                case SUCTION, STEAM, FUEL, FEEDWATER, PROCESS_INLET, MOTIVE, CHARGE, FEED,
                     TUBE_INLET, SHELL_INLET, WATER_INLET -> true;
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
    private final boolean passage;

    private ProcessOverviewData(Kind kind, List<Connection> connections, double designSpeed, boolean passage) {
        this.kind = kind;
        this.connections = List.copyOf(connections);
        this.designSpeed = designSpeed;
        this.passage = passage;
    }

    static @Nullable ProcessOverviewData of(EquipmentStructure.Vessel vessel, BlockPos position) {
        var shape = vessel.shape();
        var kind = switch (shape.kind()) {
            case FLUID_CONVERTER, GAS_CONVERTER -> Kind.CONVERTER;
            case PUMP, PLUNGER_PUMP -> Kind.PUMP;
            case STEAM_TURBINE -> Kind.EXPANDER;
            case COMBUSTION_ENGINE, GAS_TURBINE -> Kind.ENGINE;
            case KETTLE -> Kind.KETTLE;
            case BATCH_STILL -> Kind.STILL;
            case EJECTOR -> Kind.EJECTOR;
            case ADSORBER -> Kind.PURIFIER;
            default -> shape.kind().mover() ? Kind.COMPRESSOR : null;
        };
        if (kind == null) return null;
        var nozzles = shape.nozzles();
        var connections = new ArrayList<Connection>();
        for (var port : ShapeRasterizer.ports(shape)) {
            var cell = port.cell();
            var at = vessel.origin().offset(cell.x(), cell.y(), cell.z());
            var face = Direction.fromDelta(port.dx(), port.dy(), port.dz());
            var role = nozzles.get(port.nozzle()).role();
            boolean piped = switch (kind) {
                case PUMP -> role == Role.SUCTION || role == Role.DISCHARGE;
                // A gas purifier's other nozzles carry nothing (PurifierCut.Nozzle).
                case PURIFIER -> role == Role.FEED || role == Role.PRODUCT || role == Role.REGENERATION_OUTLET;
                default -> true;
            };
            if (face != null && piped)
                connections.add(new Connection(port.nozzle() + "/" + face.name(), role, at, face));
        }
        Role passageInlet = kind == Kind.KETTLE ? Role.TUBE_INLET : kind == Kind.STILL ? Role.WATER_INLET : null;
        boolean passage = connections.stream().anyMatch(port -> port.role() == passageInlet && position.equals(port.cell()));
        return new ProcessOverviewData(kind, connections, rotating(kind) ? UnitDesign.designSpeed(shape) : 0, passage);
    }

    /**
     * The Overview of a device no other family claimed once its data came (batch 2026-11-28-old-gui-removal): its kind's
     * family, else a passage's (a heat side of no other family, a source or sink no boundary names), so every device
     * opens on an Overview.
     */
    static ProcessOverviewData any(TopologyCompiler.Kind topology) {
        var family = of(topology);
        return family != null ? family : nominal(Kind.PIPE);
    }

    static @Nullable ProcessOverviewData of(TopologyCompiler.Kind topology) {
        var kind = switch (topology) {
            case PUMP -> Kind.PUMP;
            case COMPRESSOR -> Kind.COMPRESSOR;
            case RESERVOIR -> Kind.RESERVOIR;
            case FILTER -> Kind.FILTER;
            case VALVE -> Kind.VALVE;
            case PIPE -> Kind.PIPE;
            case DIVERTER_VALVE -> Kind.DIVERTER;
            case EJECTOR -> Kind.EJECTOR;
            // A turbine found without its structure reads as an expander.
            case TURBINE -> Kind.EXPANDER;
            default -> null;
        };
        if (kind == null) return null;
        if (rotating(kind)) return nominal(kind, Role.SUCTION, Role.DISCHARGE);
        if (kind == Kind.EJECTOR) return nominal(kind, Role.SUCTION, Role.MOTIVE, Role.DISCHARGE);
        return nominal(kind);
    }

    private static ProcessOverviewData nominal(Kind kind, Role... roles) {
        var connections = new ArrayList<Connection>();
        for (var role : roles) connections.add(new Connection(role.name(), role, null, null));
        return new ProcessOverviewData(kind, connections, 0, false);
    }

    static ProcessOverviewData converter() {
        return nominal(Kind.CONVERTER);
    }

    static ProcessOverviewData safetyValve() {
        return nominal(Kind.SAFETY_VALVE);
    }

    static ProcessOverviewData kettle() {
        return nominal(Kind.KETTLE, Role.TUBE_INLET, Role.TUBE_OUTLET, Role.FEED, Role.VAPOUR_OUTLET, Role.LIQUID_OUTLET);
    }

    static ProcessOverviewData still() {
        return nominal(Kind.STILL, Role.CHARGE, Role.DRAIN, Role.WATER_INLET, Role.WATER_OUTLET, Role.DISTILLATE, Role.VENT);
    }

    boolean isConverter() {
        return kind == Kind.CONVERTER;
    }

    boolean isMover() {
        return kind == Kind.PUMP || kind == Kind.COMPRESSOR;
    }

    /** A machine that is its own driver, a steam turbine, a gas turbine or a combustion engine: its controls lead its Overview (DriverDoor). */
    boolean ownDriver() {
        return kind == Kind.EXPANDER || kind == Kind.ENGINE;
    }

    boolean isRotating() {
        return rotating(kind);
    }

    private static boolean rotating(Kind kind) {
        return switch (kind) {
            case PUMP, COMPRESSOR, EXPANDER, ENGINE -> true;
            default -> false;
        };
    }

    boolean isSafetyValve() {
        return kind == Kind.SAFETY_VALVE;
    }

    boolean isReservoir() {
        return kind == Kind.RESERVOIR;
    }

    boolean isDiverter() {
        return kind == Kind.DIVERTER;
    }

    boolean hasInventory() {
        return isConverter() || isReservoir() || kind == Kind.KETTLE || kind == Kind.STILL;
    }

    DeviceTour.Layout tourLayout(@Nullable FluidView view) {
        return switch (kind) {
            case CONVERTER -> DeviceTour.Layout.CONVERTER;
            case PUMP, COMPRESSOR -> DeviceTour.Layout.MOVER;
            case EXPANDER, ENGINE -> DeviceTour.Layout.PRIME_MOVER;
            case KETTLE -> DeviceTour.Layout.KETTLE;
            case STILL -> {
                var heat = view == null ? null : view.heat();
                var still = view == null ? null : view.still();
                if (heat == null ? passage : "WATER".equals(heat.side())) yield DeviceTour.Layout.STILL_CONDENSER;
                yield still != null && still.stages() > 0 && still.condenser() ? DeviceTour.Layout.STILL_COLUMN : DeviceTour.Layout.STILL;
            }
            case EJECTOR -> DeviceTour.Layout.EJECTOR;
            case PURIFIER -> DeviceTour.Layout.PURIFIER;
            case FILTER -> DeviceTour.Layout.FILTER;
            case VALVE -> DeviceTour.Layout.VALVE;
            case DIVERTER -> DeviceTour.Layout.DIVERTER;
            case PIPE, SAFETY_VALVE -> DeviceTour.Layout.PIPE;
            case RESERVOIR -> DeviceTour.Layout.VESSEL;
        };
    }

    double designSpeed() {
        return designSpeed;
    }

    Overview view(@Nullable FluidNetwork.MenuData data, @Nullable ConverterDoor.Input tanks,
                  @Nullable String diverterOutlet, double denseWeight, Texts texts, Texts names) {
        var view = data == null ? null : data.view();
        var sources = new ArrayList<OverviewSample>();
        var heat = view == null ? null : view.heat();
        boolean kettleTubes = kind == Kind.KETTLE && (heat == null ? passage : "TUBE".equals(heat.side()));
        boolean condenser = kind == Kind.STILL && (heat == null ? passage : "WATER".equals(heat.side()));
        boolean inventory = hasInventory() && !kettleTubes && !condenser;
        if (inventory) {
            sources.add(new OverviewSample(VesselOverviewData.INVENTORY, VesselOverviewData.INVENTORY,
                    texts.get(isConverter() ? "overview.process_inventory" : "overview.inventory"),
                    true, view != null && view.tank() != null, null));
        }
        if (kind == Kind.FILTER) {
            sources.add(new OverviewSample(CAPTURED, CAPTURED, texts.get("overview.captured_solids"),
                    true, view != null && view.filter() != null, null));
        }
        if (kind == Kind.PIPE || kind == Kind.VALVE || kind == Kind.DIVERTER || kind == Kind.FILTER
                || isSafetyValve() || isRotating() && kind != Kind.PUMP) {
            var stream = view == null ? null : throughFlow(view, !isRotating());
            if (!isRotating() || stream != null)
                sources.add(new OverviewSample(THROUGHFLOW, THROUGHFLOW,
                        texts.get(isRotating() ? "throughput" : "overview.line_stream"), false, stream != null, stream));
        }

        var readings = view == null ? List.<FluidView.VesselNozzle>of()
                : view.tank() != null ? view.tank().nozzles() : view.boundaryNozzles();
        var ports = new ArrayList<ProcessEquipmentFigure.Port>();
        // A reservoir's streams by what they carry, a face only where two share a name (owner, 2026-12-01); a connection
        // with no stream by its face. The drawing marks each at its face.
        var weights = data == null ? List.<Double>of() : data.molecularWeights();
        var streams = new ArrayList<StreamNames.Stream>();
        if (isReservoir()) for (var reading : readings) {
            String face = reading.face().name().toLowerCase(Locale.ROOT);
            String where = texts.get("face." + face);
            if (reading.entering() != null)
                streams.add(new StreamNames.Stream("face/" + face + "/in", StreamNames.fluid(reading.entering().phaseMoles(), weights), true, where));
            if (reading.leaving() != null)
                streams.add(new StreamNames.Stream("face/" + face + "/out", StreamNames.fluid(reading.leaving().phaseMoles(), weights), false, where));
        }
        var named = StreamNames.names(streams, texts);
        if (isReservoir()) for (var reading : readings) {
            String face = reading.face().name().toLowerCase(Locale.ROOT);
            String key = "face/" + face;
            String label = texts.get("overview.face." + face);
            if (reading.entering() == null && reading.leaving() == null)
                sources.add(new OverviewSample(key, key, label, false, reading.sampled(), null));
            if (reading.entering() != null)
                sources.add(new OverviewSample(key + "/in", key, named.get(key + "/in"), false, true, reading.entering()));
            if (reading.leaving() != null)
                sources.add(new OverviewSample(key + "/out", key, named.get(key + "/out"), false, true, reading.leaving()));
            ports.add(new ProcessEquipmentFigure.Port(key, label, label,
                    reading.entering() != null, flowing(reading), nozzleStatus(reading, texts)));
        }
        // A kettle in steam service (steam generation batch, WP5 and WP8): its shell is a boiler drum, its pool's nozzles named
        // for what a boiler carries (feed water in, steam and blowdown out).
        boolean steam = kind == Kind.KETTLE && view != null && view.boiler() != null;
        for (var connection : connections) {
            if (kind == Kind.KETTLE) {
                boolean tube = connection.role() == Role.TUBE_INLET || connection.role() == Role.TUBE_OUTLET;
                if (tube != kettleTubes) continue;
            }
            if (kind == Kind.STILL) {
                boolean water = connection.role() == Role.WATER_INLET || connection.role() == Role.WATER_OUTLET;
                if (water != condenser) continue;
            }
            var reading = readings.stream().filter(connection::matches).findFirst().orElse(null);
            if (kind == Kind.PUMP && connection.cell() == null && readings.size() == 2)
                reading = readings.get(connection.inlet() ? 0 : 1);
            var shown = steam ? switch (connection.role()) {
                case FEED -> Role.FEEDWATER;
                case VAPOUR_OUTLET -> Role.STEAM;
                case LIQUID_OUTLET -> Role.BLOWDOWN;
                default -> connection.role();
            } : connection.role();
            // A purifier's regeneration outlet is where its off gas leaves.
            String label = kind == Kind.PURIFIER && shown == Role.REGENERATION_OUTLET ? texts.get("purifier.off_gas") : names.get("vessel.role." + shown.name().toLowerCase(Locale.ROOT));
            var port = publishedPort(view, connection.role(), condenser);
            boolean flowing = flowing(reading);
            String status = nozzleStatus(reading, texts);
            if (kind == Kind.PUMP) {
                // One card for each physical flange, even when idle or awaiting a first sample.
                FluidView.Port sample = null;
                if (reading != null) {
                    sample = connection.inlet() ? reading.entering() : reading.leaving();
                    if (sample == null) sample = connection.inlet() ? reading.leaving() : reading.entering();
                }
                sources.add(new OverviewSample(connection.key(), connection.key(), label, false,
                        reading != null && reading.sampled(), sample));
            } else if (port != null && (reading == null || !reading.sampled())) {
                sources.add(new OverviewSample(connection.key(), connection.key(), label, false, true, port));
                flowing = port.massFlow() != 0;
                status = texts.get(flowing ? "flowing" : "overview.no_flow");
            } else VesselOverviewData.addSources(sources, connection.key(), label, reading, texts);
            String shortLabel = texts.get("overview.process." + switch (shown) {
                case DRAIN, BOTTOM, BLOWDOWN -> "drain";
                case VAPOUR_OUTLET, VENT -> "gas";
                case CHARGE -> "charge";
                case FUEL -> "fuel";
                case FEEDWATER, WATER_INLET -> "water";
                case WATER_OUTLET -> "water_out";
                case STEAM, MOTIVE -> "steam";
                case SUCTION -> kind == Kind.EJECTOR ? "suction" : "inlet";
                case DISTILLATE, PRODUCT -> "product";
                case REGENERATION_OUTLET -> "gas";
                default -> connection.inlet() ? "inlet" : "outlet";
            });
            ports.add(new ProcessEquipmentFigure.Port(connection.key(), shortLabel, label, connection.inlet(), flowing, status));
        }

        ProcessEquipmentFigure.Tank forge = null, process = null;
        int direction = 0;
        String running = null;
        if (isConverter()) {
            forge = tank("forge", tanks == null ? null : tanks.forge(), tanks == null ? null : tanks.fluid(), texts);
            process = tank("process", tanks == null ? null : tanks.process(), null, texts);
            if (tanks != null) direction = switch (tanks.direction()) {
                case "to_icheme" -> 1;
                case "to_forge" -> -1;
                default -> 0;
            };
        } else if (inventory) {
            process = inventoryTank(view, VesselOverviewData.inventory(data), denseWeight, texts);
        } else if (isRotating()) {
            String rpm = RotatingOverview.speed(view, designSpeed);
            if (!"—".equals(rpm)) running = rpm + " rpm";
        } else if (isSafetyValve() && view != null && view.relief() != null) {
            running = texts.get(view.relief().open() ? "relief_discharge.open" : "relief_discharge.piped");
        } else if (kind == Kind.FILTER && view != null && view.filter() != null) {
            running = DeviceMeters.value(view.filter().loading() * 100) + "%";
        } else if (kind == Kind.VALVE && data != null && data.valve() != null) {
            running = DeviceMeters.value(data.valve().opening() * 100) + "%";
        } else if (isDiverter()) {
            running = diverterOutlet;
        }
        return new Overview(new ProcessEquipmentFigure.Input(kind, ports, forge, process, direction, running), List.copyOf(sources));
    }

    private @Nullable FluidView.Port publishedPort(@Nullable FluidView view, Role role, boolean condenser) {
        if (view == null || !(view.intervalSeconds() > 0)) return null;
        if (view.heat() != null) {
            if (kind == Kind.KETTLE || condenser) return view.heat().port(role.name());
        }
        if (kind == Kind.EJECTOR && role == Role.SUCTION) {
            long suction = PhysicalFluidTopology.ejectorIdentity(view.identity());
            for (var transfer : view.pipeHistory()) {
                if (transfer.pipeId() != suction) continue;
                // This accepted transport is from the suction node to the mixer.
                var state = view.state();
                var passed = transfer.forward();
                return stream(role.name(), passed, null, view.intervalSeconds(),
                        state == null ? null : state.temperature(), state == null ? null : state.pressure(),
                        passed.massKg(), java.util.Arrays.stream(passed.componentMoles()).sum());
            }
        }
        return null;
    }

    private static boolean flowing(@Nullable FluidView.VesselNozzle reading) {
        return reading != null && (reading.entering() != null || reading.leaving() != null);
    }

    private static String nozzleStatus(@Nullable FluidView.VesselNozzle reading, Texts texts) {
        return texts.get(flowing(reading) ? "flowing" : reading == null ? "overview.waiting"
                : !reading.connected() ? "overview.unconnected" : reading.sampled() ? "overview.no_flow" : "overview.waiting");
    }

    /** The inventory's drawing: {@code state} is what it holds ({@link VesselOverviewData#inventory}: a boiler drum's from its page). */
    private ProcessEquipmentFigure.Tank inventoryTank(@Nullable FluidView view, FluidView.@Nullable State state, double denseWeight, Texts texts) {
        var tank = view == null ? null : view.tank();
        var still = view == null ? null : view.still();
        double share = still != null ? still.filled() : tank == null ? Double.NaN
                : state == null ? 0 : tank.level(state, denseWeight) / tank.levelHeight();
        String label = texts.get(switch (kind) {
            case KETTLE -> "overview.kettle_pool";
            case STILL -> "overview.still_pot";
            default -> "overview.inventory";
        });
        String fill = Double.isFinite(share) ? DeviceMeters.value(100 * share) + "%" : "—";
        double[] volumes = state == null ? new double[3] : state.phaseVolumes();
        return new ProcessEquipmentFigure.Tank(label, share, fill,
                List.of(label, texts.get(Double.isFinite(share) ? "overview.fill_height" : "overview.waiting", fill)),
                volumes[0], volumes[1]);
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

    private @Nullable FluidView.Port throughFlow(FluidView view, boolean withLineConditions) {
        var transport = view.pipeInfo();
        double seconds = view.intervalSeconds();
        if (!(seconds > 0)) return null;
        if (transport == null || transport.connections().isEmpty()) {
            if (isDiverter() && view.pipeHistory().size() == 1) {
                var flow = view.pipeHistory().getFirst();
                return stream(THROUGHFLOW, flow.forward(), flow.reverse(), seconds, null, null, Math.abs(flow.netMassKg()), Math.abs(flow.netMoles()));
            }
            return null;
        }
        var reading = withLineConditions ? transport.reading() : null;
        return stream(THROUGHFLOW, transport.contents(), null, seconds, reading == null ? null : reading.temperature(),
                reading == null ? null : reading.pressure(), transport.netMassKg(), transport.netMoles());
    }

    /**
     * The stream through the unit over the interval: its flows the net transport a meter reads ({@code netMass} kg and
     * {@code netMoles} mol, D11), its composition and phase split all that passed either way ({@code contents} plus
     * {@code reverse}).
     */
    private static FluidView.Port stream(String role, PipeTransfer.Stream contents, @Nullable PipeTransfer.Stream reverse, double seconds,
                                         @Nullable Double temperature, @Nullable Double pressure, double netMass, double netMoles) {
        var moles = contents.phaseMoles();
        var volumes = contents.phaseVolumes();
        double mass = contents.massKg();
        var solids = contents.solids();
        if (reverse != null) {
            mass += reverse.massKg();
            var reverseMoles = reverse.phaseMoles();
            var reverseVolumes = reverse.phaseVolumes();
            for (int phase = 0; phase < moles.length; phase++) {
                for (int component = 0; component < moles[phase].length; component++)
                    moles[phase][component] += reverseMoles[phase][component];
                volumes[phase] += reverseVolumes[phase];
            }
            solids = solids.plus(reverse.solids());
        }
        double grossMoles = 0;
        for (var phase : moles) for (double n : phase) grossMoles += n;
        // Scaled to the net totals, the gross split keeps its fractions.
        double moleScale = grossMoles > 0 ? netMoles / grossMoles / seconds : 0, massScale = mass > 0 ? netMass / mass / seconds : 0;
        for (int phase = 0; phase < moles.length; phase++) {
            for (int component = 0; component < moles[phase].length; component++) moles[phase][component] *= moleScale;
            volumes[phase] *= massScale;
        }
        return new FluidView.Port(role, temperature, pressure, netMass / seconds, moles, volumes, solids.scale(massScale));
    }
}
