package com.wormzjl.icheme.runtime.control;

import java.util.List;
import java.util.Objects;

/**
 * A DCS's column page (batch 2026-11-10-column-failure-modes, W6.2): the commands a console sends to a column whose data
 * socket its bus reaches. The console's inputs join the same column queue as the Assembly screen's inputs.
 */
public final class ColumnCommands {
    private ColumnCommands() {
    }

    public enum Action {
        START, STOP, APPLY
    }

    /** Limits outstanding requests and their replies for one open console menu. */
    public static final int MAX_PENDING = 32;

    /** The scheduled result of a specific request, which may refer to a column on another page. */
    public record Reply(long sequence, long host, String text) {}

    /** What a console asks of column host {@code host}; {@code values} in {@code AssemblyNetwork.OperationPayload}'s order, APPLY only. */
    public record Command(long host, Action action, List<Double> values) {
        /** A command's most values: the set point list's bound. */
        public static final int MAX_VALUES = 64;

        public Command {
            Objects.requireNonNull(action, "action");
            values = List.copyOf(values);
            if (values.size() > MAX_VALUES) throw new IllegalArgumentException("Too many set point values");
        }
    }

    /** The column's Operation actions at its origin: null, or why not. */
    public interface Door {
        String start(long host);

        void stop(long host);

        String setpoints(long host, List<Double> values);
    }

    public static final String APPLIED = "APPLIED", NO_DATA_LINK = "NO DATA LINK", NOT_A_DCS = "NOT A DCS",
            CHANGED = "SETTINGS CHANGED: APPLY AGAIN", BUSY = "BUSY: APPLY AGAIN";

    /**
     * Runs {@code c} for an authorized operator: {@code dcs} whether the console still exists, {@code allowed} whether the
     * request had permission, {@code wired} whether the bus still reaches the column's data socket.
     */
    public static String run(boolean dcs, boolean allowed, boolean wired, Command c, Door door) {
        if (!dcs) return NOT_A_DCS;
        if (!allowed) return CHANGED;
        if (!wired) return NO_DATA_LINK;
        String refusal = switch (c.action()) {
            case START -> door.start(c.host());
            case STOP -> {
                try {
                    door.stop(c.host());
                    yield null;
                } catch (IllegalArgumentException | IllegalStateException refused) {
                    yield refused.getMessage() == null ? "The column could not stop" : refused.getMessage();
                }
            }
            case APPLY -> door.setpoints(c.host(), c.values());
        };
        return refusal == null ? APPLIED : refusal;
    }
}
