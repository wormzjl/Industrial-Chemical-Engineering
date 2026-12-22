package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.*;

/**
 * A boiler unit (steam generation batch, plan section 3.3 and 8a WP3 step 2; on {@link DesalterUnit}'s pattern): a fact, keyed
 * by the boiler's identity. One account per nozzle, in {@link BoilerCut.Nozzle} order: the fluid that left an island at the
 * nozzle and has not yet entered the drum (an inlet), or that left the drum and has not yet entered the next island (an
 * outlet); the fifth, RELIEF (batch 2026-12-09-boiler-revision, D4), the steam a fitted safety valve relieved that its outlet
 * pipe has not yet taken. Then the drum's contents: its water (liquid and vapour together) on the world list, its internal energy on the
 * network's datum, its inert solids and its tags by id. Then {@code scaleKg}, the {@code hardness} on its heated wall, a
 * holding of the unit counted in the world's tag totals; and {@code heatLeft}, J, the heat a solid heater's burning item has
 * still to give (0 for every other heater). {@code slots} (WP4; batch 2026-12-09-boiler-revision D7): a solid heater's item
 * slots ({@link ItemSlots}: three fuel slots, the first the saved {@code fuelStack}, two ash slots and the pit's ash under one
 * item), null where the engine owns none (every other heater, and a unit saved before the field). {@code state}: the cycle's engine state, saved apart from the facts and dropped
 * on any mismatch; null for none.
 */
public record BoilerUnit(long id,List<DesalterUnit.Held> accounts,DesalterUnit.Held contents,double scaleKg,double heatLeft,ItemSlots slots,State state) implements LoggedUnitCut.Unit<BoilerCut.Nozzle,BoilerUnit.Entry,BoilerUnit> {
    /**
     * The cycle's engine state: the next cycle's tick; the level's and the dissolved salts' last samples; the plans in force
     * (the feed's target, kg/s; the firing, W; the fuel's target, kg/s); the last cycle's credits' and takes' enthalpy over the
     * cycle, W, the firing's sums; and each nozzle's log of what entered and left its account, back to the earliest tick its
     * readers can still ask.
     */
    public record State(long nextCycle,Sample level,Sample salts,double feed,double firing,double fuel,double out,double in,List<Entry> logs) {
        public State{logs=List.copyOf(logs);}
    }
    /** A sample at the cycle of {@code tick}: what stood at the decision (m³ of liquid after the feed's take, or kg of salts before the blowdown), the decision (per s) and the cycle's own take or draw (the feed's volume, the salts blown down). */
    public record Sample(long tick,double value,double decision,double drawn) {}
    /**
     * One booking of a nozzle's account (state): an arrival into it or a gift out of it over online ticks {@code start} to
     * {@code end} (a cycle's take or credit is at one tick); its moles on the world list, energy, inert solids, tags by id
     * (null: none stated) and mass.
     */
    public record Entry(BoilerCut.Nozzle nozzle,long start,long end,boolean arrival,double[] moles,double energy,SolidInventory solids,AccountTags tags,double mass) implements LoggedUnitCut.Booking<BoilerCut.Nozzle> {
        public Entry{Objects.requireNonNull(nozzle);moles=moles.clone();Objects.requireNonNull(solids);if(end<start)throw new IllegalArgumentException("A boiler booking ends before it starts");}
        @Override public double[] moles(){return moles.clone();}
    }
    public BoilerUnit {
        accounts=List.copyOf(accounts);Objects.requireNonNull(contents);
        if(id<=0||accounts.size()!=BoilerCut.Nozzle.values().length)throw new IllegalArgumentException("A boiler unit has one account per nozzle");
        if(!(scaleKg>=0)||!Double.isFinite(scaleKg)||!(heatLeft>=0)||!Double.isFinite(heatLeft))throw new IllegalArgumentException("Invalid boiler scale or heat left");
        int width=accounts.getFirst().account().moles().length;
        for(var h:accounts)if(h.account().moles().length!=width||h.tags()!=null&&!h.tags().on(width))throw new IllegalArgumentException("Boiler accounts on one axis");
        if(contents.account().moles().length!=width||contents.tags()!=null&&!contents.tags().on(width))throw new IllegalArgumentException("Boiler contents on the accounts' axis");
    }
    /** A unit whose accounts and contents are empty, on a list of {@code components}. */
    static BoilerUnit empty(long id,int components) {
        var list=new ArrayList<DesalterUnit.Held>();for(var ignored:BoilerCut.Nozzle.values())list.add(DesalterUnit.Held.empty(components));
        return new BoilerUnit(id,list,DesalterUnit.Held.empty(components),0,0,null,null);
    }
    /** The first fuel slot's stack as SNBT ("" empty), null where the unit has no slots. */
    String fuelStack(){return slots==null?null:slots.first();}
    @Override public DesalterUnit.Held held(BoilerCut.Nozzle nozzle){return accounts.get(nozzle.ordinal());}
    @Override public BoilerUnit with(BoilerCut.Nozzle nozzle,DesalterUnit.Held held){var list=new ArrayList<>(accounts);list.set(nozzle.ordinal(),held);return new BoilerUnit(id,list,contents,scaleKg,heatLeft,slots,state);}
    BoilerUnit withContents(DesalterUnit.Held value){return new BoilerUnit(id,accounts,value,scaleKg,heatLeft,slots,state);}
    BoilerUnit withScale(double value){return new BoilerUnit(id,accounts,contents,value,heatLeft,slots,state);}
    BoilerUnit withHeatLeft(double value){return new BoilerUnit(id,accounts,contents,scaleKg,value,slots,state);}
    public BoilerUnit withSlots(ItemSlots value){return new BoilerUnit(id,accounts,contents,scaleKg,heatLeft,value,state);}
    @Override public BoilerUnit withLogs(List<Entry> logs){return state==null?this:withState(new State(state.nextCycle(),state.level(),state.salts(),state.feed(),state.firing(),state.fuel(),state.out(),state.in(),logs));}
    BoilerUnit withState(State value){return new BoilerUnit(id,accounts,contents,scaleKg,heatLeft,slots,value);}
    /** The accounts and the contents: every place the unit holds material, for the world's totals (the scale apart). */
    @Override public List<DesalterUnit.Held> holdings(){var all=new ArrayList<>(accounts);all.add(contents);return all;}
}
