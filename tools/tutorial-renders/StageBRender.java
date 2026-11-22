import com.wormzjl.icheme.client.gui.common.AssemblyColumn;
import com.wormzjl.icheme.client.gui.common.AssemblyTour;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.client.gui.tutorial.TourLayout;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The P5 stage B renders (batch 2026-11-12-tutorial-system, tools/tutorial-renders): the column assembly screen's two help
 * tours stop by stop (the pages as GuiPrototypes and OperationPrototypes draw them, the anchors from {@link AssemblyTour}),
 * the limit card's three cases, and the guide's build and start chapters. Run by
 * {@code renderTutorialGuide -PtutorialGuideOnly=p5b}.
 */
final class StageBRender {
    private StageBRender() {
    }

    static void render(Path out) throws Exception {
        tour(out, false);
        tour(out, true);
        GuideRender.sheet(out, "start/limit", "limit", List.of(GuideRender.Frame.of("feed short", 0, 0),
                GuideRender.Frame.of("steam short", 1, 0), GuideRender.Frame.of("product full", 2, 0)));
        GuideRender.chapter(out, "building", "unit", "Building");
        GuideRender.chapter(out, "start", "building", "Start-up");
    }

    static void tour(Path out, boolean operation) throws Exception {
        var tour = TourFile.load().get(AssemblyTour.page(operation));
        var pages = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            for (int[] size : new int[][]{{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {304, 224}})
            for (int i = 0; i < tour.stops().size(); i++) {
                int stop = i, w = size[0], h = size[1];
                pages.add(GuideRender.image(w, h, c -> stop(c, skin, w, h, operation, stop, tour)));
                titles.add((skin == PanelSkin.DARK ? "Dark " : "Light ") + w + " by " + h + ", stop " + (i + 1));
            }
        HeatDiagramRender.grid(out.resolve("tour-assembly-" + (operation ? "operation" : "structure") + ".png"), titles, pages);
    }

    static void stop(Canvas c, Skin skin, int w, int h, boolean operation, int stop, com.wormzjl.icheme.science.tutorial.guide.Tour tour) {
        skin.page(c, new Rect(0, 0, w, h));
        var d = new GuiPrototypes.Door(c, skin, w, h, false);
        var t = GuiPrototypes.DIALOG;
        String anchor = tour.stops().get(stop).anchor();
        var anchors = new HashMap<String, Rect>(AssemblyTour.frame(w, h, operation));
        if (operation) {
            var view = OperationPrototypes.crude(1, 2, 2);
            var page = anchor.startsWith("readout:")
                    ? OperationReadouts.Page.valueOf(anchor.substring("readout:".length()).toUpperCase(Locale.ROOT))
                    : OperationReadouts.Page.BASIC_INFO;
            OperationPrototypes.door(d, view, page, anchor.equals("settings"), false, OperationPrototypes.UNITS);
            anchors.putAll(AssemblyTour.readouts(w, h, t, c.measure()));
            anchors.putAll(AssemblyTour.door(placed(OperationColumn.rows(new OperationColumn.Input(view, false, OperationPrototypes.UNITS), t), w, h, d)));
        } else {
            var report = GuiPrototypes.assemblyReport();
            var trays = GuiPrototypes.SIZED_ASSEMBLY;
            GuiPrototypes.assemblyDoor(d, trays, report, ColumnBlueprint.REFLUX_PUMP, false);
            var slots = ColumnBlueprint.of(trays).slots();
            var spec = trays.designSpecs().parts().get(ColumnBlueprint.REFLUX_PUMP);
            anchors.putAll(AssemblyTour.door(placed(AssemblyColumn.rows(AssemblyColumn.input(slots.size(), report, false, "Reflux pump", spec), t), w, h, d)));
        }
        // The help key left of the theme key, as AssemblyScreen places both (TitleStrip.keys(width, 2)).
        skin.iconKey(c, TitleStrip.keys(w, 2).get(1), Skin.Icon.HELP, false);
        var lit = anchors.get(anchor);
        if (lit == null) {
            System.out.println("ASSEMBLY TOUR: no place for stop " + (stop + 1) + " (" + anchor + ")");
            return;
        }
        boolean last = stop == tour.stops().size() - 1;
        TourLayout.of(w, h, lit, GuideRender.tr.apply(tour.key(stop)), stop == 0, last, last && tour.shows(), GuideRender.words(), c.measure()).draw(c, skin, null);
    }

    /** The door column as the prototypes place it (narrowed for its bar where it is taller than its area). */
    static Column placed(List<Column.Row> rows, int w, int h, GuiPrototypes.Door d) {
        var area = AssemblyColumn.area(w, h);
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        return Column.place(rows, area.x(), area.y(), tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w(), d.m, Column.Metrics.COMPACT);
    }

    static final Map<String, String> NONE = Map.of();
}
