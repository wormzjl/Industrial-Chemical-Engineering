package com.wormzjl.icheme.client.gui.tutorial;

import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.tutorial.cards.Card;
import com.wormzjl.icheme.client.gui.tutorial.cards.Cards;
import com.wormzjl.icheme.science.tutorial.guide.Glossary;
import com.wormzjl.icheme.science.tutorial.guide.Guide;
import com.wormzjl.icheme.science.tutorial.guide.Marked;
import com.wormzjl.icheme.science.tutorial.guide.Pages;
import com.wormzjl.icheme.science.tutorial.guide.Photos;
import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The field guide's page (batch 2026-11-12-tutorial-system, P1; TUTORIAL_SYSTEM_PLAN.md section 3.3), with no Minecraft
 * class, so the screen, the gates and the render tool place and draw the same page. The title strip with the help and
 * theme keys; the chapters on the door at the left under their plate, the open one latched, a finished one with a done
 * mark; the open chapter's steps on the HMI glass at the right, each with its mark (done, current, open), its sentence
 * wrapped and never cut (a marked term underlined) and its media key ("Watch", "Open", or the two unit choices), beside
 * the sentence where the glass has room, under it where not. A step's card opens in place of the steps, with its caption,
 * its slider and Back. Panel coordinates; the steps scroll in the glass (content coordinates, moved up by the offset).
 * Designed at 464 by 254, checked at 320 by 240.
 */
public final class GuidePage {
    public static final String KEY = Guide.KEY;
    public static final String CHAPTERS_TAB = "section:chapters", ITEMS_TAB = "section:items";
    public static final int DESIGN_WIDTH = 464, DESIGN_HEIGHT = 254;
    /** The door's and the glass's top; a mark's side; the room between a step's mark and its text; between two steps. */
    public static final int TOP = DialogColumns.TOP, MARK = 8, MARK_GAP = 6, STEP_GAP = 8, KEY_H = Column.WIDGET, KEY_GAP = Column.BUTTON_GAP;
    /** The narrowest a step's text may get beside its keys; narrower, the keys go under it. */
    public static final int BESIDE_MIN = 100;

    private GuidePage() {
    }

    /**
     * What the page shows: the guide, the player's progress, the open chapter, and the step whose card is open (null: the
     * steps); P4b: the player's temperature format, for a step's {@code {<kelvin> K}}.
     */
    public record Input(Guide guide, Progress progress, String open, @Nullable String card, java.util.function.DoubleFunction<String> temperature, @Nullable Pages pages,
                        @Nullable String page, @Nullable Photos photos, @Nullable String photo, int doorFirst) {
        /** The door's first chapter key where the door pages ({@link DoorScroll}); -1 keeps the open chapter's key in view. */
        public Input(Guide guide, Progress progress, String open, @Nullable String card, java.util.function.DoubleFunction<String> temperature, @Nullable Pages pages,
                     @Nullable String page, @Nullable Photos photos, @Nullable String photo) {
            this(guide, progress, open, card, temperature, pages, page, photos, photo, -1);
        }

        /** The same with the door's first chapter key {@code first} where the door pages (-1: the open chapter's in view). */
        public Input withDoorFirst(int first) {
            return new Input(guide, progress, open, card, temperature, pages, page, photos, photo, first);
        }

        /** With no photograph (batch 2026-11-18-tutorial-photos): no photo row, the steps as before. */
        public Input(Guide guide, Progress progress, String open, @Nullable String card, java.util.function.DoubleFunction<String> temperature, @Nullable Pages pages,
                     @Nullable String page) {
            this(guide, progress, open, card, temperature, pages, page, null, null);
        }

        /** The same with the chapters' photographs from {@code photos}, and the photo {@code photo} open in the viewer (null: none). */
        public Input withPhotos(Photos photos, @Nullable String photo) {
            return new Input(guide, progress, open, card, temperature, pages, page, photos, photo, doorFirst);
        }

        /** In °C: the render tool's and the tests' page. */
        public Input(Guide guide, Progress progress, String open, @Nullable String card) {
            this(guide, progress, open, card, com.wormzjl.icheme.client.gui.tutorial.cards.Card.CELSIUS);
        }

        /** With no equipment page open. */
        public Input(Guide guide, Progress progress, String open, @Nullable String card, java.util.function.DoubleFunction<String> temperature) {
            this(guide, progress, open, card, temperature, null, null);
        }

        /** P5: the same, with the equipment page {@code page} of {@code pages} open in the glass (null: none). */
        public Input withPage(Pages pages, @Nullable String page) {
            return new Input(guide, progress, open, card, temperature, pages, page, photos, photo, doorFirst);
        }
    }

    /** P5: an equipment page's keys' actions: its film, its screen's tour, the next page in the crude unit, back to where the player came from. */
    public static final String PAGE_FILM = "page:film", PAGE_TOUR = "page:tour", PAGE_NEXT = "page:next", PAGE_BACK = "page:back";
    /** The room between an equipment page's name and its lines and between two lines. */
    public static final int HEADER_GAP = 6, LINE_GAP = 4;
    /** An equipment page's picture: the films' glass's shape (432 by 148), at most this share of the room over the keys. */
    public static final double PICTURE_ASPECT = 432 / 148.0, PICTURE_SHARE = .5;

    /**
     * An open equipment page in the glass (batch 2026-11-12-tutorial-system, P5): the page; its picture's place at the
     * glass's top (panel coordinates; it stays while the lines scroll), where the screen draws the kind's picture
     * ({@code PagePicture}: its film's first stop, else its body); its name and lines, each with its colour, in content
     * coordinates, scrolling in {@code text} (panel) under the picture; its keys at the glass's foot (Watch, Tour and Next
     * where it has them, Back always).
     */
    public record EquipmentPlace(Pages.Page page, Rect picture, List<Text> texts, Rect text, List<Key> keys) {
        public EquipmentPlace {
            texts = List.copyOf(texts);
            keys = List.copyOf(keys);
        }

        public @Nullable Key key(String action) {
            for (var key : keys) if (key.key().equals(action)) return key;
            return null;
        }
    }

    /** A line of text placed at its top left, in its colour. */
    public record Text(String text, int x, int y, int colour) {
    }

    public enum Mark {
        DONE, CURRENT, OPEN;

        /** The mark's hover text's key. */
        public String hintKey() {
            return KEY + "mark." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A push button the page draws: its action key, place, word and hover (or null), and whether it stands latched. */
    public record Key(String key, Rect rect, String text, @Nullable String hint, boolean latched) {
    }

    /** One line of a step's sentence: its text's top left, and its marked terms' underlines (x0, x1 and the term). */
    public record Line(String text, int x, int y, List<Underline> underlines) {
    }

    public record Underline(int x0, int x1, String term) {
    }

    /** A step as placed (content coordinates): its id across the guide, its mark, its band, the mark's box, its lines, its keys, its text's width. */
    public record Row(String step, Mark mark, Rect rect, Rect markRect, List<Line> lines, List<Key> keys, int textWidth) {
    }

    /**
     * An open card's place (panel coordinates): the option keys over the drawing (action {@code card:option:<i>}), the
     * drawing, the caption's lines and top left, the control's label and slider, Back.
     */
    public record CardPlace(String step, Card card, List<Key> options, Rect drawing, List<String> caption, int captionX, int captionY, String label, int labelX,
                            Rect slider, Key back) {
        public CardPlace {
            options = List.copyOf(options);
        }

        public static final String OPTION = "card:option:";

        /** The slider's knob at {@code control}. */
        public Rect knob(double control) {
            int x = slider.x() + (int) Math.round((slider.w() - KNOB) * Math.clamp(control, 0, 1));
            return new Rect(x, slider.y() - 5, KNOB, 18);
        }

        /** The control at a pointer's x on the slider. */
        public double control(double x) {
            return Math.clamp((x - slider.x() - KNOB / 2.0) / Math.max(1, slider.w() - KNOB), 0, 1);
        }
    }

    /** The photo actions: the row's View (and its thumbnail), a viewer's choice of photo, the viewer's Back. */
    public static final String PHOTO_VIEW = "photo:view", PHOTO_SHOW = "photo:show:", PHOTO_BACK = "photo:back";
    /** The row's thumbnail; the room between the row and the first step. */
    public static final int THUMB_W = 64, THUMB_H = 48, PHOTO_GAP = 8;

    /**
     * A chapter's photo row (batch 2026-11-18-tutorial-photos, option B; content coordinates, it scrolls with the steps above
     * the first): the photo, its thumbnail's box and the texture's rectangle cut round its focus, the caption's lines beside it
     * (none where the glass is too narrow), View at the glass's right, the row's band.
     */
    public record PhotoRow(Photos.Photo photo, Rect thumb, Sprite sprite, List<Text> caption, Key view, Rect rect) {
        public PhotoRow {
            caption = List.copyOf(caption);
        }
    }

    /**
     * The open photo viewer in place of the steps (panel coordinates): the photo, the option keys across the top where the
     * chapter has several photos ({@code photo:show:<id>}, the shown one latched), the photo whole and centred, its caption
     * at the foot left, Back at the foot right.
     */
    public record PhotoPlace(Photos.Photo photo, List<Key> options, Rect image, Sprite sprite, List<Text> caption, Key back) {
        public PhotoPlace {
            options = List.copyOf(options);
            caption = List.copyOf(caption);
        }
    }

    public static final int KNOB = 8;
    /** An option key's width beyond its word. */
    public static final int OPTION_PAD = 8;

    /** The title and section tabs shared by Chapters and Items. */
    public record Navigation(TitleStrip.Strip strip, Key chapters, Key items) {
        public @Nullable String action(double x, double y) {
            if (!chapters.latched() && chapters.rect().contains(x, y)) return CHAPTERS_TAB;
            if (!items.latched() && items.rect().contains(x, y)) return ITEMS_TAB;
            return null;
        }

        public void draw(Canvas c, Skin skin, @Nullable String hover) {
            skin.title(c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
            skin.button(c, chapters.rect(), chapters.text(), chapters.latched() ? Skin.Press.CURRENT : Skin.Press.REST,
                    CHAPTERS_TAB.equals(hover));
            skin.button(c, items.rect(), items.text(), items.latched() ? Skin.Press.CURRENT : Skin.Press.REST,
                    ITEMS_TAB.equals(hover));
        }
    }

    public static Navigation navigation(int width, Measure m, Function<String, String> tr, boolean itemsOpen) {
        String title = tr.apply(KEY + "title");
        String chapters = tr.apply(KEY + "items.chapters"), items = tr.apply(KEY + "items.title");
        int chaptersWidth = Math.max(69, m.width(chapters) + 12), itemsWidth = Math.max(50, m.width(items) + 12);
        int gap = Column.BUTTON_GAP;
        int helpX = TitleStrip.keys(width, 2).get(1).x();
        int titleRight = TitleStrip.TITLE_X + m.width(title) + 4;
        int x = Math.min(Math.max(83, titleRight + TitleStrip.GAP), helpX - gap - chaptersWidth - gap - itemsWidth);
        var strip = TitleStrip.place(width, width - 10 - x, title, m);
        var chaptersRect = new Rect(x, TitleStrip.TOP, chaptersWidth, TitleStrip.HEIGHT);
        var itemsRect = new Rect(chaptersRect.right() + gap, TitleStrip.TOP, itemsWidth, TitleStrip.HEIGHT);
        return new Navigation(strip, new Key(CHAPTERS_TAB, chaptersRect, chapters, null, !itemsOpen),
                new Key(ITEMS_TAB, itemsRect, items, null, itemsOpen));
    }

    /** The door's chapter keys up and down: a press on its bar's track above or below the thumb. */
    public static final String DOOR_UP = "door:up", DOOR_DOWN = "door:down";
    /** The paged door's bar: narrow, in the 8 px between the door and the glass. */
    public static final int DOOR_BAR = 4;

    /**
     * A door whose chapter keys do not all fit the panel's height (eleven chapters at 312 by 232): it shows {@code shown} of
     * the {@code total} keys from key {@code first}, with a scroll bar on {@code track} right of them. The wheel over the
     * door, or a press on the track, moves it by one key; the open chapter's key stands in view when the page is opened.
     */
    public record DoorScroll(int first, int shown, int total, Rect track) {
        /** The largest first key. */
        public int max() {
            return total - shown;
        }

        /** The thumb on the track, the keys counted as rows. */
        public Rect thumb() {
            return ScrollView.thumb(track, track.h() * total / Math.max(1, shown), track.h() * first / Math.max(1, shown));
        }
    }

    /** The page as placed. */
    public record Page(int width, int height, String title, Navigation navigation, Rect help, Rect theme, String themeHint,
                       Column door, @Nullable DoorScroll doorScroll, Map<String, Key> chapters, Map<String, Boolean> finished, Rect well, Rect view, int content, boolean bar,
                       List<Row> rows, @Nullable CardPlace card, @Nullable EquipmentPlace equipment, @Nullable PhotoRow photoRow, @Nullable PhotoPlace photo,
                       Function<String, String> tr) {
        public Page {
            chapters = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(chapters));
            finished = Map.copyOf(finished);
            rows = List.copyOf(rows);
        }

        public TitleStrip.Strip strip() {
            return navigation.strip();
        }

        /** Whether the door is hidden: a wide card is open over the glass's whole width (brief 19). */
        public boolean doorHidden() {
            return card != null && card.card().wide();
        }

        /** Whether panel point ({@code x}, {@code y}) lies on the door or on its bar, where the wheel moves a paged door's keys. */
        public boolean overDoor(double x, double y) {
            return door.bounds().contains(x, y) || doorScroll != null && doorScroll.track().contains(x, y);
        }

        /** The scroll bar's place, right of the steps inside the glass, where they scroll. */
        public Rect barTrack() {
            return new Rect(view.right() - ScrollView.BAR, view.y(), ScrollView.BAR, view.h());
        }

        /** The largest scroll offset. */
        public int maxOffset() {
            return Math.max(0, content - view.h());
        }

        /**
         * Every anchor a tour may name, by key, in content coordinates for the steps ({@link #scrolls}) and panel
         * coordinates for the rest: {@code title}, {@code help}, {@code theme}, {@code chapters}, {@code chapter:<id>},
         * {@code step:<id>}, {@code mark:<id>}, each key's own ({@code media:<id>}, {@code units:use}, {@code units:keep}),
         * {@code step} (the current step's row, or the open chapter's first) and {@code media} (the current step's key, or
         * the chapter's first).
         */
        public Map<String, Rect> anchors() {
            var out = new LinkedHashMap<String, Rect>();
            out.put("title", strip().plate());
            out.put("help", help);
            out.put("theme", theme);
            var group = door.rows().getFirst().rect();
            out.put("chapters", new Rect(group.x(), group.y(), group.w(), group.h() - Column.GROUP_GAP));
            out.put(ITEMS_TAB, navigation.items().rect());
            for (var e : chapters.entrySet()) out.put(e.getKey(), e.getValue().rect());
            Row current = null;
            Key media = null;
            for (var row : rows) {
                out.put("step:" + row.step(), row.rect());
                out.put("mark:" + row.step(), row.markRect());
                for (var key : row.keys()) out.put(key.key(), key.rect());
                if (row.mark() == Mark.CURRENT) current = row;
            }
            if (current == null && !rows.isEmpty()) current = rows.getFirst();
            if (current != null) {
                out.put("step", current.rect());
                if (!current.keys().isEmpty()) media = current.keys().getFirst();
            }
            for (var row : rows) if (media == null && !row.keys().isEmpty()) media = row.keys().getFirst();
            if (media != null) out.put("media", media.rect());
            if (card != null) {
                for (var key : card.options()) out.put(key.key(), key.rect());
                out.put("card:back", card.back().rect());
            }
            if (equipment != null) for (var key : equipment.keys()) out.put(key.key(), key.rect());
            if (photoRow != null) {
                out.put("photo", photoRow.thumb());
                out.put(PHOTO_VIEW, photoRow.view().rect());
            }
            if (photo != null) {
                out.put("photo", photo.image());
                for (var key : photo.options()) out.put(key.key(), key.rect());
                out.put(PHOTO_BACK, photo.back().rect());
            }
            return out;
        }

        /** Whether an anchor lies on the scrolling glass: the steps' and the photo row's. */
        public boolean scrolls(String anchor) {
            return anchor.equals("step") || anchor.equals("media") || anchor.startsWith("step:") || anchor.startsWith("mark:") || anchor.startsWith("media:")
                    || anchor.startsWith("units:") || photo == null && (anchor.equals("photo") || anchor.equals(PHOTO_VIEW));
        }

        /** {@code content} on the panel at scroll {@code offset}. */
        public Rect onPanel(Rect content, int offset) {
            return content.moved(0, -offset);
        }

        /** The offset that shows {@code content} whole, the nearest to {@code offset}. */
        public int reveal(Rect content, int offset) {
            int top = content.y() - view.y(), bottom = content.bottom() - view.y();
            int next = offset;
            if (bottom - next > view.h()) next = bottom - view.h();
            if (top < next) next = top;
            return Math.clamp(next, 0, maxOffset());
        }

        /** The action at panel point ({@code x}, {@code y}) with the steps scrolled by {@code offset}, or null. */
        public @Nullable String action(double x, double y, int offset) {
            if (help.contains(x, y)) return "help";
            if (theme.contains(x, y)) return "theme";
            var section = navigation.action(x, y);
            if (section != null) return section;
            if (!doorHidden()) for (var key : chapters.values()) if (!key.latched() && key.rect().contains(x, y)) return key.key();
            if (!doorHidden() && doorScroll != null && doorScroll.track().contains(x, y)) {
                var thumb = doorScroll.thumb();
                return y < thumb.y() ? DOOR_UP : y >= thumb.bottom() ? DOOR_DOWN : null;
            }
            if (card != null) {
                for (var key : card.options()) if (key.rect().contains(x, y)) return key.key();
                return card.back().rect().contains(x, y) ? card.back().key() : null;
            }
            if (equipment != null) {
                for (var key : equipment.keys()) if (key.rect().contains(x, y)) return key.key();
                return null;
            }
            if (photo != null) {
                for (var key : photo.options()) if (key.rect().contains(x, y)) return key.key();
                return photo.back().rect().contains(x, y) ? PHOTO_BACK : null;
            }
            if (!view.contains(x, y)) return null;
            if (photoRow != null && (onPanel(photoRow.view().rect(), offset).contains(x, y) || onPanel(photoRow.thumb(), offset).contains(x, y))) return PHOTO_VIEW;
            for (var row : rows) for (var key : row.keys()) if (onPanel(key.rect(), offset).contains(x, y)) return key.key();
            return null;
        }

        /** The hover text at panel point ({@code x}, {@code y}), or null: a key's, a mark's, a marked term's definition. */
        public @Nullable String hover(double x, double y, int offset) {
            if (help.contains(x, y)) return tr.apply(KEY + "help");
            if (theme.contains(x, y)) return themeHint;
            if (!doorHidden()) for (var e : chapters.entrySet()) if (e.getValue().rect().contains(x, y)) return e.getValue().hint();
            if (equipment != null) {
                for (var key : equipment.keys()) if (key.rect().contains(x, y)) return key.hint();
                return null;
            }
            if (card != null || photo != null || !view.contains(x, y)) return null;
            for (var row : rows) {
                for (var key : row.keys()) if (onPanel(key.rect(), offset).contains(x, y)) return key.hint();
                if (onPanel(row.markRect(), offset).contains(x, y)) return tr.apply(row.mark().hintKey());
                for (var line : row.lines())
                    for (var u : line.underlines()) {
                        int ly = line.y() - offset;
                        if (x >= u.x0() && x < u.x1() && y >= ly - 1 && y < ly + Measure.LINE)
                            return tr.apply(Glossary.wordKey(u.term())) + ": " + tr.apply(Glossary.definitionKey(u.term()));
                    }
            }
            return null;
        }

        /**
         * Draws the page in {@code skin}: the door, the title strip and its keys, the glass with the steps scrolled by
         * {@code offset} (or the open card in {@code state}), {@code hover} the action under the pointer. Loops of fills go in
         * one batch each.
         */
        public void draw(Canvas c, Skin skin, int offset, @Nullable String hover, Card.State state) {
            skin.page(c, new Rect(0, 0, width, height));
            navigation.draw(c, skin, hover);
            skin.iconKey(c, help, Skin.Icon.HELP, "help".equals(hover));
            skin.iconKey(c, theme, Skin.Icon.THEME, "theme".equals(hover));
            if (!doorHidden()) door.draw(c, 0, skin);
            if (!doorHidden() && doorScroll != null) skin.scrollbar(c, doorScroll.track(), doorScroll.thumb(), false);
            if (!doorHidden()) for (var e : chapters.entrySet()) {
                var key = e.getValue();
                var press = key.latched() ? Skin.Press.CURRENT : Skin.Press.REST;
                var r = key.rect();
                if (!finished.getOrDefault(e.getKey(), false)) skin.button(c, r, key.text(), press, key.key().equals(hover));
                else {
                    // P4b: a finished chapter's title stands centred right of its done mark, not under it.
                    skin.button(c, r, "", press, key.key().equals(hover));
                    mark(c, new Rect(r.x() + 5, r.y() + 5, MARK, MARK), Mark.DONE);
                    Skin.centred(c, new Rect(r.x() + 5 + MARK, r.y(), r.w() - 5 - MARK, r.h()), key.text(), skin.legend(press));
                }
            }
            skin.well(c, well);
            if (card != null) {
                drawCard(c, skin, card, state, hover, tr);
                return;
            }
            if (photo != null) {
                drawPhoto(c, skin, photo, hover);
                return;
            }
            if (equipment != null) drawEquipment(c, skin, equipment, offset, hover);
            else drawRows(c, skin, offset, hover);
            if (bar) {
                var track = barTrack();
                int thumb = Math.max(12, track.h() * view.h() / Math.max(1, content));
                int y = track.y() + (track.h() - thumb) * offset / Math.max(1, maxOffset());
                skin.scrollbar(c, track, new Rect(track.x(), y, track.w(), thumb), false);
            }
        }

        private void drawRows(Canvas c, Skin skin, int offset, @Nullable String hover) {
            c.clip(view);
            if (photoRow != null) {
                var t = onPanel(photoRow.thumb(), offset);
                c.sprite(photoRow.sprite(), t.x(), t.y(), t.right(), t.bottom(), 0xFFFFFFFF);
                c.batch(() -> {
                    c.outline(t.x() - 1, t.y() - 1, t.w() + 2, t.h() + 2, Palette.MUTED);
                    for (var line : photoRow.caption()) c.text(line.text(), line.x(), line.y() - offset, line.colour());
                });
                skin.button(c, onPanel(photoRow.view().rect(), offset), photoRow.view().text(), Skin.Press.REST, PHOTO_VIEW.equals(hover));
            }
            c.batch(() -> {
                for (var row : rows) {
                    var r = onPanel(row.rect(), offset);
                    if (row.mark() == Mark.CURRENT) c.fill(r.x(), r.y(), r.right(), r.bottom(), DialogColumns.BAND);
                    mark(c, onPanel(row.markRect(), offset), row.mark());
                    for (var line : row.lines())
                        for (var u : line.underlines()) c.fill(u.x0(), line.y() - offset + 9, u.x1(), line.y() - offset + 10, Palette.ACCENT);
                }
            });
            for (var row : rows) {
                int colour = row.mark() == Mark.DONE ? Palette.MUTED : Palette.TEXT;
                for (var line : row.lines()) c.text(line.text(), line.x(), line.y() - offset, colour);
                for (var key : row.keys()) skin.button(c, onPanel(key.rect(), offset), key.text(), Skin.Press.REST, key.key().equals(hover));
            }
            c.unclip();
        }
    }

    /**
     * An open equipment page: its picture's frame (the screen draws the picture in it), its texts scrolled by {@code offset}
     * in its text area, its keys at the foot.
     */
    private static void drawEquipment(Canvas c, Skin skin, EquipmentPlace p, int offset, @Nullable String hover) {
        var f = p.picture();
        c.batch(() -> c.outline(f.x() - 1, f.y() - 1, f.w() + 2, f.h() + 2, Palette.MUTED));
        c.clip(p.text());
        c.batch(() -> {
            for (var t : p.texts()) c.text(t.text(), t.x(), t.y() - offset, t.colour());
        });
        c.unclip();
        for (var key : p.keys()) skin.button(c, key.rect(), key.text(), Skin.Press.REST, key.key().equals(hover));
    }

    /**
     * An equipment page in the glass {@code view}: its keys at the foot (one row where their words fit, else Watch and Tour
     * over Next and Back, each row's keys sharing its width, a row whose words still do not fit stacked); above them its
     * header (icon and name, the name wrapped beside the icon, never shortened) and its lines, wrapped, scrolling where taller.
     */
    private static EquipmentPlace equipment(Pages pages, Pages.Page page, Rect view, Measure m, Function<String, String> tr, int bar) {
        var media = new ArrayList<String[]>();
        if (page.film() != null) media.add(new String[]{PAGE_FILM, tr.apply(KEY + "watch"), null});
        if (page.tour() != null) media.add(new String[]{PAGE_TOUR, tr.apply(Pages.KEY + "tour"), tr.apply(Pages.KEY + "tour.hint")});
        var tail = new ArrayList<String[]>();
        var next = pages.next(page.id());
        if (next != null) tail.add(new String[]{PAGE_NEXT, tr.apply(Pages.KEY + "next"), tr.apply(next.nameKey())});
        tail.add(new String[]{PAGE_BACK, tr.apply(KEY + "back"), null});
        int x0 = view.x() + 2, w = view.w() - 4, bottom = view.bottom() - 2;
        var keys = new ArrayList<Key>();
        var all = new ArrayList<>(media);
        all.addAll(tail);
        int total = (all.size() - 1) * KEY_GAP;
        for (var k : all) total += Math.max(48, m.width(k[1]) + 12);
        int top;
        if (total <= w) {
            // One row: the media keys and Next from the left, Back at the right.
            int x = x0;
            for (int i = 0; i < all.size() - 1; i++) {
                int bw = Math.max(48, m.width(all.get(i)[1]) + 12);
                keys.add(new Key(all.get(i)[0], new Rect(x, bottom - KEY_H, bw, KEY_H), all.get(i)[1], all.get(i)[2], false));
                x += bw + KEY_GAP;
            }
            var back = all.getLast();
            int bw = Math.max(48, m.width(back[1]) + 12);
            keys.add(new Key(back[0], new Rect(x0 + w - bw, bottom - KEY_H, bw, KEY_H), back[1], back[2], false));
            top = bottom - KEY_H;
        } else {
            top = row(tail, x0, w, bottom, m, keys);
            if (!media.isEmpty()) top = row(media, x0, w, top - KEY_GAP, m, keys);
        }
        // Picture first: the films' glass's shape across the glass, at most half the room over the keys; the lines under it.
        int room = top - 4 - view.y(), pw = view.w() - 8, ph = (int) Math.round(pw / PICTURE_ASPECT);
        if (ph > PICTURE_SHARE * room) {
            ph = (int) Math.floor(PICTURE_SHARE * room);
            pw = (int) Math.round(ph * PICTURE_ASPECT);
        }
        var picture = new Rect(view.x() + (view.w() - pw) / 2, view.y() + 4, pw, ph);
        var text = new Rect(view.x(), picture.bottom() + 3, view.w(), Math.max(10, top - 4 - picture.bottom() - 3));
        var place = texts(page, text, view.w() - 8, m, tr);
        if (textHeight(place, text) > text.h()) place = texts(page, text, view.w() - 10 - bar, m, tr);
        return new EquipmentPlace(page, picture, place, text, keys);
    }

    /**
     * One row of keys, each as wide as its word, with its bottom at {@code bottom}: from the left, Back (the row's last where
     * it is Back) at the right; stacked to the full width {@code w} where the words do not fit; its top.
     */
    private static int row(List<String[]> row, int x0, int w, int bottom, Measure m, List<Key> keys) {
        int total = (row.size() - 1) * KEY_GAP;
        for (var k : row) total += Math.max(48, m.width(k[1]) + 12);
        if (total <= w) {
            int x = x0;
            for (int i = 0; i < row.size(); i++) {
                int bw = Math.max(48, m.width(row.get(i)[1]) + 12);
                boolean back = row.get(i)[0].equals(PAGE_BACK);
                keys.add(new Key(row.get(i)[0], new Rect(back ? x0 + w - bw : x, bottom - KEY_H, bw, KEY_H), row.get(i)[1], row.get(i)[2], false));
                x += bw + KEY_GAP;
            }
            return bottom - KEY_H;
        }
        int y = bottom - KEY_H;
        for (int i = row.size() - 1; i >= 0; i--) {
            keys.add(new Key(row.get(i)[0], new Rect(x0, y, w, KEY_H), row.get(i)[1], row.get(i)[2], false));
            if (i > 0) y -= KEY_H + KEY_GAP;
        }
        return y;
    }

    /** The page's texts in content coordinates from {@code text}'s top: its name, then its lines {@code w} wide. */
    private static List<Text> texts(Pages.Page page, Rect text, int w, Measure m, Function<String, String> tr) {
        var out = new ArrayList<Text>();
        int x = text.x() + 4, y = text.y() + 2;
        var name = m.wrap(tr.apply(page.nameKey()), w);
        for (int i = 0; i < name.size(); i++) out.add(new Text(name.get(i), x, y + i * Measure.LINE, Palette.ACCENT));
        y += name.size() * Measure.LINE + HEADER_GAP;
        var status = page.kind() == null ? null : com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo.statusKey(page.kind());
        for (var key : page.lines()) {
            for (var line : m.wrap(tr.apply(key), w)) {
                out.add(new Text(line, x, y, key.equals(status) ? Palette.WARN : Palette.TEXT));
                y += Measure.LINE;
            }
            y += LINE_GAP;
        }
        return out;
    }

    private static int textHeight(List<Text> texts, Rect text) {
        return texts.isEmpty() ? 0 : texts.getLast().y() + Measure.LINE + 2 - text.y();
    }

    /** A step's mark on the glass: done a teal box with a tick, current an amber ring round an amber dot, open a grey ring. */
    public static void mark(Canvas c, Rect r, Mark mark) {
        c.batch(() -> {
            switch (mark) {
                case DONE -> {
                    c.fill(r.x(), r.y(), r.right(), r.bottom(), Palette.TEAL);
                    int[][] tick = {{1, 4}, {2, 5}, {3, 6}, {4, 5}, {5, 4}, {6, 3}, {6, 2}};
                    for (var p : tick) c.fill(r.x() + p[0], r.y() + p[1], r.x() + p[0] + 1, r.y() + p[1] + 1, Palette.TEXT);
                }
                case CURRENT -> {
                    c.outline(r.x(), r.y(), r.w(), r.h(), Palette.WARN);
                    c.fill(r.x() + 2, r.y() + 2, r.right() - 2, r.bottom() - 2, Palette.WARN);
                }
                case OPEN -> c.outline(r.x(), r.y(), r.w(), r.h(), Palette.LINE);
            }
        });
    }

    /** The open viewer: its option keys, the photo whole in its outline, its caption, Back. */
    private static void drawPhoto(Canvas c, Skin skin, PhotoPlace p, @Nullable String hover) {
        for (var key : p.options()) skin.button(c, key.rect(), key.text(), key.latched() ? Skin.Press.CURRENT : Skin.Press.REST, key.key().equals(hover));
        var r = p.image();
        c.sprite(p.sprite(), r.x(), r.y(), r.right(), r.bottom(), 0xFFFFFFFF);
        c.batch(() -> {
            c.outline(r.x() - 1, r.y() - 1, r.w() + 2, r.h() + 2, Palette.MUTED);
            for (var line : p.caption()) c.text(line.text(), line.x(), line.y(), line.colour());
        });
        skin.button(c, p.back().rect(), p.back().text(), Skin.Press.REST, p.back().key().equals(hover));
    }

    private static void drawCard(Canvas c, Skin skin, CardPlace p, Card.State state, @Nullable String hover, Function<String, String> tr) {
        double control = state.control();
        for (int i = 0; i < p.options().size(); i++) {
            var key = p.options().get(i);
            skin.button(c, key.rect(), key.text(), i == state.option() ? Skin.Press.CURRENT : Skin.Press.REST, key.key().equals(hover));
        }
        c.clip(p.drawing());
        p.card().draw(c, p.drawing(), state, skin, tr);
        c.unclip();
        for (int i = 0; i < p.caption().size(); i++) c.text(p.caption().get(i), p.captionX(), p.captionY() + i * Measure.LINE, Palette.TEXT);
        if (p.card().control() != Card.Control.NONE) {
            c.text(p.label(), p.labelX(), p.slider().y(), Palette.MUTED);
            var s = p.slider();
            c.fill(s.x(), s.y() + 3, s.right(), s.y() + 5, Palette.LINE);
            c.fill(s.x(), s.y() + 3, p.knob(control).x() + KNOB / 2, s.y() + 5, Palette.ACCENT);
            skin.button(c, p.knob(control), "", Skin.Press.REST, "card:slider".equals(hover));
        }
        skin.button(c, p.back().rect(), p.back().text(), Skin.Press.REST, p.back().key().equals(hover));
    }
    /** The door column's width at a panel {@code width}. */
    public static int doorWidth(int width) {
        return Math.clamp(width * 26 / 100, 96, 130);
    }

    /** The page of a panel {@code width} by {@code height}, its texts from {@code tr} (language key to line). */
    public static Page place(Input in, int width, int height, Measure m, Function<String, String> tr, String themeHint) {
        String title = tr.apply(KEY + "title");
        var navigation = navigation(width, m, tr, false);
        var keys = TitleStrip.keys(width, 2);
        var current = in.progress().current(in.guide());
        // The door: the chapters under their plate, one push button each, the open one latched.
        int doorW = doorWidth(width);
        var buttons = new ArrayList<Column.Row>();
        var finished = new LinkedHashMap<String, Boolean>();
        for (var chapter : in.guide().chapters()) {
            boolean open = chapter.id().equals(in.open()), done = in.progress().finished(chapter);
            finished.put("chapter:" + chapter.id(), done);
            buttons.add(new Column.Buttons(List.of(new Column.Button("chapter:" + chapter.id(), tr.apply(chapter.titleKey()), !open,
                    done ? tr.apply(KEY + "chapter_done") : null, open))));
        }
        var door = Column.place(List.of(new Column.Group(tr.apply(KEY + "chapters"), null, buttons)), 10, TOP, doorW, m, Column.Metrics.COMPACT);
        // What does not fit scrolls in its door: as many keys as fit the panel, with a narrow bar in the gap between the door and
        // the glass (the glass keeps its width: its cards and photos are laid out to it).
        DoorScroll doorScroll = null;
        if (door.bounds().bottom() > height - 8 && buttons.size() > 1) {
            int keyW = doorW, shown = buttons.size() - 1;
            while (shown > 1 && Column.place(List.of(new Column.Group(tr.apply(KEY + "chapters"), null, buttons.subList(0, shown))), 10, TOP, keyW, m,
                    Column.Metrics.COMPACT).bounds().bottom() > height - 8) shown--;
            int openAt = 0;
            for (int i = 0; i < in.guide().chapters().size(); i++) if (in.guide().chapters().get(i).id().equals(in.open())) openAt = i;
            int max = buttons.size() - shown;
            int first = in.doorFirst() >= 0 ? Math.clamp(in.doorFirst(), 0, max) : Math.clamp(openAt - shown + 1, 0, max);
            door = Column.place(List.of(new Column.Group(tr.apply(KEY + "chapters"), null, buttons.subList(first, first + shown))), 10, TOP, keyW, m, Column.Metrics.COMPACT);
            Rect top = null, bottom = null;
            for (var p : door.rows()) if (p.row() instanceof Column.Buttons) {
                if (top == null) top = p.rect();
                bottom = p.rect();
            }
            doorScroll = new DoorScroll(first, shown, buttons.size(), new Rect(10 + doorW + 2, top.y(), DOOR_BAR, bottom.bottom() - top.y()));
        }
        var chapters = new LinkedHashMap<String, Key>();
        for (var p : door.rows())
            if (p.row() instanceof Column.Buttons b)
                for (var button : b.buttons()) chapters.put(button.key(), new Key(button.key(), p.slots().get(button.key()), button.text(), button.hint(), button.latched()));
        // The glass right of the door, down to the foot.
        int glassX = 10 + doorW + 8;
        var well = new Rect(glassX, TOP, width - 10 - glassX, height - 8 - TOP);
        var view = FilmLayout.glass(PanelSkin.LIGHT, well);
        var chapter = in.guide().chapter(in.open());
        if (chapter == null) chapter = in.guide().chapters().getFirst();
        if (in.card() != null) {
            var step = in.guide().step(in.card());
            var card = step != null && step.media() instanceof Guide.Card named ? Cards.build(named.name()) : null;
            if (card != null) {
                // A wide card (brief 19) takes the glass's whole width, the door beside it hidden.
                var cardWell = card.wide() ? wideWell(width, height) : well;
                var cardView = card.wide() ? FilmLayout.glass(PanelSkin.LIGHT, cardWell) : view;
                return new Page(width, height, title, navigation, keys.get(1), keys.get(0), themeHint, door, doorScroll, chapters, finished, cardWell, cardView, 0, false, List.of(),
                        card(in.card(), card, cardView, m, tr), null, null, null, tr);
            }
        }
        // P5: an open equipment page in place of the steps, its texts scrolling over its keys.
        var page = in.pages() == null || in.page() == null ? null : in.pages().page(in.page());
        if (page != null) {
            var e = equipment(in.pages(), page, view, m, tr, ScrollView.BAR);
            int content = textHeight(e.texts(), e.text());
            return new Page(width, height, title, navigation, keys.get(1), keys.get(0), themeHint, door, doorScroll, chapters, finished, well, e.text(), content, content > e.text().h(),
                    List.of(), null, e, null, null, tr);
        }
        // Batch 2026-11-18-tutorial-photos: the chapter's photos, as the manifest knows them.
        var photos = new ArrayList<Photos.Photo>();
        if (in.photos() != null)
            for (var id : chapter.photos()) {
                var p = in.photos().photo(id);
                if (p != null) photos.add(p);
            }
        Photos.Photo shown = null;
        for (var p : photos) if (p.id().equals(in.photo())) shown = p;
        if (shown != null)
            return new Page(width, height, title, navigation, keys.get(1), keys.get(0), themeHint, door, doorScroll, chapters, finished, well, view, 0, false, List.of(), null, null, null,
                    viewer(shown, photos, view, m, tr), tr);
        var first = photos.isEmpty() ? null : photos.getFirst();
        var photoRow = first == null ? null : photoRow(first, view.x() + 2, view.w() - 4, view.y(), m, tr);
        int y0 = photoRow == null ? view.y() + 2 : photoRow.rect().bottom() + PHOTO_GAP;
        var rows = rows(in, chapter, current, view.x() + 2, view.w() - 4, y0, m, tr);
        int content = height(rows, view);
        boolean bar = content > view.h();
        if (bar) {
            photoRow = first == null ? null : photoRow(first, view.x() + 2, view.w() - 6 - ScrollView.BAR, view.y(), m, tr);
            y0 = photoRow == null ? view.y() + 2 : photoRow.rect().bottom() + PHOTO_GAP;
            rows = rows(in, chapter, current, view.x() + 2, view.w() - 6 - ScrollView.BAR, y0, m, tr);
            content = height(rows, view);
        }
        return new Page(width, height, title, navigation, keys.get(1), keys.get(0), themeHint, door, doorScroll, chapters, finished, well, view, content, bar, rows, null, null, photoRow,
                null, tr);
    }

    /**
     * The photo row over the steps, {@code w} wide from {@code x0}, its top at the glass's {@code top}: the thumbnail at
     * (x0 + 1, top + 3), cut round the photo's focus; View at the right, centred on the row; the caption wrapped between
     * them where that room is at least {@link #BESIDE_MIN}, centred on the row's height.
     */
    private static PhotoRow photoRow(Photos.Photo p, int x0, int w, int top, Measure m, Function<String, String> tr) {
        String word = tr.apply(KEY + "view");
        int bw = Math.max(48, m.width(word) + 12);
        var thumb = new Rect(x0 + 1, top + 3, THUMB_W, THUMB_H);
        int captionX = thumb.right() + 6, room = x0 + w - bw - 6 - captionX;
        var lines = room >= BESIDE_MIN ? m.wrap(tr.apply(p.captionKey()), room) : List.<String>of();
        int rowH = Math.max(THUMB_H, lines.size() * Measure.LINE);
        int ty = thumb.y() + (rowH - lines.size() * Measure.LINE) / 2;
        var caption = new ArrayList<Text>();
        for (int i = 0; i < lines.size(); i++) caption.add(new Text(lines.get(i), captionX, ty + i * Measure.LINE, Palette.MUTED));
        var view = new Key(PHOTO_VIEW, new Rect(x0 + w - bw, thumb.y() + (rowH - KEY_H) / 2, bw, KEY_H), word, null, false);
        // Cover: the largest rectangle of the thumbnail's shape inside the photo, centred on the focus where the edges allow.
        double scale = Math.max(THUMB_W / (double) p.w(), THUMB_H / (double) p.h());
        int sw = Math.min(p.w(), (int) Math.round(THUMB_W / scale)), sh = Math.min(p.h(), (int) Math.round(THUMB_H / scale));
        int sx = (int) Math.round(Math.clamp(p.fx() * p.w() - sw / 2.0, 0, p.w() - sw)), sy = (int) Math.round(Math.clamp(p.fy() * p.h() - sh / 2.0, 0, p.h() - sh));
        var sprite = new Sprite(p.texture(), sx, sy, sw, sh, p.w(), p.h());
        return new PhotoRow(p, thumb, sprite, caption, view, new Rect(x0, thumb.y(), w, rowH));
    }

    /**
     * The viewer in {@code view}: where the chapter has several photos, their names as option keys across the top (flowing
     * into a second row where the glass is narrow); Back at the foot right; the caption wrapped at the foot left, beside
     * Back; the photo whole and centred in the room between, with a pixel round it for its outline.
     */
    private static PhotoPlace viewer(Photos.Photo shown, List<Photos.Photo> photos, Rect view, Measure m, Function<String, String> tr) {
        var options = new ArrayList<Key>();
        int top = view.y() + 2;
        if (photos.size() > 1) {
            int x = view.x() + 2, y = view.y() + 2;
            for (var p : photos) {
                String word = tr.apply(p.nameKey());
                int ow = Math.min(view.w() - 4, Math.max(24, m.width(word) + OPTION_PAD));
                if (x > view.x() + 2 && x + ow > view.right() - 2) {
                    x = view.x() + 2;
                    y += KEY_H + KEY_GAP;
                }
                options.add(new Key(PHOTO_SHOW + p.id(), new Rect(x, y, ow, KEY_H), word, null, p == shown));
                x += ow + KEY_GAP;
            }
            top = options.getLast().rect().bottom() + 3;
        }
        String backText = tr.apply(KEY + "back");
        int bw = Math.max(48, m.width(backText) + 12);
        var back = new Key(PHOTO_BACK, new Rect(view.right() - bw - 2, view.bottom() - KEY_H - 2, bw, KEY_H), backText, null, false);
        var lines = m.wrap(tr.apply(shown.captionKey()), view.w() - 8 - bw - 6);
        int captionY = view.bottom() - 3 - lines.size() * Measure.LINE;
        var caption = new ArrayList<Text>();
        for (int i = 0; i < lines.size(); i++) caption.add(new Text(lines.get(i), view.x() + 4, captionY + i * Measure.LINE, Palette.TEXT));
        int bottom = Math.min(captionY, back.rect().y()) - 4;
        var room = new Rect(view.x() + 2, top + 1, view.w() - 4, Math.max(2, bottom - top - 2));
        double scale = Math.min(room.w() / (double) shown.w(), room.h() / (double) shown.h());
        int w = Math.max(1, (int) Math.round(shown.w() * scale)), h = Math.max(1, (int) Math.round(shown.h() * scale));
        var image = new Rect(room.x() + (room.w() - w) / 2, room.y() + (room.h() - h) / 2, w, h);
        return new PhotoPlace(shown, options, image, new Sprite(shown.texture(), 0, 0, shown.w(), shown.h(), shown.w(), shown.h()), caption, back);
    }

    private static int height(List<Row> rows, Rect view) {
        return rows.isEmpty() ? 0 : rows.getLast().rect().bottom() + 2 - view.y();
    }

    private static List<Row> rows(Input in, Guide.Chapter chapter, @Nullable String current, int x0, int w, int y0, Measure m, Function<String, String> tr) {
        var rows = new ArrayList<Row>();
        int y = y0;
        for (var step : chapter.steps()) {
            String id = chapter.id(step);
            var mark = in.progress().done(id) ? Mark.DONE : id.equals(current) ? Mark.CURRENT : Mark.OPEN;
            var words = keyWords(step, id, tr);
            int bw = 0;
            for (var word : words) bw = Math.max(bw, m.width(word[1]) + 12);
            bw = words.isEmpty() ? 0 : Math.max(48, bw);
            int textX = x0 + MARK + MARK_GAP, full = w - MARK - MARK_GAP;
            boolean beside = !words.isEmpty() && full - bw - 6 >= BESIDE_MIN;
            int tw = beside ? full - bw - 6 : full;
            var marked = Marked.parse(chapter.text(step, tr, in.temperature()));
            var wrapped = m.wrap(marked.text(), tw);
            int textY = y + (beside ? (KEY_H - 8) / 2 : 1);
            var lines = new ArrayList<Line>();
            int from = 0;
            for (int i = 0; i < wrapped.size(); i++) {
                String text = wrapped.get(i);
                int start = Math.max(0, marked.text().indexOf(text, from));
                from = start + text.length();
                var underlines = new ArrayList<Underline>();
                for (var span : marked.spans()) {
                    int a = Math.max(span.start(), start) - start, b = Math.min(span.end(), from) - start;
                    if (a < b) underlines.add(new Underline(textX + m.width(text.substring(0, a)), textX + m.width(text.substring(0, b)), span.term()));
                }
                lines.add(new Line(text, textX, textY + i * Measure.LINE, underlines));
            }
            int textH = wrapped.size() * Measure.LINE;
            var keys = new ArrayList<Key>();
            int keysBottom = y;
            if (beside) {
                int kx = x0 + w - bw;
                for (int i = 0; i < words.size(); i++) keys.add(new Key(words.get(i)[0], new Rect(kx, y + i * (KEY_H + KEY_GAP), bw, KEY_H), words.get(i)[1], null, false));
                keysBottom = y + words.size() * (KEY_H + KEY_GAP) - KEY_GAP;
            } else if (!words.isEmpty()) {
                int ky = textY + textH + 3;
                boolean row = words.size() * bw + (words.size() - 1) * KEY_GAP <= full;
                for (int i = 0; i < words.size(); i++) {
                    var r = row ? new Rect(textX + i * (bw + KEY_GAP), ky, bw, KEY_H) : new Rect(textX, ky + i * (KEY_H + KEY_GAP), bw, KEY_H);
                    keys.add(new Key(words.get(i)[0], r, words.get(i)[1], null, false));
                    keysBottom = Math.max(keysBottom, r.bottom());
                }
            }
            int bottom = Math.max(textY + textH, keysBottom);
            var rect = new Rect(x0 - 2, y - 2, w + 4, bottom - y + 4);
            rows.add(new Row(id, mark, rect, new Rect(x0, textY, MARK, MARK), lines, keys, tw));
            y = bottom + 2 + STEP_GAP;
        }
        return rows;
    }

    /** A step's keys: action key and word. */
    private static List<String[]> keyWords(Guide.Step step, String id, Function<String, String> tr) {
        return switch (step.media()) {
            case Guide.Film ignored -> List.<String[]>of(new String[]{"media:" + id, tr.apply(KEY + "watch")});
            case Guide.Card ignored -> List.<String[]>of(new String[]{"media:" + id, tr.apply(KEY + "open")});
            case Guide.Units ignored -> List.of(new String[]{"units:use", tr.apply(KEY + "units.use")}, new String[]{"units:keep", tr.apply(KEY + "units.keep")});
            case Guide.Read ignored -> List.<String[]>of(new String[]{"read:" + id, tr.apply(KEY + "read")});
            case Guide.Page ignored -> List.<String[]>of(new String[]{"media:" + id, tr.apply(KEY + "open")});
            case Guide.None ignored -> List.of();
        };
    }

    /** The glass a wide card takes at {@code width} by {@code height}: the page's whole width under the title strip (brief 19). */
    public static Rect wideWell(int width, int height) {
        return new Rect(10, TOP, width - 20, height - 8 - TOP);
    }

    /** An open card in the glass: the drawing above, its caption under it, the slider and Back at the foot (public for the card tests). */
    public static CardPlace card(String step, Card card, Rect view, Measure m, Function<String, String> tr) {
        String backText = tr.apply(KEY + "back");
        int bw = Math.max(48, m.width(backText) + 12);
        var back = new Key("card:back", new Rect(view.right() - bw - 2, view.bottom() - KEY_H - 2, bw, KEY_H), backText, null, false);
        String label = card.controlKey() == null ? "" : tr.apply(card.controlKey());
        int labelX = view.x() + 4, sliderX = labelX + m.width(label) + 8;
        var slider = new Rect(sliderX, back.rect().y() + (KEY_H - 8) / 2, Math.max(20, back.rect().x() - 10 - sliderX), 8);
        var caption = m.wrap(tr.apply(card.captionKey()), view.w() - 8);
        int captionY = back.rect().y() - 4 - caption.size() * Measure.LINE;
        // The options: soft keys across the top, each as wide as its word, flowing into a second row only where the glass is too narrow.
        var options = new ArrayList<Key>();
        var words = card.options();
        int top = view.y();
        if (!words.isEmpty()) {
            int x = view.x() + 2, y = view.y() + 2;
            for (int i = 0; i < words.size(); i++) {
                String word = tr.apply(words.get(i));
                int ow = Math.min(view.w() - 4, Math.max(24, m.width(word) + OPTION_PAD));
                if (x > view.x() + 2 && x + ow > view.right() - 2) {
                    x = view.x() + 2;
                    y += KEY_H + KEY_GAP;
                }
                options.add(new Key(CardPlace.OPTION + i, new Rect(x, y, ow, KEY_H), word, null, false));
                x += ow + KEY_GAP;
            }
            top = options.getLast().rect().bottom() + 2;
        }
        var drawing = new Rect(view.x(), top, view.w(), Math.max(10, captionY - 4 - top));
        return new CardPlace(step, card, options, drawing, caption, view.x() + 4, captionY, label, labelX, slider, back);
    }
}
