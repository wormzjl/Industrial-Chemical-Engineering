package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.conversion.ConversionLaws;
import com.wormzjl.icheme.science.fluid.conversion.ConversionRule;
import com.wormzjl.icheme.science.fluid.conversion.ConversionRules;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The fluid converters (batch 2026-11-12-fluid-conversion, plan 3.2): a boundary of the network between an IChemE vessel
 * and a Forge tank, on the column ports' mechanism ({@link PortPlan}, {@link ColumnOperation}): plan at dispatch, book on
 * accept. Arithmetic on the server thread; a forward rule's litre is a flash once per rule revision and island list.
 *
 * <ul>
 * <li>Reverse (IChemE to Forge): the drain port, a void behind its valve, takes the phase at its nozzle while a rule holds
 * for it. Its target is {@code min(rate rho, room rho / dt)} kg/s, room the Forge tank's free litres less the remainder,
 * reserved for the slice. A booking adds {@code m / rho} litres to the remainder and moves the whole mB into the tank.</li>
 * <li>Forward (Forge to IChemE): the fill port, a generator behind its valve, gives the rule's stream. A plan moves up to
 * {@code rate dt} litres out of the Forge tank into the account; the generator gives at most the account's mass; a booking
 * debits {@code m / rho_rule} litres and returns the rest of the account, in whole mB, to the tank.</li>
 * </ul>
 * A new plan supersedes the last one, so a rejected slice's reservation goes with the next plan; a reservation also lapses
 * {@link #RESERVATION_TICKS} after its slice's end, and {@link #release} returns an account (an island restated or held).
 * A replayed span books as a solved one; what a full Forge tank cannot take stays in the remainder, never lost.
 * Nothing here runs in a Forge handler call but the move of whole mB ({@link Tank}).
 */
public final class Converters implements IslandCoordinator.Ports {
    /** A converter's state as its page shows it, by name. */
    public enum Status {OFF,IDLE,BALANCED,CONVERTING,NO_RULE,OFF_SPEC,SOURCE_EMPTY,DESTINATION_FULL}
    /** The direction a plan took. */
    public enum Direction {NONE,TO_ICHEME,TO_FORGE}
    /** A reservation lapses this many online ticks after its slice's end (a slice never booked: its island held or fenced). */
    public static final long RESERVATION_TICKS=200;
    /** Below this many litres a direction moves nothing (no room, an empty source). */
    static final double LEAST_LITRES=1;
    /**
     * The heel the drain leaves in its vessel, a share of the vessel's volume (at least {@link #LEAST_LITRES}): the regulated
     * draw never asks for more than the drawn phase holds, which leaves the valve no state to regulate to (the island holds).
     */
    static final double HEEL=.01;

    /** The Forge-facing tank of a converter (W3 exposes it as the fluid handler): whole mB only, no process calculation. */
    public interface Tank {
        long capacity();
        String fluid();
        long stored();
        /** Puts up to {@code mB} of {@code fluid} in, inside {@code capacity - stored - reserved}; returns what it took. */
        long fill(String fluid,long mB,boolean simulate);
        /** Takes up to {@code mB} out, inside {@code stored}; returns what it gave. */
        long drain(long mB,boolean simulate);
        /** Whether it takes {@code fluid}: the fluid it holds, or, empty, a fluid some rule in force names for it. */
        boolean valid(String fluid);
    }

    private record Reserved(double litres,long until) {}
    /** The last plan of a converter (state): its direction and rule, the drawn density (kg/m3) and the forward stream per litre. */
    private record Planned(Direction direction,String rule,String fluid,double density,ConversionLaws.PerLitre perLitre,long end) {}

    private final WorldTopologyLedger topology;
    private final LongFunction<FluidThermodynamics> models;
    private final SimulationTime time;
    private final LongSupplier now;
    private final LongConsumer moved;
    private Supplier<ConversionRules> rules;
    private Function<String,Set<String>> tags=fluid->Set.of();
    private final Map<Long,Long> byPort=new HashMap<>();
    private final Map<Long,Reserved> reserved=new HashMap<>();
    private final Map<Long,Planned> planned=new HashMap<>();
    private final Map<Long,String> lastRule=new HashMap<>();
    private final Map<Long,Status> status=new HashMap<>();
    private final Map<Long,Direction> direction=new HashMap<>();
    /** The rule each converter's last plan read (state, its page): its id, and a reverse plan's drawn phase. */
    private final Map<Long,String> matched=new HashMap<>();
    private final Map<Long,ConversionRules.Drawn> drawn=new HashMap<>();
    private final Map<Long,Rate> rate=new HashMap<>();
    /** A converter's booked rate over its island's last span (state): kg and Forge litres per process second, positive to IChemE. */
    public record Rate(double mass,double litres) {
        public static final Rate NONE=new Rate(0,0);
        Rate plus(Rate o){return new Rate(mass+o.mass,litres+o.litres);}
    }
    private final Map<String,ConversionLaws.PerLitre> perLitre=new HashMap<>();

    /**
     * @param models by island, its model (its own compound list)
     * @param time   the world's time factor (a slice's process seconds)
     * @param now    the online tick
     * @param moved  told a converter's identity when its plan moved (a booking with flow, a Forge fill or drain): the
     *               world wakes its island ({@link IslandCoordinator#portsMoved}) at the next decision point
     * @param rules  the rules in force ({@code ConversionRuntime::active})
     */
    public Converters(WorldTopologyLedger topology,LongFunction<FluidThermodynamics> models,SimulationTime time,LongSupplier now,LongConsumer moved,Supplier<ConversionRules> rules) {
        this.topology=Objects.requireNonNull(topology);this.models=Objects.requireNonNull(models);this.time=Objects.requireNonNull(time);
        this.now=Objects.requireNonNull(now);this.moved=Objects.requireNonNull(moved);this.rules=Objects.requireNonNull(rules);
        // A load starts with no slice in flight: every saved account goes back to its Forge tank, whole mB.
        for(var u:topology.converters().values()){index(u);release(u.id());}
    }
    /** The Forge fluids' tags, without '#' (W3: the fluid registry's), for tag rules. */
    public void tags(Function<String,Set<String>> value){tags=Objects.requireNonNull(value);}
    /** A control loop's plans for a converter (control system brief 17): its run (0 off, else its saved mode) and its most rate, L/s; NaN for none. */
    public interface Plans{double run(long id);double rate(long id);}
    private static final Plans NO_PLANS=new Plans(){public double run(long id){return Double.NaN;}public double rate(long id){return Double.NaN;}};
    private Plans controlPlans=NO_PLANS;
    public void controlPlans(Plans value){controlPlans=Objects.requireNonNull(value);}
    /** The mode converter {@code u} acts in: its saved one, or OFF while a control loop runs it at 0 (brief 17). The saved mode does not change. */
    private ConverterUnit.Mode mode(ConverterUnit u){return controlPlans.run(u.id())==0?ConverterUnit.Mode.OFF:u.mode();}
    /** The most rate converter {@code u} converts at, L/s: a control loop's plan, else its saved one (brief 17). */
    private double maxRate(ConverterUnit u){double p=controlPlans.rate(u.id());return p>=0?p:u.maxRate();}
    /** The mode a control loop holds converter {@code id} in, by name, while a run plan stands (whatever its value: brief 17's line); null for none. */
    public String heldMode(long id){var u=topology.converter(id);return u==null||Double.isNaN(controlPlans.run(id))?null:mode(u).name();}
    /** The rate a control loop holds converter {@code id} at, L/s, while a rate plan stands; null for none. */
    public Double heldRate(long id){double p=controlPlans.rate(id);return p>=0?p:null;}
    /** A planned rate {@code planned} (m³/s, the handle's unit) as the most a converter of rated flow {@code rated} (L/s) takes: 0 to its rated flow; NaN for none. */
    public static double plannedRate(double planned,double rated){return planned>=0?Math.min(planned*ConversionLaws.LITRES_PER_M3,Math.max(0,rated)):Double.NaN;}
    private void index(ConverterUnit u){if(u.drain()!=0)byPort.put(u.drain(),u.id());if(u.fill()!=0)byPort.put(u.fill(),u.id());}

    // ---------------- registration and settings (W3 calls these from the equipment structure) ----------------

    /** Registers {@code unit}, its vessel and ports already registered devices. */
    public void register(ConverterUnit unit){topology.converter(unit);index(unit);moved.accept(unit.id());}
    /** Removes converter {@code id}; its Forge tank leaves with the block (nothing of the fluid world is in it). */
    public ConverterUnit remove(long id) {
        var u=topology.removeConverter(id);if(u==null)return null;
        byPort.values().removeIf(v->v==id);reserved.remove(id);planned.remove(id);lastRule.remove(id);status.remove(id);direction.remove(id);rate.remove(id);matched.remove(id);drawn.remove(id);
        var cancelled = queued.remove(id);
        if (cancelled != null) {
            queuedCount -= cancelled.size();
            for (var edit : cancelled) edit.outcome().accept("NO CONVERTER");
        }
        return u;
    }
    /**
     * A converter's settings as a queued engine event carries them (W4, plan 3.4): its mode, its rate (L per process second),
     * its balance deadband (a fill fraction) and its four level thresholds ({@link ConverterUnit#ICHEME_HIGH} order, fill
     * fractions, NaN for none).
     */
    public record Settings(ConverterUnit.Mode mode,double rate,double deadband,double[] thresholds) {
        /** The deadband's bounds, a fill fraction. */
        public static final double MIN_DEADBAND=.01,MAX_DEADBAND=.5;
        public Settings {
            Objects.requireNonNull(mode);thresholds=thresholds.clone();
            if(thresholds.length!=ConverterUnit.THRESHOLDS)throw new IllegalArgumentException("A converter has four level thresholds");
        }
        @Override public double[] thresholds(){return thresholds.clone();}
        public static Settings of(ConverterUnit u){return new Settings(u.mode(),u.maxRate(),u.deadband(),u.thresholds());}
        public static Settings of(FluidView.Converter view) {
            var thresholds = new double[ConverterUnit.THRESHOLDS];
            for (int i = 0; i < thresholds.length; i++) {
                var threshold = view.thresholds().get(i);
                thresholds[i] = threshold == null ? Double.NaN : threshold;
            }
            return new Settings(ConverterUnit.Mode.valueOf(view.mode()), view.rate(), view.deadband(), thresholds);
        }
        public Settings merge(Settings baseline, Settings asked) {
            var levels = thresholds();
            for (int i = 0; i < levels.length; i++)
                if (changed(baseline.thresholds[i], asked.thresholds[i])) levels[i] = asked.thresholds[i];
            return new Settings(asked.mode == baseline.mode ? mode : asked.mode,
                    changed(baseline.rate, asked.rate) ? asked.rate : rate,
                    changed(baseline.deadband, asked.deadband) ? asked.deadband : deadband, levels);
        }
        private static boolean changed(double before, double asked) {
            if (Double.isNaN(before) || Double.isNaN(asked)) return Double.isNaN(before) != Double.isNaN(asked);
            return Math.abs(before - asked) > Math.max(Math.ulp(before), Math.ulp(asked));
        }
        /**
         * These settings inside a converter's bounds: the rate 0 to {@code rated} (its shape's rated flow, L/s), the deadband
         * {@link #MIN_DEADBAND} to {@link #MAX_DEADBAND}, a threshold clamped to 0 to 1, or none where it is negative or not a number.
         */
        public Settings clamped(double rated) {
            var t=thresholds();for(int i=0;i<t.length;i++)t[i]=!(t[i]>=0)?Double.NaN:Math.min(1,t[i]);
            double r=Double.isFinite(rate)?Math.clamp(rate,0,Math.max(0,rated)):Math.max(0,rated);
            double band=Double.isFinite(deadband)?Math.clamp(deadband,MIN_DEADBAND,MAX_DEADBAND):ConverterUnit.DEFAULT_DEADBAND;
            return new Settings(mode,r,band,t);
        }
    }
    private record SettingsEdit(UnaryOperator<Settings> change, Supplier<String> verify, Consumer<String> outcome) {}

    /** All settings admitted by either control surface, in receive order for each converter. */
    private final Map<Long, ArrayDeque<SettingsEdit>> queued = new LinkedHashMap<>();
    private int queuedCount;

    public void queue(long id, Settings settings) {
        queue(id, settings, ignored -> {});
    }

    public String queue(long id, Settings settings, Consumer<String> outcome) {
        Objects.requireNonNull(settings);
        return queue(id, previous -> settings, () -> null, outcome);
    }

    /** Returns a refusal on admission or reports the outcome after the edit's actual turn. */
    public String queue(long id, UnaryOperator<Settings> change, Supplier<String> verify, Consumer<String> outcome) {
        if (topology.converter(id) == null) return "NO CONVERTER";
        if (queuedCount >= 4096) return "BUSY: APPLY AGAIN";
        queued.computeIfAbsent(id, ignored -> new ArrayDeque<>()).addLast(new SettingsEdit(change, verify, outcome));
        queuedCount++;
        return null;
    }

    public boolean queued(long id) {
        return queued.containsKey(id);
    }

    /** Converter {@code id}'s requested settings with all queued changes projected, or null for no converter. */
    public Settings next(long id) {
        var unit = topology.converter(id);
        if (unit == null) return null;
        var result = Settings.of(unit);
        var edits = queued.get(id);
        if (edits != null) for (var edit : edits) result = edit.change().apply(result);
        return result;
    }

    /** Project each accepted edit in order, then commit the net settings once and report each outcome. */
    public void applyQueued() {
        if (queued.isEmpty()) return;
        var due = new LinkedHashMap<>(queued);
        queued.clear();
        queuedCount = 0;
        for (var target : due.entrySet()) {
            long id = target.getKey();
            var unit = topology.converter(id);
            var before = unit == null ? null : Settings.of(unit);
            var next = before;
            var outcomes = new ArrayList<Runnable>();
            for (var edit : target.getValue()) {
                String refusal = unit == null ? "NO CONVERTER" : edit.verify().get();
                if (refusal == null) next = edit.change().apply(next);
                outcomes.add(() -> edit.outcome().accept(refusal));
            }
            if (before != null && (before.mode() != next.mode() || before.rate() != next.rate()
                    || before.deadband() != next.deadband() || !Arrays.equals(before.thresholds, next.thresholds)))
                settings(id, next);
            outcomes.forEach(Runnable::run);
        }
    }
    /** Sets converter {@code id}'s settings (a queued engine event's apply). */
    public void settings(long id,Settings s) {
        var u=topology.converter(id);if(u==null)return;topology.converter(u.withSettings(s.mode(),s.rate(),s.deadband()).withThresholds(s.thresholds()));moved.accept(id);
    }
    public ConverterUnit unit(long id){return topology.converter(id);}
    public Status status(long id){var u=topology.converter(id);if(u==null)return null;return mode(u)==ConverterUnit.Mode.OFF?Status.OFF:status.getOrDefault(id,Status.IDLE);}
    /** The direction converter {@code id}'s last plan converted in (state): NONE while it does not convert. */
    public Direction direction(long id){var u=topology.converter(id);return u==null||mode(u)==ConverterUnit.Mode.OFF?Direction.NONE:direction.getOrDefault(id,Direction.NONE);}
    /** What converter {@code id} booked over its island's last span (state), per process second, positive to IChemE. */
    public Rate rate(long id){return rate.getOrDefault(id,Rate.NONE);}

    /**
     * A process vessel's fill fraction as Balance and the level channel read it (W4): an open vessel's condensed volume over
     * its volume; a closed one's gas moles over the moles it holds at the blanket band's upper pressure at its temperature
     * ({@code blanket} its blanketing valve's set pressure, the default band without one), each clamped to 0 to 1.
     */
    public static double fill(boolean closed,double volume,double condensed,double gasMoles,double temperature,double blanket) {
        if(!(volume>0))return 0;
        if(!closed)return Math.clamp(condensed/volume,0,1);
        double upper=com.wormzjl.icheme.science.fluid.network.GasBlanket.ventPressure(blanket>0?blanket:FluidDeviceSpec.DEFAULT_BLANKET);
        double full=temperature>0?upper*volume/(GAS_CONSTANT*temperature):0;
        return full>0?Math.clamp(gasMoles/full,0,1):0;
    }
    static final double GAS_CONSTANT=8.314462618;
    /**
     * A converter's alarms (W4, plan 3.4): its status's (NO RULE, OFF SPEC, SOURCE EMPTY, DESTINATION FULL), and LEVEL HIGH or
     * LEVEL LOW while either tank's fill stands at or over its high threshold, or at or under its low one ({@code icheme}
     * NaN while its vessel has no published state: its two thresholds then raise nothing).
     */
    public static Set<EquipmentAlarm> alarms(Status status,double[] thresholds,double icheme,double forge) {
        var out=EnumSet.noneOf(EquipmentAlarm.class);
        var a=status==null?null:EquipmentAlarm.of(status);if(a!=null)out.add(a);
        if(at(icheme,thresholds[ConverterUnit.ICHEME_HIGH],true)||at(forge,thresholds[ConverterUnit.FORGE_HIGH],true))out.add(EquipmentAlarm.LEVEL_HIGH);
        if(at(icheme,thresholds[ConverterUnit.ICHEME_LOW],false)||at(forge,thresholds[ConverterUnit.FORGE_LOW],false))out.add(EquipmentAlarm.LEVEL_LOW);
        return out;
    }
    private static boolean at(double fill,double threshold,boolean high){return !Double.isNaN(fill)&&!Double.isNaN(threshold)&&(high?fill>=threshold:fill<=threshold);}
    /** The Forge litres reserved for converter {@code id}'s slice in flight (0 once lapsed). */
    public double reserved(long id){var r=reserved.get(id);return r==null||r.until()<now.getAsLong()?0:r.litres();}
    /** Returns converter {@code id}'s account to its Forge tank in whole mB and drops its reservation: its island restated or held. */
    public void release(long id){reserved.remove(id);planned.remove(id);giveBack(id);}
    /**
     * At the engine's decision points: an account whose slice ended {@link #RESERVATION_TICKS} ago and never booked (its island
     * held, restated or fenced) goes back to its Forge tank, whole mB. Its last plan stays: a replayed span still books on it.
     */
    @Override public void decide() {
        if(byPort.isEmpty())return;long tick=now.getAsLong();
        for(var u:topology.converters().values()) {
            if(u.account()<1)continue;var p=planned.get(u.id());
            if(p==null||p.end()+RESERVATION_TICKS<tick){reserved.remove(u.id());giveBack(u.id());}
        }
    }
    private void giveBack(long id) {
        var u=topology.converter(id);if(u==null||u.account()<1)return;
        long whole=(long)Math.floor(u.account());
        if(!u.fluid().isEmpty()&&!u.fluid().equals(u.accountFluid()))return;
        long room=u.capacity()-u.stored();long back=Math.min(whole,room);if(back<=0)return;
        topology.converter(u.withTank(u.accountFluid(),u.stored()+back,u.remainder()).withAccount(u.accountFluid(),u.account()-back));
    }
    /**
     * Whether a rule in force names Forge fluid {@code fluid} for converter {@code u}, closed or open: forward, or reverse
     * to it. A liquid hopper converts forward only, on a liquid rule.
     */
    private boolean named(String fluid,ConverterUnit u) {
        boolean closed=u.closed();
        var set=rules.get();if(set.forward(fluid,tags.apply(fluid),closed)!=null)return true;
        if(u.hopper())return false;
        for(var r:set.rules())if(r.toForge()!=null&&r.fluid().equals(fluid)&&(closed||r.phase()==ConversionRule.Phase.LIQUID))return true;
        return false;
    }
    /** Converter {@code id}'s Forge tank. */
    public Tank tank(long id) {
        return new Tank() {
            public long capacity(){var u=topology.converter(id);return u==null?0:u.capacity();}
            public String fluid(){var u=topology.converter(id);return u==null?"":u.fluid();}
            public long stored(){var u=topology.converter(id);return u==null?0:u.stored();}
            public long fill(String fluid,long mB,boolean simulate) {
                var u=topology.converter(id);if(u==null||mB<=0||fluid.isEmpty())return 0;
                if(!u.fluid().isEmpty()&&!u.fluid().equals(fluid)||u.fluid().isEmpty()&&!named(fluid,u))return 0;
                long free=(long)Math.floor(u.capacity()-u.stored()-reserved(id)-u.remainder());
                long taken=Math.max(0,Math.min(mB,free));
                if(taken>0&&!simulate){topology.converter(u.withTank(fluid,u.stored()+taken,u.remainder()));moved.accept(id);}
                return taken;
            }
            public long drain(long mB,boolean simulate) {
                var u=topology.converter(id);if(u==null||mB<=0)return 0;
                long given=Math.min(mB,u.stored());
                if(given>0&&!simulate){topology.converter(u.withTank(u.fluid(),u.stored()-given,u.remainder()));moved.accept(id);}
                return given;
            }
            public boolean valid(String fluid) {
                var u=topology.converter(id);if(u==null||fluid.isEmpty())return false;
                return u.fluid().isEmpty()?named(fluid,u):u.fluid().equals(fluid);
            }
        };
    }

    // ---------------- the islands' ports (IslandCoordinator.Ports) ----------------

    @Override public boolean ready(long island,PassiveNetwork graph,long start){return true;}

    /** The fill ports whose islands must grow before they give their rule's stream (W3): queued edits, applied on the engine's tick. */
    private final Set<Long> growth=new LinkedHashSet<>();
    /**
     * Queues, through {@code submit}, an edit of every fill port whose forward rule names a compound its island does not carry
     * (its registration at its next revision, which recompiles its island with {@link #compounds}), as
     * {@link ColumnOperation#grow} does; a port with an event already queued waits for it.
     */
    public void grow(java.util.function.Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if(growth.isEmpty())return;
        var waiting=List.copyOf(growth);growth.clear();
        for(long device:waiting) {
            var r=topology.latest().get(device);if(r==null||topology.pending(device))continue;
            submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))));
        }
    }
    /** The compounds fill port {@code device} may give: its forward rule's for the Forge tank's fluid, for its island's list. */
    public Set<String> compounds(long device) {
        Long id=byPort.get(device);var u=id==null?null:topology.converter(id);
        if(u==null||u.fill()!=device||u.mode()==ConverterUnit.Mode.OFF||u.mode()==ConverterUnit.Mode.TO_FORGE)return Set.of();
        var fluid=u.account()>0?u.accountFluid():u.fluid();if(fluid.isEmpty())return Set.of();
        var rule=rules.get().forward(fluid,tags.apply(fluid),u.closed());
        return rule==null?Set.of():new TreeSet<>(rule.toIChemE().composition().keySet());
    }

    @Override public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        if(byPort.isEmpty())return Map.of();
        Map<Long,PortPlan> plans=null;Set<Long> seen=null;
        for(var node:graph.reservoirs()) {
            Long id=byPort.get(node.id());if(id==null)continue;
            if(seen==null){seen=new HashSet<>();plans=new HashMap<>();}
            if(!seen.add(id))continue;
            var u=topology.converter(id);if(u==null)continue;
            plan(island,graph,slice,u,plans);
        }
        return plans==null?Map.of():plans;
    }
    /** Converter {@code u}'s two ports for the slice (plan 3.2, steps 1 to 4); the port it does not use is shut. */
    private void plan(long island,PassiveNetwork graph,IslandClock.Slice slice,ConverterUnit u,Map<Long,PortPlan> plans) {
        // A new plan supersedes the last: a rejected slice's reservation goes with it (plan section 5).
        reserved.remove(u.id());planned.remove(u.id());
        var model=models.apply(island);double dt=slice.seconds(time);
        int vessel=index(graph,u.id());
        Direction direction=Direction.NONE;Status s=Status.IDLE;PortPlan drain=null,fill=null;
        if(vessel<0||!(dt>0))s=Status.IDLE;
        else {
            var tank=graph.reservoirs().get(vessel);
            switch(mode(u)) {
                case OFF->s=Status.OFF;
                case TO_FORGE->direction=Direction.TO_FORGE;
                case TO_ICHEME->direction=Direction.TO_ICHEME;
                case BALANCE->{
                    double gap=fill(tank,u.closed())-u.forgeFill();
                    if(Math.abs(gap)<=u.deadband())s=Status.BALANCED;else direction=gap>0?Direction.TO_FORGE:Direction.TO_ICHEME;
                }
            }
            if(direction==Direction.TO_FORGE) {var r=reverse(island,graph,vessel,u,model,dt,slice);drain=r.plan;s=r.status;}
            if(direction==Direction.TO_ICHEME) {var r=forward(graph,vessel,u,model,dt,slice);fill=r.plan;s=r.status;}
        }
        if(u.drain()!=0)plans.put(u.drain(),drain!=null?drain:new PortPlan(u.drain(),u.drainValve(),0,0,null));
        if(u.fill()!=0)plans.put(u.fill(),fill!=null?fill:new PortPlan(u.fill(),u.fillValve(),0,0,null));
        status.put(u.id(),s);
        this.direction.put(u.id(),s==Status.CONVERTING?direction:Direction.NONE);
    }
    private record Outcome(PortPlan plan,Status status) {}
    /** Step 2: the drain port's void, on the rule that holds for the phase at its nozzle. */
    private Outcome reverse(long island,PassiveNetwork graph,int vessel,ConverterUnit u,FluidThermodynamics model,double dt,IslandClock.Slice slice) {
        var tank=graph.reservoirs().get(vessel);var state=tank.state();
        if(u.drain()==0)return new Outcome(null,Status.NO_RULE);
        int phase=drawnPhase(graph,vessel,u.drainValve(),state,model);
        var moles=FluidThermodynamics.phaseMoles(state,phase);double mass=model.phaseMass(state,phase),volume=FluidThermodynamics.phaseVolume(state,phase);
        if(tank.empty()||!(mass>0)||!(volume>0))return new Outcome(null,Status.SOURCE_EMPTY);
        var drawn=new ConversionRules.Drawn(model.components(),moles,model.molecularWeights(),state.temperature(),state.pressure(),phase==FluidThermodynamics.GAS);
        this.drawn.put(u.id(),drawn);
        var set=rules.get();var rule=set.reverse(drawn,lastRule.get(u.id()),u.closed());
        if(rule==null){lastRule.remove(u.id());var near=candidate(set,u);if(near!=null)matched.put(u.id(),near.id());else matched.remove(u.id());return new Outcome(null,near!=null?Status.OFF_SPEC:Status.NO_RULE);}
        lastRule.put(u.id(),rule.id());matched.put(u.id(),rule.id());
        if(!u.fluid().isEmpty()&&!u.fluid().equals(rule.fluid()))return new Outcome(null,Status.DESTINATION_FULL);
        double density=mass/volume,room=u.capacity()-u.stored()-u.remainder();
        if(room<LEAST_LITRES)return new Outcome(null,Status.DESTINATION_FULL);
        double heel=Math.max(LEAST_LITRES,HEEL*tank.inventory().volume()*ConversionLaws.LITRES_PER_M3),held=volume*ConversionLaws.LITRES_PER_M3-heel;
        if(held<LEAST_LITRES)return new Outcome(null,Status.SOURCE_EMPTY);
        double litres=Math.min(Math.min(maxRate(u)*dt,room),held);
        if(!(litres>0))return new Outcome(null,Status.IDLE);
        double target=ConversionLaws.kilograms(litres,density)/dt;
        reserved.put(u.id(),new Reserved(ConversionLaws.litres(target*dt,density),slice.endTick()+RESERVATION_TICKS));
        planned.put(u.id(),new Planned(Direction.TO_FORGE,rule.id(),rule.fluid(),density,null,slice.endTick()));
        return new Outcome(new PortPlan(u.drain(),u.drainValve(),target,0,null),Status.CONVERTING);
    }
    /** The first reverse rule for the Forge tank's fluid (or any, for an empty tank), or null: its ranges then do not hold (OFF_SPEC). */
    private static ConversionRule candidate(ConversionRules set,ConverterUnit u) {
        for(var r:set.rules())if(r.toForge()!=null&&(u.fluid().isEmpty()||r.fluid().equals(u.fluid()))&&(u.closed()||r.phase()==ConversionRule.Phase.LIQUID))return r;
        return null;
    }
    /** The rule converter {@code id}'s last plan read (state): the one it converts on, or the one whose ranges failed; null for none. */
    public ConversionRule matched(long id){var r=matched.get(id);return r==null?null:rules.get().rule(r);}
    /** The phase converter {@code id}'s last reverse plan drew (state), or null. */
    public ConversionRules.Drawn drawn(long id){return drawn.get(id);}
    /** Step 3: the fill port's generator, on the rule for the Forge tank's fluid, bounded by the account. */
    private Outcome forward(PassiveNetwork graph,int vessel,ConverterUnit u,FluidThermodynamics model,double dt,IslandClock.Slice slice) {
        if(u.fill()==0)return new Outcome(null,Status.NO_RULE);
        var fluid=u.account()>0?u.accountFluid():u.fluid();
        if(fluid.isEmpty())return new Outcome(null,Status.SOURCE_EMPTY);
        var rule=rules.get().forward(fluid,tags.apply(fluid),u.closed());
        drawn.remove(u.id());
        if(rule==null){matched.remove(u.id());return new Outcome(null,Status.NO_RULE);}
        matched.put(u.id(),rule.id());
        var per=perLitre(rule,model);
        // A rule naming a compound the island does not carry waits for its island to grow (W3), as a column outlet's does.
        // Only where the package can carry the rule's compounds: one without water never grows wet, and would be recompiled at every plan.
        if(per==null){if(ConversionLaws.fractions(rule.toIChemE(),model.whole())!=null)growth.add(u.fill());return new Outcome(null,Status.NO_RULE);}
        // A liquid hopper has no vessel of its own: its generator gives into the line, which is never full (W4).
        var tank=graph.reservoirs().get(vessel);
        double free=u.hopper()?Double.POSITIVE_INFINITY:(tank.inventory().volume()-FluidThermodynamics.liquidStreamVolume(tank.state()))*ConversionLaws.LITRES_PER_M3;
        double want=Math.min(maxRate(u)*dt,free);
        if(free<LEAST_LITRES)return new Outcome(null,Status.DESTINATION_FULL);
        // Whole mB out of the Forge tank into the account, enough for the slice.
        long take=Math.max(0,Math.min(u.stored(),(long)Math.ceil(want-u.account())));
        if(take>0&&!u.fluid().equals(fluid))take=0;
        if(take>0){u=u.withTank(u.fluid(),u.stored()-take,u.remainder()).withAccount(fluid,u.account()+take);topology.converter(u);}
        double litres=Math.min(want,u.account());
        if(litres<LEAST_LITRES&&u.stored()==0)return new Outcome(null,Status.SOURCE_EMPTY);
        if(!(litres>0))return new Outcome(null,Status.IDLE);
        planned.put(u.id(),new Planned(Direction.TO_ICHEME,rule.id(),fluid,per.density(),per,slice.endTick()));
        double target=ConversionLaws.kilograms(litres,per.density())/dt;
        var moles=per.moles(litres);
        return new Outcome(new PortPlan(u.fill(),u.fillValve(),target,rule.toIChemE().temperature(),moles,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,Double.NaN,tags(rule.toIChemE(),model,moles)),Status.CONVERTING);
    }
    /**
     * The tags a fill of {@code moles} gives on {@code model}'s axis (batch 2026-12-04-steam-generation, WP1): the rule's
     * contents on the stream's water, every other tag its default profile, as a generator's stated contents
     * ({@link FluidDeviceSpec#stated}); null for a rule that states none (the default profile on its moles).
     */
    static com.wormzjl.icheme.science.solute.TagSet tags(ConversionRule.ToIChemE rule,FluidThermodynamics model,double[] moles) {
        if(rule.contents().isEmpty())return null;
        var stated=new java.util.TreeMap<String,Map<String,Double>>();
        for(var e:rule.contents().entrySet())stated.put(e.getKey(),Map.of(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER,e.getValue()));
        return FluidDeviceSpec.stated(model,stated,moles);
    }
    /** A forward rule's stream per litre on {@code model}'s list: a flash once per rule revision and list. A dry and a wet
     * model list the same ids (water last), so the key names which it is: an island that grew wet asks again. */
    private ConversionLaws.PerLitre perLitre(ConversionRule rule,FluidThermodynamics model) {
        var key=rule.id()+"@"+rule.revision()+"#"+model.components()+(model.wet()?"":"#dry");
        if(perLitre.containsKey(key))return perLitre.get(key);
        var per=ConversionLaws.perLitre(rule.toIChemE(),model);perLitre.put(key,per);return per;
    }
    /** The phase a port behind {@code valve} draws from vessel node {@code vessel}: the gas at a vapour nozzle, else the heavier liquid (plan 5: the drawn phase, not the tank). */
    private static int drawnPhase(PassiveNetwork graph,int vessel,long valve,FluidThermodynamics.State state,FluidThermodynamics model) {
        var port=PassiveNetwork.PhasePort.LIQUID;
        for(var p:graph.pipes()) {
            if(p.first()==vessel&&graph.reservoirs().get(p.second()).id()==valve){port=p.firstPort();break;}
            if(p.second()==vessel&&graph.reservoirs().get(p.first()).id()==valve){port=p.secondPort();break;}
        }
        if(port==PassiveNetwork.PhasePort.VAPOR||!FluidThermodynamics.holdsLiquid(state))return FluidThermodynamics.GAS;
        return bottomLiquid(state,model);
    }
    /**
     * The liquid at a vessel's bottom: the heavier of its two, or the one it holds (WP7b: an oil-only tank's empty aqueous slot
     * read as the heavier one, and its reverse conversion stood at SOURCE_EMPTY).
     */
    static int bottomLiquid(FluidThermodynamics.State state,FluidThermodynamics model) {
        int heavy=model.heavierLiquid(state),light=heavy==FluidThermodynamics.OIL?FluidThermodynamics.AQUEOUS:FluidThermodynamics.OIL;
        return model.phaseMass(state,heavy)>0?heavy:light;
    }
    /** A vessel node's fill fraction ({@link #fill(boolean,double,double,double,double,double)}). */
    private static double fill(PassiveNetwork.Reservoir tank,boolean closed) {
        var state=tank.state();double gas=0;for(double n:FluidThermodynamics.phaseMoles(state,FluidThermodynamics.GAS))gas+=n;
        return fill(closed,tank.inventory().volume(),FluidThermodynamics.liquidStreamVolume(state),gas,state.temperature(),tank.inventory().blanket());
    }
    private static int index(PassiveNetwork graph,long id){for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id)return i;return -1;}

    /** What the island's converter ports gave and took over {@code start} to {@code end} (a solved or replayed span). */
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(byPort.isEmpty()||end<=start)return;
        // The span's booked rate per converter of the island, 0 where its ports moved nothing.
        Map<Long,Rate> span=null;
        for(var node:graph.reservoirs()){Long id=byPort.get(node.id());if(id!=null){if(span==null)span=new HashMap<>();span.putIfAbsent(id,Rate.NONE);}}
        double seconds=time.seconds(end-start);
        double[] weights=null;
        for(var b:result.boundaries()) {
            if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)continue;
            Long id=byPort.get(b.nodeId());if(id==null)continue;
            var u=topology.converter(id);if(u==null)continue;
            if(weights==null)weights=models.apply(island).molecularWeights();
            var n=b.moles();double mass=0;for(int i=0;i<n.length;i++)mass+=n[i]*weights[i];
            double litres=b.nodeId()==u.drain()?drained(u,-mass):givenIn(u,mass);
            if(span!=null)span.merge(id,b.nodeId()==u.drain()?new Rate(mass,-litres):new Rate(mass,litres),Rate::plus);
        }
        if(span!=null&&seconds>0)for(var e:span.entrySet())rate.put(e.getKey(),new Rate(e.getValue().mass()/seconds,e.getValue().litres()/seconds));
    }
    /** Reverse: {@code mass} kg left through the drain port; its litres join the remainder, whole mB go into the tank. */
    private double drained(ConverterUnit u,double mass) {
        reserved.remove(u.id());
        if(!(mass>0))return 0;
        var p=planned.get(u.id());
        if(p==null||p.direction()!=Direction.TO_FORGE){IChemE.LOGGER.error("converter status=UNPLANNED unit={} drained_kg={}",u.id(),mass);return 0;}
        double litres=ConversionLaws.litres(mass,p.density()),remainder=u.remainder()+litres;
        var fluid=u.fluid().isEmpty()?p.fluid():u.fluid();long stored=u.stored();
        if(fluid.equals(p.fluid())){long whole=Math.min((long)Math.floor(remainder),u.capacity()-stored);if(whole>0){stored+=whole;remainder-=whole;}}
        topology.converter(u.withTank(fluid,stored,remainder));
        moved.accept(u.id());
        return litres;
    }
    /** Forward: {@code mass} kg came in through the fill port; its litres leave the account, the rest goes back in whole mB. */
    private double givenIn(ConverterUnit u,double mass) {
        var p=planned.get(u.id());
        double litres=0;
        if(mass>0) {
            if(p==null||p.direction()!=Direction.TO_ICHEME){IChemE.LOGGER.error("converter status=UNPLANNED unit={} given_kg={}",u.id(),mass);return 0;}
            litres=ConversionLaws.litres(mass,p.density());
        }
        double account=u.account()-litres;
        if(account<0) {
            // More than the account (a replayed span): the rest comes out of the Forge tank, whole mB up.
            long owed=Math.min(u.stored(),(long)Math.ceil(-account));
            u=u.withTank(u.fluid(),u.stored()-owed,u.remainder());account+=owed;
            if(account<-1e-9)IChemE.LOGGER.error("converter status=OVERDRAWN unit={} litres={}",u.id(),-account);
            account=Math.max(0,account);
        }
        var fluid=!u.accountFluid().isEmpty()?u.accountFluid():p!=null?p.fluid():u.fluid();u=u.withAccount(fluid,account);
        // The unconverted part goes back to the Forge tank, whole mB; the fraction waits in the account.
        long back=Math.min((long)Math.floor(u.account()),u.capacity()-u.stored());
        if(back>0&&(u.fluid().isEmpty()||u.fluid().equals(fluid)))u=u.withTank(fluid,u.stored()+back,u.remainder()).withAccount(fluid,u.account()-back);
        topology.converter(u);
        if(litres>0)moved.accept(u.id());
        return litres;
    }
}
