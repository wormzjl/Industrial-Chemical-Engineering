package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.BoundedCpuSolveService;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialTestBasis;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Hold search by placement-sequence fuzz (phase-ports batch, 2026-09-27). Not a gate: attached to the test source set only
 * through tools/phase-ports-probes/hold-fuzz/hold-fuzz.init.gradle.
 *
 * <p>Each seed builds a small world on a grid (2 to 12 items: tanks, generators of water, nitrogen, methane or a two-phase
 * crude at a random temperature and pressure, voids, pipe runs of a random bore, pumps, compressors, inline filters and
 * pressure control valves, joined by pipe runs from any face, branches making junction pipes), places its blocks one by one
 * in a random order at random online ticks on the world's event path (the real {@link PhysicalRegistry} and
 * {@link IslandCoordinator} with one synchronous worker, run tick by tick as {@code FluidWorldAuthority.tick} runs), and then
 * runs {@code holdFuzz.slices} (120) slices at the 5 s cadence, up to the seed's first hold. Every published HELD status (seed, tick, island, committed
 * tick, reason) and every thrown exception is recorded. Everything is drawn from {@code new Random(seed)}: a seed replays
 * alone ({@code -PholdFuzzSeeds=137 -PholdFuzzVerbose=true} prints its blocks and the held island).
 *
 * <p>System properties (the init script forwards the -P switches): {@code holdFuzz.seeds} ("1-300" or "5,17,42"),
 * {@code holdFuzz.threads} (8), {@code holdFuzz.slices} (120), {@code holdFuzz.out} (report file), {@code holdFuzz.verbose},
 * {@code holdFuzz.strict} (fail on any hold or exception), {@code holdFuzz.flowValves} (one mass-flow control valve per seed
 * on a pipe between two boundaries, three target edits and a flow tally, {@link #FLOW_VALVES}; default off).
 */
class HoldFuzzTest {
    static final String DIM="minecraft:overworld";
    static final BoundedCpuSolveService.CancellationToken NEVER=new BoundedCpuSolveService.CancellationToken() {
        public long deadlineNanos(){return Long.MAX_VALUE;}public boolean isDeadlineExceeded(){return false;}
        public boolean isCancellationRequested(){return false;}public void throwIfCancellationRequested(){}
    };
    static final MaterialCatalog CATALOG=MaterialCatalog.bundled();
    static final int COMPONENTS=MaterialTestBasis.NETWORK+1,WATER=MaterialTestBasis.NETWORK,NITROGEN=MaterialTestBasis.NITROGEN;
    static final int METHANE=CATALOG.requirePackage("icheme:tjl20_methane_nitrogen").components().indexOf("Methane");
    static final double[] CRUDE=Arrays.copyOf(com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.thermo("icheme:tjl20_methane_nitrogen").crudeFeed(com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.ASSAY_ID).moleFractions(),COMPONENTS);
    /** {@code holdFuzz.timeScale} (batch 2026-11-11-minecraft-time-delta, W2): the time factor, 1 to 72; unset, the game's default ({@link com.wormzjl.icheme.science.fluid.SimulationTime#DEFAULT_FACTOR}, valve follow-ups item 5). */
    static final com.wormzjl.icheme.science.fluid.SimulationTime TIME=com.wormzjl.icheme.science.fluid.SimulationTime.of(Integer.getInteger("holdFuzz.timeScale",com.wormzjl.icheme.science.fluid.SimulationTime.DEFAULT_FACTOR));
    /**
     * {@code holdFuzz.hot} (batch 2026-11-16-solute-reaction-system, WPC-1, second draw): a crude generator delivers the crude's
     * oil liquid at 753 K ({@link #HOT_LIQUID}) at the pressure the seed draws, at least 120 kPa; the draw {@code u} that
     * gives {@code 290 + u 110} K without it is still made, so a seed's layout and order stay. Nothing else changes: tanks
     * are placed empty (decision D54) and fill from what their connections deliver. {@code holdFuzz.hot=vapour}
     * ({@link #VAPOUR}, WPV-1): WPC-1's first draw instead, the crude itself at {@code 703 + u 50} K and the drawn pressure.
     */
    static final boolean VAPOUR="vapour".equals(System.getProperty("holdFuzz.hot")),HOT=!VAPOUR&&Boolean.getBoolean("holdFuzz.hot");
    /**
     * {@code holdFuzz.coking} (WPC-1): the world wires the walls and the reactions as {@code FluidWorldAuthority} does, and a
     * crude generator states the crude's contents ({@link #CRUDE_CONTENTS}), so its stock carries its resins and asphaltenes.
     */
    static final boolean COKING=Boolean.getBoolean("holdFuzz.coking");
    /**
     * {@code holdFuzz.materialise} (WPC-2, default off): the coking measures read materialised islands ({@link World#view}).
     * Off, they read certified islands at their base, so a certified tank's tags and coke show as at its certificate's start.
     */
    static final boolean MATERIALISE=Boolean.getBoolean("holdFuzz.materialise");
    /** The engine's certificate counters the COUNTERS lines add under {@code holdFuzz.counters} (WPC-3). */
    static final List<String> RUNTIME_COUNTERS=List.of("certificatesIssued","certificatesRenewed","certificateWakes","couplingWakes","materialisations");
    /**
     * The contents a crude generator states under {@link #COKING} (none otherwise): the game's medium crude preset's (the
     * network package carries no Tia Juana assay, so the harness's crude has no contents of its own). Contents are per kg of
     * compound, so they hold for the harness's composition of the same compounds.
     */
    static final Map<String,Map<String,Double>> CRUDE_CONTENTS=COKING?crudeContents():Map.of();
    static Map<String,Map<String,Double>> crudeContents() {
        for(var p:FluidPresetCatalog.resolve(CATALOG))if(p.id().equals("icheme:medium_crude"))return p.contents();
        throw new IllegalStateException("no medium crude preset");
    }
    static final ThreadLocal<FluidThermodynamics> MODELS=ThreadLocal.withInitial(()->FluidTestSupport.networkModel().withTime(TIME));
    /** The hot generators' temperature, K, and their lowest pressure, Pa (WPC-1). */
    static final double HOT_TEMPERATURE=753,HOT_LEAST_PRESSURE=120000;
    /**
     * The tags a reaction record of the bundled catalog uses or makes (WPC-2): a reaction changes their totals inside a
     * vessel with no boundary, so the per-tag closure leaves them out; the mass closure (cuts and solids) still holds them.
     */
    static final Set<String> REACTING=reacting();
    static Set<String> reacting() {
        var ids=new TreeSet<String>();
        for(var r:CATALOG.reactions()){for(var u:r.uses())ids.add(u.tag());for(var m:r.makes())ids.add(m.tag());}
        return Set.copyOf(ids);
    }
    /**
     * Under {@link #HOT}: the oil liquid {@link #CRUDE} holds at equilibrium at 753 K and 101 325 Pa, as mole fractions (its
     * bubble point is that pressure at that temperature by construction, so a generator of it at 120 kPa or more is liquid).
     */
    static final double[] HOT_LIQUID=HOT?hotLiquid():null;
    static double[] hotLiquid() {
        var state=MODELS.get().flashTP(HOT_TEMPERATURE,101325,CRUDE.clone(),()->{});var n=state.liquidAmountsView().clone();
        double sum=0;for(double v:n)sum+=v;
        if(!(sum>0))throw new IllegalStateException("the crude holds no oil liquid at 753 K and 1 atm");
        for(int c=0;c<n.length;c++)n[c]/=sum;return n;
    }

    record Block(int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,double bore,FlowControl control,FluidDeviceSpec spec,String fluid) {
        PhysicalFluidTopology.Position position(){return new PhysicalFluidTopology.Position(DIM,x,y,z);}
        String label() {
            String what=switch(kind){case RESERVOIR->"tank";case GENERATOR->"gen["+fluid+" "+Math.round(spec.temperature())+"K "+Math.round(spec.pressure()/1000)+"kPa]";case VOID->"void";case PIPE->"pipe"+bore;
                case PUMP->"pump["+((FlowControl.Pump)control).targetVolumeFlow()+","+Math.round(((FlowControl.Pump)control).maximumAddedPressure()/1000)+"kPa]";
                case COMPRESSOR->"comp["+((FlowControl.Compressor)control).targetVolumeFlow()+","+((FlowControl.Compressor)control).maximumPressureRatio()+"]";
                case VALVE->control instanceof FlowControl.ControlValve flow?"fvalve["+flow.massTarget()+"kg/s]":"valve["+Math.round(((FlowControl.PressureValve)control).targetPressure()/1000)+"kPa]";case FILTER->"filter";default->kind.name().toLowerCase(java.util.Locale.ROOT);};
            return what+"@"+x+","+y+","+z+(kind==Kind.PUMP||kind==Kind.COMPRESSOR||kind==Kind.VALVE||kind==Kind.FILTER?">"+facing:"");
        }
    }
    record Placement(long tick,Block block) {}
    record Held(long tick,long island,long committed,String status,String state) {}
    record Outcome(long seed,List<Placement> placements,List<Held> held,List<String> exceptions,List<String> refused,long millis,long finalTick,String islands,Coking coking,int flowValves,int retargets,FlowPlan plan,long[] tally,double maxFlow) {}
    /**
     * What a seed's world did with its coke (WPC-1): the kg of {@code icheme:coke} over its vessels at the end, the tick of the
     * first, the slices solved after it, the island-slices of islands holding coke after it and how many of them were
     * certified, the refusal words that ended or refused those certificates, and the worst relative closure of an accepted
     * interval over the cuts' mass and solids together and over the tags.
     */
    record Coking(double cokeKg,long firstCoke,long solvedAfter,long islandSlicesAfter,long certifiedAfter,Map<String,Integer> refusals,double massClosure,double tagClosure,String tanks,String closureAt) {
        static final Coking NONE=new Coking(0,-1,0,0,0,Map.of(),0,0,"","");
    }

    // ---------------- world generation ----------------

    static final PhysicalFluidTopology.Direction[] DIRECTIONS=PhysicalFluidTopology.Direction.values();
    static int[] step(PhysicalFluidTopology.Direction d){return switch(d){case DOWN->new int[]{0,-1,0};case UP->new int[]{0,1,0};case NORTH->new int[]{0,0,-1};case SOUTH->new int[]{0,0,1};case WEST->new int[]{-1,0,0};case EAST->new int[]{1,0,0};};}
    static PhysicalFluidTopology.Direction opposite(PhysicalFluidTopology.Direction d){return switch(d){case DOWN->PhysicalFluidTopology.Direction.UP;case UP->PhysicalFluidTopology.Direction.DOWN;case NORTH->PhysicalFluidTopology.Direction.SOUTH;case SOUTH->PhysicalFluidTopology.Direction.NORTH;case WEST->PhysicalFluidTopology.Direction.EAST;case EAST->PhysicalFluidTopology.Direction.WEST;};}
    static boolean axial(Kind k){return k==Kind.PUMP||k==Kind.COMPRESSOR||k==Kind.VALVE||k==Kind.FILTER;}
    static boolean boundary(Kind k){return k==Kind.RESERVOIR||k==Kind.GENERATOR||k==Kind.VOID;}
    /**
     * Block {@code b} as World.place registers it, with identity {@code id}; a tank with {@code sides} is a vessel of
     * constructed equipment (WPC-2): one BULK nozzle of role VESSEL on each of those faces of its cell, as IntegrityTest
     * builds one, so {@code Integrity.constructed} holds and the reactions serve it.
     */
    static PhysicalFluidTopology.Device device(Block b,long id,List<PhysicalFluidTopology.Direction> sides) {
        var geometry=new PipeResistance.Geometry(1,b.bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        if(b.kind==Kind.PUMP||b.kind==Kind.COMPRESSOR) {
            int axis=1<<b.facing.ordinal()|1<<opposite(b.facing).ordinal();
            return PhysicalFluidTopology.Device.builder(id,b.position(),Kind.PIPE,b.facing,geometry,b.facing.y==0?b.control:new FlowControl.Passive()).build().withJoints(axis);
        }
        // holdFuzz.flowValves (batch 2026-12-08-valve-law, step 0): a flow valve is a control on a straight pipe joined along its
        // facing, as the fitting item installs one; the game fits it on an upright pipe too (PipelineFittingItem takes any straight
        // run, SightGlassGeometry.supports, and limits only the movers by InlineMoverGeometry; Device's checks set no facing rule
        // on a pipe's valve), so an upright one keeps its control.
        if(b.kind==Kind.VALVE&&b.control instanceof FlowControl.ControlValve) {
            int axis=1<<b.facing.ordinal()|1<<opposite(b.facing).ordinal();
            return PhysicalFluidTopology.Device.builder(id,b.position(),Kind.PIPE,b.facing,geometry,b.control).build().withJoints(axis);
        }
        var builder=PhysicalFluidTopology.Device.builder(id,b.position(),b.kind,b.facing,geometry,b.control);
        if(b.kind==Kind.RESERVOIR&&!sides.isEmpty())builder.ports(sides.stream().map(d->new PhysicalFluidTopology.Port(b.position(),d,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.VESSEL)).toList());
        return builder.build();
    }
    /**
     * Under {@link #HOT} (WPC-2): per tank of the seed's whole block list (known before the first placement), the sides on
     * which the finished world has a neighbour that joins it: a pipe-kind device (a pipe, or a pump or compressor laid as
     * one) whose face toward the tank meets it. No random draw: a seed's layout and order stay.
     */
    static Map<PhysicalFluidTopology.Position,List<PhysicalFluidTopology.Direction>> sides(List<Block> blocks) {
        var at=new HashMap<PhysicalFluidTopology.Position,Block>();for(var b:blocks)at.put(b.position(),b);
        var sides=new HashMap<PhysicalFluidTopology.Position,List<PhysicalFluidTopology.Direction>>();
        for(var b:blocks) {
            if(b.kind!=Kind.RESERVOIR)continue;
            var list=new ArrayList<PhysicalFluidTopology.Direction>();
            for(var d:PhysicalFluidTopology.Direction.values()) {
                var next=b.position().offset(d);var n=at.get(next);
                if(n==null||boundary(n.kind))continue;
                var device=device(n,1,List.of());
                if((device.kind()==Kind.PIPE||device.kind()==Kind.DIVERTER_VALVE)&&device.meets(next,opposite(d)))list.add(d);
            }
            if(!list.isEmpty())sides.put(b.position(),List.copyOf(list));
        }
        return sides;
    }
    /** Whether a block at this position connects towards {@code d} (an axial device only along its facing axis). */
    static boolean connects(Block b,PhysicalFluidTopology.Direction d){if(!axial(b.kind))return true;var f=step(b.facing);var s=step(d);return f[0]*s[0]+f[1]*s[1]+f[2]*s[2]!=0;}

    static final double[] BORES={.01,.02,.05,.05,.1};
    /** {@code holdFuzz.defaults}: every block as FluidWorldAuthority.place makes it (0.05 m, default controls, water
     * generators at 298.15 K and 1 atm, nitrogen tanks and voids); the random draws are still made, so a seed's layout and
     * order are the same with and without it. */
    static final boolean DEFAULTS=Boolean.getBoolean("holdFuzz.defaults");
    /** {@code holdFuzz.pipeBetween} (default true): a device never attaches directly to a piece of equipment (see {@link #world}). */
    static final boolean PIPE_BETWEEN=!"false".equals(System.getProperty("holdFuzz.pipeBetween","true"));
    static Block device(Random r,int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,double bore) {
        var drawn=drawn(r,x,y,z,kind,facing,bore);
        if(!DEFAULTS)return drawn;
        FlowControl control=switch(kind){case PUMP->new FlowControl.Pump(.01,500000);case COMPRESSOR->new FlowControl.Compressor(.05,3.0);case VALVE->new FlowControl.PressureValve(200000);default->new FlowControl.Passive();};
        FluidDeviceSpec spec=null;String fluid="";
        if(kind==Kind.GENERATOR){double[] n=new double[COMPONENTS];n[WATER]=1;spec=new FluidDeviceSpec(1,298.15,101325,n);fluid="water";}
        else if(kind==Kind.RESERVOIR||kind==Kind.VOID){spec=drawn.spec;fluid="N2";}
        return new Block(x,y,z,kind,facing,.05,control,spec,fluid);
    }
    static Block drawn(Random r,int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,double bore) {
        FlowControl control=new FlowControl.Passive();FluidDeviceSpec spec=null;String fluid="";
        switch(kind) {
            case PUMP->control=r.nextBoolean()?new FlowControl.Pump(.01,500000):new FlowControl.Pump(new double[]{.001,.01,.05}[r.nextInt(3)],new double[]{200000,500000,1000000}[r.nextInt(3)]);
            case COMPRESSOR->control=r.nextBoolean()?new FlowControl.Compressor(.05,3.0):new FlowControl.Compressor(new double[]{.01,.05,.2}[r.nextInt(3)],new double[]{1.5,3,6}[r.nextInt(3)]);
            case VALVE->control=new FlowControl.PressureValve(r.nextBoolean()?200000:new double[]{120000,150000,400000}[r.nextInt(3)]);
            case RESERVOIR,VOID->{double[] n=new double[COMPONENTS];n[NITROGEN]=1;spec=new FluidDeviceSpec(1,298.15,101325,n);fluid="N2";}
            case GENERATOR->{
                double[] n=new double[COMPONENTS];double t,p;
                switch(r.nextInt(4)) {
                    case 0->{n[WATER]=1;fluid="water";t=280+r.nextDouble()*80;p=101325+r.nextDouble()*300000;}
                    case 1->{n[NITROGEN]=1;fluid="N2";t=250+r.nextDouble()*150;p=60000+r.nextDouble()*440000;}
                    case 2->{n[METHANE]=1;fluid="CH4";t=250+r.nextDouble()*150;p=60000+r.nextDouble()*440000;}
                    default->{double u=r.nextDouble();p=101325+r.nextDouble()*300000;fluid="crude";
                        if(HOT){n=HOT_LIQUID.clone();t=HOT_TEMPERATURE;p=Math.max(p,HOT_LEAST_PRESSURE);}else{n=CRUDE.clone();t=VAPOUR?703+u*50:290+u*110;}}
                }
                spec=new FluidDeviceSpec(1,t,p,n);
                if(COKING&&fluid.equals("crude"))spec=spec.withContents(CRUDE_CONTENTS);
            }
            default->{}
        }
        return new Block(x,y,z,kind,facing,bore,control,spec,fluid);
    }
    static Kind item(Random r) {
        int k=r.nextInt(16);
        return k<2?Kind.RESERVOIR:k<4?Kind.GENERATOR:k<6?Kind.VOID:k<9?Kind.PIPE:k<11?Kind.PUMP:k<12?Kind.COMPRESSOR:k<14?Kind.FILTER:Kind.VALVE;
    }
    /** The blocks of one seed's world: a connected growth of 2 to 12 items from the origin. */
    static List<Block> world(Random r) {
        var at=new LinkedHashMap<List<Integer>,Block>();int items=2+r.nextInt(11);
        for(int item=0;item<items;item++) {
            Kind kind=item(r);double bore=BORES[r.nextInt(BORES.length)];
            if(at.isEmpty()){var facing=DIRECTIONS[2+r.nextInt(4)];put(at,kind==Kind.PIPE?device(r,0,0,0,Kind.PIPE,PhysicalFluidTopology.Direction.NORTH,bore):device(r,0,0,0,kind,facing,bore));continue;}
            for(int attempt=0;attempt<20;attempt++) {
                var blocks=new ArrayList<>(at.values());var anchor=blocks.get(r.nextInt(blocks.size()));
                var d=DIRECTIONS[r.nextInt(6)];if(!connects(anchor,d))continue;
                int length=kind==Kind.PIPE?1+r.nextInt(4):r.nextInt(3);var s=step(d);
                // holdFuzz.pipeBetween (default on, 2026-09-28): only pipes connect (decision D20), so a device drawn directly
                // against a piece of equipment gets one pipe block between them; the draws are unchanged, so a seed keeps its
                // layout wherever its devices already hang off pipes.
                if(PIPE_BETWEEN&&kind!=Kind.PIPE&&length==0&&anchor.kind!=Kind.PIPE)length=1;
                int x=anchor.x+s[0],y=anchor.y+s[1],z=anchor.z+s[2];boolean free=true;var cells=new ArrayList<int[]>();
                for(int i=0;i<=length;i++){if(at.containsKey(List.of(x+i*s[0],y+i*s[1],z+i*s[2]))){free=false;break;}cells.add(new int[]{x+i*s[0],y+i*s[1],z+i*s[2]});}
                if(!free)continue;
                // A pipe item is `length` + 1 pipes; any other item is `length` pipes and the device at the far end.
                for(int i=0;i<cells.size();i++) {
                    var c=cells.get(i);boolean last=i==cells.size()-1;
                    if(last&&kind!=Kind.PIPE)put(at,device(r,c[0],c[1],c[2],kind,axial(kind)?(r.nextBoolean()?d:opposite(d)):PhysicalFluidTopology.Direction.NORTH,bore));
                    else put(at,device(r,c[0],c[1],c[2],Kind.PIPE,PhysicalFluidTopology.Direction.NORTH,bore));
                }
                break;
            }
        }
        return List.copyOf(at.values());
    }
    static void put(Map<List<Integer>,Block> at,Block b){at.put(List.of(b.x,b.y,b.z),b);}
    /**
     * {@code holdFuzz.flowValves} (batch 2026-12-08-valve-law, steps 0 and 0d, default off): one plain pipe per seed that stands
     * between two boundaries becomes a mass-flow control valve ({@link #flowValves}); its target is edited three times after
     * the last placement ({@link World#retarget}), and each solved interval adds to its flow tally ({@link World#tally}). Every choice is a hash of the seed and the block's position ({@link #hash}), no random draw, so
     * a seed's layout and order stay; off, a seed's world, run and report are as before.
     */
    static final boolean FLOW_VALVES=Boolean.getBoolean("holdFuzz.flowValves");
    /** The flow valves' sensor: any fixed identity (a control valve with no sensor is bare and regulates nothing). */
    static final UUID FLOW_SENSOR=new UUID(0x7661_6c76_655f_6c61L,0x77_5f73_7465_7030L);
    /** The flow valves' mass targets at placement and at the later edits, kg/s. */
    static final double[] FLOW_TARGETS={.02,.2,2,20},FLOW_RETARGETS={0,.02,.2,2,20};
    /** A 64-bit mix of the seed, the block's position and {@code salt}, as tools/floating-roof-tanks' {@code opens}. */
    static long hash(long seed,Block b,long salt) {
        long h=seed*0x9E3779B97F4A7C15L+(b.x*73856093L^b.y*19349663L^b.z*83492791L)+salt*0xD6E8FEB86659FD93L;
        h^=h>>>33;h*=0xff51afd7ed558ccdL;h^=h>>>33;h*=0xc4ceb9fe1a85ec53L;h^=h>>>33;
        return h;
    }
    /** The seed's placements with its flow valve, if any ({@link #flowValves}): the valve's block and how its facing was chosen. */
    record FlowPlan(List<Placement> placements,Block valve,String facing) {}
    /** Whether neighbours {@code a} and {@code n} ({@code n} at {@code a} + {@code d}) join, by the compiler's own rule on their registered devices. */
    static boolean joined(Block a,Block n,PhysicalFluidTopology.Direction d){return device(a,1,List.of()).joins(device(n,2,List.of()),a.position(),d);}
    /**
     * The boundary kinds reached from {@code start} over joined blocks, never entering {@code skip} and never passing a
     * boundary block (a vessel ends the line).
     */
    static Set<Kind> reach(Map<PhysicalFluidTopology.Position,Block> at,Block start,Block skip) {
        var kinds=EnumSet.noneOf(Kind.class);var seen=new HashSet<PhysicalFluidTopology.Position>();var queue=new ArrayDeque<Block>();
        queue.add(start);seen.add(start.position());seen.add(skip.position());
        while(!queue.isEmpty()) {
            var b=queue.poll();
            if(boundary(b.kind)){kinds.add(b.kind);continue;}
            for(var d:DIRECTIONS){var n=at.get(b.position().offset(d));if(n!=null&&!seen.contains(n.position())&&joined(b,n,d)){seen.add(n.position());queue.add(n);}}
        }
        return kinds;
    }
    /**
     * Under {@link #FLOW_VALVES} (step 0d): the seed's flow valve. A candidate is a plain pipe with exactly two joined
     * neighbours, on opposite faces, each reaching a boundary ({@link #reach}); the one with the smallest unsigned
     * {@link #hash} becomes a mass-flow control valve, its target from hash bits 1 and 2. It faces the flow as a player fits
     * it: positive flow runs from the valve's node out of the face it points at (PhysicalFluidTopology: an actuator's outlet
     * is its facing face, and its control run is stated from its node), and a flow valve passes positive flow only. So it
     * points away from the one side that reaches a generator; else toward the one side that reaches a void; else by hash
     * bit 3. Drawn valves keep their pressure control. No random draw: a seed's layout and order stay.
     */
    static FlowPlan flowValves(long seed,List<Placement> placements) {
        if(!FLOW_VALVES)return new FlowPlan(placements,null,"");
        var at=new HashMap<PhysicalFluidTopology.Position,Block>();for(var p:placements)at.put(p.block().position(),p.block());
        Block best=null;long bestHash=0;PhysicalFluidTopology.Direction axis=null;Set<Kind> plus=null,minus=null;
        for(var p:placements) {
            var b=p.block();if(b.kind!=Kind.PIPE)continue;
            var sides=new ArrayList<PhysicalFluidTopology.Direction>();
            for(var d:DIRECTIONS){var n=at.get(b.position().offset(d));if(n!=null&&joined(b,n,d))sides.add(d);}
            if(sides.size()!=2||sides.get(1)!=opposite(sides.get(0)))continue;
            var d=sides.get(0);
            var a=reach(at,at.get(b.position().offset(d)),b);if(a.isEmpty())continue;
            var c=reach(at,at.get(b.position().offset(opposite(d))),b);if(c.isEmpty())continue;
            long h=hash(seed,b,0);
            if(best==null||Long.compareUnsigned(h,bestHash)<0){best=b;bestHash=h;axis=d;plus=a;minus=c;}
        }
        if(best==null)return new FlowPlan(placements,null,"");
        boolean genPlus=plus.contains(Kind.GENERATOR),genMinus=minus.contains(Kind.GENERATOR),voidPlus=plus.contains(Kind.VOID),voidMinus=minus.contains(Kind.VOID);
        PhysicalFluidTopology.Direction facing;String how="layout";
        if(genPlus!=genMinus)facing=genPlus?opposite(axis):axis;
        else if(voidPlus!=voidMinus)facing=voidPlus?axis:opposite(axis);
        else{facing=(bestHash>>>3&1)==0?axis:opposite(axis);how="hash";}
        var valve=new Block(best.x,best.y,best.z,Kind.VALVE,facing,best.bore,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,FLOW_TARGETS[(int)(bestHash>>>1&3)],FLOW_SENSOR,1),best.spec,best.fluid);
        var list=new ArrayList<Placement>();
        for(var p:placements)list.add(p.block()==best?new Placement(p.tick(),valve):p);
        return new FlowPlan(List.copyOf(list),valve,how);
    }
    /** A random order and random online ticks: several blocks in one tick, a few ticks apart, or a slice or more apart. */
    static List<Placement> placements(Random r,List<Block> blocks) {
        var order=new ArrayList<>(blocks);Collections.shuffle(order,r);var list=new ArrayList<Placement>();long tick=100;
        for(var b:order) {
            int k=r.nextInt(10);tick+=k<2?0:k<7?1+r.nextInt(60):60+r.nextInt(340);
            list.add(new Placement(tick,b));
        }
        return list;
    }

    // ---------------- the world ----------------

    static final class World {
        final FluidThermodynamics model;
        final WorldTopologyLedger ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(CATALOG));
        final Map<Long,IslandCoordinator.Attempt> attempts=new LinkedHashMap<>();
        final Map<Long,ProcessSolveJobs.FluidIslandCommand> commands=new HashMap<>();
        long requests;
        final List<Held> held=new ArrayList<>();
        final IslandCoordinator coordinator;
        final PhysicalRegistry registry;
        /** Under {@link #COKING}: the shafts, the health, the walls and the reactions, as FluidWorldAuthority builds them; null otherwise. */
        ShaftTrains shafts;MachineHealth health;Integrity integrity;Reactions reactions;
        /** Under {@link #COKING}: the coke and closure measures of {@link Coking}. */
        double massClosure,tagClosure;String closureAt="";long firstCoke=-1,solvedAfter,islandSlicesAfter,certifiedAfter;final Map<String,Integer> refusals=new TreeMap<>();
        World(FluidThermodynamics model) {
            this.model=model;
            coordinator=new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers(){return 1-attempts.size();}
                public long nextRequestId(){return ++requests;}
                public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command){attempts.put(attempt.slice().requestId(),attempt);commands.put(attempt.slice().requestId(),command);return true;}
                public void cancel(long request){}
            },changed->{
                for(var snapshot:changed)if(held.isEmpty()&&snapshot.status().startsWith("HELD")) {
                    held.add(new Held(ledger.onlineTick(),snapshot.id(),snapshot.clock().committedTick(),snapshot.status(),describe(snapshot)));
                    break;
                }
            },
                    ()->0L,new IslandCoordinator.Settings(Long.getLong("holdFuzz.wallNanos",IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS),Long.getLong("holdFuzz.softNanos",IslandCoordinator.Settings.DEFAULT_SOFT_BUDGET_NANOS),64,false,100,CertificatePolicy.defaults()).withTime(TIME),ledger::onlineTick);
            registry=new PhysicalRegistry(ledger,model,InlineFilter.empty(),new PhysicalRegistry.Host() {
                public IslandCoordinator coordinator(){return coordinator;}
                public void topology(String dimension,Set<UUID> events,Set<Long> affected,List<IslandCoordinator.Replacement> replacements,long committed,long online,
                                     Map<Long,PassiveNetwork.Reservoir> additions,Set<Long> removals,Map<Long,InlineFilter> releasedFilters,Runnable commit) {
                    coordinator.topology(events,affected,replacements,model,committed,online,additions,removals,releasedFilters,commit);
                }
                public boolean acceptsRecovery(UUID player){return true;}
                public void refused(UUID event,String reason){}
                public void committed(Set<Long> removed,Set<Long> recompiled){}
            });
            registry.load();
            if(COKING) {
                // As FluidWorldAuthority's constructor (its lines on the shafts, the health, the walls and the reactions), with
                // the game's default settings (no config loaded) and a host with no breach valves, no pollution and the
                // world's corrosion standards. Left out: electric stores, stills, columns, converters, the separators' port (the
                // harness wires no coordinator ports in any form), controls and the presentation, which the harness's worlds do
                // not build.
                shafts=new ShaftTrains(ledger,registry::owner,coordinator);coordinator.shafts(shafts);shafts.host(ShaftTrains.Host.NONE);
                health=new MachineHealth(ledger,registry::owner,coordinator,id->MachineHealth.tracked(ledger.active().get(id)),id->{var r=ledger.active().get(id);return r==null?null:r.device().control();},com.wormzjl.icheme.IChemE::wearSettings,com.wormzjl.icheme.IChemE::integritySettings);shafts.health(health);
                var standards=FluidWorldAuthority.corrosionStandards(CATALOG,model);
                integrity=new Integrity(ledger,registry::owner,coordinator,health,com.wormzjl.icheme.IChemE::integritySettings,new Integrity.Host() {
                    public boolean close(long id){return true;}
                    public boolean open(long id){return true;}
                    public void release(long id){}
                    public double corrosiveAir(PhysicalFluidTopology.Position p){return 0;}
                    public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds){return standards.apply(compounds);}
                });shafts.integrity(integrity);
                reactions=new Reactions(ledger,registry::owner,coordinator,CATALOG.reactions(),com.wormzjl.icheme.IChemE::integritySettings);integrity.deposits(reactions::depositRate);integrity.booksCoke(reactions::booksCoke);integrity.salts(CATALOG.reactions());reactions.saltLoads(integrity::saltLoad);shafts.reactions(reactions);coordinator.tagPlans(reactions::plan);
                reactions.combustion(CATALOG);reactions.cokeLoads(integrity::cokeLoad);coordinator.decokes(reactions::decokes);
            }
        }
        /**
         * As FluidWorldAuthority.place, with the block's own control, bore and spec (a player's edits made at placement).
         * The engine has no portless mover since 0.16.2 (batch 2026-10-28-old-mover-removal): a drawn pump or compressor
         * goes in line on a straight pipe joined along its facing, as the fitting item installs it, and an upright one,
         * which no in-line mover fits, is that straight pipe without its mover. The draws are unchanged.
         */
        /** Under {@link #HOT} (WPC-2): per tank position, the sides its ports face ({@link #sides}); empty otherwise. */
        Map<PhysicalFluidTopology.Position,List<PhysicalFluidTopology.Direction>> tankSides=Map.of();
        void place(Block b) {
            long id=ledger.nextIdentity();
            var device=device(b,id,tankSides.getOrDefault(b.position(),List.of()));
            var spec=b.spec!=null?b.spec:FluidDeviceSpec.nitrogen(CATALOG);
            registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
            if(device.control() instanceof FlowControl.ControlValve)flowValves.put(id,b);
        }
        /** Under {@link #FLOW_VALVES}: the placed flow valves by identity, and the target edits submitted. */
        final Map<Long,Block> flowValves=new LinkedHashMap<>();int retargets;
        /** Under {@link #FLOW_VALVES} (step 0d): the flow valve's tally over the solved intervals ({@link #tally}). */
        long intervals,flowing,regulating,open,closed,otherModes;double maxFlow;
        /**
         * One solved interval's result, read once where the attempt completes: per flow valve connection (a mass-flow control
         * valve that is not bare), one interval; flowing where its average flow exceeds 1e-3 kg/s in magnitude, by its end mode;
         * closed where that mode is CLOSED. Every solved result counts: the harness does not see here whether the coordinator
         * commits it.
         */
        void tally(PassiveIntervalSolver.Result result) {
            var pipes=result.graph().pipes();var flows=result.averageMassFlows();var modes=result.endpointModes();
            for(int i=0;i<pipes.size();i++) {
                if(!(pipes.get(i).control() instanceof FlowControl.ControlValve v)||!v.massControl()||v.bare())continue;
                intervals++;double f=i<flows.length?Math.abs(flows[i]):0;maxFlow=Math.max(maxFlow,f);
                var mode=i<modes.size()?modes.get(i):null;
                if(mode==FlowControl.Mode.CLOSED)closed++;
                if(f>1e-3){flowing++;if(mode==FlowControl.Mode.VALVE_REGULATING)regulating++;else if(mode==FlowControl.Mode.VALVE_OPEN)open++;else otherModes++;}
            }
        }
        /**
         * Under {@link #FLOW_VALVES}: edit round {@code round} of the flow valves' targets, each from {@link #FLOW_RETARGETS} by the
         * hash of the seed, its position and the round, submitted as a player's edit (RegulatingValveHoldTest); an equal target
         * is skipped, a refused edit goes to the seed's refused list.
         */
        void retarget(long seed,int round,List<String> refused) {
            for(var e:flowValves.entrySet()) {
                long id=e.getKey();var reg=ledger.active().get(id);
                if(reg==null||!(reg.device().control() instanceof FlowControl.ControlValve valve))continue;
                double t=FLOW_RETARGETS[(int)Long.remainderUnsigned(hash(seed,e.getValue(),round),FLOW_RETARGETS.length)];
                if(t==valve.massTarget())continue;
                try {
                    registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(reg.device().withControl(valve.withTarget(t)),reg.spec(),reg.revision()+1))),ledger.nextIdentity(),null);
                    retargets++;
                } catch(IllegalArgumentException invalid){refused.add(e.getValue().label()+" retarget "+round+" to "+t+": "+invalid.getMessage());}
            }
        }
        void tick() {
            ledger.tick();
            // FluidWorldAuthority.tick's order: the shafts' cadence and the reactions' growth before the runtime's tick, the
            // shafts', walls' and health's queued events after the topology's, the health's, walls' and reactions' cadence last.
            if(COKING){if(ledger.onlineTick()%ElectricStores.CADENCE==0)shafts.cadence();reactions.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));}
            coordinator.tick();
            if(ledger.hasPendingEvents()){registry.applyPending();coordinator.pumpIfUseful();}
            if(COKING) {
                if(shafts.hasEvents()){shafts.apply();if(ledger.hasPendingEvents())registry.applyPending();coordinator.pumpIfUseful();}
                if(integrity.hasEvents()){integrity.apply();if(ledger.hasPendingEvents())registry.applyPending();coordinator.pumpIfUseful();}
                if(health.hasEvents()){health.apply();coordinator.pumpIfUseful();}
            }
            for(long request:List.copyOf(attempts.keySet())) {
                var attempt=attempts.remove(request);var command=commands.remove(request);
                var result=(ProcessSolveJobs.FluidIslandSolveResult)command.solve(NEVER);
                if(FLOW_VALVES)result.candidate().ifPresent(this::tally);
                if(COKING){result.candidate().ifPresent(c->closure(command.model(),command.snapshot(),c,attempt.islandId(),attempt.slice()));if(firstCoke>=0)solvedAfter++;}
                coordinator.completed(attempt,Optional.of(result));
            }
            coordinator.pump();
            if(COKING) {
                if(ledger.onlineTick()%ElectricStores.CADENCE==0){health.cadence();integrity.cadence();reactions.cadence();}
                if(ledger.onlineTick()%100==0)cokeSlice();
            }
        }
        /**
         * Under {@link #HOT}, one slice after the last placement (WPC-2): each ported tank's joins proved at its nozzles, not
         * by block presence: per port, whether the registered tank and the registered device across that face join by the
         * compiler's own rule ({@code Device.joins}, both sides' meets and the kinds). A {@code PORTS} line per tank, with
         * {@code linked}, the connections to its node in its islands' graphs (a port whose run leads nowhere joins and links
         * nothing); a tank with fewer joins than ports goes to the seed's refused list.
         */
        void joins(List<String> refused) {
            var at=new HashMap<PhysicalFluidTopology.Position,PhysicalFluidTopology.Device>();for(var r:ledger.active().values())at.put(r.device().position(),r.device());
            for(var e:tankSides.entrySet()) {
                var tank=at.get(e.getKey());long id=tank==null?-1:tank.id();int joined=0,linked=0;
                for(var d:e.getValue()){var other=at.get(e.getKey().offset(d));if(tank!=null&&other!=null&&tank.joins(other,e.getKey(),d))joined++;}
                for(var s:coordinator.observe()) {
                    var g=s.graph();int node=-1;
                    for(int i=0;i<g.reservoirs().size();i++)if(g.reservoirs().get(i).id()==id)node=i;
                    if(node<0)continue;
                    for(var p:g.pipes())if(p.first()==node||p.second()==node)linked++;
                }
                int ports=e.getValue().size();
                tanks.append("  PORTS tank=").append(id).append(" ports=").append(ports).append(" joined=").append(joined).append(" linked=").append(linked).append('\n');
                if(joined<ports)refused.add("tank "+id+"@"+e.getKey().x()+","+e.getKey().y()+","+e.getKey().z()+": "+joined+" of "+ports+" ports joined at its nozzles");
            }
        }
        /**
         * The islands the coking measures read mid-run: each as its last committed state shows it ({@code presentation}, a
         * certified island at its certificate's state for the tick it reads as, not at its base: WPS-1 found 7.117 kg of fines
         * where the base showed 0.008), a read that changes nothing (WPC-3); or under {@link #MATERIALISE} materialised first
         * ({@code snapshots}), which books the replayed span the reactions' cadence then reads (WPC-2).
         */
        List<IslandCoordinator.Snapshot> view() {
            if(MATERIALISE)return coordinator.snapshots();
            var out=new ArrayList<IslandCoordinator.Snapshot>();for(var s:coordinator.observe())out.add(coordinator.presentation(s.id()));return out;
        }
        /** The COKING_TANKS lines of this seed (WPC-1). */
        final StringBuilder tanks=new StringBuilder();
        /** {@link #tanks(String,List)} on the islands as stored ({@link #view}): a mid-run reading, which moves nothing (WPC-3). */
        void tanks(String slice){tanks(slice,view());}
        /**
         * One COKING_TANKS line at slice {@code slice} over {@code islands}: per tank (a RESERVOIR node), its temperature, its oil
         * liquid's kg, its asphaltene cores and coke fines per kg of that liquid (a tank without tags at its defaults) and its
         * coke solid's kg; {@code certified} where its island is certified at that moment (WPC-3; the reading is the
         * certificate's state at the island's tick, {@link #view}).
         */
        void tanks(String slice,List<IslandCoordinator.Snapshot> islands) {
            tanks.append("  COKING_TANKS slice=").append(slice);
            for(var s:islands) {
                String mark=s.certificate().isPresent()?" certified":"";
                var on=coordinator.model(s.id());var axis=on.tagModel();int cores=-1,fines=-1;
                if(axis!=null)for(int t=0;t<axis.tagCount();t++){var id=axis.tags().get(t).id();if(id.equals("asphaltene_cores"))cores=t;if(id.equals("coke_fines"))fines=t;}
                for(var node:s.graph().reservoirs()) {
                    if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
                    var st=node.state();double oil=on.phaseMass(st,FluidThermodynamics.OIL);
                    var held=axis==null||axis.tagCount()==0?null:node.inventory().tags()!=null?node.inventory().tags():axis.defaults(node.inventory().moles());
                    double c=held==null||cores<0||!(oil>0)?0:held.total(cores)/oil,f=held==null||fines<0||!(oil>0)?0:held.total(fines)/oil;
                    double coke=0;for(var p:node.inventory().solids().populations())if(p.material().id().equals("icheme:coke"))coke+=p.massKg();
                    tanks.append(String.format(Locale.ROOT," [%d T=%.1f oil=%.4g cores=%.4g fines=%.4g coke=%.4g%s]",node.id(),st.temperature(),oil,c,f,coke,mark));
                }
            }
            tanks.append('\n');
        }
        /** The kg of icheme:coke over the vessels of island snapshot {@code s}. */
        static double coke(PassiveNetwork graph) {
            double kg=0;
            for(var node:graph.reservoirs())if(!node.fixed())for(var p:node.inventory().solids().populations())if(p.material().id().equals("icheme:coke"))kg+=p.massKg();
            return kg;
        }
        /** At each slice boundary: the first coke, then each island holding coke, certified or not, and its refusal words. */
        void cokeSlice() {
            for(var s:view()) {
                if(coke(s.graph())<=0)continue;
                if(firstCoke<0){firstCoke=ledger.onlineTick();continue;}
                islandSlicesAfter++;
                if(s.certificate().isPresent())certifiedAfter++;
                else{var why=coordinator.certificationRefusal(s.id());if(why!=null&&!why.isEmpty())refusals.merge(why.length()>90?why.substring(0,90):why,1,Integer::sum);}
            }
        }
        /**
         * One accepted interval's closure: the vessels' and junctions' fluid mass and solids at its end less its start against
         * what its boundaries moved (moles times molar mass, solids by their direction), and per tag the stock's change against
         * its tag boundaries (a stock without tags at its defaults), as TagLedgerTest reads them; the largest relative difference.
         * Both on the island's own model {@code on}: its components and its tag axis, not the world's.
         * The mass sum holds every non-fixed node, vessels and junction buffers alike, fluid and solids, and the boundaries'
         * moles and solids, and each filter's captured cake at the start and the end (WPT-1: the engine books a capture from the
     * stream to the connection's cake with no boundary). Where an interval sets a new worst value, {@link #closureAt}
         * keeps where it came from (WPC-3): the slice's ticks, the island, the residual and the parts by kind, the cakes among
         * them, so that a diagnosis reads at once which part moved.
         */
        void closure(FluidThermodynamics on,PassiveNetwork start,PassiveIntervalSolver.Result result,long island,IslandClock.Slice slice) {
            var mw=on.molecularWeights();var end=result.graph();
            double s=0,e=0,in=0,scale=0;
            // The parts (kg): fluid of vessels and of junctions, start and end; boundary fluid in; solids by material, the
            // nodes' change and what the boundaries brought; the filter cakes' captured mass, start and end.
            double[] vessels=new double[2],junctions=new double[2],cakes=new double[2];double fluidIn=0;
            var solidsHeld=new TreeMap<String,double[]>();var solidsIn=new TreeMap<String,Double>();
            PassiveNetwork[] graphs={start,end};
            for(int k=0;k<2;k++) {
                for(var node:graphs[k].reservoirs())if(!node.fixed()){
                    var n=node.inventory().moles();double fluid=0;for(int c=0;c<n.length;c++)fluid+=n[c]*mw[c];
                    (node.junction()?junctions:vessels)[k]+=fluid;
                    for(var p:node.inventory().solids().populations())solidsHeld.computeIfAbsent(p.material().id(),id->new double[2])[k]+=p.massKg();
                    if(k==0)s+=fluid+node.inventory().solids().massKg();else e+=fluid+node.inventory().solids().massKg();
                }
                for(var pipe:graphs[k].pipes())if(pipe.filter()!=null){double kg=pipe.filter().captured().massKg();cakes[k]+=kg;if(k==0)s+=kg;else e+=kg;}
            }
            for(var b:result.boundaries()){var n=b.moles();double kg=0;for(int c=0;c<n.length&&c<mw.length;c++)kg+=n[c]*mw[c];in+=kg+b.solidDirection()*b.solids().massKg();scale+=Math.abs(kg)+b.solids().massKg();
                fluidIn+=kg;for(var p:b.solids().populations())solidsIn.merge(p.material().id(),b.solidDirection()*p.massKg(),Double::sum);}
            double denominator=Math.max(Math.max(s,e),scale);
            if(denominator>0) {
                double relative=Math.abs((e-s)-in)/denominator;
                if(relative>massClosure) {
                    var at=new StringBuilder(String.format(Locale.ROOT,"ticks=%d-%d island=%d residual=%.6e kg of %.6e; fluid vessels %.9e->%.9e junctions %.9e->%.9e in %.9e; solids",
                            slice.startTick(),slice.endTick(),island,(e-s)-in,denominator,vessels[0],vessels[1],junctions[0],junctions[1],fluidIn));
                    var ids=new TreeSet<String>(solidsHeld.keySet());ids.addAll(solidsIn.keySet());
                    for(var id:ids){var h=solidsHeld.getOrDefault(id,new double[2]);at.append(String.format(Locale.ROOT," %s %.9e->%.9e in %.9e",id,h[0],h[1],solidsIn.getOrDefault(id,0.0)));}
                    at.append(String.format(Locale.ROOT,"; cakes %.9e->%.9e",cakes[0],cakes[1]));
                    closureAt=at.toString();
                }
                massClosure=Math.max(massClosure,relative);
            }
            var axis=on.tagModel();if(axis==null||axis.tagCount()==0)return;
            var st=new double[axis.tagCount()];var et=new double[st.length];var entered=new double[st.length];var left=new double[st.length];
            for(var node:start.reservoirs())if(!node.fixed()){var held=node.inventory().tags()!=null?node.inventory().tags():axis.defaults(node.inventory().moles());for(int t=0;t<st.length;t++)st[t]+=held.total(t);}
            for(var node:end.reservoirs())if(!node.fixed()){var held=node.inventory().tags()!=null?node.inventory().tags():axis.defaults(node.inventory().moles());for(int t=0;t<et.length;t++)et[t]+=held.total(t);}
            for(var b:result.tagBoundaries())for(int t=0;t<st.length;t++)(b.direction()>0?entered:left)[t]+=b.kg().total(t);
            for(int t=0;t<st.length;t++){if(REACTING.contains(axis.tags().get(t).id()))continue;double d=Math.max(Math.max(Math.abs(st[t]),Math.abs(et[t])),Math.max(Math.abs(entered[t]),Math.abs(left[t])));if(d>0)tagClosure=Math.max(tagClosure,Math.abs((et[t]-st[t])-(entered[t]-left[t]))/d);}
        }
        void runTo(long tick){while(held.isEmpty()&&ledger.onlineTick()<tick)tick();}
        static String describe(IslandCoordinator.Snapshot s) {
            var b=new StringBuilder("island "+s.id()+" committed="+s.clock().committedTick()+" status="+s.status()+"\n");
            var g=s.graph();
            for(int i=0;i<g.reservoirs().size();i++){var n=g.reservoirs().get(i);var st=n.state();
                b.append("    node ").append(i).append(" id=").append(n.id()).append(' ').append(n.kind()).append(" z=").append(n.elevation()).append(" P=").append(st.pressure()).append(" T=").append(st.temperature()).append(" m=").append(st.mass()).append(" liq=").append(FluidThermodynamics.phaseVolume(st,FluidThermodynamics.OIL)).append(" water=").append(FluidThermodynamics.phaseVolume(st,FluidThermodynamics.AQUEOUS)).append(" vap=").append(st.vaporVolume())
                        .append(" stockMol=").append(Arrays.toString(n.inventory().moles()))
                        .append(" stockJ=").append(n.inventory().internalEnergy())
                        .append(" solidKg=").append(n.inventory().solids().massKg()).append('\n');}
            for(int i=0;i<g.pipes().size();i++){var p=g.pipes().get(i);
                b.append("    pipe ").append(i).append(' ').append(p.first()).append("->").append(p.second()).append(' ').append(p.control()).append(" areaM2=").append(p.minimumArea()).append(" blocked=").append(p.blockedDirections()).append(" filter=").append(p.filter()!=null).append(" ports=").append(p.firstPort()).append('/').append(p.secondPort()).append('\n');}
            s.lastResult().ifPresent(r->b.append("    last modes=").append(r.endpointModes()).append(" endpoint flows=").append(Arrays.toString(r.endpointFlows())).append(" average flows=").append(Arrays.toString(r.averageMassFlows())).append('\n'));
            return b.toString();
        }
    }

    /** SINGLE-USE PROBE (step 0 of the O4 build, the split): per seed, the feedable/unfeedable counts and notes. */
    static final Map<Long,String> SPLIT=new ConcurrentHashMap<>();
    static Outcome run(long seed,int slices,boolean verbose) {
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.o4SplitHere.set(new long[2]);com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.o4SplitNotes.get().setLength(0);
        try{return runSeed(seed,slices,verbose);}
        finally{var c=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.o4SplitHere.get();SPLIT.put(seed,c[0]+"/"+c[1]+com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.o4SplitNotes.get());}
    }
    static Outcome runSeed(long seed,int slices,boolean verbose) {
        var r=new Random(seed);var drawn=world(r);var plan=flowValves(seed,placements(r,drawn));var placements=plan.placements();
        var blocks=FLOW_VALVES?placements.stream().map(Placement::block).toList():drawn;
        var exceptions=new ArrayList<String>();var refused=new ArrayList<String>();long started=System.nanoTime();
        World w=null;String islands="";
        try {
            w=new World(MODELS.get());
            if(HOT)w.tankSides=sides(blocks);
            for(var p:placements) {
                w.runTo(p.tick);
                if(!w.held.isEmpty())break;
                try{w.place(p.block);}
                catch(IllegalArgumentException invalid){refused.add(p.block.label()+": "+invalid.getMessage());}
            }
            long from=placements.getLast().tick,end=from+100L*slices;
            // Owner, 2026-11-10: a seed stops at its first hold.
            while(w.held.isEmpty()&&w.ledger.onlineTick()<end) {
                w.tick();
                if(COKING&&(w.ledger.onlineTick()==from+2000||w.ledger.onlineTick()==from+8000))w.tanks(Long.toString((w.ledger.onlineTick()-from)/100));
                if(HOT&&w.ledger.onlineTick()==from+100)w.joins(refused);
                if(FLOW_VALVES&&w.ledger.onlineTick()>from&&(w.ledger.onlineTick()-from)%3000==0&&w.ledger.onlineTick()-from<=9000)w.retarget(seed,(int)((w.ledger.onlineTick()-from)/3000),refused);
            }
            if(verbose)for(var h:w.held)System.out.println("FUZZ_VERBOSE_HELD seed="+seed+" tick="+h.tick()+"\n"+h.state());
            // WPC-3: the seed's end reading materialises every island (a save's read), after the last tick: it cannot change the run.
            if(COKING)w.tanks("end@"+(w.ledger.onlineTick()-from)/100,w.coordinator.snapshots());
            var b=new StringBuilder();for(var s:w.coordinator.observe())b.append(s.id()).append(':').append(s.status().length()>60?s.status().substring(0,60):s.status()).append(';');islands=b.toString();
            if(verbose)for(var s:w.coordinator.observe())System.out.println("FUZZ_VERBOSE_END seed="+seed+" "+World.describe(s));
        } catch(Throwable failure) {
            var sw=new StringWriter();failure.printStackTrace(new PrintWriter(sw));var lines=sw.toString().lines().limit(12).toList();
            exceptions.add(String.join(" | ",lines));
        }
        Coking coking=Coking.NONE;
        if(COKING&&w!=null) {
            // The end's coke count on the materialised islands (WPC-3); as stored if a failure left none to materialise.
            List<IslandCoordinator.Snapshot> last;try{last=w.coordinator.snapshots();}catch(RuntimeException failed){last=w.coordinator.observe();}
            double kg=0;for(var s:last)kg+=World.coke(s.graph());
            coking=new Coking(kg,w.firstCoke,w.solvedAfter,w.islandSlicesAfter,w.certifiedAfter,Map.copyOf(w.refusals),w.massClosure,w.tagClosure,w.tanks.toString(),w.closureAt);
            if(Math.max(w.massClosure,w.tagClosure)>1e-9)exceptions.add(String.format(Locale.ROOT,"CLOSURE mass %.3e tags %.3e above 1e-9",w.massClosure,w.tagClosure));
        }
        return new Outcome(seed,placements,w==null?List.of():List.copyOf(w.held),exceptions,refused,(System.nanoTime()-started)/1_000_000,w==null?-1:w.ledger.onlineTick(),islands,coking,w==null?0:w.flowValves.size(),w==null?0:w.retargets,plan,
                w==null?new long[6]:new long[]{w.intervals,w.flowing,w.regulating,w.open,w.closed,w.otherModes},w==null?0:w.maxFlow);
    }

    /** The reproduction of one hold class (repro/): the seed's world, replayed alone, must commit without a hold or an
     * exception. Fails on 65583a38 for every class seed named in the review's class table. */
    static void assertSeedRunsClean(long seed) {
        var o=run(seed,Integer.getInteger("holdFuzz.slices",120),Boolean.getBoolean("holdFuzz.verbose"));
        var layout=new StringBuilder();for(var p:o.placements())layout.append(p.tick()).append(':').append(p.block().label()).append(' ');
        System.out.println("REPRO seed="+seed+" layout "+layout);
        for(var h:o.held())System.out.println("REPRO seed="+seed+" "+h);
        assertTrue(o.exceptions().isEmpty(),"seed "+seed+" threw: "+o.exceptions());
        assertTrue(o.held().isEmpty(),"seed "+seed+" held "+o.held().size()+" times, first: "+(o.held().isEmpty()?"":o.held().getFirst()));
    }

    // ---------------- classification ----------------

    static String classify(String status) {
        // A phase hold, by its prefix since 2026-10-17 or its old one: literals, so the harness compiles against either code.
        if(status.startsWith("HELD (phases)")||status.startsWith("HELD (thermo domain)"))return "c:phase-hold";
        if(status.contains("Singular Newton Jacobian")&&status.contains("active-set pass=0")&&!status.contains("Substep")&&!status.contains("Interval"))return "d:singular-pass0";
        if(status.startsWith("HELD: Interval substep limit")&&status.matches("(?s).*Backward-Euler state change #=\\d{3,}.*"))return "a:state-change-lock";
        if(status.contains("Matrix values must be finite")||status.contains("No finite Jacobian"))return "b:trace-underflow";
        return "e:new";
    }
    static List<Long> seeds(String spec) {
        var list=new ArrayList<Long>();
        for(var part:spec.split(",")){part=part.trim();if(part.isEmpty())continue;int dash=part.indexOf('-',1);if(dash>0){long a=Long.parseLong(part.substring(0,dash)),b=Long.parseLong(part.substring(dash+1));for(long s=a;s<=b;s++)list.add(s);}else list.add(Long.parseLong(part));}
        return list;
    }

    @Test void placementSequenceFuzz() throws Exception {
        var seeds=seeds(System.getProperty("holdFuzz.seeds","1-20"));int threads=Integer.getInteger("holdFuzz.threads",8);int slices=Integer.getInteger("holdFuzz.slices",120);
        boolean verbose=Boolean.getBoolean("holdFuzz.verbose");String out=System.getProperty("holdFuzz.out","build/hold-fuzz/report.txt");
        // holdFuzz.counters (2026-10-12): the solver's own counters over the whole campaign, so campaigns that ran beside
        // other load are compared by work done, not by wall time.
        boolean counters=Boolean.getBoolean("holdFuzz.counters");
        if(counters){com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=true;FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;}
        long started=System.nanoTime();
        var pool=Executors.newFixedThreadPool(threads);var futures=new ArrayList<Future<Outcome>>();
        // With one worker the counters are attributed per seed (t12, 2026-10-13): a COUNTERS_SEED line per seed.
        var perSeed=new ConcurrentHashMap<Long,String>();boolean attribute=counters&&threads==1;
        for(long seed:seeds)futures.add(pool.submit(()->{
            if(!attribute)return run(seed,slices,verbose);
            var names=List.of("newtonSolves","newtonIterations","equationGateRejections","stepAttempts","phaseSeeds");
            var a=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.sample();var ra=FluidRuntimeDiagnostics.sample();var o=run(seed,slices,verbose);
            var b=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.sample();var rb=FluidRuntimeDiagnostics.sample();var line=new StringBuilder();
            for(var name:names)line.append(' ').append(name).append('=').append(b.value(name)-a.value(name));
            // WPC-3: the certificates (a horizon's wake is certificateWakes) and the materialisations, per seed.
            for(var name:RUNTIME_COUNTERS)line.append(' ').append(name).append('=').append(rb.getOrDefault(name,0L)-ra.getOrDefault(name,0L));
            perSeed.put(seed,line.toString());return o;}));
        var outcomes=new ArrayList<Outcome>();for(var f:futures)outcomes.add(f.get());
        pool.shutdown();long wall=(System.nanoTime()-started)/1_000_000;
        var report=new StringBuilder();var classes=new TreeMap<String,List<Long>>();int clean=0;long cpu=0;long flowValves=0,retargets=0,flowingValves=0,regulatingValves=0,openValves=0;
        for(var o:outcomes) {
            cpu+=o.millis;var seedClasses=new TreeSet<String>();
            for(var h:o.held)seedClasses.add(classify(h.status()));
            if(!o.exceptions.isEmpty())seedClasses.add("x:exception");
            if(seedClasses.isEmpty())clean++;
            for(var c:seedClasses)classes.computeIfAbsent(c,k->new ArrayList<>()).add(o.seed);
            report.append("SEED ").append(o.seed).append(" blocks=").append(o.placements.size()).append(" ms=").append(o.millis).append(" end=").append(o.finalTick)
                    .append(" holds=").append(o.held.size()).append(" classes=").append(seedClasses).append(" refused=").append(o.refused.size());
            if(FLOW_VALVES){
                boolean flows=o.flowValves>0&&o.tally[1]>0;
                report.append(" fvalves=").append(o.flowValves).append(" flowing=").append(flows?1:0).append(" retargets=").append(o.retargets);
                flowValves+=o.flowValves;retargets+=o.retargets;if(flows)flowingValves++;if(o.flowValves>0&&o.tally[2]>0)regulatingValves++;if(o.flowValves>0&&o.tally[3]>0)openValves++;
            }
            report.append(" islands=").append(o.islands).append('\n');
            if(perSeed.containsKey(o.seed))report.append("  COUNTERS_SEED").append(perSeed.get(o.seed)).append('\n');
            if(SPLIT.containsKey(o.seed)&&!SPLIT.get(o.seed).startsWith("0/0"))report.append("  SPLIT feedable/unfeedable=").append(SPLIT.get(o.seed)).append('\n');
            report.append("  layout ");for(var p:o.placements)report.append(p.tick).append(':').append(p.block.label()).append(' ');report.append('\n');
            if(FLOW_VALVES&&o.flowValves>0)report.append("  FVALVE ").append(o.plan.valve().label()).append(" facing=").append(o.plan.facing()).append(" intervals=").append(o.tally[0]).append(" flowing=").append(o.tally[1])
                    .append(" regulating=").append(o.tally[2]).append(" open=").append(o.tally[3]).append(" closed=").append(o.tally[4]).append(" other=").append(o.tally[5]).append(" maxFlow=").append(o.maxFlow).append('\n');
            for(var h:o.held)report.append("  HELD tick=").append(h.tick()).append(" island=").append(h.island()).append(" committed=").append(h.committed()).append(" class=").append(classify(h.status())).append(" status=").append(h.status()).append('\n').append("  STATE ").append(h.state()).append('\n');
            for(var e:o.exceptions)report.append("  EXCEPTION ").append(e).append('\n');
            for(var e:o.refused)report.append("  REFUSED ").append(e).append('\n');
            if(COKING)report.append(String.format(Locale.ROOT,"  COKING_SEED kg=%.6e first=%d solvedAfter=%d islandSlicesAfter=%d certifiedAfter=%d mass=%.3e tags=%.3e refusals=%s worstMassAt={%s}%n",o.coking.cokeKg(),o.coking.firstCoke(),o.coking.solvedAfter(),o.coking.islandSlicesAfter(),o.coking.certifiedAfter(),o.coking.massClosure(),o.coking.tagClosure(),o.coking.refusals(),o.coking.closureAt()));
            if(COKING)report.append(o.coking.tanks());
        }
        if(COKING) {
            int with=0;double kg=0,worst=0;long worstSeed=-1;
            for(var o:outcomes){if(o.coking.cokeKg()>0){with++;kg+=o.coking.cokeKg();}double c=Math.max(o.coking.massClosure(),o.coking.tagClosure());if(c>worst){worst=c;worstSeed=o.seed;}}
            report.append(String.format(Locale.ROOT,"COKING seeds=%d kg=%.6e closure=%.3e worstSeed=%d%n",with,kg,worst,worstSeed));
            var axis=MODELS.get().tagModel();var feed=HOT?HOT_LIQUID:CRUDE;var spec=new FluidDeviceSpec(1,HOT?HOT_TEMPERATURE:723,HOT?HOT_LEAST_PRESSURE:2e5,feed.clone()).withContents(CRUDE_CONTENTS);var mw=MODELS.get().molecularWeights();
            // Per kg of the generator's fluid: the hot liquid under holdFuzz.hot, the crude otherwise.
            double mass=0;for(int c=0;c<feed.length;c++)mass+=feed[c]*mw[c];var held=spec.stated(MODELS.get(),feed.clone());
            report.append("CONTENTS stated=").append(!CRUDE_CONTENTS.isEmpty());
            for(var id:List.of("resins","asphaltenes","asphaltene_cores","coke_fines"))for(int t=0;t<axis.tagCount();t++)if(axis.tags().get(t).id().equals(id))report.append(' ').append(id).append('=').append(String.format(Locale.ROOT,"%.6e",held.total(t)/mass));
            report.append(" kg/kg\n");
        }
        report.append("SUMMARY seeds=").append(outcomes.size()).append(" clean=").append(clean).append(" threads=").append(threads).append(" slices=").append(slices).append(" factor=").append(TIME.factor())
                .append(" wallMs=").append(wall).append(" seedMsSum=").append(cpu);
        if(FLOW_VALVES)report.append(" flowValves=").append(flowValves).append(" flowing=").append(flowingValves).append(" regulatingValves=").append(regulatingValves).append(" openValves=").append(openValves).append(" retargets=").append(retargets);
        report.append('\n');
        if(counters) {
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.ENABLED=false;
            var runtime=FluidRuntimeDiagnostics.sample();
            var sample=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.sample();report.append("COUNTERS");
            for(var name:List.of("implicitSolves","activeSetPasses","newtonSolves","newtonIterations","jacobianBuilds","residualEvaluations","stepAttempts","stepAttemptsAccepted","equationGateRejections","reconstructCalls","restIntervals","restStops","junctionCrystalSettles","phaseSeeds","phaseRefusals","balanceStarts","balanceIterations","balanceSweeps","balanceLaws","balanceUnconverged","balanceFlashes","newtonSolvesPreconditioned","newtonIterationsPreconditioned","newtonIterationsFresh","newtonIterationsStale","newtonStepEvaluationsFresh","newtonStepEvaluationsStale","newtonRefreshesStalled","newtonRefreshesAged","newtonRefreshesFailed","newtonBacktracks",
                    // WPC-2: the tag pass, the reactions and the exchanges at an interval's start.
                    "tagPasses","tagSolves","reactionEvaluations","reactionPlans","speciationExchanges","solidExchanges","saltExchanges","accountExchanges",
                    // Batch 2026-12-08-valve-law, step 0: a flow valve's mode changes, failure openings and regulated balances.
                    "valveModeChanges","valveFailureOpenings","valveBalanceRestarts","flowValveSolves","flowValvePasses",
                    // SINGLE-USE PROBE (batch 2026-12-08-flow-valve-pocket-hold, step P0 reach count): reverted after the one run.
                    "o4Mints","o4MintsWithFluidGuess","o4SizedJunctions","o4Undriven","o4UndrivenAmbient","o4UndrivenFluid","o4UndrivenFluidMilligrams",
                    "o3Choices","o3Forced","o3NotDonor","o3NotDonorOver1Pa",
                    "o1FlowValves","o1UpstreamSealed","o1UpstreamSealedRunning","o1DownstreamSealed","o1DownstreamSealedRunning",
                    "flickerAcceptedSolves","flickerSolves","flickerLines","flickerSolvesOver100Pa","flickerLinesOver100Pa","o4FluidFeedable","o4FluidUnfeedable"))
                // restIntervals and restStops exist from t16 (2026-10-13) on; older code under test has no such counter.
                try{report.append(' ').append(name).append('=').append(sample.value(name));}catch(IllegalArgumentException absent){}
            for(var name:RUNTIME_COUNTERS)report.append(' ').append(name).append('=').append(runtime.getOrDefault(name,0L));
            report.append('\n');
        }
        classes.forEach((c,list)->report.append("CLASS ").append(c).append(" seeds=").append(list.size()).append(" smallest=").append(list.stream().min(Comparator.naturalOrder()).orElseThrow()).append(" list=").append(list).append('\n'));
        var path=Path.of(out);Files.createDirectories(path.toAbsolutePath().getParent());Files.writeString(path,report.toString(),StandardCharsets.UTF_8);
        System.out.println(report.toString().lines().filter(l->l.startsWith("SUMMARY")||l.startsWith("COUNTERS")||l.startsWith("CLASS")||l.startsWith("COKING ")||l.startsWith("CONTENTS")||seeds.size()<=5).reduce("",(a,b)->a+b+"\n"));
        if(Boolean.getBoolean("holdFuzz.strict"))assertEquals(outcomes.size(),clean,"seeds with a hold or an exception: "+classes);
    }
}
