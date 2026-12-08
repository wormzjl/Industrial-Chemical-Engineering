import com.wormzjl.icheme.client.gui.tutorial.cards.Blowdown;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.science.tutorial.cards.BlowdownCase;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Field Guide's steam chapter (steam generation batch, WP10; tools/tutorial-renders): each of its nine steps current,
 * the water card at three shares boiled off, the blowdown card at four targets, in all four frames (464 by 254 and the 320
 * by 240 window, light and dark), and the eight terms' hovers. Run by {@code renderTutorialGuide -PtutorialGuideOnly=steam}.
 */
final class SteamRender {
    private SteamRender() {
    }

    static final List<String> TERMS = List.of("hardness", "saturation", "blowdown", "cycles", "scale", "condensate", "superheat", "makeup");

    static void render(Path out) throws Exception {
        var blowdown = new Blowdown();
        java.util.function.DoubleFunction<String> water = control -> String.format(Locale.ROOT, "%.0f %% boiled off", 90 * control);
        java.util.function.DoubleFunction<String> target = control -> String.format(Locale.ROOT, "target %.0f mg/kg", 1e6 * blowdown.at(control).target());
        double[] waterAt = {0, .5, 1}, blowdownAt = {0, 3 / 9.0, 5 / 9.0, 1};
        // The cards alone on the glass, at a wide and a narrow card area (CardViewTest's), with no guide page: these need no
        // page of another package.
        bare(out, "water", "steam-card-water-bare.png", waterAt, water);
        bare(out, "blowdown", "steam-card-blowdown-bare.png", blowdownAt, target);
        // The guide's own page: needs every page the chapter names (WP4's equipment_shell_boiler).
        for (var step : GuideFile.load().chapter("steam").steps()) SoluteRender.step(out, "steam/" + step.id(), "steam-step-");
        cards(out, "steam/water", "steam-card-water.png", waterAt, water);
        cards(out, "steam/blowdown", "steam-card-blowdown.png", blowdownAt, target);
        SoluteRender.terms(out, TERMS, "steam-terms.png");
    }

    private static void bare(Path out, String name, String file, double[] controls, java.util.function.DoubleFunction<String> label) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var skin : List.of(com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT, com.wormzjl.icheme.client.gui.common.kit.PanelSkin.DARK))
            for (int[] size : new int[][]{{330, 140}, {176, 120}})
                for (double control : controls) {
                    var card = com.wormzjl.icheme.client.gui.tutorial.cards.Cards.build(name);
                    images.add(GuideRender.image(size[0], size[1], c -> {
                        c.fill(0, 0, size[0], size[1], 0xFF151C22);
                        card.draw(c, new com.wormzjl.icheme.client.gui.common.kit.Rect(0, 0, size[0], size[1]), Card.State.of(.5, card.stepped(control)), skin, GuideRender.tr);
                    }));
                    titles.add((skin == com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT ? "Light" : "Dark") + ", " + size[0] + " by " + size[1] + ": " + label.apply(control));
                }
        HeatDiagramRender.grid(out.resolve(file), titles, images);
    }

    private static void cards(Path out, String step, String file, double[] controls, java.util.function.DoubleFunction<String> label) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var s : SoluteRender.SIZES)
            for (double control : controls) {
                images.add(ControlRender.card(s, step, Card.State.of(.5, control)));
                titles.add(s.title() + ": " + label.apply(control));
            }
        HeatDiagramRender.grid(out.resolve(file), titles, images);
    }
}
