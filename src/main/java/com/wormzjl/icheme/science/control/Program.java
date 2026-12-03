package com.wormzjl.icheme.science.control;

import java.util.HashSet;
import java.util.List;

/**
 * One controller's program: its blocks and the wires between them (CONTROL_SYSTEM_PLAN.md section 4). Block ids are unique.
 * A program of more than {@link #LIMIT} blocks does not compile ({@link ProgramCompiler}).
 */
public record Program(List<Block> blocks, List<Wire> wires) {
    /** The most blocks a control box's program holds. */
    public static final int LIMIT = 128;
    /** The most blocks a built-in controller's program holds (owner decision D8); its edits are refused above it. */
    public static final int BUILT_IN_LIMIT = 32;

    public Program {
        blocks = List.copyOf(blocks);
        wires = List.copyOf(wires);
        var ids = new HashSet<String>();
        for (var block : blocks)
            if (!ids.add(block.id())) throw new IllegalArgumentException("Two blocks are named " + block.id());
    }
}
