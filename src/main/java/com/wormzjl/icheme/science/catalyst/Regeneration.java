package com.wormzjl.icheme.science.catalyst;

/**
 * A burn and the end of a catalyst (batch 2026-12-12-catalyst-records, K2.8; CATALYST_REACTOR_PLAN.md 3.4): what a burn
 * returns and what stays. The burn's chemistry (coke to carbon oxides, the sulfide's sulfur to sulfur dioxide, the heat) is
 * {@code science/combustion}'s and the reactor's; this class says what the catalyst keeps.
 */
public final class Regeneration {
    private Regeneration() {}

    /**
     * The catalyst shop's burn (CATALYST_REACTOR_PLAN.md 3.4: "fixed, safe conditions"), one condition for every item, K and h
     * (the main thread, 2026-12-12; batch 2026-12-12-catalyst-item-shop, C1.5): 50 K under the three supports' limit (773.15 K),
     * so no current support sinters; a record with a lower limit sinters by {@link Wear#sinter} as anywhere else.
     */
    public static final double SHOP_KELVIN = 723.15, SHOP_HOURS = 12;

    /** The mouth fill at which a pellet's pore mouth is closed. */
    public static final double CLOSED = 1 - 1e-9;

    /** The catalyst after a burn: its state, and its design (a chelated preparation is standard after a burn). */
    public record Burnt(CatalystDesign design, CatalystState state) {}

    /**
     * A burn of {@code hours} at {@code kelvin}: coke to 0, sulfided share to 0 (the catalyst is an oxide again), sintering
     * above the pellet's limit temperature ({@link Wear#sinter}), a chelated preparation back to standard. Metals, the mouth
     * layer and the sintered share stay; the hours on stream do not change.
     */
    public static Burnt burn(Pellet pellet, CatalystState state, double kelvin, double hours) {
        var sintered = Wear.sinter(pellet, state, kelvin, hours);
        var burnt = new CatalystState(0, sintered.nickel(), sintered.vanadium(), sintered.mouthMetal(), sintered.mouthShare(), sintered.sintered(), 0, sintered.processHours());
        var d = pellet.design();
        var design = d.preparation() == CatalystDesign.Preparation.STANDARD ? d
                : new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                        d.loadings(), d.additives(), CatalystDesign.Preparation.STANDARD, d.zeolite(), d.delivery(), d.texture());
        return new Burnt(design, burnt);
    }

    /** Whether {@code state} has closed the pore mouth of {@code pellet}: the mouth layer's mesopores are full of the metals' deposit, or no pore volume is open (to 1e-12 of it). */
    public static boolean spent(Pellet pellet, CatalystState state) {
        return Activity.of(pellet, state, 1).mouthFill() >= CLOSED || Wear.open(pellet, state) <= 1e-12 * pellet.poreVolume();
    }
}
