package com.wormzjl.icheme.client.gui.control;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A console's Flowsheet view by panel id, for the session (batch 2026-12-01-control-system, brief 14, 6.3): its tab, zoom, offsets
 * and pick, so it opens as it was left; at most {@link #MAX}, the oldest used dropped. Nothing is saved.
 */
public final class ConsoleViews {
    public static final int MAX = 8;

    /** What a console keeps: its tab's name, its view's zoom and offsets, and its pick (null for none). */
    public record Kept(String tab, double zoom, double x, double y, PlantOverlay.@Nullable Pick pick) {}

    private static final Map<UUID, Kept> KEPT = new LinkedHashMap<>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Kept> eldest) {
            return size() > MAX;
        }
    };

    private ConsoleViews() {}

    public static void keep(UUID panel, Kept kept) {
        KEPT.put(panel, kept);
    }

    public static @Nullable Kept kept(UUID panel) {
        return KEPT.get(panel);
    }

    static int size() {
        return KEPT.size();
    }

    static void clear() {
        KEPT.clear();
    }
}
