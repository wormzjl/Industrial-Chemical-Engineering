package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.ComponentSearch;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** A feed's editable mixture or particle grades, in the same scrollable glass. */
record FeedGlass(SheetContext x, Flowsheet.Feed feed, Door.View view, boolean solids) implements Door.Glass {
    private static final int ROW = 22;
    private static final int HEADER = 22;

    private record Row(String name, String id, String first, String second, boolean secondEntry) {}

    private List<Row> rows() {
        if (solids) {
            var rows = new ArrayList<Row>();
            for (int i = 0; i < feed.solids().size(); i++) {
                var solid = feed.solids().get(i);
                rows.add(new Row(solid.material(), "solid/" + i, solid.micrometres(), Double.toString(solid.massFlow()), true));
            }
            return rows;
        }
        var composition = view.mixture.get(x.fluids(), feed);
        double[] fractions;
        try {
            fractions = composition.displayFractions();
        } catch (IllegalArgumentException invalid) {
            fractions = null;
        }
        var axis = x.fluids().axis();
        var rows = new ArrayList<Row>();
        for (int index : composition.rows()) {
            String id = axis.get(index);
            String share = fractions == null ? "—" : SheetUnits.number(1, fractions[index] * 100);
            rows.add(new Row(x.fluids().names().apply(id), "part/" + index, composition.get(index), share, false));
        }
        return rows;
    }

    private List<ComponentSearch.Option> choices() {
        var choices = new ArrayList<ComponentSearch.Option>();
        if (solids) {
            var names = solidMaterials(x);
            for (int i = 0; i < names.size(); i++)
                choices.add(new ComponentSearch.Option(i, names.get(i), names.get(i)));
        } else {
            var axis = x.fluids().axis();
            var composition = view.mixture.get(x.fluids(), feed);
            for (int i = 0; i < axis.size(); i++)
                if (!composition.contains(i))
                    choices.add(new ComponentSearch.Option(i, x.fluids().names().apply(axis.get(i)), axis.get(i)));
        }
        return choices;
    }

    static List<String> solidMaterials(SheetContext x) {
        return x.fluids().model().solids.materials().keySet().stream().sorted().toList();
    }

    private Rect layout(Rect box, int count) {
        var rows = new Rect(box.x() + 2, box.y() + HEADER + 12, box.w() - 4, Math.max(0, box.h() - HEADER - 12));
        view.glass.layout(rows, rows.right() - ScrollView.BAR, count * ROW);
        int gutter = view.glass.max() > 0 ? ScrollView.BAR + 2 : 0;
        return new Rect(rows.x(), rows.y(), rows.w() - gutter, rows.h());
    }

    private List<Rect> cells(Rect area, int y) {
        int width = area.w() / 4;
        int start = area.right() - 2 * width - 22;
        return List.of(new Rect(area.x(), y, start - area.x() - 3, 18),
                new Rect(start, y, width - 3, 18),
                new Rect(start + width, y, width - 3, 18),
                new Rect(area.right() - 19, y, 18, 18));
    }

    @Override public void draw(Canvas c, Skin skin, Rect box) {
        var rows = rows();
        var area = layout(box, rows.size());
        boolean mass = !solids && view.mixture.get(x.fluids(), feed).mass();
        var headers = solids
                ? List.of(x.text("door.material"), "µm", "kg/s")
                : List.of(x.text("door.component"), x.t().get("fluid.relative"), x.t().get(mass ? "fluid.mass_percent" : "fluid.mole_percent"));
        var titles = cells(area, box.y() + HEADER);
        for (int i = 0; i < headers.size(); i++) label(c, titles.get(i), headers.get(i), Palette.MUTED);
        c.clip(area);
        for (int i = 0; i < rows.size(); i++) {
            int y = area.y() + i * ROW - view.glass.offset();
            if (y < area.y() || y + ROW > area.bottom()) continue;
            var row = rows.get(i);
            var cells = cells(area, y);
            label(c, cells.getFirst(), row.name(), Palette.TEXT);
            if (!row.secondEntry()) label(c, cells.get(2), row.second(), Palette.ACCENT);
        }
        c.unclip();
        view.glass.drawBar(c, skin);
    }

    private static void label(Canvas canvas, Rect cell, String text, int colour) {
        canvas.text(canvas.measure().cut(text, cell.w()), cell.x(), cell.y() + 4, colour);
    }

    @Override public List<Door.Slot> slots(Rect box) {
        var rows = rows();
        var area = layout(box, rows.size());
        var slots = new ArrayList<Door.Slot>();
        if (!x.editor().locked()) {
            slots.add(Door.Slot.picker(solids ? "add_solid" : "add_part",
                    new Rect(box.x() + 2, box.y() + 2, box.w() - 4, 18),
                    x.text(solids ? "door.add_solid" : "door.add_component"), choices()));
        }
        for (int i = 0; i < rows.size(); i++) {
            int y = area.y() + i * ROW - view.glass.offset();
            if (y < area.y() || y + ROW > area.bottom()) continue;
            var row = rows.get(i);
            var cells = cells(area, y);
            slots.add(Door.Slot.entry(row.id(), cells.get(1), row.first(), null));
            if (row.secondEntry()) slots.add(Door.Slot.entry("rate/" + i, cells.get(2), row.second(), null));
            if (!x.editor().locked()) slots.add(Door.Slot.key("remove/" + row.id(), cells.get(3), "×", false));
        }
        return slots;
    }

    @Override public @Nullable String hint(Rect box, double mouseX, double mouseY) {
        int at = (int) (mouseY - box.y() - HEADER - 12) + view.glass.offset();
        var rows = rows();
        return view.glass.inside(mouseX, mouseY) && at >= 0 && at / ROW < rows.size() ? rows.get(at / ROW).name() : null;
    }

    @Override public ScrollView scroll() {
        return view.glass;
    }
}
