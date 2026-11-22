package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.flowsheet.SheetReactions;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * A reacting unit's Reactions group on its Design tab (batch 2026-11-16-solute-reaction-system, WP8e, the owner's pick 4A):
 * from its last run's readings, the free water's pH, the residence time (the sump's on a column; "no size" where a heat side
 * had none), and each record's conversion by its English line, a record a sheet holds back ({@link SheetReactions#heldBack})
 * "not on a sheet". An exchanger's readings carry their side ({@code tube/}, {@code shell/}), named before each line.
 * Minecraft-free.
 */
public final class ReactionRows {
    private static final String KEY = "flowsheet.door.reaction.";
    private static final List<String> SIDES = List.of("", "tube/", "shell/");

    private ReactionRows() {
    }

    /**
     * The group's rows from {@code readings} ({@code Report.readings}), in the order pH, then per side its residence and its
     * records' conversions; empty where the unit read none of them.
     *
     * @param heldBack the ids of the records a sheet holds back at the unit's site
     * @param column   a column's sump (its residence reads "Sump residence")
     */
    public static List<Column.Row> rows(Map<String, Double> readings, Set<String> heldBack, boolean column, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        Double ph = readings.get(SheetTags.PH);
        if (ph != null && Double.isFinite(ph)) rows.add(Door.meter(t.get(KEY + "ph"), SheetUnits.number(2, ph), ""));
        for (var side : SIDES) {
            String named = side.isEmpty() ? "" : t.get(KEY + side.substring(0, side.length() - 1)) + ": ";
            Double tau = readings.get(side + SheetReactions.RESIDENCE);
            if (tau != null && Double.isFinite(tau)) rows.add(Door.meter(named + t.get(KEY + (column ? "sump" : "residence")), SheetUnits.number(0, tau), "s"));
            if (readings.containsKey(side + SheetReactions.NO_RESIDENCE)) rows.add(new Column.Paragraph(named + t.get(KEY + "no_size"), Palette.MUTED));
            // The records that ran, then those held back, each by id: the same order on every run.
            var ids = new java.util.TreeSet<String>();
            for (var key : readings.keySet()) {
                if (!key.startsWith(side + SheetReactions.CONVERSION)) continue;
                String id = key.substring(side.length() + SheetReactions.CONVERSION.length());
                if (!id.contains("/")) ids.add(id);
            }
            for (var id : ids)
                if (!heldBack.contains(id)) rows.add(Door.meter(named + t.get("assembly.operation.reaction." + id), SheetUnits.number(1, 100 * readings.get(side + SheetReactions.CONVERSION + id)), "%"));
            for (var id : ids)
                if (heldBack.contains(id)) rows.add(new Column.Paragraph(t.get(KEY + "held", named + t.get("assembly.operation.reaction." + id)), Palette.MUTED));
        }
        return rows;
    }

    /** Unit {@code id}'s Reactions group from the last run, or null where it read nothing of it (no run, no record, no pH). */
    static Column.@Nullable Row group(SheetContext x, String id, boolean column) {
        var results = x.state().shown(id);
        if (results == null) return null;
        var catalog = x.fluids().model().catalog();
        var site = column ? com.wormzjl.icheme.science.reaction.Reaction.Site.COLUMN_BOTTOM : com.wormzjl.icheme.science.reaction.Reaction.Site.HEAT_SIDE;
        var held = new java.util.HashSet<String>();
        for (var r : SheetReactions.heldBack(catalog, site)) held.add(r.id());
        var rows = rows(results.readings(id), held, column, x.t());
        return rows.isEmpty() ? null : Door.group(x.text("door.group.reactions"), rows.toArray(Column.Row[]::new));
    }
}
