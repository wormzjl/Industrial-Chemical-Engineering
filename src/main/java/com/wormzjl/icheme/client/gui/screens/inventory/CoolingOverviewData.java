package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.CoolingFigure;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Connection;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Flow;
import com.wormzjl.icheme.client.gui.common.CoolingOverview;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.DeviceMeters.quantity;

/** Builds the cooling diagram and composition sources from the placed nozzles and cached device publication. */
final class CoolingOverviewData {
    private final CoolingFigure.Kind kind;
    private final Tap inlet;
    private final Tap outlet;

    record Overview(CoolingFigure.Input figure, List<OverviewSample> sources) {}
    private record Tap(String key, Role role, String label, boolean inlet, @Nullable Contact contact) {}
    private record Contact(BlockPos position, Direction face) {
        boolean matches(FluidView.VesselNozzle nozzle) {
            var cell = nozzle.cell();
            return cell.x() == position.getX() && cell.y() == position.getY() && cell.z() == position.getZ()
                    && nozzle.face().name().equals(face.name());
        }
    }

    CoolingOverviewData(CoolingFigure.Kind kind, @Nullable Vessel vessel, HeatControlColumn.Texts names) {
        this.kind = kind;
        if (kind == CoolingFigure.Kind.AIR_COOLER) {
            inlet = tap("process_inlet", Role.PROCESS_INLET, true, null, names);
            outlet = tap("process_outlet", Role.PROCESS_OUTLET, false, null, names);
        } else {
            inlet = tap("water_inlet", Role.HOT_WATER_INLET, true, vessel, names);
            outlet = tap("water_outlet", Role.COLD_WATER_OUTLET, false, vessel, names);
        }
    }

    private static Tap tap(String key, Role role, boolean inlet, @Nullable Vessel vessel, HeatControlColumn.Texts names) {
        String label = names.get("vessel.role." + role.name().toLowerCase(Locale.ROOT));
        if (vessel == null) return new Tap(key, role, label, inlet, null);
        var shape = vessel.shape();
        var nozzles = shape.nozzles();
        for (var port : ShapeRasterizer.ports(shape)) {
            if (nozzles.get(port.nozzle()).role() != role) continue;
            var cell = port.cell();
            var at = vessel.origin().offset(cell.x(), cell.y(), cell.z());
            var face = Direction.fromDelta(port.dx(), port.dy(), port.dz());
            if (face == null) throw new IllegalStateException("Invalid placed cooling nozzle direction");
            return new Tap(key, role, label, inlet, new Contact(at, face));
        }
        return new Tap(key, role, label, inlet, null);
    }

    Overview view(@Nullable FluidNetwork.MenuData data, @Nullable Instrument.Metadata installed, FlowRateUnit time,
                  HeatControlColumn.Texts texts) {
        var view = data == null ? null : data.view();
        var connections = new ArrayList<Connection>(2);
        var sources = new ArrayList<OverviewSample>(5);
        if (kind == CoolingFigure.Kind.AIR_COOLER) {
            var heat = view == null || view.intervalSeconds() <= 0 ? null : view.heat();
            addAirCoolerTap(inlet, CoolingOverview.airPort(view, inlet.role()), connections, sources, time, texts);
            addAirCoolerTap(outlet, CoolingOverview.airPort(view, outlet.role()), connections, sources, time, texts);
            boolean airMoving = heat != null && heat.fans() != null && heat.fans() > 0;
            return new Overview(new CoolingFigure.Input(kind, connections, Double.NaN, List.of(), null, airMoving),
                    List.copyOf(sources));
        }

        var basin = view == null ? null : view.tank();
        var basinLabel = texts.get("overview.basin_inventory");
        sources.add(new OverviewSample(CoolingFigure.BASIN, CoolingFigure.BASIN, basinLabel, true, basin != null, null));
        double level = basin == null ? Double.NaN : basin.level(view.state());
        var basinTip = List.of(basinLabel, basin == null ? texts.get("overview.waiting")
                : texts.get("overview.fill_height", quantity(level, "m")));
        var nozzles = basin == null ? List.<FluidView.VesselNozzle>of() : basin.nozzles();
        addTowerTap(inlet, nozzles, connections, sources, time, texts);
        addTowerTap(outlet, nozzles, connections, sources, time, texts);
        var rates = view == null || view.tower() == null ? null : view.tower().rates();
        boolean airMoving = rates != null && rates.fill().dryAirFlow() > 0;
        var figure = new CoolingFigure.Input(kind, connections, level / CoolingTower.BASIN_HEIGHT, basinTip,
                levelTransmitter(data, installed, texts), airMoving);
        return new Overview(figure, List.copyOf(sources));
    }

    private static void addAirCoolerTap(Tap tap, @Nullable FluidView.Port port, List<Connection> connections,
                                       List<OverviewSample> sources, FlowRateUnit time, HeatControlColumn.Texts texts) {
        var flow = Flow.UNAVAILABLE;
        FluidView.Port sample = null;
        boolean sampled = false;
        var tip = new ArrayList<String>(2);
        tip.add(tap.label());
        if (port == null) {
            tip.add(texts.get("overview.waiting"));
        } else if (port.massFlow() == 0) {
            flow = Flow.IDLE;
            sampled = true;
            tip.add(texts.get("overview.no_flow"));
        } else {
            // The signed Heat.Port flow follows the internal process passage, from design inlet to design outlet.
            boolean entering = tap.inlet() == (port.massFlow() > 0);
            flow = entering ? Flow.IN : Flow.OUT;
            tip.add(texts.get(entering ? "overview.direction_in" : "overview.direction_out", rate(port, time)));
            // HeatPresentation can publish passage flow without a populated endpoint state to describe its composition.
            if (port.temperature() != null) {
                sample = port;
                sampled = true;
            }
        }
        connections.add(new Connection(tap.key(), tap.inlet(), flow, tip));
        sources.add(new OverviewSample(tap.key(), tap.key(), tap.label(), false, sampled, sample));
    }

    private static void addTowerTap(Tap tap, List<FluidView.VesselNozzle> nozzles, List<Connection> connections,
                                    List<OverviewSample> sources, FlowRateUnit time, HeatControlColumn.Texts texts) {
        var contact = tap.contact();
        var publication = contact == null ? null : nozzles.stream().filter(contact::matches).findFirst().orElse(null);
        var entering = publication == null ? null : publication.entering();
        var leaving = publication == null ? null : publication.leaving();
        boolean sampled = publication != null && publication.sampled();
        var tip = new ArrayList<String>(3);
        tip.add(tap.label());
        if (entering == null && leaving == null) {
            sources.add(new OverviewSample(tap.key(), tap.key(), tap.label(), false, sampled, null));
            tip.add(texts.get(sampled ? "overview.no_flow" : publication != null && !publication.connected()
                    ? "overview.unconnected" : "overview.waiting"));
        }
        if (entering != null) {
            addDirection(sources, tip, tap, entering, true, time, texts);
        }
        if (leaving != null) {
            addDirection(sources, tip, tap, leaving, false, time, texts);
        }
        var flow = entering == null ? leaving != null ? Flow.OUT : sampled ? Flow.IDLE : Flow.UNAVAILABLE
                : leaving == null ? Flow.IN : Flow.BOTH;
        connections.add(new Connection(tap.key(), tap.inlet(), flow, tip));
    }

    private static void addDirection(List<OverviewSample> sources, List<String> tip, Tap tap, FluidView.Port port,
                                     boolean entering, FlowRateUnit time, HeatControlColumn.Texts texts) {
        String direction = entering ? "overview.direction_in" : "overview.direction_out";
        sources.add(new OverviewSample(tap.key() + (entering ? "/in" : "/out"), tap.key(),
                texts.get(direction, tap.label()), false, true, port));
        tip.add(texts.get(direction, rate(port, time)));
    }

    private static String rate(FluidView.Port port, FlowRateUnit time) {
        return quantity(time.display(Math.abs(port.massFlow())), time.unit("kg"));
    }

    private static @Nullable CoolingFigure.Instrument levelTransmitter(@Nullable FluidNetwork.MenuData data,
                                                                      @Nullable Instrument.Metadata installed,
                                                                      HeatControlColumn.Texts texts) {
        var sensor = installed == null ? null : installed.sensors().stream()
                .filter(s -> s.key().mount().equals("level_body")).findFirst().orElse(null);
        if (installed != null && sensor == null) return null;
        var reading = data == null ? null : data.sensors().stream()
                .filter(s -> s.mount().equals("level_body") && (sensor == null || s.instance().equals(sensor.instance())))
                .findFirst().orElse(null);
        if (sensor == null && reading == null) return null;
        String name = texts.get("body_level");
        if (sensor != null) {
            String id = installed.sensorIds().get(sensor.instance());
            if (id != null) name = name + " " + id;
        }
        String value = reading != null && reading.availability() == Instrument.Availability.AVAILABLE
                ? quantity(reading.value(), "m") : texts.get("overview.waiting");
        return new CoolingFigure.Instrument("LT", List.of(name, value));
    }
}
