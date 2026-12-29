import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceTour;
import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.StillDoor;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.TourAnchors;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.client.gui.tutorial.TourLayout;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import com.wormzjl.icheme.science.tutorial.guide.Tour;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The field guide's renders (batch 2026-11-12-tutorial-system, P1), in the game's bitmap font, drawn by the shipped
 * builders ({@link GuidePage}, {@link TourLayout}) on the kit's canvas as {@code tools/heat-gui-renders/GuiPrototypes}
 * draws its pages: the guide at three states in both themes at the design size and at the smallest window's panel; the
 * guide's tour stop by stop; the still page's tour stop by stop (the page built as GuiPrototypes builds its still page);
 * every card at the positions its gate names (P2a: chain, barrel, products, road, three_parts), each with one 320 by 240
 * dark frame; the guide with chapter 1 open. Run by {@code renderTutorial} (render.init.gradle) after the film sheets.
 */
public final class GuideRender {
    static final int SCALE = HeatDiagramRender.SCALE;
    static Function<String, String> tr;

    public static void main(String[] args) throws Exception {
        HeatDiagramRender.lang = HeatDiagramRender.lang(Path.of("src/main/resources/assets/icheme/lang/en_us.json"));
        var jar = Path.of("build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        HeatDiagramRender.font = Files.exists(jar) ? HeatDiagramRender.GameFont.load(jar) : null;
        tr = key -> HeatDiagramRender.tr(key);
        var out = Path.of(args[0]);
        Files.createDirectories(out);
        // P5: "p5" as the second argument renders the equipment pages, the unit map and chapter 5 only.
        if (args.length > 1 && args[1].equals("photos")) {
            PhotoRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("solute")) {
            SoluteRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("hydrotreating")) {
            HydrotreatingRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("adsorption")) {
            HydrotreatingRender.adsorption(out);
            return;
        }
        if (args.length > 1 && args[1].equals("boundary")) {
            HydrotreatingRender.boundary(out);
            return;
        }
        if (args.length > 1 && args[1].equals("steam")) {
            SteamRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("control")) {
            ControlRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("p6")) {
            CoverageRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("p5b")) {
            StageBRender.render(out);
            return;
        }
        if (args.length > 1 && args[1].equals("p5")) {
            PageRender.render(out);
            return;
        }
        guide(out);
        guideTour(out);
        stillTour(out, "fluid_device.still");
        stillTour(out, "fluid_device.still_column");
        card(out);
    }

    static BufferedImage image(int w, int h, Consumer<Canvas> body) {
        var image = new BufferedImage((w + 8) * SCALE, (h + 8) * SCALE, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(SCALE, SCALE);
        g.translate(4, 4);
        var canvas = new HeatDiagramRender.Java2dCanvas(g);
        canvas.fill(-4, -4, w + 4, h + 4, 0xFF101418);
        body.accept(canvas);
        g.dispose();
        return image;
    }

    static final List<String> STATES = List.of("new", "step-3-current", "chapter-done");

    static Progress state(String name) {
        return switch (name) {
            case "new" -> Progress.NONE;
            case "step-3-current" -> new Progress(Set.of("welcome/guide", "welcome/units"));
            default -> new Progress(Set.copyOf(GuideFile.load().stepIds()));
        };
    }

    static GuidePage.Page page(Canvas c, Progress progress, int w, int h, String card) {
        return page(c, progress, w, h, card == null ? "welcome" : card.substring(0, card.indexOf('/')), card);
    }

    static GuidePage.Page page(Canvas c, Progress progress, int w, int h, String open, String card) {
        return GuidePage.place(new GuidePage.Input(GuideFile.load(), progress, open, card), w, h, c.measure(), tr, tr.apply("gui.icheme.fluid.theme.light"));
    }

    /** The guide's first view: the current step scrolled into the glass, as the screen opens it. */
    static int opening(GuidePage.Page p) {
        var step = p.anchors().get("step");
        return step == null ? 0 : p.reveal(step, 0);
    }

    static void guide(Path out) throws Exception {
        for (var state : STATES) {
            var pages = new ArrayList<BufferedImage>();
            for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
                pages.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
                    var p = page(c, state(state), GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, null);
                    p.draw(c, skin, opening(p), null, Card.State.of(0, 0));
                }));
            HeatDiagramRender.grid(out.resolve("guide-" + state + ".png"), List.of("Light, 464 by 254: " + state, "Dark, 464 by 254: " + state), pages);
        }
        var small = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var state : List.of("new", "step-3-current")) {
            small.add(image(312, 232, c -> {
                var p = page(c, state(state), 312, 232, null);
                p.draw(c, PanelSkin.LIGHT, opening(p), null, Card.State.of(0, 0));
            }));
            titles.add("Light, 320 by 240 window: " + state);
        }
        small.add(image(312, 232, c -> {
            var p = page(c, state("step-3-current"), 312, 232, null);
            p.draw(c, PanelSkin.DARK, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        titles.add("Dark, 320 by 240 window: scrolled to the end");
        HeatDiagramRender.grid(out.resolve("guide-small.png"), titles, small);
        // Chapter 1 open, new.
        var crude = new ArrayList<BufferedImage>();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            crude.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
                var p = page(c, Progress.NONE, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "crude", null);
                p.draw(c, skin, 0, null, Card.State.of(0, 0));
            }));
        crude.add(image(312, 232, c -> {
            var p = page(c, Progress.NONE, 312, 232, "crude", null);
            p.draw(c, PanelSkin.DARK, 0, null, Card.State.of(0, 0));
        }));
        crude.add(image(312, 232, c -> {
            var p = page(c, Progress.NONE, 312, 232, "crude", null);
            p.draw(c, PanelSkin.DARK, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        HeatDiagramRender.grid(out.resolve("guide-crude.png"), List.of("Light, 464 by 254: chapter Crude oil, new", "Dark, 464 by 254", "Dark, 320 by 240 window",
                "Dark, 320 by 240 window: scrolled to the end"), crude);
        // P2b: chapter 2 open, its first step current (chapters 0 and 1 done), and scrolled to its end.
        var before = new java.util.HashSet<String>();
        for (var id : GuideFile.load().stepIds()) if (!id.startsWith("still/")) before.add(id);
        var reached = new Progress(Set.copyOf(before));
        var still = new ArrayList<BufferedImage>();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            still.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
                var p = page(c, reached, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "still", null);
                p.draw(c, skin, 0, null, Card.State.of(0, 0));
            }));
        still.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
            var p = page(c, reached, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "still", null);
            p.draw(c, PanelSkin.LIGHT, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        still.add(image(312, 232, c -> {
            var p = page(c, reached, 312, 232, "still", null);
            p.draw(c, PanelSkin.DARK, 0, null, Card.State.of(0, 0));
        }));
        still.add(image(312, 232, c -> {
            var p = page(c, reached, 312, 232, "still", null);
            p.draw(c, PanelSkin.DARK, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        HeatDiagramRender.grid(out.resolve("guide-still.png"), List.of("Light, 464 by 254: chapter The still, build current", "Dark, 464 by 254",
                "Light, 464 by 254: scrolled to the end", "Dark, 320 by 240 window", "Dark, 320 by 240 window: scrolled to the end"), still);
        // P4b: chapters 3 and 4 open, each with the chapters before it done.
        chapter(out, "tower", "still", "From pot to tower");
        chapter(out, "simulator", "tower", "The simulator");
    }

    /** Chapter {@code id} open with every step before it done, light and dark, at the design size and in the small window, at its top and its end. */
    static void chapter(Path out, String id, String after, String name) throws Exception {
        var done = new java.util.HashSet<String>();
        for (var c : GuideFile.load().chapters()) {
            if (c.id().equals(id)) break;
            for (var s : c.steps()) done.add(c.id() + "/" + s.id());
        }
        var reached = new Progress(Set.copyOf(done));
        var pages = new ArrayList<BufferedImage>();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            pages.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
                var p = page(c, reached, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, id, null);
                p.draw(c, skin, 0, null, Card.State.of(0, 0));
            }));
        pages.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
            var p = page(c, reached, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, id, null);
            p.draw(c, PanelSkin.DARK, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            pages.add(image(312, 232, c -> {
                var p = page(c, reached, 312, 232, id, null);
                p.draw(c, skin, 0, null, Card.State.of(0, 0));
            }));
        pages.add(image(312, 232, c -> {
            var p = page(c, reached, 312, 232, id, null);
            p.draw(c, PanelSkin.LIGHT, p.maxOffset(), null, Card.State.of(0, 0));
        }));
        HeatDiagramRender.grid(out.resolve("guide-" + id + ".png"), List.of("Light, 464 by 254: chapter " + name + ", first step current", "Dark, 464 by 254",
                "Dark, 464 by 254: scrolled to the end", "Light, 320 by 240 window", "Dark, 320 by 240 window", "Light, 320 by 240 window: scrolled to the end"), pages);
    }

    static TourLayout.Words words() {
        return new TourLayout.Words(tr.apply(Tour.KEY + "back"), tr.apply(Tour.KEY + "next"), tr.apply(Tour.KEY + "done"), tr.apply(Tour.KEY + "close"), tr.apply(Tour.KEY + "show_me"));
    }

    static void guideTour(Path out) throws Exception {
        var tour = TourFile.load().get("guide");
        var pages = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var size : new int[][]{{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}})
            for (int i = 0; i < tour.stops().size(); i++) {
                int stop = i;
                pages.add(image(size[0], size[1], c -> {
                    var p = page(c, state("step-3-current"), size[0], size[1], null);
                    String anchor = tour.stops().get(stop).anchor();
                    var r = p.anchors().get(anchor);
                    int offset = p.scrolls(anchor) ? p.reveal(r, opening(p)) : opening(p);
                    p.draw(c, PanelSkin.LIGHT, offset, null, Card.State.of(0, 0));
                    var lit = p.scrolls(anchor) ? p.onPanel(r, offset) : r;
                    TourLayout.of(size[0], size[1], lit, tr.apply(tour.key(stop)), stop == 0, stop == tour.stops().size() - 1, false, words(), c.measure()).draw(c, PanelSkin.LIGHT, null);
                }));
                titles.add(size[0] + " by " + size[1] + ", stop " + (i + 1) + ": " + tour.stops().get(i).anchor());
            }
        HeatDiagramRender.grid(out.resolve("tour-guide.png"), titles, pages);
    }

    /** The still's page as GuiPrototypes' batch-still-solid-column builds it, editable, with no controller holding it. */
    static DeviceColumn.Input stillInput() {
        var texts = GuiPrototypes.TEXTS;
        var door = StillDoor.rows(new StillDoor.Input(StillDoor.Heater.SOLID, true, true, true, true, null, null, new StillDoor.Fuel("Coal", "12", "1630", "27.7")), texts);
        String flow = "kg/h";
        var meters = List.of(GuiPrototypes.meter("still_pot_temperature", "118.4", "°C"),
                new DeviceColumn.Meter("still_head_temperature", "86.2", "°C", texts.get("still_head_temperature.hint")),
                new DeviceColumn.Meter("still_level", "0.52", "m", texts.get("still_level.hint", "61.0")),
                new DeviceColumn.Meter("still_heat", "20.2", "kW", texts.get("still_heat.hint", "32.0", "63.0")),
                new DeviceColumn.Meter("still_distillate", "61.4", flow, texts.get("still_distillate.hint")),
                new DeviceColumn.Meter("still_vent", "0.0", flow, texts.get("still_vent.hint")),
                new DeviceColumn.Meter("still_condensed", "100.0", "%", texts.get("still_condensed.hint")),
                new DeviceColumn.Meter("still_reflux_run", "2.0", "", texts.get("still_reflux_run.hint")));
        return new DeviceColumn.Input(Kind.RESERVOIR, true, false, true, "bar", "°C", "/h", DeviceColumn.Valve.NONE, null, false,
                new DeviceColumn.Level(0.61, "305.0", "500.0"), null, door, null, meters, null, null);
    }

    /** The slot a still tour's anchor names in the door column, or null ({@code reading:<key>} by the meter's index). */
    static String slot(String anchor, DeviceColumn.Input in) {
        if (!anchor.startsWith("reading:")) return anchor;
        for (int i = 0; i < in.readings().size(); i++) if (in.readings().get(i).key().equals(anchor.substring(8))) return "meter:" + i;
        return null;
    }

    static void stillTour(Path out, String name) throws Exception {
        var tour = TourFile.load().get(name);
        var pages = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (boolean compact : new boolean[]{false, true}) {
            int w = compact ? 304 : GuidePage.DESIGN_WIDTH, h = compact ? 224 : GuidePage.DESIGN_HEIGHT;
            for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK)) {
                for (int i = 0; i < tour.stops().size(); i++) {
                    int stop = i;
                    pages.add(image(w, h, c -> stillPage(c, skin, w, h, tour.stops().get(stop).anchor(), stop, tour)));
                    titles.add((skin == PanelSkin.DARK ? "Dark, stop " : "Light, stop ") + (i + 1));
                }
            }
            String suffix = compact ? "-compact" : "";
            HeatDiagramRender.grid(out.resolve("tour-" + name.replace('.', '-') + suffix + ".png"), titles, pages);
            pages.clear();
            titles.clear();
        }
    }

    /** The still's page (FluidDeviceScreen's frame: title strip with ? and theme keys, tabs, status, door, glass, footer), its door scrolled to show {@code anchor}, and the tour's stop over it. */
    static void stillPage(Canvas c, Skin skin, int w, int h, String anchor, int stop, Tour tour) {
        var d = new GuiPrototypes.Door(c, skin, w, h, false);
        skin.page(c, new Rect(0, 0, w, h));
        var strip = TitleStrip.placeKeys(w, 2, "Batch still", c.measure());
        d.strip = strip;
        skin.title(c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
        var keys = FluidGuiLayout.titleKeys(w, true);
        skin.iconKey(c, keys.get(0), Skin.Icon.THEME, false);
        skin.iconKey(c, keys.get(1), Skin.Icon.HELP, false);
        d.name("ST-1", true);
        d.tabs(0, "Overview", "Control", "Datasheet");
        d.status("DISTILLING", Palette.ACCENT);
        var in = stillInput();
        var rows = VesselOverview.alignedUnits(DeviceColumn.rows(in, GuiPrototypes.TEXTS));
        var layout = VesselOverview.layout(w, h);
        var pane = layout.readings();
        var column = Column.place(rows, pane.x(), pane.y(), pane.w() - ScrollView.BAR - 3, d.m, Column.Metrics.COMPACT);
        var view = new ScrollView();
        view.layout(pane, pane.right() - ScrollView.BAR, column.bounds().h());
        var row = anchor == null ? null : column.slots().get(slot(anchor, in));
        boolean readings = !layout.compact() || row != null;
        Rect lit = anchor == null ? null : switch (anchor) {
            case "title" -> strip.plate();
            case "status" -> new Rect(8, 56, w - 16, 14);
            default -> DeviceTour.overviewFrame(layout).get(anchor);
        };
        if (row != null) lit = TourAnchors.reveal(view, row, true);
        if (layout.compact()) {
            EquipmentOverviewPrototypes.tab(d, layout.vesselTab(), "Diagram", !readings);
            EquipmentOverviewPrototypes.tab(d, layout.readingsTab(), "Readings", readings);
        }
        if (!layout.compact() || !readings) {
            var figure = new ProcessEquipmentFigure.Input(ProcessEquipmentFigure.Kind.STILL, List.of(
                    new ProcessEquipmentFigure.Port("feed", "Feed", "Charge", true, false, "No flow"),
                    new ProcessEquipmentFigure.Port("product", "Prod.", "Product", false, true, "Flowing")),
                    null, new ProcessEquipmentFigure.Tank("Still pot", .61, "61%", List.of("Fill level 61%"), 1, 0), 0, null);
            ProcessEquipmentFigure.draw(c, ProcessEquipmentFigure.layout(d.well(layout.figure()), figure), null);
        }
        if (readings) {
        c.clip(view.viewport());
        column.draw(c, -view.offset(), skin);
        var drafts = Map.of("stillFiring", "100", "stillReflux", "2");
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f) {
                var r = p.slots().get(f.key());
                if (view.visible(r)) skin.field(c, view.onScreen(r), drafts.getOrDefault(f.key(), ""), "", false);
            } else if (p.row() instanceof Column.Selector selector) {
                var r = p.slots().get(selector.key());
                if (view.visible(r)) RotarySwitch.draw(c, skin, view.onScreen(r), new RotarySwitch.State(selector.on().latched(), false),
                        selector.off().text(), selector.on().text(), false);
            } else if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (!view.visible(r)) continue;
                    if (spec.soft()) skin.softKey(c, view.onScreen(r), spec.text(), false);
                    else skin.button(c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        }
        c.unclip();
        view.drawBar(c, skin);
        }
        stillInventory(d, layout.composition());
        d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
        if (stop < 0) return;
        if (lit == null) {
            System.out.println("STILL TOUR: no control for stop " + (stop + 1) + " (" + anchor + ")");
            return;
        }
        boolean last = stop == tour.stops().size() - 1;
        TourLayout.of(w, h, lit, tr.apply(tour.key(stop)), stop == 0, last, last && tour.shows(), words(), c.measure()).draw(c, skin, null);
    }

    private static void stillInventory(GuiPrototypes.Door d, Rect place) {
        var box = d.well(place);
        String title = GuiPrototypes.TEXTS.get("overview.composition");
        d.c.text(title, box.x() + (box.w() - d.m.width(title)) / 2, box.y() + 5, Palette.MUTED);
        var table = new Rect(box.x() + 2, box.y() + 20, box.w() - ScrollView.BAR - 4, box.h() - 21);
        var state = new FluidView.State(101325, 355.15, .305, 167, new double[]{.30, 0, .005},
                new double[][]{{710, 1150}, {0, 0}, {10, 5}}, SolidInventory.EMPTY, .5);
        var sample = VesselComposition.inventory(state, List.of("N-hexane", "Toluene"), List.of(.086, .092));
        var card = OperationReadouts.vesselCard("inventory", "Inventory", true, sample, null, OperationPrototypes.UNITS,
                GuiPrototypes.DIALOG, name -> name, String::compareTo, CompositionCard.compactFor(table.w()));
        d.c.clip(table);
        CompositionCard.layout(List.of(card), table.w(), d.m).draw(d.c, table, 0, d.m, d.skin, null);
        d.c.unclip();
    }

    /** One frame of a card sheet: its title, option, control, last press and the presses so far. */
    record Frame(String title, int option, double control, int hit, Set<Integer> visited) {
        static Frame of(String title, int option, double control) {
            return new Frame(title, option, control, -1, Set.of());
        }
    }

    /** A card's sheet: each frame at 464 by 254 in the light theme, and the first frame again dark in the 320 by 240 window. */
    static void sheet(Path out, String step, String name, List<Frame> frames) throws Exception {
        var pages = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var f : frames) {
            pages.add(image(GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, c -> {
                var p = page(c, state("step-3-current"), GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, step);
                p.draw(c, PanelSkin.LIGHT, 0, null, new Card.State(1.3, f.control(), f.option(), f.hit(), f.visited(), Card.CELSIUS));
            }));
            titles.add("Card " + name + ": " + f.title());
        }
        var last = frames.getLast();
        pages.add(image(312, 232, c -> {
            var p = page(c, state("step-3-current"), 312, 232, step);
            p.draw(c, PanelSkin.DARK, 0, null, new Card.State(1.3, last.control(), last.option(), last.hit(), last.visited(), Card.CELSIUS));
        }));
        titles.add("Dark, 320 by 240 window: " + last.title());
        HeatDiagramRender.grid(out.resolve("card-" + name + ".png"), titles, pages);
    }

    static void card(Path out) throws Exception {
        var chain = new ArrayList<Frame>();
        for (int carbons : new int[]{1, 5, 16, 40}) {
            int at = 0;
            while (com.wormzjl.icheme.client.gui.tutorial.cards.Chain.CARBONS[at] != carbons) at++;
            chain.add(Frame.of(carbons + " carbons", 0, at / 12.0));
        }
        sheet(out, "crude/what", "chain", chain);
        sheet(out, "crude/barrel", "barrel", List.of(Frame.of("Medium, 0 °C", 0, 0), Frame.of("Medium, 200 °C", 0, 200 / 600.0), Frame.of("Medium, 400 °C", 0, 400 / 600.0),
                Frame.of("Light, 200 °C", 1, 200 / 600.0), Frame.of("Heavy, 200 °C", 2, 200 / 600.0)));
        // WP9 P6 (batch 2026-11-16-solute-reaction-system): the contents card, nothing pressed and two rows pressed.
        sheet(out, "crude/contents", "contents", List.of(Frame.of("nothing pressed", 0, 0), new Frame("Salt pressed", 0, 0, 0, Set.of(0)), new Frame("Sulfur pressed", 0, 0, 2, Set.of(0, 2))));
        var products = new ArrayList<Frame>();
        var bands = com.wormzjl.icheme.science.tutorial.cards.BarrelData.load().getFirst().bands();
        double at = 0;
        for (int i = 0; i < bands.length; i++) {
            products.add(Frame.of(com.wormzjl.icheme.science.tutorial.cards.BarrelData.BANDS.get(i), 0, at + bands[i] / 2));
            at += bands[i];
        }
        sheet(out, "crude/why", "products", products);
        // The road: nothing pressed, then one box of each mark (well: not yet; boil: this guide; vacuum: runs; break: shape only).
        sheet(out, "crude/road", "road", List.of(Frame.of("no box pressed", 0, 0), new Frame("Well pressed", 0, 0, 0, Set.of(0)),
                new Frame("Boil pressed", 0, 0, 2, Set.of(0, 2)), new Frame("Vacuum pressed", 0, 0, 3, Set.of(0, 2, 3)),
                new Frame("Break pressed", 0, 0, 4, Set.of(0, 2, 3, 4))));
        sheet(out, "crude/parts", "three_parts", List.of(Frame.of("heat 0", 0, 0), Frame.of("heat 0.5", 0, .5), Frame.of("heat 1", 0, 1)));
        // P2b: the pot's temperature along the run, at five places: the start, the first drops, before the cut, past it, the end.
        var pot = new com.wormzjl.icheme.client.gui.tutorial.cards.PotTemperature();
        double cut = pot.cuts()[0] / pot.share(1);
        sheet(out, "still/cut", "pot_temperature", List.of(Frame.of("start", 0, 0), Frame.of("early", 0, .15), Frame.of("before the cut", 0, cut * .9),
                Frame.of("past the cut", 0, (cut + 1) / 2), Frame.of("the end", 0, 1)));
        // P4b: the reflux card at each form, the comparison and the small unit's balance.
        sheet(out, "tower/reflux", "reflux", List.of(Frame.of("pot still", 0, 0), Frame.of("4 trays, ratio 1", 0, .5), Frame.of("4 trays, ratio 2", 0, 1)));
        sheet(out, "tower/compare", "compare", List.of(Frame.of("pot still against 4 trays, ratio 2", 0, 0)));
        sheet(out, "simulator/balance", "balance", List.of(Frame.of("the small crude unit", 0, 0)));
    }
}
