package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.TrickleBedReactorDesign;
import com.wormzjl.icheme.science.reactor.ReactorDesign;

/**
 * A trickle-bed reactor's facts (batch 2026-12-11-catalyst-trickle-bed, W2.1): its vessel a reactor unit off every island
 * ({@link ReactorCut}, {@link ReactorOperation}). The layout is the shape's (shape fields 21): zones, distributors and
 * thermowells. What the player designed in the simulator (the payload sent with the shape) adds the catalyst each zone was
 * designed for, the quench valves' capacities and the sets. A reactor built with none registers from its shape alone: no
 * valve capacity (its quench takes nothing), no outlet set (the vessel takes nothing until a set is edited in), and its cycle
 * passes its intake unconverted until a design is sent ({@code designed} false). The shape's operating pressure is a
 * desalter's field (work plan W1.3) and is not read.
 */
public final class ShellReactors {
    private ShellReactors() {
    }

    /** The facts a new reactor of {@code shape} registers with when no design came with it. */
    public static FluidDeviceSpec.Reactor reactor(EquipmentShape shape) {
        return reactor(shape, null, null);
    }

    /**
     * The facts a new reactor of {@code shape} registers with, with the design {@code sent} (null: none) whose catalysts
     * {@code catalog} reads: each zone's capacity at the bulk density of the catalyst designed for it, each distributor's valve
     * capacity (0 where the shape's distributor does not inject), the outlet set and the quench flow sets.
     */
    public static FluidDeviceSpec.Reactor reactor(EquipmentShape shape, ReactorDesign sent, CatalystCatalog catalog) {
        var layout = TrickleBedReactorDesign.layout(shape);
        int zones = layout.zoneHeights().length;
        double d = shape.diameter();
        var capacities = new double[zones];
        var valves = new double[zones - 1];
        var sets = new double[zones - 1];
        int mask = 0;
        for (int k = 0; k < zones - 1; k++) if (layout.injects()[k]) mask |= 1 << k;
        double outlet = 0;
        boolean designed = sent != null && sent.zones().size() == zones && sent.distributors().size() == zones - 1;
        if (designed) {
            for (int z = 0; z < zones; z++) {
                var c = sent.zones().get(z).catalyst();
                if (c.isPresent() && catalog != null) capacities[z] = ReactorDesign.capacityKilograms(layout.zoneHeights()[z], d, Pellet.of(c.get(), catalog).bulkDensity());
            }
            for (int k = 0; k < zones - 1; k++) {
                if (!layout.injects()[k] || !sent.distributors().get(k).quench()) continue;
                valves[k] = sent.distributors().get(k).valveCapacityKilogramsPerSecond();
                sets[k] = sent.sets().quenchKilogramsPerSecond()[k];
            }
            outlet = sent.sets().outletPascal();
        }
        return new FluidDeviceSpec.Reactor(d, layout.zoneHeights(), capacities, mask, valves, layout.wellZones(), layout.wellDepths(), designed, outlet, sets, 0, 0);
    }

    /**
     * The facts of a refreshed reactor of {@code shape}: the shape's layout (heights, mask, thermowells) is the drawing's;
     * {@code held}'s design, outlet set and steps are kept, and each zone's capacity and each distributor's valve and set by its
     * place from the top. A zone or distributor the drawing adds has none, and what one it lost had goes with it (the zone's
     * catalyst leaves as items: {@link ReactorOperation}). {@link #reactor(EquipmentShape)} where it held none.
     */
    public static FluidDeviceSpec.Reactor reactor(FluidDeviceSpec.Reactor held, EquipmentShape shape) {
        var drawn = reactor(shape);
        if (held == null) return drawn;
        var capacities = java.util.Arrays.copyOf(held.zoneCapacities(), drawn.zones());
        var valves = java.util.Arrays.copyOf(held.valveCapacities(), drawn.zones() - 1);
        var sets = java.util.Arrays.copyOf(held.quenchSets(), drawn.zones() - 1);
        for (int k = 0; k < drawn.zones() - 1; k++) if (!drawn.injects(k)) { valves[k] = 0; sets[k] = 0; }
        return new FluidDeviceSpec.Reactor(drawn.diameter(), drawn.zoneHeights(), capacities, drawn.quenchMask(), valves, drawn.wellZones(), drawn.wellDepths(),
                held.designed(), held.outletSet(), sets, held.inletStep(), held.quenchStep());
    }
}
