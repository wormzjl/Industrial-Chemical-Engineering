package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A program the Program page edits (batch 2026-12-01-control-system, brief 5): its run switch, its blocks with their places and,
 * for a {@code Handle} block, the handle it names, and its wires. A draft that does not compile is still a draft: it is kept
 * here, apart from {@code ProgramFacts} (which refuses such a program), and becomes one only to be sent. No Minecraft class.
 *
 * @param nodes the blocks in program order (a block's place in it is its tie-break in the scan order)
 */
public record ProgramDraft(boolean enabled, List<Node> nodes, List<Wire> wires) {
    /**
     * A block on the sheet: the block, its place, and the handle a {@code Handle} block names (null: still to pick, its block's
     * handle {@link BlockKinds#UNPICKED}; always null for any other block).
     */
    public record Node(Block block, int x, int y, @Nullable ControlOutput handle) {
        public Node {
            Objects.requireNonNull(block);
            if (handle != null && !(block instanceof Block.Handle h && h.handle().equals(handle.id())))
                throw new IllegalArgumentException("Only a handle block names its handle");
        }

        public String id() {
            return block.id();
        }

        public BlockKinds.Kind kind() {
            return BlockKinds.of(block);
        }

        public Node at(int nx, int ny) {
            return new Node(block, nx, ny, handle);
        }

        public Node with(Block next) {
            return new Node(next, x, y, next instanceof Block.Handle h && handle != null && h.handle().equals(handle.id()) ? handle : null);
        }

        /** Whether a template's reading or handle is still to pick. */
        public boolean unpicked() {
            return block instanceof Block.Tag t && t.tag().equals(BlockKinds.UNPICKED)
                    || block instanceof Block.Handle && handle == null;
        }
    }

    public static final ProgramDraft EMPTY = new ProgramDraft(true, List.of(), List.of());

    public ProgramDraft {
        nodes = List.copyOf(nodes);
        wires = List.copyOf(wires);
        var ids = new HashSet<String>();
        for (var node : nodes)
            if (!ids.add(node.id())) throw new IllegalArgumentException("Two blocks are named " + node.id());
    }

    /** The draft of a saved program's parts ({@code ProgramFacts}'s program, places as {@code {x, y}} and handles). */
    public static ProgramDraft of(boolean enabled, Program program, Map<String, int[]> places, Map<String, ControlOutput> handles) {
        var nodes = new ArrayList<Node>();
        for (var block : program.blocks()) {
            var at = places.getOrDefault(block.id(), new int[] {0, 0});
            nodes.add(new Node(block, at[0], at[1], handles.get(block.id())));
        }
        return new ProgramDraft(enabled, nodes, program.wires());
    }

    public @Nullable Node node(String id) {
        for (var node : nodes)
            if (node.id().equals(id)) return node;
        return null;
    }

    /** The pure program: its blocks and wires. */
    public Program program() {
        var blocks = new ArrayList<Block>();
        for (var node : nodes) blocks.add(node.block());
        return new Program(blocks, wires);
    }

    /** Each block's place, {@code {x, y}}. */
    public Map<String, int[]> places() {
        var out = new LinkedHashMap<String, int[]>();
        for (var node : nodes) out.put(node.id(), new int[] {node.x(), node.y()});
        return out;
    }

    /** The handle each picked {@code Handle} block names. */
    public Map<String, ControlOutput> handles() {
        var out = new LinkedHashMap<String, ControlOutput>();
        for (var node : nodes) if (node.handle() != null) out.put(node.id(), node.handle());
        return out;
    }

    /** The template parts still to pick, in program order. */
    public List<String> unpicked() {
        var out = new ArrayList<String>();
        for (var node : nodes) if (node.unpicked()) out.add(node.id());
        return out;
    }

    /** The wire into input {@code in} of block {@code to}, or null. */
    public @Nullable Wire into(String to, int in) {
        for (var wire : wires)
            if (wire.to().equals(to) && wire.in() == in) return wire;
        return null;
    }

    /** Why the draft would be refused, in the server's words ({@code UNKNOWN TAG pv}), with its block; null where it compiles. */
    public record Refusal(String block, String words) {}

    /** The words of a refusal where two handle blocks hold one claim (a valve's flow and its pressure), as the server says them. */
    public static final String OUTPUT_WRITTEN_TWICE = "OUTPUT WRITTEN TWICE";

    /**
     * Why the server would refuse this draft against {@code catalog} (what the box reaches, as the view lists it): the compile's
     * reason and block, or two handle blocks on one claim; null where it is accepted. A part still to pick is named first.
     */
    public @Nullable Refusal refusal(ProgramCompiler.Catalog catalog) {
        // A template's part still to pick first, in the server's words for a reading or a handle it does not know.
        for (var node : nodes)
            if (node.unpicked())
                return new Refusal(node.id(), (node.block() instanceof Block.Tag ? "UNKNOWN TAG " : "UNKNOWN HANDLE ") + node.id());
        Program program;
        try {
            program = program();
            ProgramCompiler.compile(program, catalog);
        } catch (ProgramCompiler.Refused refused) {
            return new Refusal(refused.block(), refused.reason().name().replace('_', ' ') + " " + refused.block());
        }
        var claims = new HashSet<String>();
        for (var node : nodes)
            if (node.handle() != null && !claims.add(claim(node.handle())))
                return new Refusal(node.id(), OUTPUT_WRITTEN_TWICE + " " + node.id());
        return null;
    }

    /** A handle's claim as the server keys it: a still's firing and its reflux apart, each set point (brief 17) its own, else its host. */
    static String claim(ControlOutput output) {
        if (output.kind().setpoint()) return output.host() + ":" + output.kind().name() + ":" + output.index();
        return output.host() + switch (output.kind()) {
            case STILL_FIRING -> ":in";
            case STILL_REFLUX -> ":out";
            default -> "";
        };
    }

    /** A catalog of tags in their offered dimensions and handles by id: what a view lists for a box. */
    public static ProgramCompiler.Catalog catalog(Map<UUID, List<Dimension>> tags, Map<UUID, Dimension> handles) {
        return new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension asked) {
                var offered = tags.get(tag);
                if (offered == null || offered.isEmpty()) return null;
                return offered.contains(asked) ? asked : offered.getFirst();
            }

            @Override
            public Dimension handle(UUID handle) {
                return handles.get(handle);
            }
        };
    }
}
