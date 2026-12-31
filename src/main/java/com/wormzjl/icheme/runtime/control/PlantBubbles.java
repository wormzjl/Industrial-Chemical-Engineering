package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Block;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * The instruments and controllers on a console's plant sheet (batch 2026-12-01-control-system, brief 13 sections 5.3 and 7a): one
 * round bubble for each installed sensor of a drawn host, one square bubble for each controller the console lists, each with its
 * anchor (a tile, a column's slot or two, or a stream's middle) and a controller's dashed signal lines (from the bubbles it reads,
 * to its output hosts' tiles). Where a bubble stands is the client's ({@code PlantOverlay}); its value rides the view's
 * {@code bubbles}. No Minecraft class but NBT.
 */
public final class PlantBubbles {
    private PlantBubbles() {}

    public static final int MAX = 256;
    /** A program's letters. */
    public static final String PROGRAM = "XC";

    /**
     * Where a bubble belongs: a tile's id, or a stream's id (at its middle), and on a column one slot ({@code "part:index"}) or two
     * (between them); "" where none.
     */
    public record Anchor(String tile, String stream, String slot, String slot2) {
        public static final Anchor NONE = new Anchor("", "", "", "");

        public boolean none() {
            return tile.isEmpty() && stream.isEmpty();
        }
    }

    /**
     * A bubble: its ID (an instrument's tag ID, a controller's ID), its key (the instrument's reading or the controller's panel, as
     * text), whether it is a controller, its letters (two from an instrument's ID; a loop's reading's first letter then IC; a
     * program XC), its name, its anchor; a controller's reads (the keys of the instrument bubbles it reads) and outputs (its output
     * hosts' anchors).
     */
    public record Bubble(String id, String key, boolean controller, String letters, String name, Anchor at, List<String> reads, List<Anchor> outputs) {
        public Bubble {
            Objects.requireNonNull(id);
            Objects.requireNonNull(key);
            reads = List.copyOf(reads);
            outputs = List.copyOf(outputs);
        }
    }

    /** An installed sensor to draw: its reading's key, tag ID, name, host device. */
    public record Instrument(String key, String id, String name, long host) {}

    /** A controller to draw: its panel's key, its ID, its name, the reading its loop reads (null for none), a program's flag, Tag readings and Handle hosts, its loop's output host. */
    public record Controller(String key, String id, String name, @Nullable String reads, @Nullable String readsId, boolean program, List<String> tags,
                             List<Long> handles, long output) {}

    /**
     * The bubbles of {@code sheet}: every instrument whose host the sheet draws (a tile's host, a column member, a pipe whose
     * compiled run the sheet holds through {@code pipes}: a device's compiled pipe ids), every controller; at most {@link #MAX}, the
     * first by ID. Returns the bubbles and how many were not drawn.
     */
    public static Result of(PlantSheet sheet, Collection<Instrument> instruments, Collection<Controller> controllers, LongFunction<List<Long>> pipes) {
        var hostTile = new HashMap<Long, PlantSheet.Tile>();
        var hostSlot = new HashMap<Long, String>();
        for (var t : sheet.tiles()) {
            for (long h : t.hosts()) hostTile.putIfAbsent(h, t);
            for (var p : t.parts()) for (long d : p.devices()) hostSlot.put(d, slot(p));
        }
        var all = new ArrayList<Bubble>();
        var anchorOf = new HashMap<String, Anchor>();
        for (var i : instruments) {
            var at = anchor(sheet, i.host(), hostTile, hostSlot, pipes);
            if (at.none()) continue;
            anchorOf.put(i.key(), at);
            all.add(new Bubble(i.id(), i.key(), false, letters(i.id()), i.name(), at, List.of(), List.of()));
        }
        for (var c : controllers) {
            var outputs = new ArrayList<Anchor>();
            var hostsOut = new ArrayList<Long>(c.handles());
            if (!c.program() && c.output() > 0) hostsOut.add(c.output());
            for (long h : hostsOut) {
                var a = anchor(sheet, h, hostTile, hostSlot, pipes);
                if (!a.none() && !outputs.contains(a)) outputs.add(a);
            }
            var reads = new ArrayList<String>();
            if (!c.program() && c.reads() != null && anchorOf.containsKey(c.reads())) reads.add(c.reads());
            for (var t : c.tags()) if (anchorOf.containsKey(t) && !reads.contains(t)) reads.add(t);
            // A controller stands by its output's tile, else by the reading it reads; with neither it is not drawn.
            var at = !outputs.isEmpty() ? outputs.getFirst() : !reads.isEmpty() ? anchorOf.get(reads.getFirst()) : Anchor.NONE;
            if (at.none()) continue;
            String letters = c.program() ? PROGRAM : (c.readsId() == null || c.readsId().isEmpty() ? "X" : c.readsId().substring(0, 1).toUpperCase(Locale.ROOT)) + "IC";
            all.add(new Bubble(c.id(), c.key(), true, letters, c.name(), at, reads, outputs));
        }
        all.sort(Comparator.comparing(Bubble::id).thenComparing(Bubble::key));
        int hidden = Math.max(0, all.size() - MAX);
        return new Result(all.size() > MAX ? List.copyOf(all.subList(0, MAX)) : List.copyOf(all), hidden);
    }

    public record Result(List<Bubble> bubbles, int hidden) {}

    static String slot(PlantSheet.Part p) {
        return p.part() + ":" + p.index();
    }

    /** Two letters from an instrument's ID: the letters before its number ("FT-0101" gives FT). */
    static String letters(String id) {
        var out = new StringBuilder();
        for (char c : id.toCharArray()) {
            if (!Character.isLetter(c)) break;
            out.append(Character.toUpperCase(c));
            if (out.length() == 2) break;
        }
        return out.isEmpty() ? "?" : out.toString();
    }

    /**
     * Where device {@code host} stands on the sheet: its tile (a column member at its slot), or, for a pipe, the stream that holds
     * its compiled run (at its middle), or, for a pipe inside a column's assembly, between the two slots its run joins.
     */
    static Anchor anchor(PlantSheet sheet, long host, Map<Long, PlantSheet.Tile> hostTile, Map<Long, String> hostSlot, LongFunction<List<Long>> pipes) {
        var tile = hostTile.get(host);
        if (tile != null) return new Anchor(tile.id(), "", hostSlot.getOrDefault(host, ""), "");
        for (long pipe : pipes.apply(host)) {
            var stream = sheet.streamOf().get(pipe);
            if (stream != null) return new Anchor("", stream, "", "");
            var inner = sheet.inner().get(pipe);
            if (inner != null) {
                // Between the slots its run's end nodes belong to; where one end is the tower, at the other slot alone (7a).
                String a = inner.slotA(), b = inner.slotB();
                if (a.startsWith("column:")) a = "";
                if (b.startsWith("column:")) b = "";
                if (a.isEmpty()) {
                    a = b;
                    b = "";
                }
                return new Anchor(inner.tile(), "", a, b.equals(a) ? "" : b);
            }
        }
        return Anchor.NONE;
    }

    // ---- NBT ----

    public static ListTag save(List<Bubble> bubbles) {
        var list = new ListTag();
        for (var b : bubbles) {
            var q = new CompoundTag();
            q.putString("id", b.id());
            q.putString("key", b.key());
            if (b.controller()) q.putBoolean("controller", true);
            q.putString("letters", b.letters());
            if (!b.name().isEmpty()) q.putString("name", b.name());
            q.put("at", anchor(b.at()));
            if (!b.reads().isEmpty()) {
                var reads = new ListTag();
                for (var r : b.reads()) reads.add(StringTag.valueOf(r));
                q.put("reads", reads);
            }
            if (!b.outputs().isEmpty()) {
                var outs = new ListTag();
                for (var o : b.outputs()) outs.add(anchor(o));
                q.put("outputs", outs);
            }
            list.add(q);
        }
        return list;
    }

    private static CompoundTag anchor(Anchor a) {
        var t = new CompoundTag();
        if (!a.tile().isEmpty()) t.putString("tile", a.tile());
        if (!a.stream().isEmpty()) t.putString("stream", a.stream());
        if (!a.slot().isEmpty()) t.putString("slot", a.slot());
        if (!a.slot2().isEmpty()) t.putString("slot2", a.slot2());
        return t;
    }

    private static Anchor anchor(CompoundTag t) {
        return new Anchor(t.getString("tile"), t.getString("stream"), t.getString("slot"), t.getString("slot2"));
    }

    public static List<Bubble> load(ListTag list) {
        var out = new ArrayList<Bubble>();
        for (var e : list) {
            var q = (CompoundTag) e;
            var reads = new ArrayList<String>();
            for (var r : q.getList("reads", Tag.TAG_STRING)) reads.add(r.getAsString());
            var outs = new ArrayList<Anchor>();
            for (var o : q.getList("outputs", Tag.TAG_COMPOUND)) outs.add(anchor((CompoundTag) o));
            out.add(new Bubble(q.getString("id"), q.getString("key"), q.getBoolean("controller"), q.getString("letters"), q.getString("name"),
                    anchor(q.getCompound("at")), reads, outs));
        }
        return out;
    }

    /** A controller's program's Tag readings (as text) and Handle hosts. */
    static void program(ProgramFacts program, List<String> tags, List<Long> handles) {
        for (var block : program.program().blocks())
            if (block instanceof Block.Tag t && t.tag() != null) tags.add(t.tag().toString());
        for (var h : program.handles().values()) if (!handles.contains(h.host())) handles.add(h.host());
    }

    /** {@code function} over a collection, as a list. */
    static <A, B> List<B> map(Collection<A> in, Function<A, B> function) {
        var out = new ArrayList<B>(in.size());
        for (var a : in) out.add(function.apply(a));
        return out;
    }
}
