package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * A unit brought up step by step (batch 2026-12-23-test-world-hydroprocessing, P4r). The unit supplies the steps: no step here
 * names one. Each step acts once, as a player acts at the unit's screens, and then waits until what it asked for stands. A step
 * reads the engine's published readings alone, so the start runs the same whether the ticks wait for the solves or run ahead of
 * them. A step that is not reached logs its name and what is missing, and ends the start.
 */
public final class HydroUnitStart {
    /**
     * A step.
     *
     * @param name     its name in the log
     * @param act      what it does, once, as it begins
     * @param reached  whether what it waits for stands
     * @param missing  what it still waits for
     * @param progress a reading that rises while the step gets on: its patience counts from the last rise; null: from its begin
     * @param patience the online ticks it may stand without getting on
     */
    public record Step(String name, Runnable act, BooleanSupplier reached, Supplier<String> missing, DoubleSupplier progress, int patience) {
    }

    /**
     * The step every unit's start takes before its oil: the reactor's hydrogen port takes {@code needed}, kg/s, over {@link #STANDS}
     * ticks on end. {@code port} is read at the port itself, whatever compressor, purifier or make-up stands ahead of it, and the
     * unit's hydrogen lines stand at their running sets before it: a flow that a start's larger make-up gives does not last.
     */
    public static Step hydrogenBeforeOil(DoubleSupplier port, DoubleSupplier needed, Supplier<String> missing, HydroUnitRig rig, int patience) {
        return new Step("the reactor's hydrogen port on its flow, before any oil", () -> {
        }, standing(rig, () -> port.getAsDouble() >= needed.getAsDouble()), () -> "hydrogen " + port.getAsDouble() + " of " + needed.getAsDouble() + " kg/s; " + missing.get(), port, patience);
    }

    /**
     * The steps that bring a compressor to its flow behind a gas purifier: 1/32 of it, then twofold. A purifier opens its feed twofold a cycle once its
     * product is taken, and gives nothing before: asked for its whole flow at once the compressor starves, runs up to its highest speed and trips on the
     * first full gas. The purifier overshoots its share, too, before it falls back to what its line takes, and a step taken on that spike starves the next.
     * So each step waits until the compressor takes its share and the purifier gives that and no more, over {@link #STANDS} ticks on end.
     *
     * @param drive  sets the compressor to a share of its flow; called once a step
     * @param driven the share the compressor takes
     * @param given  the purifier's product, as a share of what the compressor takes at its whole flow
     * @param ready  what else has to stand: the loop's pressure
     */
    public static List<Step> compressorBehindPurifier(DoubleConsumer drive, DoubleSupplier driven, DoubleSupplier given, BooleanSupplier ready, Supplier<String> missing, HydroUnitRig rig, int patience) {
        var out = new ArrayList<Step>();
        for (int part = 32; part >= 1; part /= 2) {
            double share = 1.0 / part;
            out.add(new Step("recycle compressor on " + (part == 1 ? "" : "1/" + part + " of ") + "its flow", () -> drive.accept(share), standing(rig, () -> driven.getAsDouble() >= REACHED * share
                    && given.getAsDouble() >= REACHED * share && given.getAsDouble() <= SETTLED * driven.getAsDouble() && ready.getAsBoolean()), missing, given, patience));
        }
        return out;
    }

    /** Whether {@code stands} has held for {@link #STANDS} online ticks on end; asked each tick. */
    private static BooleanSupplier standing(HydroUnitRig rig, BooleanSupplier stands) {
        long[] from = {-1};
        return () -> {
            long now = rig.plant.world.onlineTick();
            if (!stands.getAsBoolean()) from[0] = -1;
            else if (from[0] < 0) from[0] = now;
            return from[0] >= 0 && now - from[0] >= STANDS;
        };
    }

    /** Three cycles of a unit: its readings are a cycle's. The share of its asked flow a machine has reached it at, and what a settled purifier gives at most over what is taken. */
    private static final int STANDS = 300;
    private static final double REACHED = .95, SETTLED = 1.15;

    private final String unit;
    private final List<Step> steps;
    private final HydroUnitRig rig;
    private final boolean paced;
    private final Consumer<Boolean> end;
    private int at = -1;
    private long since;
    private double best;
    private boolean over;

    /** {@code steps} in order; {@code end} is told once whether the last was reached. {@code paced}: each tick waits for the solves on workers, as a GameTest server must. */
    public HydroUnitStart(String unit, HydroUnitRig rig, List<Step> steps, boolean paced, Consumer<Boolean> end) {
        this.unit = unit;
        this.rig = rig;
        this.steps = List.copyOf(steps);
        this.paced = paced;
        this.end = end;
    }

    /** The step it stands at. */
    public String state() {
        return over ? "over" : at < 0 ? "not begun" : steps.get(at).name();
    }

    /** One tick; whether the start has ended. */
    public boolean tick() {
        if (over) return true;
        if (paced) rig.tools.paced();
        long now = rig.plant.world.onlineTick();
        try {
            if (at < 0) begin(0, now);
            // A step whose condition stands already takes no tick.
            while (steps.get(at).reached().getAsBoolean()) {
                IChemE.LOGGER.info("hydro_unit_start unit={} step={} reached t={} ticks={}", unit, steps.get(at).name(), now, now - since);
                if (at == steps.size() - 1) return finish(true);
                begin(at + 1, now);
            }
            var step = steps.get(at);
            double progress = step.progress() == null ? Double.NaN : step.progress().getAsDouble();
            // A thousandth is a rise: a reading's last digits are not.
            if (best == Double.NEGATIVE_INFINITY ? !Double.isNaN(progress) : progress > best + 1e-3 * Math.max(1, Math.abs(best))) {
                best = progress;
                since = now;
            }
            if (now - since > step.patience()) {
                IChemE.LOGGER.warn("hydro_unit_start unit={} step={} not reached t={}: {}", unit, step.name(), now, step.missing().get());
                return finish(false);
            }
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("hydro_unit_start unit={} step={} failed", unit, state(), e);
            return finish(false);
        }
        return false;
    }

    /** What the step it stands at waits for. */
    public String missing() {
        return over || at < 0 ? "" : steps.get(at).missing().get();
    }

    private void begin(int step, long now) {
        at = step;
        since = now;
        best = Double.NEGATIVE_INFINITY;
        IChemE.LOGGER.info(String.format(Locale.ROOT, "hydro_unit_start unit=%s step=%s begins t=%d", unit, steps.get(step).name(), now));
        steps.get(step).act().run();
    }

    private boolean finish(boolean reached) {
        over = true;
        end.accept(reached);
        return true;
    }
}
