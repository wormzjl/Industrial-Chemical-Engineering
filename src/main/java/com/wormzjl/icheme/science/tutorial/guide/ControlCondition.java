package com.wormzjl.icheme.science.tutorial.guide;

import java.util.List;
import java.util.Optional;

/**
 * What a guide step asks of one controller row of a control view as the server sent it to the player (batch
 * 2026-12-01-control-system, brief 19; criterion {@code icheme:control_state}): optionally one of the statuses named (the
 * row's {@code status}, such as {@code CONTROLLING}), and optionally whether the controller holds a program. A read of the
 * view the server sends anyway; no Minecraft type.
 */
public record ControlCondition(Optional<List<String>> status, Optional<Boolean> program) {
    public ControlCondition {
        status = status.map(List::copyOf);
    }

    /** Whether a controller row with {@code status} that holds a program or not ({@code program}) meets the condition. */
    public boolean matches(String status, boolean program) {
        if (this.status.isPresent() && !this.status.get().contains(status)) return false;
        return this.program.map(want -> want == program).orElse(true);
    }
}
