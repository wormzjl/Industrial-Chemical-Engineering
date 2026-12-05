package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.WallShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.*;

/**
 * A display wall's own facts (control system brief 20, section 4.4): the appended optional compound {@code wall} of a
 * console's {@link ControlFacts.Panel}, absent on every other panel. The record's position is the wall's origin, its lower
 * left panel seen from the front ({@link WallShapes}).
 * <ul>
 * <li>{@code facing}: the direction its screen faces, by name (a horizontal one);</li>
 * <li>{@code cols}, {@code rows}: its size in panels, {@link WallShapes#MIN_COLS} to {@link WallShapes#MAX_COLS} by
 * {@link WallShapes#MIN_ROWS} to {@link WallShapes#MAX_ROWS};</li>
 * <li>{@code layout}: by name;</li>
 * <li>{@code title}: at most {@link #TITLE} characters, empty by default;</li>
 * <li>{@code readings}: at most {@link #READINGS} distinct reading ids in the order chosen, written only when not empty;</li>
 * <li>{@code view}: absent for "Fit all", else four ints, the framed rectangle of the sheet in design px (x, y, width,
 * height);</li>
 * <li>{@code source}: the explicit DCS terminal UUID, absent until selected at a terminal.</li>
 * </ul>
 */
public record WallFacts(Direction facing, int cols, int rows, Layout layout, String title, List<UUID> readings, View view,
                        @org.jetbrains.annotations.Nullable UUID source) {
    /** The layouts (owner, 2026-12-03: "A, others selectable"; A the default). */
    public enum Layout { SHEET_READINGS, SHEET_CALLOUTS, PANES }

    /** A framed part of the sheet, design px. */
    public record View(int x, int y, int width, int height) {
        public View {
            if (width <= 0 || height <= 0 || width > ControlFacts.Panel.REACH || height > ControlFacts.Panel.REACH
                    || x < -ControlFacts.Panel.REACH || x > ControlFacts.Panel.REACH || y < -ControlFacts.Panel.REACH || y > ControlFacts.Panel.REACH)
                throw new IllegalArgumentException("Invalid wall view");
        }
    }

    public static final int TITLE = 32, READINGS = 8;
    private static final Set<String> FIELDS = Set.of("facing", "cols", "rows", "layout", "title");

    public WallFacts {
        Objects.requireNonNull(facing);
        Objects.requireNonNull(layout);
        Objects.requireNonNull(title);
        readings = readings == null ? List.of() : List.copyOf(readings);
        if (facing.getAxis() == Direction.Axis.Y
                || cols < WallShapes.MIN_COLS || cols > WallShapes.MAX_COLS || rows < WallShapes.MIN_ROWS || rows > WallShapes.MAX_ROWS
                || title.length() > TITLE
                || readings.size() > READINGS || new HashSet<>(readings).size() != readings.size())
            throw new IllegalArgumentException("Invalid display wall");
    }

    public WallFacts(Direction facing, int cols, int rows, Layout layout, String title, List<UUID> readings, View view) {
        this(facing, cols, rows, layout, title, readings, view, null);
    }

    public WallFacts linked(@org.jetbrains.annotations.Nullable UUID terminal) {
        return new WallFacts(facing, cols, rows, layout, title, readings, view, terminal);
    }

    /** A new wall's facts: its shape, the default layout, no title, no reading, the whole sheet. */
    public static WallFacts of(Direction facing, int cols, int rows) {
        return new WallFacts(facing, cols, rows, Layout.SHEET_READINGS, "", List.of(), null);
    }

    /** These facts with the shape {@code cols} by {@code rows}. */
    public WallFacts shaped(int cols, int rows) {
        return new WallFacts(facing, cols, rows, layout, title, readings, view, source);
    }

    /** These facts with the operator's settings: layout, title, readings and view. */
    public WallFacts set(Layout nextLayout, String nextTitle, List<UUID> nextReadings, View nextView) {
        return new WallFacts(facing, cols, rows, nextLayout, nextTitle, nextReadings, nextView, source);
    }

    /** The wall's rectangle with its origin at {@code origin}. */
    public WallShapes.Rect rect(BlockPos origin) {
        return new WallShapes.Rect(facing.get2DDataValue(), origin.getX(), origin.getY(), origin.getZ(), cols, rows);
    }

    public CompoundTag save() {
        var t = new CompoundTag();
        t.putString("facing", facing.name());
        t.putInt("cols", cols);
        t.putInt("rows", rows);
        t.putString("layout", layout.name());
        t.putString("title", title);
        if (!readings.isEmpty()) {
            var list = new ListTag();
            for (var r : readings) list.add(NbtUtils.createUUID(r));
            t.put("readings", list);
        }
        if (view != null) t.putIntArray("view", new int[] {view.x(), view.y(), view.width(), view.height()});
        if (source != null) t.putUUID("source", source);
        return t;
    }

    /** Reads a saved wall, including walls created before terminals could be linked. */
    public static WallFacts load(CompoundTag t) {
        var keys = new HashSet<>(t.getAllKeys());
        keys.remove("readings");
        keys.remove("view");
        keys.remove("source");
        if (!keys.equals(FIELDS) || !t.contains("facing", Tag.TAG_STRING) || !t.contains("cols", Tag.TAG_INT) || !t.contains("rows", Tag.TAG_INT)
                || !t.contains("layout", Tag.TAG_STRING) || !t.contains("title", Tag.TAG_STRING)
                || t.contains("source") && !t.hasUUID("source")
                || t.contains("readings") && !t.contains("readings", Tag.TAG_LIST)
                || t.contains("view") && (!t.contains("view", Tag.TAG_INT_ARRAY) || t.getIntArray("view").length != 4))
            throw new IllegalArgumentException("Damaged display wall facts");
        Direction facing;
        Layout layout;
        try {
            // Enums are saved by name: the constant's name, as save writes it.
            facing = Direction.valueOf(t.getString("facing"));
            layout = Layout.valueOf(t.getString("layout"));
        } catch (IllegalArgumentException unknown) {
            throw new IllegalArgumentException("Damaged display wall facts");
        }
        if (facing.getAxis().isVertical()) throw new IllegalArgumentException("Damaged display wall facts");
        var readings = new ArrayList<UUID>();
        if (t.contains("readings")) {
            // Saved only where not empty: an empty or mistyped list (read as empty) is damage.
            var list = t.getList("readings", Tag.TAG_INT_ARRAY);
            if (list.isEmpty()) throw new IllegalArgumentException("Damaged display wall facts");
            for (var entry : list) {
                if (!(entry instanceof IntArrayTag ints) || ints.size() != 4) throw new IllegalArgumentException("Damaged display wall facts");
                readings.add(NbtUtils.loadUUID(entry));
            }
        }
        View view = null;
        if (t.contains("view")) {
            var v = t.getIntArray("view");
            view = new View(v[0], v[1], v[2], v[3]);
        }
        return new WallFacts(facing, t.getInt("cols"), t.getInt("rows"), layout, t.getString("title"), readings, view,
                t.hasUUID("source") ? t.getUUID("source") : null);
    }
}
