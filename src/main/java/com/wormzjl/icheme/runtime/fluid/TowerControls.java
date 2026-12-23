package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.TowerLaws;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Each cooling tower basin's makeup and blowdown decisions (steam generation batch, plan section 3.8; WP7), made at the
 * control cadence on the basin's committed state: the boiler unit's laws ({@code BoilerOperation} steps 6 and 7) on the
 * basin. The last decision's sample ({@link #last}) is saved with the unit, in {@code TowerUnit.State.sample}, and
 * {@link #restore restored} at a load, so the first decision after a load pairs with it as the running world's would. The
 * basin's sample at a cycle tick that waits for its decision ({@code TowerCut}'s {@code Run.sample}) is engine state: a
 * save between that tick's booking and its cycle loses it, and that cycle keeps the rates in force.
 *
 * <p>The makeup's inventory is the basin's liquid and the water in transit to it, the unit's GIVE account (batch
 * 2026-12-10-test-world-utilities, WP1): the makeup has no bound, and what its void took reaches the basin a cycle later.</p>
 *
 * <p>Each law pairs the change of its inventory since the last sample with the flow that moved it over the same interval
 * (WP3's lesson (d), {@code BUILD_REVIEW.md}): the caller books what the actuated stream carried between the two samples
 * ({@link Booked}), never the decision in force at either end. Paired with the previous decision instead, a level loop reads
 * {@code u(k-1) - u(k) + s} for the outflow {@code s} and alternates between its clamps.</p>
 */
public final class TowerControls {
    /**
     * A basin's committed state at online tick {@code tick}, {@code seconds} of process time: its liquid's volume (m³), the
     * water it holds as liquid (kg), the dissolved salts that water holds (kg, {@code BoilerOperation}'s measure) and the
     * liquid's density (kg/m³).
     */
    public record Sample(long tick,double seconds,double liquidVolume,double liquidWater,double salts,double density) {
        /** The salts' concentration, kg per kg of liquid water; 0 for a dry basin. */
        public double concentration(){return liquidWater>0?salts/liquidWater:0;}
    }
    /**
     * What the actuated streams carried since the last sample: the makeup's net volume into the basin (m³, signed: below 0
     * where more flowed back into its port than it gave), the salts the blowdown took out (kg), and the makeup's water in
     * transit at the sample (m³): what the unit holds on its way to the basin, its GIVE account. The unit's water reaches the
     * basin a cycle after its void takes it, through GIVE (batch 2026-12-10-test-world-utilities, WP1).
     */
    public record Booked(double makeupVolume,double blowdownSalts,double transit) {
        /** A makeup that reaches the basin as its line delivers it: nothing in transit. */
        public Booked(double makeupVolume,double blowdownSalts){this(makeupVolume,blowdownSalts,0);}
        public static final Booked NONE=new Booked(0,0);
    }
    /** The rates in force until the next decision, kg/s, and the alarms the decision raises. */
    public record Decision(double makeup,double blowdown,Set<EquipmentAlarm> alarms) {
        public Decision{alarms=Set.copyOf(alarms);}
        public static final Decision NONE=new Decision(0,0,Set.of());
    }
    private final Map<Long,Sample> last=new HashMap<>();

    /**
     * Tower {@code id}'s decision on {@code now}: the makeup by the level law to {@link TowerLaws#level} (inward), the blowdown
     * by the salts law to {@code target} kg/kg (outward), each over the horizon of {@code cadence} s and the samples' spacing.
     * {@code makeupInForce}, {@code blowdownInForce}: the rates in force, kg/s, which stand while they keep the basin at its
     * sets ({@link InventoryControl#steady}).
     * {@code blowdownHeld}: the blowdown line takes nothing (BLOWDOWN_HELD; its rate is then 0, judged for HIGH_TDS first).
     * {@code makeupBuilt}: the tower has a makeup to plan; without one its rate is 0 and its level is the player's.
     */
    public Decision decide(long id,CoolingTower tower,double target,Sample now,Booked booked,double makeupInForce,double blowdownInForce,double cadence,boolean makeupBuilt,boolean blowdownHeld) {
        var before=last.get(id);
        boolean sampled=before!=null&&before.tick()<now.tick()&&now.seconds()>before.seconds();
        double elapsed=sampled?now.seconds()-before.seconds():cadence;
        double horizon=InventoryControl.horizon(cadence,elapsed,cadence);
        var alarms=EnumSet.noneOf(EquipmentAlarm.class);
        // The blowdown: the salts' flow over their concentration, paired with the salts the blowdown took since the last sample.
        double c=now.concentration(),blowdown=0;
        if(now.liquidWater()>0) {
            double flow=InventoryControl.steady(Math.max(0,now.salts()),target*now.liquidWater(),sampled?Math.max(0,booked.blowdownSalts())/elapsed:0,
                    sampled?Math.max(0,before.salts()):Double.NaN,elapsed,horizon,true,blowdownInForce*c);
            blowdown=TowerLaws.blowdown(flow,c,tower);
        }
        if(TowerLaws.high(blowdown,c,target,tower))alarms.add(EquipmentAlarm.HIGH_TDS);
        if(blowdownHeld){alarms.add(EquipmentAlarm.BLOWDOWN_HELD);blowdown=0;}
        // The makeup: the level law on the liquid's volume, paired with the makeup's volume since the last sample. The water in
        // transit (GIVE) will reach the basin over the next cycle whatever the law decides, so it counts in the inventory the law
        // holds: both samples shift by it, the balance (the outflow estimate) stays the basin's, and only the error sees it. A
        // law that left it out asked the deficit again each cycle until the water arrived, and a line that outran the give
        // port's run piled it in GIVE: an empty 432 m³ basin on a 0.2 m line stood 82 % over its level, 185 mm under the spill
        // (batch 2026-12-10-test-world-utilities, WP1). At a steady load the basin stands what GIVE keeps, one
        // and a quarter to two cycles of makeup, under its level.
        double makeup=0;
        if(makeupBuilt) {
            double transit=Double.isFinite(booked.transit())?Math.max(0,booked.transit()):0;
            double density=now.density()>0?now.density():1000;
            double decision=InventoryControl.steady(Math.max(0,now.liquidVolume())+transit,TowerLaws.level(tower),sampled?booked.makeupVolume()/elapsed:0,
                    sampled?Math.max(0,before.liquidVolume())+transit:Double.NaN,elapsed,horizon,false,makeupInForce/density);
            makeup=TowerLaws.makeup(decision,density);
            // LEVEL_LOW, a plain level alarm (the owner's decision D2, batch 2026-12-10-test-world-utilities): the liquid below
            // 0.9 of its level's volume, whatever flows in. A tower without a makeup line holds the player's level and raises none.
            if(now.liquidVolume()<TowerLaws.levelLow(tower))alarms.add(EquipmentAlarm.LEVEL_LOW);
        }
        last.put(id,now);
        return new Decision(makeup,blowdown,alarms);
    }
    /** Tower {@code id}'s last sample, or null. */
    public Sample last(long id){return last.get(id);}
    /** Restores tower {@code id}'s last sample from saved state (null: none). */
    public void restore(long id,Sample sample){if(sample==null)last.remove(id);else last.put(id,sample);}
    /** Forgets tower {@code id}'s last sample (it was removed, or its island rebuilt): its next decision acts on its error alone. */
    public void forget(long id){last.remove(id);}
}
