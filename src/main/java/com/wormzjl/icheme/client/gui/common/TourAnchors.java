package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Where a help tour's stop stands on a door (batch 2026-11-12-tutorial-system, P6), shared by every screen's anchor map:
 * a door row's widget by its slot key ({@code power:on}, {@code minimum}), a choice row by its action, or a function group by its plate
 * ({@code group:<plate key>}, the group whose plate reads that key's line; {@code group:<n>}, the n-th group from 1), in
 * the door's own coordinates before any scroll; and the scroll that shows it. No Minecraft class: the screens, the gates
 * and the render tool resolve the same anchors.
 */
public final class TourAnchors {
    private TourAnchors() {
    }

    /** {@code anchor} on the placed {@code columns}, or null where none of them holds it; {@code line} reads a plate key's text. */
    public static @Nullable Rect find(String anchor, List<Column> columns, Function<String, String> line) {
        if (anchor.startsWith("group:")) {
            String plate = anchor.substring(6);
            int n = plate.chars().allMatch(Character::isDigit) && !plate.isEmpty() ? Integer.parseInt(plate) : 0, seen = 0;
            String title = n > 0 ? null : line.apply(plate);
            for (var column : columns)
                for (var p : column.rows())
                    if (p.row() instanceof Column.Group g && (n > 0 ? ++seen == n : g.title().equals(title))) return p.rect();
            return null;
        }
        for (var column : columns)
            for (var p : column.rows()) {
                if (p.slots().containsKey(anchor)) return p.slots().get(anchor);
                if (p.row() instanceof Column.Choice choice && anchor.equals(choice.action())) return p.rect();
            }
        return null;
    }

    /** {@link #find} on one column. */
    public static @Nullable Rect find(String anchor, Column column, Function<String, String> line) {
        return find(anchor, List.of(column), line);
    }

    /**
     * The visible part of a door anchor. Revealing a group taller than the pane puts its heading at the top.
     */
    public static Rect reveal(ScrollView view, Rect r, boolean reveal) {
        var port = view.viewport();
        var on = view.onScreen(r);
        if (reveal) {
            if (r.h() >= port.h() || on.y() < port.y()) view.scrollTo(r.y() - port.y());
            else if (on.bottom() > port.bottom()) view.scrollTo(r.bottom() - port.bottom());
            on = view.onScreen(r);
        }
        int top = Math.max(on.y(), port.y()), bottom = Math.min(on.bottom(), port.bottom());
        return bottom > top ? new Rect(on.x(), top, on.w(), bottom - top) : on;
    }
}
