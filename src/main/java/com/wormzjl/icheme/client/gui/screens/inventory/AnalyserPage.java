package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.AnalyserColumns;
import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.instrument.CompositionCard;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * The Analyser page of a device screen (batch 2026-12-01-control-system, brief 12): the state the page keeps on the client
 * (the sensor shown, the selected cell, the display keys' basis, the draft of its four channels) and its glass. The rows
 * and the table are {@link AnalyserColumns}'; the device screen places the door and the keys. The draft follows the
 * sensor's applied channels until the player changes a slot, and again once Apply's reply came back for the draft sent.
 */
final class AnalyserPage {
    /** The glass's view: the card scrolls in it where it is taller. */
    final ScrollView glass = new ScrollView();
    private int sensor;
    private @Nullable AnalyserColumns.Pick pick;
    private Sensor.Basis basis = Sensor.Basis.VOLUME;
    private final Sensor.Channel[] draft = new Sensor.Channel[Sensor.CHANNELS];
    private @Nullable UUID draftOf;
    private long base;
    private boolean edited;
    private int version, sent = -1;
    private AnalyserColumns.@Nullable Card shown;
    private Rect box = new Rect(0, 0, 0, 0);

    /** Whether the device's last data shows a composition sensor's card. */
    static boolean shows(@Nullable FluidNetwork.MenuData data) {
        return data != null && data.analysers() != null && !data.analysers().isEmpty();
    }

    /** The card of the sensor shown, the draft following it where the player has not changed it; null where there is none. */
    @Nullable CompositionCard card(@Nullable FluidNetwork.MenuData data) {
        if (!shows(data)) return null;
        var cards = data.analysers();
        sensor = Math.min(sensor, cards.size() - 1);
        var card = cards.get(sensor);
        if (!edited || !card.instance().equals(draftOf)) {
            Arrays.fill(draft, null);
            for (int i = 0; i < card.channels().size(); i++) draft[i] = card.channels().get(i);
            draftOf = card.instance();
            base = card.revision();
            edited = false;
        }
        return card;
    }

    Sensor.Basis basis() {
        return basis;
    }

    /** The door's input: per slot its value now, and who reads and plots the channel applied there. */
    AnalyserColumns.Door door(FluidNetwork.MenuData data, CompositionCard card, boolean editor, boolean pending) {
        var reads = new ArrayList<Double>();
        var readBy = new ArrayList<List<String>>();
        var plotted = new ArrayList<List<String>>();
        for (int i = 0; i < Sensor.CHANNELS; i++) {
            reads.add(draft[i] == null ? null : value(data, card, draft[i]));
            readBy.add(i < card.readBy().size() ? card.readBy().get(i) : List.of());
            plotted.add(i < card.plottedOn().size() ? card.plottedOn().get(i) : List.of());
        }
        var ids = data.analysers().stream().map(c -> c.label().isEmpty() ? "?" : c.label()).toList();
        return new AnalyserColumns.Door(ids, sensor, Arrays.asList(draft), reads, readBy, plotted, pick, basis, editor, pending);
    }

    /**
     * A channel's value now: its reading where it is applied and has one (its last, with no flow), else the card's cell it
     * names (a draft's would-be reading, the same numbers); null where neither has it.
     */
    static @Nullable Double value(FluidNetwork.MenuData data, CompositionCard card, Sensor.Channel channel) {
        if (card.channels().contains(channel)) {
            var tag = channel.tag(card.instance());
            for (var r : data.sensors())
                if (r.instance().equals(tag) && r.availability() != Instrument.Availability.UNAVAILABLE) return r.value();
        }
        if (card.bases().isEmpty()) return null;
        var table = card.bases().get(channel.basis().ordinal());
        int phase = CompositionCard.PHASES.indexOf(channel.phase());
        return switch (channel.subject()) {
            case COMPOUND -> {
                int row = card.compounds().indexOf(channel.compound());
                yield row < 0 ? (card.availability().equals("UNAVAILABLE") ? null : 0.) : phase < 0 ? null : table.cells().get(row).get(phase);
            }
            case PHASE -> phase < 0 ? null : table.shares().get(phase);
            case WATER_CUT -> table.waterCut();
        };
    }

    /** The channels set on the sensor shown. */
    static int set(CompositionCard card) {
        return card.channels().size();
    }

    /** A key of the door or the footer; true where the screen rebuilds. */
    boolean act(String key) {
        int colon = key.indexOf(':');
        String what = colon < 0 ? key : key.substring(0, colon);
        String arg = colon < 0 ? "" : key.substring(colon + 1);
        switch (what) {
            case "sensor" -> {
                sensor = Integer.parseInt(arg);
                pick = null;
                edited = false;
                glass.reset();
            }
            case "use" -> {
                if (pick == null) return false;
                draft[Integer.parseInt(arg)] = pick.channel(basis);
                edited = true;
                version++;
            }
            case "clear" -> {
                draft[Integer.parseInt(arg)] = null;
                edited = true;
                version++;
            }
            case "basis" -> basis = Sensor.Basis.valueOf(arg);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** What Apply sends: the draft's channels in their slots' order, against the revision the draft started from. */
    List<Sensor.Channel> channels() {
        sent = version;
        return Arrays.stream(draft).filter(java.util.Objects::nonNull).toList();
    }

    long base() {
        return base;
    }

    /** Apply's reply came back: the draft follows the sensor again, unless the player changed it after sending. */
    void answered() {
        if (version == sent) edited = false;
    }

    /**
     * Draws the card on the glass's inside {@code inside}, scrolled, the selected cell ringed; returns the words of the cell
     * under the pointer ({@code x}, {@code y}), or null.
     */
    @Nullable String draw(Canvas c, Skin skin, Rect inside, @Nullable CompositionCard card, Function<String, String> names, Measure m,
                          HeatControlColumn.Texts t, int x, int y) {
        box = inside;
        var table = AnalyserColumns.card(card, basis, names, inside.w(), m, t);
        if (table.table().height() > inside.h()) table = AnalyserColumns.card(card, basis, names, inside.w() - ScrollView.BAR - 4, m, t);
        shown = table;
        glass.layout(inside, inside.right() - ScrollView.BAR, table.table().height());
        c.clip(inside);
        DcsColumns.draw(c, table.table(), new Rect(inside.x(), inside.y(), table.table().width(), inside.h()), glass.offset());
        var ring = AnalyserColumns.ring(table, card, pick);
        if (ring != null) c.outline(inside.x() + ring.x(), inside.y() + 2 - glass.offset() + ring.y() - 1, ring.w(), ring.h(), Palette.ACCENT);
        c.unclip();
        glass.drawBar(c, skin);
        var under = pickAt(card, x, y);
        return under == null ? null : AnalyserColumns.words(under.channel(basis), names, t);
    }

    private @Nullable AnalyserColumns.Pick pickAt(@Nullable CompositionCard card, double x, double y) {
        if (shown == null || !box.contains(x, y)) return null;
        return AnalyserColumns.pickAt(shown, card, (int) x - box.x(), (int) y - box.y() - 2 + glass.offset() + 1);
    }

    /** A press on the glass: its bar, else the cell under it, selected. True where it took the press. */
    boolean click(@Nullable CompositionCard card, double x, double y, int button) {
        if (glass.press(x, y, button)) return true;
        if (button != 0) return false;
        var at = pickAt(card, x, y);
        if (at == null) return false;
        pick = at;
        return true;
    }

    /** The page's rows for the door. */
    List<Column.Row> rows(FluidNetwork.MenuData data, CompositionCard card, boolean editor, boolean pending, Function<String, String> names,
                          HeatControlColumn.Texts t) {
        return AnalyserColumns.rows(door(data, card, editor, pending), names, t);
    }
}
