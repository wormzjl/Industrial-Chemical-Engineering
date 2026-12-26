import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DriverDoor;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.MachineColumn;
import com.wormzjl.icheme.client.gui.common.MachineColumnSamples;
import com.wormzjl.icheme.client.gui.common.MachineOverview;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.PurifierColumn;
import com.wormzjl.icheme.client.gui.common.RotatingOverview;
import com.wormzjl.icheme.client.gui.common.StillDoor;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Software previews of the process equipment and shaft Overviews. */
final class ProcessEquipmentOverviewRender {
    private static final String PREFIX = "process-equipment-overview-";

    private ProcessEquipmentOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (boolean compact : new boolean[]{false, true}) {
            int w = compact ? FluidGuiLayout.imageWidth(320) : 464;
            int h = compact ? FluidGuiLayout.imageHeight(240) : 254;
            String suffix = compact ? "-compact" : "";
            out.add(new GuiPrototypes.Prototype(PREFIX + "converter" + suffix, w, h, (d, s) -> device(d, true, null), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + "pump" + suffix, w, h, (d, s) -> device(d, false, null), true));
            // A machine that is its own driver (owner 2026-12-12 and 2026-12-21): its DriverDoor groups lead its Overview.
            for (var driver : DRIVERS)
                out.add(new GuiPrototypes.Prototype(PREFIX + driver.id() + suffix, w, h, (d, s) -> device(d, false, driver), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + "shaft" + suffix, w, h, (d, s) -> machine(d), true));
            for (var example : remaining()) {
                out.add(new GuiPrototypes.Prototype(PREFIX + "remaining-" + example.id() + suffix, w, h,
                        (d, s) -> equipment(d, example), true));
            }
        }
        return out;
    }

    private record Example(String id, String title, ProcessEquipmentFigure.Kind kind, List<String> tabs,
                           String[] inlets, String[] outlets, boolean inventory) {}

    private static List<Example> remaining() {
        return List.of(
                new Example("kettle-pool", "Kettle reboiler · Shell pool", ProcessEquipmentFigure.Kind.KETTLE,
                        List.of("Overview", "Datasheet"), new String[]{"Feed"}, new String[]{"Vapour", "Liquid"}, true),
                new Example("kettle-tubes", "Kettle reboiler · Tubes", ProcessEquipmentFigure.Kind.KETTLE,
                        List.of("Overview", "Datasheet"), new String[]{"In"}, new String[]{"Out"}, false),
                new Example("still-pot", "Batch still · Pot", ProcessEquipmentFigure.Kind.STILL,
                        List.of("Overview", "Datasheet"), new String[]{"Feed", "Fuel"},
                        new String[]{"Gas", "Drain", "Product"}, true),
                new Example("still-water", "Batch still · Condenser", ProcessEquipmentFigure.Kind.STILL,
                        List.of("Overview", "Datasheet"), new String[]{"Water"}, new String[]{"Water out"}, false),
                new Example("purifier", "Adsorber set", ProcessEquipmentFigure.Kind.PURIFIER,
                        List.of("Overview", "Datasheet"), new String[]{"In"}, new String[]{"Product", "Gas"}, false),
                new Example("ejector", "Steam ejector", ProcessEquipmentFigure.Kind.EJECTOR,
                        List.of("Overview", "Datasheet"), new String[]{"Suction", "Steam"}, new String[]{"Out"}, false),
                new Example("reservoir", "Fluid Reservoir", ProcessEquipmentFigure.Kind.RESERVOIR,
                        List.of("Overview", "Outlets"), new String[]{"West"}, new String[]{"East", "Bottom"}, true),
                new Example("filter", "Inline filter", ProcessEquipmentFigure.Kind.FILTER,
                        List.of("Overview"), new String[]{}, new String[]{}, false),
                new Example("valve", "Control valve", ProcessEquipmentFigure.Kind.VALVE,
                        List.of("Overview"), new String[]{}, new String[]{}, false),
                new Example("diverter", "Diverter valve", ProcessEquipmentFigure.Kind.DIVERTER,
                        List.of("Overview"), new String[]{}, new String[]{}, false),
                new Example("pipe", "Instrumented pipe", ProcessEquipmentFigure.Kind.PIPE,
                        List.of("Overview", "Connections"), new String[]{}, new String[]{}, false),
                new Example("psv", "Pressure safety valve", ProcessEquipmentFigure.Kind.SAFETY_VALVE,
                        List.of("Safety valve"), new String[]{}, new String[]{}, false));
    }

    private static void equipment(GuiPrototypes.Door d, Example example) {
        var t = GuiPrototypes.TEXTS;
        var layout = VesselOverview.layout(d.w, d.h);
        boolean readings = layout.compact() && d.end;
        d.title(example.title());
        d.tabs(0, example.tabs().toArray(String[]::new));
        d.status(t.get("flowing") + (example.kind() == ProcessEquipmentFigure.Kind.VALVE ? " · ERODED TRIM" : ""), Palette.MUTED);
        if (layout.compact()) {
            EquipmentOverviewPrototypes.tab(d, layout.vesselTab(), t.get("overview.diagram"), !readings);
            EquipmentOverviewPrototypes.tab(d, layout.readingsTab(), t.get("device_group.readings"), readings);
        }
        var ports = new ArrayList<ProcessEquipmentFigure.Port>();
        for (boolean inlet : new boolean[]{true, false}) {
            for (String name : inlet ? example.inlets() : example.outlets()) {
                boolean flowing = !example.id().equals("ejector") || name.equals("Suction");
                ports.add(new ProcessEquipmentFigure.Port(name, name, name, inlet, flowing,
                        t.get(flowing ? "flowing" : "overview.waiting")));
            }
        }
        String running = switch (example.kind()) {
            case FILTER -> "31%";
            case VALVE -> "67%";
            case DIVERTER -> "East";
            case SAFETY_VALVE -> "Piped";
            default -> null;
        };
        var vessel = example.inventory() ? new ProcessEquipmentFigure.Tank(t.get(switch (example.kind()) {
            case KETTLE -> "overview.kettle_pool";
            case STILL -> "overview.still_pot";
            default -> "overview.inventory";
        }), .64, "64%", List.of("Fill level 64%"), .6, .4) : null;
        if (!readings) {
            var figure = new ProcessEquipmentFigure.Input(example.kind(), ports, null, vessel, 0, running);
            ProcessEquipmentFigure.draw(d.c, ProcessEquipmentFigure.layout(d.well(layout.figure()), figure), null);
        }
        if (!layout.compact() || readings) {
            GuiPrototypes.doorColumn(d, VesselOverview.alignedUnits(equipmentRows(example)), layout.readings(),
                    Map.of(PurifierColumn.SET, "145.5", "relief", "320.0", "pressure", "220.0", "diameter", "0.10", "stillFiring", "55"), example.id());
        }

        var glass = d.well(layout.composition());
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var cards = equipmentCards(example, ports, layout.compact());
        var placed = CompositionCard.layout(cards, table.w(), d.m, layout.compact() || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, placed.height());
        if (d.end) scroll.scrollTo(scroll.max());
        d.c.clip(bounds);
        placed.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        d.footer(2, t.get("close"), t.get("apply"), "Mass", "°C", "kPa", "/min");
    }

    private static List<Column.Row> equipmentRows(Example example) {
        var t = GuiPrototypes.TEXTS;
        if (example.kind() == ProcessEquipmentFigure.Kind.SAFETY_VALVE)
            return DeviceColumn.reliefValve(true, "kPa", "320.0", "238.0", "0.00", "kg/min", false, t);
        if (example.kind() == ProcessEquipmentFigure.Kind.PURIFIER)
            return PurifierColumn.rows(new FluidView.Purifier(145.5e5, 2.664, 1.916, .748, 868.5, 9.6, 317.8, .0208, 21.5e-6, 4, null, null, null, null, List.of()), true, BoilerOverviewRender.UNITS, t);
        var kind = com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.valueOf(switch (example.kind()) {
            case RESERVOIR -> "RESERVOIR";
            case KETTLE, STILL -> example.inventory() ? "RESERVOIR" : "HEAT_SIDE";
            case FILTER -> "FILTER";
            case VALVE -> "VALVE";
            case EJECTOR -> "EJECTOR";
            default -> "PIPE";
        });
        var lead = example.id().equals("still-pot")
                ? StillDoor.rows(new StillDoor.Input(StillDoor.Heater.ELECTRIC, true, true, true, true, null, null, null), t)
                : List.<Column.Row>of();
        var valve = example.kind() == ProcessEquipmentFigure.Kind.VALVE;
        var input = new DeviceColumn.Input(kind, true, false, true, "kPa", "°C", "/min",
                valve ? DeviceColumn.Valve.PRESSURE : DeviceColumn.Valve.NONE,
                valve ? new DeviceColumn.Opening(.67, "") : null,
                example.kind() == ProcessEquipmentFigure.Kind.FILTER, null, null, lead, null,
                List.of(GuiPrototypes.meter("temperature", "35.0", "°C"), GuiPrototypes.meter("pressure", "238.0", "kPa"),
                        GuiPrototypes.meter("throughput", "64.8", "kg/min")));
        // A control valve shows its trim (batch 2026-11-28-engine-equipment-tweaks): eroded to 22 % by cavitation, 10 min of play left.
        if (valve) input = input.withIntegrity(null, new DeviceColumn.Trim("22.0", "10.0", "Cavitation"));
        // A heat side's controls under its readings (batch 2026-11-28-old-gui-removal, Control A): a kettle's tubes on duty, a still's condenser water on its outlet.
        var pane = switch (example.id()) {
            case "kettle-tubes" -> com.wormzjl.icheme.client.gui.common.HeatControlColumn.overview(DeviceColumn.rows(input, t), DoorRemovalPrototypes.heat("KETTLE", "TUBE"), t);
            case "still-water" -> com.wormzjl.icheme.client.gui.common.HeatControlColumn.overview(DeviceColumn.rows(input, t), DoorRemovalPrototypes.heat("STILL", "WATER"), t);
            // A one-block tank's valves on its Overview, under its readings (the Accessory page's settings).
            case "reservoir" -> DeviceColumn.beforeWall(DeviceColumn.rows(input, t), DeviceColumn.accessories(DeviceColumn.blanketValve(true, "kPa", "110.0", "101.3", t),
                    DeviceColumn.reliefValve(true, "kPa", "320.0", null, "0", "kg/min", true, t)), t);
            default -> DeviceColumn.rows(input, t);
        };
        var rows = new ArrayList<>(pane);
        rows.addAll(DeviceColumn.closing(input, t));
        return rows;
    }

    private static List<CompositionCard<String, com.wormzjl.icheme.client.gui.common.CompositionPhase>> equipmentCards(
            Example example, List<ProcessEquipmentFigure.Port> ports, boolean compact) {
        var names = List.of("Methane", "Water", "N-heptane");
        var weights = List.of(.01604, .018015, .100205);
        var rates = new double[][]{{0, 0, 6}, {0, 18, 0}, {10, 2, 0}};
        var stream = VesselComposition.stream(rates, 308.15, 238000.0, names, weights);
        var state = new FluidView.State(238000, 308.15, .64, 1.042, new double[]{.3, .2, .14}, rates, SolidInventory.EMPTY, 1);
        var inventory = VesselComposition.inventory(state, names, weights);
        var units = OperationPrototypes.UNITS;
        var t = GuiPrototypes.TEXTS;
        units = new com.wormzjl.icheme.client.gui.common.OperationColumn.Units(units.temperature(), units.pressure(), units.time(), true);
        var cards = new ArrayList<CompositionCard<String, com.wormzjl.icheme.client.gui.common.CompositionPhase>>();
        if (example.inventory()) {
            cards.add(OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true, inventory, null,
                    units, GuiPrototypes.DIALOG, x -> x, String::compareTo, compact));
        }
        if (example.kind() == ProcessEquipmentFigure.Kind.FILTER)
            cards.add(OperationReadouts.vesselCard("captured", t.get("overview.captured_solids"), true,
                    VesselComposition.captured(SolidInventory.EMPTY), null, units, GuiPrototypes.DIALOG, x -> x, String::compareTo, compact));
        if (ports.isEmpty()) {
            cards.add(OperationReadouts.vesselCard("line", t.get("overview.line_stream"), false, stream, null,
                    units, GuiPrototypes.DIALOG, x -> x, String::compareTo, compact).withHeaderHint(t.get("throughput.hint")));
        } else for (var port : ports) {
            cards.add(OperationReadouts.vesselCard(port.key(), port.label(), false, port.flowing() ? stream : null, null,
                    units, GuiPrototypes.DIALOG, x -> x, String::compareTo, compact));
        }
        return cards;
    }

    /**
     * A machine that is its own driver: its sheet's name, title and tag, its kind and drafted mode, and its Drive group's
     * line (its kind and rating), speed (rpm) and shaft power (W).
     */
    private record Driver(String id, String title, String tag, DriverDoor.Kind kind, ShaftTrain.Mode mode, String driver, double rated, double rpm, double power) {}

    /** An IND-5 gas turbine (5.7 MW at 3,000 rpm) on Speed and on a 60 % duty, and a 2.5 MW steam turbine at 4,200 rpm on Speed. */
    private static final List<Driver> DRIVERS = List.of(
            new Driver("gas-turbine-speed", "Gas turbine", "GT-101", DriverDoor.Kind.PRIME_MOVER, ShaftTrain.Mode.SPEED, "GAS_TURBINE", 5.7e6, 3000, 4.1e6),
            new Driver("gas-turbine-duty", "Gas turbine", "GT-101", DriverDoor.Kind.PRIME_MOVER, ShaftTrain.Mode.DUTY, "GAS_TURBINE", 5.7e6, 3000, 3.42e6),
            new Driver("steam-turbine", "Steam turbine", "KT-101", DriverDoor.Kind.STEAM_TURBINE, ShaftTrain.Mode.SPEED, "STEAM_TURBINE", 2.5e6, 4200, 1.98e6));

    /** A driver's Overview rows: its DriverDoor groups, then the Overview's own (RotatingOverview), as FluidDeviceScreen builds them. */
    private static List<Column.Row> driverRows(Driver driver, boolean compact) {
        var t = GuiPrototypes.TEXTS;
        boolean steam = driver.kind() == DriverDoor.Kind.STEAM_TURBINE;
        var door = steam ? new DriverDoor.Input(driver.kind(), true, true, driver.mode(), null, null, null, null)
                : new DriverDoor.Input(driver.kind(), true, true, driver.mode(), "3000", "2837", "kPa", "28.4");
        var view = new FluidView(10, 1, 5, 5, "FLOWING", null, 27.7, List.of())
                .withDrive(new FluidView.Drive(driver.driver(), driver.rated(), 0, "RUNNING", driver.rpm(), false, 1, driver.power()));
        var drive = new DeviceColumn.Drive(t.get("drive_line", t.get(steam ? "driver.steam_turbine" : "driver.gas_turbine"), String.format(java.util.Locale.ROOT, "%,.0f", driver.rated() / 1000)),
                t.get("drive_state", "RUNNING", String.format(java.util.Locale.ROOT, "%.0f", driver.rpm())), true, false);
        var in = new DeviceColumn.Input(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.TURBINE, true, false, true, "bar", "°C", "/h",
                DeviceColumn.Valve.NONE, null, false, null, null, List.of(), null,
                List.of(GuiPrototypes.meter("temperature", steam ? "450.0" : "25.0", "°C"), GuiPrototypes.meter("throughput", steam ? "10.4" : "0.29", "kg/s")),
                drive, null, null);
        var rows = new ArrayList<Column.Row>(DriverDoor.rows(door, GuiPrototypes.DIALOG));
        rows.addAll(RotatingOverview.rows(in, view, OperationPrototypes.UNITS.pressure(), driver.rpm(), compact, t));
        return VesselOverview.alignedUnits(rows);
    }

    private static void device(GuiPrototypes.Door d, boolean converter, Driver driver) {
        var t = GuiPrototypes.TEXTS;
        var places = converter ? VesselOverview.layout(d.w, d.h) : RotatingOverview.layout(d.w, d.h);
        var units = OperationPrototypes.UNITS;
        var ports = List.of(
                new ProcessEquipmentFigure.Port("in", t.get("overview.process.inlet"), "Inlet", true, true, "Flowing"),
                new ProcessEquipmentFigure.Port("out", t.get("overview.process.outlet"), "Outlet", false, false, t.get("overview.waiting")));
        d.title(converter ? "Fluid converter" : driver != null ? driver.title() : "Centrifugal pump");
        d.name(converter ? "FC-101" : driver != null ? driver.tag() : "P-101", true);
        if (converter || driver != null) d.tabs(0, t.get("overview"), t.get("datasheet"));
        else d.tabs(0, t.get("overview"), t.get("performance"), t.get("datasheet"));
        d.status(converter ? "Converting to Forge" : t.get("flowing"), Palette.MUTED);
        boolean showReadings = places.compact() && (converter ? d.end : !d.end);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.diagram"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), showReadings);
        }
        var forge = new ConverterDoor.Tank(.41, "41", "644 of 1,571 mB");
        var process = new ConverterDoor.Tank(.52, "52", "817 L");
        var kind = converter ? ProcessEquipmentFigure.Kind.CONVERTER : driver == null ? ProcessEquipmentFigure.Kind.PUMP
                : driver.kind() == DriverDoor.Kind.STEAM_TURBINE ? ProcessEquipmentFigure.Kind.EXPANDER : ProcessEquipmentFigure.Kind.ENGINE;
        var figure = new ProcessEquipmentFigure.Input(kind, ports,
                converter ? tank("forge", forge) : null, converter ? tank("process", process) : null,
                converter ? -1 : 0, converter ? null : driver != null ? String.format(java.util.Locale.ROOT, "%.0f rpm", driver.rpm()) : "2950 rpm");
        if (!showReadings) ProcessEquipmentFigure.draw(d.c,
                ProcessEquipmentFigure.layout(d.well(places.figure()), figure), null);
        if (!places.compact() || showReadings) {
            if (converter) {
                var input = new ConverterDoor.Input(true, ConverterDoor.Mode.TO_FORGE, "L/min", "94.25", "48", "5",
                        List.of("90", "—", "95", "—"), forge, "minecraft:water", process,
                        "icheme:water_to_forge", true, List.of(), "-48", "to_forge",
                        // -Dheld=true (control system brief 17): a controller runs it at 0 and holds the rate at the saved 48.
                        Boolean.getBoolean("held") ? ConverterDoor.Mode.OFF : null, Boolean.getBoolean("held") ? "48" : null);
                var meters = List.of(GuiPrototypes.meter("temperature", "25.0", "°C"),
                        GuiPrototypes.meter("top_pressure", "101.3", "kPa"));
                GuiPrototypes.doorColumn(d, ConverterDoor.overview(input, meters, t), places.readings(),
                        Map.of("converterRate", "48", "converterIchemeHigh", "90", "converterForgeHigh", "95"), "converter");
            } else if (driver != null) {
                // -Dfocus=Regulate shows the door's own groups on the scrolled frames.
                GuiPrototypes.doorColumn(d, driverRows(driver, places.compact()), places.readings(),
                        Map.of(DriverDoor.SPEED, String.format(java.util.Locale.ROOT, "%.0f", driver.rpm()), DriverDoor.DUTY, "60.0"), driver.id());
            } else {
                var pump = new FluidView(10, 1, 5, 5, "FLOWING", null, 27.7, List.of())
                        .withPipeInfo(FluidView.PipeInfo.empty(1).withReading(new FluidView.Reading(298.15, 904_000, true)))
                        .withDrive(new FluidView.Drive("MOTOR", 30_000, 2, "RUNNING", 2950, false, 1, 24_900));
                GuiPrototypes.doorColumn(d, RotatingOverview.rows(GuiPrototypes.casingInput(), pump, units.pressure(), 2950, places.compact(), t), places.readings(),
                        Map.of("volumeFlow", "100", "maximumAddedPressure", "10"), "pump");
            }
        }

        var glass = d.well(places.composition());
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var components = List.of("Water");
        var weights = List.of(.01801528);
        var state = new FluidView.State(101325, 298.15, .817, 817, new double[]{0, .817, 0},
                new double[][]{{0}, {817 / weights.getFirst()}, {0}}, SolidInventory.EMPTY, 1.571);
        var inventory = VesselComposition.inventory(state, components, weights);
        var suction = VesselComposition.stream(new double[][]{{0}, {95}, {0}}, 298.15, 180_000.0, components, weights);
        var discharge = VesselComposition.stream(new double[][]{{0}, {95}, {0}}, 298.15, 904_000.0, components, weights);
        var cards = List.of(
                OperationReadouts.vesselCard("primary", converter ? t.get("overview.process_inventory") : GuiPrototypes.DIALOG.get("vessel.role.suction"),
                        converter, converter ? inventory : suction, null, units, GuiPrototypes.DIALOG, x -> x, String::compareTo, places.compact()),
                OperationReadouts.vesselCard("out", converter ? t.get("overview.process.outlet") : GuiPrototypes.DIALOG.get("vessel.role.discharge"),
                        false, converter ? null : discharge, null,
                        units, GuiPrototypes.DIALOG, x -> x, String::compareTo, places.compact()));
        var layout = CompositionCard.layout(cards, table.w(), d.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, layout.height());
        d.c.clip(bounds);
        if (d.end && !converter) scroll.scrollTo(layout.headerOffset("out", bounds.h()));
        else if (d.end) scroll.scrollTo(scroll.max());
        layout.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        d.footer(2, t.get("close"), t.get("apply"), units.mass() ? "Mass" : "Mole", "°C", "kPa", "/min");
    }

    private static ProcessEquipmentFigure.Tank tank(String key, ConverterDoor.Tank tank) {
        return new ProcessEquipmentFigure.Tank(GuiPrototypes.TEXTS.get("overview.process." + key),
                tank.share(), tank.fill() + "%", List.of(tank.amount()));
    }

    private static void machine(GuiPrototypes.Door d) {
        var view = MachineColumnSamples.gasTurbineSample();
        var text = GuiPrototypes.DIALOG;
        var input = MachineColumn.input(view, true, true, MachineColumn.Mode.SPEED, text);
        var layout = MachineOverview.layout(d.w, d.h);
        d.title(text.get(MachineColumn.KEY + "kind.gas_turbine"));
        d.tabs(0, GuiPrototypes.TEXTS.get("overview"));
        d.status(view.status(), Palette.MUTED);
        GuiPrototypes.doorColumn(d, MachineColumn.rows(input, text), layout.door(), Map.of(), "shaft machine");
        d.well(layout.glass());
        var scroll = new ScrollView();
        scroll.layout(layout.viewport(), layout.barX(), layout.contentHeight());
        if (d.end) scroll.scrollTo(scroll.max());
        MachineOverview.draw(d.c, layout, scroll.offset(), view.kind(), view, text);
        scroll.drawBar(d.c, d.skin);
        // A prime mover's page here reads only: its switch and set point stand on its device page (DriverDoor).
        GuiPrototypes.pushFooter(d, -1, "Close", "Datasheet");
    }
}
