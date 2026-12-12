package com.wormzjl.icheme.science.reactor;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * When a running bed asks a new solve (K3.10; plan 5.4): a band left against the table's {@link BedTable.Reference}. Each band
 * trips at its bound and not inside it. A steady reactor asks none. The caller spaces solves that are not urgent 600 ticks
 * apart and lets one pend; that timing is not this class's.
 */
public final class BedBands {
    private BedBands() {
    }

    /** The bands: the composition's summed share moves, the hydrogen partial pressure's, the inlet temperature's (K), the flow's, a quench's and a slice's activity's. */
    public static final double COMPOSITION = .01, HYDROGEN = .03, INLET_KELVIN = 3, FLOW = .2, QUENCH = .05, ACTIVITY = .02;

    /**
     * The bed now: the components it holds, the feed's mole shares, the hydrogen's partial pressure at the inlet (Pa), the
     * mixed inlet's temperature (K), the feed flow (kg/s), each quench valve's flow (kg/s), each zone's slices' activity, whether
     * a set point changed and whether a catalyst was loaded since the table.
     */
    public record Now(Set<String> components, double[] feedShares, double hydrogenPascal, double inletKelvin, double feedKilogramsPerSecond,
                      List<Double> quenchKilogramsPerSecond, double[][] sliceActivity, boolean setChanged, boolean catalystLoaded) {
    }

    /** The first band {@code now} leaves against {@code reference}, as a reason; empty inside every band. */
    public static Optional<String> check(BedTable.Reference reference, Now now) {
        if (now.catalystLoaded) return Optional.of("a catalyst was loaded");
        if (now.setChanged) return Optional.of("a set point changed");
        for (String c : now.components) if (!reference.components().contains(c)) return Optional.of("a new component: " + c);
        double moved = 0;
        for (int i = 0; i < now.feedShares.length; i++) moved += Math.abs(now.feedShares[i] - (i < reference.feedShares().length ? reference.feedShares()[i] : 0));
        if (moved >= COMPOSITION) return Optional.of("the composition moved " + moved);
        if (relative(now.hydrogenPascal, reference.hydrogenPascal(), HYDROGEN)) return Optional.of("the hydrogen partial pressure moved to " + now.hydrogenPascal + " Pa");
        if (Math.abs(now.inletKelvin - reference.inletKelvin()) >= INLET_KELVIN) return Optional.of("the inlet temperature moved to " + now.inletKelvin + " K");
        if (relative(now.feedKilogramsPerSecond, reference.feedKilogramsPerSecond(), FLOW)) return Optional.of("the flow moved to " + now.feedKilogramsPerSecond + " kg/s");
        var quench = reference.quenchKilogramsPerSecond();
        for (int d = 0; d < now.quenchKilogramsPerSecond.size(); d++) {
            double was = d < quench.size() ? quench.get(d) : 0;
            if (relative(now.quenchKilogramsPerSecond.get(d), was, QUENCH)) return Optional.of("quench " + (d + 1) + " moved to " + now.quenchKilogramsPerSecond.get(d) + " kg/s");
        }
        var activity = reference.sliceActivity();
        for (int z = 0; z < now.sliceActivity.length; z++) {
            for (int s = 0; s < now.sliceActivity[z].length; s++) {
                double was = z < activity.length && s < activity[z].length ? activity[z][s] : 0;
                if (relative(now.sliceActivity[z][s], was, ACTIVITY)) return Optional.of("zone " + (z + 1) + " slice " + (s + 1) + "'s activity moved to " + now.sliceActivity[z][s]);
            }
        }
        return Optional.empty();
    }

    /** Whether {@code now} is {@code band} or more of {@code reference} away from it; from 0, any amount. */
    private static boolean relative(double now, double reference, double band) {
        return reference == 0 ? now != 0 : Math.abs(now - reference) >= band * Math.abs(reference);
    }
}
