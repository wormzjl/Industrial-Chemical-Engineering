package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Where the fluid device screen's help tours stand (batch 2026-11-12-tutorial-system, P6): one tour for each tab, shared by
 * every device that shows the tab ({@code fluid_device.<tab>}), and on the Overview one for each door layout the device
 * column builds ({@link Layout}): devices whose door rows are the same share a tour, and a stop whose row a device lacks is
 * skipped. The anchors the frame sets, in the screen's own coordinates (its left and top at 0): the message display
 * ({@code status}), the tabs ({@code tab:<id>}), the HMI glass ({@code glass}: the page's glass), the display keys ({@code units}), Close ({@code close}), the footer's second key ({@code apply} or {@code copy}),
 * and the Composition page's keys ({@code load_mixture}, {@code new_mixture}, {@code search}) and the Solids page's entry
 * ({@code solidFraction}). The door's rows resolve through {@link TourAnchors}. No Minecraft class: the screen resolves
 * the same map, and the gate checks every stop against it.
 */
public final class DeviceTour {
    private DeviceTour() {
    }

    /** Every tab id the screen shows ({@code FluidDeviceScreen.rebuild}), the Overview first. */
    public static final List<String> TABS = List.of("overview", "composition", "solids", "connections", "outlets",
            "datasheet", "safety_valve", "performance", "analyser", "reactor_controls", "catalyst", "purifier_controls");

    /**
     * Control opens the device's own controller, where the player can use the simple form or edit a program.
     */
    public static final List<String> DOORS = List.of("control");

    /**
     * The Overview's door layouts, by what leads the device column ({@code DeviceColumn.Input.lead}) and what the glass
     * draws: a batch still (with a column and its condenser: its reflux valve), a fluid converter, a cooling tower, a heat
     * unit's side, a built pump whose glass draws its curve, the other movers (pumps and compressors), a control valve, a
     * pipe, a process boundary, every other device (tanks, vessels, filters), and a boiler unit of any kind (steam
     * generation batch, WP8), and a trickle-bed reactor (batch 2026-12-11-catalyst-trickle-bed, W4.6).
     */
    public enum Layout {
        STILL, STILL_COLUMN, STILL_CONDENSER, CONVERTER, TOWER, NATURAL_TOWER, COOLER, FURNACE, EXCHANGER, KETTLE, HEAT,
        PUMP_CURVE, MOVER, PRIME_MOVER, VALVE, DIVERTER, PIPE, EJECTOR, FILTER, VESSEL, DESALTER, BOUNDARY, GENERATOR, BOILER, REACTOR, PURIFIER;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The tour of tab {@code tab} on a device whose Overview has door layout {@code layout}. */
    public static String page(String tab, Layout layout) {
        if (!TABS.contains(tab)) throw new IllegalArgumentException("No tab " + tab);
        return "fluid_device." + (tab.equals("overview") ? layout.key() : tab);
    }

    /** The shared Overview panes, including the compact keys where they are visible. */
    public static Map<String, Rect> overviewFrame(VesselOverview.Layout layout) {
        var frame = new LinkedHashMap<String, Rect>();
        frame.put("figure", layout.figure());
        frame.put("glass", layout.composition());
        if (layout.compact()) {
            frame.put("overview:diagram", layout.vesselTab());
            frame.put("overview:readings", layout.readingsTab());
        }
        return frame;
    }

    /** The table area's left edge and width on the full-glass pages ({@code FluidDeviceScreen.tableX}, {@code tableWidth}). */
    public static int tableX(int width) {
        return 18;
    }

    public static int tableWidth(int width) {
        return width - tableX(width) - 22;
    }

    /**
     * The Recipe page's places ({@code FluidDeviceScreen.buildComposition}, {@code renderComposition}): Load and New
     * ({@code load}, {@code create}); the component search's box ({@code search}, its list's arrow 20 px more), on the
     * keys' line where its hint fits beside them, else on the line under them; the column heads' line ({@code header});
     * the first row ({@code top}); a row's amount entry (64 px), its share (to 4 px before the remove key) and its remove
     * key (22 px) from the right, so the component's name takes what is left.
     */
    public record Recipe(Rect load, Rect create, Rect search, int header, int top, int amount, int share, int remove) {
        /** The component names' width from {@code x}: up to 6 px before the amount entries. */
        public int names(int x) {
            return amount - x - 6;
        }

        /** The share's width: up to 4 px before the remove key. */
        public int shareWidth() {
            return remove - 4 - share;
        }
    }

    /** The search box's narrowest width beside the keys: its hint ("Add component: type to search") whole. */
    public static final int SEARCH_BOX = 170;

    public static Recipe recipe(int width) {
        int x = tableX(width), w = tableWidth(width), bw = Math.clamp((w - 12) / 3, 60, 96);
        int at = x + 2 * (bw + 6), beside = x + w - 4 - at - 20;
        var search = beside >= SEARCH_BOX ? new Rect(at, 80, Math.min(340, beside), 18) : new Rect(x, 102, Math.min(340, w - 24), 18);
        int header = search.y() + 22, remove = x + w - 26, share = remove - 4 - 46;
        return new Recipe(new Rect(x, 80, bw, 18), new Rect(x + bw + 6, 80, bw, 18), search, header, header + 14, share - 70, share, remove);
    }

    /** The Solids page's solid fraction entry (under its label). */
    public static Rect solidFraction(int width) {
        return new Rect(tableX(width), 92, Math.min(160, tableWidth(width)), 18);
    }

    /** A page's glass across the screen, on every page but the Overview ({@code FluidDeviceScreen.pageWell}). */
    public static Rect pageWell(int width, int height) {
        return new Rect(8, 72, width - 13, height - 50 - 72);
    }

    /**
     * The anchors the frame sets on a screen {@code width} by {@code height} showing tab {@code tab} of {@code tabs}: the
     * page's glass; the footer's second key where it shows {@code apply} or
     * {@code copy}; the Composition page's keys outside its template list ({@code templates}).
     */
    public static Map<String, Rect> frame(int width, int height, List<String> tabs, String tab, boolean apply, boolean copy, boolean templates) {
        var out = new LinkedHashMap<String, Rect>();
        out.put("status", new Rect(8, 56, width - 16, 14));
        var slots = FluidGuiLayout.tabs(width, tabs.size());
        for (int i = 0; i < tabs.size(); i++) out.put("tab:" + tabs.get(i), new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18));
        out.put("glass", pageWell(width, height));
        // The Analyser (control system brief 12): its channels on the door at the left, its card on the glass beside them.
        if (tab.equals("analyser")) {
            var analyser = AnalyserColumns.layout(width, height);
            out.put("channels", analyser.door());
            out.put("glass", analyser.glass());
        }
        // A trickle-bed reactor's Controls and Catalyst pages (W4.6): their door at the left, the vessel on the glass beside it.
        // So is an adsorber set's Controls page, its step chart on the glass (batch 2026-12-25-pressure-swing-adsorption, W3).
        if (tab.equals("reactor_controls") || tab.equals("catalyst") || tab.equals("purifier_controls")) out.put("glass", ReactorColumn.pages(width, height).glass());
        out.put("units", FluidGuiLayout.softKeys(width, height));
        var footer = FluidGuiLayout.footer(width);
        out.put("close", new Rect(footer.get(0).x(), height - 27, footer.get(0).width(), 18));
        var second = new Rect(footer.get(1).x(), height - 27, footer.get(1).width(), 18);
        if (apply) out.put("apply", second);
        if (copy) out.put("copy", FluidGuiLayout.copy(width,height,apply));
        if (tab.equals("composition") && !templates) {
            var recipe = recipe(width);
            out.put("load_mixture", recipe.load());
            out.put("new_mixture", recipe.create());
            out.put("search", recipe.search());
        }
        if (tab.equals("solids")) out.put("solidFraction", solidFraction(width));
        return out;
    }
}
