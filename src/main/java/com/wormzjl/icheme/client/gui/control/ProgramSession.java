package com.wormzjl.icheme.client.gui.control;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * What the Program page keeps of each box while its screen is open (batch 2026-12-01-control-system, brief 5): the draft and its
 * history, whether it holds changes, the running program and revision it was drawn against, the text typed in its entries, its
 * last answer; and the Applies, presses and drops sent and not yet answered. A box visited before keeps its draft when the page
 * comes back to it (a DCS choosing another controller). A new view replaces a draft only while it holds no change and nothing
 * sent waits. No Minecraft class: the page hands in the view's parts and an opaque key for the saved running program.
 */
public final class ProgramSession {
    /** The answer words this class reads. */
    public static final String APPLIED = "APPLIED", CHANGED = "CHANGED";

    /**
     * A box's row of a view: an opaque key of its saved running program (equal keys: the same program; null: none), that
     * program as a draft (null: none, or it does not read) and the box's revision.
     */
    public record View(@Nullable Object runningKey, @Nullable ProgramDraft running, long revision) {}

    /** One box's draft and state. */
    public static final class Box {
        private final ProgramEditor editor = new ProgramEditor(ProgramDraft.EMPTY);
        private final Map<String, String> typed = new HashMap<>();
        private boolean dirty, moved, seen;
        private long revision = -1, generation;
        private @Nullable Object runningKey;
        private @Nullable ProgramDraft running;
        private String reply = "";
        private @Nullable String refused, dropReply;

        public ProgramEditor editor() {
            return editor;
        }

        public ProgramDraft draft() {
            return editor.draft();
        }

        /** Whether the draft holds changes the running program does not have. */
        public boolean dirty() {
            return dirty;
        }

        /** Whether a view has brought this box's program (or said it has none): before that the page waits and edits nothing. */
        public boolean seen() {
            return seen;
        }

        /** Whether the box's program moved under a draft with changes (another player's Apply, a refused Apply). */
        public boolean moved() {
            return moved;
        }

        public long revision() {
            return revision;
        }

        public long generation() {
            return generation;
        }

        public @Nullable ProgramDraft running() {
            return running;
        }

        /** The last answer that was no APPLIED (empty: none). */
        public String reply() {
            return reply;
        }

        /** The block that answer names, or null. */
        public @Nullable String refused() {
            return refused;
        }

        /** Why the last drop to the simple form was refused, or null: shown on the simple form's page. */
        public @Nullable String dropReply() {
            return dropReply;
        }

        /** The entry {@code key}'s typed text, or {@code shown} where none is typed. */
        public String typed(String key, String shown) {
            return typed.getOrDefault(key, shown);
        }

        public void type(String key, String text) {
            typed.put(key, text);
        }

        public void forget(String key) {
            typed.remove(key);
        }

        /** Drops typed text: every entry shows the draft again (a unit key, a pick, an undo). */
        public void clearTyped() {
            typed.clear();
        }

        /** Drops the typed text of block {@code id}'s entries. */
        public void clearTyped(String id) {
            typed.keySet().removeIf(k -> k.startsWith(id + ":"));
        }

        /** A refusal found before sending (the client's own check) or a note: shown until the next edit. */
        public void refuse(String words, @Nullable String block) {
            reply = words;
            refused = block;
        }

        public void clearReply() {
            reply = "";
            refused = null;
        }
    }

    private record Sent(UUID box, long generation, boolean drop) {}

    private record Press(UUID box, String block) {}

    private final BiPredicate<ProgramDraft, Object> same;
    private final Map<UUID, Box> boxes = new HashMap<>();
    private final Map<Long, Sent> submitted = new LinkedHashMap<>();
    private final Map<Long, Press> presses = new LinkedHashMap<>();
    private @Nullable UUID current;

    /** {@code same}: whether a draft saves as the running program of a key ({@code false} for a null key). */
    public ProgramSession(BiPredicate<ProgramDraft, Object> same) {
        this.same = same;
    }

    /** The box the page shows, or null before the first view. */
    public @Nullable UUID current() {
        return current;
    }

    /** The shown box's state (a fresh one before the first view). */
    public Box box() {
        return current == null ? boxes.computeIfAbsent(new UUID(0, 0), k -> new Box()) : boxes.get(current);
    }

    private boolean sameAsRunning(Box b) {
        return b.runningKey != null && same.test(b.editor.draft(), b.runningKey);
    }

    /**
     * Takes box {@code id}'s row of a new view; whether the page now shows another box. The running program follows the view. A
     * draft with no change follows it too (its history kept where it already equals the program, its own Apply answered); a draft
     * with changes stays and is marked moved when the revision moved; while an Apply or a drop of this box waits, nothing follows.
     * {@code loop}: the simple form's loop, the draft of a box with no program.
     */
    public boolean receive(UUID id, View v, Supplier<ProgramDraft> loop) {
        boolean other = !id.equals(current);
        current = id;
        var b = boxes.computeIfAbsent(id, k -> new Box());
        boolean first = !b.seen;
        b.seen = true;
        boolean programMoved = first || !Objects.equals(v.runningKey(), b.runningKey);
        if (programMoved) {
            b.runningKey = v.runningKey();
            b.running = v.running();
        }
        if (waiting(id)) return other;
        if (b.dirty) {
            if (v.revision() != b.revision) b.moved = true;
            return other;
        }
        if (programMoved || v.revision() != b.revision) {
            if (first || !sameAsRunning(b)) b.editor.reset(b.running != null ? b.running : loop.get());
            b.revision = v.revision();
            b.moved = false;
        }
        return other;
    }

    /**
     * Shows box {@code id} from a row that does not carry its program (a DCS's view before its selection reached the server);
     * whether the page now shows another box. The box keeps its draft; one never seen waits ({@link Box#seen}).
     */
    public boolean chosen(UUID id) {
        boolean other = !id.equals(current);
        current = id;
        boxes.computeIfAbsent(id, k -> new Box());
        return other;
    }

    private boolean waiting(UUID box) {
        for (var s : submitted.values()) if (s.box().equals(box)) return true;
        return false;
    }

    /** An edit of the shown box's draft: it holds changes now; its last answer is done with. */
    public void edited() {
        var b = box();
        b.dirty = true;
        b.generation++;
        b.clearReply();
    }

    /** After an undo or a redo: changes held unless the draft is the running program again; typed text shows the draft again. */
    public void stepped() {
        var b = box();
        b.generation++;
        b.typed.clear();
        b.dirty = !sameAsRunning(b);
        if (!b.dirty) b.moved = false;
    }

    /** Revert: the running program (or the loop) back as one undoable step; no change held, nothing moved. */
    public void revert(Supplier<ProgramDraft> loop, long revision) {
        var b = box();
        b.editor.replace(b.running != null ? b.running : loop.get());
        b.dirty = false;
        b.moved = false;
        b.generation++;
        b.typed.clear();
        b.clearReply();
        b.revision = revision;
    }

    /** An Apply ({@code drop} false) or a drop to the simple form ({@code drop} true) of the shown box, sent as {@code sequence}. */
    public void sent(long sequence, boolean drop) {
        var b = box();
        submitted.put(sequence, new Sent(current, b.generation, drop));
        if (drop) b.dropReply = null;
        else b.clearReply();
    }

    /** A press of push block {@code block} of the shown box, sent as {@code sequence}. */
    public void pressed(long sequence, String block) {
        presses.put(sequence, new Press(current, block));
        box().clearReply();
    }

    /** Whether an Apply of the shown box waits for its answer. */
    public boolean applying() {
        for (var s : submitted.values()) if (s.box().equals(current) && !s.drop()) return true;
        return false;
    }

    /** Whether a drop of the shown box to the simple form waits for its answer. */
    public boolean dropping() {
        for (var s : submitted.values()) if (s.box().equals(current) && s.drop()) return true;
        return false;
    }

    /** The push block of the shown box whose press waits for its answer, or null. */
    public @Nullable String pressing() {
        for (var p : presses.values()) if (p.box().equals(current)) return p.block();
        return null;
    }

    /** The revision the shown box's next Apply is sent against. */
    public long revision() {
        return box().revision;
    }

    /**
     * An answer of the server; whether it was one of this page's. A press refused names its block. An Apply answered APPLIED
     * ends the draft's changes where nothing was edited since it was sent; refused, it names the block its last word is, and a
     * CHANGED marks the program moved. A drop refused keeps its words for the simple form's page.
     */
    public boolean answer(long sequence, long revision, String text) {
        var press = presses.remove(sequence);
        if (press != null) {
            var b = boxes.get(press.box());
            if (b != null && !APPLIED.equals(text)) b.refuse(text, press.block());
            return true;
        }
        var sent = submitted.remove(sequence);
        if (sent == null) return false;
        var b = boxes.get(sent.box());
        if (b == null) return true;
        boolean applied = APPLIED.equals(text);
        if (applied || CHANGED.equals(text)) b.revision = Math.max(b.revision, revision);
        if (sent.drop()) {
            b.dropReply = applied ? null : text;
            return true;
        }
        if (applied) {
            if (sent.generation() == b.generation) {
                b.dirty = false;
                b.moved = false;
                b.typed.clear();
            }
            b.clearReply();
            return true;
        }
        int space = text.lastIndexOf(' ');
        String last = space < 0 ? "" : text.substring(space + 1);
        b.refuse(text, b.editor.draft().node(last) != null ? last : null);
        if (CHANGED.equals(text)) b.moved = true;
        return true;
    }

    /** Whether anything sent from this page waits for its answer. */
    public boolean pending() {
        return !submitted.isEmpty() || !presses.isEmpty();
    }
}
