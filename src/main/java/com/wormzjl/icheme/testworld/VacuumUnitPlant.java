package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.EjectorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.SteamEjector;
import com.wormzjl.icheme.science.machine.VacuumPump;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.wormzjl.icheme.testworld.CrudeUnitPlant.extent;

/**
 * The test world's vacuum unit (batch 2026-12-22-test-world-vacuum-unit): two thirds of the crude unit's residue through a charge
 * pump and a fired heater into a column at 10 kPa, a steam-stripped fuels column with two side draws, each on its pumparound. A
 * steam ejector between the column and its condenser holds the vacuum on 10 bar steam, as most vacuum columns' do (the owner's
 * "try use the steam ejector", 2026-12-22); the review worlds build it on a vacuum pump on the receiver too. The column's own
 * liquids leave through a pump each: light and heavy vacuum gas oil, vacuum residue; slop oil leaves on the reflux pump, and the
 * sour water on the ejector's discharge, or on a pump of its own behind a vacuum pump. The process simulator sizes it on its own
 * sheet ({@link #sized}), and the crude unit's rig builds and starts it ({@link CrudeUnitPlant.Rig} on {@link #options}).
 *
 * <p>The numbers, from the sheet: 63.9 kg/s of residue at 200 °C, fired to 420 °C at 2 bar, which flashes into the column at
 * about 385 °C and 13.6 kPa; 2.0 kg/s of slop oil, 11.3 of light and 15.1 of heavy gas oil, 35.5 of vacuum residue; the condenser
 * takes 3.4 MW and the pumparounds 10 and 13.4 MW. Two thirds of the residue, not all of it: the feed valve's vapour runs at about
 * 72 m/s in the widest nozzle, which leaves the 20 % spare under the world's 100 m/s cap; the whole residue would not.
 */
public final class VacuumUnitPlant {
    private VacuumUnitPlant() {}

    /** The rig's names of the residue's supply line and of the line from the charge pump to the heater. */
    public static final String FEED = "VACUUM FEED", PUMPED = "residue 1";
    /** The sheet's units and its other streams. */
    private static final String TOWER = "T-201", CHARGE_PUMP = "P-201", HEATER = "H-201";
    /** The share of the crude unit's residue the unit takes. */
    public static final double SHARE = 2.0 / 3;
    /** The trays, the feed's stage, each draw's tray and its pumparound's return: two trays of each pumparound's own, as its nozzles need. */
    private static final int STAGES = 12, FEED_STAGE = 10, LVGO_TRAY = 3, LVGO_RETURN = 1, HVGO_TRAY = 7, HVGO_RETURN = 5;
    /** The top's pressure and a tray's drop, Pa; the condenser, K; the organic reflux ratio, without which the top trays run dry. */
    private static final double TOP = 10_000, TRAY_DROP = 400, CONDENSER = 313.15, REFLUX = .5;
    /** The gas oils drawn, a share of the feed's moles each; the stripping steam, a share of its mass, and its temperature, K; the pumparounds, W per kg/s of feed. */
    private static final double LVGO_SHARE = .28, HVGO_SHARE = .30, STEAM_SHARE = .01, STEAM_TEMPERATURE = 433.15, LVGO_DUTY = 1.568e5, HVGO_DUTY = 2.091e5;
    /**
     * The heater's coil outlet, K and Pa: 420 °C, near the top of a vacuum heater's usual range, at 2 bar. The coils pass the stream
     * nearly all liquid (7 % vapour): at the flash zone's own pressure they would choke on it. The feed valve lets it down.
     */
    public static final double COIL_OUTLET = 693.15, COIL_PRESSURE = 2e5;
    /** The charge pump's discharge and the product pumps', Pa: over the heater's coils and valve; over the products' valves to the atmosphere. */
    public static final double CHARGE_PRESSURE = 4e5, PRODUCT_PRESSURE = 4e5;
    /** The sheet's typed coil drops, Pa, which Size all replaces with the built coils'. */
    private static final double RADIANT_DROP = 1e5, CONVECTION_DROP = .5e5;
    /**
     * What the ejector or the vacuum pump takes at the column's top pressure at the least, m³/h: the least ejector, of a 0.05 m
     * suction, takes 424, a one-stage liquid ring's second model 233. The sheet's column vents nothing (its residue holds no gas
     * the condenser leaves), so no load sizes it; a real unit's load is the air that leaks in.
     */
    private static final double VACUUM_CAPACITY = 200;
    /** The ejector's motive steam: {@link SteamEjector#RATED_MOTIVE}, 20 K over its saturation, K; its line's bore, m. */
    public static final double MOTIVE_TEMPERATURE = 473.15, MOTIVE_BORE = .05;
    /** The products by the rig's line name, their column ports and pumps on the sheet; the distillate leaves on the reflux pump. */
    private static final Map<String, String[]> PRODUCTS = products();

    private static Map<String, String[]> products() {
        var out = new LinkedHashMap<String, String[]>();
        out.put("water", new String[]{"SOUR WATER", "P-205"});
        out.put("draw1", new String[]{"LVGO", "P-206"});
        out.put("draw2", new String[]{"HVGO", "P-207"});
        out.put(CrudeUnitPlant.BOTTOMS, new String[]{"VACUUM RESIDUE", "P-208"});
        return out;
    }

    /** The station's readings by name, of the sensors {@link #station} fits, and of those it plots. */
    static final String FEED_FLOW = "Residue feed", HEATER_OUTLET = "Heater outlet", COLUMN_TOP = "Column top", REFLUX_DRUM = "Reflux drum", COLUMN_DP = "Column differential pressure";
    static final List<String> TRENDS = List.of(FEED_FLOW, HEATER_OUTLET, COLUMN_TOP, REFLUX_DRUM);

    /**
     * The unit's Control station ({@link UnitStation}) with its sensors fitted at the build, as the crude unit's ({@link YardStation}): the
     * residue's flow, the heater's outlet, the column's top pressure, the reflux drum's level and each product's flow. It is cabled at the end of
     * the unit's settings ({@link ColumnTestWorld.Start}).
     */
    static UnitStation station(CrudeUnitPlant.Rig rig) {
        var plant = rig.plant;
        var readings = new LinkedHashMap<String, java.util.UUID>();
        var streams = new LinkedHashMap<BlockPos, String>();
        fit(plant, readings, FEED_FLOW, YardStation.straight(plant, rig.routes.get(PUMPED), true), com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW);
        fit(plant, readings, HEATER_OUTLET, YardStation.straight(plant, rig.routes.get(CrudeUnitPlant.CHARGE), false), com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE);
        fit(plant, readings, COLUMN_TOP, YardStation.straight(plant, rig.routes.get("overhead"), true), com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE);
        fit(plant, readings, REFLUX_DRUM, plant.drum == null ? null : plant.drum.controller(), com.wormzjl.icheme.runtime.instrument.Sensor.Kind.LEVEL);
        rig.ends.forEach((line, at) -> {
            var name = stream(line);
            streams.put(at, name);
            if (rig.sinks.contains(at) && !line.equals("offgas")) fit(plant, readings, name, YardStation.beside(plant, at), com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW);
        });
        return UnitStation.build("vacuum", plant, () -> {
            var column = PlantBuilder.port(plant, plant.column.origin(), com.wormzjl.icheme.science.equipment.CableMedium.DATA);
            if (column != null) readings.put(COLUMN_DP, YardKit.builtIn(column, "differential_pressure"));
            return new UnitStation.Shown(readings, rig.motors, YardKit.named(plant, null, streams), null, null, List.of());
        }, TRENDS, false);
    }

    private static void fit(PlantBuilder plant, Map<String, java.util.UUID> readings, String name, @org.jetbrains.annotations.Nullable BlockPos host, com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind) {
        var id = host == null ? null : YardKit.fit(plant, host, kind, name);
        if (id != null) readings.put(name, id);
        else com.wormzjl.icheme.IChemE.LOGGER.warn("unit_station unit=vacuum sensor={}: no place for it", name);
    }

    /** The name the station shows for the rig's line {@code line}. */
    private static String stream(String line) {
        return switch (line) {
            case FEED -> FEED_FLOW;
            case "distillate" -> "Slop oil";
            case "draw1" -> "Light vacuum gas oil";
            case "draw2" -> "Heavy vacuum gas oil";
            case CrudeUnitPlant.BOTTOMS -> "Vacuum residue";
            case "water" -> "Sour water";
            case "offgas" -> "Offgas";
            case "steam1" -> "Stripping steam";
            default -> line.startsWith("fuel") ? "Fuel gas" : YardKit.lineLabel(line);
        };
    }

    /** A unit and where it stands, an offset from the column's origin. */
    public record Unit(EquipmentShape shape, BlockPos at) {
        Vessel place(PlantBuilder plant) {
            return plant.place(shape, at.getX(), at.getY(), at.getZ());
        }
    }

    /**
     * What a vacuum unit's rig builds beyond a column's own members ({@link CrudeUnitPlant.Options#vacuum}): the column's skirt, m; the charge pump and
     * its discharge, Pa, which its drive holds; the heaters and their coil outlet, K; the residue's supply, K and its bore, m; a
     * heater's fuel line's bore, m; what holds the vacuum, a steam ejector between the column and its condenser or a vacuum pump on
     * the receiver; the pump of each product that leaves through its own, by the rig's line name ({@code water}, {@code drawN},
     * {@code bottoms}).
     */
    public record Vacuum(int skirt, Unit chargePump, double chargePressure, List<Unit> heaters, double coilOutlet, double feedTemperature, double feedBore, double fuelBore,
                         Unit holder, Map<String, Unit> productPumps) {
        public Vacuum {
            heaters = List.copyOf(heaters);
            productPumps = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(productPumps));
        }

        /** What holds the vacuum, by {@link #holder}'s kind. */
        public ColumnComponents.Vacuum kind() {
            return switch (holder.shape().kind()) {
                case EJECTOR -> ColumnComponents.Vacuum.EJECTOR;
                case DRY_SCREW_PUMP -> ColumnComponents.Vacuum.DRY_SCREW;
                default -> ColumnComponents.Vacuum.LIQUID_RING;
            };
        }
    }

    /** The unit as the process simulator sizes it: {@link CrudeUnitPlant.SizedPlant}'s members for this column, its product pumps by line name; {@code vacuum}: what its sheet's column holds its vacuum with. */
    public record Sized(ColumnComponents.Vacuum vacuum, V3ColumnInput input, EquipmentShape condenser, int condensers, EquipmentShape receiver, EquipmentShape refluxPump, List<EquipmentShape> coolers,
                        List<EquipmentShape> pumps, EquipmentShape chargePump, EquipmentShape heater, int heaters, double fuelBore, Map<String, EquipmentShape> productPumps,
                        Map<String, Double> bores, Map<String, Double> lines, double feedTemperature, ColumnDesignSpecs designSpecs, byte[] simulatorCase) {
        public Sized {
            coolers = List.copyOf(coolers);
            pumps = List.copyOf(pumps);
            productPumps = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(productPumps));
            bores = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(bores));
            lines = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(lines));
            simulatorCase = simulatorCase.clone();
        }

        @Override
        public byte[] simulatorCase() {
            return simulatorCase.clone();
        }
    }

    /** The test world's unit on {@code residue}, the crude unit's: {@link #sized(MaterialCatalog, CrudeUnitPlant.Residue, ColumnComponents.Vacuum)} on a steam ejector. */
    public static Sized sized(MaterialCatalog catalog, CrudeUnitPlant.Residue residue) {
        return sized(catalog, residue, ColumnComponents.Vacuum.EJECTOR);
    }

    /** The sizes on {@code residue}, the crude unit's, its vacuum on {@code vacuum}: the sheet run, then Size all, as {@link CrudeUnitPlant#sized}. */
    public static Sized sized(MaterialCatalog catalog, CrudeUnitPlant.Residue residue, ColumnComponents.Vacuum vacuum) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        return MaterialRuntime.with(catalog, network, () -> sizing(catalog, network, residue, vacuum));
    }

    /** Whether product {@code line} leaves through a pump of its own: every one, but the sour water of a receiver behind an ejector, which stands at the ejector's discharge. */
    private static boolean lifted(String line, ColumnComponents.Vacuum vacuum) {
        return vacuum.pump() || !line.equals("water");
    }

    /** The column's input on {@link #SHARE} of {@code residue}, its feed at the heater's coil outlet and its diameter still to size. */
    private static V3ColumnInput input(MaterialCatalog catalog, FlowThermo thermo, CrudeUnitPlant.Residue residue) {
        var template = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(catalog.presets().column(catalog.presets().network().defaultColumnPreset()), catalog);
        V3ComponentBasis basis = template.componentBasis();
        double[] feed = new double[basis.componentCount()];
        double total = 0, mass = 0;
        var components = thermo.model().components();
        for (int c = 0; c < feed.length; c++) {
            feed[c] = SHARE * residue.amounts().getOrDefault(basis.componentId(c), 0.0);
            total += feed[c];
            mass += feed[c] * thermo.molarMass(components.indexOf(basis.componentId(c)));
        }
        return new V3ColumnInput(template.schemaVersion(), template.packageId(), template.assayId(), basis, feed, COIL_OUTLET, STAGES, FEED_STAGE, TOP, TRAY_DROP,
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(CONDENSER), new V3ColumnSpecification.OrganicRefluxRatio(REFLUX), new V3ColumnSpecification.ReboilerDuty(0)),
                List.of(new V3SideDrawSpec(LVGO_TRAY, LVGO_SHARE * total), new V3SideDrawSpec(HVGO_TRAY, HVGO_SHARE * total)),
                List.of(new V3SteamFeedSpec(STAGES + 1, STEAM_SHARE * mass / thermo.waterMass(), STEAM_TEMPERATURE)),
                List.of(new V3PumparoundSpec(LVGO_RETURN, LVGO_TRAY, -LVGO_DUTY * mass, V3PumparoundSpec.Split.UNIFORM),
                        new V3PumparoundSpec(HVGO_RETURN, HVGO_TRAY, -HVGO_DUTY * mass, V3PumparoundSpec.Split.UNIFORM)), 8);
    }

    private static Flowsheet sheet(MaterialCatalog catalog, String network, FlowThermo thermo, V3ColumnInput input, Params column, CrudeUnitPlant.Residue residue) {
        var door = ColumnDoor.of(column);
        var units = new ArrayList<Flowsheet.Unit>();
        var streams = new ArrayList<Flowsheet.Stream>();
        units.add(new Flowsheet.Unit(TOWER, "column", TOWER, 372, 20, column));
        units.add(new Flowsheet.Unit(CHARGE_PUMP, "pump", CHARGE_PUMP, 60, 200, outlet(CHARGE_PRESSURE)));
        units.add(new Flowsheet.Unit(HEATER, "fired_heater", HEATER, 200, 200, CrudeUnitPlant.json("{\"coils\":\"series\",\"target\":\"outlet\",\"temperature\":" + COIL_OUTLET + ",\"radiant_drop\":"
                + RADIANT_DROP + ",\"convection_drop\":" + CONVECTION_DROP + ",\"" + FiredHeaterUnit.PRESSURE + "\":" + COIL_PRESSURE + "}")));
        var amounts = new LinkedHashMap<String, Double>();
        residue.amounts().forEach((id, n) -> amounts.put(id, SHARE * n));
        // The residue's own contents (sulfur, nitrogen, metals, the salt the desalter left), each on the compound it came on, as the world's residue carries them.
        var contents = residue.contents().isEmpty() ? null
                : new Flowsheet.Crude(CrudeUnitPlant.RESIDUE, Map.of(), new com.google.gson.JsonObject(), Map.of(), residue.contents());
        streams.add(new Flowsheet.Stream(FEED, FEED, null, new Flowsheet.End(CHARGE_PUMP, "in"),
                new Flowsheet.Feed(residue.temperature(), CrudeUnitPlant.CRUDE_SUPPLY, amounts, List.of(), new com.google.gson.JsonObject(), contents)));
        streams.add(stream(PUMPED, new Flowsheet.End(CHARGE_PUMP, "out"), new Flowsheet.End(HEATER, "a")));
        streams.add(stream(CrudeUnitPlant.CHARGE, new Flowsheet.End(HEATER, "b"), new Flowsheet.End(TOWER, ColumnUnit.FEED)));
        streams.add(stream("VENT", new Flowsheet.End(TOWER, ColumnUnit.OVERHEAD), null));
        streams.add(stream("SLOP OIL", new Flowsheet.End(TOWER, ColumnUnit.DISTILLATE), null));
        int y = 20;
        for (var product : PRODUCTS.entrySet()) {
            String name = product.getValue()[0], pump = product.getValue()[1];
            String port = switch (product.getKey()) {
                case "water" -> ColumnUnit.WATER;
                case CrudeUnitPlant.BOTTOMS -> ColumnUnit.BOTTOMS;
                default -> ColumnUnit.drawPort(door.draws().get(Integer.parseInt(product.getKey().substring("draw".length())) - 1));
            };
            if (!lifted(product.getKey(), door.ejector().vacuum())) {
                streams.add(stream(name, new Flowsheet.End(TOWER, port), null));
                continue;
            }
            units.add(new Flowsheet.Unit(pump, "pump", pump, 700, y += 70, outlet(PRODUCT_PRESSURE)));
            streams.add(stream(name + " suction", new Flowsheet.End(TOWER, port), new Flowsheet.End(pump, "in")));
            streams.add(stream(name, new Flowsheet.End(pump, "out"), null));
        }
        return new Flowsheet(new Flowsheet.Basis(network, catalog.requirePackage(network).revision(), thermo.model().components()), units, streams, FlowsheetSolver.Settings.DEFAULT);
    }

    private static Params outlet(double pressure) {
        return CrudeUnitPlant.json("{\"target\":\"outlet\",\"pressure\":" + pressure + "}");
    }

    private static Flowsheet.Stream stream(String id, Flowsheet.End from, Flowsheet.End to) {
        return new Flowsheet.Stream(id, id, from, to, null);
    }

    private static Sized sizing(MaterialCatalog catalog, String network, CrudeUnitPlant.Residue residue, ColumnComponents.Vacuum vacuum) {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(catalog, network), catalog, network, () -> {
        });
        var input = input(catalog, thermo, residue);
        var door = ColumnDoor.from(input, ColumnComponents.Condenser.EXCHANGER).json().deepCopy();
        door.addProperty(ColumnDoor.VACUUM, vacuum.name());
        var sheet = sheet(catalog, network, thermo, input, new Params(door), residue);
        var run = CrudeUnitPlant.steady(FlowsheetEngine.run(sheet, catalog, () -> {
        }, null, FlowsheetSolver.Progress.NONE), "vacuum unit's run");
        var all = Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE);
        CrudeUnitPlant.steady(all.run(), "vacuum unit's sized re-run");
        var sized = all.sized();
        for (var unit : sized.units().entrySet()) {
            var size = unit.getValue().size();
            var shape = size == null ? null : UnitSize.built(size);
            IChemE.LOGGER.info("vacuum_unit sizing unit=\"{}\" count={} shape={} lamp={} off_green={}", unit.getKey(), size == null ? 0 : size.count(),
                    shape == null ? "none" : CrudeUnitPlant.describe(shape), unit.getValue().rating().lamp(), CrudeUnitPlant.offGreen(unit.getValue().rating()));
        }
        for (var stream : all.run().streams().entrySet())
            IChemE.LOGGER.info("vacuum_unit sizing stream=\"{}\" kg_s={} C={} kPa={}", stream.getKey(), String.format(Locale.ROOT, "%.2f", stream.getValue().mass()),
                    String.format(Locale.ROOT, "%.1f", stream.getValue().temperature() - 273.15), String.format(Locale.ROOT, "%.1f", stream.getValue().pressure() / 1000));

        double diameter = ((ColumnSizing.Size) CrudeUnitPlant.require(sized, TOWER).size()).diameter();
        var condenser = (ExchangerSizing.Size) member(sized, "condenser").size();
        var receiver = (DrumSizing.Size) member(sized, "receiver").size();
        var coolers = new ArrayList<EquipmentShape>();
        var pumps = new ArrayList<EquipmentShape>();
        var lines = new LinkedHashMap<String, Double>();
        lines.put("overhead", bore(sized, SheetSizing.member(TOWER, "overhead")));
        lines.put("receiver out", bore(sized, SheetSizing.member(TOWER, "receiver out")));
        lines.put("reflux", Math.max(bore(sized, SheetSizing.member(TOWER, "pump out")), bore(sized, SheetSizing.member(TOWER, "reflux"))));
        int j = 0;
        for (var pumparound : ColumnDoor.of(new Params(door)).pumparounds()) {
            var cooler = (ExchangerSizing.Size) member(sized, SheetSizing.PumparoundMember.name(pumparound.id(), SheetSizing.PumparoundMember.COOLER)).size();
            if (cooler.shells() != 1) throw new IllegalStateException("Pumparound " + pumparound.id() + "'s cooler is sized at " + cooler.shells() + " shells: the rig places one");
            coolers.add(cooler.shape());
            pumps.add(CrudeUnitPlant.pump(member(sized, SheetSizing.PumparoundMember.name(pumparound.id(), "pump"))));
            String name = "pa" + ++j;
            lines.put(name + " draw", bore(sized, SheetSizing.member(TOWER, SheetSizing.PumparoundMember.name(pumparound.id(), "draw"))));
            lines.put(name + " return", bore(sized, SheetSizing.member(TOWER, SheetSizing.PumparoundMember.name(pumparound.id(), "return"))));
            lines.put(name + " water", water(-pumparound.duty()));
        }
        var report = all.run().reports().get(TOWER).readings();
        lines.put(CrudeUnitPlant.CONDENSER_WATER, water(Math.abs(report.getOrDefault("condenser", 0.0))));
        lines.put(PUMPED, bore(sized, PUMPED));
        lines.put(CrudeUnitPlant.CHARGE, bore(sized, CrudeUnitPlant.CHARGE));
        var productPumps = new LinkedHashMap<String, EquipmentShape>();
        var bores = new LinkedHashMap<String, Double>();
        bores.put("distillate", bore(sized, "SLOP OIL"));
        for (var product : PRODUCTS.entrySet()) {
            bores.put(product.getKey(), bore(sized, product.getValue()[0]));
            if (!lifted(product.getKey(), vacuum)) continue;
            productPumps.put(product.getKey(), CrudeUnitPlant.pump(CrudeUnitPlant.require(sized, product.getValue()[1])));
            lines.put(product.getKey() + " suction", bore(sized, product.getValue()[0] + " suction"));
        }
        if (!(CrudeUnitPlant.require(sized, HEATER).size() instanceof HeaterSizing.Size heater)) throw new IllegalStateException("The heater's size is not a fired heater's");
        double duty = duty(all.run().streams().get(PUMPED), all.run().streams().get(CrudeUnitPlant.CHARGE));
        // The column stands on its feed as it flashes into it: the coil outlet's enthalpy at the flash zone's pressure.
        double feed = report.get("feed_temperature");
        var built = new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(), feed, input.stageCount(),
                input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(), input.specifications(), input.sideDraws(), input.steamFeeds(), input.pumparounds(), diameter);
        IChemE.LOGGER.info("vacuum_unit sizing column diameter_m={} feed_C={} condenser_MW={} heater_MW={} heaters={} bores={} lines={}", diameter, String.format(Locale.ROOT, "%.1f", feed - 273.15),
                String.format(Locale.ROOT, "%.2f", report.getOrDefault("condenser", Double.NaN) / 1e6), String.format(Locale.ROOT, "%.1f", duty / 1e6), heater.count(), bores, lines);
        return new Sized(vacuum, built, condenser.shape(), condenser.shells(), receiver.shape(), CrudeUnitPlant.pump(member(sized, "reflux pump")), coolers, pumps,
                CrudeUnitPlant.pump(CrudeUnitPlant.require(sized, CHARGE_PUMP)), heater.shape(), heater.count(), CrudeUnitPlant.fuel(duty / heater.count()), productPumps, bores, lines,
                residue.temperature(), ColumnDesignSpecs.EMPTY, CrudeUnitPlant.simulatorCase(all.sheet(), all.run(), thermo));
    }

    /** The least ejector, or the least pump of its kind, that takes {@link #VACUUM_CAPACITY} at the column's top pressure. */
    private static EquipmentShape holder(ColumnComponents.Vacuum vacuum) {
        if (vacuum == ColumnComponents.Vacuum.EJECTOR)
            for (double suction : com.wormzjl.icheme.science.equipment.UnitDesign.of(EquipmentShape.Kind.EJECTOR).sizes())
                if (new SteamEjector(suction).capacity(TOP, SteamEjector.RATED_MOTIVE, 1) * 3600 >= VACUUM_CAPACITY) return new EjectorSizing.Size(suction).shape();
        var type = vacuum == ColumnComponents.Vacuum.DRY_SCREW ? VacuumPump.Type.DRY_SCREW : VacuumPump.Type.LIQUID_RING_ONE_STAGE;
        for (int model = 1; ; model++) {
            var shape = new VacuumPumpSizing.Size(type, model).shape();
            if (com.wormzjl.icheme.science.equipment.UnitDesign.vacuumPump(shape).suction(TOP, 1) * 3600 >= VACUUM_CAPACITY) return shape;
        }
    }

    private static double duty(FlowStream in, FlowStream out) {
        return out.enthalpy() - in.enthalpy();
    }

    private static SheetSizing.SizedUnit member(SheetSizing.Sized sized, String name) {
        return CrudeUnitPlant.require(sized, SheetSizing.member(TOWER, name));
    }

    private static double bore(SheetSizing.Sized sized, String line) {
        var size = sized.lines().get(line);
        if (size == null || size.size() == null) throw new IllegalStateException("The " + line + " line has no size: " + sized.lines().keySet());
        return CrudeUnitPlant.bore(size.size());
    }

    /** A cooler's water line's bore, m: {@code duty} W over a 10 K rise at 2 m/s, up to the next 0.05 m. */
    private static double water(double duty) {
        double flow = duty / (4186 * 10) / CrudeUnitPlant.WATER_DENSITY;
        return Math.max(.1, Math.ceil(Math.sqrt(4 * flow / (Math.PI * 2)) * 20) / 20);
    }

    /**
     * The unit's rig on {@code s}: the condenser and receiver north-west of the column, the pumparounds' pumps and coolers in rows
     * south-west; the heater north-east with the charge pump south of it, the gas oils' pumps east, the bottoms' north; the ejector
     * between the column and its condenser, or the vacuum pump and the water pump beside the receiver. Every unit stands by its
     * extent, as {@link CrudeUnitPlant#review}'s.
     *
     * @throws IllegalStateException where two units would stand within two blocks of each other
     */
    public static CrudeUnitPlant.Options options(Sized s) {
        var choices = new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                java.util.Collections.nCopies(s.input().pumparounds().size(), ColumnComponents.Pump.STANDARD))
                .withVacuum(s.vacuum());
        var design = ColumnDesign.of(s.input(), choices);
        int skirt = EquipmentShape.minimumSkirt(design.diameter());
        var column = EquipmentShape.column(design.diameter(), design.trays(), EquipmentShape.Heading.NORTH, skirt);
        int gap = 7, motor = 10;
        var plot = new Plot();
        int[] c = plot.put("column", column, BlockPos.ZERO);
        int north = c[4] - 2 * gap;
        // The overhead train, north-west: the condenser's shells one behind the other, the receiver west of them.
        var condensers = new ArrayList<BlockPos>();
        int[] e = extent(s.condenser());
        for (int i = 0, z = north; i < s.condensers(); i++) {
            var at = new BlockPos(c[0] - gap - e[1], 0, z - e[5]);
            z = plot.put("condenser " + (i + 1), s.condenser(), at)[4] - gap;
            condensers.add(at);
        }
        int support = Math.max(CrudeUnitPlant.RECEIVER_SUPPORT, s.receiver().support());
        double dd = s.receiver().diameter(), dl = s.receiver().tangentLength();
        var receiver = CrudeUnitPlant.receiver(dd, dl, support);
        int[] r = extent(receiver);
        var drumAt = new BlockPos(condensers.getFirst().getX() + e[0] - gap - r[1], 0, north - r[5]);
        int[] drum = plot.put("receiver", receiver, drumAt);
        var productPumps = new LinkedHashMap<String, Unit>();
        // The ejector on the way from the column to its condenser; a vacuum pump west of the receiver with the water pump south of
        // it, both a motor's length clear to their south.
        var holderShape = holder(s.vacuum());
        int[] v = extent(holderShape);
        Unit holder;
        if (s.vacuum().pump()) {
            holder = plot.unit("vacuum pump", holderShape, new BlockPos(drum[0] - gap - v[1], 0, drum[4] - v[4]));
            var waterPump = s.productPumps().get("water");
            int[] w = extent(waterPump);
            productPumps.put("water", plot.unit("water pump", waterPump, new BlockPos(drum[0] - w[0], 0, drum[5] + gap - w[4])));
        } else holder = plot.unit("ejector", holderShape, new BlockPos(c[0] - gap - v[1], 0, c[4] - gap - v[5]));
        int[] p = extent(s.refluxPump());
        var refluxAt = new BlockPos(c[0] - gap - 3 - p[1], 0, c[4] - p[4]);
        plot.put("reflux pump", s.refluxPump(), refluxAt);
        // The pumparounds, south-west.
        var pumps = new ArrayList<BlockPos>();
        var coolers = new ArrayList<BlockPos>();
        int z = c[5] + gap;
        for (int j = 0; j < s.pumps().size(); j++) {
            int[] pj = extent(s.pumps().get(j)), cj = extent(s.coolers().get(j));
            var pumpAt = new BlockPos(c[0] - gap - pj[1], 0, z - pj[4]);
            var coolerAt = new BlockPos(pumpAt.getX() + pj[0] - 2 * gap - cj[1], 0, z - cj[4]);
            plot.put("pumparound pump " + (j + 1), s.pumps().get(j), pumpAt);
            plot.put("pumparound cooler " + (j + 1), s.coolers().get(j), coolerAt);
            pumps.add(pumpAt);
            coolers.add(coolerAt);
            z += Math.max(cj[5] - cj[4], pj[5] - pj[4] + motor) + gap;
        }
        // The gas oils' pumps east of the column, the bottoms' under its north nozzle.
        int x = c[1] + 2 * gap;
        for (var product : List.of("draw1", "draw2")) {
            var shape = s.productPumps().get(product);
            int[] q = extent(shape);
            productPumps.put(product, plot.unit(product + " pump", shape, new BlockPos(x - q[0], 0, c[4] + gap - q[4])));
            x += q[1] - q[0] + 1 + gap;
        }
        var bottomsPump = s.productPumps().get(CrudeUnitPlant.BOTTOMS);
        int[] b = extent(bottomsPump);
        productPumps.put(CrudeUnitPlant.BOTTOMS, plot.unit("bottoms pump", bottomsPump, new BlockPos(c[1] - b[1], 0, c[4] - motor - gap - b[5])));
        // The heaters north-east, their coils' nozzles facing north; the charge pump west of the first, on the way to its convection inlet.
        int[] h = extent(s.heater());
        var heaters = new ArrayList<Unit>();
        for (int k = 0, hx = c[1] + 4 * gap; k < s.heaters(); k++, hx += h[1] - h[0] + 1 + 2 * gap)
            heaters.add(plot.unit("heater " + (k + 1), s.heater(), new BlockPos(hx - h[0], 0, c[4] - gap - h[5])));
        int[] q = extent(s.chargePump());
        var first = heaters.getFirst().at();
        var chargePump = plot.unit("charge pump", s.chargePump(), new BlockPos(first.getX() + h[0] - gap - q[1], 0, first.getZ() + h[4] - q[4]));
        plot.check();
        int[] box = plot.box();
        var layout = new CrudeUnitPlant.Layout(condensers, List.of(), drumAt, dd, dl, support, refluxAt, pumps, coolers, null, CrudeUnitPlant.Layout.REVIEW.corner(),
                new BlockPos(box[0] - 16, 0, box[4] - 16), new BlockPos(box[1] + 16, Math.max(box[3] + 8, 44), box[5] + motor + 16));
        var bores = new LinkedHashMap<>(s.bores());
        var lines = new LinkedHashMap<>(s.lines());
        double suction = lines.get(PUMPED);
        var vacuum = new Vacuum(skirt, chargePump, CHARGE_PRESSURE, heaters, COIL_OUTLET, s.feedTemperature(), suction, s.fuelBore(), holder, productPumps);
        IChemE.LOGGER.info("vacuum_unit layout box={}..{} units={}", layout.below().toShortString(), layout.above().toShortString(), plot);
        return new CrudeUnitPlant.Options(1, catalog -> s.input(), ColumnComponents.Condenser.EXCHANGER, s.condenser(), null, s.coolers().getFirst(), null, s.lines().get(CrudeUnitPlant.CHARGE),
                CrudeUnitPlant.STEAM_BORE, 0, 0, true, false, layout, s.input().columnDiameterMetres(), s.refluxPump(), s.pumps(), s.coolers(), bores, lines, CrudeUnitPlant.BEND_COST, null,
                s.designSpecs(), null, vacuum);
    }

    /** The units placed so far, each {min x, max x, min y, max y, min z, max z} from the column's origin. */
    private static final class Plot {
        private final Map<String, int[]> units = new LinkedHashMap<>();

        int[] put(String name, EquipmentShape shape, BlockPos at) {
            int[] e = extent(shape), box = {at.getX() + e[0], at.getX() + e[1], at.getY() + e[2], at.getY() + e[3], at.getZ() + e[4], at.getZ() + e[5]};
            units.put(name, box);
            return box;
        }

        Unit unit(String name, EquipmentShape shape, BlockPos at) {
            put(name, shape, at);
            return new Unit(shape, at);
        }

        void check() {
            var all = new ArrayList<>(units.entrySet());
            for (int i = 0; i < all.size(); i++)
                for (int j = i + 1; j < all.size(); j++) {
                    int[] a = all.get(i).getValue(), b = all.get(j).getValue();
                    if (a[0] - 2 <= b[1] && b[0] - 2 <= a[1] && a[4] - 2 <= b[5] && b[4] - 2 <= a[5])
                        throw new IllegalStateException("The vacuum unit's " + all.get(i).getKey() + " stands on its " + all.get(j).getKey());
                }
        }

        int[] box() {
            int[] out = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
            for (var u : units.values())
                for (int k = 0; k < 6; k += 2) {
                    out[k] = Math.min(out[k], u[k]);
                    out[k + 1] = Math.max(out[k + 1], u[k + 1]);
                }
            return out;
        }

        @Override
        public String toString() {
            var out = new StringBuilder();
            units.forEach((name, b) -> out.append(out.isEmpty() ? "" : "; ").append(name).append(" x").append(b[0]).append("..").append(b[1]).append(" z").append(b[4]).append("..").append(b[5]));
            return out.toString();
        }
    }
}
