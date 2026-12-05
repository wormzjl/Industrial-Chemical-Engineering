package com.wormzjl.icheme.client.gui.tutorial;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class GuideItemsPageTest {
    private static final Measure FONT = text -> text.length() * 6;
    private static final List<GuideItemsPage.Category> CATEGORIES = List.of(
            new GuideItemsPage.Category("all", "All items"),
            new GuideItemsPage.Category("tools", "Tools"),
            new GuideItemsPage.Category("piping", "Piping"),
            new GuideItemsPage.Category("instruments", "Instruments"),
            new GuideItemsPage.Category("control", "Control"),
            new GuideItemsPage.Category("equipment", "Equipment"),
            new GuideItemsPage.Category("power", "Power"),
            new GuideItemsPage.Category("safety", "Safety"),
            new GuideItemsPage.Category("other", "Other"));
    private static final GuideItemsPage.Item SELECTED = new GuideItemsPage.Item("equipment_pump", "Pump", true,
            List.of(new GuideItemsPage.Line("Function", "Moves liquid through its connected pipework. ".repeat(45))),
            "Open equipment page");
    private static final List<GuideItemsPage.Item> ITEMS = IntStream.range(0, 24)
            .mapToObj(i -> i == 12 ? SELECTED
                    : new GuideItemsPage.Item("item_" + i, "An instrument with a long item name " + i, false, List.of(), null))
            .toList();

    @Test
    void wideViewScrollsEachPaneAndKeepsTheRelatedActionVisible() {
        var page = place(456, 246, SELECTED, false);
        assertTrue(page.split());
        assertFalse(page.list().rect().overlaps(page.detail().rect()));
        assertTrue(page.list().maxOffset() > 0);
        assertTrue(page.detail().maxOffset() > 0);
        var last = page.itemRow("item_23").moved(0, -page.list().maxOffset());
        assertTrue(last.inside(page.list().rect()));
        assertEquals("item:item_23", action(page, last, page.list().maxOffset(), 0));
        assertEquals("related", action(page, page.anchors().get("related"), page.list().maxOffset(), page.detail().maxOffset()));
        assertNull(page.anchors().get("back"));
    }

    @Test
    void compactViewUsesSeparateListAndDetailPages() {
        var list = place(312, 232, null, false);
        var detail = place(312, 232, SELECTED, false);
        assertFalse(list.split());
        assertNotNull(list.search());
        assertNotNull(list.list());
        assertNull(list.detail());
        assertNull(detail.search());
        assertNull(detail.list());
        assertNotNull(detail.detail());
        assertEquals("back", action(detail, detail.anchors().get("back"), 0, detail.detail().maxOffset()));
        assertEquals("chapters", action(detail, detail.anchors().get("chapters"), 0, 0));
    }

    @Test
    void compactCategoryPopupStaysInThePanelAndTakesClicksOverTheResults() {
        var page = place(312, 232, null, true);
        var bounds = new Rect(0, 0, page.width(), page.height());
        for (var category : CATEGORIES) {
            var key = "category:" + category.id();
            var button = page.anchors().get(key);
            assertTrue(button.inside(bounds));
            assertEquals(key, action(page, button, page.list().maxOffset(), 0));
        }
        var wide = place(456, 246, SELECTED, false);
        for (var stop : TourFile.load().get("guide.items").stops())
            assertNotNull(wide.anchors().get(stop.anchor()), stop.anchor());
    }

    private static GuideItemsPage.Page place(int width, int height, GuideItemsPage.Item selected, boolean popup) {
        var in = new GuideItemsPage.Input(CATEGORIES, "all", popup, ITEMS, selected);
        return GuideItemsPage.place(in, width, height, FONT, GuidePageTest.english());
    }

    private static String action(GuideItemsPage.Page page, Rect rect, int listOffset, int detailOffset) {
        return page.action(rect.x() + rect.w() / 2.0, rect.y() + rect.h() / 2.0, listOffset, detailOffset);
    }
}
