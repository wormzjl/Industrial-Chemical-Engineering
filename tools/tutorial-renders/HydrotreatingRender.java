import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The hydrotreating chapter (batch 2026-12-11-catalyst-trickle-bed) and the guide's door with its chapter keys:
 * {@code -PtutorialGuideOnly=hydrotreating}; {@link #chapter} draws another chapter the same way ({@code adsorption}). Both themes at 464 by 254 and in the 320 by 240 window: the chapter open,
 * new and scrolled to its end; the door paged to its top with Welcome open, and to its end.
 */
final class HydrotreatingRender {
    private HydrotreatingRender() {
    }

    static GuidePage.Page page(com.wormzjl.icheme.client.gui.common.kit.Canvas c, Progress progress, int w, int h, String open, int doorFirst) {
        return GuidePage.place(new GuidePage.Input(GuideFile.load(), progress, open, null).withDoorFirst(doorFirst), w, h, c.measure(), GuideRender.tr,
                GuideRender.tr.apply("gui.icheme.fluid.theme.light"));
    }

    /** The terms the owner's additions define; the slider's steps the card is drawn at (hours), in service and after a burn. */
    static final List<String> TERMS = List.of("presulfided", "activity", "pore_mouth", "sintering");

    private static void pore(Path out) throws Exception {
        var card = new com.wormzjl.icheme.client.gui.tutorial.cards.PoreCard();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK)) {
            var images = new ArrayList<BufferedImage>();
            var titles = new ArrayList<String>();
            for (var s : SoluteRender.SIZES) {
                if (s.skin() != skin) continue;
                for (int option = 0; option < 2; option++)
                    for (int step : new int[]{0, 11, 22, 28}) {
                        images.add(ControlRender.card(s, "hydrotreating/wear", Card.State.of(.5, step / (card.steps() - 1.0)).withOption(option)));
                        titles.add(s.title() + ": " + 500 * step + " h, " + (option == 0 ? "in service" : "after a burn"));
                    }
            }
            HeatDiagramRender.grid(out.resolve("hydrotreating-card-pore-" + (skin == PanelSkin.LIGHT ? "light" : "dark") + ".png"), titles, images);
        }
    }

    static void render(Path out) throws Exception {
        CoverageRender.catalystShop(out);
        pore(out);
        for (var step : List.of("start", "control", "alarm", "wear", "burn")) SoluteRender.step(out, "hydrotreating/" + step, "hydrotreating-step-");
        SoluteRender.terms(out, TERMS, "hydrotreating-terms.png");
        chapter(out, "hydrotreating", "Hydrotreating");
    }

    /** The adsorption chapter (batch 2026-12-25-pressure-swing-adsorption): its marked steps, its terms, then the chapter in the guide. */
    static void adsorption(Path out) throws Exception {
        for (var step : List.of("idea", "simulate", "build", "cycle")) SoluteRender.step(out, "adsorption/" + step, "adsorption-step-");
        SoluteRender.terms(out, List.of("adsorbent", "recovery", "tail_gas", "bed_cycle", "equalization", "purge"), "adsorption-terms.png");
        chapter(out, "adsorption", "Adsorption");
    }

    /** The chapter on splitting a plant (batch 2026-12-25-amine-absorption): its steps, its card with the switch off and on, its terms, then the chapter in the guide. */
    static void boundary(Path out) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var s : SoluteRender.SIZES)
            for (int control = 0; control < 2; control++) {
                images.add(ControlRender.card(s, "boundary/fault", Card.State.of(.5, control)));
                titles.add(s.title() + (control == 0 ? ": no boundary" : ": marked a unit boundary"));
            }
        HeatDiagramRender.grid(out.resolve("boundary-card.png"), titles, images);
        for (var step : GuideFile.load().chapter("boundary").steps()) SoluteRender.step(out, "boundary/" + step.id(), "boundary-step-");
        SoluteRender.terms(out, List.of("network", "unit_boundary"), "boundary-terms.png");
        chapter(out, "boundary", "Splitting a plant");
    }

    /** Chapter {@code id} open in both themes and sizes, new and scrolled to its end, and the door at its top. */
    static void chapter(Path out, String id, String name) throws Exception {
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK)) {
            String theme = skin == PanelSkin.LIGHT ? "Light" : "Dark";
            var pages = new ArrayList<BufferedImage>();
            var titles = new ArrayList<String>();
            for (int[] size : new int[][]{{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}}) {
                String at = size[0] == 312 ? "320 by 240 window" : "464 by 254";
                pages.add(GuideRender.image(size[0], size[1], c -> {
                    var p = page(c, Progress.NONE, size[0], size[1], id, -1);
                    p.draw(c, skin, 0, null, Card.State.of(0, 0));
                }));
                titles.add(theme + ", " + at + ": " + name + " open, new");
                pages.add(GuideRender.image(size[0], size[1], c -> {
                    var p = page(c, Progress.NONE, size[0], size[1], id, -1);
                    p.draw(c, skin, p.maxOffset(), null, Card.State.of(0, 0));
                }));
                titles.add(theme + ", " + at + ": its steps to the end");
                pages.add(GuideRender.image(size[0], size[1], c -> {
                    var p = page(c, Progress.NONE, size[0], size[1], "welcome", -1);
                    p.draw(c, skin, 0, null, Card.State.of(0, 0));
                    var s = p.doorScroll();
                    if (skin == PanelSkin.LIGHT) System.out.println("door " + size[0] + "x" + size[1] + ": " + (s == null ? "all keys" : s.shown() + " of " + s.total() + " keys from " + s.first()));
                }));
                titles.add(theme + ", " + at + ": Welcome open, the door at its top");
            }
            HeatDiagramRender.grid(out.resolve(id + "-" + theme.toLowerCase() + ".png"), titles, pages);
        }
    }
}
