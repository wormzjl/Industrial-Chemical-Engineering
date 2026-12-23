package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.HashMap;
import java.util.Map;

/**
 * A fuel-fired shell boiler's burner (steam generation batch, plan sections 3.3 and 3.6, 8a WP4). Its fuel arrives at the FUEL
 * nozzle's account (BULK 1, a void at 1.5 bar) at the rate the last cycle planned ({@link #fuel}, less what the account still
 * holds), and each cycle that asks heat burns of the account what its firing asks, the heat it wants over the efficiency over the
 * fuel's heating value, at most the account (fuel that gives no heat leaves whole, NOT_COMBUSTIBLE); the rest stays on it:
 * <ul>
 * <li>the heat into the drum is the burner's efficiency (0.85, {@link FluidDeviceSpec.Heater#efficiency}) times the fuel's lower
 * heating value ({@link Burners#perKilogram} on the network's values, the burners' call) times its mass: the heating value is on
 * no energy account (as every burner's);</li>
 * <li>the account's moles, fluid energy, inert solids and tags leave the world, booked as destroyed
 * ({@link WorldTopologyLedger#destroyed}), so the ledger's closure holds;</li>
 * <li>what burnt goes to the stack ({@link Burnt}: its SO2, {@code Releases.burnt}).</li>
 * </ul>
 * The fuel target is the firing over the efficiency over the last fuel's heat ({@link #heat}: after a load, the saved FUEL
 * account's at its heating value; methane's while the account holds none and none has burnt, {@link Heaters#fuelHeat}). NO_FUEL where the firing asked heat and the account held no fuel;
 * NOT_COMBUSTIBLE (the fired heater's alarm for the same state) where it held fuel that gave no heat; a cycle that asks no
 * heat leaves the account as it stands. The account is the burner's buffer (batch 2026-12-09-boiler-revision, D9): it holds
 * {@link #buffer}, one minute of rated firing, and the cycle asks for what it lacks over a minute beside what the firing needs.
 */
final class FuelBoilerHeat implements BoilerOperation.Heat {
    /** What a unit burnt at its cycle: its moles on the world axis and its tags (null: none), at online tick {@code tick}. */
    @FunctionalInterface interface Burnt{void burnt(long unit,double[] moles,TagSet tags,long tick);}

    private final BoilerCut cut;
    private final WorldTopologyLedger topology;
    private final double[] weights,heatingValues;
    private final TagModel tags;
    private Burnt burnt=(unit,moles,tags,tick)->{};
    /** Each unit's last fuel's heat, J/kg (state: after a load, rebuilt from the FUEL account, {@link #heat}). */
    private final Map<Long,Double> heats=new HashMap<>();
    /** Each unit's last fuel's flue water, kg per kg of dry flue gas (state, a read for the stack; rebuilt as {@link #heat}). */
    private final Map<Long,Double> waters=new HashMap<>();
    /** Atoms of C, H, N, O, S per molecule on the world list (the stack's water); null: methane's water. */
    private double[][] formulas;
    /** Each unit's lack at its last cycle that asked heat: NO_FUEL or NOT_COMBUSTIBLE (state, the cycle's). */
    private final Map<Long,EquipmentAlarm> lacking=new HashMap<>();

    /**
     * @param weights       the world's molar masses, kg/mol, on its conserved list
     * @param heatingValues the world's lower heating values, J/mol, on the same list ({@code MaterialCatalog.heatingValues})
     * @param tags          the world's tag model
     */
    FuelBoilerHeat(BoilerCut cut,WorldTopologyLedger topology,double[] weights,double[] heatingValues,TagModel tags) {
        if(weights.length!=heatingValues.length)throw new IllegalArgumentException("Fuel heat basis mismatch");
        this.cut=cut;this.topology=topology;this.weights=weights.clone();this.heatingValues=heatingValues.clone();this.tags=tags;
    }
    /** Where what a unit burnt goes (by default nowhere). */
    void burnt(Burnt value){burnt=java.util.Objects.requireNonNull(value);}
    /** The world's formulas, for the stack's water ({@link Burners#waterShare}). */
    void formulas(double[][] value){formulas=value==null?null:value.clone();}
    /** Unit {@code unit}'s last fuel's flue water, kg per kg dry: after a load the FUEL account's ({@link #heat}); methane's before its first. */
    double water(long unit){rebuild(unit);return waters.getOrDefault(unit,Burners.METHANE_WATER);}
    /**
     * Unit {@code unit}'s last fuel's heat, J/kg. The value is state: after a load (or before the first burn) it is rebuilt
     * from the saved FUEL account, its composition at the network's heating values (the fuel the next cycle burns), or, where
     * the account is empty (a cycle that asked as much as it held burnt it all, the line refills it as its island books), from the last burn in the
     * account's saved log; 0 while neither holds fuel that gives heat.
     */
    double heat(long unit){rebuild(unit);return heats.getOrDefault(unit,0.);}
    /** Rebuilds unit {@code unit}'s last fuel's heat and flue water from its FUEL account where no burn has set them. */
    private void rebuild(long unit) {
        if(heats.containsKey(unit))return;
        var m=cut.unit(unit).held(BoilerCut.Nozzle.FUEL).account().moles();
        if(m.length!=weights.length||!(PortAccounts.mass(weights,m)>BoilerCut.TRACE_KG))m=cut.lastTaken(unit,BoilerCut.Nozzle.FUEL);
        if(m==null||m.length!=weights.length||!(PortAccounts.mass(weights,m)>BoilerCut.TRACE_KG))return;
        double perKilogram=Burners.perKilogram(m,weights,heatingValues);
        if(!(perKilogram>0))return;
        heats.put(unit,perKilogram);
        if(formulas!=null&&formulas.length==weights.length)waters.put(unit,Burners.waterShare(m,formulas));
    }

    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick) {
        lacking.remove(unit);
        if(!(wanted>0))return 0;
        var f=cut.asOf(unit,BoilerCut.Nozzle.FUEL,tick);
        double kg=PortAccounts.mass(weights,f.moles());
        if(!(kg>BoilerCut.TRACE_KG)){lacking.put(unit,EquipmentAlarm.NO_FUEL);return 0;}
        double perKilogram=Burners.perKilogram(f.moles(),weights,heatingValues);
        // What the firing asks, kg: its heat over the efficiency over the heating value; one share of the account's moles, energy,
        // solids and tags, the whole account where it asks as much or more (or the fuel gives no heat: it leaves whole).
        double share=perKilogram>0?wanted/(heater.efficiency()*perKilogram)/kg:1;
        var moles=f.moles();double energy=f.energy();var solids=f.solids();var tagged=f.tags();
        if(share<1) {
            moles=moles.clone();for(int i=0;i<moles.length;i++)moles[i]*=share;
            energy*=share;solids=solids.empty()?solids:solids.scale(share);
            if(tagged!=null){var t=tagged.kg();for(var row:t)for(int i=0;i<row.length;i++)row[i]*=share;tagged=tags.adopt(t);}
        }
        cut.moved(unit,BoilerCut.Nozzle.FUEL,tick,false,moles,energy,solids,tagged);
        topology.destroyed(new DesalterUnit.Held(new Account(moles,energy),solids,tagged==null?null:AccountTags.of(tagged,null,tags)));
        burnt.burnt(unit,moles,tagged,tick);
        if(!(perKilogram>0)){lacking.put(unit,EquipmentAlarm.NOT_COMBUSTIBLE);return 0;}
        heats.put(unit,perKilogram);
        if(formulas!=null&&formulas.length==weights.length)waters.put(unit,Burners.waterShare(moles,formulas));
        return heater.efficiency()*perKilogram*PortAccounts.mass(weights,moles);
    }
    @Override public double fuel(long unit,FluidDeviceSpec.Heater heater,double firing) {
        return heater==FluidDeviceSpec.Heater.FUEL&&firing>0?heater.drawn(firing)/Heaters.fuelHeat(heat(unit)):0;
    }
    @Override public EquipmentAlarm lacked(long unit,FluidDeviceSpec.Heater heater){return lacking.get(unit);}
    /**
     * The burner's fuel buffer, kg (batch 2026-12-09-boiler-revision, D9, plan 2.4): one minute of rated firing in heating
     * value ({@link Burners#RESERVE_SECONDS}, as the fired heaters' reserve), the rating over the efficiency over the last
     * fuel's heat ({@link #heat}; methane's before the first). 0.94 GJ on a 13.3 MW boiler: 22 kg of oil at 42 MJ/kg.
     */
    @Override public double buffer(long unit,FluidDeviceSpec.Heater heater,double rating) {
        return heater==FluidDeviceSpec.Heater.FUEL&&rating>0?Burners.RESERVE_SECONDS*heater.drawn(rating)/Heaters.fuelHeat(heat(unit)):0;
    }
}
