package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/** A composition sample's display model, shared by equipment readouts and offline renders. */
public record CompositionCard<K, P>(@Nullable K key, Header header, List<Phase<P>> phases, @Nullable P selectedPhase,
                                    String phaseNotice, Copy copy, CompositionTable table, List<CompositionTable> extraTables) {
    private static final int INSET = 6, STATE_GAP = 8, TAB_GAP = 3, PHASE_INSET = 6;
    private static final int FRAME = 0xff506571, HEADER = 0x23ffffff, GLASS = 0x08ffffff;
    private static final int WHOLE_SELECTED = 0xff34434d, PHASE_GLASS = 0xff111e22, PHASE_FRAME = 0xff355557;
    private static final int COMPACT_WIDTH = 200;

    public CompositionCard {
        phases = List.copyOf(phases);
        extraTables = List.copyOf(extraTables);
    }

    /** Values and optional reference text are formatted by the source. A negative colour hides the mark. */
    public record Header(String name, String quantity, String temperature, String pressure, String reference, int rgb, String hint) {
    }

    /** The same sample with its ambient inventory pressure omitted from the heading. */
    public CompositionCard<K, P> withoutPressure() {
        var state = new Header(header.name(), header.quantity(), header.temperature(), "", header.reference(),
                header.rgb(), header.hint());
        return new CompositionCard<>(key, state, phases, selectedPhase, phaseNotice, copy, table, extraTables);
    }

    public CompositionCard<K, P> withHeaderColour(int colour) {
        var title = new Header(header.name(), header.quantity(), header.temperature(), header.pressure(), header.reference(), colour & 0x00ffffff, header.hint());
        return new CompositionCard<>(key, title, phases, selectedPhase, phaseNotice, copy, table, extraTables);
    }

    public CompositionCard<K, P> withHeaderHint(String hint) {
        var title = new Header(header.name(), header.quantity(), header.temperature(), header.pressure(), header.reference(), header.rgb(), hint);
        return new CompositionCard<>(key, title, phases, selectedPhase, phaseNotice, copy, table, extraTables);
    }

    /**
     * The same sample with the whole stream's Contents under its other tables ({@link ContentsTable#table}; null: none),
     * folded under its heading (owner, 2026-12-01: "tags display should be collapsed as default"), and each component row's
     * hover from {@code hint} by component id (a carrier's own tags; null or "" for none).
     */
    public CompositionCard<K, P> withContents(@Nullable CompositionTable contents, java.util.function.Function<String, String> hint) {
        return withContents(contents, hint, false);
    }

    /** {@link #withContents(CompositionTable, java.util.function.Function)} with its Contents open where the player opened them. */
    public CompositionCard<K, P> withContents(@Nullable CompositionTable contents, java.util.function.Function<String, String> hint,
                                              boolean open) {
        var extras = new ArrayList<>(extraTables);
        if (contents != null) extras.add(contents.folding(open));
        return new CompositionCard<>(key, header, phases, selectedPhase, phaseNotice, copy, table.withComponentHints(hint), extras);
    }

    /** A null phase identifies the whole sample. The order of this list is the displayed order. */
    public record Phase<P>(@Nullable P phase, String name, String percentage, String hint, boolean available) {
        String inlineLabel() {
            return percentage.isEmpty() ? name : name + "  " + percentage;
        }
    }

    public record Copy(String label, String hint, boolean available) {
    }

    /**
     * A control in content coordinates. Copy and phase actions use the identifiers supplied by the caller; {@code fold} opens
     * or closes the card's Contents.
     */
    public record Action<K, P>(@Nullable K key, @Nullable P phase, boolean copy, boolean active, Rect slot, String hint, boolean fold) {
        public Action(@Nullable K key, @Nullable P phase, boolean copy, boolean active, Rect slot, String hint) {
            this(key, phase, copy, active, slot, hint, false);
        }
    }

    /** Percentage number for a phase share. The caller supplies the suffix or a localized hint. */
    public static String phasePercentage(double fraction) {
        if (!Double.isFinite(fraction)) return "";
        double percent = 100 * fraction;
        return percent > 0 && percent < .05 ? "<0.1" : CompositionTable.fixed(percent, percent == Math.rint(percent) ? 0 : 1);
    }

    /** Narrow cards favor single-line phase controls and wrap individual controls when needed. */
    public static boolean compactFor(int width) {
        return width < COMPACT_WIDTH;
    }

    public static <K, P> Layout<K, P> layout(List<CompositionCard<K, P>> cards, int width, Measure m) {
        return layout(cards, width, m, compactFor(width));
    }

    /** A short viewport can request compact controls even if the card spans a wide pane. */
    public static <K, P> Layout<K, P> layout(List<CompositionCard<K, P>> cards, int width, Measure m, boolean compact) {
        var placed = new ArrayList<PlacedCard<K, P>>(cards.size());
        var headers = HeaderWidths.measure(cards, width, m);
        int y = 1;
        for (var card : cards) {
            var band = placeHeader(card, y, width, headers, m, compact);
            var table = card.table().place(width - 2 * band.tableInset(), m);
            int bodyHeight = band.height() + table.height() + 4;
            int height = bodyHeight;
            // The frame closes round the sample's other tables too: its solids, its Contents (owner, 2026-12-31).
            var extraTables = new ArrayList<CompositionTable.Placed>(card.extraTables().size());
            for (var extra : card.extraTables()) {
                var layout = extra.place(width - 2 * INSET, m);
                extraTables.add(layout);
                height += CompositionTable.GAP + layout.height();
            }
            if (!extraTables.isEmpty()) height += 2;
            placed.add(new PlacedCard<>(y, bodyHeight, height, band, table, List.copyOf(extraTables)));
            y += height + CompositionTable.GAP;
        }
        return new Layout<>(List.copyOf(placed), cards.isEmpty() ? 0 : y - CompositionTable.GAP + 2);
    }

    /** {@code bodyHeight}: the header, the phases and the composition; {@code height}: the frame, round the other tables too. */
    private record PlacedCard<K, P>(int y, int bodyHeight, int height, Band<K, P> band,
                                     CompositionTable.Placed table, List<CompositionTable.Placed> extraTables) {
    }

    public static final class Layout<K, P> {
        private final List<PlacedCard<K, P>> cards;
        private final int height;

        private Layout(List<PlacedCard<K, P>> cards, int height) {
            this.cards = cards;
            this.height = height;
        }

        public int height() {
            return height;
        }

        /** Every placed table, each card's own then its extra tables, in order: the gates' view. */
        List<CompositionTable.Placed> tables() {
            var out = new ArrayList<CompositionTable.Placed>();
            for (var card : cards) {
                out.add(card.table());
                out.addAll(card.extraTables());
            }
            return out;
        }

        public @Nullable String headerHint(int contentY) {
            for (var card : cards) {
                var band = card.band();
                if (contentY >= card.y() && contentY <= card.y() + band.titleHeight())
                    return band.hint().isEmpty() ? null : band.hint();
            }
            return null;
        }

        /**
         * The hover of the table row under ({@code x}, {@code y}): a component row's carrier tags, a Contents row's meaning;
         * null over anything else.
         */
        public @Nullable String rowHint(Rect viewport, int offset, double x, double y) {
            if (!viewport.contains(x, y)) return null;
            int contentY = (int) Math.floor(y - viewport.y() + offset);
            for (var card : cards) {
                if (contentY < card.y()) break;
                if (contentY >= card.y() + card.height()) continue;
                int top = card.y() + card.band().height();
                if (contentY < card.y() + card.bodyHeight()) return contentY < top ? null : card.table().hintAt(contentY - top);
                top = card.y() + card.bodyHeight();
                for (var extra : card.extraTables()) {
                    top += CompositionTable.GAP;
                    if (contentY < top + extra.height()) return contentY < top - 2 ? null : extra.hintAt(contentY - top);
                    top += extra.height();
                }
                return null;
            }
            return null;
        }

        /** Includes disabled controls so the caller can still show their hints; a folding table's heading opens or closes it. */
        public @Nullable Action<K, P> actionAt(Rect viewport, int offset, double x, double y) {
            if (!viewport.contains(x, y)) return null;
            double contentY = y - viewport.y() + offset;
            for (var card : cards) {
                if (contentY < card.y()) break;
                if (contentY < card.y() + card.bodyHeight())
                    return card.band().actionAt(x - viewport.x(), contentY);
                int top = card.y() + card.bodyHeight();
                for (var extra : card.extraTables()) {
                    top += CompositionTable.GAP;
                    if (extra.mark() != CompositionTable.Mark.NONE && contentY >= top - 2 && contentY < top - 2 + extra.headingHeight())
                        return new Action<>(card.band().copy().key(), null, false, true,
                                new Rect(INSET, top - 2, viewport.w() - 2 * INSET, extra.headingHeight()), "", true);
                    top += extra.height();
                }
            }
            return null;
        }

        /** Scroll to the card header when the player picks a sample elsewhere on the panel. */
        public int headerOffset(K key, int viewportHeight) {
            int max = Math.max(0, height - viewportHeight);
            for (var card : cards)
                if (Objects.equals(card.band().copy().key(), key)) return Math.min(card.y() - 1, max);
            return 0;
        }

        /** The smallest scroll change that shows the selected table heading and first component. */
        public int revealOffset(@Nullable K key, int offset, int viewportHeight) {
            int max = Math.max(0, height - viewportHeight);
            int current = Math.clamp(offset, 0, max);
            for (var card : cards) {
                var band = card.band();
                if (!Objects.equals(band.copy().key(), key)) continue;
                int top = card.y() + band.height();
                int room = card.table().firstEntryVisibleHeight(viewportHeight);
                int target = Math.max(current, top + room - viewportHeight);
                return Math.clamp(Math.min(top, target), 0, max);
            }
            return current;
        }

        public void draw(Canvas c, Rect viewport, int offset, Measure m, Skin skin, @Nullable Action<K, P> hovered) {
            for (var card : cards) {
                int y = viewport.y() + card.y() - offset;
                if (y >= viewport.bottom()) break;
                if (y + card.height() <= viewport.y()) continue;
                var band = card.band();
                band.draw(c, skin, viewport, y, card.bodyHeight(), card.height(), offset, m, hovered);
                int inset = band.tableInset();
                var tableBox = new Rect(viewport.x() + inset, viewport.y(), viewport.w() - 2 * inset, viewport.h());
                card.table().draw(c, tableBox, y + band.height(), m, band.phaseInset());
                y += card.bodyHeight();
                var extraBox = new Rect(viewport.x() + INSET, viewport.y(), viewport.w() - 2 * INSET, viewport.h());
                for (var extra : card.extraTables()) {
                    c.hLine(viewport.x() + 1, viewport.right() - 2, y + 1, FRAME);
                    y += CompositionTable.GAP;
                    extra.draw(c, extraBox, y, m, false);
                    y += extra.height();
                }
            }
        }
    }

    private record TextAt(String text, int x, int y, int colour) {
    }

    private record PhaseTab<K, P>(Action<K, P> action, boolean selected, List<String> labels, String percentage, boolean inline) {
        void draw(Canvas c, Rect rect, Measure m, boolean hovered) {
            boolean phase = action.phase() != null;
            int fill = selected ? (phase ? Palette.TEAL_FILL : WHOLE_SELECTED) : Palette.BG;
            int edge = selected && phase ? Palette.TEAL : selected || hovered && action.active() ? Palette.MUTED : Palette.LINE;
            c.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), fill);
            c.outline(rect.x(), rect.y(), rect.w(), rect.h(), edge);
            int labelTone = selected ? Palette.TEXT : Palette.MUTED;
            int valueTone = action.active() || selected ? Palette.ACCENT : Palette.MUTED;
            if (inline) {
                String label = labels.getFirst() + "  ";
                int width = m.width(label) + m.width(percentage);
                int x = rect.x() + (rect.w() - width) / 2, y = rect.y() + (rect.h() - m.height()) / 2 + 1;
                c.text(labels.getFirst(), x, y, labelTone);
                c.text(percentage, x + m.width(label), y, valueTone);
                return;
            }
            int lineCount = labels.size() + (percentage.isEmpty() ? 0 : 1);
            int y = rect.y() + (rect.h() - lineCount * m.height()) / 2 + 1;
            for (String label : labels) {
                c.text(label, rect.x() + (rect.w() - m.width(label)) / 2, y, labelTone);
                y += m.height();
            }
            if (!percentage.isEmpty())
                c.text(percentage, rect.x() + (rect.w() - m.width(percentage)) / 2, y, valueTone);
        }
    }

    private record Band<K, P>(int titleHeight, int height, int rgb, List<TextAt> captions, Action<K, P> copy,
                              String copyLabel, List<PhaseTab<K, P>> tabs, boolean phaseInset, String hint) {
        int tableInset() {
            return INSET + (phaseInset ? PHASE_INSET : 0);
        }

        @Nullable Action<K, P> actionAt(double x, double y) {
            if (copy.slot().contains(x, y)) return copy;
            for (var tab : tabs)
                if (tab.action().slot().contains(x, y)) return tab.action();
            return null;
        }

        void draw(Canvas c, Skin skin, Rect box, int y, int bodyHeight, int frameHeight, int offset, Measure m,
                  @Nullable Action<K, P> hovered) {
            int x = box.x(), originY = box.y() - offset;
            c.fill(x + 1, y + 1, box.right() - 1, y + frameHeight - 1, GLASS);
            c.fill(x + 1, y + 1, box.right() - 1, y + titleHeight, HEADER);
            c.outline(x, y, box.w(), frameHeight, FRAME);
            c.hLine(x + 1, box.right() - 2, y + titleHeight, FRAME);
            if (rgb >= 0) {
                int markY = y + captions.getFirst().y() + 2;
                c.fill(x + INSET, markY, x + INSET + 5, markY + 5, 0xff000000 | rgb);
            }
            if (phaseInset) {
                int left = x + INSET, right = box.right() - INSET;
                int top = y + height - 3, bottom = y + bodyHeight - 3;
                c.fill(left, top, right, bottom, PHASE_GLASS);
                c.outline(left, top, right - left, bottom - top, PHASE_FRAME);
                c.fill(left, top, left + 2, bottom, Palette.TEAL);
            }
            for (var caption : captions) {
                int top = y + caption.y();
                if (top + m.height() > box.y() && top < box.bottom())
                    c.text(caption.text(), x + caption.x(), top, caption.colour());
            }
            var copyRect = copy.slot().moved(x, originY);
            if (copyRect.overlaps(box))
                skin.button(c, copyRect, copyLabel, copy.active() ? Skin.Press.REST : Skin.Press.OFF, copy.equals(hovered));
            for (var tab : tabs) {
                var rect = tab.action().slot().moved(x, originY);
                if (rect.overlaps(box)) tab.draw(c, rect, m, tab.action().equals(hovered));
            }
        }
    }

    private record HeaderWidths(int referenceWidth, int quantityWidth, int temperatureWidth, int pressureWidth,
                                int copyWidth, int summaryRight, boolean stacked) {
        static HeaderWidths measure(List<? extends CompositionCard<?, ?>> cards, int width, Measure m) {
            int reference = 0, quantity = 0, temperature = 0, pressure = 0, copy = 42, name = 0;
            for (var card : cards) {
                var header = card.header();
                reference = Math.max(reference, m.width(header.reference()));
                quantity = Math.max(quantity, m.width(header.quantity()));
                temperature = Math.max(temperature, m.width(header.temperature()));
                pressure = Math.max(pressure, m.width(header.pressure()));
                copy = Math.max(copy, m.width(card.copy().label()) + 12);
                name = Math.max(name, m.width(header.name()) + (header.rgb() < 0 ? 0 : 9));
            }
            int summaryWidth = quantity + temperature + pressure
                    + (temperature > 0 ? STATE_GAP : 0) + (pressure > 0 ? STATE_GAP : 0)
                    + (reference > 0 ? reference + STATE_GAP : 0);
            int end = width - INSET;
            int minSummaryRight = INSET + name + STATE_GAP + summaryWidth;
            int maxSummaryRight = end - copy - STATE_GAP;
            boolean stacked = minSummaryRight > maxSummaryRight;
            int centeredRight = (width + summaryWidth) / 2;
            int summaryRight = stacked ? Math.min(centeredRight, end)
                    : Math.clamp(centeredRight, minSummaryRight, maxSummaryRight);
            return new HeaderWidths(reference, quantity, temperature, pressure, copy, summaryRight, stacked);
        }
    }

    private static <K, P> Band<K, P> placeHeader(CompositionCard<K, P> card, int y, int width, HeaderWidths sizes,
                                                    Measure m, boolean compact) {
        var header = card.header();
        var captions = new ArrayList<TextAt>();
        int end = width - INSET;
        int nameX = INSET + (header.rgb() < 0 ? 0 : 9);
        int titleY = compact ? 3 : 5, pitch = m.height() + 2;
        int copyX = end - sizes.copyWidth();
        int stateRight = sizes.summaryRight();
        int temperatureRight = stateRight - sizes.pressureWidth() - (sizes.pressureWidth() > 0 ? STATE_GAP : 0);
        int quantityRight = temperatureRight - sizes.temperatureWidth() - (sizes.temperatureWidth() > 0 ? STATE_GAP : 0);
        int referenceRight = quantityRight - sizes.quantityWidth() - STATE_GAP;
        int stateLeft = sizes.referenceWidth() > 0 ? referenceRight - sizes.referenceWidth()
                : quantityRight - sizes.quantityWidth();
        int nameRight = (sizes.stacked() ? copyX : stateLeft) - STATE_GAP;
        var names = m.wrap(header.name(), nameRight - nameX);
        for (int row = 0; row < names.size(); row++)
            captions.add(new TextAt(names.get(row), nameX, titleY + row * pitch, Palette.TEXT));
        int copyHeight = compact ? 13 : 16;
        // The readings under the name start below the Copy key, which stands at the name's right.
        int quantityY = sizes.stacked() ? Math.max(titleY + pitch * names.size(), 1 + copyHeight + 1) : titleY;
        int temperatureY = quantityY;
        if (stateLeft < INSET) {
            quantityRight = end;
            referenceRight = quantityRight - sizes.quantityWidth() - STATE_GAP;
            if (!header.temperature().isEmpty() || !header.pressure().isEmpty()) temperatureY += pitch;
        }
        int pressureY = temperatureY;
        if (!header.temperature().isEmpty() && temperatureRight - m.width(header.temperature()) < INSET) {
            temperatureRight = end;
            if (!header.pressure().isEmpty()) pressureY += pitch;
        }
        captions.add(new TextAt(header.quantity(), quantityRight - m.width(header.quantity()), quantityY,
                header.quantity().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!header.temperature().isEmpty())
            captions.add(new TextAt(header.temperature(), temperatureRight - m.width(header.temperature()), temperatureY,
                    header.temperature().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!header.pressure().isEmpty())
            captions.add(new TextAt(header.pressure(), stateRight - m.width(header.pressure()), pressureY,
                    header.pressure().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!header.reference().isEmpty())
            captions.add(new TextAt(header.reference(), referenceRight - m.width(header.reference()), quantityY, Palette.MUTED));
        int titleHeight = Math.max(compact ? 15 : 19, pressureY + m.height() + 2);
        var copy = new Action<K, P>(card.key(), null, true, card.copy().available(),
                new Rect(copyX, y + 1, sizes.copyWidth(), copyHeight), card.copy().hint());
        int divider = y + titleHeight;
        var tabs = placePhases(card, y, divider + 1 + TAB_GAP, end, m, compact, captions);
        // Leave the same breathing room above both the full-width table and the phase inset.
        int tableTop = tabs.isEmpty() ? divider + (compact ? 1 : 3) : tabs.getLast().action().slot().bottom() + 1;
        for (var caption : captions) tableTop = Math.max(tableTop, y + caption.y() + m.height());
        return new Band<>(titleHeight, tableTop - y + 3, header.rgb(), List.copyOf(captions), copy,
                card.copy().label(), tabs, card.selectedPhase() != null, header.hint());
    }

    private static <K, P> List<PhaseTab<K, P>> placePhases(CompositionCard<K, P> card, int y, int top, int end,
                                                          Measure m, boolean compact, List<TextAt> captions) {
        var phases = card.phases();
        if (phases.isEmpty()) return List.of();
        int available = end - INSET;
        int[] widths = phases.stream().mapToInt(phase -> Math.min(available, Math.max(40, 8 + (compact
                ? m.width(phase.inlineLabel()) : Math.max(m.width(phase.name()), m.width(phase.percentage())))))).toArray();
        String unavailable = card.phaseNotice();
        int noteWidth = unavailable.isEmpty() ? 0 : m.width(unavailable) + STATE_GAP;
        var tabs = new ArrayList<PhaseTab<K, P>>(phases.size());
        for (int from = 0; from < phases.size();) {
            int to = from + 1, used = widths[from];
            while (to < phases.size() && used + TAB_GAP + widths[to] <= available) used += TAB_GAP + widths[to++];
            boolean inlineNote = noteWidth > 0 && used + noteWidth <= available;
            int spare = available - used - (inlineNote ? noteWidth : 0);
            // Whole stream remains a compact tab if it is the only position available.
            if (phases.size() == 1) spare = 0;
            int rowHeight = compact ? 14 : 20;
            var labels = new ArrayList<List<String>>(to - from);
            for (int i = from; i < to; i++) {
                widths[i] += spare / (to - i);
                spare -= spare / (to - i);
                var phase = phases.get(i);
                var lines = m.wrap(phase.name(), widths[i] - 8);
                labels.add(lines);
                int lineCount = lines.size() + (!phase.percentage().isEmpty() && !inline(phase, widths[i], m, compact) ? 1 : 0);
                rowHeight = Math.max(rowHeight, lineCount * m.height() + 2);
            }
            int x = INSET;
            for (int i = from; i < to; i++) {
                var phase = phases.get(i);
                boolean selected = Objects.equals(phase.phase(), card.selectedPhase());
                var action = new Action<K, P>(card.key(), phase.phase(), false, phase.available() && !selected,
                        new Rect(x, top, widths[i], rowHeight), phase.hint());
                tabs.add(new PhaseTab<>(action, selected, labels.get(i - from), phase.percentage(), inline(phase, widths[i], m, compact)));
                x += widths[i] + TAB_GAP;
            }
            if (inlineNote) {
                captions.add(new TextAt(unavailable, x + STATE_GAP - TAB_GAP,
                        top - y + (rowHeight - m.height()) / 2 + 1, Palette.MUTED));
            } else if (noteWidth > 0) {
                int lineY = top - y + rowHeight + 2;
                for (var line : m.wrap(unavailable, available)) {
                    captions.add(new TextAt(line, INSET, lineY, Palette.MUTED));
                    lineY += m.height();
                }
            }
            top += rowHeight + TAB_GAP;
            from = to;
        }
        return List.copyOf(tabs);
    }

    private static boolean inline(Phase<?> phase, int width, Measure m, boolean compact) {
        return compact && !phase.percentage().isEmpty() && m.width(phase.inlineLabel()) <= width - 8;
    }
}
