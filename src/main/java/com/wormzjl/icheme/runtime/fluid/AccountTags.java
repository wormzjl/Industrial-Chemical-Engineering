package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;

/**
 * An account's tags by tag id (batch 2026-11-16-solute-reaction-system, WP7a and WP7b; facts schema 37): per id kg per
 * compound of the world list, an account's debt below 0. A column station's account and a batch still's head and vent
 * accounts hold one; null states none (the account's moles at the default profile). Immutable: the arrays are copied in and
 * out. An id the current catalog lacks is kept and written back as read (a fact is never discarded).
 *
 * <p>The one conversion pair between this record and the catalog's tag axis: {@link #onAxis} and {@link #of}.
 */
public record AccountTags(SortedMap<String,double[]> byId) {
    public AccountTags {
        var copy=new TreeMap<String,double[]>();
        for(var e:Objects.requireNonNull(byId).entrySet()) {
            if(e.getKey()==null||e.getKey().isBlank()||e.getKey().length()>256)throw new IllegalArgumentException("Invalid account tag id");
            var a=e.getValue().clone();for(double x:a)if(!Double.isFinite(x))throw new IllegalArgumentException("Invalid account tag amount");
            copy.put(e.getKey(),a);
        }
        byId=Collections.unmodifiableSortedMap(copy);
    }
    /** A copy, per id its amounts. */
    @Override public SortedMap<String,double[]> byId(){var copy=new TreeMap<String,double[]>();byId.forEach((k,v)->copy.put(k,v.clone()));return copy;}
    /** Whether every array holds {@code components} amounts. */
    public boolean on(int components){for(var a:byId.values())if(a.length!=components)return false;return true;}
    /** The kg of each tag id, summed over its compounds. */
    public Map<String,Double> totals(){var out=new TreeMap<String,Double>();byId.forEach((k,v)->{double s=0;for(double x:v)s+=x;out.put(k,s);});return out;}
    @Override public boolean equals(Object o) {
        if(!(o instanceof AccountTags t)||!byId.keySet().equals(t.byId.keySet()))return false;
        for(var e:byId.entrySet())if(!Arrays.equals(e.getValue(),t.byId.get(e.getKey())))return false;
        return true;
    }
    @Override public int hashCode(){int h=0;for(var e:byId.entrySet())h+=e.getKey().hashCode()^Arrays.hashCode(e.getValue());return h;}
    @Override public String toString(){var parts=new ArrayList<String>();byId.forEach((k,v)->parts.add(k+"="+Arrays.toString(v)));return "Tags"+parts;}

    /** The tag ids already logged as unknown to the catalog. */
    private static final Set<String> UNKNOWN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    /**
     * {@code t} on {@code axis} (null stays null): a tag it does not name is 0; an id the catalog lacks is left out here (it stays
     * in the record, written back as read) and logged once.
     */
    public static TagSet onAxis(AccountTags t,TagModel axis) {
        if(t==null)return null;
        var kg=new double[axis.tagCount()][axis.carrierCount()];
        for(var e:t.byId().entrySet()) {
            int q=index(axis,e.getKey());
            if(q<0){if(UNKNOWN.add(e.getKey()))com.wormzjl.icheme.IChemE.LOGGER.warn("account status=UNKNOWN_TAG tag={}: kept in the account, not moved",e.getKey());continue;}
            var a=e.getValue();if(a.length!=axis.carrierCount())throw new IllegalArgumentException("Account tag "+e.getKey()+" of "+a.length+" compounds on a list of "+axis.carrierCount());
            kg[q]=a;
        }
        return axis.set(kg);
    }
    /** {@code set} on {@code axis} by tag id, a tag of all zeros left out; the ids of {@code previous} the catalog lacks kept as they were. */
    public static AccountTags of(TagSet set,AccountTags previous,TagModel axis) {
        var out=new TreeMap<String,double[]>();
        if(previous!=null)for(var e:previous.byId().entrySet())if(index(axis,e.getKey())<0)out.put(e.getKey(),e.getValue());
        var kg=set.kg();
        for(int q=0;q<kg.length;q++){boolean zero=true;for(double x:kg[q])if(x!=0){zero=false;break;}if(!zero)out.put(axis.tags().get(q).id(),kg[q]);}
        return new AccountTags(out);
    }
    private static int index(TagModel axis,String id){for(int q=0;q<axis.tagCount();q++)if(axis.tags().get(q).id().equals(id))return q;return -1;}
}
