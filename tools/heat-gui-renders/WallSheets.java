import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.runtime.control.WallFacts;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The display wall's face as shipped (batch 2026-12-01-control-system, brief 20 step 4): the three layouts on walls of 2 by 1,
 * 4 by 2, 7 by 4 and 8 by 5 panels on the crude unit example of sheet 16 ({@code FlowsheetPageSheets.crude}), with one alarm not
 * acknowledged and with none, drawn by the shipped {@code WallPainter} on a canvas of 128 px a panel. The hit list's items are
 * outlined in a faint colour on a second sheet of each layout at 4 by 2; the wall source settings at 464 by 254 and 320 by 240, an
 * editor's and a reader's, at its top and scrolled. Run with {@code -Donly=wall} through
 * {@code ControlPrototypes}; the class path as {@code -Donly=dcs-flowsheet}'s.
 */
final class WallSheets {
    private WallSheets() {}

    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;
    static final int[][] SIZES = {{2, 1}, {4, 2}, {7, 4}, {8, 5}};

    static void render(Path out) throws Exception {
        for (var size : SIZES)
            for (var layout : WallFacts.Layout.values())
                for (boolean alarm : new boolean[] {false, true}) {
                    int w = size[0] * WallPainter.CELL, h = size[1] * WallPainter.CELL;
                    String file = "20-wall-" + name(layout) + "-" + size[0] + "x" + size[1] + (alarm ? "-alarm" : "");
                    SimulatorPrototypes.single(out, file, w, h, (d, s) -> WallPainter.paint(d.c, PanelSkin.DARK, view(layout, alarm), size[0], size[1], T),
                            "Sheet 20, shipped: a display wall of " + size[0] + " by " + size[1] + " panels, layout " + title(layout) + (alarm ? ", one alarm not acknowledged" : ""),
                            List.of("Drawn by the shipped WallPainter at 128 px a panel on the crude unit example. Names and values are illustrative."));
                }
        for (var layout : WallFacts.Layout.values())
            SimulatorPrototypes.single(out, "20-wall-" + name(layout) + "-4x2-hits", 512, 256, (d, s) -> {
                        var hits = WallPainter.paint(d.c, PanelSkin.DARK, view(layout, true), 4, 2, T);
                        for (var hit : hits)
                            d.c.outline(hit.rect().x(), hit.rect().y(), hit.rect().w(), hit.rect().h(), switch (hit.kind()) {
                                case TILE -> 0x80FFCD82;
                                case BUBBLE -> 0x8079D6CE;
                                case READOUT -> 0x80EAF1F5;
                                case ALARM -> 0x80E24B4A;
                            });
                    }, "Sheet 20, shipped: the hit list of layout " + title(layout) + " at 4 by 2 (tiles amber, bubbles teal, readouts white, alarms red)",
                    List.of("Each outline is a hit list item: what the look line names and a right-click opens."));
        for (var size : new int[][] {{464, 254}, {320, 240}}) {
            String px = size[0] + "x" + size[1];
            var f = DcsColumns.wallSettings(size[0] + 8, size[1] + 8);
            for (boolean editor : new boolean[] {true, false})
                for (boolean end : new boolean[] {false, true})
                    SimulatorPrototypes.both(out, "20-wall-page-" + (editor ? "editor" : "reader") + "-" + px + (end ? "-end" : ""), f.width(), f.height(),
                            (d, s) -> page(d, f, editor, end),
                            "Display wall source settings, " + px + (editor ? ", editor" : ", reader") + (end ? ", scrolled" : ""),
                            List.of("A source remains visible while disconnected. The editor can clear it or select another terminal."));
        }
    }

    static void page(GuiPrototypes.Door d, DcsColumns.Frame f, boolean editor, boolean end) {
        d.skin.title(d.c, 10, 10, T.get("control.wall.screen"));
        var footer = DialogColumns.footer(f.width(), f.height(), 2);
        d.skin.button(d.c, footer.getFirst(), T.get("control.close"), Skin.Press.REST, false);
        var terminals = new ArrayList<WallColumns.Source>();
        terminals.add(new WallColumns.Source(new UUID(0, 1), "Crude unit DCS", "20, 64, -20", true, false));
        for (int i = 0; i < 4; i++)
            terminals.add(new WallColumns.Source(new UUID(0, i + 2), "Control station", ((2 + i) * 10) + ", 64, -12", false, true));
        var rows = WallColumns.sources(new WallColumns.Sources(editor, true, terminals, 0, 1, Set.of(), false, false), f.wide().w(), d.m, T);
        DcsSheets.door(d, f, List.of(f.wide()), List.of(rows), java.util.Map.of(), end);
    }

    static String name(WallFacts.Layout layout) {
        return switch (layout) {
            case SHEET_READINGS -> "a";
            case SHEET_CALLOUTS -> "b";
            case PANES -> "c";
        };
    }

    static String title(WallFacts.Layout layout) {
        return switch (layout) {
            case SHEET_READINGS -> "A, sheet and readings";
            case SHEET_CALLOUTS -> "B, sheet with callouts";
            case PANES -> "C, panes";
        };
    }

    /** Sheet 16's plant and values, six chosen readings, the alarm line and the alarms, two plotted readings. */
    static WallView view(WallFacts.Layout layout, boolean alarm) {
        var plant = FlowsheetPageSheets.crude(false);
        var shown = new HashMap<>(plant.shown());
        if (!alarm) shown.put("LT-0107", new PlantOverlay.Shown("71.0 %", 0));
        var readouts = new ArrayList<WallView.Readout>();
        readouts.add(new WallView.Readout("LT-0107", "LT-0107", alarm ? T.get("control.alarm.level_high") : "AUTO", "Column bottom level",
                alarm ? "81.0" : "71.0", "%", alarm ? .81 : .71, alarm ? 2 : 0));
        readouts.add(new WallView.Readout("FT-0101", "FT-0101", "AUTO", "Crude flow", "42.0", "kg/s", Double.NaN, 0));
        readouts.add(new WallView.Readout("TT-0102", "TT-0102", "AUTO", "Bottoms temperature", "352", "°C", Double.NaN, 0));
        readouts.add(new WallView.Readout("PT-0103", "PT-0103", "", "Overhead pressure", "1.52", "bar", Double.NaN, 0));
        readouts.add(new WallView.Readout("PT-0011", "PT-0011", "HAND", "Reflux discharge", "9.60", "bar", Double.NaN, 0));
        readouts.add(new WallView.Readout("PT-0104", "PT-0104", "", "Crude pump discharge", "—", "", Double.NaN, 1));
        String line = alarm ? T.get("control.flowsheet.status.unacknowledged", "LT-0107 " + T.get("control.alarm.level_high")) : "";
        var alarms = alarm ? List.of(new WallView.Alarm("LT-0107", "LT-0107 " + T.get("control.alarm.level_high"), false),
                new WallView.Alarm("PT-0011", "PT-0011 " + T.get("control.alarm.no_power"), true)) : List.<WallView.Alarm>of();
        var level = FlowsheetPageSheets.trend();
        var temperature = new float[level.length];
        for (int i = 0; i < temperature.length; i++) temperature[i] = (float) (350 + 3 * Math.sin(i / 14.0));
        var trends = List.of(new TrendPlot.Line(level, com.wormzjl.icheme.client.gui.common.DcsColumns.TREND_COLOURS.get(0)),
                new TrendPlot.Line(temperature, com.wormzjl.icheme.client.gui.common.DcsColumns.TREND_COLOURS.get(1)));
        return new WallView("CRUDE UNIT 1", layout, plant.sheet(), shown, readouts, line, alarms, trends, null);
    }
}
