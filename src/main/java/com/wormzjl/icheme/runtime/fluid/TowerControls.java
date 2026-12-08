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
     * What the actuated streams carried since the last sample: the makeup's net volume in (m³, signed: below 0 where more
     * flowed back into its port than it gave) and the salts the blowdown took out (kg).
     */
    public record Booked(double makeupVolume,double blowdownSalts) {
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
     * {@code blowdownHeld}: the blowdown line takes nothing (BLOWDOWN_HELD; its rate is then 0, judged for HIGH_TDS first).
     * {@code makeupBuilt}: the tower has a makeup to plan; without one its rate is 0 and its level is the player's.
     */
    public Decision decide(long id,CoolingTower tower,double target,Sample now,Booked booked,double cadence,boolean makeupBuilt,boolean blowdownHeld) {
        var before=last.get(id);
        boolean sampled=before!=null&&before.tick()<now.tick()&&now.seconds()>before.seconds();
        double elapsed=sampled?now.seconds()-before.seconds():cadence;
        double horizon=InventoryControl.horizon(cadence,elapsed,cadence);
        var alarms=EnumSet.noneOf(EquipmentAlarm.class);
        // The blowdown: the salts' flow over their concentration, paired with the salts the blowdown took since the last sample.
        double c=now.concentration(),blowdown=0;
        if(now.liquidWater()>0) {
            double flow=InventoryControl.target(Math.max(0,now.salts()),target*now.liquidWater(),sampled?Math.max(0,booked.blowdownSalts())/elapsed:0,
                    sampled?Math.max(0,before.salts()):Double.NaN,elapsed,horizon,true);
            blowdown=TowerLaws.blowdown(flow,c,tower);
        }
        if(TowerLaws.high(blowdown,c,target,tower))alarms.add(EquipmentAlarm.HIGH_TDS);
        if(blowdownHeld){alarms.add(EquipmentAlarm.BLOWDOWN_HELD);blowdown=0;}
        // The makeup: the level law on the liquid's volume, paired with the makeup's volume since the last sample.
        double makeup=0;
        if(makeupBuilt) {
            double decision=InventoryControl.target(Math.max(0,now.liquidVolume()),TowerLaws.level(tower),sampled?booked.makeupVolume()/elapsed:0,
                    sampled?Math.max(0,before.liquidVolume()):Double.NaN,elapsed,horizon,false);
            double density=now.density()>0?now.density():1000;
            makeup=TowerLaws.makeup(decision,density,tower);
            if(now.liquidVolume()<.9*TowerLaws.level(tower)&&makeup>=TowerLaws.mostMakeup(tower)*(1-1e-12))alarms.add(EquipmentAlarm.LEVEL_LOW);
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
