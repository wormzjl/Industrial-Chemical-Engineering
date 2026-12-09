package com.wormzjl.icheme.runtime.fluid;

import java.util.HashSet;
import java.util.Set;

/**
 * A solid-fired shell boiler's grate (steam generation batch, plan section 3.6 and 8a WP4; the batch still's solid fire, through
 * {@link Heaters#refill}): of the heat its firing asks over a cycle, the fuel's heat over the grate's efficiency (0.75,
 * {@link FluidDeviceSpec.Heater#efficiency}) is drawn from the heat left in its burning item ({@link BoilerUnit#heatLeft}, a
 * fact), which takes items from its slot while it holds less than the cycle draws. An item's heat is its solid fuel record's
 * ({@code SolidFuelCatalog.energy}, through the slot). The heat drawn leaves the world as the item did: it is on no energy
 * account (as the still's). NO_FUEL where the firing asked heat and no item gave any; ASH_FULL instead where its slots hold
 * fuel whose next take the ash pit refuses (batch 2026-12-09-boiler-revision D7).
 */
final class SolidBoilerHeat implements BoilerOperation.Heat {
    /**
     * A boiler's item slots: the heat of the next item taken from unit {@code unit}'s slots, J (0: none, or the take refused);
     * whether the next take is refused for its ash (D7).
     */
    interface Items{double take(long unit);default boolean blocked(long unit){return false;}}

    private final BoilerCut cut;
    private final WorldTopologyLedger topology;
    private Items items=unit->0;
    private final Set<Long> lacking=new HashSet<>();

    SolidBoilerHeat(BoilerCut cut,WorldTopologyLedger topology){this.cut=cut;this.topology=topology;}
    /** Where the boilers' items come from (by default nowhere). */
    void items(Items value){items=java.util.Objects.requireNonNull(value);}

    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick) {
        lacking.remove(unit);
        if(!(wanted>0))return 0;
        double drawn=heater.drawn(wanted);
        double burning=Heaters.refill(cut.unit(unit).heatLeft(),drawn,()->items.take(unit));
        double used=Math.min(burning,drawn);
        // Taking an item may also move the unit's slot fact: read the unit again.
        topology.boiler(cut.unit(unit).withHeatLeft(Math.max(0,burning-used)));
        if(!(used>0)){lacking.add(unit);return 0;}
        return used*heater.efficiency();
    }
    @Override public EquipmentAlarm lacked(long unit,FluidDeviceSpec.Heater heater){return !lacking.contains(unit)?null:items.blocked(unit)?EquipmentAlarm.ASH_FULL:EquipmentAlarm.NO_FUEL;}
}
