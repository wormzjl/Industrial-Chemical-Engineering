package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Block;

import java.util.*;

/**
 * When a control box scans (batch 2026-12-01-control-system, brief 4, hack H1). A box that runs (no DCS, not held, its program
 * enabled, or with no program its loop) is due when:
 * <ol>
 * <li><em>Commit</em>, at an engine decision point: an island that owns one of its devices ({@link #devices}) committed since
 * its last scan. A box that writes a diverter's outlet never is: that write is an engine edit, made only at the cadence.</li>
 * <li><em>Facts</em>, at a cadence where an edit was accepted, a box was added or removed, the held set or the bus revision
 * changed: every box (claims and links may have moved).</li>
 * <li><em>Heartbeat</em>, at every cadence ({@link #heartbeat}): a box that reads an equipment channel, a program that holds a
 * timer, a ramp or a totalizer, a box that writes a diverter's outlet, a box one of whose sensors stands on no network (nothing commits
 * there, so its lost signal would never be read), and a box whose last status was not a plain
 * {@link #SETTLED} one.</li>
 * <li><em>Start</em>: every box at the service's first cadence (no run state is saved).</li>
 * </ol>
 * A box that is not due keeps its plans, its status and its memory. No world in the signature: the plant is a {@link Plant}.
 * The lists come in the boxes' id order, the order they scan in.
 */
final class ControlDue {
    private ControlDue() {}

    /** What the due rule reads of the plant. */
    interface Plant {
        /** The island that owns device {@code device}, or null where none does. */
        Long owner(long device);

        /** Whether host {@code host} is a diverter valve. */
        boolean diverter(long host);
    }

    /**
     * The statuses after which a box needs no heartbeat: a plain decision, with nothing that may clear without a commit. HAND
     * (brief 15): a held hand value, a constant write.
     */
    static final Set<String> SETTLED = Set.of("CONTROLLING", "OPEN", "CLOSED", "HAND");

    private static final Comparator<ControlFacts.Panel> ORDER = IdOrder.by(ControlFacts.Panel::id);

    /**
     * Whether box {@code panel} runs: no DCS, not {@code held}, its program enabled, or with no program its loop enabled or
     * holding a hand value (brief 15).
     */
    static boolean running(ControlFacts.Panel panel, boolean held) {
        if (panel.dcs() || held) return false;
        return panel.program() != null ? panel.program().enabled() : panel.settings().enabled() || panel.holdsHand();
    }

    /**
     * The devices box {@code panel} reads or acts on: for the simple form its sensor's host, its sensor's source where it has
     * one, and its output's host; for a program every tag's input's host and source and every handle's host; for a held hand
     * value (brief 15) its output's host only. An input {@code inputs} does not hold adds nothing.
     */
    static Set<Long> devices(ControlFacts.Panel panel, Map<UUID, ControlInput> inputs) {
        var out = new LinkedHashSet<Long>();
        if (panel.holdsHand()) out.add(panel.settings().output());
        else if (panel.program() != null) {
            for (var block : panel.program().program().blocks())
                if (block instanceof Block.Tag tag) input(inputs.get(tag.tag()), out);
            for (var output : panel.program().handles().values()) out.add(output.host());
        } else {
            input(inputs.get(panel.settings().sensor()), out);
            out.add(panel.settings().output());
        }
        return out;
    }

    private static void input(ControlInput input, Set<Long> out) {
        if (input == null) return;
        out.add(input.host());
        if (input.source() > 0) out.add(input.source());
    }

    /** Whether box {@code panel} writes a diverter's outlet. */
    static boolean diverts(ControlFacts.Panel panel, Plant plant) {
        if (panel.program() == null) return plant.diverter(panel.settings().output());
        for (var output : panel.program().handles().values())
            if (output.kind() == ControlOutput.Kind.DIVERTER_OUTLET) return true;
        return false;
    }

    /**
     * Rule 1 for running box {@code panel}: an island of {@code islands} owns one of its devices, and it writes no diverter. A
     * held hand value (brief 15) never is: a constant write has nothing to decide at a commit.
     */
    static boolean committed(ControlFacts.Panel panel, Map<UUID, ControlInput> inputs, Set<Long> islands, Plant plant) {
        if (panel.holdsHand() || diverts(panel, plant)) return false;
        for (long device : devices(panel, inputs)) {
            var owner = plant.owner(device);
            if (owner != null && islands.contains(owner)) return true;
        }
        return false;
    }

    /** Rule 3 for running box {@code panel}, whose last status was {@code last} (null: none yet). */
    static boolean heartbeat(ControlFacts.Panel panel, Map<UUID, ControlInput> inputs, String last, Plant plant) {
        if (last == null || !SETTLED.contains(last) || diverts(panel, plant)) return true;
        // A held hand value (brief 15) reads nothing.
        if (panel.holdsHand()) return false;
        if (panel.program() == null) {
            var input = inputs.get(panel.settings().sensor());
            return input != null && silent(input, plant);
        }
        for (var block : panel.program().program().blocks()) {
            if (block instanceof Block.Timer || block instanceof Block.Ramp || block instanceof Block.Totalizer) return true;
            if (block instanceof Block.Tag tag) {
                var input = inputs.get(tag.tag());
                if (input != null && silent(input, plant)) return true;
            }
        }
        return false;
    }

    /** Whether no commit tells of {@code input}: an equipment channel, or an installed sensor on a line that belongs to no network. */
    private static boolean silent(ControlInput input, Plant plant) {
        return input.physical() == null || plant.owner(input.host()) == null;
    }

    /** The boxes of {@code panels} due at a decision point where {@code islands} committed (rule 1), in id order. */
    static List<ControlFacts.Panel> atCommit(Collection<ControlFacts.Panel> panels, Set<UUID> held, Map<UUID, ControlInput> inputs,
                                             Set<Long> islands, Plant plant) {
        var out = new ArrayList<ControlFacts.Panel>();
        for (var panel : panels)
            if (running(panel, held.contains(panel.id())) && committed(panel, inputs, islands, plant)) out.add(panel);
        out.sort(ORDER);
        return out;
    }

    /**
     * The boxes of {@code panels} due at a cadence, in id order: every running box where {@code changed} (rule 2, or rule 4 at
     * the first cadence), else those on the heartbeat (rule 3), each on its last status in {@code last}.
     */
    static List<ControlFacts.Panel> atCadence(Collection<ControlFacts.Panel> panels, Set<UUID> held, Map<UUID, ControlInput> inputs,
                                              Map<UUID, String> last, boolean changed, Plant plant) {
        var out = new ArrayList<ControlFacts.Panel>();
        for (var panel : panels)
            if (running(panel, held.contains(panel.id())) && (changed || heartbeat(panel, inputs, last.get(panel.id()), plant)))
                out.add(panel);
        out.sort(ORDER);
        return out;
    }
}
