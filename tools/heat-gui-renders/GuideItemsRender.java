import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.client.gui.tutorial.GuideItemsPage;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Field Guide item browser previews using the shipped layout and Minecraft font. */
final class GuideItemsRender {
    private static final String KEY = GuideItemsPage.KEY;

    private GuideItemsRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var tool = item("pipe_laying_tool", "item.icheme.pipe_laying_tool", KEY + "lesson");
        var items = List.of(
                item("accessory_wrench", "item.icheme.accessory_wrench", null),
                item("data_cable", "block.icheme.data_cable", null),
                equipment(EquipmentShape.Kind.EXCHANGER),
                item("field_guide", "item.icheme.field_guide", null),
                tool,
                item("pressure_gauge", "item.icheme.pressure_gauge", null),
                equipment(EquipmentShape.Kind.PUMP),
                item("repair_kit", "item.icheme.repair_kit", null),
                item("respirator", "item.icheme.respirator", null),
                item("temperature_gauge", "item.icheme.temperature_gauge", null)).stream()
                .sorted(Comparator.comparing(GuideItemsPage.Item::name, String.CASE_INSENSITIVE_ORDER)).toList();
        var categories = Stream.of("all", "tools", "piping", "instruments", "control",
                        "equipment", "power", "safety", "other")
                .map(id -> new GuideItemsPage.Category(id, tr(KEY + "category." + id))).toList();
        return List.of(
                sheet("guide-items-wide", 456, 246, items, categories, tool, true, false),
                sheet("guide-items-compact-list", 312, 232, items, categories, null, true, false),
                sheet("guide-items-compact-detail", 312, 232, items, categories, tool, false, false),
                sheet("guide-items-compact-category", 312, 232, items, categories, null, false, true));
    }

    private static GuideItemsPage.Item equipment(EquipmentShape.Kind kind) {
        return item(EquipmentInfo.itemId(kind), EquipmentInfo.nameKey(kind), KEY + "equipment_page");
    }

    private static GuideItemsPage.Item item(String id, String name, String related) {
        var kind = EquipmentInfo.kindOf(id);
        var keys = kind == null ? EquipmentInfo.itemPageKeys(id) : EquipmentInfo.pageKeys(kind);
        var lines = keys.stream().map(key -> {
            var heading = switch (key.substring(key.lastIndexOf('.') + 1)) {
                case "serves" -> "function";
                case "needs" -> "needs";
                case "use" -> "use";
                case "place" -> "place";
                default -> null;
            };
            return new GuideItemsPage.Line(heading == null ? null : tr(KEY + heading), tr(key));
        }).toList();
        return new GuideItemsPage.Item(id, tr(name), kind != null, lines, related == null ? null : tr(related));
    }

    private static GuiPrototypes.Prototype sheet(String name, int width, int height, List<GuideItemsPage.Item> items,
                                                 List<GuideItemsPage.Category> categories, GuideItemsPage.Item selected,
                                                 boolean scroll, boolean popup) {
        var in = new GuideItemsPage.Input(categories, "all", popup, items, selected);
        return new GuiPrototypes.Prototype(name, width, height, (door, skin) -> {
            var page = GuideItemsPage.place(in, door.w, door.h, door.m, GuideItemsRender::tr);
            var list = page.list();
            int offset = door.end && list != null ? list.maxOffset() : 0;
            page.draw(door.c, skin, offset, 0, null, (id, rect) -> {
                var icon = icon(id);
                door.c.sprite(icon, rect.x(), rect.y(), rect.right(), rect.bottom(), 0xFFFFFFFF);
            });
            if (page.search() != null)
                skin.field(door.c, page.search(), "", tr(KEY + "search"), false);
        }, scroll);
    }

    private static Sprite icon(String id) {
        var texture = "textures/item/" + id + ".png";
        try {
            var image = ImageIO.read(Path.of("src/main/resources/assets/icheme", texture).toFile());
            return new Sprite("icheme:" + texture, 0, 0, image.getWidth(), image.getHeight(), image.getWidth(), image.getHeight());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String tr(String key) {
        return HeatDiagramRender.tr(key);
    }
}
