package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the simulator's help tours stand (batch 2026-11-12-tutorial-system, P4b): each tab's tour by its page name, and the
 * anchors a stop may name on it: a frame key by its key ({@code run}, {@code file/open}, {@code tab/1}, {@code size_all}), a
 * door row's widget by its key ({@code view/1}, {@code tolerance}), and the named areas {@code status}, {@code canvas} and
 * {@code palette} (the sheet tab) or {@code glass} (the other tabs). No Minecraft class: the screen resolves the same map,
 * and the gate checks every stop against it.
 */
public final class SimulatorTour {
    public static final String UNIT_PAGE = "simulator.unit", STREAM_PAGE = "simulator.stream";
    /** The guide step the sheet tour's last stop shows: chapter 4's card. */
    public static final String SHOWN_STEP = "simulator/balance";
    /** The step the sheet page's tour completes: the reading step of what a flowsheet is. */
    public static final String SHEET_STEP = "simulator/sheet";
    /** The steps the screen reports itself: the bundled small unit opened ({@link #EXAMPLE}), and Size all's sizes landed. */
    public static final String OPEN_STEP = "simulator/open", SIZE_STEP = "simulator/size", EXAMPLE = "small_crude_unit";

    private SimulatorTour() {
    }

    /** The tour of {@code tab}: {@code simulator.sheet}, {@code simulator.results}, {@code simulator.sizing}, {@code simulator.materials} or {@code simulator.basis}. */
    public static String page(SimulatorFrame.Tab tab) {
        return "simulator." + switch (tab) {
            case FLOWSHEET -> "sheet";
            case RESULTS -> "results";
            case SIZING -> "sizing";
            case METALLURGY -> "materials";
            case BASIS -> "basis";
        };
    }

    /** A feed editor's three tabs, in the same order as StreamDoors. */
    public static String feedPage(int tab) {
        return "simulator.feed_" + switch (tab) {
            case 0 -> "overview";
            case 1 -> "composition";
            case 2 -> "solids";
            default -> throw new IllegalArgumentException("Unknown feed tab " + tab);
        };
    }

    /** The simulator column calculator follows the shared column page order. */
    public static String columnPage(int tab) {
        return "simulator.column_" + CalculatorColumn.Page.values()[tab].key();
    }

    /** The trickle bed's door, the reactor designer, a tour a page ({@link TrickleBedDoor.Page}'s order). */
    public static String reactorPage(int tab) {
        return "simulator.reactor_" + TrickleBedDoor.Page.values()[tab].name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The tour of an open unit door that is no column: the reactor designer's page {@code tab}, else the shared one. */
    public static String unitPage(String type, int tab) {
        return type.equals(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE) ? reactorPage(tab) : UNIT_PAGE;
    }

    public static Rect editorHelp(int width) {
        return TitleStrip.keys(width, 2).getLast();
    }

    /** Title, status, tabs, glass and footer in editor coordinates. The live scrolling door supplies the remaining anchors. */
    public static Map<String, Rect> editorFrame(Door door, int width, int height, Measure measure) {
        var anchors = new LinkedHashMap<String, Rect>();
        anchors.put("title", DoorFrame.title(door, width, measure).plate());
        // The status line's strip, not its letters alone, so a stop's edge stands clear of them.
        var status = DoorFrame.status(door, width);
        anchors.put("status", new Rect(status.x() - 2, status.y() - 3, status.w() + 4, status.h() + 4));
        var tabs = DoorFrame.tabs(door, width);
        for (int i = 0; i < door.tabs().size(); i++) anchors.put(door.tabs().get(i).key(), tabs.get(i));
        var footer = DoorFrame.footer(door, width, height, measure);
        for (int i = 0; i < door.footer().size(); i++) anchors.put(door.footer().get(i).key(), footer.get(i + 1));
        anchors.put("glass", DoorFrame.glass(door, width, height));
        return anchors;
    }

    /** The door's width on {@code tab}; 0 on the sheet tab, which has none. */
    static int door(SimulatorFrame.Tab tab) {
        return switch (tab) {
            case FLOWSHEET -> 0;
            case RESULTS -> SimulatorFrame.RESULT_DOOR;
            case SIZING -> SimulatorFrame.SIZING_DOOR;
            case METALLURGY -> SimulatorFrame.MATERIALS_DOOR;
            case BASIS -> SimulatorFrame.BASIS_DOOR;
        };
    }

    /** The glass right of a tab's door, before the skin's edge (as {@link SimulatorPage} draws it). */
    public static Rect glass(SimulatorFrame frame, SimulatorFrame.Tab tab, int w) {
        int door = door(tab);
        return new Rect(door + 9, 71, w - door - 14, frame.bottom() - 71);
    }

    /**
     * The anchors of {@code tab} that stand where the frame sets them: its frame keys ({@code keys}, as
     * {@link SimulatorPage#frameKeys} gives them), the status, and the canvas and palette or the glass. The door's rows add
     * their widgets' slots ({@link #door}).
     */
    public static Map<String, Rect> frame(SimulatorFrame frame, SimulatorFrame.Tab tab, int w, List<SimulatorPage.Slot> keys) {
        var out = new LinkedHashMap<String, Rect>();
        for (var slot : keys) out.putIfAbsent(slot.button().key(), slot.rect());
        out.put("status", frame.status());
        if (tab == SimulatorFrame.Tab.FLOWSHEET) {
            out.put("canvas", SimulatorFrame.inner(frame.well()));
            out.put("palette", frame.palette());
        } else out.put("glass", glass(frame, tab, w));
        return out;
    }

    /** The door's widgets' slots by key, and a choice row by its action ({@code package}), as placed (before any scroll). */
    public static Map<String, Rect> door(Column column) {
        var out = new LinkedHashMap<String, Rect>();
        for (var placed : column.rows()) {
            out.putAll(placed.slots());
            if (placed.row() instanceof Column.Choice choice && choice.action() != null) out.putIfAbsent(choice.action(), placed.rect());
        }
        return out;
    }
}
