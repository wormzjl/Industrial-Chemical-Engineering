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

    /**
     * The ratio of the free metal carriers' diameter to the mouth pore at which a pore mouth counts as plugged, λ* (the main
     * thread's choice, 2026-12-22, unsourced): there the hindrance (1 − λ)^3.5 leaves the free carriers 3.2e-4 of their
     * diffusivity. The deposit alone never closes a mouth: it stops when the mouth meets the carriers' diameter, so the fill's
     * ceiling is 1 − (d / core)². On the shop's residue test the plug's hour moves from 10 500 h at 0.7 to 11 000 h at 0.9
     * (SPENT_RULE_REVIEW.md).
     */
    public static final double PLUG_RATIO = .9;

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

    /**
     * The free metal carriers' diameter, m: the smallest fixed size of the {@code demetallation} records in {@code reactions}
     * (the records the bed solve hands to {@link Wear}); 0 where none has one, and then no mouth plugs by its metals.
     */
    public static double freeCarrier(java.util.List<com.wormzjl.icheme.science.reaction.Reaction> reactions) {
        double least = Double.POSITIVE_INFINITY;
        for (var r : reactions)
            if (r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Catalytic law
                    && law.family() == com.wormzjl.icheme.science.reaction.Reaction.Catalytic.Family.DEMETALLATION && !law.size().ownMolecule())
                least = Math.min(least, law.size().diameterMetres());
        return Double.isFinite(least) ? least : 0;
    }

    /**
     * Whether the pore mouth of {@code pellet} in {@code state}, as it stands (coke and deposit), is plugged to free metal carriers
     * of {@code freeCarrier} metres: the mouth pore at most {@code freeCarrier / }{@link #PLUG_RATIO}, or no pore volume open (to
     * 1e-12 of it). The state alone: no hours, no temperature.
     */
    public static boolean plugged(Pellet pellet, CatalystState state, double freeCarrier) {
        return Activity.of(pellet, state, 1).mouthPore() <= freeCarrier / PLUG_RATIO || Wear.open(pellet, state) <= 1e-12 * pellet.poreVolume();
    }

    /**
     * Whether {@code state} is spent: what the shop's burn ({@link #SHOP_KELVIN}, {@link #SHOP_HOURS}) leaves is still
     * {@link #plugged}, so a burn cannot open it.
     */
    public static boolean spent(Pellet pellet, CatalystState state, double freeCarrier) {
        return plugged(pellet, burn(pellet, state, SHOP_KELVIN, SHOP_HOURS).state(), freeCarrier);
    }
}
