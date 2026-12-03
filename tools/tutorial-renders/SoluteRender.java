import com.wormzjl.icheme.client.gui.common.DeviceTourTest;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.client.gui.tutorial.cards.Contents;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The tutorial update of batch 2026-11-16-solute-reaction-system (tools/tutorial-renders): every step, card, glossary
 * entry, page and tour the batch added or changed, at 464 by 254 and in the 320 by 240 window, light and dark. Run by
 * {@code renderTutorialGuide -PtutorialGuideOnly=solute}; the desalter's page film by {@code renderTutorial -PtutorialFilms=page_desalter}.
 */
final class SoluteRender {
    private SoluteRender() {
    }

    /** The steps whose sentence or media the batch added or changed. */
    static final List<String> STEPS = List.of("crude/contents", "simulator/materials", "unit/desalter", "unit/wear");
    /** The glossary terms the batch added. */
    static final List<String> TERMS = List.of("contents", "salt", "hydrolysable_chloride", "acid_number", "wash_water", "sour_water_ph", "coke_fines");
    /** The four frames: skin and size (the 320 by 240 window's glass is 312 by 232). */
    record Size(Skin skin, int w, int h, String title) {
    }

    static final List<Size> SIZES = List.of(new Size(PanelSkin.LIGHT, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "Light, 464 by 254"),
            new Size(PanelSkin.DARK, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "Dark, 464 by 254"),
            new Size(PanelSkin.LIGHT, 312, 232, "Light, 320 by 240 window"), new Size(PanelSkin.DARK, 312, 232, "Dark, 320 by 240 window"));

    static void render(Path out) throws Exception {
        for (var step : STEPS) step(out, step);
        card(out);
        terms(out);
        page(out);
        StageBRender.tour(out, true);
        vesselTour(out);
    }

    /** Every step before {@code step} done: {@code step} is the current one. */
    static Progress before(String step) {
        var done = new HashSet<String>();
        for (var id : GuideFile.load().stepIds()) {
            if (id.equals(step)) break;
            done.add(id);
        }
        return new Progress(Set.copyOf(done));
    }

    /** The scroll that shows {@code step}'s row. */
    static int offset(GuidePage.Page p, String step) {
        for (var row : p.rows()) if (row.step().equals(step)) return p.reveal(row.rect(), 0);
        return 0;
    }

    static void step(Path out, String step) throws Exception {
        step(out, step, "solute-step-");
    }

    static void step(Path out, String step, String prefix) throws Exception {
        String chapter = step.substring(0, step.indexOf('/'));
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var s : SIZES) {
            images.add(GuideRender.image(s.w(), s.h(), c -> {
                var p = GuideRender.page(c, before(step), s.w(), s.h(), chapter, null);
                p.draw(c, s.skin(), offset(p, step), null, Card.State.of(0, 0));
            }));
            titles.add(s.title() + ": " + step + " current");
        }
        HeatDiagramRender.grid(out.resolve(prefix + step.replace('/', '-') + ".png"), titles, images);
    }

    /** The contents card: nothing pressed, then each row pressed in turn (light, 464 by 254); the last state in all four frames. */
    static void card(Path out) throws Exception {
        var rows = new Contents().rows();
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        var visited = new HashSet<Integer>();
        var size = SIZES.getFirst();
        images.add(cardImage(size, -1, Set.of()));
        titles.add(size.title() + ": nothing pressed");
        for (int i = 0; i < rows.size(); i++) {
            visited.add(i);
            images.add(cardImage(size, i, Set.copyOf(visited)));
            titles.add(size.title() + ": " + GuideRender.tr.apply(rows.get(i).labelKey()) + " pressed");
        }
        HeatDiagramRender.grid(out.resolve("solute-card-contents-rows.png"), titles, images);
        images.clear();
        titles.clear();
        for (int hit : new int[]{0, rows.size() - 1})
            for (var s : SIZES) {
                images.add(cardImage(s, hit, Set.copyOf(visited)));
                titles.add(s.title() + ": " + GuideRender.tr.apply(rows.get(hit).labelKey()) + " pressed, every row done");
            }
        HeatDiagramRender.grid(out.resolve("solute-card-contents-sizes.png"), titles, images);
    }

    static BufferedImage cardImage(Size s, int hit, Set<Integer> visited) {
        return GuideRender.image(s.w(), s.h(), c -> {
            var p = GuideRender.page(c, before("crude/contents"), s.w(), s.h(), "crude/contents");
            p.draw(c, s.skin(), 0, null, new Card.State(1.3, 0, 0, hit, visited, Card.CELSIUS));
        });
    }

    /** Each new term's hover over its first use, as the guide shows it on the term's underline (the box is the render's, not the game's tooltip). */
    static void terms(Path out) throws Exception {
        terms(out, TERMS, "solute-terms.png");
    }

    static void terms(Path out, List<String> terms, String file) throws Exception {
        var guide = GuideFile.load();
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var term : terms) {
            String step = guide.terms().get(term);
            String chapter = step.substring(0, step.indexOf('/'));
            for (var s : List.of(SIZES.get(0), SIZES.get(3))) {
                images.add(GuideRender.image(s.w(), s.h(), c -> {
                    var p = GuideRender.page(c, before(step), s.w(), s.h(), chapter, null);
                    int offset = offset(p, step);
                    p.draw(c, s.skin(), offset, null, Card.State.of(0, 0));
                    for (var row : p.rows()) {
                        if (!row.step().equals(step)) continue;
                        for (var line : row.lines())
                            for (var u : line.underlines()) {
                                if (!u.term().equals(term)) continue;
                                int x = u.x0() + 1, y = line.y() - offset + 2;
                                String text = p.hover(x, y, offset);
                                if (text != null) tooltip(c, text, x, y + 10, s.w(), s.h());
                                return;
                            }
                    }
                }));
                titles.add(s.title() + ": " + term + " (" + step + ")");
            }
        }
        HeatDiagramRender.grid(out.resolve(file), titles, images);
    }

    static void tooltip(Canvas c, String text, int x, int y, int w, int h) {
        var m = c.measure();
        int width = Math.min(200, w - 8);
        var lines = m.wrap(text, width - 6);
        int bh = lines.size() * 10 + 6, bw = 0;
        for (var l : lines) bw = Math.max(bw, m.width(l));
        bw += 8;
        int bx = Math.max(2, Math.min(x, w - bw - 2)), by = y + bh > h - 2 ? Math.max(2, y - bh - 14) : y;
        c.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF5000FF);
        c.fill(bx, by, bx + bw, by + bh, 0xF0100010);
        int ty = by + 3;
        for (var l : lines) {
            c.text(l, bx + 4, ty, 0xFFFFFFFF);
            ty += 10;
        }
    }

    /** The desalter's equipment page, at its top and scrolled to its end. */
    static void page(Path out) throws Exception {
        var images = new ArrayList<BufferedImage>();
        var titles = new ArrayList<String>();
        for (var s : SIZES)
            for (int offset : new int[]{0, Integer.MAX_VALUE}) {
                images.add(PageRender.page("equipment_desalter", s.w(), s.h(), s.skin(), offset));
                titles.add(s.title() + ": equipment_desalter" + (offset == 0 ? "" : ", scrolled to its end"));
            }
        HeatDiagramRender.grid(out.resolve("solute-page-desalter.png"), titles, images);
    }

    /** The vessel Overview tour (the desalter's screen), as CoverageRender draws it, light and dark. */
    static void vesselTour(Path out) throws Exception {
        var m = CoverageRender.measure();
        var pages = new ArrayList<CoverageRender.Page>();
        for (var s : DeviceTourTest.samples()) {
            if (!s.page().equals("fluid_device.vessel")) continue;
            pages.add(CoverageRender.device(s, 464, 254, m));
            if (DeviceTourTest.panes(s, 304, 224).containsKey("overview:readings")) pages.add(CoverageRender.device(s, 304, 224, m));
        }
        var tour = TourFile.load().get("fluid_device.vessel");
        CoverageRender.sheet(out, "fluid_device.vessel", tour, pages, PanelSkin.LIGHT, "-solute");
        CoverageRender.sheet(out, "fluid_device.vessel", tour, pages, PanelSkin.DARK, "-solute-dark");
    }
}
