package com.wormzjl.icheme.runtime.fluid;

import java.util.*;

/**
 * A cooling tower's makeup and blowdown (steam generation batch, plan section 3.8; WP7, mechanism M2, the main thread's
 * decision of 2026-12-08): a fact, keyed by the tower's basin identity. Four hidden port devices in the tower's port lane,
 * each a void or a generator behind a converter's valve: {@code makeupIn}, a void facing out at the MAKEUP nozzle, takes the
 * player's makeup line into the MAKEUP account; {@code makeupGive}, a generator meeting the basin through a SPRAY inside
 * contact, gives the GIVE account into the basin (its water passes the fill); {@code blowdownTake}, a void meeting the basin
 * through a LIQUID inside contact, takes basin water into the BLOWDOWN account; {@code blowdownOut}, a generator facing out at
 * the BLOWDOWN nozzle, gives the OUT account to the player's blowdown line. The unit's cycle ({@link TowerCut}) moves MAKEUP
 * whole into GIVE and BLOWDOWN whole into OUT, so each account is written by one island and the cycle (the boiler's rule).
 * The accounts, in {@link Account} order: the fluid that left one island at a port and has not yet entered the other (the
 * account, its inert solids and its tags by id). {@code state}: the cycle's engine state, saved as state, never a fact.
 */
public record TowerUnit(long id,long makeupIn,long makeupGive,long blowdownTake,long blowdownOut,List<DesalterUnit.Held> accounts,State state) {
    /** The four accounts, in saved order. */
    public enum Account{MAKEUP,GIVE,BLOWDOWN,OUT}
    /**
     * The cycle's engine state (state format 57, after the boilers'): its next cycle's tick; the makeup and blowdown rates in
     * force, kg/s; the basin's sample at the last decision (null for none); the makeup's net mass into the basin since that
     * decision, kg, signed (below 0 where more flowed back into its port than it gave), and the dissolved solids the blowdown
     * took out since then, kg; the GIVE and OUT accounts' mass as the last cycle left
     * them, kg, and the last credit to each (appended, batch 2026-12-23-tower-rest; null for none known): each
     * generator's plan gives the credit's rate and makeup ({@link UnitCut#outletRate}, {@link UnitCut#give}).
     */
    public record State(long nextCycle,double makeup,double blowdown,TowerControls.Sample sample,double given,double taken,double giveBasis,double outBasis,DesalterUnit.Held giveCredit,DesalterUnit.Held outCredit) {
        public State {
            if(!Double.isFinite(makeup)||makeup<0||!Double.isFinite(blowdown)||blowdown<0||!Double.isFinite(given)||!Double.isFinite(taken)||taken<0
                    ||!Double.isFinite(giveBasis)||giveBasis<0||!Double.isFinite(outBasis)||outBasis<0)throw new IllegalArgumentException("Invalid tower cycle state");
        }
    }
    public TowerUnit {
        accounts=List.copyOf(accounts);
        if(id<=0||makeupIn<=0||makeupGive<=0||blowdownTake<=0||blowdownOut<=0||accounts.size()!=Account.values().length)throw new IllegalArgumentException("A tower unit has its four ports and its four accounts");
        if(new HashSet<>(List.of(id,makeupIn,makeupGive,blowdownTake,blowdownOut)).size()!=5)throw new IllegalArgumentException("A tower unit's ports are devices of their own");
        int width=accounts.getFirst().account().moles().length;
        for(var h:accounts)if(h.account().moles().length!=width||h.tags()!=null&&!h.tags().on(width))throw new IllegalArgumentException("Tower accounts on one axis");
    }
    public TowerUnit(long id,long makeupIn,long makeupGive,long blowdownTake,long blowdownOut,List<DesalterUnit.Held> accounts){this(id,makeupIn,makeupGive,blowdownTake,blowdownOut,accounts,null);}
    /** A unit whose accounts are empty, on a list of {@code components}. */
    static TowerUnit empty(long id,long makeupIn,long makeupGive,long blowdownTake,long blowdownOut,int components) {
        var empty=DesalterUnit.Held.empty(components);
        return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,List.of(empty,empty,empty,empty));
    }
    DesalterUnit.Held held(Account account){return accounts.get(account.ordinal());}
    TowerUnit with(Account account,DesalterUnit.Held held){var list=new ArrayList<>(accounts);list.set(account.ordinal(),held);return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,list,state);}
    TowerUnit withState(State value){return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,accounts,value);}
    /** These accounts with its ports at new identities (a layout refresh that registered them anew). */
    TowerUnit withPorts(long makeupIn,long makeupGive,long blowdownTake,long blowdownOut){return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,accounts,state);}
    /** Every place the unit holds material, for the world's totals. */
    List<DesalterUnit.Held> holdings(){return accounts;}
    /** Its four ports, in the order makeup in, makeup give, blowdown take, blowdown out. */
    List<Long> ports(){return List.of(makeupIn,makeupGive,blowdownTake,blowdownOut);}
    /** The account port {@code port} books into, or null for a port that is none of this unit's. */
    Account account(long port){return port==makeupIn?Account.MAKEUP:port==makeupGive?Account.GIVE:port==blowdownTake?Account.BLOWDOWN:port==blowdownOut?Account.OUT:null;}
    /** Whether port {@code port} is a generator (it gives its account), not a void (it takes into it). */
    boolean gives(long port){return port==makeupGive||port==blowdownOut;}
}
