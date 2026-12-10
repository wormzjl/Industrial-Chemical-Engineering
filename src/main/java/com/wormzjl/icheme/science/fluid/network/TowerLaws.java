package com.wormzjl.icheme.science.fluid.network;

/**
 * A cooling tower basin's makeup and blowdown laws (steam generation batch, plan section 3.8; WP7): the boiler unit's laws
 * (plan section 3.3, {@link BoilerLaws}) on the basin. The decisions are the inventory law's ({@code InventoryControl.target}),
 * called by the runtime's loop: makeup on the basin's liquid volume, inward; blowdown on the dissolved salts the basin holds,
 * outward, the salts' flow over their concentration. This class holds the targets, the blowdown's bound and the conversions
 * ([cand] marks a candidate value). The makeup has no bound of its own (batch 2026-12-10-test-world-utilities, WP1): its line
 * sets what arrives, as a boiler's feed.
 */
public final class TowerLaws {
    private TowerLaws(){}
    /**
     * The default blowdown target, kg of dissolved salts per kg of liquid water: 550 mg/kg, 2.5 cycles of 220 mg/kg intake
     * water (owner S4), and the range a player sets [cand]. A saved 0 reads the default.
     */
    public static final double TDS_DEFAULT=550e-6,TDS_MIN=250e-6,TDS_MAX=5000e-6;
    /**
     * The blowdown's most, a share of the tower's declared water loading ({@link CoolingTower#referenceWater}) [cand]. A boiler
     * bounds its blowdown by its steam capacity; a tower has none. 0.02 of a 10 MW tower's 256 kg/s (two 8 m cells) is 5.1 kg/s, against
     * the 2.43 kg/s that holds 550 mg/kg at 2.5 cycles on the model's 3.64 kg/s of evaporation.
     */
    public static final double BLOWDOWN_SHARE=.02;
    /**
     * Water's latent heat at 25 °C, J/kg (IAPWS-IF97: 2441.7 kJ/kg): the most a fill evaporates per joule it cools, all of its
     * duty as latent heat. A difference, so no datum enters; used only for {@link #steadyMakeup}, a bound, never booked.
     */
    public static final double LATENT=2.4417e6;

    /**
     * The dissolved solids a basin's blowdown law holds, kg (the main thread's definition, 2026-12-08): {@code hardness} plus
     * {@code dissolved_salts} plus 1.648 times the chlorine of {@code salt} and of {@code hydrolysable_chloride}, all on the basin's
     * water, each in kg. A boiler's drum leaves hardness out (it precipitates in a boiling drum, {@code BoilerOperation}); a
     * basin does not boil, so its hardness stays dissolved and leaves only with the blowdown. Intake water at 110 + 110 mg/kg
     * then reads 220 mg/kg, 2.5 cycles at the default target.
     */
    public static double tds(double hardness,double dissolved,double salt,double hydrolysable) {
        return Math.max(0,hardness)+Math.max(0,dissolved)+com.wormzjl.icheme.science.solute.TagUnits.SODIUM_CHLORIDE_PER_CHLORINE*(Math.max(0,salt)+Math.max(0,hydrolysable));
    }
    /** The blowdown target of a saved value, kg/kg: the default for 0. */
    public static double target(double saved){return saved>0?saved:TDS_DEFAULT;}
    /** Whether {@code value} is a blowdown target a player may set (0 reads the default). */
    public static boolean settable(double value){return value==0||value>=TDS_MIN&&value<=TDS_MAX;}
    /** The blowdown's most, kg/s. */
    public static double mostBlowdown(CoolingTower tower){return BLOWDOWN_SHARE*tower.referenceWater();}
    /**
     * The tower's steady makeup at the most, kg/s: what its fill evaporates at its reference duty
     * ({@link CoolingTower#referenceDuty}, the declared water loading cooled 10 K), all of it as latent heat ({@link #LATENT}),
     * plus its most blowdown. A function of the tower alone, so it stands while the basin's island is held. Two 8 m cells:
     * 4.38 + 5.12 = 9.50 kg/s, against the 6.07 kg/s the model holds at 550 mg/kg ({@code CoolingTowerRuntimeTest}). The give
     * account's bound in {@code TowerCut} stands at least on it.
     */
    public static double steadyMakeup(CoolingTower tower){return tower.referenceDuty()/LATENT+mostBlowdown(tower);}
    /**
     * The basin's liquid volume the makeup holds, m³: the basin's volume, its operating depth ({@link CoolingTower#BASIN_DEPTH},
     * 1 m) over its area. Above it the liquid stands in the open vessel's overflow band, below the spill.
     */
    public static double level(CoolingTower tower){return tower.basinVolume();}
    /** The basin's level-low alarm volume, m³: {@link BoilerLaws#LEVEL_LOW_SHARE} of its level's, the boiler's rule (D2). */
    public static double levelLow(CoolingTower tower){return BoilerLaws.LEVEL_LOW_SHARE*level(tower);}
    /**
     * The blowdown rate, kg/s: the salts' flow decision ({@code InventoryControl.target} on the salts held, kg/s) over their
     * concentration {@code c} (kg per kg of liquid water), from 0 to {@link #mostBlowdown} ({@link BoilerLaws#blowdown}).
     */
    public static double blowdown(double tagFlow,double concentration,CoolingTower tower){return BoilerLaws.blowdownAtMost(tagFlow,concentration,mostBlowdown(tower));}
    /**
     * The makeup rate, kg/s, of a volume decision ({@code InventoryControl.target}, m³/s) on liquid of {@code density} kg/m³,
     * from 0 up ({@link BoilerLaws#feed}): the makeup's void regulates its valve to it, and a line that cannot carry it leaves
     * the valve fully open and the flow short.
     */
    public static double makeup(double decision,double density){return BoilerLaws.feed(decision,density);}
    /** Whether the basin is over its target with the blowdown at its most: HIGH_TDS (the boiler's rule, {@link BoilerLaws#HIGH_TDS_FACTOR}). */
    public static boolean high(double rate,double concentration,double target,CoolingTower tower) {
        return rate>=mostBlowdown(tower)*(1-1e-12)&&concentration>BoilerLaws.HIGH_TDS_FACTOR*target;
    }
    /** The blowdown that holds the basin at {@code cycles} with {@code evaporation} kg/s and no drift: {@code E/(n − 1)}, kg/s. */
    public static double steadyBlowdown(double evaporation,double cycles){return cycles>1?evaporation/(cycles-1):Double.POSITIVE_INFINITY;}
}
