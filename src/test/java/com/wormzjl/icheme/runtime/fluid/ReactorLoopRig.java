package com.wormzjl.icheme.runtime.fluid;

import java.util.List;

/**
 * A running trickle-bed reactor for the control system's tests: the closure rig's
 * reactor of two zones on its lines, one quench valve between them, three thermowells listed out of their depths' order, its
 * control plans the test's. What a controller reads and writes, across the package: the page's thermowells, the quench
 * taken, the facts.
 */
public final class ReactorLoopRig {
    private final ReactorWorldClosureTest.Rig rig;

    /** The reactor, converting on its table with the stored quench set. */
    public ReactorLoopRig() {
        var x = ReactorWorldClosureTest.facts(true, 150);
        rig = ReactorWorldClosureTest.rig(new FluidDeviceSpec.Reactor(x.diameter(), x.zoneHeights(), x.zoneCapacities(), x.quenchMask(), x.valveCapacities(),
                new int[]{1, 0, 0}, new double[]{.5, .8, .2}, true, x.outletSet(), x.quenchSets(), 0, 0), 150);
        rig.w().runTo(3000);
        if (!shown().converting()) throw new AssertionError("the bed converts: " + shown().notices());
    }

    private ReactorOperation.Shown shown() {
        return rig.cuts().operation().shown(rig.id());
    }

    public long id() {
        return rig.id();
    }

    public long tick() {
        return rig.w().ledger.onlineTick();
    }

    public PhysicalFluidTopology.Device device() {
        return rig.w().registry.registrations().get(rig.id()).device();
    }

    /** The registration's facts: the stored sets. */
    public FluidDeviceSpec.Reactor facts() {
        return rig.w().registry.registrations().get(rig.id()).spec().reactor();
    }

    /** The plans the cycles read, as {@code FluidWorldAuthority} wires the control service's. */
    public void plans(ReactorCut.Plans plans) {
        rig.cuts().controlPlans(plans);
    }

    /** Runs {@code n} cycles. */
    public void cycles(int n) {
        rig.w().runTo(tick() + (long) n * ReactorOperation.CYCLE_TICKS);
    }

    /** The quench the last cycle took under the top zone, kg/s. */
    public double quench() {
        return shown().quenchKilogramsPerSecond()[0];
    }

    /** The page's last cycle, as far as a thermowell channel reads it. */
    public FluidView.Reactor page() {
        var s = shown();
        var wells = s.readings() == null ? new double[0] : s.readings().wellKelvin();
        double[] none = new double[0];
        return new FluidView.Reactor(facts().outletSet(), facts().quenchSets(), new double[2], s.feedKilogramsPerSecond(), s.hydrogenKilogramsPerSecond(), wells, none, none, null, null,
                s.quenchKilogramsPerSecond(), null, null, List.of(), List.of(), List.of(), none, none, none, none, none, none, none, none, null, null, null, null, false, none);
    }

    /** The unit is sound: no hold, no account overdrawn, nothing clamped. */
    public void sound() {
        ReactorWorldClosureTest.sound(rig, "control loop");
    }
}
