package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ExhaustCoil;
import com.wormzjl.icheme.science.machine.PrimeMover;

import java.util.TreeMap;

/** Server-owned exhaust energy in transit from one turbine to its one installed recovery coil. */
final class ExhaustRecovery {
    record Firing(double chemical, double available, double delivered, double losses, double exhaust) {
        static Firing of(PrimeMover law, double chemical, double load, double seconds) {
            if (chemical == 0) return new Firing(0, 0, 0, 0, 0);
            double rate = chemical / seconds;
            double available = law.net(rate) * seconds;
            double losses = chemical * PrimeMover.LOSS;
            return new Firing(chemical, available, Math.clamp(load * seconds, 0, available),
                    losses, Math.max(0, chemical - losses - available));
        }

        double unusedWork() { return available - delivered; }
    }

    private static final class Window {
        long end;
        final ExhaustCoil gas;
        double remaining;

        Window(long end, ExhaustCoil gas, double remaining) {
            this.end = end;
            this.gas = gas;
            this.remaining = remaining;
        }
    }

    private final TreeMap<Long, Window> windows = new TreeMap<>();
    private long fundedThrough = -1;
    private long waterThrough = -1;
    private double stack;
    private double recovered;

    /** The source credits the following equal-length window. Spans already admitted downstream vent their share. */
    void publish(long start, long end, long admittedThrough, double joules, PrimeMover law, SimulationTime time) {
        if (end <= fundedThrough || start < fundedThrough) throw new IllegalStateException("Overlapping turbine fuel spans");
        fundedThrough = end;
        if (joules <= 0) return;
        long lastEnd = windows.isEmpty() ? end : windows.lastEntry().getValue().end;
        long first = Math.max(Math.max(lastEnd, end), Math.max(waterThrough, admittedThrough));
        long limit = Math.addExact(end, end - start);
        if (first >= limit) {
            stack += joules;
            return;
        }
        double available = joules * (limit - first) / (end - start);
        double capacity = law.flue(joules / time.seconds(end - start));
        var last = windows.isEmpty() ? null : windows.lastEntry().getValue();
        if (last != null && last.end == first && last.gas.gasInlet() == law.model().exhaust() && last.gas.flue() == capacity) {
            // Equal gas extends the replay input only once the additional source interval has actually paid for it.
            last.end = limit;
            last.remaining += available;
        } else windows.put(first, new Window(limit, new ExhaustCoil(law.model().exhaust(), capacity, end), available));
        stack += joules - available;
    }

    private Window at(long tick) {
        var entry = windows.floorEntry(tick);
        return entry == null || entry.getValue().end <= tick ? null : entry.getValue();
    }

    ExhaustCoil gas(long tick) {
        var window = at(tick);
        return window == null ? ExhaustCoil.RECOVERY_COLD : window.gas;
    }

    long nextChange(long tick) {
        var window = at(tick);
        if (window != null) return window.end;
        var next = windows.higherKey(tick);
        return next == null ? Long.MAX_VALUE : next;
    }

    void accept(long start, long end, ExhaustCoil gas, double heat) {
        if (start < waterThrough) throw new IllegalStateException("Overlapping recovery water spans");
        if (heat > 0) {
            var window = at(start);
            if (window == null || end > window.end || gas.sourceTick() != window.gas.sourceTick())
                throw new IllegalStateException("Water heat has no committed gas source");
            if (heat - window.remaining > Math.max(1e-7, 1e-9 * window.remaining))
                throw new IllegalStateException("Recovery exceeded its committed exhaust energy");
            window.remaining = Math.max(0, window.remaining - heat);
            recovered += heat;
        }
        waterThrough = end;
        settleThrough(end);
    }

    void settleThrough(long tick) {
        while (!windows.isEmpty() && windows.firstEntry().getValue().end <= tick)
            stack += windows.pollFirstEntry().getValue().remaining;
    }

    void cutoff(long tick, SimulationTime time) {
        var after = windows.tailMap(tick, true);
        for (var window : after.values()) stack += window.remaining;
        after.clear();
        var last = windows.lastEntry();
        if (last != null && last.getValue().end > tick) {
            var window = last.getValue();
            double future = window.gas.flue() * (window.gas.gasInlet() - ExhaustCoil.COLDEST) * time.seconds(window.end - tick);
            double rejected = Math.min(window.remaining, future);
            window.remaining -= rejected;
            stack += rejected;
            window.end = tick;
        }
    }

    void settle() { settleThrough(Long.MAX_VALUE); }
    double stack() { return stack; }
    double recovered() { return recovered; }
    double pending() { return windows.values().stream().mapToDouble(window -> window.remaining).sum(); }
}
