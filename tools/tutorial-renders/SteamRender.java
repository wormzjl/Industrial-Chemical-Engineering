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
        for (var step : GuideFile.load().chapter("steam").steps()) SoluteRender.step(out, "steam/" + step.id(), "steam-step-");
        cards(out, "steam/water", "steam-card-water.png", new double[]{0, .5, 1}, control -> String.format(Locale.ROOT, "%.0f %% boiled off", 90 * control));
        var blowdown = new Blowdown();
        cards(out, "steam/blowdown", "steam-card-blowdown.png", new double[]{0, 3 / 9.0, 5 / 9.0, 1},
                control -> String.format(Locale.ROOT, "target %.0f mg/kg", 1e6 * blowdown.at(control).target()));
        SoluteRender.terms(out, TERMS, "steam-terms.png");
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
