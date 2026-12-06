import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The display wall's source settings as shipped (batch 2026-12-01-control-system, brief 20 step 5): at 464 by 254 and 320 by 240,
 * an editor's and a reader's, at its top and scrolled. Run with {@code -Donly=wall} through {@code ControlPrototypes}; the class
 * path as {@code -Donly=dcs-flowsheet}'s.
 */
final class WallSheets {
    private WallSheets() {}

    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;

    static void render(Path out) throws Exception {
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
}
