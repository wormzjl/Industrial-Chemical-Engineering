package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.StiffMarch;
import com.wormzjl.icheme.science.material.IdealGasThermo;

/**
 * A plug-flow zone (CK-1): the feed passes {@code residenceSeconds} at the feed's volume flow, over {@code surface} m² of
 * exposed carbon spread evenly along it. Its volume is {@code residenceSeconds N_in R T_in / P}; the state (the species'
 * amounts and the carbon used by each surface step) marches over the zone's length {@code s} from 0 to 1.
 */
public final class Plug {
    private Plug() {
    }

    public static Result run(Mechanism mechanism, Feed feed, double pascal, double residenceSeconds, double surface, Energy energy, double tolerance) {
        if (!(residenceSeconds > 0) || Double.isInfinite(residenceSeconds)) throw new IllegalArgumentException("residence: above 0 and finite, got " + residenceSeconds);
        if (!(surface >= 0) || Double.isInfinite(surface)) throw new IllegalArgumentException("surface: at or above 0 and finite, got " + surface);
        var reactor = new Reactor(mechanism, feed, pascal, energy);
        double scale = feed.totalMoles(), volume = residenceSeconds * scale * IdealGasThermo.R * feed.kelvin() / pascal;
        var outcome = StiffMarch.march((y, out) -> reactor.change(y, volume, surface, out), reactor.feedState(), 1, tolerance, scale, null);
        return reactor.result(outcome.y(), outcome, outcome.complete());
    }
}
