package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;

/** Immutable scientific graph snapshot, independent of Minecraft objects and chunk residency. */
public record PassiveNetwork(List<Reservoir> reservoirs,List<Pipe> pipes,List<ScheduledTransfer> scheduledTransfers) {
    public PassiveNetwork(List<Reservoir> reservoirs,List<Pipe> pipes){this(reservoirs,pipes,List.of());}
    /** PORT is an internal, bidirectional fixed state for instantaneous rate evaluation; never a world object. */
    public enum NodeKind { RESERVOIR, JUNCTION, GENERATOR, VOID, PORT }
    /**
     * What one end of a connection draws from its node when the flow leaves the node through it: the whole state
     * ({@code BULK}), or its phases by priority (decision D11, {@code PhaseDraw}): a {@code LIQUID} port (a tank's bottom
     * face) the heavier liquid, then the lighter, then the gas, a {@code VAPOR} port (its top face) the gas, then the
     * lighter liquid, then the heavier, each phase up to what the vessel held of it at the step start and the next phase
     * beyond that, a liquid with its volume share of the solids. A port never closes for want of a phase, and acts on
     * outflow only (inflow is delivered as through a bulk end). The port's driving pressure is the node's pressure plus
     * a per-end offset ({@code PortStreams.endPressure}: the level head at a LIQUID port, decision D9). Only a
     * finite vessel has phases to select from, so a non-BULK port is valid only on a {@link NodeKind#RESERVOIR} or its
     * rate-solve copy, a {@link NodeKind#PORT}.
     *
     * <p>{@code OVERFLOW} (batch 2026-10-21-floating-roof-tanks) is a nozzle at the vessel's fill height: it draws only the
     * liquid held above the vessel's volume at the step start, the lighter liquid first ({@link OpenVessel}), and nothing
     * while the level stands at or below it (a dry end, {@code PassiveStepSolver.dryEnd}). Its driving pressure is a
     * LIQUID port's: the line below the nozzle stands full of the same liquid, so the level head over the bottom is the
     * nozzle's head over the line's datum.</p>
     */
    public enum PhasePort { BULK, VAPOR, LIQUID, OVERFLOW, BOOT_WATER, BOOT_HC, SPRAY }
    public PassiveNetwork {
        reservoirs=List.copyOf(reservoirs);pipes=List.copyOf(pipes);scheduledTransfers=List.copyOf(scheduledTransfers);
        if(reservoirs.isEmpty())throw new IllegalArgumentException("Empty island");
        var ids=new HashSet<Long>();for(var reservoir:reservoirs)if(!ids.add(reservoir.id))throw new IllegalArgumentException("Duplicate reservoir identity");
        var edges=new HashSet<Long>();for(var pipe:pipes) {
            if(pipe.first<0||pipe.second<0||pipe.first>=reservoirs.size()||pipe.second>=reservoirs.size()
                    ||pipe.first==pipe.second||!edges.add(pipe.id))throw new IllegalArgumentException("Invalid pipe endpoint/identity");
            if(!phaseSelectable(reservoirs.get(pipe.first),pipe.firstPort)||!phaseSelectable(reservoirs.get(pipe.second),pipe.secondPort))
                throw new IllegalArgumentException("A phase port needs a vessel end (reservoir or its port copy)");
        }
        var transfers=new HashSet<Long>();
        for(var transfer:scheduledTransfers) {
            if(transfer.node()>=reservoirs.size()||!transfers.add(transfer.id())||ids.contains(transfer.id()))throw new IllegalArgumentException("Invalid scheduled transfer identity/endpoint");
            var node=reservoirs.get(transfer.node());
            if(node.kind()!=NodeKind.RESERVOIR&&node.kind()!=NodeKind.PORT)throw new IllegalArgumentException("Scheduled material needs a finite reservoir");
            if(transfer instanceof ScheduledTransfer.Injection input&&input.molesPerSecond().length!=node.inventory().moles().length)throw new IllegalArgumentException("Injection basis mismatch");
        }
    }
    /** Whether this end may carry {@code port}: BULK anywhere, a phase port only on a vessel or its rate-solve copy. */
    private static boolean phaseSelectable(Reservoir node,PhasePort port) {
        return port==PhasePort.BULK||node.kind==NodeKind.RESERVOIR||node.kind==NodeKind.PORT
            ||node.junction()&&node.inventory().tower()!=null&&port==PhasePort.SPRAY;
    }
    /**
     * The record a junction is built with from a property state: nothing yet. A junction's buffer, the state of its
     * relaxation row (owner decision D46: not inventory), is sized to its connections ({@link #sizeJunctionHoldups}),
     * which its constructor does not know, so it is minted empty and sized once its island's pipes are known: by
     * {@code PhysicalRegistry} when the island is formed, and otherwise at the entry of every solve. An empty junction
     * record means exactly "not sized yet": a sized one always holds positive mass.
     */
    static Inventory unsizedJunction(FluidThermodynamics.State state) {
        return new Inventory(state.volume(),new double[state.componentCount()],0,SolidInventory.EMPTY);
    }
    /**
     * A junction built on {@code state}, an empty vessel's ambient (the island's first boundary holds nothing): unsized,
     * marked as a placeholder, which the mint keeps where no source drives it ({@link #mintJunctions}).
     */
    public static Reservoir placeholderJunction(long id,double elevation,FluidThermodynamics.State state) {
        return new Reservoir(id,elevation,state,NodeKind.JUNCTION,unsizedJunction(state).withPlaceholder(true));
    }
    /** Whether a junction still carries the empty inventory of {@link #unsizedJunction}. */
    static boolean unsized(Reservoir node) {
        if(!node.junction()||!node.inventory().solids().empty()||node.inventory().internalEnergy()!=0)return false;
        for(double n:node.inventory().moles)if(n!=0)return false;
        return true;
    }
    /** A junction buffer of {@code holdup} kg of the property state's composition (fluid and solids scaled alike),
     * energy field in enthalpy form ({@code m_J h}), which is the form the junction rows
     * ({@code PassiveStepSolver.Equations.junctionInflow}), the reconstruction and the ledger's junction term read. The
     * volume field is the state's; nothing reads it for a junction. */
    static Inventory mintedJunction(FluidThermodynamics.State state,double holdup) {
        var moles=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state);double scale=holdup/state.mass();
        for(int c=0;c<moles.length;c++)moles[c]*=scale;
        return new Inventory(state.volume(),moles,holdup*state.enthalpy()/state.mass(),state.solids().empty()?SolidInventory.EMPTY:state.solids().scale(scale));
    }
    /** A junction buffer's mass, kg: its moles' and its solids', summed as the junction rows sum them
     * ({@code StepEquations.junctionInflow}; batch 2026-11-23-drum-island-hold, P2). */
    static double bufferMass(Reservoir node,FluidThermodynamics model) {
        double mass=0;var moles=node.inventory().moles();
        for(int c=0;c<moles.length;c++)mass+=moles[c]*model.molecularWeight(c);
        return mass+node.inventory().solids().massKg();
    }
    /**
     * Sizes every junction that is not sized yet ({@link #unsized}), once, from its seed state and its connections:
     * {@code m_J = PassiveStepSolver.holdupTau(time) * max over its connections of rho_seed * minimumArea * velocityLimit(seed)},
     * the velocity cap's mass flow on the junction's seed state, a heat side's passage not counted (its ends are sized on
     * their lines, as headers are); a junction with no such connection is given 1 kg so its stock is
     * positive. A junction is sized wherever it is given a state: when its island is minted ({@link #mintJunctions}), and at a solve's entry for a graph built
     * directly. Between those its buffer's mass stays exactly m_J (the mass pin of {@code ConservativeTransport.reconstruct};
     * a later density only changes the mixing lag, but for a lighter fluid that replaces what it holds, {@link PhaseActiveSet#full}), and nothing is booked at a sizing (owner decision D46). A placeholder's
     * take is sized here too: a take is a mint (owner, 2026-11-29), booked at the fitting and charged to no source
     * ({@code StartSeeds.minted}). A graph with no unsized junction is returned unchanged.
     */
    public static PassiveNetwork sizeJunctionHoldups(PassiveNetwork graph,FluidThermodynamics model) {
        return sizeJunctionHoldups(graph,model,null);
    }
    /**
     * The junctions of an island formed from placed blocks, minted (owner decisions D54 and D55): a junction holds
     * nothing a placement put there, so its buffer, the state of its relaxation row (D46), starts from a guess, which its
     * 0.05 s relaxation washes out: the island's quasi-steady balance on its own states ({@link PassiveStepSolver#balanceStarts},
     * owner decision of 2026-10-19), from which every junction is sized ({@link #sizeJunctionHoldups}), so on a fluid a source supplies. A graph built
     * directly keeps the junction states it was given. A junction the balance leaves undriven (no source drives it, and
     * the balance states it nowhere) is a placeholder ({@link Inventory#withPlaceholder}), whatever it was built on: it
     * holds the ambient, a pressure and never a fluid (owner decision D55), until something first reaches it (owner,
     * 2026-11-25, option (z4) of batch 2026-11-24-test-world-desalter, brought by batch
     * 2026-11-27-port-lines-and-desalter-unit: H-101's passes, minted while V-101 stood empty, held 812 kg of the empty
     * vessel's ambient nitrogen, which the feed's opening had to drive into the column). One rule for every undriven
     * junction (batch 2026-12-08-flow-valve-pocket-hold, O4): one built on a fluid the island holds is decided on the
     * ambient as one built on an empty vessel's ambient ({@link #placeholderJunction}) is ({@link PassiveStepSolver#balanceStarts});
     * before, it kept that fluid as its guess, and in a dead end nothing washed it out (hold-fuzz seed 156: 5.85 kg of the
     * generator's crude above a flow valve, its column flipping on the valve's line, held the island). Its take, when
     * something first reaches it, is a mint booked at the fitting ({@code StartSeeds.minted}).
     *
     * <p>What the balance's flows bring a junction they bring with its contents, its sulfur, nitrogen and salts
     * ({@link TagTransport#minted}; fault 15 of batch 2026-12-23-test-world-hydroprocessing).
     */
    public static PassiveNetwork mintJunctions(PassiveNetwork graph,FluidThermodynamics model) {
        for(var node:graph.reservoirs)if(unsized(node)) {
            var mint=new PassiveStepSolver(model).balanceStarts(graph);
            var sized=sizeJunctionHoldups(graph,model,mint.states());List<Reservoir> marked=null;
            for(int i=0;i<sized.reservoirs.size();i++) {
                var built=graph.reservoirs.get(i);if(!mint.placeholders()[i]||!unsized(built))continue;
                if(marked==null)marked=new ArrayList<>(sized.reservoirs);
                var n=sized.reservoirs.get(i);marked.set(i,new Reservoir(n.id(),n.elevation(),n.state(),n.kind(),n.inventory().withPlaceholder(true)));
            }
            return TagTransport.minted(model,graph,marked==null?sized:new PassiveNetwork(marked,sized.pipes,sized.scheduledTransfers),mint.flows(),mint.shut());
        }
        return graph;
    }
    /** Whether {@code a} and {@code b} are one structure: the same pipe identities and node ids, in order. */
    public static boolean sameStructure(PassiveNetwork a,PassiveNetwork b){return PassiveStepSolver.sameStructure(a,b);}
    /** {@link #sameStructure} whatever a flow valve's set point or a column's plan on its boundary valves. */
    public static boolean sameLines(PassiveNetwork a,PassiveNetwork b){return PassiveStepSolver.sameLines(a,b);}
    /**
     * {@link #sameLines(PassiveNetwork,PassiveNetwork)}, a pipe whose id {@code restated} holds also the same line when it is the
     * same fitting ({@link Pipe.Identity#sameFitting}): a heat side whose registration was queued again unchanged (a restate,
     * {@code Integrity.flushAndRestate}) keeps its line through its deposit step, its bore narrowed and its law's coefficients
     * fouled (batch 2026-12-01-fouling-step-cold-restart). With an empty set it is {@link #sameLines(PassiveNetwork,PassiveNetwork)}.
     */
    public static boolean sameLines(PassiveNetwork a,PassiveNetwork b,Set<Long> restated) {
        if(restated.isEmpty())return sameLines(a,b);
        if(a.reservoirs.size()!=b.reservoirs.size()||a.pipes.size()!=b.pipes.size())return false;
        for(int i=0;i<a.reservoirs.size();i++)if(a.reservoirs.get(i).id()!=b.reservoirs.get(i).id())return false;
        for(int i=0;i<a.pipes.size();i++) {
            var x=a.pipes.get(i).identity();var y=b.pipes.get(i).identity();
            if(!x.sameLine(y)&&!(restated.contains(x.id())&&x.sameFitting(y)))return false;
        }
        return true;
    }
    /** Whether {@code a} and {@code b}, of two graphs, are one line as {@link #sameLines(PassiveNetwork,PassiveNetwork,Set)} compares it, wherever its nodes stand in their graphs. */
    public static boolean sameLine(Pipe a,Pipe b,boolean restated) {
        var x=a.identity().between();var y=b.identity().between();
        return x.sameLine(y)||restated&&x.sameFitting(y);
    }
    /**
     * {@code graph} with each pipe whose id {@code ids} holds replaced by {@code from}'s pipe at the same index (their ids
     * equal); its nodes and scheduled transfers kept. {@code graph} itself when {@code ids} is empty. A replacement that
     * carries a restated heat side's island swaps its new pipes into the old graph and the committed result
     * ({@link #sameLines(PassiveNetwork,PassiveNetwork,Set)}); the other pipes keep what they were dispatched with.
     */
    public static PassiveNetwork onPipes(PassiveNetwork graph,PassiveNetwork from,Set<Long> ids) {
        if(ids.isEmpty())return graph;
        if(graph.pipes.size()!=from.pipes.size())throw new IllegalArgumentException("Not one set of pipes");
        List<Pipe> pipes=null;
        for(int i=0;i<graph.pipes.size();i++) {
            var pipe=graph.pipes.get(i);if(!ids.contains(pipe.id))continue;
            var other=from.pipes.get(i);if(other.id!=pipe.id)throw new IllegalArgumentException("Pipe "+pipe.id+" is "+other.id+" in the other graph");
            if(pipes==null)pipes=new ArrayList<>(graph.pipes);
            pipes.set(i,other);
        }
        return pipes==null?graph:new PassiveNetwork(graph.reservoirs,pipes,graph.scheduledTransfers);
    }
    /** Per node, the area, m2, of its largest connection, a heat side's apart: the one a fitting's buffer is sized on; 0 where it has none. */
    static double[] fittingAreas(PassiveNetwork graph) {
        var areas=new double[graph.reservoirs.size()];
        for(var pipe:graph.pipes)if(pipe.heat()==null){double area=pipe.minimumArea();areas[pipe.first]=Math.max(areas[pipe.first],area);areas[pipe.second]=Math.max(areas[pipe.second],area);}
        return areas;
    }
    /** The volume, m3, the buffer of a fitting of {@code area} stands for: {@link PassiveStepSolver#HOLDUP_TAU} of it at the velocity cap. */
    static double fittingVolume(double area,FluidThermodynamics model){return PassiveStepSolver.holdupTau(model.time())*area*model.velocityCap();}
    private static PassiveNetwork sizeJunctionHoldups(PassiveNetwork graph,FluidThermodynamics model,List<FluidThermodynamics.State> starts) {
        List<Reservoir> sized=null;
        for(int i=0;i<graph.reservoirs.size();i++) {
            var node=graph.reservoirs.get(i);
            if(!unsized(node))continue;
            var state=starts==null?node.state():starts.get(i);
            double rho=state.mass()/state.volume(),velocity=model.velocityLimit(state),capacity=0;
            // A heat side's passage holds no fluid (owner Q10, the quasi-steady exchanger): its ends are fittings on their lines,
            // a header, never 0.05 s of the cap flow through every tube at once (the owner's test, 2026-10-28: half a bundle).
            for(var pipe:graph.pipes)if((pipe.first==i||pipe.second==i)&&pipe.heat()==null)capacity=Math.max(capacity,rho*pipe.minimumArea()*velocity);
            double mass=PassiveStepSolver.holdupTau(model.time())*capacity;
            if(!(mass>0))mass=1;
            if(sized==null)sized=new ArrayList<>(graph.reservoirs);
            sized.set(i,new Reservoir(node.id(),node.elevation(),state,node.kind(),mintedJunction(state,mass)));
        }
        return sized==null?graph:new PassiveNetwork(sized,graph.pipes,graph.scheduledTransfers);
    }
    /**
     * A vessel of {@code capacity} cubic metres that holds nothing (owner decision D54: every vessel is a bag with a stiff
     * wall, placed empty): no amounts, no energy, no solids, and the ambient as its state, which is its pressure and
     * nothing it holds ({@link Reservoir#empty}). That pressure is the one outside its own wall ({@link #wallAmbient}),
     * so an open vessel reads the same surface pressure empty and holding its first gram.
     */
    public static Reservoir emptyVessel(long id,double elevation,double capacity,FluidThermodynamics model) {
        return emptyVessel(id,elevation,capacity,PassiveStepSolver.LEVEL_HEAD_HEIGHT,model);
    }
    /** {@link #emptyVessel} whose level head stands over {@code levelHeight} metres. */
    public static Reservoir emptyVessel(long id,double elevation,double capacity,double levelHeight,FluidThermodynamics model) {
        return emptyVessel(id,elevation,capacity,levelHeight,false,model);
    }
    /** {@link #emptyVessel} open to the atmosphere when {@code open} ({@link Inventory#open}). */
    public static Reservoir emptyVessel(long id,double elevation,double capacity,double levelHeight,boolean open,FluidThermodynamics model) {
        var ambient=NetworkReduction.ambient(model,wallAmbient(elevation,levelHeight,open));
        return new Reservoir(id,elevation,ambient,NodeKind.RESERVOIR,new Inventory(capacity,new double[ambient.componentCount()],0,SolidInventory.EMPTY,levelHeight,open));
    }
    /**
     * The pressure outside a vessel's wall, Pa (batch 2026-11-10-chimney, owner decision C1 B): an open vessel's surface
     * stands at the atmosphere at its fill height, {@link com.wormzjl.icheme.science.fluid.solver.PhaseLayout#atmosphere}
     * of {@code elevation + levelHeight}; a closed vessel's wall at
     * {@link com.wormzjl.icheme.science.fluid.solver.PhaseLayout#AMBIENT_PRESSURE}.
     */
    static double wallAmbient(double elevation,double levelHeight,boolean open) {
        return open?com.wormzjl.icheme.science.fluid.solver.PhaseLayout.atmosphere(elevation+levelHeight):com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE;
    }
    /** A vessel stores its inventory; a junction carries a small buffer, its relaxation row's state (see
     * {@link #sizeJunctionHoldups}; owner decision D46), but for a fitting whose liquid stands under a slow gas: its state is the gas
     * that passes ({@link PhaseActiveSet#full}); a generator, a void and a port hold a prescribed state. {@code water}: its
     * free water, as the engine read it with the last interval ({@link WaterReadings}); none for every node made anew. State, never saved. */
    public record Reservoir(long id,double elevation,FluidThermodynamics.State state,NodeKind kind,Inventory inventory,WaterReadings.Reading water) {
        public Reservoir(long id,double elevation,FluidThermodynamics.State state,NodeKind kind,Inventory inventory){this(id,elevation,state,kind,inventory,WaterReadings.Reading.NONE);}
        /** This node with the reading {@code read}; itself where it holds it. */
        public Reservoir withWater(WaterReadings.Reading read){return read.equals(water)?this:new Reservoir(id,elevation,state,kind,inventory,read);}
        public Reservoir withPH(double value){return withWater(WaterReadings.Reading.of(value));}
        /** Its free water's pH; not a number for none. */
        public double pH(){return water.pH();}
        public Reservoir(long id,double elevation,FluidThermodynamics.State state){this(id,elevation,state,NodeKind.RESERVOIR);}
        public Reservoir(long id,double elevation,FluidThermodynamics.State state,NodeKind kind){this(id,elevation,state,kind,kind==NodeKind.JUNCTION?unsizedJunction(state):new Inventory(state.volume(),com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids()));}
        /**
         * The node restates its inventory's ambient from its own height ({@link PassiveNetwork#wallAmbient}), so every path
         * that builds a node agrees.
         */
        public Reservoir {Objects.requireNonNull(state);Objects.requireNonNull(kind);Objects.requireNonNull(inventory);if(!Double.isFinite(elevation)||inventory.moles.length!=state.componentCount())throw new IllegalArgumentException("Invalid reservoir snapshot");
            double ambient=wallAmbient(elevation,inventory.levelHeight,inventory.open);
            if(Double.doubleToLongBits(ambient)!=Double.doubleToLongBits(inventory.ambient))inventory=inventory.withAmbient(ambient);}
        public boolean junction(){return kind==NodeKind.JUNCTION;}
        public boolean fixed(){return kind==NodeKind.GENERATOR||kind==NodeKind.VOID||kind==NodeKind.PORT;}
        /** A vessel that holds nothing (decision D54: a slack bag at the ambient, placed empty) retains the ambient as its
         * state, its pressure and never a temperature or a stored gas. Canonical inventory is the sole authority for
         * empty/nonempty ownership. */
        public boolean empty(){if(kind!=NodeKind.RESERVOIR||!inventory.solids.empty())return false;for(double n:inventory.moles)if(n!=0)return false;return true;}
    }
    /**
     * Conserved kernel values. The enclosing world snapshot supplies the component basis and energy-reference identity.
     * {@code volume} and {@code levelHeight} are the vessel's geometry, not its contents: the height its level head stands
     * over ({@link PortStreams#portHead}), {@link PassiveStepSolver#LEVEL_HEAD_HEIGHT} for a one-block tank, a
     * drum's own height (batch 2026-10-15-custom-equipment-rendering, owner decision 2026-10-16). {@link #with} keeps
     * all three while the contents change.
     *
     * <p>{@code open} (batch 2026-10-21-floating-roof-tanks): a vessel whose top is open to the atmosphere under a floating
     * roof. Its wall is never taut ({@link #wallCapacity}): its surface stands at the ambient pressure whatever it holds.
     * {@code volume} is then its volume at the fill height {@code levelHeight}, the overflow nozzle's; the shell rises
     * {@link OpenVessel#FREEBOARD} above it. Its gas leaves to the atmosphere and the liquid above the shell spills
     * ({@link OpenVessel}).</p>
     *
     * <p>{@code pool} (batch 2026-10-27-heat-exchanger-design, W7): a kettle's tube bundle submerged in the vessel's
     * contents, whose heat enters the vessel's energy row ({@link Pool#heat}); null for every other vessel and node. Like the
     * opening it is the vessel's, so {@link #with} keeps it.</p>
     *
     * <p>{@code blanket} (batch 2026-11-11-gas-blanketing): the set pressure of the vessel's gas blanketing valve, Pa
     * absolute; 0 for a vessel without one. It is the valve's, so {@link #with} keeps it ({@link GasBlanket}).</p>
     *
     * <p>{@code tags} (batch 2026-11-16-solute-reaction-system, plan 5.3, WP2 decisions D-a and D-b): the stock's solute
     * amounts, kg per (tag, conserved compound) on the model's tag axis ({@code FluidThermodynamics.tagModel}), or null for
     * its default contents (D8). A fixed node's are its contents relative to its moles. A stock may hold tags with no moles
     * (dry residue, plan 5.4). Every {@code with...} keeps them; only {@link #withTags} changes them.</p>
     */
    public record Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool, @org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient,double blanket,Separation.Carried carried,@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.TagSet tags,boolean placeholder,
        @org.jetbrains.annotations.Nullable GasContact contact) {
        /** Not a junction's placeholder ({@code placeholder} false). */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient,double blanket,Separation.Carried carried,@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.TagSet tags){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,tags,false,null);}
        /** A vessel that keeps its phases apart ({@code carried} {@link Separation.Carried#NONE}): what its outlets carry
         * beside their own phase is a slice input, set at dispatch ({@link Separation#plan}) and never saved. */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient,double blanket,@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.TagSet tags){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,Separation.Carried.NONE,tags);}
        /** A stock of default contents ({@code tags} null). */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient,double blanket,Separation.Carried carried){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,null);}
        /** A vessel that keeps its phases apart, holding its default contents. */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient,double blanket){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,(com.wormzjl.icheme.science.solute.TagSet)null);}
        /** The same vessel and contents carrying {@code value} for a slice ({@link Separation}). */
        public Inventory withCarried(Separation.Carried value){return value.equals(carried)?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,value,tags,placeholder,contact);}
        /** A vessel without a gas blanketing valve ({@code blanket} 0). */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid,double ambient){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,0);}
        /** A vessel whose wall the game's ambient works on ({@code ambient} {@link PhaseLayout#AMBIENT_PRESSURE}); its node restates an open vessel's ({@link Reservoir}). */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower,boolean rigid){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE);}
        /** A bag (decision D54): {@code rigid} false. */
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry,@org.jetbrains.annotations.Nullable Pool pool,@org.jetbrains.annotations.Nullable CoolingTower tower){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,false);}
        public Inventory withTower(CoolingTower value) {return new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,value,rigid,ambient,blanket,carried,tags,placeholder,contact);}
        /**
         * The same vessel, rigid from now on when {@code value} (batch 2026-11-10-rigid-reservoir, owner: "Resevoir should be
         * rigid when it's filled once (except the floating roof tank)"): a closed vessel whose wall has once carried its
         * contents keeps its volume. Never cleared; an open vessel never becomes rigid.
         */
        public Inventory withRigid(boolean value){return value==rigid||open&&value?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,value,ambient,blanket,carried,tags,placeholder,contact);}
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open,VesselGeometry geometry){this(volume,moles,internalEnergy,solids,levelHeight,open,geometry,null,null);}
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight,boolean open){this(volume,moles,internalEnergy,solids,levelHeight,open,VesselGeometry.prism(volume,levelHeight));}
        public Inventory(double volume,double[] moles,double internalEnergy){this(volume,moles,internalEnergy,SolidInventory.EMPTY);}
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids){this(volume,moles,internalEnergy,solids,PassiveStepSolver.LEVEL_HEAD_HEIGHT);}
        public Inventory(double volume,double[] moles,double internalEnergy,SolidInventory solids,double levelHeight){this(volume,moles,internalEnergy,solids,levelHeight,false);}
        public Inventory {
            if(tower!=null&&(!open||pool!=null||levelHeight!=CoolingTower.BASIN_DEPTH||Math.abs(volume-tower.basinVolume())>volume*1e-8))throw new IllegalArgumentException("Invalid cooling tower basin");
            if(open&&rigid)throw new IllegalArgumentException("An open vessel is never rigid");
            if(!(ambient>0)||!Double.isFinite(ambient))throw new IllegalArgumentException("Invalid ambient pressure");
            if(!(blanket>=0)||!Double.isFinite(blanket)||open&&blanket>0)throw new IllegalArgumentException("Invalid gas blanket pressure");
            Objects.requireNonNull(solids);Objects.requireNonNull(geometry);Objects.requireNonNull(carried);
            moles=moles.clone();if(!Double.isFinite(volume)||volume<=0||!Double.isFinite(internalEnergy)||!Double.isFinite(levelHeight)||levelHeight<=0)throw new IllegalArgumentException("Invalid inventory volume/energy/level height");
            double total=0;for(double n:moles){if(!Double.isFinite(n)||n<0)throw new IllegalArgumentException("Negative/nonfinite inventory");total+=n;}
            if(moles.length==0||!Double.isFinite(total)||(total==0&&solids.empty()&&internalEnergy!=0))throw new IllegalArgumentException("Invalid empty/overflowed inventory");
            if(contact!=null&&(open||pool!=null||tower!=null||contact.components()!=moles.length))throw new IllegalArgumentException("A gas contact stands in a closed vessel, on its own list of compounds");
            if(tags!=null&&tags.carriers()!=moles.length)throw new IllegalArgumentException("Inventory tags on "+tags.carriers()+" carriers, moles on "+moles.length);
        }
        /** The same vessel (volume, level height, opening and pool) holding these contents. */
        public Inventory with(double[] moles,double internalEnergy,SolidInventory solids){return new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,tags,placeholder,contact);}
        /** The same vessel and contents with {@code value} as its pool (W7: a kettle's, planned or compiled). */
        public Inventory withPool(@org.jetbrains.annotations.Nullable Pool value){return new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,value,tower,rigid,ambient,blanket,carried,tags,placeholder,contact);}
        /** The same vessel and contents under {@code value}, the pressure outside its wall (batch 2026-11-10-chimney, C1 B). */
        public Inventory withAmbient(double value){return new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,value,blanket,carried,tags,placeholder,contact);}
        /** The same vessel and contents with a gas blanketing valve set to {@code value} Pa absolute, or without one (0): {@link GasBlanket}. */
        public Inventory withBlanket(double value){return value==blanket?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,value,carried,tags,placeholder,contact);}
        /** The same vessel and contents holding {@code value} as its solute amounts, null for its default contents; itself where they are equal. */
        public Inventory withTags(@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.TagSet value){return Objects.equals(value,tags)?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,value,placeholder,contact);}
        /**
         * The same vessel and contents, marked as a junction's placeholder or not (owner, 2026-11-25, option (z4) of batch
         * 2026-11-24-test-world-desalter): {@code value} true for a junction buffer still on the state its island was built
         * with, an empty vessel's ambient ({@link #placeholderJunction}), which no flow has reached since its mint
         * ({@link #mintJunctions}). Such a buffer takes what first reaches it ({@code StartSeeds.arrivingPhases}). Never a
         * vessel's.
         */
        public Inventory withPlaceholder(boolean value){return value==placeholder?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,tags,value,contact);}
        /**
         * The same vessel and contents with {@code value} as what a solvent does to the gas that arrives (batch 2026-12-25-amine-absorption), null for a vessel with no
         * trays: a slice input on the island's own list of compounds, set at dispatch and never saved ({@link ContactExchange}).
         */
        public Inventory withContact(@org.jetbrains.annotations.Nullable GasContact value){return Objects.equals(value,contact)?this:new Inventory(volume,moles,internalEnergy,solids,levelHeight,open,geometry,pool,tower,rigid,ambient,blanket,carried,tags,placeholder,value);}
        /** Whether {@code other} holds the same contents, bit for bit: its moles, energy and solids, whatever the vessel's
         * geometry. A topology event conserves these; a layout refresh may rebuild the vessel around them (batch
         * 2026-10-26-backward-compat). The solute amounts are contents too. */
        public boolean sameContents(Inventory other){return Double.doubleToLongBits(internalEnergy)==Double.doubleToLongBits(other.internalEnergy)&&Arrays.equals(moles,other.moles)&&solids.equals(other.solids)&&Objects.equals(tags,other.tags);}
        /**
         * The capacity the wall law reads (decision D54, {@code PhaseLayout.wallRow}): the volume of a closed vessel, and
         * infinity for an open one, whose wall is never taut, so its rows keep the slack branch ({@code P = P_ambient}) and
         * its bag is always its contents' own volume. Every reading of the wall goes through here; the geometry (the level
         * head's footprint, a vessel's resolution {@code HOLDS_NOTHING}) keeps {@link #volume}. A rigid vessel's is
         * {@code -volume} (batch 2026-11-10-rigid-reservoir, {@link PhaseLayout#rigid}): its wall is always taut, so its row is
         * the taut branch alone, its bag always the volume and its wall does no work.
         */
        public double wallCapacity(){return open?Double.POSITIVE_INFINITY:rigid?-volume:volume;}
        /** The bag volume of this vessel holding nothing: none for a bag (D54), its volume for a rigid vessel, whose wall never moves. */
        public double emptyBag(){return rigid?volume:0;}
        /** The pressure outside this vessel's wall that works on its bag: its {@link #ambient}, none on a rigid wall. */
        public double wallWorkPressure(){return rigid?0:ambient;}
        @Override public double[] moles(){return moles.clone();}
        /** The amounts themselves, to be read only. */
        double[] molesView(){return moles;}
        /** Whether every amount is zero, read on the field without the copy {@link #moles()} makes (finding P-12, batch 2026-11-13-codebase-review). */
        public boolean holdsNoAmounts(){for(double n:moles)if(n!=0)return false;return true;}
        @Override public boolean equals(Object other){return other instanceof Inventory value&&geometry.equals(value.geometry)&&open==value.open&&rigid==value.rigid&&Objects.equals(pool,value.pool)&&Objects.equals(tower,value.tower)&&Double.doubleToLongBits(volume)==Double.doubleToLongBits(value.volume)&&Double.doubleToLongBits(levelHeight)==Double.doubleToLongBits(value.levelHeight)&&Double.doubleToLongBits(ambient)==Double.doubleToLongBits(value.ambient)&&blanket==value.blanket&&Double.doubleToLongBits(internalEnergy)==Double.doubleToLongBits(value.internalEnergy)&&Arrays.equals(moles,value.moles)&&solids.equals(value.solids)&&carried.equals(value.carried)&&Objects.equals(tags,value.tags)&&placeholder==value.placeholder&&Objects.equals(contact,value.contact);}
        @Override public int hashCode(){return 31*Objects.hash(volume,levelHeight,internalEnergy,solids,open,rigid,geometry,pool,tower,ambient,blanket,carried,tags,placeholder)+Arrays.hashCode(moles)+Objects.hashCode(contact);}
    }
    /**
     * {@code blockedDirections} is a two-bit mask (1 forbids flow from {@link #first} to {@link #second}, 2 the reverse),
     * an int because the saved checkpoint format is one; every closure the solid transport machinery makes produces 3 (a
     * settled bed and a filter at capacity are properties of the connection), while a saved checkpoint or a caller may
     * carry 1 or 2. {@code firstPort} and {@code secondPort} are what the connection draws from its first and second node
     * when the flow leaves that node through it ({@link PhasePort}); every constructor but the canonical one passes
     * {@link PhasePort#BULK} at both ends.
     * {@code forbiddenDirections} uses the same bits for permanent fitting restrictions; reopening a solids closure
     * clears only {@code blockedDirections}. Both masks participate in the physical direction rule and solver identity.
     */
    public record Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,
                       PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,List<ObservationPoint> observationPoints,double actuatorArea,HeatLaw heat,double reactionHeat,double crest,double nozzle) {
        public record ObservationPoint(long host,double fraction,double elevation,boolean reversed){public ObservationPoint{if(host<=0||!Double.isFinite(fraction)||fraction<0||fraction>1||!Double.isFinite(elevation))throw new IllegalArgumentException("Invalid observation point");}}
        /** Whether fluid passes both ways at once: an open pipe or a valve that stands open, no mover, no regulating or shut valve, no check valve, no settled bed. */
        public boolean bothWays() {
            return effectiveBlockedDirections()==0&&(control instanceof FlowControl.Passive||control instanceof FlowControl.ControlValve valve&&valve.bare()&&!valve.pressureControl());
        }
        /** A connection that climbs no higher than its ends. */
        public static final double NO_CREST=Double.NEGATIVE_INFINITY;
        /** No higher than its ends. */
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,List<ObservationPoint> points,double actuatorArea,HeatLaw heat,double reactionHeat){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,points,actuatorArea,heat,reactionHeat,NO_CREST,NO_CREST);}
        /** Without a reaction heat (before WPK-3 of batch 2026-11-16-solute-reaction-system): 0. */
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,List<ObservationPoint> points,double actuatorArea,HeatLaw heat){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,points,actuatorArea,heat,0);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,List<ObservationPoint> points){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,points,0,null);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,List<ObservationPoint> points,double actuatorArea){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,points,actuatorArea,null);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,List.of());}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter,PhasePort firstPort,PhasePort secondPort){this(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,0);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections,InlineFilter filter){this(id,first,second,sections,control,blockedDirections,filter,PhasePort.BULK,PhasePort.BULK);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,int blockedDirections){this(id,first,second,sections,control,blockedDirections,null);}
        public Pipe(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control){this(id,first,second,sections,control,0);}
        /**
         * Everything about this connection that decides the shape and the coefficients of the equations it contributes,
         * and nothing that only moves their right-hand side. The captured cake is exactly that right-hand side: each step
         * rebuilds the pipe list with the cake it left, so a retained Newton workspace, sparsity pattern, ordering or warm
         * flow keyed on the whole {@link Pipe} record would miss on every step of any island with a filter. The filter's
         * clean resistance and capacity are coefficients and belong here, as do the two ports, which decide which phase an
         * outflow's donor terms read.
         */
        public record Identity(long id,int first,int second,List<PipeResistance.Geometry> sections,FlowControl control,
                               int blockedDirections,FilterSettings filter,PhasePort firstPort,PhasePort secondPort,int forbiddenDirections,double actuatorArea,
                               Record heat) {
            /** The same line as {@code other}: whatever a flow valve's set point, a shaft train's plan on a mover (a machine's speed, a
             * frame's displacement, a governor valve's target, a failed pump's switch: {@link ShaftPlan#planned}), and whichever way a
             * column works a boundary valve (its plan against the valve's own control). A job then starts from the committed interval
             * across a drive's speed step (LOAD_HOLD_REVIEW.md, option A); a certificate still ends on the train's wake. */
            boolean sameLine(Identity other) {
                var a=line();var b=other.line();
                if(a.equals(b))return true;
                if(ShaftPlan.planned(a.control(),b.control())&&a.controlled(b.control()).equals(b))return true;
                return a.control() instanceof FlowControl.Valve x&&b.control() instanceof FlowControl.Valve y&&x.targetPressure()==y.targetPressure()
                        &&(worked(x)||worked(y))&&a.controlled(y).equals(b);
            }
            /**
             * The same fitting as {@code other}: everything of {@link #sameLine} but a section's diameter and the heat law's
             * coefficients. The sections pair one to one, equal in length, roughness, minor loss and channels; the heat law is
             * absent on both or of one class on both. A restated heat side's deposit step (batch 2026-12-01-fouling-step-cold-restart)
             * narrows its bore and fouls its law's films, and is this and nothing more ({@link PassiveNetwork#sameLines(PassiveNetwork,PassiveNetwork,Set)}).
             */
            boolean sameFitting(Identity other) {
                if(id!=other.id||first!=other.first||second!=other.second||!control.equals(other.control)||blockedDirections!=other.blockedDirections
                        ||!Objects.equals(filter,other.filter)||firstPort!=other.firstPort||secondPort!=other.secondPort||forbiddenDirections!=other.forbiddenDirections
                        ||Double.compare(actuatorArea,other.actuatorArea)!=0||sections.size()!=other.sections.size())return false;
                for(int i=0;i<sections.size();i++) {
                    var a=sections.get(i);var b=other.sections.get(i);
                    if(Double.compare(a.length(),b.length())!=0||Double.compare(a.roughness(),b.roughness())!=0||Double.compare(a.minorLoss(),b.minorLoss())!=0||a.channels()!=b.channels())return false;
                }
                return heat==null?other.heat==null:other.heat!=null&&heat.getClass()==other.heat.getClass();
            }
            /** This connection whatever the places of its nodes in their graph. */
            private Identity between(){return new Identity(id,0,1,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,actuatorArea,heat);}
            private static boolean worked(FlowControl.Valve valve){return valve instanceof FlowControl.ControlValve c&&PortPlan.COLUMN_SENSOR.equals(c.sensor());}
            private Identity controlled(FlowControl value){return new Identity(id,first,second,sections,value,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,actuatorArea,heat);}
            /** This connection without a flow valve's set point: a new target on a running valve is the same line, and its point carries. */
            Identity line(){
                if(control instanceof FlowControl.Turbine turbine)return controlled(new FlowControl.Turbine(turbine.design()));
                return control instanceof FlowControl.ControlValve valve&&!valve.pressureControl()?new Identity(id,first,second,sections,valve.withTarget(0),blockedDirections,filter,firstPort,secondPort,forbiddenDirections,actuatorArea,heat):this;
            }
        }
        /** The immutable half of an {@link InlineFilter}; the cake and its energy are the mutable half. */
        public record FilterSettings(double capacity,double cleanResistance) {}
        public Identity identity() {
            return new Identity(id,first,second,sections,control,blockedDirections,
                    filter==null?null:new FilterSettings(filter.capacity(),filter.cleanResistance()),firstPort,secondPort,forbiddenDirections,actuatorArea,
                    heat==null?null:heat.shape());
        }
        public Pipe withBlockedDirections(int directions){return new Pipe(id,first,second,sections,control,directions,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,crest,nozzle);}
        public Pipe withForbiddenDirections(int directions){return new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,directions,observationPoints,actuatorArea,heat,reactionHeat,crest,nozzle);}
        public Pipe withFilter(InlineFilter value){return new Pipe(id,first,second,sections,control,blockedDirections,value,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,crest,nozzle);}
        /** This connection with the given ports at its first and second end. */
        public Pipe withPorts(PhasePort atFirst,PhasePort atSecond){return new Pipe(id,first,second,sections,control,blockedDirections,filter,atFirst,atSecond,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,crest,nozzle);}
        /** The port of the end at {@code node}, which must be one of this connection's two nodes. */
        public PhasePort portAt(int node) {
            if(node==first)return firstPort;
            if(node==second)return secondPort;
            throw new IllegalArgumentException("Node "+node+" is not an end of pipe "+id);
        }
        /** The port a flow of this sign leaves through: the first end's for a forward (nonnegative) flow, else the second's. */
        public PhasePort drawPort(double flow){return flow>=0?firstPort:secondPort;}
        /** Whether both ends draw their node's whole state. */
        public boolean bulk(){return firstPort==PhasePort.BULK&&secondPort==PhasePort.BULK;}
        /** Permanent fitting restrictions survive reopening transient solid closures. */
        public int effectiveBlockedDirections(){return blockedDirections|forbiddenDirections;}
        public boolean blocked(double flow){return (effectiveBlockedDirections()&(flow>=0?1:2))!=0;}
        public Pipe(long id,int first,int second,PipeResistance.Geometry geometry){this(id,first,second,List.of(geometry),new FlowControl.Passive());}
        public Pipe(long id,int first,int second,PipeResistance.Geometry geometry,FlowControl control){this(id,first,second,List.of(geometry),control);}
        public Pipe withObservationPoints(List<ObservationPoint> points){return new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,points,actuatorArea,heat,reactionHeat,crest,nozzle);}
        /**
         * This connection with {@code height}, m, as the highest point of the blocks it runs through, where that is over both its ends
         * ({@link #NO_CREST} otherwise). Its loss and its column read its ends alone; {@link StillLines} reads whether gas can rise out of it. Like
         * the taps it is no part of its identity and no checkpoint holds it: the registry's load compiles it again.
         */
        public Pipe withCrest(double height){return height==crest?this:new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,height,nozzle);}
        /**
         * This connection with {@code height}, m, as the height of the nozzle it leaves its one vessel by, the port's block where that is not the vessel's own height ({@link #NO_CREST} otherwise).
         * Laid as {@link #withCrest} is, and read by {@link StillLines} alone: a vessel stands at one height for every pressure.
         */
        public Pipe withNozzle(double height){return height==nozzle?this:new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,crest,height);}
        /** This connection laid as {@code other} is: its taps, its highest point and its nozzle's height. */
        public Pipe laidAs(Pipe other){return withObservationPoints(other.observationPoints).withCrest(other.crest).withNozzle(other.nozzle);}
        /** Whether it holds anything {@link #laidAs} takes. */
        public boolean laid(){return crest!=NO_CREST||nozzle!=NO_CREST||!observationPoints.isEmpty();}
        /** Registered actuator bore area, independent of narrower sections elsewhere in this hydraulic run. */
        public Pipe withActuatorArea(double area){return new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,area,heat,reactionHeat,crest,nozzle);}
        /** This connection with heat law {@code side} (a wall side or a fired coil, {@link HeatLaw}), or as a plain run with null. */
        /** The same connection driven by {@code value}: an exchanger's real valve as its control plans it for a slice (W8). */
        public Pipe withControl(FlowControl value){return new Pipe(id,first,second,sections,value,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,reactionHeat,crest,nozzle);}
        public Pipe withHeat(HeatLaw side){return new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,side,reactionHeat,crest,nozzle);}
        /**
         * This connection with reaction heat {@code value}, J per kg of what passes it, either sign (WPK-3 of batch
         * 2026-11-16-solute-reaction-system): a slice input, never a fact, set by a {@link ShaftPlan.Kind#REACTION} plan.
         */
        public Pipe withReactionHeat(double value){return value==reactionHeat?this:new Pipe(id,first,second,sections,control,blockedDirections,filter,firstPort,secondPort,forbiddenDirections,observationPoints,actuatorArea,heat,value);}
        /**
         * The power (W) this connection's reaction heat gives what passes it at {@code flow} kg/s, into the receiver in either
         * direction: {@code reactionHeat |flow|}, exactly 0 without one or at no flow. The Newton's energy rows
         * ({@code StepEquations.nodeAccumulate}) and the transport's {@code REACTION} booking both read this one product, times
         * the step.
         */
        public double reactionPower(double flow){return reactionHeat==0?0:reactionHeat*Math.abs(flow);}
        public double controlArea(){return actuatorArea>0?actuatorArea:minimumArea();}
        public Pipe {if(!Double.isFinite(actuatorArea)||actuatorArea<0)throw new IllegalArgumentException("Invalid actuator area");if(!Double.isFinite(reactionHeat))throw new IllegalArgumentException("Invalid reaction heat");if(Double.isNaN(crest)||Double.isNaN(nozzle))throw new IllegalArgumentException("Invalid highest point");observationPoints=List.copyOf(observationPoints);Objects.requireNonNull(firstPort);Objects.requireNonNull(secondPort);if(filter!=null&&!(control instanceof FlowControl.Passive))throw new IllegalArgumentException("Filter must be passive");if(heat!=null&&(filter!=null||!(control instanceof FlowControl.Passive)))throw new IllegalArgumentException("A heat-exchanging side is a passive run without a filter");if(blockedDirections<0||blockedDirections>3)throw new IllegalArgumentException("Invalid pipe closure");if(forbiddenDirections<0||forbiddenDirections>3)throw new IllegalArgumentException("Invalid permanent pipe direction restriction");sections=coalesce(sections);Objects.requireNonNull(control);if(sections.isEmpty())throw new IllegalArgumentException("Empty hydraulic run");}
        private record SectionShape(double diameter,double roughness,int channels) {}
        private static List<PipeResistance.Geometry> coalesce(List<PipeResistance.Geometry> sections) {
            sections=List.copyOf(sections);if(sections.size()<2)return sections;
            // In this homogeneous run every section uses the same upstream density/viscosity.
            // Darcy/Poiseuille loss is linear in length and fitting K, so identical cross-sections
            // can share one friction evaluation without changing the physical run or debug map.
            var sums=new java.util.LinkedHashMap<SectionShape,double[]>();
            for(var section:sections){var total=sums.computeIfAbsent(new SectionShape(section.diameter(),section.roughness(),section.channels()),key->new double[2]);total[0]+=section.length();total[1]+=section.minorLoss();}
            var compact=new java.util.ArrayList<PipeResistance.Geometry>();sums.forEach((shape,total)->compact.add(new PipeResistance.Geometry(total[0],shape.diameter(),shape.roughness(),total[1],shape.channels())));return List.copyOf(compact);
        }
        /** All serial sections carry the same homogeneous bulk flow and use the run's upwind properties. */
        public PipeResistance.Loss loss(double flow,double density,double viscosity) {
            double pressure=0,derivative=0,reynolds=0;
            for(var section:sections){var value=PipeResistance.evaluate(section,flow,density,viscosity);pressure+=value.pressureDrop();derivative+=value.massFlowDerivative();reynolds=Math.max(reynolds,value.reynolds());}
            return new PipeResistance.Loss(pressure,derivative,reynolds);
        }
        /** The run's pressure drop, accumulated in the same order as {@link #loss} and without its
         * records: the residual evaluates this per edge and reads nothing else from the loss. */
        public double pressureDrop(double flow,double density,double viscosity) {
            double pressure=0;
            for(var section:sections)pressure+=PipeResistance.pressureDrop(section,flow,density,viscosity);
            return pressure;
        }
        public double maximumArea(){double area=0;for(var section:sections)area=Math.max(area,section.area());return area;}
        public double minimumDiameter(){double diameter=Double.POSITIVE_INFINITY;for(var section:sections)diameter=Math.min(diameter,section.diameter());return diameter;}
        public double minimumArea(){double area=Double.POSITIVE_INFINITY;for(var section:sections)area=Math.min(area,section.area());return area;}
        /** The run's own volume, m3: what stands in it is its static column (owner decision D34, {@code PortStreams.columnDensity}). */
        public double volume(){double volume=0;for(var section:sections)volume+=section.area()*section.length();return volume;}
    }
}
