package com.wormzjl.icheme.client.gui.tutorial;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.tutorial.guide.Guide;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The field guide's page (batch 2026-11-12-tutorial-system, P1, P2a) at the design size, 464 by 254, and at the smallest
 * GUI window's panel, 312 by 232 (320 by 240 less 8), with both chapters open in turn: rows inside their areas, no text
 * wider than its row, marks and keys in line, the current step the first not done, each card's parts inside the glass.
 */
class GuidePageTest {
    static final Measure M = Measure.fixed(6);
    static final int[][] SIZES = {{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}};

    /** The English lines, read once: a page asks for hundreds. */
    private static final Function<String, String> ENGLISH = readEnglish();

    static Function<String, String> english() {
        return ENGLISH;
    }

    private static Function<String, String> readEnglish() {
        try (var in = GuidePageTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json")) {
            var json = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> lang = new HashMap<>();
            for (var e : json.entrySet()) lang.put(e.getKey(), e.getValue().getAsString());
            return key -> {
                assertTrue(lang.containsKey(key), "an English line for " + key);
                return lang.get(key);
            };
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static final List<String> CHAPTERS = List.of("welcome", "crude", "still", "tower", "simulator", "unit", "building", "start", "steam", "control", "boundary", "hydrotreating", "gas_treating", "adsorption");

    /** The three states the renders show: new, step 3 current, every step done. */
    static List<Progress> states() {
        var all = new java.util.HashSet<String>();
        GuideFile.load().stepIds().forEach(all::add);
        return List.of(Progress.NONE, new Progress(Set.of("welcome/guide", "welcome/units")), new Progress(all));
    }

    /** The page with {@code card}'s chapter open (the first where none). */
    static GuidePage.Page page(Progress progress, int w, int h, String card) {
        return page(progress, w, h, card == null ? "welcome" : card.substring(0, card.indexOf('/')), card);
    }

    static GuidePage.Page page(Progress progress, int w, int h, String open, String card) {
        return GuidePage.place(new GuidePage.Input(GuideFile.load(), progress, open, card), w, h, M, english(), "Light panel");
    }

    @Test
    void theStepsStandInsideTheGlassInLineAndUncut() {
        for (var size : SIZES)
            for (var open : CHAPTERS)
            for (var progress : states()) {
                var p = page(progress, size[0], size[1], open, null);
                String at = size[0] + " by " + size[1] + ", " + open + ", " + progress.done().size() + " done";
                var panel = new Rect(0, 0, size[0], size[1]);
                assertTrue(p.well().inside(panel) && p.view().inside(p.well()), at + ": the glass in the panel");
                assertTrue(p.strip().plate().right() + TitleStrip.GAP <= p.help().x() && p.help().right() < p.theme().x(), at + ": the title, then help, then theme");
                assertEquals(new Rect(size[0] - 28, 5, 18, 18), p.theme(), at + ": the theme key where every screen has it");
                var keys = CHAPTERS.stream().map(c -> "chapter:" + c).toList();
                var scroll = p.doorScroll();
                if (scroll == null) assertEquals(keys, List.copyOf(p.chapters().keySet()), at + ": every chapter on the door");
                else {
                    // What does not fit scrolls in its door: a run of the keys, the open one in view, the bar beside them.
                    assertEquals(keys.size(), scroll.total(), at + ": the door pages every chapter");
                    assertEquals(keys.subList(scroll.first(), scroll.first() + scroll.shown()), List.copyOf(p.chapters().keySet()), at + ": a run of the keys");
                    assertTrue(p.chapters().containsKey("chapter:" + open), at + ": the open chapter's key in view");
                    assertTrue(scroll.track().x() >= 10 + GuidePage.doorWidth(size[0]) && scroll.track().right() < p.well().x() && scroll.track().bottom() <= size[1] - 8, at + ": the bar between the door and the glass");
                    for (var key : p.chapters().values()) assertFalse(key.rect().overlaps(scroll.track()), at + ": a key off the bar");
                    var frame = p.door().bounds();
                    assertTrue(p.overDoor(frame.x() + 1, frame.y() + 1) && p.overDoor(scroll.track().x() + 1, scroll.track().y() + 1), at + ": the wheel on the door and its bar");
                    assertFalse(p.overDoor(-5, frame.y() + 5) || p.overDoor(frame.x() + 5, frame.bottom() + 3) || p.overDoor(p.view().x() + 1, p.view().y() + 1), at + ": not left of the panel, under the door or on the glass");
                    // Paging to the end shows the last chapter; every first key keeps the door inside the panel.
                    for (int first = 0; first <= scroll.max(); first++) {
                        var moved = GuidePage.place(new GuidePage.Input(GuideFile.load(), progress, open, null).withDoorFirst(first), size[0], size[1], M, english(), "Light panel");
                        assertEquals(first, moved.doorScroll().first(), at + ": first key " + first);
                        assertTrue(moved.door().bounds().bottom() <= size[1] - 8, at + ": the paged door inside the panel at " + first);
                        if (first == scroll.max()) assertTrue(moved.chapters().containsKey(keys.getLast()), at + ": the last chapter at the end");
                        // FR-33: pressing any key shown, with the door kept where it was, moves no key.
                        for (var key : moved.chapters().keySet()) {
                            var pressed = GuidePage.place(new GuidePage.Input(GuideFile.load(), progress, key.substring("chapter:".length()), null).withDoorFirst(moved.doorScroll().first()), size[0], size[1], M, english(), "Light panel");
                            for (var k : moved.chapters().entrySet()) assertEquals(k.getValue().rect(), pressed.chapters().get(k.getKey()).rect(), at + ": " + k.getKey() + " stays when " + key + " is pressed");
                        }
                    }
                }
                Rect previous = null;
                for (var key : p.chapters().values()) {
                    assertTrue(key.rect().inside(new Rect(10, GuidePage.TOP, GuidePage.doorWidth(size[0]), size[1] - 8 - GuidePage.TOP)), at + ": a chapter key in the door");
                    assertTrue(M.width(key.text()) <= key.rect().w() - 6, at + ": the chapter's word whole: " + key.text());
                    if (previous != null) assertFalse(key.rect().overlaps(previous), at + ": chapter keys apart");
                    previous = key.rect();
                    assertEquals(key.key().equals("chapter:" + open), key.latched(), at + ": the open chapter latched");
                }
                int right = p.bar() ? p.barTrack().x() : p.view().right();
                Integer keysRight = null;
                Rect last = null;
                assertEquals(GuideFile.load().chapter(open).steps().size(), p.rows().size(), at);
                for (var row : p.rows()) {
                    String r = at + ", " + row.step();
                    assertTrue(row.rect().x() >= p.view().x() && row.rect().right() <= right, r + ": the row in the glass " + row.rect());
                    if (last != null) assertTrue(row.rect().y() >= last.bottom(), r + ": below the step before");
                    last = row.rect();
                    var first = row.lines().getFirst();
                    assertEquals(first.y(), row.markRect().y(), r + ": the mark on the first line");
                    assertTrue(row.markRect().right() < first.x(), r + ": the mark before the text");
                    for (var line : row.lines()) {
                        assertTrue(M.width(line.text()) <= row.textWidth(), r + ": a line within its width: " + line.text());
                        assertTrue(line.x() + row.textWidth() <= right, r + ": its width in the glass");
                        for (var key : row.keys()) assertFalse(new Rect(line.x(), line.y(), M.width(line.text()), 9).overlaps(key.rect()), r + ": text off its key");
                    }
                    for (var key : row.keys()) {
                        assertTrue(key.rect().inside(row.rect()), r + ": its key in its row");
                        assertTrue(M.width(key.text()) <= key.rect().w() - 6, r + ": its key's word whole");
                        boolean beside = key.rect().x() > first.x() + row.textWidth();
                        if (beside) {
                            if (keysRight == null) keysRight = key.rect().right();
                            assertEquals(keysRight, key.rect().right(), r + ": the keys beside in one column");
                        } else assertTrue(key.rect().x() == first.x() || key.rect().x() > first.x(), r + ": a key under its text from its left");
                    }
                }
                assertTrue(p.content() > 0);
            }
    }

    static GuidePage.Page photoPage(int w, int h, String open, String photo) {
        var in = new GuidePage.Input(GuideFile.load(), Progress.NONE, open, null)
                .withPhotos(com.wormzjl.icheme.science.tutorial.guide.PhotoFile.load(), photo);
        return GuidePage.place(in, w, h, M, english(), "Light panel");
    }

    /**
     * Batch 2026-11-18-tutorial-photos, option B: at both sizes, for every chapter, the photo row inside the glass over the
     * steps (the thumbnail, its caption lines within their room and off the thumbnail and View, View's word whole), the first
     * step 8 px under it, the steps otherwise as without photos, and the press on the thumbnail or View is View.
     */
    @Test
    void thePhotoRowStandsOverTheStepsInsideTheGlass() {
        for (var size : SIZES)
            for (var open : CHAPTERS) {
                String at = size[0] + " by " + size[1] + ", " + open;
                var p = photoPage(size[0], size[1], open, null);
                var row = p.photoRow();
                assertNotNull(row, at + ": a row");
                assertNull(p.photo(), at);
                int right = p.bar() ? p.barTrack().x() : p.view().right();
                assertTrue(row.rect().x() >= p.view().x() && row.rect().right() <= right && row.rect().y() >= p.view().y(), at + ": the row in the glass " + row.rect());
                assertEquals(new Rect(p.view().x() + 3, p.view().y() + 3, GuidePage.THUMB_W, GuidePage.THUMB_H), row.thumb(), at + ": the thumbnail");
                var view = row.view().rect();
                assertTrue(view.inside(row.rect()) && view.right() <= right, at + ": View in the row");
                assertTrue(M.width(row.view().text()) <= view.w() - 6 && view.w() >= 48, at + ": View's word whole");
                assertFalse(view.overlaps(row.thumb()), at + ": View off the thumbnail");
                for (var line : row.caption()) {
                    var box = new Rect(line.x(), line.y(), M.width(line.text()), 9);
                    assertTrue(line.x() >= row.thumb().right() + 6 && box.right() <= view.x() - 6, at + ": a caption line within its room: " + line.text());
                    assertTrue(box.y() >= row.rect().y() && box.bottom() <= row.rect().bottom(), at + ": a caption line in the row");
                }
                // The sprite cut round the focus keeps the thumbnail's shape, inside the photo.
                var s = row.sprite();
                assertTrue(s.u() >= 0 && s.v() >= 0 && s.u() + s.w() <= s.atlasWidth() && s.v() + s.h() <= s.atlasHeight(), at + ": the cut inside the photo");
                assertEquals(GuidePage.THUMB_W / (double) GuidePage.THUMB_H, s.w() / (double) s.h(), .05, at + ": the cut keeps the thumbnail's shape");
                var firstStep = p.rows().getFirst().rect();
                assertEquals(row.rect().bottom() + GuidePage.PHOTO_GAP, firstStep.y() + 2, at + ": the first step 8 px under the row (its band 2 px over its top)");
                assertTrue(firstStep.y() >= row.rect().bottom(), at + ": the first step under the row");
                assertEquals(GuidePage.PHOTO_VIEW, p.action(row.thumb().x() + 2, row.thumb().y() + 2, 0), at + ": the thumbnail is View");
                assertEquals(GuidePage.PHOTO_VIEW, p.action(view.x() + 2, view.y() + 2, 0), at + ": View");
                // The tour's anchor "step" follows the rows down.
                assertEquals(p.rows().getFirst().rect(), p.anchors().get("step"), at + ": the step anchor on the first row");
                assertTrue(p.scrolls("photo") && p.scrolls(GuidePage.PHOTO_VIEW), at + ": the row scrolls");
                // Without photos the chapter lays out as before.
                var plain = page(Progress.NONE, size[0], size[1], open, null);
                assertNull(plain.photoRow(), at);
                assertEquals(plain.rows().size(), p.rows().size(), at);
            }
    }

    /**
     * The viewer at both sizes for every photo of every chapter: the option keys (several photos) across the top, apart, each
     * word whole, the shown one latched; the photo whole, its aspect kept, between the keys and the caption; the caption at
     * the foot left within its width; Back at the foot right; all inside the glass and apart. No scroll bar.
     */
    @Test
    void theViewerShowsEachPhotoWholeInsideTheGlass() {
        var guide = GuideFile.load();
        var photos = com.wormzjl.icheme.science.tutorial.guide.PhotoFile.load();
        for (var size : SIZES)
            for (var open : CHAPTERS)
                for (var id : guide.chapter(open).photos()) {
                    String at = size[0] + " by " + size[1] + ", " + open + ", " + id;
                    var p = photoPage(size[0], size[1], open, id);
                    var v = p.photo();
                    assertNotNull(v, at + ": the viewer");
                    assertFalse(p.bar(), at + ": no scroll bar");
                    assertTrue(p.rows().isEmpty() && p.photoRow() == null, at + ": in place of the steps");
                    var glass = p.view();
                    assertEquals(guide.chapter(open).photos().size() > 1 ? guide.chapter(open).photos().size() : 0, v.options().size(), at + ": an option a photo");
                    for (int i = 0; i < v.options().size(); i++) {
                        var key = v.options().get(i);
                        assertTrue(key.rect().inside(glass), at + ": an option in the glass");
                        assertTrue(M.width(key.text()) <= key.rect().w() - 6, at + ": its word whole: " + key.text());
                        assertEquals(key.key().equals(GuidePage.PHOTO_SHOW + id), key.latched(), at + ": the shown one latched");
                        for (int j = 0; j < i; j++) assertFalse(key.rect().overlaps(v.options().get(j).rect()), at + ": options apart");
                        assertTrue(v.image().y() > key.rect().bottom(), at + ": the photo under the options");
                    }
                    var frame = new Rect(v.image().x() - 1, v.image().y() - 1, v.image().w() + 2, v.image().h() + 2);
                    assertTrue(frame.inside(glass), at + ": the photo and its outline in the glass " + frame);
                    var photo = photos.photo(id);
                    assertEquals(photo.w() / (double) photo.h(), v.image().w() / (double) v.image().h(), 2.0 / Math.min(v.image().w(), v.image().h()) * photo.w() / photo.h() + .01,
                            at + ": the aspect kept");
                    assertTrue(v.image().h() >= 40, at + ": the photo large enough to see: " + v.image());
                    var back = v.back().rect();
                    assertTrue(back.inside(glass) && M.width(v.back().text()) <= back.w() - 6, at + ": Back in the glass, whole");
                    assertFalse(frame.overlaps(back), at + ": the photo off Back");
                    for (var line : v.caption()) {
                        var box = new Rect(line.x(), line.y(), M.width(line.text()), 9);
                        assertTrue(box.inside(glass), at + ": a caption line in the glass: " + line.text());
                        assertFalse(box.overlaps(back) || box.overlaps(frame), at + ": a caption line off Back and the photo: " + line.text());
                    }
                    assertEquals(GuidePage.PHOTO_BACK, p.action(back.x() + 2, back.y() + 2, 0), at);
                    assertTrue(p.anchors().containsKey("photo") && p.anchors().containsKey(GuidePage.PHOTO_BACK), at + ": its anchors");
                    assertFalse(p.scrolls("photo"), at + ": the viewer stands still");
                }
    }

    /**
     * P5: every equipment page at both sizes: its icon (a kind's) and its texts inside the glass, above its keys and never wider
     * than its text area (a long name wraps, never shortened); Back always, Watch where it has a film, Tour where a tour,
     * Next in the unit where the chain goes on; each key's word whole, the keys apart and inside the glass; and a page that
     * scrolls ends with its last line in view.
     */
    @Test
    void everyEquipmentPageStandsInsideTheGlassUncut() {
        var pages = com.wormzjl.icheme.science.tutorial.guide.PageFile.load();
        assertEquals(45, pages.pages().size(), "every kind's page and the control valve's");
        for (var size : SIZES)
            for (var id : pages.pages().keySet()) {
                String at = size[0] + " by " + size[1] + ", " + id;
                var p = GuidePage.place(new GuidePage.Input(GuideFile.load(), Progress.NONE, "unit", null).withPage(pages, id), size[0], size[1], M, english(), "Light panel");
                var e = p.equipment();
                assertNotNull(e, at);
                assertTrue(p.rows().isEmpty() && p.card() == null, at + ": the page in place of the steps");
                assertEquals(e.text(), p.view(), at + ": its texts scroll in the glass");
                assertTrue(e.text().inside(p.well()), at + ": its text area in the glass");
                int right = p.bar() ? p.barTrack().x() : e.text().right();
                // Picture first: at the glass's top, in the films' glass's shape, the lines scrolling under it.
                var pic = e.picture();
                assertTrue(pic.inside(p.well()) && pic.bottom() < e.text().y(), at + ": its picture at the top, over the lines");
                assertEquals(GuidePage.PICTURE_ASPECT, pic.w() / (double) pic.h(), .05, at + ": the picture in the films' glass's shape");
                assertTrue(pic.w() >= .5 * p.well().w(), at + ": a picture, not an icon: " + pic);
                assertTrue(e.text().h() >= 3 * 10, at + ": room for three lines under it");
                for (var t : e.texts()) assertTrue(t.x() >= e.text().x() && t.x() + M.width(t.text()) <= right, at + ": a line within its width: " + t.text());
                var keys = e.keys().stream().map(GuidePage.Key::key).toList();
                assertTrue(keys.contains(GuidePage.PAGE_BACK), at + ": Back");
                assertEquals(e.page().film() != null, keys.contains(GuidePage.PAGE_FILM), at + ": Watch where it has a film");
                assertEquals(e.page().tour() != null, keys.contains(GuidePage.PAGE_TOUR), at + ": Tour where it has one");
                assertEquals(pages.next(id) != null, keys.contains(GuidePage.PAGE_NEXT), at + ": Next where the unit goes on");
                for (var key : e.keys()) {
                    assertTrue(key.rect().inside(p.well()) && key.rect().y() >= e.text().bottom(), at + ": " + key.key() + " under the texts, in the glass");
                    assertTrue(M.width(key.text()) <= key.rect().w() - 6, at + ": its word whole: " + key.text());
                    for (var other : e.keys()) if (other != key) assertFalse(key.rect().overlaps(other.rect()), at + ": keys apart");
                    assertEquals(key.key(), p.action(key.rect().x() + 1, key.rect().y() + 1, 0), at + ": the key answers its press");
                }
                if (p.bar()) assertTrue(e.texts().getLast().y() + 9 - p.maxOffset() <= e.text().bottom(), at + ": its last line in view at its end");
                else assertEquals(0, p.maxOffset(), at);
            }
    }

    @Test
    void theCurrentStepIsTheFirstNotDone() {
        var guide = GuideFile.load();
        for (var open : CHAPTERS)
            for (var progress : states()) {
                var p = page(progress, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, open, null);
                String current = progress.current(guide);
                for (var row : p.rows()) {
                    var expected = progress.done(row.step()) ? GuidePage.Mark.DONE : row.step().equals(current) ? GuidePage.Mark.CURRENT : GuidePage.Mark.OPEN;
                    assertEquals(expected, row.mark(), row.step());
                }
                for (var chapter : guide.chapters())
                    assertEquals(chapter.steps().stream().allMatch(s -> progress.done(chapter.id(s))), p.finished().get("chapter:" + chapter.id()), chapter.id() + ": its done mark");
            }
        assertEquals("welcome/help", states().get(1).current(guide));
        assertEquals("crude/what", new Progress(Set.of("welcome/guide", "welcome/units", "welcome/help")).current(guide), "chapter 1 follows chapter 0");
    }

    @Test
    void theMediaKeysAndTheTermStandWhereTheStepsAsk() {
        var p = page(Progress.NONE, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, null);
        var anchors = p.anchors();
        for (var key : List.of("title", "help", "theme", "chapters", "chapter:welcome", "chapter:crude", "step", "media", "units:use", "units:keep"))
            assertTrue(anchors.containsKey(key), key);
        assertEquals("units:use", p.action(anchors.get("units:use").x() + 2, anchors.get("units:use").y() + 2, 0));
        assertEquals("help", p.action(p.help().x() + 2, p.help().y() + 2, 0));
        assertNull(p.action(anchors.get("chapter:welcome").x() + 2, anchors.get("chapter:welcome").y() + 2, 0), "the open chapter's key is latched");
        var crude = page(Progress.NONE, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "crude", null);
        for (var step : GuideFile.load().chapter("crude").steps()) assertTrue(crude.anchors().containsKey("media:crude/" + step.id()), step.id());
        var terms = new java.util.ArrayList<String>();
        for (var row : crude.rows()) for (var l : row.lines()) for (var u : l.underlines()) if (!terms.contains(u.term())) terms.add(u.term());
        assertEquals(List.of("hydrocarbon", "gas", "naphtha", "kerosene", "diesel", "gas_oil", "residue", "contents", "salt", "hydrolysable_chloride", "still"), terms, "every term underlined, in order");
        var first = crude.rows().getFirst();
        var underline = first.lines().stream().flatMap(l -> l.underlines().stream()).findFirst().orElseThrow();
        var line = first.lines().stream().filter(l -> !l.underlines().isEmpty()).findFirst().orElseThrow();
        assertTrue(crude.hover(underline.x0() + 1, line.y() + 2, 0).startsWith("hydrocarbon: A molecule"), "the term's hover is its definition");
        // P2b: the still's chapter: its films and card, its five terms in order, and the charge step's source filled in.
        var still = page(Progress.NONE, GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT, "still", null);
        for (var id : List.of("build", "watch", "cut")) assertTrue(still.anchors().containsKey("media:still/" + id), id);
        var water = still.rows().get(2);
        assertEquals("still/water", water.step());
        assertEquals(List.of("read:still/water"), water.keys().stream().map(k -> k.key()).toList(), "a step to read has its Got it key");
        assertEquals("Got it", water.keys().getFirst().text());
        var stillTerms = new java.util.ArrayList<String>();
        for (var row : still.rows()) for (var l : row.lines()) for (var u : l.underlines()) if (!stillTerms.contains(u.term())) stillTerms.add(u.term());
        assertEquals(List.of("vapour", "condenser", "distillate", "feeder", "cut"), stillTerms);
        var charge = still.rows().get(1);
        String text = String.join(" ", charge.lines().stream().map(l -> l.text()).toList());
        assertTrue(text.contains("Fluid Generator") && !text.contains("%s"), text);
    }

    @Test
    void anOpenCardStandsInsideTheGlass() {
        for (var size : SIZES)
            for (var step : List.of("crude/what", "crude/barrel", "crude/why", "crude/road", "crude/parts", "still/cut")) {
            var p = page(Progress.NONE, size[0], size[1], step);
            var c = p.card();
            assertNotNull(c, step);
            assertTrue(p.rows().isEmpty(), "the card stands in place of the steps");
            for (var r : List.of(c.drawing(), c.slider(), c.back().rect())) assertTrue(r.inside(p.view()), size[0] + " " + step + ": " + r + " in " + p.view());
            assertTrue(c.slider().right() < c.back().rect().x(), "the slider before Back");
            assertEquals(c.card().options().size(), c.options().size(), step);
            for (int i = 0; i < c.options().size(); i++) {
                var key = c.options().get(i);
                assertTrue(key.rect().inside(p.view()) && key.rect().bottom() <= c.drawing().y(), step + ": option " + i + " over the drawing");
                assertTrue(M.width(key.text()) <= key.rect().w() - 6, size[0] + " " + step + ": the option's word whole: " + key.text());
                if (i > 0) assertFalse(key.rect().overlaps(c.options().get(i - 1).rect()));
                assertEquals(GuidePage.CardPlace.OPTION + i, p.action(key.rect().x() + 2, key.rect().y() + 2, 0));
            }
            for (var hit : c.card().hits(c.drawing(), 0)) assertTrue(hit.rect().inside(c.drawing()), size[0] + " " + step + ": a place to press in the drawing " + hit.rect() + " in " + c.drawing());
            assertTrue(c.drawing().bottom() <= c.captionY(), "the caption under the drawing");
            for (var line : c.caption()) assertTrue(M.width(line) <= p.view().w() - 8, "the caption wraps: " + line);
            assertTrue(c.captionY() + c.caption().size() * Measure.LINE <= c.back().rect().y(), "the caption over the slider row");
            assertEquals(0, c.control(c.slider().x()), 1e-9);
            assertEquals(1, c.control(c.slider().right()), 1e-9);
            assertTrue(c.knob(1).inside(new Rect(c.slider().x(), c.slider().y() - 5, c.slider().w(), 18)));
            assertEquals("card:back", p.action(c.back().rect().x() + 2, c.back().rect().y() + 2, 0));
        }
    }

    @Test
    void theHudLineIsCutWithAnEllipsis() {
        assertEquals("Short line.", GuideHud.line("Short line.", 300, M));
        var cut = GuideHud.line("This guide teaches you one small step at a time. A step's mark fills when you have done it.", 120, M);
        assertTrue(cut.endsWith(GuideHud.ELLIPSIS) && M.width(cut) <= 120, cut);
    }
}
