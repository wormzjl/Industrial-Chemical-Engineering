import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.MachineColumn;
import com.wormzjl.icheme.client.gui.common.MachineColumnSamples;
import com.wormzjl.icheme.client.gui.common.MachineOverview;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.RotatingOverview;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Software previews of the converter and rotating equipment Overviews. */
final class ProcessEquipmentOverviewRender {
    private static final String PREFIX = "process-equipment-overview-";

    private ProcessEquipmentOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (boolean compact : new boolean[]{false, true}) {
            int w = compact ? FluidGuiLayout.imageWidth(320) : 464;
            int h = compact ? FluidGuiLayout.imageHeight(240) : 254;
            String suffix = compact ? "-compact" : "";
            out.add(new GuiPrototypes.Prototype(PREFIX + "converter" + suffix, w, h, (d, s) -> device(d, true), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + "pump" + suffix, w, h, (d, s) -> device(d, false), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + "shaft" + suffix, w, h, (d, s) -> machine(d), true));
        }
        return out;
    }

    private static void device(GuiPrototypes.Door d, boolean converter) {
        var t = GuiPrototypes.TEXTS;
        var places = converter ? VesselOverview.layout(d.w, d.h) : RotatingOverview.layout(d.w, d.h);
        var units = OperationPrototypes.UNITS;
        var ports = List.of(
                new ProcessEquipmentFigure.Port("in", t.get("overview.process.inlet"), "Inlet", true, true, "Flowing"),
                new ProcessEquipmentFigure.Port("out", t.get("overview.process.outlet"), "Outlet", false, false, t.get("overview.waiting")));
        d.title(converter ? "Fluid converter" : "Centrifugal pump");
        d.name(converter ? "FC-101" : "P-101", true);
        if (converter) d.tabs(0, t.get("overview"), t.get("datasheet"));
        else d.tabs(0, t.get("overview"), t.get("performance"), t.get("datasheet"));
        d.status(converter ? "Converting to Forge" : t.get("flowing"), Palette.MUTED);
        boolean showReadings = places.compact() && (converter ? d.end : !d.end);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.diagram"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), showReadings);
        }
        var forge = new ConverterDoor.Tank(.41, "41", "644 of 1,571 mB");
        var process = new ConverterDoor.Tank(.52, "52", "817 L");
        var kind = converter ? ProcessEquipmentFigure.Kind.CONVERTER : ProcessEquipmentFigure.Kind.PUMP;
        var figure = new ProcessEquipmentFigure.Input(kind, ports,
                converter ? tank("forge", forge) : null, converter ? tank("process", process) : null,
                converter ? -1 : 0, converter ? null : "2950 rpm");
        if (!showReadings) ProcessEquipmentFigure.draw(d.c,
                ProcessEquipmentFigure.layout(d.well(places.figure()), figure), null);
        if (!places.compact() || showReadings) {
            if (converter) {
                var input = new ConverterDoor.Input(true, ConverterDoor.Mode.TO_FORGE, "L/min", "94.25", "48", "5",
                        List.of("90", "—", "95", "—"), forge, "minecraft:water", process,
                        "icheme:water_to_forge", true, List.of(), "-48", "to_forge");
                var meters = List.of(GuiPrototypes.meter("temperature", "25.0", "°C"),
                        GuiPrototypes.meter("top_pressure", "101.3", "kPa"));
                GuiPrototypes.doorColumn(d, ConverterDoor.overview(input, meters, t), places.readings(),
                        Map.of("converterRate", "48", "converterIchemeHigh", "90", "converterForgeHigh", "95"), "converter");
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
        var stream = VesselComposition.stream(new double[][]{{0}, {95}, {0}}, null, null, components, weights);
        var cards = List.of(
                OperationReadouts.vesselCard("primary", t.get(converter ? "overview.process_inventory" : "throughput"),
                        converter, converter ? inventory : stream, null, units, GuiPrototypes.DIALOG, x -> x, String::compareTo, places.compact()),
                OperationReadouts.vesselCard("out", t.get("overview.process.outlet"), false, null, null,
                        units, GuiPrototypes.DIALOG, x -> x, String::compareTo, places.compact()));
        var layout = CompositionCard.layout(cards, table.w(), d.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, layout.height());
        d.c.clip(bounds);
        layout.draw(d.c, table, 0, d.m, d.skin, null);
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
        GuiPrototypes.pushFooter(d, 2, "Close", "Datasheet", "Apply");
    }
}
