package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.BoilerTable;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.solute.TagUnits;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * The boiler units' cycles (steam generation batch, plan section 3.3 "The cycle" and "Laws"; WP3 step 6). A boiler's drum is no
 * node of any island: its contents are its water, energy, tags and inert solids ({@link BoilerUnit#contents}). Every
 * {@link #CYCLE_TICKS} of committed online time, once the islands of its nozzles have booked through the cycle's tick and the
 * world's steam table is in ({@link BoilerTable}, built on a worker), a cycle runs on the server thread, arithmetic only:
 * <ol>
 * <li>it takes the feed account whole into the drum (a compound that is not water passes on to the steam account, Q6 A);</li>
 * <li>it adds the heat: the firing planned at the last cycle, as its heat source gives it ({@link Heat});</li>
 * <li>it closes the drum on the table;</li>
 * <li>it releases steam by the release law into the steam account, at {@code h_g} of the release floor (Q1 B);</li>
 * <li>κ of the hardness the steam leaves behind moves from the drum's tags to the scale;</li>
 * <li>it blows down by the blowdown law into the blowdown account: drum liquid at {@code h_f} with its share of every tag and
 * solid; none while the low-low trip stands (the last decision's level below {@link BoilerLaws#lowLow}), as the firing;</li>
 * <li>it plans the next cycle: the feed's target, the firing;</li>
 * <li>it hands the wall the drum's saturated liquid and the mid-wall metal temperature ({@link Integrity#unitBooked}).</li>
 * </ol>
 * Mass, components, tags and energy move between the drum and the accounts, or arrive as heat: exact by construction, since
 * each credit is debited at the very enthalpy it states. The table's error shows only in the drum's pressure and temperature.
 */
public final class BoilerOperation implements LoggedUnitCut.Cycles {
    /** A cycle each 5 s of online time, the desalter's. */
    public static final int CYCLE_TICKS=PortAccounts.CYCLE_TICKS;
    /** The notices a unit's status names. */
    public static final String OTHER_COMPOUNDS="OTHER COMPOUNDS",SET_REFUSED="SET PRESSURE REFUSED",NO_TABLE="NO STEAM TABLE";

    /** Where the steam table is built: on a worker, handed back on the server thread (null: the worker did not finish it). */
    public interface Tables{boolean submit(FluidThermodynamics model,Consumer<BoilerTable> done);}
    /** Builds the table at once on the calling thread: a test world's, or a world with no worker service. */
    public static final Tables INLINE=(model,done)->{done.accept(BoilerTable.of(model));return true;};
    /**
     * A boiler's heat source: of {@code wanted} J over the cycle ending at {@code tick}, what it gives, J. A fired or electric
     * drum's planned firing; a kettle's tube side ({@link KettleHeat}). The test boiler's source is free.
     */
    public interface Heat{
        double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick);
        /** The fuel the next cycle asks at the FUEL nozzle for a firing of {@code firing} W, kg/s: a fuel heater's (WP4); 0 for every other. */
        default double fuel(long unit,FluidDeviceSpec.Heater heater,double firing){return 0;}
        /**
         * What the last {@link #give} at unit {@code unit} lacked (WP4, the still's rule): NO_FUEL where it asked fuel or items and
         * got none, NO_POWER where it asked power and got none; null for nothing, and for a source that gave part of what it asked.
         */
        default EquipmentAlarm lacked(long unit,FluidDeviceSpec.Heater heater){return null;}
        /**
         * Whether unit {@code unit}'s source has booked through {@code tick}, so its cycle there may take what it gave: a source
         * on a process island ({@link KettleHeat}: the kettle's tube island) waits for it. A cycle waits for its source as for
         * its ports ({@link #portsThrough}). True by default: a fired or electric drum's firing is the cycle's own plan.
         */
        default boolean through(long unit,FluidDeviceSpec.Heater heater,long tick){return true;}
        /**
         * The fuel a heater keeps in its FUEL account at the {@code rating} W of its drum, kg (batch 2026-12-09-boiler-revision,
         * D9): a fuel burner's one minute of rated firing in heating value ({@link FuelBoilerHeat#buffer}); 0 for every other.
         */
        default double buffer(long unit,FluidDeviceSpec.Heater heater,double rating){return 0;}
    }
    /** A free source: every fired or electric drum gets what its firing asks; a kettle gets nothing (its tubes are {@link KettleHeat}). */
    public static final Heat FREE=(unit,heater,wanted,tick)->heater.fired()?wanted:0;

    private final BoilerCut cut;
    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final FluidThermodynamics water;
    private final List<String> axis;private final double[] weights;private final TagModel tags;
    private final int waterIndex,hardness,dissolved,salt,hydrolysable;
    private Tables tables=INLINE;
    private Heat heat=FREE;
    /** A kettle's heat source (WP5): its tube side's heat in transit, and the bath its tube side reads. */
    private final KettleHeat kettles;
    /**
     * A column's pumparound kettles' heat source (WP6, {@link PumparoundKettleHeat}), and the units it serves: a kettle in steam
     * service whose shell a running column holds as a pumparound's side. By default none.
     */
    private Heat columns=FREE;private java.util.function.LongPredicate columnServes=unit->false;
    private Integrity integrity;
    private BoilerTable table;
    private boolean tableAsked;

    /** One unit's run (state). */
    static final class Run {
        final long unit;long nextCycle;
        BoilerUnit.Sample level,salts;
        /**
         * The plans in force: the feed, kg/s; the firing, W; the fuel, kg/s. The last cycle's credits' and takes' enthalpy over
         * the cycle, W, above the drum's marginal energy at its set ({@link BoilerLaws#firing}).
         */
        double feed,firing,fuel,out,in;
        /** The last cycle's readings (not saved: a view's, until the next cycle). */
        Reading reading;
        List<String> notices=List.of();
        Set<EquipmentAlarm> alarms=EnumSet.noneOf(EquipmentAlarm.class);
        Run(long unit,long nextCycle){this.unit=unit;this.nextCycle=nextCycle;}
    }
    private final Map<Long,Run> runs=new TreeMap<>();
    private boolean booked,cycling;
    /** Work a worker handed back, run on the server thread at the next decision point or cycle. */
    private final java.util.concurrent.ConcurrentLinkedQueue<Runnable> handed=new java.util.concurrent.ConcurrentLinkedQueue<>();
    /**
     * A table source that builds on a worker of the common pool and hands the table back on the server thread (the next
     * decision point or due cycle): a pure function of the model, so its timing moves only when the first cycle runs.
     */
    public Tables worker() {
        return (model,done)->{
            java.util.concurrent.CompletableFuture.supplyAsync(()->BoilerTable.of(model)).whenComplete((built,failure)->handed.add(()->done.accept(failure==null?built:null)));
            return true;
        };
    }
    private void drain(){for(Runnable r;(r=handed.poll())!=null;)r.run();}

    BoilerOperation(BoilerCut cut,WorldTopologyLedger topology,IslandCoordinator coordinator,LongFunction<Long> owner,FluidThermodynamics world) {
        this.cut=cut;this.topology=topology;this.coordinator=coordinator;this.owner=owner;
        water=world.on(List.of());
        axis=List.copyOf(world.components());weights=world.molecularWeights();tags=world.tagModel();waterIndex=axis.indexOf(CubicPhaseEvaluator.WATER);
        hardness=tags.indexOf(BoilerCut.SCALE_TAG);dissolved=tags.indexOf("dissolved_salts");salt=tags.indexOf("salt");hydrolysable=tags.indexOf("hydrolysable_chloride");
        kettles=new KettleHeat(topology,coordinator,water);
    }
    /** Where this world's steam table is built (by default at once, on the calling thread). */
    public void tables(Tables value){tables=Objects.requireNonNull(value);}
    /** The kettles in steam service: their heat source and the bath their tube sides read (WP5). */
    public KettleHeat kettles(){return kettles;}
    /** Where this world's fired and electric boilers take their heat (by default a free source); a kettle's is {@link #kettles}. */
    public void heat(Heat value){heat=Objects.requireNonNull(value);}
    /** Where the drums a column's pumparound heats take their heat ({@code value}), and which units those are ({@code serves}): WP6. */
    public void columns(Heat value,java.util.function.LongPredicate serves){columns=Objects.requireNonNull(value);columnServes=Objects.requireNonNull(serves);}
    /** Where the drums' walls wear; null: they do not. */
    void integrity(Integrity value){integrity=value;}
    /** The steam table's model: water alone, on the world's package. */
    public FluidThermodynamics tableModel(){return water;}
    private SimulationTime time(){return coordinator.time();}
    private boolean tagged(){return tags.tagCount()>0;}

    // ---------------- runs ----------------

    @Override public Run unit(long boiler) {
        var r=runs.get(boiler);if(r!=null)return r;
        r=restore(boiler);runs.put(boiler,r);schedule();
        return r;
    }
    @Override public boolean cycledThrough(long boiler,long tick){return unit(boiler).nextCycle>tick;}
    @Override public long nextCycle(long boiler){var r=runs.get(boiler);return r==null?Long.MAX_VALUE:r.nextCycle;}
    /**
     * Unit {@code boiler}'s next cycle's tick for a replay's bound (BoilerCut#replayThrough), read without restoring its run:
     * the run's, else its saved state's (what a restore gives), else none. A certified port island has one of them (a slice
     * restores the run first), and the value moves only at a cycle, which re-weighs the port islands.
     */
    @Override public long cycleDue(long boiler){var r=runs.get(boiler);if(r!=null)return r.nextCycle;var u=topology.boiler(boiler);var s=u==null?null:u.state();return s==null?Long.MAX_VALUE:s.nextCycle();}
    @Override public void forget(long boiler){runs.remove(boiler);kettles.forget(boiler);}
    /** Inlet {@code nozzle}'s plan in force for boiler {@code boiler}, kg/s: the feed's target, or the fuel's. */
    double inletPlan(long boiler,BoilerCut.Nozzle nozzle){var r=unit(boiler);return nozzle==BoilerCut.Nozzle.FEEDWATER?r.feed:nozzle==BoilerCut.Nozzle.FUEL?r.fuel:0;}
    private Run restore(long boiler) {
        var u=topology.boiler(boiler);var s=u==null?null:u.state();
        if(s==null)return new Run(boiler,PortAccounts.cycleAfter(coordinator.now()));
        var r=new Run(boiler,PortAccounts.cycleAt(s.nextCycle()));
        r.level=s.level();r.salts=s.salts();r.feed=s.feed();r.firing=s.firing();r.fuel=s.fuel();r.out=s.out();r.in=s.in();
        cut.restore(boiler,s.logs());
        return r;
    }
    private void save(Run r) {
        topology.boiler(cut.unit(r.unit).withState(new BoilerUnit.State(r.nextCycle,r.level,r.salts,r.feed,r.firing,r.fuel,r.out,r.in,cut.logs(r.unit))));
    }

    // ---------------- the schedule ----------------

    private void schedule() {
        long now=coordinator.now(),next=Long.MAX_VALUE;
        for(var r:runs.values())next=Math.min(next,r.nextCycle>now?r.nextCycle:now+CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.BOILER_CYCLE,next,this::due);
    }
    @Override public void booked(){booked=true;}
    @Override public void decide() {
        if(cycling)return;
        drain();
        if(booked){booked=false;due();}
        kettles.flush();
    }
    private void due() {
        if(cycling)return;cycling=true;
        try {
            long now=coordinator.now();
            for(var r:List.copyOf(runs.values())) {
                if(runs.get(r.unit)!=r)continue;
                // A kettle's cycle waits for its tube island too, and restates the bath its tube side reads (WP5, KettleHeat).
                while(r.nextCycle<=now&&portsThrough(r,r.nextCycle)&&tableIn()){long tick=r.nextCycle;cycle(r,tick);kettles.cycled(r.unit,tick,r.reading,table);r.nextCycle+=CYCLE_TICKS;save(r);cut.cycled(r.unit,tick);}
            }
        } finally{cycling=false;}
        schedule();
    }
    /** Whether unit {@code r}'s port islands and its heat source ({@link Heat#through}) have booked through {@code tick}. */
    private boolean portsThrough(Run r,long tick) {
        for(var n:BoilerCut.Nozzle.values()){Long island=owner.apply(BoilerCut.identity(r.unit,n,true));if(island!=null&&!coordinator.through(island,tick))return false;}
        var reg=topology.active().get(r.unit);var b=reg==null?null:reg.spec().boiler();
        return b==null||source(r.unit,b.heater()).through(r.unit,b.heater(),tick);
    }
    /**
     * The heat source of unit {@code unit}, a drum heated by {@code heater}: a column's pumparound ({@link #columns}) for
     * {@code COLUMN}, and for a kettle in steam service whose shell a running column holds as a pumparound's side (WP6: its tube
     * side is the column's, so no process island books into it); a kettle's tubes ({@link #kettles}) for any other
     * {@code PROCESS}; else the one {@link #heat(Heat)} set.
     */
    private Heat source(long unit,FluidDeviceSpec.Heater heater) {
        if(heater==FluidDeviceSpec.Heater.COLUMN||heater==FluidDeviceSpec.Heater.PROCESS&&columnServes.test(unit))return columns;
        return heater==FluidDeviceSpec.Heater.PROCESS?kettles:heat;
    }
    /**
     * The steam table, asked for where it is not in; null until it is. Asked from a tube slice's readiness
     * ({@link KettleHeat#ready}), so a table that comes in here runs no cycle (as inside {@link #due}): the next due does.
     */
    BoilerTable tableNow(){boolean was=cycling;cycling=true;try{return tableIn()?table:null;}finally{cycling=was;}}
    /**
     * Unit {@code unit}'s drum as it stands, closed on the steam table: its contents change only at a cycle, so this is the
     * state its last cycle left. Null while the table is not in or for a unit that is not cut.
     */
    BoilerTable.Closure standing(long unit) {
        var reg=topology.active().get(unit);if(!BoilerCut.cut(reg)||tableNow()==null)return null;
        var c=cut.unit(unit).contents();var m=c.account().moles();
        return table.closure(waterIndex<0?0:m[waterIndex]*table.molarMass(),c.account().energy(),reg.spec().geometry().capacity());
    }
    /** Whether the steam table is in; asks for it once where it is not (a cycle waits for it, as a desalter's for its table). */
    private boolean tableIn() {
        if(table!=null)return true;
        drain();if(table!=null)return true;
        var cached=BoilerTable.cached(water);
        if(cached!=null){table=cached;return true;}
        if(!tableAsked)tableAsked=tables.submit(water,built->{
            if(built==null){tableAsked=false;return;}
            table=built;if(!cycling)due();
        });
        return table!=null;
    }

    // ---------------- the cycle ----------------

    /**
     * What a reader sees of a unit at its last cycle; {@code liquidMass} and {@code vapourMass}, kg, the closure's split of the
     * drum's water (the page's inventory); {@code relief}, kg/s, what its safety valve relieved over the cycle (batch
     * 2026-12-09-boiler-revision, D4); {@code fuelBuffer}, the FUEL account over its buffer (D9: a fuel burner's; NaN for every
     * other heater).
     */
    public record Reading(double pressure,double temperature,double liquidVolume,double levelVolume,double steam,double feed,double blowdown,double firing,
                          double tds,double hardness,double scaleKg,double resistance,double metalTemperature,List<String> notices,Set<EquipmentAlarm> alarms,
                          double liquidMass,double vapourMass,double relief,double fuelBuffer) {
        public Reading{notices=List.copyOf(notices);alarms=alarms.isEmpty()?Set.of():Set.copyOf(alarms);}
        /** Every field but the safety valve's and the fuel buffer's (none relieved, no buffer). */
        public Reading(double pressure,double temperature,double liquidVolume,double levelVolume,double steam,double feed,double blowdown,double firing,
                       double tds,double hardness,double scaleKg,double resistance,double metalTemperature,List<String> notices,Set<EquipmentAlarm> alarms,
                       double liquidMass,double vapourMass) {
            this(pressure,temperature,liquidVolume,levelVolume,steam,feed,blowdown,firing,tds,hardness,scaleKg,resistance,metalTemperature,notices,alarms,liquidMass,vapourMass,0,Double.NaN);
        }
        /** Every field but the water's split (none: the page shows no inventory). */
        public Reading(double pressure,double temperature,double liquidVolume,double levelVolume,double steam,double feed,double blowdown,double firing,
                       double tds,double hardness,double scaleKg,double resistance,double metalTemperature,List<String> notices,Set<EquipmentAlarm> alarms) {
            this(pressure,temperature,liquidVolume,levelVolume,steam,feed,blowdown,firing,tds,hardness,scaleKg,resistance,metalTemperature,notices,alarms,0,0);
        }
    }
    /**
     * Unit {@code unit}'s fuel flow at its last cycle's firing, kg/s, as its heater states it ({@link Heat#fuel}: a fuel heater's,
     * 0 for every other); NaN before its first cycle. A read for the page.
     */
    public double fuelFlow(long unit,FluidDeviceSpec.Heater heater){var r=reading(unit);return r==null?Double.NaN:heat.fuel(unit,heater,r.firing());}
    /** Unit {@code unit}'s reading at its last cycle, or null for a unit with no cycle yet. */
    public Reading reading(long unit){var r=runs.get(unit);return r==null?null:r.reading;}
    /** Unit {@code unit}'s active alarms at its last cycle. */
    public Set<EquipmentAlarm> alarms(long unit){var r=runs.get(unit);return r==null?Set.of():Set.copyOf(r.alarms);}

    private TagSet times(TagSet set,double share){var kg=set.kg();for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=share;return tags.adopt(kg);}
    private double waterTag(TagSet held,int tag){return held==null||tag<0||waterIndex<0?0:Math.max(0,held.kg()[tag][waterIndex]);}
    /** The dissolved salts the blowdown law holds, kg: {@code dissolved_salts} plus 1.648 times the chlorine of {@code salt} and {@code hydrolysable_chloride}, on the water. */
    private double salts(TagSet held){return waterTag(held,dissolved)+TagUnits.SODIUM_CHLORIDE_PER_CHLORINE*(waterTag(held,salt)+waterTag(held,hydrolysable));}

    /** One cycle at online tick {@code tick}. */
    private void cycle(Run r,long tick) {
        var reg=topology.active().get(r.unit);
        if(!BoilerCut.cut(reg))return;
        var spec=reg.spec();var b=spec.boiler();var geometry=spec.geometry();
        double volume=geometry.capacity(),C=time().seconds(CYCLE_TICKS),mw=table.molarMass();
        var notices=new ArrayList<String>();var alarms=EnumSet.noneOf(EquipmentAlarm.class);
        double stored=BoilerCut.storedSet(spec);
        var refusal=cut.pressureRefusal(spec);
        if(!(stored>0)) {
            // A refused set: the unit takes and fires nothing; its drum keeps its state, shown as it stands.
            if(refusal!=null)notices.add(SET_REFUSED+": "+refusal);r.notices=List.copyOf(notices);r.alarms=alarms;r.feed=0;r.firing=0;r.fuel=0;r.out=0;r.in=0;
            var u=cut.unit(r.unit);var m=u.contents().account().moles();
            var shown=table.closure(waterIndex<0?0:m[waterIndex]*mw,u.contents().account().energy(),volume);
            r.reading=new Reading(shown.pressure(),shown.temperature(),shown.liquidVolume(),BoilerLaws.level(geometry),0,0,0,0,
                    Double.NaN,Double.NaN,u.scaleKg(),BoilerLaws.resistance(u.scaleKg(),b.area()),Double.NaN,notices,alarms,shown.liquidMass(),shown.vapourMass());
            return;
        }
        double set=cut.drumSet(r.unit,spec),high=b.high(),outlet=BoilerLaws.outlet(set),floor=b.heater().fired()?outlet:set;
        double target=cut.tdsSet(r.unit,spec);
        double rating=b.rating()>0?b.rating():b.area()*BoilerLaws.KETTLE_FLUX;
        double hStated=table.vapourEnthalpy(table.saturationTemperature(floor));

        var c=cut.unit(r.unit).contents();
        double[] n=c.account().moles().clone();double energy=c.account().energy();var solids=c.solids();
        TagSet held=tagged()?cut.tagsOf(c):null;
        double scale=cut.unit(r.unit).scaleKg();
        double out=0,in=0,outKg=0,inKg=0;

        // 1. The feed account, whole, into the drum: water, its tags and solids, enthalpy. Every other compound, whatever its
        // amount, passes on to the steam account in the same cycle with its tags, at its share of the feed's enthalpy by mass;
        // above a trace, with a notice (Q6 A).
        // One credit a cycle holds them and the steam, since the line's plan is read off the last one (UnitCut#outflow).
        double[] passed=null;double passedJoule=0,passedKg=0;TagSet passedTags=null;
        var feed=cut.asOf(r.unit,BoilerCut.Nozzle.FEEDWATER,tick);
        double feedKg=PortAccounts.mass(weights,feed.moles());
        if(feedKg>BoilerCut.TRACE_KG) {
            cut.moved(r.unit,BoilerCut.Nozzle.FEEDWATER,tick,false,feed.moles(),feed.energy(),feed.solids(),feed.tags());
            in+=feed.energy();inKg+=feedKg;
            double[] other=feed.moles().clone();if(waterIndex>=0)other[waterIndex]=0;
            double otherKg=PortAccounts.mass(weights,other);
            double share=feedKg>0?otherKg/feedKg:0;
            if(waterIndex>=0)n[waterIndex]+=feed.moles()[waterIndex];
            boolean passes=otherKg>0;
            double toDrum=passes?feed.energy()*(1-share):feed.energy();energy+=toDrum;solids=solids.plus(feed.solids());
            TagSet otherTags=null;
            if(feed.tags()!=null) {
                var kg=feed.tags().kg();var passing=new double[kg.length][kg.length==0?0:kg[0].length];
                if(passes)for(int q=0;q<kg.length;q++)for(int w=0;w<kg[q].length;w++)if(w!=waterIndex){passing[q][w]=kg[q][w];kg[q][w]=0;}
                var rest=tags.adopt(kg);held=held==null?rest:held.plus(rest);otherTags=tags.adopt(passing);
            }
            if(passes) {
                // The rest of the feed's enthalpy, so the drum's share and this one sum to it exactly.
                double joule=feed.energy()-toDrum;
                passed=other;passedJoule=joule;passedKg=otherKg;passedTags=otherTags;
                out+=joule;outKg+=otherKg;
                if(otherKg>BoilerCut.TRACE_KG)notices.add(String.format(Locale.ROOT,"%s: %.3f kg of compounds other than water passed to the steam",OTHER_COMPOUNDS,otherKg));
            }
        }

        // 2. The heat: the firing planned at the last cycle, as its source gives it (a fired heater's lack raises its alarm,
        // WP4); a kettle's, what its stream gives, whatever it asks (the stream sets the duty): its tube side's heat in transit
        // as of the tick, signed (WP5), or what a column's pumparound owes it within its ceiling (WP6).
        double gave=0;
        // A fuel burner's buffer (D9): its FUEL account before and after the burn, and where the last cycle left it.
        boolean burner=b.heater()==FluidDeviceSpec.Heater.FUEL;
        double fuelBefore=burner?cut.massAsOf(r.unit,BoilerCut.Nozzle.FUEL,tick):0;
        double fuelLast=burner&&r.level!=null&&r.level.tick()==tick-CYCLE_TICKS?cut.massAsOf(r.unit,BoilerCut.Nozzle.FUEL,tick-CYCLE_TICKS):Double.NaN;
        if(!b.heater().fired())gave=source(r.unit,b.heater()).give(r.unit,b.heater(),Double.POSITIVE_INFINITY,tick);
        else if(r.firing>0){gave=Math.max(0,heat.give(r.unit,b.heater(),r.firing*C,tick));var lacked=heat.lacked(r.unit,b.heater());if(lacked!=null)alarms.add(lacked);}
        double fuelAfter=burner?cut.massAsOf(r.unit,BoilerCut.Nozzle.FUEL,tick):0,buffer=burner?heat.buffer(r.unit,b.heater(),b.rating()):0;
        // LOW_FUEL (D9, the fired heaters' Burners.SHORT): the account after the burn below its buffer and the cycle's inflow
        // under 0.98 of what burnt. Before the burn the account holds the whole cycle's inflow, which at a long cycle (C 5 s
        // times the time factor) stands over the buffer however short the line runs.
        double burnt=fuelBefore-fuelAfter,inflow=fuelBefore-fuelLast;
        if(burner&&burnt>BoilerCut.TRACE_KG&&fuelAfter<buffer&&inflow<com.wormzjl.icheme.science.fluid.network.Burners.SHORT*burnt)alarms.add(EquipmentAlarm.LOW_FUEL);
        energy+=gave;double firing=gave/C;
        // The capacity S_cap (step 3 on): a fired or electric drum's on its rating; a drum heated by a stream (PROCESS, COLUMN)
        // on the duty it just took, the heat its stream gave over the cycle, so it raises steam at the rate its heat comes in
        // and its pressure rises only where the steam line holds the steam back (the owner's choice C, 2026-12-09). While its
        // source gives none (before its bath is stated, or withdrawn above P_high or dry), area x KETTLE_FLUX stands. A stream's
        // duty is stated on the latent heat at the drum's set, h_g - h_f(set) (the owner's option 1, 2026-12-09): the duty Q
        // raises Q/(h_g - h_feed) of steam, so this cap holds every feed below saturation; on h_f(105 °C) a hotter feed raised
        // more than the cap and the rest stayed in the drum, up to P_high.
        if(!b.heater().fired())rating=firing>0?firing:b.area()*BoilerLaws.KETTLE_FLUX;
        double feedReference=b.heater().fired()?table.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE):table.liquidEnthalpy(table.saturationTemperature(set));
        double capacity=BoilerLaws.capacity(rating,hStated,feedReference),bMax=BoilerLaws.BLOWDOWN_BOUND*capacity;

        double drumWater=waterIndex<0?0:n[waterIndex]*mw;
        // The level and the low-low trip (batch 2026-12-09-boiler-revision, D3): over the drum's internals where it has them.
        double levelVolume=BoilerLaws.level(geometry),lowLow=BoilerLaws.lowLow(geometry);
        // 3. Close the drum.
        var closed=table.closure(drumWater,energy,volume);
        double steam=0,blow=0,relieved=0;
        // An outlet no island holds (its pipe removed, the valve removed after a lift, or never piped) lets what the RELIEF
        // account holds go to the air, fitted valve or not, water in the drum or not: steam left on it is never stranded.
        boolean reliefOpen=owner.apply(BoilerCut.identity(r.unit,BoilerCut.Nozzle.RELIEF,true))==null;
        var stranded=reliefOpen?cut.asOf(r.unit,BoilerCut.Nozzle.RELIEF,tick):null;
        if(stranded!=null&&PortAccounts.mass(weights,stranded.moles())>0) {
            cut.moved(r.unit,BoilerCut.Nozzle.RELIEF,tick,false,stranded.moles(),stranded.energy(),stranded.solids(),stranded.tags());
            topology.destroyed(new DesalterUnit.Held(new Account(stranded.moles(),stranded.energy()),stranded.solids(),stranded.tags()==null?null:AccountTags.of(stranded.tags(),null,tags)));
        }
        if(drumWater>0) {
            // 4. The steam release, at h_g of the floor (Q1 B): the difference stays in the drum, energy exact.
            double account=cut.massAsOf(r.unit,BoilerCut.Nozzle.STEAM,tick)+passedKg;
            steam=BoilerLaws.release(table,drumWater,energy,volume,floor,hStated,account,C,capacity);
            if(steam>0) {
                var moles=new double[n.length];moles[waterIndex]=steam/mw;
                double joule=steam*hStated;
                var credit=passed==null?moles:passed.clone();if(passed!=null)credit[waterIndex]=moles[waterIndex];
                cut.moved(r.unit,BoilerCut.Nozzle.STEAM,tick,true,credit,passedJoule+joule,SolidInventory.EMPTY,passedTags);passed=null;
                n[waterIndex]=Math.max(0,n[waterIndex]-moles[waterIndex]);energy-=joule;drumWater=n[waterIndex]*mw;out+=joule;outKg+=steam;
            }
            // 4b. The safety valve's lift (batch 2026-12-09-boiler-revision, plan 2.2): where the drum stands over the valve's
            // set, the steam at h_g of the set that takes it down to the set, at most the valve's capacity (1.1 times the rated
            // steam) over the cycle, into the RELIEF account its outlet pipe takes; where no island holds
            // the valve's outlet (open, or nothing piped), out to the air at once, booked as leaving the world.
            if(spec.relief()>0&&reg.device().reliefPort()!=null&&drumWater>0) {
                double valveSet=spec.relief(),hRelief=table.vapourEnthalpy(table.saturationTemperature(valveSet));
                boolean open=reliefOpen;
                double reliefHeld=open?0:cut.massAsOf(r.unit,BoilerCut.Nozzle.RELIEF,tick);
                relieved=BoilerLaws.relief(table,drumWater,energy,volume,valveSet,hRelief,reliefHeld,C,capacity);
                if(relieved>0) {
                    var moles=new double[n.length];moles[waterIndex]=relieved/mw;
                    double joule=relieved*hRelief;
                    if(open)topology.destroyed(new DesalterUnit.Held(new Account(moles,joule),SolidInventory.EMPTY,null));
                    else cut.moved(r.unit,BoilerCut.Nozzle.RELIEF,tick,true,moles,joule,SolidInventory.EMPTY,null);
                    n[waterIndex]=Math.max(0,n[waterIndex]-moles[waterIndex]);energy-=joule;drumWater=n[waterIndex]*mw;out+=joule;outKg+=relieved;
                }
            }
            closed=table.closure(drumWater,energy,volume);
            // 5. The scale: κ of the hardness the released steam (and the relieved) leaves behind, at most what the drum holds.
            if(steam+relieved>0&&held!=null&&hardness>=0) {
                double h=waterTag(held,hardness),land=BoilerLaws.scale(steam+relieved,h,closed.liquidMass());
                if(land>0){var kg=held.kg();kg[hardness][waterIndex]=Math.max(0,kg[hardness][waterIndex]-land);held=tags.adopt(kg);scale+=land;}
            }
            // 6. The blowdown: drum liquid at h_f with its share of every tag and solid, by the law on the salts held.
            double liquid=closed.liquidMass(),tSalts=salts(held),conc=liquid>0?tSalts/liquid:0;
            double previous=Double.NaN,elapsed=C,mean=0;
            if(r.salts!=null&&r.salts.tick()<tick){elapsed=time().seconds(tick-r.salts.tick());previous=r.salts.value();mean=r.salts.drawn()/elapsed;}
            double flow=InventoryControl.steady(tSalts,target*liquid,mean,previous,elapsed,InventoryControl.horizon(C,elapsed,2*C),true,mean);
            double rate=BoilerLaws.blowdown(flow,conc,capacity),law=rate;
            double blowAccount=cut.massAsOf(r.unit,BoilerCut.Nozzle.BLOWDOWN,tick);
            boolean heldLine=blowAccount>2*C*bMax&&bMax>0;
            if(heldLine)alarms.add(EquipmentAlarm.BLOWDOWN_HELD);
            // The low-low trip inhibits the blowdown with the firing (the main thread's decision B, 2026-12-09): the last
            // decision's level sample stood below the low-low, so the trip stands and a drum already short is not drained. It
            // resumes when a decision samples the level at the low-low or above, as the firing does. HIGH_TDS may still show.
            boolean tripped=r.level!=null&&r.level.value()<lowLow;
            if(!(closed.pressure()>=outlet)||heldLine||tripped)rate=0;
            double drawn=0;
            if(rate>0&&liquid>0) {
                blow=Math.min(rate*C,liquid);double share=blow/liquid;
                var moles=new double[n.length];moles[waterIndex]=blow/mw;
                double joule=blow*table.liquidEnthalpy(closed.temperature());
                var s=solids.empty()?SolidInventory.EMPTY:solids.scale(Math.min(1,share));
                if(!s.empty())joule+=s.moments().enthalpy(closed.temperature(),closed.pressure());
                TagSet tg=null;
                if(held!=null){var kg=held.kg();var draw=new double[kg.length][kg.length==0?0:kg[0].length];for(int q=0;q<kg.length;q++)draw[q][waterIndex]=kg[q][waterIndex]*Math.min(1,share);tg=tags.adopt(draw);held=tags.adopt(tags.less(held.kg(),draw));}
                cut.moved(r.unit,BoilerCut.Nozzle.BLOWDOWN,tick,true,moles,joule,s,tg);
                n[waterIndex]=Math.max(0,n[waterIndex]-moles[waterIndex]);energy-=joule;solids=solids.less(s);drumWater=n[waterIndex]*mw;out+=joule;outKg+=blow;
                drawn=tSalts*Math.min(1,share);
            }
            r.salts=new BoilerUnit.Sample(tick,tSalts,flow,drawn);
            if(law>=bMax*(1-1e-9)&&bMax>0&&conc>BoilerLaws.HIGH_TDS_FACTOR*target)alarms.add(EquipmentAlarm.HIGH_TDS);
            closed=table.closure(drumWater,energy,volume);
        }
        // A drum that sent no steam, and one that holds no water, pass them all the same.
        if(passed!=null)cut.moved(r.unit,BoilerCut.Nozzle.STEAM,tick,true,passed,passedJoule,SolidInventory.EMPTY,passedTags);
        var contents=new DesalterUnit.Held(new Account(n,energy),solids,held==null?null:AccountTags.of(held,c.tags(),tags));
        topology.boiler(cut.unit(r.unit).withContents(contents).withScale(scale));

        // 7. The next cycle's plans: the feed's target by the level law, the firing by the energy balance to the set.
        double liquidVolume=closed.liquidVolume(),density=closed.liquidMass()>0&&liquidVolume>0?closed.liquidMass()/liquidVolume:1/table.liquidVolume(table.saturationTemperature(outlet));
        // The level's change since the last sample holds this cycle's feed (taken at step 1, after that sample), so the balance
        // pairs it with this cycle's feed volume. Paired with the last cycle's, the loop read u(k-1) - u(k) + s for the outflow s
        // and alternated with a root of -1.618 between the clamps (1.27 and 0.17 kg/s on a 0.68 kg/s load). The salts' sample
        // (step 6) stands after the feed and before its own draw, so its drawn is the draw that moved it.
        double feedVolume=density>0?(feedKg>BoilerCut.TRACE_KG?(waterIndex<0?0:feed.moles()[waterIndex]*mw):0)/density:0;
        double previous=Double.NaN,elapsed=C,mean=0;
        if(r.level!=null&&r.level.tick()<tick){elapsed=time().seconds(tick-r.level.tick());previous=r.level.value();mean=feedVolume/elapsed;}
        double decision=InventoryControl.steady(liquidVolume,levelVolume,mean,previous,elapsed,InventoryControl.horizon(C,elapsed,2*C),false,density>0?r.feed/density:0);
        double feedPlan=BoilerLaws.feed(decision,density);
        r.level=new BoilerUnit.Sample(tick,liquidVolume,decision,feedVolume);
        // LEVEL_LOW, a plain level alarm (the owner's decisions D2 and D10, batch 2026-12-10-test-world-utilities): the liquid
        // below the larger of 0.9 of its level's volume and the halfway point to the low-low, whatever flows in. The feed has no
        // bound, so the rule before ("short of its plan") stood through every fill.
        if(liquidVolume<BoilerLaws.levelLow(geometry))alarms.add(EquipmentAlarm.LEVEL_LOW);
        boolean dry=liquidVolume<lowLow;
        if(dry)alarms.add(EquipmentAlarm.BOIL_DRY);
        boolean overpressure=closed.pressure()>high;
        if(overpressure)alarms.add(EquipmentAlarm.DRUM_PRESSURE_HIGH);
        // The credits and takes above the drum's marginal energy at its set: mass that leaves or enters at it needs no heat.
        double reference=table.marginalEnergy(table.saturationTemperature(set));
        double outAbove=(out-outKg*reference)/C,inAbove=(in-inKg*reference)/C;
        double nextFiring=0;
        if(b.heater().fired()&&!dry&&!overpressure&&drumWater>0)
            nextFiring=BoilerLaws.firing(outAbove,inAbove,table.energyAt(drumWater,volume,set),energy,2*C,b.on()?rating:0);
        // The fuel the next firing asks (a fuel heater's, WP4): it arrives over the cycle and the next cycle burns what its firing
        // asks. A fuel burner (D9) keeps its FUEL account as its buffer, one minute of rated firing: it asks what its firing needs
        // plus what the buffer lacks over a minute (less what it holds over its buffer) once it stands off it by more than
        // BoilerLaws.FUEL_BAND, never below 0, firing or not; a trip
        // (BOIL_DRY, DRUM_PRESSURE_HIGH) shuts its fuel train's safety valves, so it asks none. The difference is paid over a
        // minute or the cycle, whichever is longer: its loop gain C/T per cycle stays at most 1 at any time factor (C 5 s times
        // the factor, up to 72: over a minute it settled at a factor of 12 and diverged from 24).
        double fuelPlan=nextFiring>0?Math.max(0,heat.fuel(r.unit,b.heater(),nextFiring)):0;
        double refill=Math.max(com.wormzjl.icheme.science.fluid.network.Burners.RESERVE_SECONDS,C);
        if(burner)fuelPlan=dry||overpressure?0:BoilerLaws.fuel(fuelPlan,fuelAfter,buffer,refill);
        if(!Double.isFinite(fuelPlan))fuelPlan=0;
        r.feed=feedPlan;r.firing=nextFiring;r.fuel=fuelPlan;r.out=outAbove;r.in=inAbove;
        if(refusal!=null)notices.add(SET_REFUSED+": "+refusal);
        r.notices=List.copyOf(notices);r.alarms=alarms;

        // 8. The wall: the drum's saturated liquid and the mid-wall metal temperature, with the drum's hardness for the pH.
        double resistance=BoilerLaws.resistance(scale,b.area());
        double metal=Double.NaN;
        if(drumWater>0&&Double.isFinite(closed.temperature())) {
            boolean element=b.heater()==FluidDeviceSpec.Heater.ELECTRIC;
            double share=rating>0?Math.min(1,firing/rating):0;
            metal=b.heater().fired()?BoilerLaws.midWall(closed.temperature(),share*(element?BoilerLaws.ELEMENT_FLUX:BoilerLaws.TUBE_FLUX),resistance,
                    element?BoilerLaws.SHEATH_WALL:BoilerLaws.TUBE_WALL,element?BoilerLaws.SHEATH_CONDUCTIVITY:BoilerLaws.TUBE_CONDUCTIVITY):0;
            if(integrity!=null) {
                var row=table.liquidState(closed.temperature());
                var mine=PortAccounts.onIsland(water.components(),axis,n);
                if(mine!=null) {
                    var jobTags=held==null?null:PortAccounts.tagsOnIsland(water.components(),axis,held,water.tagModel());
                    var inventory=new PassiveNetwork.Inventory(volume,mine,energy,solids,spec.levelHeight(),false,geometry,null,null,false).withTags(jobTags);
                    // The cycle made this water, and reads it once.
                    var drum=new PassiveNetwork.Reservoir(r.unit,reg.device().position().y(),row,PassiveNetwork.NodeKind.RESERVOIR,inventory);
                    integrity.unitBooked(r.unit,drum.withPH(com.wormzjl.icheme.science.fluid.network.WaterReadings.of(drum,water)),water,tick,metal);
                }
            }
        }
        double tdsRead=closed.liquidMass()>0?(salts(held)+waterTag(held,hardness))/closed.liquidMass():Double.NaN;
        double hardRead=closed.liquidMass()>0?waterTag(held,hardness)/closed.liquidMass():Double.NaN;
        r.reading=new Reading(closed.pressure(),closed.temperature(),liquidVolume,levelVolume,steam/C,feedKg/C,blow/C,firing,tdsRead,hardRead,scale,resistance,metal,notices,alarms,closed.liquidMass(),closed.vapourMass(),
                relieved/C,burner&&buffer>0?Math.max(0,fuelAfter)/buffer:Double.NaN);
    }
}
