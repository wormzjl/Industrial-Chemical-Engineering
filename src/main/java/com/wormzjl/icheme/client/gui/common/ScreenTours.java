package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.control.ProgramPage;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Where the help tours of the dialogs and the machine, control and constructor screens stand (batch
 * 2026-11-12-tutorial-system, P6): each screen's tour names, its {@code ?} key's place and the anchors its frame sets, in
 * the screen's own coordinates (its left and top at 0). The door's rows resolve through {@link TourAnchors}. No
 * Minecraft class: the screens resolve the same maps, and {@code ScreenToursTest} checks every stop against them.
 */
public final class ScreenTours {
    private ScreenTours() {
    }

    /** The one-page screens' tours: a gauge's settings, a pipeline tool's, a structure's datasheet, a machine's page. */
    public static final String GAUGE = "gauge.settings", PIPELINE_TOOL = "pipeline_tool.settings", VESSEL = "vessel.datasheet", MACHINE = "machine.overview";
    /** An electrical substation's page (batch 2026-12-01-control-system, brief 18): the machine page's frame, Close and Datasheet. */
    public static final String SUBSTATION = "substation.overview";
    /** A solid fire's feeder (batch 2026-12-09-boiler-revision D8): its slots, its readings and the inventory. */
    public static final String FEEDER = "feeder.slots";
    /** A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen): its slots, zones, catalyst, display and inventory. */
    public static final String REACTOR_CATALYST = "reactor_catalyst.slots";
    /** An adsorber set's adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1): its slots, the processes, the adsorbent, display and inventory. */
    public static final String ADSORBER_CHARGE = "adsorber_charge.slots";
    /** The catalyst shop's four pages (batch 2026-12-11-catalyst-trickle-bed): {@code catalyst_shop.design}, {@code .test}, {@code .make}, {@code .regenerate}. */
    public static String catalystShop(CatalystShopColumn.Page page) {
        return "catalyst_shop." + page.key();
    }

    /** The shop's page for {@code product}: the catalyst's as above, the adsorbent's {@code catalyst_shop.adsorbent_design}, {@code _test} and {@code _make}. */
    public static String catalystShop(CatalystShopColumn.Product product, CatalystShopColumn.Page page) {
        return product == CatalystShopColumn.Product.CATALYST ? catalystShop(page) : "catalyst_shop.adsorbent_" + page.key();
    }

    /**
     * The catalyst shop's frame on {@code page}, {@code width} by {@code height}: its title plate, the product keys, the page's tab, the glass
     * of Design and Test (a compact screen shows it in the door's place) or the slot groups and the inventory of Make and
     * Regenerate, and the footer's keys. The entries are the door's rows.
     */
    public static Map<String, Rect> catalystShop(CatalystShopColumn.Product product, CatalystShopColumn.Page page, int width, int height, Rect plate, List<Rect> products,
                                                 CatalystShopColumn.Shown shown, Measure m) {
        var out = new LinkedHashMap<String, Rect>();
        out.put("title", plate);
        var first = products.getFirst();
        out.put("products", new Rect(first.x(), first.y(), products.getLast().right() - first.x(), first.h()));
        var tab = FluidGuiLayout.tabs(width, product.pages().size()).get(product.pages().indexOf(page));
        out.put("tab:" + page.key(), new Rect(tab.x(), 29, tab.width(), 18));
        if (page.slots()) {
            out.put("input", new Rect(com.wormzjl.icheme.world.inventory.CatalystShopGeometry.INPUT_X, com.wormzjl.icheme.world.inventory.CatalystShopGeometry.TOP,
                    com.wormzjl.icheme.world.inventory.CatalystShopGeometry.GROUP_WIDTH, com.wormzjl.icheme.world.inventory.CatalystShopGeometry.GROUP_HEIGHT));
            out.put("output", new Rect(com.wormzjl.icheme.world.inventory.CatalystShopGeometry.OUTPUT_X, com.wormzjl.icheme.world.inventory.CatalystShopGeometry.TOP,
                    com.wormzjl.icheme.world.inventory.CatalystShopGeometry.GROUP_WIDTH, com.wormzjl.icheme.world.inventory.CatalystShopGeometry.GROUP_HEIGHT));
        } else out.put("glass", CatalystShopColumn.glass(width, height));
        var footer = CatalystShopColumn.footer(shown, height, m);
        for (int i = 0; i < footer.size(); i++) out.put(shown.footer().get(i).key(), footer.get(i));
        return out;
    }

    /** The alarm beacon's settings (batch 2026-11-15-fluid-interfaces, W9). */
    public static final String ALARM_BEACON = "alarm_beacon.settings";

    public static String pipelineTool(PipelineToolMode mode) {
        return mode == PipelineToolMode.PIPE ? PIPELINE_TOOL : PIPELINE_TOOL + "." + mode.name().toLowerCase(Locale.ROOT);
    }

    /** The equipment reference for a constructed shaft machine whose Overview shares the machine tour. */
    public static @Nullable String machineReference(ShaftNetwork.Kind kind) {
        var equipment = switch (kind) {
            case MOTOR -> EquipmentShape.Kind.MOTOR;
            case GENERATOR -> EquipmentShape.Kind.GENERATOR;
            case GEARBOX -> EquipmentShape.Kind.GEARBOX;
            case STEAM_TURBINE -> EquipmentShape.Kind.STEAM_TURBINE;
            case COMBUSTION_ENGINE -> EquipmentShape.Kind.COMBUSTION_ENGINE;
            case GAS_TURBINE -> EquipmentShape.Kind.GAS_TURBINE;
            default -> null;
        };
        return equipment == null ? null : EquipmentInfo.itemId(equipment);
    }

    /** The {@code ?} key of a screen {@code width} wide with no theme key: the title strip's rightmost key. */
    public static Rect help(int width) {
        return TitleStrip.keys(width, 1).getFirst();
    }

    /** A dialog's title plate (as {@code Skin.title} draws its text at (10, 10)), its text cut to {@code room} px. */
    public static Rect plate(String title, int room, Measure m) {
        return new Rect(TitleStrip.TITLE_X - 4, TitleStrip.TITLE_Y - 4, Math.min(m.width(title), room) + 8, 16);
    }

    /** The room a dialog's title takes left of its {@code ?} key, {@code width} wide. */
    public static int titleRoom(int width) {
        return help(width).x() - TitleStrip.GAP - TitleStrip.TITLE_X;
    }

    /** A dialog's frame: its title plate and its footer's push buttons by name, left to right ({@link DialogColumns#footer}). */
    public static Map<String, Rect> dialog(int width, int height, String title, Measure m, List<String> footer) {
        var out = new LinkedHashMap<String, Rect>();
        out.put("title", plate(title, titleRoom(width), m));
        var keys = DialogColumns.footer(width, height, footer.size());
        for (int i = 0; i < footer.size(); i++) out.put(footer.get(i), keys.get(i));
        return out;
    }

    /** A structure's datasheet ({@code VesselScreen}): the glass right of its door column {@code door} wide, Done and, for a player who may name it, Apply. */
    public static Map<String, Rect> vessel(int width, int height, int door, String title, Measure m, boolean names) {
        var out = dialog(width, height, title, m, names ? List.of("done", "apply") : List.of("done"));
        out.put("glass", new Rect(door + 16, 25, width - door - 21, height - 60));
        return out;
    }

    /**
     * A machine's page ({@code MachineScreen}): the device frame's tab, message display and glass, Close, the Datasheet key
     * where the part has one, Apply where it sends settings.
     */
    public static Map<String, Rect> machine(int width, int height, boolean datasheet, boolean apply) {
        var out = new LinkedHashMap<String, Rect>();
        var tab = FluidGuiLayout.tabs(width, 1).getFirst();
        out.put("tab:overview", new Rect(tab.x(), 29, tab.width(), 18));
        out.put("status", new Rect(10, 55, width - 20, 14));
        out.put("glass", MachineOverview.layout(width, height).glass());
        int x = 10, y = height - 27;
        out.put("close", new Rect(x, y, 50, 18));
        x += 56;
        if (datasheet) {
            out.put("datasheet", new Rect(x, y, 60, 18));
            x += 66;
        }
        if (apply) out.put("apply", new Rect(x, y, 60, 18));
        return out;
    }

    /** The controller's loop, pickers and program, plus the controller list and remote equipment pages. */
    public static final List<String> CONTROL_PAGES = List.of("loop", "input", "output", "controllers", "column", "converter", "program");

    public static String control(String page) {
        if (!CONTROL_PAGES.contains(page)) throw new IllegalArgumentException("No control page " + page);
        return "control." + page;
    }

    /** The page's own column's first row ({@code page}): a column's or a converter's name and state; the right column of a wide DCS. */
    public static Rect page(List<Column> columns) {
        return columns.getLast().rows().getFirst().rect();
    }

    /**
     * A DCS console's pages: one tour over its tabs, the Flowsheet page's sheet and panel, the Tags filters and Find,
     * and the Trends span keys, Add a reading and plot. A stop whose anchor the tab shown
     * lacks is skipped, as every tour skips one; the tour switches no tab.
     */
    public static final String CONSOLE = "control.console";
    /** Source pairing on the wall's settings screen. */
    public static final String WALL = "control.wall";

    /**
     * A console's frame places: its tabs as one place, the Flowsheet page's sheet ({@code sheet}, null: not shown) and the
     * panel's area over it ({@code panel}, null: not shown). The Tags and Trends stops are the door's rows.
     */
    public static Map<String, Rect> console(List<Rect> tabs, @org.jetbrains.annotations.Nullable Rect sheet, @org.jetbrains.annotations.Nullable Rect panel) {
        var out = new LinkedHashMap<String, Rect>();
        int x = tabs.getFirst().x(), y = tabs.getFirst().y(), right = x, bottom = y;
        for (var t : tabs) {
            right = Math.max(right, t.right());
            bottom = Math.max(bottom, t.bottom());
        }
        out.put("tabs", new Rect(x, y, right - x, bottom - y));
        if (sheet != null) out.put("sheet", sheet);
        if (panel != null) out.put("panel", panel);
        return out;
    }

    /** The wall settings' title and scrolling source list. */
    public static Map<String, Rect> wall(int width, String title, Measure m, Rect list) {
        return Map.of("title", plate(title, titleRoom(width), m), "wall:list", list);
    }

    /** The first source choice or, when there is no other source, the unlink control. */
    public static @Nullable Rect wallLink(Column column) {
        Rect unlink = null;
        for (var row : column.rows())
            for (var slot : row.slots().entrySet()) {
                if (slot.getKey().startsWith("wall:link:")) return slot.getValue();
                if (slot.getKey().equals("wall:unlink")) unlink = slot.getValue();
            }
        return unlink;
    }

    /** The chart's first gap, above the reading table on the Trends page. */
    public static @Nullable Rect trendPlot(Column column) {
        var gaps = DcsColumns.gaps(column);
        return gaps.size() == 2 ? gaps.getFirst().rect() : null;
    }

    /** Program editor anchors come from the same frame and state that place its widgets. */
    public static Map<String, Rect> program(ProgramPage.Layout layout, ProgramPage.State state, HeatControlColumn.Texts t) {
        var out = new LinkedHashMap<String, Rect>();
        for (var key : ProgramPage.keys(layout, state, t)) out.put(key.key(), key.rect());
        if (state.page() == ProgramPage.Page.PROGRAM) {
            out.put("program:diagram", layout.glass());
            if (state.editor()) out.put("program:blocks", layout.palette());
        }
        return out;
    }

    /** A control panel's frame ({@code ControlPanelScreen}): its title plate, the narrow DCS's list key, Close and Apply. */
    public static Map<String, Rect> controlFrame(ControlColumns.Layout layout, String title, Measure m) {
        var out = dialog(layout.width(), layout.height(), title, m, List.of("close", "apply"));
        if (layout.chooser() != null) out.put("controller_list", layout.chooser());
        return out;
    }

    /** The constructor's pages ({@code EquipmentConstructorScreen.Page}): a column's design page has its own tour. */
    public enum Constructor {
        CHOOSE, DESIGN, DESIGN_COLUMN, PAINT, TEMPLATES, IMPORTS;

        public String page() {
            return "constructor." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** The constructor's {@code ?} key: left of Change (the design page) or Back on the title row. */
    public static final Rect CONSTRUCTOR_HELP = new Rect(ConstructorColumn.TITLE_KEY.x() - Column.BUTTON_GAP - TitleStrip.KEY, 5, TitleStrip.KEY, TitleStrip.KEY);
    /** The schematic's glass on a column's design page ({@code EquipmentConstructorScreen.STRIP}). */
    public static final int STRIP = 140;

    /**
     * The constructor's frame on a window {@code width} by {@code height}: the title plate, Change or Back right of it
     * ({@code title_key}), the message display where the page shows one, the footer's keys by their keys, and a column's
     * schematic.
     */
    public static Map<String, Rect> constructor(int width, int height, Constructor page, String title, Measure m, ConstructorColumn.Page shown) {
        var out = new LinkedHashMap<String, Rect>();
        out.put("title", new Rect(6, 6, Math.min(m.width(title), ConstructorColumn.TITLE) + 8, 16));
        if (page != Constructor.PAINT) out.put("title_key", ConstructorColumn.TITLE_KEY);
        if (shown.display()) {
            var line = ConstructorColumn.display(height);
            out.put("status", new Rect(line.x() - 4, line.y() - 5, line.w() + 8, 15));
        }
        var footer = ConstructorColumn.footer(height, shown.footer().size());
        for (int i = 0; i < shown.footer().size(); i++) out.put(shown.footer().get(i).key(), footer.get(i));
        if (page == Constructor.DESIGN_COLUMN) out.put("glass", new Rect(width - 16 - STRIP, 16, STRIP + 12, height - 32));
        return out;
    }
}
