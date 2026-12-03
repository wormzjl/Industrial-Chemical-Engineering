package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Every edit of a Program page's draft, its undo and redo (batch 2026-12-01-control-system, brief 5), as the process simulator's
 * {@code SheetEditor} keeps them: a draft is an immutable record, so undo holds whole drafts; edits under one key (a drag,
 * typing in one entry) coalesce into one step. A new block's id is its kind's prefix and a number never used before in this
 * editor, so no id is renumbered and none comes back after a removal: an id is the identity that keeps a block's memory cells
 * across an Apply. No Minecraft class.
 */
public final class ProgramEditor {
    /** The most undo steps kept. */
    public static final int HISTORY = 64;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,16}");

    private ProgramDraft draft;
    private final ArrayDeque<ProgramDraft> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private @Nullable String step;
    /** The highest number used after each prefix, so a removed block's id never comes back. */
    private final HashMap<String, Integer> serial = new HashMap<>();
    private @Nullable ProgramDraft clipboard;
    private int limit = Program.LIMIT;

    public ProgramEditor(ProgramDraft draft) {
        this.draft = draft;
        count(draft);
    }

    public ProgramDraft draft() {
        return draft;
    }

    /** Starts over on {@code next} (Revert, a template's Use, the form's loop): its history is its own. */
    public void reset(ProgramDraft next) {
        undo.clear();
        redo.clear();
        step = null;
        draft = next;
        count(next);
    }

    /** Replaces the whole draft with {@code next} as one undo step (a template's Use, Clear). */
    public boolean replace(ProgramDraft next) {
        return apply(next, null);
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    /** Ends a coalescing step: an entry lost focus, a drag let go. */
    public void endStep() {
        step = null;
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        redo.push(draft);
        draft = undo.pop();
        step = null;
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) return false;
        undo.push(draft);
        draft = redo.pop();
        step = null;
        return true;
    }

    /** Applies {@code next}: one undo step, or part of the last where {@code key} is the step in hand. */
    private boolean apply(ProgramDraft next, @Nullable String key) {
        if (next.equals(draft)) return false;
        if (key == null || !key.equals(step)) {
            undo.push(draft);
            while (undo.size() > HISTORY) undo.removeLast();
        }
        redo.clear();
        step = key;
        draft = next;
        count(next);
        return true;
    }

    private void count(ProgramDraft d) {
        for (var node : d.nodes()) {
            var id = node.id();
            int i = id.length();
            while (i > 0 && Character.isDigit(id.charAt(i - 1))) i--;
            if (i == id.length() || i == 0 || id.length() - i > 9) continue;
            serial.merge(id.substring(0, i), Integer.parseInt(id.substring(i)), Math::max);
        }
    }

    /** A new id of {@code prefix}: the prefix and the number after the highest used, never one in {@code taken}. */
    private String nextId(String prefix, Set<String> taken) {
        String id;
        do {
            int n = serial.merge(prefix, 1, Integer::sum);
            id = prefix + n;
            if (id.length() > 16) throw new IllegalStateException("Out of ids for " + prefix);
        } while (taken.contains(id));
        return id;
    }

    private Set<String> ids(ProgramDraft d) {
        var out = new HashSet<String>();
        for (var node : d.nodes()) out.add(node.id());
        return out;
    }

    /** Whether the draft has room for {@code count} more blocks. */
    public boolean room(int count) {
        return draft.nodes().size() + count <= limit;
    }

    /** The most blocks this draft may hold: a box's {@link Program#LIMIT}, a built-in controller's {@link Program#BUILT_IN_LIMIT}. */
    public int limit() {
        return limit;
    }

    public void limit(int most) {
        limit = Math.clamp(most, 1, Program.LIMIT);
    }

    // ---- operations ------------------------------------------------------------------------------------------------------

    /** Adds a block of {@code kind} at ({@code x}, {@code y}); its id, or null where the program is full. */
    public @Nullable String add(BlockKinds.Kind kind, int x, int y) {
        if (!room(1)) return null;
        var id = nextId(kind.prefix, ids(draft));
        var nodes = new ArrayList<>(draft.nodes());
        nodes.add(new ProgramDraft.Node(kind.make(id), x, y, null));
        apply(new ProgramDraft(draft.enabled(), nodes, draft.wires()), null);
        return id;
    }

    /** Moves block {@code id}; a drag's moves share {@code key}. */
    public boolean move(String id, int x, int y, @Nullable String key) {
        return node(id, n -> n.at(x, y), key);
    }

    /** Moves blocks {@code ids} by ({@code dx}, {@code dy}); a drag's moves share {@code key}. */
    public boolean moveAll(Collection<String> ids, int dx, int dy, @Nullable String key) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : draft.nodes()) nodes.add(ids.contains(n.id()) ? n.at(n.x() + dx, n.y() + dy) : n);
        return apply(new ProgramDraft(draft.enabled(), nodes, draft.wires()), key);
    }

    /** Removes blocks {@code ids} and every wire to or from them. */
    public boolean remove(Collection<String> ids) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : draft.nodes()) if (!ids.contains(n.id())) nodes.add(n);
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires()) if (!ids.contains(w.from()) && !ids.contains(w.to())) wires.add(w);
        return apply(new ProgramDraft(draft.enabled(), nodes, wires), null);
    }

    /**
     * Wires output pin {@code out} of block {@code from} to input pin {@code in} of block {@code to}: a pin takes one wire, so a
     * wire already into it is replaced. False where a pin does not exist or the wire is already there.
     */
    public boolean wire(String from, int out, String to, int in) {
        var a = draft.node(from);
        var b = draft.node(to);
        if (a == null || b == null || out < 0 || in < 0 || out >= a.block().outputs() || in >= b.block().inputs()) return false;
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires()) if (!(w.to().equals(to) && w.in() == in)) wires.add(w);
        wires.add(new Wire(from, out, to, in));
        return apply(new ProgramDraft(draft.enabled(), draft.nodes(), wires), null);
    }

    /** Removes the wire into input pin {@code in} of block {@code to}. */
    public boolean unwire(String to, int in) {
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires()) if (!(w.to().equals(to) && w.in() == in)) wires.add(w);
        return apply(new ProgramDraft(draft.enabled(), draft.nodes(), wires), null);
    }

    /** Sets block {@code id}'s entries to {@code next}'s (the same id); typing in one entry shares {@code key}. */
    public boolean set(String id, Block next, @Nullable String key) {
        if (!next.id().equals(id)) throw new IllegalArgumentException("set keeps the id: " + id);
        var node = draft.node(id);
        if (node == null || BlockKinds.of(node.block()) != BlockKinds.of(next)) return false;
        return node(id, n -> n.with(next), key);
    }

    /**
     * Renames block {@code id} to {@code name} and its wires with it; false where the name is not {@code [a-z0-9_]{1,16}} or
     * another block has it. A renamed memory block starts from its initial cells at Apply.
     */
    public boolean rename(String id, String name) {
        return rename(id, name, null);
    }

    /** {@link #rename(String, String)}; renames typed in one entry share {@code key} and coalesce into one step. */
    public boolean rename(String id, String name, @Nullable String key) {
        if (!ID.matcher(name).matches() || draft.node(name) != null) return false;
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : draft.nodes()) {
            if (!n.id().equals(id)) {
                nodes.add(n);
                continue;
            }
            var block = BlockKinds.renamed(n.block(), name);
            nodes.add(new ProgramDraft.Node(block, n.x(), n.y(), n.handle()));
        }
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires())
            wires.add(new Wire(w.from().equals(id) ? name : w.from(), w.out(), w.to().equals(id) ? name : w.to(), w.in()));
        if (draft.node(id) != null) count(new ProgramDraft(draft.enabled(), nodes, wires));
        return draft.node(id) != null && apply(new ProgramDraft(draft.enabled(), nodes, wires), key);
    }

    /** Sets the program's run switch. */
    public boolean enabled(boolean on) {
        return apply(new ProgramDraft(on, draft.nodes(), draft.wires()), null);
    }

    /**
     * Picks reading {@code tag} in {@code dimension} for tag block {@code id}. Where the tag is a hold's PV and that hold's SP
     * comes from a constant or an entry, that SP follows the tag's dimension, in the same step.
     */
    public boolean pickTag(String id, UUID tag, Dimension dimension) {
        var node = draft.node(id);
        if (node == null || !(node.block() instanceof Block.Tag)) return false;
        var next = replace(draft, id, n -> n.with(new Block.Tag(id, tag, dimension)));
        for (var w : draft.wires()) {
            if (!w.from().equals(id) || w.in() != 0 || !(draft.node(w.to()) instanceof ProgramDraft.Node hold && hold.block() instanceof Block.Hold)) continue;
            var sp = draft.into(w.to(), 1);
            if (sp == null) continue;
            var source = draft.node(sp.from());
            if (source != null && source.block() instanceof Block.Constant c)
                next = replace(next, c.id(), n -> n.with(new Block.Constant(c.id(), dimension, c.value())));
            else if (source != null && source.block() instanceof Block.Entry e)
                next = replace(next, e.id(), n -> n.with(new Block.Entry(e.id(), dimension, e.value())));
        }
        return apply(next, null);
    }

    /**
     * Picks handle {@code output} for handle block {@code id}. Where a hold's output is wired straight to it, that hold's output
     * takes the handle's dimension, in the same step.
     */
    public boolean pickHandle(String id, ControlOutput output) {
        var node = draft.node(id);
        if (node == null || !(node.block() instanceof Block.Handle h)) return false;
        var block = new Block.Handle(id, output.id(), h.fail(), h.failValue());
        var next = replace(draft, id, n -> new ProgramDraft.Node(block, n.x(), n.y(), output));
        var in = draft.into(id, 0);
        if (in != null && draft.node(in.from()) instanceof ProgramDraft.Node source && source.block() instanceof Block.Hold hold
                && output.dimension().numeric())
            next = replace(next, hold.id(), n -> n.with(new Block.Hold(hold.id(), hold.low(), hold.high(), hold.action(), output.dimension())));
        return apply(next, null);
    }

    /** Copies blocks {@code ids} and the wires between them. */
    public void copy(Collection<String> ids) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : draft.nodes()) if (ids.contains(n.id())) nodes.add(n);
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires()) if (ids.contains(w.from()) && ids.contains(w.to())) wires.add(w);
        clipboard = nodes.isEmpty() ? null : new ProgramDraft(true, nodes, wires);
    }

    public boolean canPaste() {
        return clipboard != null && room(clipboard.nodes().size());
    }

    /**
     * Pastes the copied blocks moved by ({@code dx}, {@code dy}), each under a new id of its kind, with the wires between them;
     * the new ids, empty where nothing is copied or the program has no room. A pasted handle block names no handle: one handle
     * has one block.
     */
    public List<String> paste(int dx, int dy) {
        if (!canPaste()) return List.of();
        var taken = ids(draft);
        var renamed = new java.util.LinkedHashMap<String, String>();
        var nodes = new ArrayList<>(draft.nodes());
        for (var n : clipboard.nodes()) {
            var id = nextId(n.kind().prefix, taken);
            taken.add(id);
            renamed.put(n.id(), id);
            var block = BlockKinds.renamed(n.block(), id);
            if (block instanceof Block.Handle h) block = new Block.Handle(id, BlockKinds.UNPICKED, h.fail(), h.failValue());
            nodes.add(new ProgramDraft.Node(block, n.x() + dx, n.y() + dy, null));
        }
        var wires = new ArrayList<>(draft.wires());
        for (var w : clipboard.wires()) wires.add(new Wire(renamed.get(w.from()), w.out(), renamed.get(w.to()), w.in()));
        apply(new ProgramDraft(draft.enabled(), nodes, wires), null);
        return List.copyOf(renamed.values());
    }

    private boolean node(String id, UnaryOperator<ProgramDraft.Node> change, @Nullable String key) {
        if (draft.node(id) == null) return false;
        return apply(replace(draft, id, change), key);
    }

    private static ProgramDraft replace(ProgramDraft d, String id, UnaryOperator<ProgramDraft.Node> change) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var n : d.nodes()) nodes.add(n.id().equals(id) ? change.apply(n) : n);
        return new ProgramDraft(d.enabled(), nodes, d.wires());
    }
}
