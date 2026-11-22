import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The tutorial card "contents" (batch 2026-11-16-solute-reaction-system, WP9 P6; the owner picked B, the table, over a road
 * and a temperature slider): the shipped card in the field guide at step {@code crude/contents}, nothing pressed, the salt
 * row pressed and the sulfur row pressed, light and dark, at 464 by 254 and in the 320 by 240 window (the guide's 312 by
 * 232 image: {@code GuideScreen.place} takes the window less 8). Run from the worktree root after {@code compileJava} and
 * {@code processResources}, with Gson on the class path:
 * {@code java -Duser.language=en -Djava.awt.headless=true -cp "build/classes/java/main;build/resources/main;<gson jar>" tools/heat-gui-renders/ContentsCardRender.java <out>}.
 */
public final class ContentsCardRender {
    record Frame(String title, int hit, Set<Integer> visited) {
    }

    public static void main(String[] args) throws Exception {
        HeatDiagramRender.lang = HeatDiagramRender.lang(Path.of("src/main/resources/assets/icheme/lang/en_us.json"));
        var jar = Path.of("build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        HeatDiagramRender.font = Files.exists(jar) ? HeatDiagramRender.GameFont.load(jar) : null;
        var out = Path.of(args[0]);
        Files.createDirectories(out);
        var frames = List.of(new Frame("nothing pressed", -1, Set.of()), new Frame("Salt pressed", 0, Set.of(0)), new Frame("Sulfur pressed", 2, Set.of(0, 2)));
        Function<String, String> tr = k -> HeatDiagramRender.tr(k);
        var guide = GuideFile.load();
        var progress = new Progress(Set.of("welcome/guide", "welcome/units", "welcome/help", "crude/what", "crude/barrel"));
        for (int[] size : new int[][]{{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}}) {
            var pages = new ArrayList<BufferedImage>();
            var titles = new ArrayList<String>();
            for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
                for (var f : frames) {
                    pages.add(image(size[0], size[1], c -> {
                        var p = GuidePage.place(new GuidePage.Input(guide, progress, "crude", "crude/contents"), size[0], size[1], c.measure(), tr, tr.apply("gui.icheme.fluid.theme.light"));
                        p.draw(c, skin, 0, null, new Card.State(1.3, 0, 0, f.hit(), f.visited(), Card.CELSIUS));
                    }));
                    titles.add((skin == PanelSkin.LIGHT ? "Light" : "Dark") + ", " + f.title());
                }
            String name = "card-contents-" + (size[0] == 312 ? "320x240" : "464x254") + ".png";
            HeatDiagramRender.grid(out.resolve(name), titles, pages);
            System.out.println("wrote " + name);
        }
    }

    /** The guide's page image, as tools/tutorial-renders/GuideRender draws it. */
    static BufferedImage image(int w, int h, java.util.function.Consumer<Canvas> body) {
        int scale = HeatDiagramRender.SCALE;
        var image = new BufferedImage((w + 8) * scale, (h + 8) * scale, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(scale, scale);
        g.translate(4, 4);
        var canvas = new HeatDiagramRender.Java2dCanvas(g);
        canvas.fill(-4, -4, w + 4, h + 4, 0xFF101418);
        body.accept(canvas);
        g.dispose();
        return image;
    }
}
