package com.wormzjl.icheme.client.gui.tutorial;

import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** The Field Guide's item browser. Placement and hit testing use the same panel coordinates as drawing. */
public final class GuideItemsPage {
    public static final String KEY = GuidePage.KEY + "items.";
    private static final int SPLIT_WIDTH = 400;
    private static final int EDGE = 10, TOP = 28, GAP = 6, PAD = 4, ICON = 16;

    private GuideItemsPage() {}

    public record Category(String id, String label) {}

    public record Line(@Nullable String label, String text) {}

    public record Item(String id, String name, boolean reference, List<Line> description, @Nullable String relatedActionLabel) {
        public Item {
            description = List.copyOf(description);
        }
    }

    public record Input(List<Category> categories, String category, boolean categoryOpen, List<Item> results, @Nullable Item selected) {
        public Input {
            categories = List.copyOf(categories);
            results = List.copyOf(results);
        }
    }

    /** Icon positions include scrolling and the caller's canvas clip. */
    @FunctionalInterface
    public interface ItemIcons {
        void draw(String itemId, Rect rect);
    }

    public record Viewport(Rect rect, @Nullable Rect track, int contentHeight) {
        public int maxOffset() {
            return Math.max(0, contentHeight - rect.h());
        }

        public @Nullable Rect thumb(int offset) {
            if (track == null) return null;
            int size = Math.min(track.h(), Math.max(18, track.h() * track.h() / contentHeight));
            int y = track.y() + (track.h() - size) * Math.clamp(offset, 0, maxOffset()) / maxOffset();
            return new Rect(track.x(), y, track.w(), size);
        }

        private int bounded(int offset) {
            return Math.clamp(offset, 0, maxOffset());
        }

        private void drawBar(Canvas c, Skin skin, int offset) {
            if (track != null) skin.scrollbar(c, track, thumb(offset), false);
        }
    }

    private record Button(String action, String label, Rect rect, boolean current) {
        void draw(Canvas c, Skin skin, @Nullable String hover) {
            skin.button(c, rect, label, current ? Skin.Press.CURRENT : Skin.Press.REST, action.equals(hover));
        }
    }

    private record Popup(Rect well, List<Button> options) {}

    private record TextAt(String text, int x, int y, int colour) {
        void draw(Canvas c, int offset) {
            c.text(text, x, y - offset, colour);
        }
    }

    private record Result(String id, Rect row, Rect icon, List<TextAt> text, boolean selected) {
        String action() {
            return "item:" + id;
        }

        void draw(Canvas c, ItemIcons icons, Rect view, int offset, @Nullable String hover) {
            var shown = row.moved(0, -offset);
            if (!shown.overlaps(view)) return;
            if (selected || action().equals(hover)) {
                c.fill(shown.x(), shown.y(), shown.right(), shown.bottom(), selected ? Palette.TEAL_FILL : Palette.PANEL);
                if (selected) c.fill(shown.x(), shown.y(), shown.x() + 2, shown.bottom(), Palette.ACCENT);
            }
            c.hLine(shown.x(), shown.right() - 1, shown.bottom() - 1, Palette.LINE);
            icons.draw(id, icon.moved(0, -offset));
            for (var line : text) line.draw(c, offset);
        }
    }

    private record Results(Rect well, Viewport view, List<Result> rows, List<TextAt> empty) {
        void draw(Canvas c, Skin skin, ItemIcons icons, int offset, @Nullable String hover) {
            skin.well(c, well);
            c.clip(view.rect());
            for (var row : rows) row.draw(c, icons, view.rect(), offset, hover);
            for (var line : empty) line.draw(c, offset);
            c.unclip();
            view.drawBar(c, skin, offset);
        }
    }

    private record Detail(Rect well, Viewport view, @Nullable String id, Rect icon, List<TextAt> text, List<Button> footer) {
        void draw(Canvas c, Skin skin, ItemIcons icons, int offset, @Nullable String hover) {
            skin.well(c, well);
            c.clip(view.rect());
            var shown = icon.moved(0, -offset);
            if (id != null && shown.overlaps(view.rect())) icons.draw(id, shown);
            for (var line : text) line.draw(c, offset);
            c.unclip();
            view.drawBar(c, skin, offset);
            for (var button : footer) button.draw(c, skin, hover);
        }
    }

    public static final class Page {
        private final int width, height;
        private final boolean split;
        private final GuidePage.Navigation navigation;
        private final Rect help, theme;
        private final @Nullable Rect search;
        private final @Nullable Button category;
        private final @Nullable Popup popup;
        private final @Nullable Results results;
        private final @Nullable Detail details;

        private Page(int width, int height, boolean split, GuidePage.Navigation navigation, Rect help, Rect theme,
                     @Nullable Rect search, @Nullable Button category, @Nullable Popup popup, @Nullable Results results, @Nullable Detail details) {
            this.width = width;
            this.height = height;
            this.split = split;
            this.navigation = navigation;
            this.help = help;
            this.theme = theme;
            this.search = search;
            this.category = category;
            this.popup = popup;
            this.results = results;
            this.details = details;
        }

        public int width() { return width; }
        public int height() { return height; }
        public boolean split() { return split; }
        public @Nullable Rect search() { return search; }
        public @Nullable Viewport list() { return results == null ? null : results.view(); }
        public @Nullable Viewport detail() { return details == null ? null : details.view(); }

        /** A list row in unscrolled panel coordinates. */
        public @Nullable Rect itemRow(String id) {
            if (results != null)
                for (var row : results.rows()) if (row.id().equals(id)) return row.row();
            return null;
        }

        public Map<String, Rect> anchors() {
            var anchors = new LinkedHashMap<String, Rect>();
            anchors.put("chapters", navigation.chapters().rect());
            anchors.put("items", navigation.items().rect());
            anchors.put("help", help);
            anchors.put("theme", theme);
            if (search != null) anchors.put("search", search);
            if (category != null) anchors.put("category", category.rect());
            if (popup != null) for (var option : popup.options()) anchors.put(option.action(), option.rect());
            if (results != null) anchors.put("results", results.view().rect());
            if (details != null) {
                anchors.put("detail", details.view().rect());
                for (var button : details.footer()) anchors.put(button.action(), button.rect());
            }
            return Map.copyOf(anchors);
        }

        public @Nullable String action(double x, double y, int listOffset, int detailOffset) {
            if (category != null && category.rect().contains(x, y)) return category.action();
            if (popup != null) {
                for (var option : popup.options()) if (option.rect().contains(x, y)) return option.action();
                return null;
            }
            if (help.contains(x, y)) return "help";
            if (theme.contains(x, y)) return "theme";
            if (GuidePage.CHAPTERS_TAB.equals(navigation.action(x, y))) return "chapters";
            if (details != null)
                for (var button : details.footer()) if (button.rect().contains(x, y)) return button.action();
            if (results != null && results.view().rect().contains(x, y)) {
                double contentY = y + results.view().bounded(listOffset);
                for (var row : results.rows()) if (row.row().contains(x, contentY)) return row.action();
            }
            return null;
        }

        public void draw(Canvas c, Skin skin, int listOffset, int detailOffset, @Nullable String hover, ItemIcons icons) {
            skin.page(c, new Rect(0, 0, width, height));
            navigation.draw(c, skin, "chapters".equals(hover) ? GuidePage.CHAPTERS_TAB : hover);
            skin.iconKey(c, help, Skin.Icon.HELP, "help".equals(hover));
            skin.iconKey(c, theme, Skin.Icon.THEME, "theme".equals(hover));
            if (category != null) category.draw(c, skin, hover);
            if (results != null) results.draw(c, skin, icons, results.view().bounded(listOffset), hover);
            if (details != null) details.draw(c, skin, icons, details.view().bounded(detailOffset), hover);
            if (popup != null) {
                skin.well(c, popup.well());
                for (var option : popup.options()) option.draw(c, skin, hover);
            }
        }
    }

    public static Page place(Input in, int width, int height, Measure m, Function<String, String> tr) {
        var navigation = GuidePage.navigation(width, m, tr, true);
        var icons = TitleStrip.keys(width, 2);
        boolean split = width >= SPLIT_WIDTH;
        boolean browse = split || in.selected() == null;
        int top = TOP;
        Rect search = null;
        Button category = null;
        Popup popup = null;
        int available = width - 2 * EDGE;
        if (browse) {
            String name = in.categories().stream().filter(entry -> entry.id().equals(in.category())).map(Category::label)
                    .findFirst().orElseGet(() -> tr.apply(KEY + "category"));
            int categoryWidth = Math.min(available / 2, Math.max(84, m.width(name) + 16));
            search = new Rect(EDGE, top, available - GAP - categoryWidth, Column.WIDGET);
            category = new Button("category", name, new Rect(search.right() + GAP, top, categoryWidth, Column.WIDGET), false);
            if (in.categoryOpen()) popup = popup(in.categories(), in.category(), category.rect(), width, height, m);
            top += Column.WIDGET + GAP;
        }
        int bodyHeight = height - EDGE - top;
        int listWidth = split ? available * 2 / 5 : available;
        Results results = browse ? results(in, new Rect(EDGE, top, listWidth, bodyHeight), m, tr) : null;
        int detailX = split ? EDGE + listWidth + GAP : EDGE;
        Detail details = split || !browse ? detail(in.selected(), new Rect(detailX, top, width - detailX - EDGE, bodyHeight), !split, m, tr) : null;
        return new Page(width, height, split, navigation, icons.get(1), icons.getFirst(), search, category, popup, results, details);
    }

    private static Popup popup(List<Category> categories, String current, Rect at, int width, int height, Measure m) {
        if (categories.isEmpty()) return null;
        int pitch = Column.WIDGET + 2;
        int perColumn = Math.max(1, (height - EDGE - at.bottom() - 2 * PAD) / pitch);
        int columns = (categories.size() + perColumn - 1) / perColumn;
        perColumn = (categories.size() + columns - 1) / columns;
        int idealButton = categories.stream().mapToInt(category -> m.width(category.label()) + 12).max().orElseThrow();
        int buttonWidth = Math.min((width - 2 * EDGE - 2 * PAD - (columns - 1) * GAP) / columns, Math.max(at.w() - 2 * PAD, idealButton));
        int popupWidth = 2 * PAD + columns * buttonWidth + (columns - 1) * GAP;
        int x = at.right() - popupWidth, y = at.bottom();
        var well = new Rect(x, y, popupWidth, 2 * PAD + Math.min(perColumn, categories.size()) * pitch - 2);
        var options = new ArrayList<Button>();
        for (int i = 0; i < categories.size(); i++) {
            var option = categories.get(i);
            var rect = new Rect(x + PAD + i / perColumn * (buttonWidth + GAP), y + PAD + i % perColumn * pitch, buttonWidth, Column.WIDGET);
            options.add(new Button("category:" + option.id(), option.label(), rect, option.id().equals(current)));
        }
        return new Popup(well, List.copyOf(options));
    }

    private static Results results(Input in, Rect well, Measure m, Function<String, String> tr) {
        var glass = FilmLayout.glass(PanelSkin.LIGHT, well);
        var rows = resultRows(in, glass, m, tr);
        var empty = new ArrayList<TextAt>();
        int height = rows.isEmpty() ? paragraph(empty, tr.apply(KEY + "empty"), glass.x(), glass.y() + PAD, glass.w(), Palette.MUTED, m) - glass.y()
                : rows.getLast().row().bottom() - glass.y();
        if (height > glass.h()) {
            glass = narrow(glass);
            rows = resultRows(in, glass, m, tr);
            if (rows.isEmpty()) {
                empty.clear();
                height = paragraph(empty, tr.apply(KEY + "empty"), glass.x(), glass.y() + PAD, glass.w(), Palette.MUTED, m) - glass.y();
            } else height = rows.getLast().row().bottom() - glass.y();
        }
        return new Results(well, viewport(glass, height), rows, List.copyOf(empty));
    }

    private static List<Result> resultRows(Input in, Rect view, Measure m, Function<String, String> tr) {
        var out = new ArrayList<Result>();
        int y = view.y();
        for (var item : in.results()) {
            boolean selected = in.selected() != null && item.id().equals(in.selected().id());
            int textX = view.x() + ICON + 3 * PAD;
            var lines = new ArrayList<TextAt>();
            int width = view.right() - textX - PAD;
            int span = paragraph(lines, item.name(), textX, 0, width, Palette.TEXT, m);
            if (item.reference()) span = paragraph(lines, tr.apply(KEY + "reference"), textX, span, width, Palette.MUTED, m);
            int height = Math.max(ICON, span) + 2 * PAD;
            int textY = y + (height - span) / 2;
            var text = lines.stream().map(line -> new TextAt(line.text(), line.x(), line.y() + textY, line.colour())).toList();
            out.add(new Result(item.id(), new Rect(view.x(), y, view.w(), height),
                    new Rect(view.x() + PAD, y + (height - ICON) / 2, ICON, ICON), text, selected));
            y += height;
        }
        return List.copyOf(out);
    }

    private static Detail detail(@Nullable Item item, Rect well, boolean compact, Measure m, Function<String, String> tr) {
        var glass = FilmLayout.glass(PanelSkin.LIGHT, well);
        boolean related = item != null && item.relatedActionLabel() != null;
        var footer = new ArrayList<Button>(2);
        int y = glass.bottom() - Column.WIDGET;
        if (compact) {
            int width = related ? Math.min(glass.w() / 2, Math.max(68, m.width(tr.apply(KEY + "back")) + 12)) : glass.w();
            footer.add(new Button("back", tr.apply(KEY + "back"), new Rect(glass.x(), y, width, Column.WIDGET), false));
        }
        if (related) {
            int buttonWidth = Math.min(glass.w(), Math.max(112, m.width(item.relatedActionLabel()) + 12));
            int x = compact ? footer.getFirst().rect().right() + GAP : glass.right() - buttonWidth;
            footer.add(new Button("related", item.relatedActionLabel(), new Rect(x, y, glass.right() - x, Column.WIDGET), false));
        }
        var body = footer.isEmpty() ? glass : new Rect(glass.x(), glass.y(), glass.w(), y - GAP - glass.y());
        var text = new ArrayList<TextAt>();
        int height = detailText(item, body, text, m, tr);
        if (height > body.h()) {
            body = narrow(body);
            text.clear();
            height = detailText(item, body, text, m, tr);
        }
        return new Detail(well, viewport(body, height), item == null ? null : item.id(), new Rect(body.x() + PAD, body.y() + PAD, ICON, ICON),
                List.copyOf(text), List.copyOf(footer));
    }

    private static int detailText(@Nullable Item item, Rect view, List<TextAt> out, Measure m, Function<String, String> tr) {
        int x = view.x() + PAD, y = view.y() + PAD, width = view.w() - 2 * PAD;
        if (item == null) return paragraph(out, tr.apply(KEY + "select"), x, y, width, Palette.MUTED, m) - view.y() + PAD;
        int titleEnd = paragraph(out, item.name(), x + ICON + 2 * PAD, y, width - ICON - 2 * PAD, Palette.TEXT, m);
        if (item.reference())
            titleEnd = paragraph(out, tr.apply(KEY + "reference"), x + ICON + 2 * PAD, titleEnd, width - ICON - 2 * PAD, Palette.MUTED, m);
        y = Math.max(y + ICON, titleEnd) + 2 * PAD;
        for (var section : item.description()) {
            if (section.label() != null && !section.label().isBlank())
                y = paragraph(out, section.label(), x, y, width, Palette.ACCENT, m);
            y = paragraph(out, section.text(), x, y, width, Palette.TEXT, m) + GAP;
        }
        return y - view.y();
    }

    private static int paragraph(List<TextAt> out, String text, int x, int y, int width, int colour, Measure m) {
        for (var paragraph : text.split("\\R", -1)) {
            for (var line : m.wrap(paragraph, width)) {
                out.add(new TextAt(line, x, y, colour));
                y += Math.max(Measure.LINE, m.height() + 1);
            }
        }
        return y;
    }

    private static Rect narrow(Rect rect) {
        return new Rect(rect.x(), rect.y(), rect.w() - ScrollView.BAR - PAD, rect.h());
    }

    private static Viewport viewport(Rect rect, int height) {
        Rect track = height > rect.h() ? new Rect(rect.right() + PAD, rect.y(), ScrollView.BAR, rect.h()) : null;
        return new Viewport(rect, track, height);
    }
}
