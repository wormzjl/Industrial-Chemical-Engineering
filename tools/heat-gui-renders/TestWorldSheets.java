import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.PlantKinds;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/**
 * The reaction test world's units as their Control stations and big screens show them (batch 2026-12-25-amine-absorption, L7): each unit's stored flowsheet made a plant by the shipped
 * {@code PlantSheet.build}, its pieces at the places the case holds, its mixers and splitters the tees a plant has in their place. It prints each sheet's extent and the blocks that overlap.
 * Not from a built world: a line's fittings, its instruments and what the station's cable does not reach are not in it. Run with {@code -Donly=test-world} through {@code ControlPrototypes};
 * {@code -Dcases=<folder>} reads other cases.
 */
final class TestWorldSheets {
    private TestWorldSheets() {}

    /** The plant the page {@code test-world} of {@link FlowsheetPageSheets} draws. */
    static FlowsheetPageSheets.Plant shown;

    static void render(Path out) throws Exception {
        for (var unit : SimulatorRender.TEST_WORLD_UNITS) {
            String name = "U-" + unit.substring(1);
            shown = new FlowsheetPageSheets.Plant(plant(SimulatorRender.stored(unit)), new HashMap<>());
            for (var size : new int[][]{{944, 524}, {464, 254}}) {
                String px = size[0] + "x" + size[1];
                var f = DcsColumns.frame(size[0] + 8, size[1] + 8);
                SimulatorPrototypes.both(out, "station-" + unit + "-" + px, f.width(), f.height(), (d, s) -> {
                    report(name, PlantOverlay.layout(shown.sheet(), d.m).boxes());
                    FlowsheetPageSheets.page(d, f, "test-world");
                }, name + ", Control station", List.of("Its stored flowsheet as a plant, without instruments."));
            }
            int cols = 11, rows = 6;
            SimulatorPrototypes.single(out, "screen-" + unit, cols * WallPainter.CELL, rows * WallPainter.CELL, (d, s) -> {
                var display = new CompoundTag();
                var screen = new CompoundTag();
                screen.putString("tab", "FLOWSHEET");
                display.put("screen", screen);
                WallPainter.mirror(d.c, PanelSkin.DARK, new WallView(shown.sheet(), shown.shown(), "", null), display, cols, rows, ProgramUnits.SI, FlowsheetPageSheets.T);
            }, name + ", big screen of 11 by 6 panels", List.of());
        }
    }

    private static void report(String name, List<com.wormzjl.icheme.client.gui.flowsheet.SheetLayout.Box> boxes) {
        var over = new ArrayList<String>();
        for (int i = 0; i < boxes.size(); i++) for (int j = i + 1; j < boxes.size(); j++)
            if (boxes.get(i).rect().overlaps(boxes.get(j).rect())) over.add(boxes.get(i).unit().id() + " " + boxes.get(j).unit().id());
        System.out.println(name + ": " + boxes.size() + " tiles, overlaps " + over);
    }

    /** {@code sheet} as a plant's: a tile for each block but the mixers and splitters, which are its lines' tees. */
    static PlantSheet plant(Flowsheet sheet) {
        var specs = new ArrayList<PlantSheet.Spec>();
        var places = new HashMap<String, ControlFacts.Place>();
        var nodes = new ArrayList<PlantSheet.Node>();
        var tees = new HashMap<String, Integer>();
        for (var u : sheet.units()) {
            if (u.type().equals("mixer") || u.type().equals("splitter")) {
                tees.put(u.id(), nodes.size());
                nodes.add(PlantSheet.Node.fold(nodes.size() + 1));
                continue;
            }
            var facts = sheet.sizing().units().get(u.id());
            specs.add(new PlantSheet.Spec(u.id(), u.id(), "", new PlantKinds.Kind(u.type(), facts == null ? null : facts.type(), ""), u.params(), List.of((long) specs.size() + 1), "", 0, 0));
            places.put(u.id(), new ControlFacts.Place(u.x(), u.y()));
        }
        var runs = new ArrayList<PlantSheet.Run>();
        for (var s : sheet.streams()) {
            int from = node(nodes, tees, s.from(), PlantSheet.SOURCE + s.name()), to = node(nodes, tees, s.to(), PlantSheet.SINK + s.name());
            runs.add(new PlantSheet.Run(1000 + runs.size(), from, to, port(tees, s.from()), port(tees, s.to()), 1));
        }
        return PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)), places, Map.of());
    }

    private static int node(List<PlantSheet.Node> nodes, Map<String, Integer> tees, Flowsheet.End end, String open) {
        if (end != null && tees.containsKey(end.unit())) return tees.get(end.unit());
        long id = nodes.size() + 1;
        nodes.add(end == null ? PlantSheet.Node.open(id, open) : new PlantSheet.Node(id, end.unit(), end.port(), ""));
        return nodes.size() - 1;
    }

    private static String port(Map<String, Integer> tees, Flowsheet.End end) {
        return end == null || tees.containsKey(end.unit()) ? null : end.port();
    }
}
