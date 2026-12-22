package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.*;

/**
 * A desalter unit (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md}; its line side from the island cut of
 * batch 2026-11-24-test-world-desalter): a fact, keyed by the desalter's identity. One account per nozzle, in
 * {@link DesalterCut.Nozzle} order: the fluid that left one island at the nozzle and has not yet entered the vessel (an
 * inlet), or that left the vessel and has not yet entered the next island (an outlet). Then the vessel's contents, one mixed
 * holdup: its moles, its internal energy U on the network's datum (a vessel inventory's convention: its inert solids' with
 * its fluid's), its inert solids and its tags. Moles on the world list, tags by id (explicit wherever the world carries
 * tags; null on a world of none). {@code state}: the unit cycle's engine state ({@link State}), saved apart from the facts
 * and dropped on any mismatch; null for none.
 */
public record DesalterUnit(long id,List<Held> accounts,Held contents,State state) implements LoggedUnitCut.Unit<DesalterCut.Nozzle,DesalterUnit.Entry,DesalterUnit> {
    /** One nozzle's account, or the contents. */
    public record Held(Account account,SolidInventory solids,AccountTags tags) {
        public Held{Objects.requireNonNull(account);Objects.requireNonNull(solids);if(!solids.crystals().isEmpty())throw new IllegalArgumentException("A desalter account holds inert solids only");}
        static Held empty(int components){return new Held(Account.empty(components),SolidInventory.EMPTY,null);}
        /** Whether it holds nothing: no moles, no energy, no solids, no tag amount. */
        boolean empty() {
            for(double n:account.moles())if(n!=0)return false;
            if(account.energy()!=0||!solids.empty())return false;
            if(tags!=null)for(double[] a:tags.byId().values())for(double x:a)if(x!=0)return false;
            return true;
        }
    }
    /**
     * The unit cycle's engine state (plan section 5, option O-g (s1)): the next cycle's tick; the job of the table in force and
     * of each table in flight, each with the tick it was asked at and the tick it applies at (a table is a pure function of its
     * job, so a load solves each again on the worker and applies it at the same tick: no table is saved); the interface's last
     * sample; and each nozzle's log of what entered and left its account, back to the earliest tick its readers can still ask.
     */
    public record State(long nextCycle,Saved inForce,List<Saved> pending,Sample sample,List<Entry> logs) {
        public State{pending=List.copyOf(pending);logs=List.copyOf(logs);}
    }
    /** A table's job as asked at {@code tick}, applying at {@code applyAt}: the job's fields, its contents on {@code compounds}. */
    public record Saved(long tick,long applyAt,List<String> compounds,double[] moles,double energy,SolidInventory solids,AccountTags tags,
                        double pressure,double temperatureGuess,boolean powered,double oilIn,double oilOut,double waterIn,double waterOut,double wash) {
        public Saved{compounds=List.copyOf(compounds);moles=moles.clone();Objects.requireNonNull(solids);if(moles.length!=compounds.size())throw new IllegalArgumentException("A saved desalter job on another list");}
        @Override public double[] moles(){return moles.clone();}
    }
    /** The interface's sample at the cycle of {@code tick}: the free water that stood before the cycle's take, m³, the decision, m³/s, and what was drawn, m³. */
    public record Sample(long tick,double volume,double decision,double drawn) {}
    /**
     * One booking of a nozzle's account (state): an arrival into it or a gift out of it over online ticks {@code start} to
     * {@code end} (a cycle's take or credit is at one tick, {@code start == end}); its moles on the world list, energy, inert
     * solids, tags by id (null: none stated) and mass.
     */
    public record Entry(DesalterCut.Nozzle nozzle,long start,long end,boolean arrival,double[] moles,double energy,SolidInventory solids,AccountTags tags,double mass) implements LoggedUnitCut.Booking<DesalterCut.Nozzle> {
        public Entry{Objects.requireNonNull(nozzle);moles=moles.clone();Objects.requireNonNull(solids);if(end<start)throw new IllegalArgumentException("A desalter booking ends before it starts");}
        @Override public double[] moles(){return moles.clone();}
    }
    public DesalterUnit {
        accounts=List.copyOf(accounts);Objects.requireNonNull(contents);
        if(id<=0||accounts.size()!=DesalterCut.Nozzle.values().length)throw new IllegalArgumentException("A desalter unit has one account per nozzle");
        int width=accounts.getFirst().account().moles().length;
        for(var h:accounts)if(h.account().moles().length!=width||h.tags()!=null&&!h.tags().on(width))throw new IllegalArgumentException("Desalter accounts on one axis");
        if(contents.account().moles().length!=width||contents.tags()!=null&&!contents.tags().on(width))throw new IllegalArgumentException("Desalter contents on the accounts' axis");
    }
    /** A unit with its accounts and no contents nor state (a record that ends before the contents: a vessel that holds nothing). */
    public DesalterUnit(long id,List<Held> accounts){this(id,accounts,Held.empty(accounts.getFirst().account().moles().length),null);}
    /** A unit whose accounts and contents are empty, on a list of {@code components}. */
    static DesalterUnit empty(long id,int components) {
        var list=new ArrayList<Held>();for(var ignored:DesalterCut.Nozzle.values())list.add(Held.empty(components));
        return new DesalterUnit(id,list);
    }
    @Override public Held held(DesalterCut.Nozzle nozzle){return accounts.get(nozzle.ordinal());}
    @Override public DesalterUnit with(DesalterCut.Nozzle nozzle,Held held){var list=new ArrayList<>(accounts);list.set(nozzle.ordinal(),held);return new DesalterUnit(id,list,contents,state);}
    DesalterUnit withContents(Held value){return new DesalterUnit(id,accounts,value,state);}
    @Override public DesalterUnit withLogs(List<Entry> logs){return state==null?this:withState(new State(state.nextCycle(),state.inForce(),state.pending(),state.sample(),logs));}
    DesalterUnit withState(State value){return new DesalterUnit(id,accounts,contents,value);}
    /** The accounts and the contents: every place the unit holds material, for the world's totals. */
    @Override public List<Held> holdings(){var all=new ArrayList<>(accounts);all.add(contents);return all;}
}
