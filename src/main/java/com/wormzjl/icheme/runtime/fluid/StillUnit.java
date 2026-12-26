package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import java.util.Objects;

/**
 * A placed batch still's facts (batch 2026-11-09-batch-distiller, W3 and W4; BATCH_STILL_ENGINE.md): what the player built
 * and put in. Its identity is its pot's device. Saved in the fluid facts from schema 16, after the build facts.
 *
 * <ul>
 * <li>The devices the still registered: its pot (a fired reservoir), its condenser's water side, its distillate and vent
 * outlets (generators carrying the still's outlet valve) and its liquid burners (a void at FUEL); 0 for one it has not.</li>
 * <li>Its design as built: the pot's volume, heater, built-in condenser and column trays (0 for none).</li>
 * <li>The head's two accounts: what reached the head and has not yet left by DISTILLATE or VENT (moles per world component,
 * energy J, at the vapour's enthalpy as it left the pot), and their tags by id ({@link AccountTags}, facts schema 37, batch
 * 2026-11-16-solute-reaction-system WP7b; null states none: the moles at the default profile).</li>
 * <li>The fire: the heat left in the burning item (J; a solid heater), the firing (0 to 1 of the rating: the damper, the
 * burners' setting or the power setting) and the reflux valve (the reflux ratio, {@code +Infinity} closed).</li>
 * <li>Its totals: the heat into the pot (J) and the heat the condenser gave its water or the air (J).</li>
 * <li>A solid heater's item slots ({@link ItemSlots}, batch 2026-12-09-boiler-revision D7): three fuel slots, two ash slots
 * and the pit's ash under one item; null for any other heater. The first fuel slot is the saved {@code fuelStack}.</li>
 * </ul>
 */
public record StillUnit(long id,long water,long distillate,long vent,long burners,
                        double volume,BatchStill.Heater heater,boolean condenser,int stages,
                        Account head,Account venting,double burning,double firing,double reflux,double heated,double condensed,
                        ItemSlots slots,AccountTags headTags,AccountTags ventingTags) {
    /** A still whose slots hold {@code fuelStack} in the first fuel slot alone (null: no slots). */
    public StillUnit(long id,long water,long distillate,long vent,long burners,double volume,BatchStill.Heater heater,
                     boolean condenser,int stages,Account head,Account venting,double burning,double firing,double reflux,
                     double heated,double condensed,String fuelStack,AccountTags headTags,AccountTags ventingTags) {
        this(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,ItemSlots.of(fuelStack),headTags,ventingTags);
    }
    /** A still with no tags stated on its accounts. */
    public StillUnit(long id,long water,long distillate,long vent,long burners,double volume,BatchStill.Heater heater,
                     boolean condenser,int stages,Account head,Account venting,double burning,double firing,double reflux,
                     double heated,double condensed,String fuelStack) {
        this(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,fuelStack,null,null);
    }
    /** A still without the fuel field: older saved records lack it. Their pot cell owns the inventory until migration. */
    public StillUnit(long id,long water,long distillate,long vent,long burners,double volume,BatchStill.Heater heater,
                     boolean condenser,int stages,Account head,Account venting,double burning,double firing,double reflux,
                     double heated,double condensed,AccountTags headTags,AccountTags ventingTags) {
        this(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,(ItemSlots)null,headTags,ventingTags);
    }
    /** The reflux ratio a still is built with. */
    public static final double DEFAULT_REFLUX=2;
    /** The firing a still is built with: its fire or power off until the player sets it. */
    public static final double DEFAULT_FIRING=0;
    public StillUnit {
        Objects.requireNonNull(heater);Objects.requireNonNull(head);Objects.requireNonNull(venting);
        new BatchStill.Design(volume,heater,condenser,stages);
        if(id<=0||water<0||distillate<0||vent<0||burners<0)throw new IllegalArgumentException("Invalid still devices");
        if(condenser!=(distillate>0)||condenser!=(vent>0))throw new IllegalArgumentException("A still with a built-in condenser has its distillate and vent outlets, and only it");
        if(water>0&&!condenser)throw new IllegalArgumentException("Only a still's built-in condenser has a water side");
        if(burners>0&&heater!=BatchStill.Heater.LIQUID)throw new IllegalArgumentException("Only a liquid-fired still has burners");
        if(head.moles().length!=venting.moles().length)throw new IllegalArgumentException("A still's accounts share a basis");
        if(headTags!=null&&!headTags.on(head.moles().length)||ventingTags!=null&&!ventingTags.on(venting.moles().length))throw new IllegalArgumentException("A still's account tags on its basis");
        if(!(burning>=0)||!Double.isFinite(burning)||!(firing>=0&&firing<=1)||!(reflux>=0)||Double.isNaN(reflux)
                ||!Double.isFinite(heated)||!(heated>=0)||!Double.isFinite(condensed))throw new IllegalArgumentException("Invalid still settings");
    }
    /** A still with no tags stated on its accounts. */
    public StillUnit(long id,long water,long distillate,long vent,long burners,double volume,BatchStill.Heater heater,boolean condenser,int stages,
                     Account head,Account venting,double burning,double firing,double reflux,double heated,double condensed) {
        this(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,(ItemSlots)null,null,null);
    }
    /** A still as built: empty accounts, its fire out, the valve at {@link #DEFAULT_REFLUX}. */
    public static StillUnit built(long id,long water,long distillate,long vent,long burners,BatchStill.Design design,int components) {
        return new StillUnit(id,water,distillate,vent,burners,design.volume(),design.heater(),design.condenser(),design.stages(),
                Account.empty(components),Account.empty(components),0,DEFAULT_FIRING,DEFAULT_REFLUX,0,0,design.heater()==BatchStill.Heater.SOLID?ItemSlots.EMPTY:null,null,null);
    }
    /** The first fuel slot's stack as SNBT ("" empty), null where the still has no slots. */
    public String fuelStack(){return slots==null?null:slots.first();}
    public BatchStill.Design design(){return new BatchStill.Design(volume,heater,condenser,stages);}
    public boolean closedValve(){return reflux==Double.POSITIVE_INFINITY;}
    /** The accounts' moles and energy replaced; their tags kept. */
    /**
     * This still on its refreshed layout ({@code FluidWorldAuthority.placeStill} with a former pot, batch 2026-12-09-boiler-
     * revision review): its pot {@code id} and side identities, its {@code design}'s volume, heater, condenser and stages;
     * every fact it holds kept, its accounts with their tags, its fire, firing, reflux and slots.
     */
    public StillUnit moved(long id,long water,long distillate,long vent,long burners,BatchStill.Design design){
        return new StillUnit(id,water,distillate,vent,burners,design.volume(),design.heater(),design.condenser(),design.stages(),head,venting,burning,firing,reflux,heated,condensed,slots,headTags,ventingTags);
    }
    public StillUnit withAccounts(Account head,Account venting){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,slots,headTags,ventingTags);}
    /**
     * The accounts and their tags replaced together (a rebuild onto another compound list, {@code FluidFacts.rebuild}): no
     * unit stands in between with the tags of one basis on the accounts of another, which the constructor refuses.
     */
    public StillUnit withAccounts(Account head,Account venting,AccountTags headTags,AccountTags ventingTags){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,slots,headTags,ventingTags);}
    /** The accounts' tags replaced (WP7b). */
    public StillUnit withTags(AccountTags head,AccountTags venting){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,this.head,this.venting,burning,firing,reflux,heated,condensed,slots,head,venting);}
    public StillUnit withBurning(double value){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,value,firing,reflux,heated,condensed,slots,headTags,ventingTags);}
    public StillUnit withFiring(double value){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,value,reflux,heated,condensed,slots,headTags,ventingTags);}
    public StillUnit withReflux(double value){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,value,heated,condensed,slots,headTags,ventingTags);}
    public StillUnit withTotals(double heated,double condensed){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,slots,headTags,ventingTags);}
    public StillUnit withSlots(ItemSlots value){return new StillUnit(id,water,distillate,vent,burners,volume,heater,condenser,stages,head,venting,burning,firing,reflux,heated,condensed,value,headTags,ventingTags);}
    /** Whether an account's tags must be stated before the still leaves (WP7b): none stated on moles held. */
    public boolean implicitTags(){return headTags==null&&holds(head)||ventingTags==null&&holds(venting);}
    private static boolean holds(Account a){for(double n:a.moles())if(n!=0)return true;return false;}
}
