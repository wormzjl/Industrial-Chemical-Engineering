import com.wormzjl.icheme.client.gui.common.AnalyserColumns;
import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.instrument.CompositionCard;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Sheet 14 as shipped (batch 2026-12-01-control-system, brief 12 step 4): a composition sensor's Analyser page drawn
 * through {@code AnalyserColumns} (the layout, the door's rows, the card's table, its ring, the basis keys) and the frame
 * of {@code FluidGuiLayout} (tabs, footer, tray), at 464 by 254 and 320 by 240, light and dark: a drum with three channels
 * set (at the door's top and scrolled to its end), a pipe with no flow, a reader's page. The widgets the screen makes of the
 * rows are drawn as the kit's skin draws them; the card's numbers are illustrative. Run with {@code -Donly=analysers}
 * through {@code ControlPrototypes}.
 */
final class AnalyserSheets {
    private AnalyserSheets() {}

    static final int[][] SIZES = {{464, 254}, {320, 240}};
    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;
    static final Function<String, String> NAMES = id -> switch (id) {
        case "N-hexane" -> "n-hexane";
        case "Toluene" -> "toluene";
        case "N-decane" -> "n-decane";
        case "Water" -> "water";
        case "Methane" -> "methane";
        default -> id;
    };
    static final Sensor.Channel TOLUENE_OIL = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene");
    static final Sensor.Channel CUT = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");
    static final Sensor.Channel GAS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");

    static void render(Path out) throws Exception {
        for (var size : SIZES) {
            String px = size[0] + "x" + size[1];
            for (boolean end : new boolean[]{false, true}) {
                String at = end ? "-end" : "";
                SimulatorPrototypes.both(out, "14-shipped-analyser-drum-" + px + at, size[0], size[1], (d, s) -> page(d, "drum", true, end),
                        "Sheet 14, shipped: a drum's Analyser at " + px + ", three channels set, toluene in the oil selected" + (end ? ", the door scrolled to its end" : ""),
                        List.of("Channel 1 is read by FIC-0001 and plotted on Control room: Use selected's and Clear's hovers say both lose the tag. Channel 3 reads 850 ppm."));
            }
            SimulatorPrototypes.both(out, "14-shipped-analyser-pipe-" + px, size[0], size[1], (d, s) -> page(d, "pipe", true, false),
                    "Sheet 14, shipped: a pipe's Analyser at " + px + " with no flow: its last card, marked NO FLOW, by mass",
                    List.of("The pipe stopped: the card and the meters keep the last sample."));
            SimulatorPrototypes.both(out, "14-shipped-analyser-reader-" + px, size[0], size[1], (d, s) -> page(d, "drum", false, false),
                    "Sheet 14, shipped: a drum's Analyser at " + px + " for a player who may not build here",
                    List.of("No Use selected, Clear or Apply: the channels and the card read only."));
        }
    }

    /** Sheet 14's card: four compounds in three phases (a gas share and a water cut on every basis), or a pipe's methane and water. */
    static CompositionCard card(String host) {
        if (host.equals("pipe")) {
            var cells = List.of(Arrays.<Double>asList(null, null, .962), Arrays.<Double>asList(null, null, .038));
            var t = new CompositionCard.Table(cells, List.of(0., 0., 1.), null);
            return new CompositionCard(new UUID(1, 12), "pipe_north", 4, "AT-0012", List.of(GAS), List.of(List.of()), List.of(List.of()), "NO_FLOW", 2400,
                    List.of("Methane", "Water"), List.of(t, t, t));
        }
        var cells = List.of(List.<Double>of(.481, 0., .61), List.<Double>of(.124, 0., .042), List.<Double>of(.391, .00085, .009),
                List.<Double>of(.004, .99915, .339));
        var t = new CompositionCard.Table(cells, List.of(.713, .003, .284), .0042);
        return new CompositionCard(new UUID(1, 3), Sensor.SAMPLE_TAP, 9, "AT-0003", List.of(TOLUENE_OIL, CUT, GAS),
                List.of(List.of("FIC-0001"), List.of(), List.of()), List.of(List.of("Control room"), List.of(), List.of()), "AVAILABLE", 100,
                List.of("N-hexane", "Toluene", "N-decane", "Water"), List.of(t, t, t));
    }

    static void page(GuiPrototypes.Door d, String host, boolean editor, boolean end) {
        boolean pipe = host.equals("pipe");
        var card = card(host);
        var basis = pipe ? Sensor.Basis.MASS : Sensor.Basis.VOLUME;
        var pick = pipe ? null : AnalyserColumns.Pick.of(TOLUENE_OIL);
        d.title(pipe ? "Pipe" : "Drum");
        d.name(pipe ? "Feed line" : "V-103", editor);
        // The tabs as the screen lists them: a drum's Overview, Datasheet, Analyser; a pipe's Overview, Connections, Analyser.
        var tabs = pipe ? List.of("Overview", "Connections", T.get("fluid.analyser")) : List.of("Overview", "Datasheet", T.get("fluid.analyser"));
        var slots = FluidGuiLayout.tabs(d.w, tabs.size());
        for (int i = 0; i < tabs.size(); i++)
            d.skin.button(d.c, new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18), tabs.get(i), i == tabs.size() - 1 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.status(AnalyserColumns.status(card.label(), card.mount(), card.channels().size(), false, T), Palette.MUTED);
        var layout = AnalyserColumns.layout(d.w, d.h);
        // The door: the four channels as AnalyserPage builds them (a channel's value its card cell), in a view with its bar.
        var draft = new ArrayList<Sensor.Channel>(card.channels());
        while (draft.size() < Sensor.CHANNELS) draft.add(null);
        var reads = new ArrayList<Double>();
        var readBy = new ArrayList<List<String>>();
        var plotted = new ArrayList<List<String>>();
        for (int i = 0; i < Sensor.CHANNELS; i++) {
            reads.add(draft.get(i) == null ? null : value(card, draft.get(i)));
            readBy.add(i < card.readBy().size() ? card.readBy().get(i) : List.of());
            plotted.add(i < card.plottedOn().size() ? card.plottedOn().get(i) : List.of());
        }
        var door = new AnalyserColumns.Door(List.of(card.label()), 0, draft, reads, readBy, plotted, pick, basis, editor, false);
        var rows = AnalyserColumns.rows(door, NAMES, T);
        var area = layout.door();
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w();
        tall = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT).bounds().h();
        int offset = end ? Math.max(0, tall - area.h()) : 0;
        var viewport = new Rect(area.x() - 2, area.y(), width + 4, area.h());
        d.c.clip(viewport);
        DcsSheets.column(d, rows, area.x(), area.y() - offset, width, Map.of());
        d.c.unclip();
        if (tall > area.h()) {
            var bar = new ScrollView();
            bar.layout(viewport, area.x() + width + 3, tall);
            bar.scrollTo(offset);
            bar.drawBar(d.c, d.skin);
        }
        // The glass: the card's table, scrolled where taller, the selected cell ringed.
        var inside = d.well(layout.glass());
        var shown = AnalyserColumns.card(card, basis, NAMES, inside.w(), d.m, T);
        if (shown.table().height() > inside.h()) shown = AnalyserColumns.card(card, basis, NAMES, inside.w() - ScrollView.BAR - 4, d.m, T);
        d.c.clip(inside);
        DcsColumns.draw(d.c, shown.table(), new Rect(inside.x(), inside.y(), shown.table().width(), inside.h()), 0);
        var ring = AnalyserColumns.ring(shown, card, pick);
        if (ring != null) d.c.outline(inside.x() + ring.x(), inside.y() + 1 + ring.y(), ring.w(), ring.h(), Palette.ACCENT);
        d.c.unclip();
        if (shown.table().height() > inside.h()) {
            var bar = new ScrollView();
            bar.layout(inside, inside.right() - ScrollView.BAR, shown.table().height());
            bar.drawBar(d.c, d.skin);
        }
        // The footer as the screen lays it: Close, Apply for an editor, the basis keys across the tray.
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 49);
        var footer = FluidGuiLayout.footer(d.w);
        int by = d.h - 27;
        d.skin.button(d.c, new Rect(footer.get(0).x(), by, footer.get(0).width(), 18), "Close", Skin.Press.REST, false);
        if (editor) d.skin.button(d.c, new Rect(footer.get(1).x(), by, footer.get(1).width(), 18), "Apply", Skin.Press.PRIMARY, false);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        var first = footer.get(2);
        var last = footer.getLast();
        var keys = AnalyserColumns.basisKeys(new Rect(first.x(), by, last.x() + last.width() - first.x(), 18), by, 18);
        for (int i = 0; i < 3; i++) {
            var b = Sensor.Basis.values()[i];
            String text = T.get("fluid.analyser.basis_key." + b.name().toLowerCase(java.util.Locale.ROOT));
            if (b == basis) d.skin.button(d.c, keys.get(i), text, Skin.Press.CURRENT, false);
            else d.skin.softKey(d.c, keys.get(i), text, false);
        }
    }

    /** As {@code AnalyserPage.value} with no readings: the card's cell a channel names. */
    static Double value(CompositionCard card, Sensor.Channel c) {
        var table = card.bases().get(c.basis().ordinal());
        int phase = CompositionCard.PHASES.indexOf(c.phase());
        return switch (c.subject()) {
            case COMPOUND -> table.cells().get(card.compounds().indexOf(c.compound())).get(phase);
            case PHASE -> table.shares().get(phase);
            case WATER_CUT -> table.waterCut();
        };
    }
}
