import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.client.gui.control.WallViews;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.PlantKinds;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.testworld.UnitPage;
import com.wormzjl.icheme.testworld.UnitPages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/**
 * The reaction test world's units as their Control stations and big screens show them (batch 2026-12-25-amine-absorption, L7): each unit's stored flowsheet made a plant by the shipped
 * {@code PlantSheet.build}, its pieces at the places the case holds, its mixers and splitters the tees a plant has in their place. It prints each sheet's extent and the blocks that overlap.
 * Not from a built world: a line's fittings, its instruments and what the station's cable does not reach are not in it. Run with {@code -Donly=test-world} through {@code ControlPrototypes};
 * {@code -Dcases=<folder>} reads other cases. {@code -Dpages=<folder>} draws instead the pages of a built world's stations, as {@code review-reaction-start} writes them ({@code run/review-world/station-sheets}):
 * with their valves, instruments, controllers and names; {@code -Dlines=true} prints each tile, stream and bubble too.
 */
final class TestWorldSheets {
    private TestWorldSheets() {}

    /** The plant the page {@code test-world} of {@link FlowsheetPageSheets} draws. */
    static FlowsheetPageSheets.Plant shown;

    static void render(Path out) throws Exception {
        var pages = System.getProperty("pages");
        if (pages != null) {
            try (var files = Files.list(Path.of(pages))) {
                for (var file : files.filter(f -> f.toString().endsWith(".nbt")).sorted().toList()) {
                    var page = NbtIo.read(file);
                    var view = WallViews.of(page, ProgramUnits.SI, FlowsheetPageSheets.T);
                    var name = file.getFileName().toString().replace(".nbt", "");
                    names.clear();
                    var keys = page.getCompound("pageKeys");
                    for (var piece : keys.getAllKeys()) names.put(keys.getString(piece), piece);
                    var plant = Boolean.getBoolean("arrange") ? arranged(view.plant(), UnitPages.of(name)) : view.plant();
                    draw(out, name, new FlowsheetPageSheets.Plant(plant, new HashMap<>(view.shown())), "As its station sent it.");
                }
            }
            return;
        }
        for (var unit : SimulatorRender.TEST_WORLD_UNITS) {
            draw(out, "U-" + unit.substring(1), new FlowsheetPageSheets.Plant(plant(SimulatorRender.stored(unit)), new HashMap<>()), "Its stored flowsheet as a plant, without instruments.");
        }
    }

    /** The names of a page's pieces ({@code UnitPage}) by the keys it saves them under. */
    private static final Map<String, String> names = new HashMap<>();

    /** {@code plant} with its pieces and its open ends where {@code page} has them now: an arrangement is tried without building the world again. */
    private static PlantSheet arranged(PlantSheet plant, UnitPage page) {
        var tiles = new ArrayList<PlantSheet.Tile>();
        for (var t : plant.tiles()) {
            var at = page.places().get(names.getOrDefault(t.key(), ""));
            if (at == null) System.out.println("no place for " + t.id() + " " + names.get(t.key()));
            tiles.add(at == null ? t : new PlantSheet.Tile(t.id(), t.key(), t.name(), t.type(), t.variant(), t.params(), t.hosts(), t.state(), at.x(), at.y(), true, t.parts()));
        }
        var streams = new ArrayList<PlantSheet.Stream>();
        for (var s : plant.streams()) {
            var at = page.places().get(names.getOrDefault(s.key(), ""));
            if (at == null && (s.from().isOpen() || s.to().isOpen())) System.out.println("no place for the end of " + s.key() + " " + names.get(s.key()));
            streams.add(at == null ? s : s.withPresentation(s.name(), List.of(new Flowsheet.Point(at.x(), at.y()))));
        }
        return new PlantSheet(tiles, streams, plant.hidden(), plant.bubbles(), Map.of(), Map.of());
    }

    /** The unit {@code name}'s station in a large and in the least window, and its big screen. */
    private static void draw(Path out, String name, FlowsheetPageSheets.Plant plant, String what) throws Exception {
        shown = plant;
        String unit = name.toLowerCase(java.util.Locale.ROOT).replace("-", "");
        if (Boolean.getBoolean("lines")) print(name, plant.sheet());
        for (var size : new int[][]{{944, 524}, {464, 254}}) {
            String px = size[0] + "x" + size[1];
            var f = DcsColumns.frame(size[0] + 8, size[1] + 8);
            SimulatorPrototypes.both(out, "station-" + unit + "-" + px, f.width(), f.height(), (d, s) -> {
                report(name, PlantOverlay.layout(shown.sheet(), d.m).boxes());
                FlowsheetPageSheets.page(d, f, "test-world");
            }, name + ", Control station", List.of(what));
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

    private static void print(String name, PlantSheet plant) {
        var layout = PlantOverlay.layout(plant, com.wormzjl.icheme.client.gui.common.kit.Measure.fixed(6));
        for (var t : plant.tiles()) {
            var r = layout.box(t.id()).rect();
            System.out.println(name + " tile " + t.id() + " " + t.type() + " '" + names.get(t.key()) + "' at " + t.x() + "," + t.y() + (t.placed() ? " placed" : "") + " box " + (r.x() - t.x()) + "," + (r.y() - t.y()) + " " + r.w() + "x" + r.h()
                    + (t.type().equals("column") ? " ports " + String.join(" ", layout.box(t.id()).places().stream().filter(p -> p.held()).map(p -> p.port() + "@" + (p.x() - t.x()) + "," + (p.y() - t.y()) + p.side()).toList()) : ""));
        }
        for (var s : plant.streams()) System.out.println(name + " stream " + (s.from().isOpen() || s.to().isOpen() ? "'" + names.get(s.key()) + "' " : "") + end(s.from()) + " > " + end(s.to()) + " '" + s.name() + "'" + (s.route().isEmpty() ? "" : " " + s.route()));
        for (var b : plant.bubbles()) System.out.println(name + " bubble " + b.id() + (b.controller() ? " controller '" + b.name() + "'" : "") + " at " + b.at() + " reads=" + b.reads().size() + " outputs=" + b.outputs());
    }

    private static String end(PlantSheet.End e) {
        return e.isOpen() ? "(" + e.name() + ")" : e.tile() + ":" + e.port();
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
