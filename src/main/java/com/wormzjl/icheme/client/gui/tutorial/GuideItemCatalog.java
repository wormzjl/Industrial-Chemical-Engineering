package com.wormzjl.icheme.client.gui.tutorial;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModFluids;
import com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo;
import com.wormzjl.icheme.science.tutorial.equipment.ItemGuideLinks;
import com.wormzjl.icheme.world.item.EquipmentInfoItem;
import com.wormzjl.icheme.world.item.GaugeItem;
import com.wormzjl.icheme.world.item.PipelineFittingItem;
import com.wormzjl.icheme.world.item.SensorItem;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The Field Guide's localized item data, independent of optional recipe viewers. */
final class GuideItemCatalog {
    private static final String KEY = "tutorial.icheme.guide.items.";

    private GuideItemCatalog() {}

    enum Category {
        ALL, TOOLS, PIPING, INSTRUMENTS, CONTROL, EQUIPMENT, POWER, SAFETY, OTHER;

        String key() {
            return KEY + "category." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** The untranslated heading key and translated text. A status line has no heading. */
    record Line(String labelKey, String text) {}

    /** A list row and its details. A dedicated page takes precedence over a lesson step. */
    record Entry(String id, String name, ItemStack icon, Category category, boolean reference, List<Line> lines,
                 @Nullable String page, @Nullable String step) {
        Entry {
            lines = List.copyOf(lines);
        }
    }

    /** Built when a guide opens or its language changes, then reused by that screen. */
    static List<Entry> build() {
        var entries = new ArrayList<Entry>();
        var pages = GuideClient.pages();
        var guide = GuideClient.guide();
        boolean hideCrude = ModFluids.othersInTag();
        for (var item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals(IChemE.MOD_ID) || (hideCrude && item == ModFluids.CRUDE_OIL_BUCKET.get())) continue;
            var path = id.getPath();
            boolean reference = item instanceof EquipmentInfoItem;
            var keys = item instanceof EquipmentInfoItem info ? EquipmentInfo.pageKeys(info.kind()) : EquipmentInfo.itemPageKeys(path);
            var lines = keys.stream().map(key -> new Line(heading(key), Component.translatable(key).getString())).toList();
            var icon = item.getDefaultInstance();
            String page = pages.page(path) == null ? null : path;
            String step = page == null ? ItemGuideLinks.step(path) : null;
            if (step != null && guide.step(step) == null) step = null;
            entries.add(new Entry(path, icon.getHoverName().getString(), icon, category(item, path), reference, lines, page, step));
        }
        var language = Minecraft.getInstance().getLanguageManager().getSelected();
        var order = Collator.getInstance(Locale.forLanguageTag(language.replace('_', '-')));
        entries.sort((a, b) -> {
            int byName = order.compare(a.name(), b.name());
            return byName == 0 ? a.id().compareTo(b.id()) : byName;
        });
        return List.copyOf(entries);
    }

    static boolean matches(Entry entry, Category category, String query) {
        if (category != Category.ALL && entry.category() != category) return false;
        String text = query.strip().toLowerCase(Locale.ROOT);
        return text.isEmpty() || entry.name().toLowerCase(Locale.ROOT).contains(text)
                || (IChemE.MOD_ID + ":" + entry.id()).contains(text);
    }

    private static String heading(String key) {
        if (key.endsWith(".serves")) return KEY + "function";
        if (key.endsWith(".needs")) return KEY + "needs";
        if (key.endsWith(".use")) return KEY + "use";
        if (key.endsWith(".place")) return KEY + "place";
        return "";
    }

    private static Category category(Item item, String id) {
        if (item instanceof EquipmentInfoItem) return Category.EQUIPMENT;
        if (item instanceof PipelineFittingItem) return Category.PIPING;
        if (item instanceof GaugeItem || item instanceof SensorItem) return Category.INSTRUMENTS;
        return switch (id) {
            case "accessory_wrench", "equipment_constructor", "field_guide", "fluid_debugger", "pipe_laying_tool",
                    "process_simulator", "repair_kit" -> Category.TOOLS;
            case "diverter_valve", "fluid_pipe", "pipe_rack" -> Category.PIPING;
            case "liquid_level_gauge", "pollution_meter", "pollution_monitor" -> Category.INSTRUMENTS;
            case "alarm_beacon", "data_cable", "dcs", "display_panel", "local_controller" -> Category.CONTROL;
            case "fluid_generator", "fluid_reservoir", "fluid_void", "gas_intake", "liquid_hopper", "waste_outfall",
                    "water_intake" -> Category.EQUIPMENT;
            case "create_coupling", "creative_motor", "creative_power", "power_cable", "shaft" -> Category.POWER;
            case "gas_blanketing_valve", "pressure_safety_valve", "respirator", "respirator_filter" -> Category.SAFETY;
            default -> Category.OTHER;
        };
    }
}
