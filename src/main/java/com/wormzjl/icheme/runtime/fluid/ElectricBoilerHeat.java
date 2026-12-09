package com.wormzjl.icheme.runtime.fluid;

import java.util.HashSet;
import java.util.Set;

/**
 * An electric shell boiler's elements (steam generation batch, plan section 3.6 and 8a WP4): of the heat its firing asks over a
 * cycle, what its store gives at the elements' efficiency (0.99, {@link FluidDeviceSpec.Heater#efficiency}). The store is the
 * desalter field's pattern ({@link ElectricStores.Kind#BOILER}): the cycle reads what the store holds, draws the heat it gives
 * over the efficiency, and books that draw over the cycle it heated; a store run short stops at the next cadence. A stopped
 * store first restarts where it holds a slice of the rated draw again ({@link Heaters#powered}). NO_POWER where the firing
 * asked heat and the store gave none.
 */
final class ElectricBoilerHeat implements BoilerOperation.Heat {
    /** The share of a store's content a cycle may take (the desalter field's). */
    static final double STORE_SHARE=DesalterOperation.STORE_SHARE;

    private final ElectricStores electric;
    private final Set<Long> lacking=new HashSet<>();

    /** @param electric the world's stores; null: every element runs free (a test world with no stores) */
    ElectricBoilerHeat(ElectricStores electric){this.electric=electric;}

    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick) {
        lacking.remove(unit);
        if(!(wanted>0))return 0;
        if(electric==null)return wanted;
        if(!Heaters.powered(electric,unit)){lacking.add(unit);return 0;}
        double want=heater.drawn(wanted),content=electric.fieldJoules(unit);
        double drawn=Math.min(want,content*STORE_SHARE);
        if(!(drawn>0)){lacking.add(unit);return 0;}
        electric.bookedField(unit,drawn,content<want,tick-BoilerOperation.CYCLE_TICKS,tick);
        return drawn*heater.efficiency();
    }
    @Override public EquipmentAlarm lacked(long unit,FluidDeviceSpec.Heater heater){return lacking.contains(unit)?EquipmentAlarm.NO_POWER:null;}
}
