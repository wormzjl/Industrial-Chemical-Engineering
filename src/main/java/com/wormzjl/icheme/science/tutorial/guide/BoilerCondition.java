package com.wormzjl.icheme.science.tutorial.guide;

import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * What a guide step asks of a boiler the player watches (steam generation batch, WP10; criterion {@code icheme:boiler_state}):
 * optionally the drum within a share of its set ({@code band}: |drum − set| at most {@code band} times the set), and
 * optionally steam leaving (the steam rate above 0, or not). A condition left out holds. The rule reads only what the
 * boiler page's published view carries (the drum pressure and the set in force at the unit's last cycle, the steam rate);
 * no Minecraft type, so it is tested on its own.
 */
public record BoilerCondition(Optional<Double> band, Optional<Boolean> steaming) {
    public BoilerCondition {
        if (band.isPresent() && !(band.get() > 0 && band.get() < 1)) throw new IllegalArgumentException("A band lies between 0 and 1 of the set");
    }

    /**
     * Whether a boiler's published view meets the condition: its drum {@code pressure} (Pa; null before the unit's first
     * cycle, which meets no band), the drum {@code set} in force (Pa) and its {@code steam} rate (kg/s).
     */
    public boolean matches(@Nullable Double pressure, double set, double steam) {
        if (steaming.isPresent() && steaming.get() != steam > 0) return false;
        return band.isEmpty() || pressure != null && set > 0 && Math.abs(pressure - set) <= band.get() * set;
    }
}
