import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.client.gui.tutorial.cards.ControlCase;
import com.wormzjl.icheme.client.gui.tutorial.cards.ControlLoop;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The Field Guide's control chapter (batch 2026-12-01-control-system, brief 19; tools/tutorial-renders): each of its 15
 * steps current, the six cards at every option and moment, the eight terms' hovers, the substation's page, the photo row
 * and the viewer on each of its two photos, and the simulator chapter with its new picture, at 464 by 254 and in the 320
 * by 240 window, light and dark. Run by {@code renderTutorialGuide -PtutorialGuideOnly=control}.
 */
final class ControlRender {
    private ControlRender() {
    }

    static final List<String> TERMS = List.of("controller", "tag", "set_point", "data_cable", "cascade", "faceplate", "display_wall", "channel");

    static void render(Path out) throws Exception {
        for (var step : GuideFile.load().chapter("control").steps()) SoluteRender.step(out, "control/" + step.id(), "control-step-");
        loop(out);
        for (var name : ControlCase.NAMES) controlCase(out, name);
        SoluteRender.terms(out, TERMS, "control-terms.png");
        page(out);
        photos(out);
    }

    static BufferedImage card(SoluteRender.Size s, String step, Card.State state) {
        return GuideRender.image(s.w(), s.h(), c -> {
            var p = GuideRender.page(c, SoluteRender.before(step), s.w(), s.h(), step);
            p.draw(c, s.skin(), 0, null, state);
        });
    }

    /** The loop card: Auto and Hand at the slider's ends and middle (light, 464 by 254), then Hand at feed 10 in all four frames. */
    static void loop(Path out) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        var first = SoluteRender.SIZES.getFirst();
        for (int option = 0; option < 2; option++)
            for (double control : new double[]{0, .5, 1}) {
                images.add(card(first, "control/loop", new Card.State(.5, control, option, -1, Set.of(), Card.CELSIUS)));
                titles.add(first.title() + ": " + (option == 0 ? "Auto" : "Hand") + ", feed " + ControlLoop.feed(control) + " kg/s");
            }
        HeatDiagramRender.grid(out.resolve("control-card-loop.png"), titles, images);
        images.clear();
        titles.clear();
        for (var s : SoluteRender.SIZES) {
            images.add(card(s, "control/loop", new Card.State(.5, 1, 1, -1, Set.of(), Card.CELSIUS)));
            titles.add(s.title() + ": Hand, feed 10 kg/s");
        }
        HeatDiagramRender.grid(out.resolve("control-card-loop-sizes.png"), titles, images);
    }

    /** A case card at every moment, in all four frames. */
    static void controlCase(Path out, String name) throws Exception {
        var card = new ControlCase(name);
        int n = card.moments().size();
        String step = "control/" + name.substring("control_".length());
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (int k = 0; k < n; k++)
            for (var s : SoluteRender.SIZES) {
                images.add(card(s, step, Card.State.of(0, n > 1 ? k / (double) (n - 1) : 1)));
                titles.add(s.title() + ": " + name + " moment " + (k + 1));
            }
        HeatDiagramRender.grid(out.resolve("control-card-" + name.substring("control_".length()) + ".png"), titles, images);
    }

    /** The substation's equipment page, at its top and scrolled to its end. */
    static void page(Path out) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var s : SoluteRender.SIZES)
            for (int offset : new int[]{0, Integer.MAX_VALUE}) {
                images.add(PageRender.page("equipment_substation", s.w(), s.h(), s.skin(), offset));
                titles.add(s.title() + ": equipment_substation" + (offset == 0 ? "" : ", scrolled to its end"));
            }
        HeatDiagramRender.grid(out.resolve("control-page-substation.png"), titles, images);
    }

    /** The control chapter's photo row and viewer on each photo, and the simulator chapter's new picture. */
    static void photos(Path out) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var chapter : List.of("control", "simulator"))
            for (var s : SoluteRender.SIZES) {
                images.add(PhotoRender.draw(s.w(), s.h(), chapter, null, s.skin()));
                titles.add(s.title() + ": " + chapter + "'s photo row");
            }
        HeatDiagramRender.grid(out.resolve("control-photo-rows.png"), titles, images);
        images.clear();
        titles.clear();
        for (var photo : List.of("control_old", "control_now", "simulator"))
            for (var s : SoluteRender.SIZES) {
                images.add(PhotoRender.draw(s.w(), s.h(), photo.equals("simulator") ? "simulator" : "control", photo, s.skin()));
                titles.add(s.title() + ": viewer, " + photo);
            }
        HeatDiagramRender.grid(out.resolve("control-photo-viewers.png"), titles, images);
    }
}
