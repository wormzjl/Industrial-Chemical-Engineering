package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Wire;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The Program page's draft (batch 2026-12-01-control-system, brief 5 step 2): every operation and its undo, one wire a pin,
 * a removed block's wires, ids that stay valid and never come back, and each template compiling once its parts are picked.
 */
class ProgramDraftTest {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,16}");

    private static ProgramEditor editor() {
        return new ProgramEditor(ProgramDraft.EMPTY);
    }

    @Test
    void everyOperationUndoesAndRedoes() {
        var e = editor();
        var states = new ArrayList<ProgramDraft>();
        states.add(e.draft());
        var c = e.add(BlockKinds.Kind.CONSTANT, 0, 0);
        states.add(e.draft());
        var h = e.add(BlockKinds.Kind.HOLD, 100, 0);
        states.add(e.draft());
        assertEquals(List.of("const1", "hold1"), List.of(c, h));
        assertTrue(e.wire(c, 0, h, 1));
        states.add(e.draft());
        assertTrue(e.move(h, 120, 10, "drag"));
        assertTrue(e.move(h, 130, 20, "drag"));
        states.add(e.draft());
        assertTrue(e.set(c, new Block.Constant(c, Dimension.PRESSURE, 3e5), "value:" + c));
        assertTrue(e.set(c, new Block.Constant(c, Dimension.PRESSURE, 4e5), "value:" + c));
        states.add(e.draft());
        // A rename typed key by key under one key is one step.
        assertTrue(e.rename(h, "t", "rename:1"));
        assertTrue(e.rename("t", "t_m", "rename:1"));
        assertTrue(e.rename("t_m", "t_mix", "rename:1"));
        states.add(e.draft());
        assertEquals("t_mix", e.draft().wires().getFirst().to(), "the wire follows the new name");
        assertTrue(e.enabled(false));
        states.add(e.draft());
        assertTrue(e.unwire("t_mix", 1));
        states.add(e.draft());
        assertTrue(e.remove(List.of(c)));
        states.add(e.draft());
        // Each step undoes to the state before it, a drag and typing in one entry as one step, and redoes to the one after.
        for (int i = states.size() - 1; i > 0; i--) {
            assertEquals(states.get(i), e.draft());
            assertTrue(e.undo());
        }
        assertEquals(states.getFirst(), e.draft());
        assertFalse(e.undo());
        for (int i = 1; i < states.size(); i++) {
            assertTrue(e.redo());
            assertEquals(states.get(i), e.draft());
        }
        assertFalse(e.redo());
        // A new edit after an undo drops the redo.
        e.undo();
        e.add(BlockKinds.Kind.NOT, 0, 50);
        assertFalse(e.canRedo());
    }

    /** A template's Use and Clear replace the whole draft as one step: Undo brings the draft back. */
    @Test
    void aReplacedDraftComesBackOnUndo() {
        var e = editor();
        var before = e.draft();
        assertTrue(e.replace(ProgramTemplates.of(ProgramTemplates.Template.RATIO)));
        assertEquals(ProgramTemplates.of(ProgramTemplates.Template.RATIO).nodes().size(), e.draft().nodes().size());
        assertTrue(e.undo());
        assertEquals(before, e.draft());
        assertTrue(e.redo());
        assertTrue(e.replace(new ProgramDraft(true, List.of(), List.of())));
        assertTrue(e.draft().nodes().isEmpty());
        assertFalse(e.replace(new ProgramDraft(true, List.of(), List.of())), "the same draft is no step");
    }

    @Test
    void aSecondWireToAPinReplacesTheFirstAndAWrongPinIsRefused() {
        var e = editor();
        var a = e.add(BlockKinds.Kind.CONSTANT, 0, 0);
        var b = e.add(BlockKinds.Kind.CONSTANT, 0, 40);
        var add = e.add(BlockKinds.Kind.ADD, 100, 0);
        assertTrue(e.wire(a, 0, add, 0));
        assertTrue(e.wire(b, 0, add, 0));
        assertEquals(List.of(new Wire(b, 0, add, 0)), e.draft().wires(), "one wire a pin");
        assertTrue(e.wire(a, 0, add, 1));
        assertFalse(e.wire(a, 0, add, 1), "the same wire again changes nothing");
        assertFalse(e.wire(a, 1, add, 0), "a constant has one output");
        assertFalse(e.wire(add, 0, a, 0), "a constant has no input");
        assertEquals(2, e.draft().wires().size());
    }

    @Test
    void removingABlockRemovesItsWires() {
        var e = editor();
        var a = e.add(BlockKinds.Kind.CONSTANT, 0, 0);
        var n = e.add(BlockKinds.Kind.LIMIT, 100, 0);
        var p = e.add(BlockKinds.Kind.PUBLISH, 200, 0);
        e.wire(a, 0, n, 0);
        e.wire(n, 0, p, 0);
        assertTrue(e.remove(Set.of(n)));
        assertEquals(List.of(a, p), e.draft().nodes().stream().map(ProgramDraft.Node::id).toList());
        assertTrue(e.draft().wires().isEmpty());
    }

    @Test
    void idsStayValidAndNeverComeBackPastSixtyFourAddsAndRemoves() {
        var e = editor();
        var seen = new HashSet<String>();
        for (int i = 0; i < 200; i++) {
            var kind = BlockKinds.Kind.values()[i % BlockKinds.Kind.values().length];
            var id = e.add(kind, i, 0);
            assertNotNull(id);
            assertTrue(ID.matcher(id).matches(), id);
            assertTrue(seen.add(id), "an id never comes back: " + id);
            if (i % 4 != 0) e.remove(List.of(id));
        }
        // A full program takes no more.
        while (e.room(1)) e.add(BlockKinds.Kind.NOT, 0, 0);
        assertNull(e.add(BlockKinds.Kind.NOT, 0, 0));
        assertEquals(com.wormzjl.icheme.science.control.Program.LIMIT, e.draft().nodes().size());
        // A built-in controller's draft holds 32 (brief 7): the editor takes no 33rd.
        var builtIn = editor();
        builtIn.limit(com.wormzjl.icheme.science.control.Program.BUILT_IN_LIMIT);
        while (builtIn.room(1)) builtIn.add(BlockKinds.Kind.NOT, 0, 0);
        assertNull(builtIn.add(BlockKinds.Kind.NOT, 0, 0));
        assertEquals(32, builtIn.draft().nodes().size());
        // An id an opened program holds is counted: the next of its prefix comes after it.
        var opened = new ProgramEditor(new ProgramDraft(true, List.of(new ProgramDraft.Node(new Block.Not("not7"), 0, 0, null)), List.of()));
        assertEquals("not8", opened.add(BlockKinds.Kind.NOT, 0, 0));
        assertFalse(opened.rename("not8", "not7"), "a name another block has");
        assertFalse(opened.rename("not8", "Bad Name"), "a name outside [a-z0-9_]");
    }

    @Test
    void copyAndPasteMakeNewIdsAndKeepTheWiresBetween() {
        var e = editor();
        var a = e.add(BlockKinds.Kind.CONSTANT, 0, 0);
        var n = e.add(BlockKinds.Kind.NOT, 100, 0);
        var t = e.add(BlockKinds.Kind.TOGGLE, 0, 40);
        e.wire(t, 0, n, 0);
        e.copy(List.of(t, n));
        var pasted = e.paste(10, 80);
        assertEquals(2, pasted.size());
        assertEquals(5, e.draft().nodes().size());
        assertEquals(2, e.draft().wires().size());
        var copy = e.draft().wires().getLast();
        assertTrue(pasted.contains(copy.from()) && pasted.contains(copy.to()));
        assertEquals(List.of(110, 80), List.of(e.draft().node(copy.to()).x(), e.draft().node(copy.to()).y()), "moved by the paste's offset");
        assertNotEquals(a, copy.from());
    }

    @Test
    void picksSetTheReadingAndTheHandleAndTheHoldFollows() {
        var e = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.FLOW));
        assertEquals(List.of("pv", "out"), e.draft().unpicked());
        var sensor = new UUID(7, 7);
        assertTrue(e.pickTag("pv", sensor, Dimension.VOLUME_FLOW));
        assertEquals(new Block.Constant("sp", Dimension.VOLUME_FLOW, 1), e.draft().node("sp").block(), "the target follows the reading");
        var valve = ControlOutput.of(12, ControlOutput.Kind.VALVE_VOLUME_FLOW);
        assertTrue(e.pickHandle("out", valve));
        assertEquals(Dimension.VOLUME_FLOW, ((Block.Hold) e.draft().node("hold").block()).out(), "the hold's output follows the handle");
        assertEquals(valve, e.draft().node("out").handle());
        assertTrue(e.draft().unpicked().isEmpty());
        assertTrue(e.undo());
        assertNull(e.draft().node("out").handle(), "a pick is one step");
    }

    /** What a box reaches in a test: every reading in every dimension, each handle in its kind's. */
    private static ProgramCompiler.Catalog reach(ProgramDraft draft) {
        var tags = new HashMap<UUID, List<Dimension>>();
        var handles = new HashMap<UUID, Dimension>();
        for (var node : draft.nodes()) {
            if (node.block() instanceof Block.Tag t && !t.tag().equals(BlockKinds.UNPICKED)) tags.put(t.tag(), List.of(t.dimension()));
            if (node.handle() != null) handles.put(node.handle().id(), node.handle().dimension());
        }
        return ProgramDraft.catalog(tags, handles);
    }

    /** The handle a template's handle block takes in the test: a switch for a state, else a valve's flow or pressure. */
    private static ControlOutput.Kind kindFor(ProgramTemplates.Template template, String id) {
        return switch (template) {
            case FILTER, CUTOFF -> ControlOutput.Kind.VALVE_SWITCH;
            case LEVEL -> ControlOutput.Kind.VALVE_VOLUME_FLOW;
            case PRESSURE -> ControlOutput.Kind.VALVE_PRESSURE;
            default -> ControlOutput.Kind.VALVE_MASS_FLOW;
        };
    }

    @Test
    void eachTemplateNamesItsFirstUnpickedPartAndCompilesOncePicked() {
        for (var template : ProgramTemplates.Template.values()) {
            var e = new ProgramEditor(ProgramTemplates.of(template));
            var unpicked = e.draft().unpicked();
            assertFalse(unpicked.isEmpty(), template.name());
            // The page's own catalog: a template's placeholder reading is no reading it knows.
            var refusal = e.draft().refusal(ProgramReadings.catalog(Map.of(), e.draft()));
            assertNotNull(refusal, template.name());
            assertEquals(unpicked.getFirst(), refusal.block(), template + " names its first part to pick");
            assertTrue(refusal.words().startsWith("UNKNOWN "), refusal.words());
            long host = 100;
            for (var id : unpicked) {
                var node = e.draft().node(id);
                if (node.block() instanceof Block.Tag t) assertTrue(e.pickTag(id, new UUID(1, host++), t.dimension()));
                else assertTrue(e.pickHandle(id, ControlOutput.of(host++, kindFor(template, id))));
            }
            assertTrue(e.draft().unpicked().isEmpty());
            assertNull(e.draft().refusal(ProgramReadings.catalog(Map.of(), e.draft())), template + " compiles once picked");
        }
    }

    @Test
    void theRefusalIsInTheServersWordsAndOneClaimTakesOneHandle() {
        var e = editor();
        var n = e.add(BlockKinds.Kind.NOT, 0, 0);
        assertEquals(new ProgramDraft.Refusal(n, "UNWIRED INPUT " + n), e.draft().refusal(reach(e.draft())));
        var split = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.SPLIT));
        split.pickTag("pv", new UUID(1, 1), Dimension.PRESSURE);
        split.pickHandle("a", ControlOutput.of(5, ControlOutput.Kind.VALVE_MASS_FLOW));
        split.pickHandle("b", ControlOutput.of(6, ControlOutput.Kind.VALVE_PRESSURE));
        assertEquals("DIMENSION b", split.draft().refusal(reach(split.draft())).words(), "a split's mass flow is no pressure");
        // One valve's mass flow and its pressure: one claim, refused at the second handle block as the server refuses it.
        var mass = ControlOutput.of(5, ControlOutput.Kind.VALVE_MASS_FLOW);
        var pressure = ControlOutput.of(5, ControlOutput.Kind.VALVE_PRESSURE);
        var twice = new ProgramDraft(true, List.of(
                new ProgramDraft.Node(new Block.Constant("m", Dimension.MASS_FLOW, 1), 0, 0, null),
                new ProgramDraft.Node(new Block.Constant("p", Dimension.PRESSURE, 2e5), 0, 30, null),
                new ProgramDraft.Node(new Block.Handle("flow", mass.id(), Block.Handle.Fail.HOLD, 0), 100, 0, mass),
                new ProgramDraft.Node(new Block.Handle("press", pressure.id(), Block.Handle.Fail.HOLD, 0), 100, 30, pressure)),
                List.of(new Wire("m", 0, "flow", 0), new Wire("p", 0, "press", 0)));
        assertEquals(new ProgramDraft.Refusal("press", "OUTPUT WRITTEN TWICE press"), twice.refusal(reach(twice)));
        assertNotEquals(ProgramDraft.claim(ControlOutput.of(5, ControlOutput.Kind.STILL_FIRING)),
                ProgramDraft.claim(ControlOutput.of(5, ControlOutput.Kind.STILL_REFLUX)), "a still's firing and reflux are two");
        // A column's set points (control system brief 17): each its own claim, apart from the feed, the host's.
        var reflux = ControlOutput.of(30, ControlOutput.Kind.COLUMN_REFLUX);
        assertNotEquals(ProgramDraft.claim(reflux), ProgramDraft.claim(ControlOutput.of(30, ControlOutput.Kind.COLUMN_REBOILER)));
        assertNotEquals(ProgramDraft.claim(reflux), ProgramDraft.claim(ControlOutput.of(30, ControlOutput.Kind.COLUMN_FEED)));
        assertNotEquals(ProgramDraft.claim(ControlOutput.of(30, ControlOutput.Kind.COLUMN_PUMPAROUND, 1)),
                ProgramDraft.claim(ControlOutput.of(30, ControlOutput.Kind.COLUMN_PUMPAROUND, 2)));
        assertEquals(ProgramDraft.claim(reflux), ProgramDraft.claim(ControlOutput.of(30, ControlOutput.Kind.COLUMN_REFLUX)));
        assertEquals(Map.of(), ProgramDraft.EMPTY.handles());
    }

    @Test
    void aPickKeepsTheDimensionTheTemplateAsksFor() {
        // The level template's PV asks for a share; a level sensor offers metres, a share and a plain number.
        var level = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.LEVEL));
        var pv = level.draft().nodes().stream().filter(n -> n.block() instanceof Block.Tag).findFirst().orElseThrow();
        var offered = List.of(Dimension.LEVEL, Dimension.LEVEL_SHARE, Dimension.NUMBER);
        assertEquals(Dimension.LEVEL_SHARE, ProgramReadings.pickDimension((Block.Tag) pv.block(), offered), "the template's share, picked or not");
        // A palette's new tag asks for a plain number: it takes the reading's own dimension.
        assertEquals(Dimension.LEVEL, ProgramReadings.pickDimension(new Block.Tag("t", BlockKinds.UNPICKED, Dimension.NUMBER), offered));
        // A dimension the reading does not offer gives way to the reading's own.
        assertEquals(Dimension.PRESSURE, ProgramReadings.pickDimension(new Block.Tag("t", new UUID(1, 1), Dimension.TEMPERATURE), List.of(Dimension.PRESSURE, Dimension.NUMBER)));
    }

    @Test
    void anEntrysUnitIsKnownWhileARefusalStandsElsewhere() {
        var e = editor();
        var tag = e.add(BlockKinds.Kind.TAG, 0, 0);
        e.pickTag(tag, new UUID(1, 7), Dimension.TEMPERATURE);
        var limit = e.add(BlockKinds.Kind.LIMIT, 100, 0);
        assertTrue(e.wire(tag, 0, limit, 0));
        // An unwired NOT elsewhere: the draft does not compile.
        e.add(BlockKinds.Kind.NOT, 0, 100);
        var catalog = ProgramReadings.catalog(Map.of(), e.draft());
        assertNotNull(e.draft().refusal(catalog));
        assertEquals(Dimension.TEMPERATURE, ProgramReadings.in(e.draft(), limit, catalog), "the limit's input is still a temperature");
        // A template's placeholder reads as its block asks before it is picked.
        var t = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.LEVEL));
        var pv = t.draft().nodes().stream().filter(n -> n.block() instanceof Block.Tag).findFirst().orElseThrow();
        var next = t.draft().wires().stream().filter(w -> w.from().equals(pv.id())).findFirst().orElseThrow();
        assertEquals(Dimension.LEVEL_SHARE, ProgramReadings.in(t.draft(), next.to(), ProgramReadings.catalog(Map.of(), t.draft())));
    }
}
