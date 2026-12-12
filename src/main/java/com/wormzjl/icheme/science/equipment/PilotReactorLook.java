package com.wormzjl.icheme.science.equipment;

/**
 * The look of a trickle-bed reactor's pilot sizes, below 1 m (plan T11; the owner's pick of 2026-12-12: a vessel with
 * bolted flanged heads hung on lugs in an open steel frame with one floor and a ladder on the frame; no skirt, no top deck,
 * no platform rings). The main thread builds it from real references; until then {@link TrickleBedReactorDesign#PILOT_SIZES}
 * is empty and nothing reaches it. It reads the reactor's vertical layout from {@link TrickleBedReactorDesign.Zones}, the
 * record the large look reads.
 */
final class PilotReactorLook {
    private PilotReactorLook() {
    }

    /** Draws the pilot reactor {@code u} of zones {@code zones}. Not built yet. */
    static void build(ProcessUnit u, TrickleBedReactorDesign.Zones zones) {
        throw new IllegalStateException("the pilot look is not built yet");
    }
}
