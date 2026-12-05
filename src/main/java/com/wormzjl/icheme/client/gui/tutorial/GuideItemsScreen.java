package com.wormzjl.icheme.client.gui.tutorial;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only item lookup with the same names, descriptions and page links as JEI. */
public final class GuideItemsScreen extends Screen {
    private static final String KEY = "tutorial.icheme.guide.items.";
    private final @Nullable Screen parent;
    private final GuideScreen chapters;
    private final ScrollView listScroll = new ScrollView();
    private final ScrollView detailScroll = new ScrollView();
    private final TourHost tour = new TourHost(() -> "guide.items", this::anchor);
    private List<GuideItemCatalog.Entry> entries = List.of();
    private Map<String, GuideItemCatalog.Entry> byId = Map.of();
    private GuideItemCatalog.Category category = GuideItemCatalog.Category.ALL;
    private String query = "";
    private @Nullable String selectedId;
    private boolean revealSelection;
    private boolean categoryOpen;
    private int generation = -1;
    private String language = "";
    private int left, top;
    private GuideItemsPage.Page page;
    private SkinField search;

    GuideItemsScreen(@Nullable Screen parent, GuideScreen chapters, @Nullable String selectedId) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.chapters = chapters;
        chapters.cacheItems(this);
        this.selectedId = selectedId;
        revealSelection = selectedId != null;
    }

    @Override
    protected void init() {
        refreshCatalog();
        search = new SkinField(font, 0, 0, 1, 18, Component.translatable(KEY + "search"), ClientConfig::skin);
        search.setHint(Component.translatable(KEY + "search"));
        search.setMaxLength(128);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            filter();
        });
        addWidget(search);
        place();
    }

    private void refreshCatalog() {
        if (generation == GuideClient.generation() && language.equals(GuideClient.language())) return;
        generation = GuideClient.generation();
        language = GuideClient.language();
        entries = GuideItemCatalog.build();
        byId = entries.stream().collect(Collectors.toUnmodifiableMap(GuideItemCatalog.Entry::id, Function.identity()));
        if (selectedId != null && !byId.containsKey(selectedId)) selectedId = null;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private void place() {
        int panelWidth = Math.min(GuidePage.DESIGN_WIDTH, width - 8);
        int panelHeight = Math.min(GuidePage.DESIGN_HEIGHT, height - 8);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        var selected = selected();
        var categories = java.util.Arrays.stream(GuideItemCatalog.Category.values())
                .filter(k -> k == GuideItemCatalog.Category.ALL || entries.stream().anyMatch(e -> e.category() == k))
                .map(k -> new GuideItemsPage.Category(k.name(), tr(k.key()))).toList();
        var results = entries.stream().filter(e -> GuideItemCatalog.matches(e, category, query)).toList();
        var input = new GuideItemsPage.Input(categories, category.name(), categoryOpen,
                results.stream().map(this::tile).toList(), selected == null ? null : tile(selected));
        page = GuideItemsPage.place(input, panelWidth, panelHeight, GuiCanvas.measure(font), GuideItemsScreen::tr);
        var field = page.search();
        search.visible = field != null;
        search.active = field != null;
        if (field != null) {
            search.setX(left + field.x());
            search.setY(top + field.y());
            search.setWidth(field.w());
        } else if (getFocused() == search) {
            setFocused(null);
        }
        layoutScroll(listScroll, page.list());
        layoutScroll(detailScroll, page.detail());
        if (revealSelection && page.list() != null && selectedId != null) {
            var row = page.itemRow(selectedId);
            if (row != null) {
                var view = listScroll.viewport();
                if (row.y() < view.y() + listScroll.offset()) {
                    listScroll.scrollTo(row.y() - view.y());
                } else if (row.bottom() > view.bottom() + listScroll.offset()) {
                    listScroll.scrollTo(row.bottom() - view.bottom());
                }
            }
            revealSelection = false;
        }
    }

    private GuideItemsPage.Item tile(GuideItemCatalog.Entry e) {
        String link = e.page() != null ? tr(KEY + "equipment_page") : e.step() != null ? tr(KEY + "lesson") : null;
        var lines = e.lines().stream().map(line -> new GuideItemsPage.Line(
                line.labelKey().isEmpty() ? null : tr(line.labelKey()), line.text())).toList();
        return new GuideItemsPage.Item(e.id(), e.name(), e.reference(), lines, link);
    }

    private @Nullable GuideItemCatalog.Entry selected() {
        return selectedId == null ? null : byId.get(selectedId);
    }

    private static void layoutScroll(ScrollView scroll, @Nullable GuideItemsPage.Viewport view) {
        scroll.shown(view != null);
        if (view != null) {
            int barX = view.track() == null ? view.rect().right() : view.track().x();
            scroll.layout(view.rect(), barX, view.contentHeight());
        }
    }

    private void filter() {
        listScroll.reset();
        detailScroll.reset();
        var selected = selected();
        if (selected != null && !GuideItemCatalog.matches(selected, category, query)) selectedId = null;
        place();
    }

    private void choose(String id) {
        if (!byId.containsKey(id)) return;
        if (!id.equals(selectedId)) detailScroll.reset();
        selectedId = id;
        revealSelection = true;
        place();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        if (generation != GuideClient.generation() || !language.equals(GuideClient.language())) {
            refreshCatalog();
            place();
        }
        String hover = tour.isOpen() ? null : page.action(mouseX - left, mouseY - top, listScroll.offset(), detailScroll.offset());
        var canvas = new GuiCanvas(g, font, left, top);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        page.draw(canvas, ClientConfig.skin(), listScroll.offset(), detailScroll.offset(), hover,
                (id, slot) -> icon(g, id, slot));
        g.pose().popPose();
        if (search.visible) search.render(g, mouseX, mouseY, delta);
        tour.render(g, font, width, height, mouseX, mouseY);
    }

    private void icon(GuiGraphics g, String id, Rect rect) {
        var entry = byId.get(id);
        if (entry == null) return;
        GuiCanvas.release();
        g.pose().pushPose();
        g.pose().translate(rect.x(), rect.y(), 0);
        g.pose().scale(rect.w() / 16F, rect.h() / 16F, 1);
        g.renderFakeItem(entry.icon(), 0, 0);
        g.pose().popPose();
    }

    private @Nullable Rect anchor(String name, boolean reveal) {
        if (page == null) return null;
        var slot = page.anchors().get(name);
        return slot == null ? null : slot.moved(left, top);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (tour.mouseClicked(font, width, height, mouseX, mouseY)) return true;
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        SkinField.clickOutside(this, mouseX, mouseY);
        double x = mouseX - left, y = mouseY - top;
        String action = page.action(x, y, listScroll.offset(), detailScroll.offset());
        if (action != null) {
            act(action);
            return true;
        }
        if (categoryOpen) {
            categoryOpen = false;
            place();
            return true;
        }
        if (listScroll.press(x, y, button) || detailScroll.press(x, y, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void act(String action) {
        if (action.startsWith("item:")) {
            choose(action.substring(5));
        } else if (action.startsWith("category:")) {
            category = GuideItemCatalog.Category.valueOf(action.substring(9));
            categoryOpen = false;
            filter();
        } else {
            switch (action) {
                case "chapters" -> minecraft.setScreen(chapters);
                case "help" -> tour.open();
                case "theme" -> {
                    ClientConfig.toggleTheme();
                    place();
                }
                case "back" -> {
                    selectedId = null;
                    categoryOpen = false;
                    place();
                }
                case "category" -> {
                    categoryOpen = !categoryOpen;
                    place();
                }
                case "related" -> {
                    var selected = selected();
                    if (selected != null) minecraft.setScreen(GuideScreen.itemGuide(selected.id(), selected.step(), this));
                }
                default -> { }
            }
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (tour.isOpen()) return true;
        return listScroll.drag(mouseY - top) || detailScroll.drag(mouseY - top)
                || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        listScroll.release();
        detailScroll.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (tour.isOpen() || categoryOpen) return true;
        double x = mouseX - left, y = mouseY - top;
        return listScroll.wheel(x, y, vertical) || detailScroll.wheel(x, y, vertical)
                || super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tour.keyPressed(key)) return true;
        if (categoryOpen && key == GLFW.GLFW_KEY_ESCAPE) {
            categoryOpen = false;
            place();
            return true;
        }
        if (getFocused() != search && key == GLFW.GLFW_KEY_SLASH && hasShiftDown()) {
            tour.open();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean charTyped(char value, int modifiers) {
        return tour.isOpen() || super.charTyped(value, modifiers);
    }

    @Override
    public void onClose() {
        if (parent != null) minecraft.setScreen(parent);
        else super.onClose();
    }
}
