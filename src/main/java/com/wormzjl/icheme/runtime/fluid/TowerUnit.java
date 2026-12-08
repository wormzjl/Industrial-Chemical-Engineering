package com.wormzjl.icheme.runtime.fluid;

import java.util.*;

/**
 * A cooling tower's makeup and blowdown (steam generation batch, plan section 3.8; WP7, mechanism M2, the main thread's
 * decision of 2026-12-08): a fact, keyed by the tower's basin identity. Four hidden port devices in the tower's port lane,
 * each a void or a generator behind a converter's valve: {@code makeupIn}, a void facing out at the MAKEUP nozzle, takes the
 * player's makeup line into the makeup account; {@code makeupGive}, a generator meeting the basin through a SPRAY inside
 * contact, gives that account into the basin (its water passes the fill); {@code blowdownTake}, a void meeting the basin
 * through a LIQUID inside contact, takes basin water into the blowdown account; {@code blowdownOut}, a generator facing out at
 * the BLOWDOWN nozzle, gives that account to the player's blowdown line. The accounts, in {@link Account} order: the fluid that
 * left one island at a port and has not yet entered the other (the account, its inert solids and its tags by id).
 */
public record TowerUnit(long id,long makeupIn,long makeupGive,long blowdownTake,long blowdownOut,List<DesalterUnit.Held> accounts) {
    /** The two accounts, in saved order. */
    public enum Account{MAKEUP,BLOWDOWN}
    public TowerUnit {
        accounts=List.copyOf(accounts);
        if(id<=0||makeupIn<=0||makeupGive<=0||blowdownTake<=0||blowdownOut<=0||accounts.size()!=Account.values().length)throw new IllegalArgumentException("A tower unit has its four ports and one account per stream");
        if(new HashSet<>(List.of(id,makeupIn,makeupGive,blowdownTake,blowdownOut)).size()!=5)throw new IllegalArgumentException("A tower unit's ports are devices of their own");
        int width=accounts.getFirst().account().moles().length;
        for(var h:accounts)if(h.account().moles().length!=width||h.tags()!=null&&!h.tags().on(width))throw new IllegalArgumentException("Tower accounts on one axis");
    }
    /** A unit whose accounts are empty, on a list of {@code components}. */
    static TowerUnit empty(long id,long makeupIn,long makeupGive,long blowdownTake,long blowdownOut,int components) {
        return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,List.of(DesalterUnit.Held.empty(components),DesalterUnit.Held.empty(components)));
    }
    DesalterUnit.Held held(Account account){return accounts.get(account.ordinal());}
    TowerUnit with(Account account,DesalterUnit.Held held){var list=new ArrayList<>(accounts);list.set(account.ordinal(),held);return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,list);}
    /** These accounts with its ports at {@code ports} (a layout refresh that registered them anew). */
    TowerUnit withPorts(long makeupIn,long makeupGive,long blowdownTake,long blowdownOut){return new TowerUnit(id,makeupIn,makeupGive,blowdownTake,blowdownOut,accounts);}
    /** Every place the unit holds material, for the world's totals. */
    List<DesalterUnit.Held> holdings(){return accounts;}
    /** Its four ports, in the order makeup in, makeup give, blowdown take, blowdown out. */
    List<Long> ports(){return List.of(makeupIn,makeupGive,blowdownTake,blowdownOut);}
    /** The account port {@code port} books into, or null for a port that is none of this unit's. */
    Account account(long port){return port==makeupIn||port==makeupGive?Account.MAKEUP:port==blowdownTake||port==blowdownOut?Account.BLOWDOWN:null;}
    /** Whether port {@code port} is a generator (it gives its account), not a void (it takes into it). */
    boolean gives(long port){return port==makeupGive||port==blowdownOut;}
}
