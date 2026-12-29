package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.DenseLabel;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.VesselFigure;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Flow;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Marker;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Part;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Position;
import com.wormzjl.icheme.client.gui.common.VesselFigure.Side;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.BlanketValveGeometry;
import com.wormzjl.icheme.science.equipment.DesalterPlantPorts;
import com.wormzjl.icheme.science.equipment.EquipmentInstruments;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.GaugePlace;
import com.wormzjl.icheme.science.equipment.ReliefValveGeometry;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.GasBlanket;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.DeviceMeters.quantity;

/** Projects synced placed equipment and a cached publication into the vessel drawing and source selector. */
final class VesselOverviewData {
    static final String INVENTORY = "inventory";
    static final String BLANKET = "blanket";
    static final String RELIEF = "relief";
    private final EquipmentShape shape;
    private final BlockPos origin;
    private final VesselGeometry planned;
    private final List<Nozzle> nozzles;
    private final EquipmentInstruments.Plan instruments;
    private final ShapeRasterizer.Roof roof;
    private final GaugePlace gauge;

    record Overview(VesselFigure.Input figure, List<OverviewSample> sources) {}

    /** A nozzle and the way its role sends a stream ({@code inlet}: true in, false out, null either way). */
    private record Nozzle(String key, String label, String shortLabel, Position position, Side side, @Nullable Boolean inlet) {}

    VesselOverviewData(Vessel vessel, HeatControlColumn.Texts texts, HeatControlColumn.Texts names) {
        shape = vessel.shape();
        origin = vessel.origin();
        planned = shape.fluidGeometry();
        instruments = ShapeRasterizer.instruments(shape);
        roof = ShapeRasterizer.roof(shape);
        gauge = GaugePlace.of(shape);
        var designNozzles = shape.nozzles();
        var staticNozzles = new ArrayList<Nozzle>();
        for (var port : ShapeRasterizer.ports(shape)) {
            var design = designNozzles.get(port.nozzle());
            var cell = port.cell();
            var at = vessel.origin().offset(cell.x(), cell.y(), cell.z());
            var role = design.role().name().toLowerCase(Locale.ROOT);
            var side = nozzleSide(design);
            String caption = names.get("vessel.role." + role);
            // A storage tank's bottom nozzles by what they do and their number, as the plant sheet names them.
            boolean tank = shape.kind() == EquipmentShape.Kind.TANK && design.role() != EquipmentShape.Role.OVERFLOW;
            if (tank) caption = texts.get(design.role() == EquipmentShape.Role.FEED ? "overview.tank_inlet" : "overview.tank_outlet",
                    1 + designNozzles.subList(0, port.nozzle()).stream().filter(n -> n.role() == design.role()).count());
            if (design.role() == EquipmentShape.Role.SIDE)
                caption = texts.get("overview.side_nozzle", caption, port.nozzle() + 1);
            // A desalter's four connections by what joins there: the crude and the wash water in, the desalted crude and
            // the brine out (owner, 2026-12-01: "name the streams better, like water inlet/outlet or oil inlet/outlet").
            var plant = DesalterPlantPorts.of(shape, design.role());
            if (plant != null) caption = texts.get("overview.desalter." + plant.name().toLowerCase(Locale.ROOT));
            String marker = tank ? caption : switch (design.role()) {
                case VAPOUR_OUTLET -> texts.get("overview.vapour_out");
                case LIQUID_OUTLET -> texts.get("overview.liquid_out");
                case BOOT_DRAIN -> texts.get("overview.boot_drain");
                case OVERFLOW -> caption;
                case SIDE -> Integer.toString(port.nozzle() + 1);
                default -> caption;
            };
            if (plant != null) marker = texts.get("overview.desalter." + plant.name().toLowerCase(Locale.ROOT) + ".short");
            var face = net.minecraft.core.Direction.fromDelta(port.dx(), port.dy(), port.dz());
            if (face == null) throw new IllegalStateException("Invalid placed nozzle direction");
            staticNozzles.add(new Nozzle(key(at, face.name()), caption, marker, project(design.base()), side,
                    plant != null ? Boolean.valueOf(plant.inlet()) : design.role().inlet()));
        }
        nozzles = List.copyOf(staticNozzles);
    }

    Overview view(@Nullable FluidNetwork.MenuData data, @Nullable Instrument.Metadata installed,
                  DenseLabel.Reading dense, TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit time,
                  HeatControlColumn.Texts texts) {
        var view = data == null ? null : data.view();
        var tank = view == null ? null : view.tank();
        var state = inventory(data);
        var geometry = tank == null ? planned : tank.geometry();
        var volumes = state == null ? new double[3] : state.phaseVolumes();
        boolean known = tank != null;
        double height = known ? tank.level(state, dense.row() >= 0 ? dense.weight() : Double.NaN) : Double.NaN;
        double solidVolume = state == null ? 0 : state.solids().volume();
        double interfaceLevel = Double.NaN;
        boolean organicBelow = false;
        if (state != null && dense.row() < 0 && volumes[0] > 0 && volumes[1] > 0) {
            var moles = state.phaseMoles();
            var weights = data.molecularWeights();
            double organicMass = 0, aqueousMass = 0;
            for (int i = 0; i < weights.size(); i++) {
                organicMass += moles[0][i] * weights.get(i);
                aqueousMass += moles[1][i] * weights.get(i);
            }
            organicBelow = organicMass * volumes[1] > aqueousMass * volumes[0];
            double lowerVolume = volumes[organicBelow ? 0 : 1];
            interfaceLevel = geometry.heightAt(lowerVolume + solidVolume * (lowerVolume / (volumes[0] + volumes[1])));
        }
        double roofHeight = roof != null && known ? roof.underside(height) : Double.NaN;
        var contents = new VesselFigure.Contents(known, volumes[2] > 0, dense.row() >= 0, volumes[0], volumes[1],
                dense.row() >= 0 ? volumes[dense.row()] : 0, List.of(), roofHeight, solidVolume, organicBelow);
        var words = new VesselFigure.Texts(texts.get("overview.inventory"), texts.get("overview.vapour"),
                texts.get("overview.organic"), texts.get("overview.aqueous"), texts.get("phase.dense"),
                texts.get("overview.unsettled"), texts.get("overview.empty"), texts.get("overview.waiting"),
                heightReadout(texts, "overview.fill_height", height),
                heightReadout(texts, "overview.interface_height", interfaceLevel), texts.get("overview.bottom_datum"));

        var markers = new ArrayList<Marker>();
        var sources = new ArrayList<OverviewSample>();
        sources.add(new OverviewSample(INVENTORY, INVENTORY, texts.get("overview.inventory"), true, known, null));
        var published = new LinkedHashMap<String, FluidView.VesselNozzle>();
        if (tank != null) for (var port : tank.nozzles()) {
            var cell = port.cell();
            published.put(key(new BlockPos(cell.x(), cell.y(), cell.z()), port.face().name()), port);
        }
        for (var nozzle : nozzles) {
            var sample = published.get(nozzle.key());
            var entering = sample == null ? null : sample.entering();
            var leaving = sample == null ? null : sample.leaving();
            boolean sampled = sample != null && sample.sampled();
            addSources(sources, nozzle.key(), nozzle.label(), sample, texts, nozzle.inlet());
            Flow flow = entering != null ? leaving == null ? Flow.IN : Flow.BOTH
                    : leaving != null ? Flow.OUT : sample != null && sample.connected() ? Flow.IDLE : Flow.UNATTACHED;
            var hint = new ArrayList<>(List.of(nozzle.label()));
            if (entering != null) hint.add(texts.get("overview.direction_in", quantity(time.display(entering.massFlow()), time.unit("kg"))));
            if (leaving != null) hint.add(texts.get("overview.direction_out", quantity(time.display(leaving.massFlow()), time.unit("kg"))));
            if (entering == null && leaving == null)
                hint.add(texts.get(sampled ? "overview.no_flow" : flow == Flow.IDLE ? "overview.waiting" : "overview.unconnected"));
            markers.add(new Marker(nozzle.key(), Part.NOZZLE, nozzle.position(), nozzle.side(), flow, nozzle.shortLabel(), hint));
        }
        addInstruments(markers, data, installed, height, temperature, pressure, texts);
        if (data != null) addValves(markers, sources, published, data, installed, pressure, time, texts);
        double shellHeight = roof == null ? geometry.height() : shape.tangentLength();
        var boot = shape.bootPlace();
        double bootCenter = boot == null ? .5 : 1 - boot.station() / shape.overallLength();
        return new Overview(new VesselFigure.Input(geometry, contents, markers, words, shellHeight, bootCenter), List.copyOf(sources));
    }

    /**
     * What {@code data}'s vessel holds for its figure and its inventory card: the view's state, else a boiler drum's contents
     * from its page ({@link FluidView.Boiler#drumState}: the drum is no island node and publishes no state); null for none.
     */
    static FluidView.@Nullable State inventory(FluidNetwork.@Nullable MenuData data) {
        var view = data == null ? null : data.view();
        if (view == null) return null;
        if (view.state() != null || view.boiler() == null || view.tank() == null) return view.state();
        return view.boiler().drumState(view.tank().geometry(), data.molecularWeights());
    }

    private static String heightReadout(HeatControlColumn.Texts texts, String key, double height) {
        return Double.isFinite(height) ? texts.get(key, quantity(height, "m").replace(' ', '\u00a0')) : "";
    }

    private void addInstruments(List<Marker> markers, @Nullable FluidNetwork.MenuData data,
                                @Nullable Instrument.Metadata installed, double height, TemperatureUnit temperature,
                                PressureUnit pressure, HeatControlColumn.Texts texts) {
        Map<String, Sensor.Reading> digital = new LinkedHashMap<>();
        if (data != null) for (var reading : data.sensors()) digital.put(reading.mount(), reading);
        for (var probe : instruments.probes()) {
            var reading = digital.get(probe.id());
            var sensor = installed == null ? null : installed.sensors().stream().filter(s -> s.key().mount().equals(probe.id())).findFirst().orElse(null);
            var analogue = installed == null ? null : installed.installed().stream().filter(s -> s.key().mount().equals(probe.id())).findFirst().orElse(null);
            if (reading == null && sensor == null && analogue == null) continue;
            String kind = switch (probe.quantity()) {
                case PRESSURE -> "pressure_probe";
                case TEMPERATURE -> "temperature_probe";
                case LEVEL -> probe.id().equals("level_boot") ? "boot_level" : "body_level";
                default -> "";
            };
            if (kind.isEmpty()) continue;
            String label = switch (probe.quantity()) { case PRESSURE -> "PT"; case TEMPERATURE -> "TT"; default -> "LT"; };
            if (analogue != null && reading == null && sensor == null) label = probe.quantity() == EquipmentInstruments.Quantity.PRESSURE ? "PG" : "TG";
            String name = texts.get(kind);
            String value = texts.get("overview.waiting");
            if (reading != null && reading.availability() == Instrument.Availability.AVAILABLE) {
                value = switch (reading.kind()) {
                    case PRESSURE -> pressure.format(reading.value());
                    case TEMPERATURE -> quantity(temperature.display(reading.value()), temperature.symbol());
                    case LEVEL -> quantity(reading.value(), "m");
                    default -> value;
                };
            } else if (analogue != null && data != null) {
                var view = data.view();
                var tank = view.tank();
                if (probe.quantity() == EquipmentInstruments.Quantity.PRESSURE && tank != null) {
                    var readingPressure = probe.id().equals("pressure_top") ? tank.topPressure() : tank.bottomPressure();
                    if (readingPressure != null) value = pressure.format(readingPressure);
                } else if (probe.quantity() == EquipmentInstruments.Quantity.TEMPERATURE && view.state() != null) {
                    value = quantity(temperature.display(view.state().temperature()), temperature.symbol());
                }
            }
            if (sensor != null && installed != null) {
                String id = installed.sensorIds().get(sensor.instance());
                if (id != null) name = name + " " + id;
            }
            var point = project(shape.transform().local(probe.centre()));
            var side = probe.top() || shape.kind() == EquipmentShape.Kind.SPHERE ? Side.TOP
                    : probe.id().equals("level_boot") ? Side.BOTTOM : point.u() < .5 ? Side.LEFT : Side.RIGHT;
            markers.add(new Marker(probe.id(), Part.INSTRUMENT, point, side, Flow.IDLE, label, List.of(name, value)));
        }
        if (gauge != null && installed != null && installed.levelGauge()) {
            var low = project(new double[]{gauge.x(), gauge.low(), gauge.z()});
            var high = project(new double[]{gauge.x(), gauge.high(), gauge.z()});
            markers.add(new Marker("tank_level", Part.INSTRUMENT, low, Side.RIGHT, Flow.IDLE, "LG",
                    List.of(texts.get("overview.level_gauge"), quantity(height, "m")), high));
        }
    }

    private void addValves(List<Marker> markers, List<OverviewSample> sources, Map<String, FluidView.VesselNozzle> published,
                           FluidNetwork.MenuData data, @Nullable Instrument.Metadata installed,
                           PressureUnit pressure, FlowRateUnit time, HeatControlColumn.Texts texts) {
        if (data.controls().blanket() > 0) {
            var valve = BlanketValveGeometry.of(shape);
            double setting = data.controls().blanket();
            if (valve != null) addValveSources(sources, published, valve.cell(), valve.face(), texts.get("overview.blanket_supply"), texts, true);
            if (valve != null) markers.add(new Marker(BLANKET, Part.ACCESSORY, project(shape.transform().local(valve.foot())),
                    Side.TOP, Flow.IDLE, "GB", List.of(texts.get("accessory.blanket.group"),
                    texts.get("accessory.blanket.pad", pressure.number(setting), pressure.symbol()),
                    texts.get("accessory.blanket.vent", pressure.number(GasBlanket.ventPressure(setting)), pressure.symbol()))));
        }
        if (data.controls().relief() > 0) {
            var face = installed == null ? null : installed.reliefFace();
            var valve = face == null ? ReliefValveGeometry.of(shape) : ReliefValveGeometry.of(shape,
                    face.getStepX() == 0 ? 2 : 0, face.getStepX() == 0 ? face.getStepZ() : face.getStepX());
            var reading = data.view().relief();
            if (valve != null) addValveSources(sources, published, valve.cell(), valve.face(), texts.get("overview.relief_discharge"), texts, false);
            if (valve != null) markers.add(new Marker(RELIEF, Part.ACCESSORY, project(shape.transform().local(valve.foot())),
                    Side.TOP, reading != null && reading.massFlow() > 0 ? Flow.OUT : Flow.IDLE, "PSV",
                    List.of(texts.get("accessory.relief.group"),
                            texts.get("accessory.relief.opens", pressure.number(data.controls().relief()), pressure.symbol()),
                            reading == null ? texts.get("overview.waiting")
                                    : texts.get(reading.open() ? "accessory.relief.open" : "accessory.relief.piped")
                                    + " · " + quantity(time.display(reading.massFlow()), time.unit("kg")))));
        }
    }

    private void addValveSources(List<OverviewSample> sources, Map<String, FluidView.VesselNozzle> published,
                                 int[] cell, int[] direction, String label, HeatControlColumn.Texts texts, boolean inlet) {
        var face = net.minecraft.core.Direction.fromDelta(direction[0], direction[1], direction[2]);
        if (face == null) return;
        String key = key(origin.offset(cell[0], cell[1], cell[2]), face.name());
        addSources(sources, key, label, published.get(key), texts, inlet);
    }

    static void addSources(List<OverviewSample> sources, String key, String label, @Nullable FluidView.VesselNozzle sample,
                           HeatControlColumn.Texts texts) {
        addSources(sources, key, label, sample, texts, null);
    }

    /**
     * A nozzle's streams under its name: alone where the stream goes the way its role sends it ({@code inlet}), with In or
     * Out where the role sends either way or the stream runs against it.
     */
    static void addSources(List<OverviewSample> sources, String key, String label, @Nullable FluidView.VesselNozzle sample,
                           HeatControlColumn.Texts texts, @Nullable Boolean inlet) {
        if (sample == null || sample.entering() == null && sample.leaving() == null) {
            sources.add(new OverviewSample(key, key, label, false, sample != null && sample.sampled(), null));
            return;
        }
        if (sample.entering() != null)
            sources.add(new OverviewSample(key + "/in", key, Boolean.TRUE.equals(inlet) ? label
                    : texts.get("overview.direction_in", label), false, true, sample.entering()));
        if (sample.leaving() != null)
            sources.add(new OverviewSample(key + "/out", key, Boolean.FALSE.equals(inlet) ? label
                    : texts.get("overview.direction_out", label), false, true, sample.leaving()));
    }



    private Position project(double[] local) {
        double axis = shape.width() / 2.0;
        if (shape.orientation().horizontal())
            return new Position(1 - local[1] / shape.overallLength(), (local[0] - axis + shape.diameter() / 2) / planned.height());
        double bottom = switch (shape.kind()) {
            case TANK -> 0;
            case SPHERE -> shape.support();
            default -> shape.topElevation() - planned.height();
        };
        return new Position(.5 + (local[0] - axis) / shape.diameter(), (local[1] - bottom) / planned.height());
    }

    private Side nozzleSide(EquipmentShape.Nozzle nozzle) {
        int axis = nozzle.axis(), sign = nozzle.sign();
        if (shape.orientation().horizontal()) return switch (axis) {
            case 0 -> sign > 0 ? Side.TOP : Side.BOTTOM;
            case 1 -> sign > 0 ? Side.LEFT : Side.RIGHT;
            default -> sign > 0 ? Side.REAR : Side.FRONT;
        };
        return switch (axis) {
            case 0 -> sign > 0 ? Side.RIGHT : Side.LEFT;
            case 1 -> sign > 0 ? Side.TOP : Side.BOTTOM;
            default -> sign > 0 ? Side.REAR : Side.FRONT;
        };
    }

    private static String key(BlockPos cell, String face) {
        return cell.getX() + ":" + cell.getY() + ":" + cell.getZ() + ":" + face;
    }
}
