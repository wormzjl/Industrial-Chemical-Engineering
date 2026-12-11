package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

/**
 * The boilers' heat sources (steam generation batch, plan section 3.6 and 8a WP4): the selecting source a world installs
 * ({@link BoilerOperation#heat}), which hands each cycle's ask to its unit's heater ({@link FluidDeviceSpec.Heater}): the solid
 * grate ({@link SolidBoilerHeat}), the fuel burner ({@link FuelBoilerHeat}), the electric elements ({@link ElectricBoilerHeat}).
 * A kettle's tube side is not here: {@link BoilerOperation} hands a {@code PROCESS} drum to its kettles' source (WP5).
 */
public final class BoilerHeaters implements BoilerOperation.Heat {
    /**
     * A packaged shell boiler's stack over its drum's boiling point, K [cand]: a three-pass fire-tube boiler with no economiser
     * leaves its flue about 60 K above the water (200 to 250 °C at 10 bar).
     */
    public static final double STACK_APPROACH=60;
    /** Coal's flue water, kg per kg of dry flue gas: CH0.8 burnt with the burners' excess air [cand]. */
    public static final double COAL_WATER=Burners.waterShare(new double[]{1},new double[][]{{1,.8,0,0,0}});

    private final WorldTopologyLedger topology;
    final SolidBoilerHeat solid;
    final FuelBoilerHeat fuel;
    final ElectricBoilerHeat electric;
    /** No heat: a heater this source does not serve. */
    private static final BoilerOperation.Heat NONE=(unit,heater,wanted,tick)->0;

    /**
     * @param electric      the world's stores; null: the elements run free
     * @param world         the world's network model: its molar masses and tag model
     * @param heatingValues the world's lower heating values, J/mol, on its conserved list
     */
    public BoilerHeaters(BoilerCut cut,WorldTopologyLedger topology,ElectricStores electric,FluidThermodynamics world,double[] heatingValues) {
        this.topology=topology;
        solid=new SolidBoilerHeat(cut,topology);
        fuel=new FuelBoilerHeat(cut,topology,world.molecularWeights(),heatingValues,world.tagModel());
        this.electric=new ElectricBoilerHeat(electric);
    }
    /** Where the boilers' items come from: the heat of the next item of a unit's slots, J (0: none); no take refused for its ash. */
    public void items(java.util.function.LongToDoubleFunction take){items(take,unit->false);}
    /** Where the boilers' items come from, and whether a unit's next take is refused for its ash (D7: ASH_FULL). */
    public void items(java.util.function.LongToDoubleFunction take,java.util.function.LongPredicate blocked) {
        solid.items(new SolidBoilerHeat.Items(){
            public double take(long unit){return take.applyAsDouble(unit);}
            public boolean blocked(long unit){return blocked.test(unit);}
        });
    }
    /**
     * Where a burnt fuel goes (plan section 3.6, the flue books no stream): its SO2 through {@code releases}
     * ({@link Releases#burnt}), at the boiler's cell; and the world's {@code formulas} for the stack's water.
     */
    public void releases(Releases releases,double[][] formulas,com.wormzjl.icheme.science.solute.TagModel tags) {
        fuel.formulas(formulas);
        if(releases==null)return;
        fuel.burnt((unit,moles,held,tick)->{
            var r=topology.active().get(unit);if(r==null)return;
            releases.burnt(r.device().position(),moles,tags,held==null?null:held.kg());
        });
    }
    /**
     * Boiler {@code unit}'s stack as the flue smoke draws it (a read, as {@link PrimeMovers#flue}): its firing over its rating,
     * the stack's temperature ({@link #STACK_APPROACH} over the drum's), the flue gas, kg/s (the fuel and its combustion air,
     * {@link Burners#flueFlow}; a solid fuel's own mass left out), its water and its fuel's phase; null for an electric boiler or
     * a kettle, which have no stack. {@code reading}: the unit's last cycle (null before one: a cold stack).
     */
    public PrimeMovers.Flue flue(long unit,FluidDeviceSpec.Boiler boiler,BoilerOperation.Reading reading) {
        var h=boiler.heater();
        if(h!=FluidDeviceSpec.Heater.SOLID&&h!=FluidDeviceSpec.Heater.FUEL)return null;
        var phase=h==FluidDeviceSpec.Heater.SOLID?Burners.Fuel.SOLID:Burners.Fuel.GAS;
        double water=h==FluidDeviceSpec.Heater.SOLID?COAL_WATER:fuel.water(unit);
        if(reading==null||!(reading.firing()>0)||!Double.isFinite(reading.temperature()))return new PrimeMovers.Flue(0,Burners.AIR,0,water,phase);
        double fired=h.drawn(reading.firing()),rated=h.drawn(boiler.rating());
        double fuelFlow=h==FluidDeviceSpec.Heater.FUEL?fired/Heaters.fuelHeat(fuel.heat(unit)):0;
        return new PrimeMovers.Flue(rated>0?Math.clamp(fired/rated,0,1):0,reading.temperature()+STACK_APPROACH,Burners.flueFlow(fuelFlow,fired),water,phase);
    }
    private BoilerOperation.Heat of(FluidDeviceSpec.Heater heater) {
        return switch(heater){case SOLID->solid;case FUEL->fuel;case ELECTRIC->electric;case PROCESS,COLUMN->NONE;};
    }
    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick){return of(heater).give(unit,heater,wanted,tick);}
    @Override public double fuel(long unit,FluidDeviceSpec.Heater heater,double firing){return of(heater).fuel(unit,heater,firing);}
    @Override public EquipmentAlarm lacked(long unit,FluidDeviceSpec.Heater heater){return of(heater).lacked(unit,heater);}
    @Override public double buffer(long unit,FluidDeviceSpec.Heater heater,double rating){return of(heater).buffer(unit,heater,rating);}
}
