package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import java.util.function.Predicate;

/**
 * A tank's outlet lines (plan 4.3 under decision D11): read-only presentation of committed data, built in the view on the
 * engine's schedule. Nothing here solves or flashes: the ports are the committed graph's, the flows and the phase split of
 * what each connection drew are the last interval's pipe transfers (the solver samples every drawn phase into them,
 * {@link PipeTransfer}), and the bottom port's level head is the committed state's condensed mass times {@code g H / V}
 * (decision D9), arithmetic on stored amounts.
 */
public final class TankOutlets {
    private TankOutlets() {}
    /**
     * The physical outlets of node {@code node} of {@code graph}, in connection order.
     * {@code result} (null: no interval completed) is the last interval's; a connection it has no transfer for reads as no
     * flow. {@code faces} is the tank's connections by face as the compile of {@code graph} recorded them
     * ({@link PhysicalFluidTopology.Compiled#tankFaces()}); a connection without one means the two disagree and is refused.
     */
    public static List<FluidView.Outlet> of(FluidThermodynamics model,PassiveNetwork graph,int node,PassiveIntervalSolver.Result result,
                                            Map<Long,PhysicalFluidTopology.Direction> faces) {
        var tank=graph.reservoirs().get(node);var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=model.molecularWeights();double head=bottomHead(model,tank);
        for(var pipe:graph.pipes()) {
            // The buffered receiver's valve to its internal firebox has no physical nozzle.
            if(pipe.first()==node&&pipe.control() instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.BURNER
                    &&graph.reservoirs().get(pipe.second()).id()==PhysicalFluidTopology.burnerSinkIdentity(tank.id()))continue;
            for(int end=0;end<2;end++) {
                if((end==0?pipe.first():pipe.second())!=node)continue;
                var face=faces.get(pipe.id());
                if(face==null)throw new IllegalStateException("No compiled face for tank connection "+pipe.id());
                outlets.add(outlet(pipe,end,result,weights,head,face));
            }
        }
        return List.copyOf(outlets);
    }
    /**
     * The outlet of line {@code pipe} at its end {@code end} (0 its first, 1 its second) on the tank's face {@code face}: the
     * mass and moles it took out of the tank over {@code result}'s interval (null: none, no flow), the phase it drew most of,
     * and at a bottom or overflow port the tank's condensed head {@code liquidHead}.
     */
    static FluidView.Outlet outlet(PassiveNetwork.Pipe pipe,int end,PassiveIntervalSolver.Result result,double[] weights,double liquidHead,PhysicalFluidTopology.Direction face) {
        var port=end==0?pipe.firstPort():pipe.secondPort();
        double seconds=result==null?0:result.advancedSeconds();
        PipeTransfer transfer=null;
        if(result!=null&&seconds>0)for(var t:result.pipeTransfers())if(t.pipeId()==pipe.id()){transfer=t;break;}
        double massFlow=0,moleFlow=0;int drawn=FluidView.Outlet.NONE;
        if(transfer!=null) {
            // Forward is first to second: out of the tank when the tank is the first end.
            var out=end==0?transfer.forward():transfer.reverse();var in=end==0?transfer.reverse():transfer.forward();
            massFlow=(out.massKg()-in.massKg())/seconds;moleFlow=(total(out)-total(in))/seconds;
            if(massFlow>0)drawn=leading(out,weights);
        }
        double head=port==PassiveNetwork.PhasePort.LIQUID||port==PassiveNetwork.PhasePort.OVERFLOW?liquidHead:0;
        return new FluidView.Outlet(pipe.id(),face,port,massFlow,moleFlow,drawn,head);
    }
    /** Each registered nozzle, paired to the accepted stream only where the compiled pipe ends at its exact contact. */
    static List<FluidView.VesselNozzle> nozzles(PhysicalFluidTopology.Device tank,int node,FluidWorldAuthority.ViewIndex index,
                                               Map<Long,PhysicalFluidTopology.Contact> contacts,Predicate<PhysicalFluidTopology.Contact> attached) {
        return nozzles(tank,node,index,contacts,attached,null,null);
    }

    /** {@link #nozzles(PhysicalFluidTopology.Device,int,FluidWorldAuthority.ViewIndex,Map,Predicate)} with each stream's contents ({@link #nozzleSample}). */
    static List<FluidView.VesselNozzle> nozzles(PhysicalFluidTopology.Device tank,int node,FluidWorldAuthority.ViewIndex index,
                                               Map<Long,PhysicalFluidTopology.Contact> contacts,Predicate<PhysicalFluidTopology.Contact> attached,
                                               com.wormzjl.icheme.science.solute.StockContents.@org.jetbrains.annotations.Nullable Axis axis,
                                               @org.jetbrains.annotations.Nullable List<String> components) {
        if(tank.ports().isEmpty())return List.of();
        var graph=index.snapshot.graph();
        var pipesByContact=new HashMap<PhysicalFluidTopology.Contact,PassiveNetwork.Pipe>();
        for(int edge:index.incident(node)) {
            var pipe=graph.pipes().get(edge);
            var contact=contacts.get(pipe.id());
            if(contact!=null)pipesByContact.put(contact,pipe);
        }
        var readings=new ArrayList<FluidView.VesselNozzle>();
        for(var port:tank.ports()) {
            var contact=new PhysicalFluidTopology.Contact(port.cell(),port.face());
            var pipe=pipesByContact.get(contact);
            boolean connected=pipe!=null&&pipe.id()!=PhysicalFluidTopology.reliefIdentity(tank.id())||attached.test(contact);
            readings.add(nozzleSample(contact, connected, port.port(), node, index, pipe, true, axis, components));
        }
        return List.copyOf(readings);
    }

    static FluidView.VesselNozzle nozzleSample(PhysicalFluidTopology.Contact contact, boolean connected,
                                                PassiveNetwork.PhasePort port, int node, FluidWorldAuthority.ViewIndex index,
                                                PassiveNetwork.Pipe pipe, boolean pressureAtContact) {
        return nozzleSample(contact, connected, port, node, index, pipe, pressureAtContact, null, null);
    }

    /**
     * The accepted streams at a nozzle, each with its contents by the engine's donor rule ({@link #leaving}): a leaving
     * stream carries node {@code node}'s stock's tags, an entering one its pipe's far end's (owner, 2026-12-01: "Can't see
     * the stream tags except for reservoir inventory"). No contents without an axis or names.
     */
    static FluidView.VesselNozzle nozzleSample(PhysicalFluidTopology.Contact contact, boolean connected,
                                                PassiveNetwork.PhasePort port, int node, FluidWorldAuthority.ViewIndex index,
                                                PassiveNetwork.Pipe pipe, boolean pressureAtContact,
                                                com.wormzjl.icheme.science.solute.StockContents.@org.jetbrains.annotations.Nullable Axis axis,
                                                @org.jetbrains.annotations.Nullable List<String> components) {
        if (pipe == null) return unavailable(contact, connected);
        double seconds = index.snapshot.lastResult().map(PassiveIntervalSolver.Result::advancedSeconds).orElse(0.0);
        var transfers = seconds > 0 ? index.transfers.get(pipe.id()) : null;
        if (transfers == null || transfers.isEmpty()) return unavailable(contact, connected);
        boolean first = pipe.first() == node;
        var transfer = transfers.getFirst();
        var observation = index.observation(pipe.id());
        var entering = directionalSample(port, first ? transfer.reverse() : transfer.forward(), seconds, observation, !first, first, pressureAtContact);
        var leaving = directionalSample(port, first ? transfer.forward() : transfer.reverse(), seconds, observation, first, first, pressureAtContact);
        if (axis != null && components != null) {
            var nodes = index.snapshot.graph().reservoirs();
            if (leaving != null) leaving = leaving.withContents(leaving(axis, nodes.get(node), leaving, components));
            if (entering != null) entering = entering.withContents(leaving(axis, nodes.get(first ? pipe.second() : pipe.first()), entering, components));
        }
        return new FluidView.VesselNozzle(contact.cell(), contact.direction(), connected, true, entering, leaving);
    }

    /**
     * What a vessel's leaving stream {@code leaving} carries of its stock {@code node}'s tags, by the engine's donor rule
     * ({@code TagTransport}): per carrier and scope the stream takes the stock's tag per mole of the carrier in that scope,
     * times its own moles of it there. A bound tag's scope is every phase; a dissolved tag's the liquids; an acid gas's the
     * liquids where the vessel holds liquid of the carrier, else the gas; on the water, a dissolved tag and an acid gas ride
     * its aqueous row alone where the vessel holds free water (scope FREE: they are the free water's ions). Every tag of the
     * stock goes by this rule, an account's too, its debt included, so the stream reads the ions the vessel's water holds
     * and its pH follows from them. The stock's tags or, stating none, its default contents. The committed stock and the
     * accepted stream only: no flash, no solve. Null where it reads nothing.
     */
    public static FluidView.@org.jetbrains.annotations.Nullable Contents leaving(com.wormzjl.icheme.science.solute.StockContents.Axis axis,PassiveNetwork.Reservoir node,FluidView.Port leaving,List<String> components) {
        var model=axis.tags();int n=model.carrierCount();
        if(node.empty()||node.inventory().moles().length!=n||node.state().componentCount()!=n)return null;
        var rows=leaving.phaseMoles();if(rows[0].length!=n)return null;
        var state=node.state();var oil=state.liquidAmountsView();var aq=state.aqueousAmountsView();var gas=state.vaporAmountsView();
        boolean stated=node.inventory().tags()!=null;
        var held=stated?node.inventory().tags():model.defaults(node.inventory().moles());
        int water=model.water();boolean freeWater=aq[water]>0;
        // A scope's moles are the stock's own, split by its state's phases (the tag pass's rule, TagTransport): a junction's
        // state is its buffer's property state, on another amount than the buffer the tags stand on.
        var buffer=node.inventory().moles();var total=state.totals();
        var kg=new double[model.tagCount()][n];
        for(int t=0;t<model.tagCount();t++) {
            var kind=model.tags().get(t).tagClass();
            for(int c=0;c<n;c++) {
                double have=held.get(t,c);if(have==0||!(total[c]>0))continue;
                double sent,share;
                if(kind==com.wormzjl.icheme.science.solute.TagKind.TagClass.BOUND){sent=rows[0][c]+rows[1][c]+rows[2][c];share=1;}
                else if(c==water&&freeWater){sent=rows[1][c];share=aq[c]/total[c];}
                else if(kind==com.wormzjl.icheme.science.solute.TagKind.TagClass.DISSOLVED||oil[c]+aq[c]>0){sent=rows[0][c]+rows[1][c];share=(oil[c]+aq[c])/total[c];}
                else{sent=rows[2][c];share=gas[c]/total[c];}
                double scope=buffer[c]*share;
                if(scope>0&&sent>0)kg[t][c]=have*sent/scope;
            }
        }
        var moles=new double[n];double oilMoles=0,aqueousMoles=0;
        for(int c=0;c<n;c++){moles[c]=rows[0][c]+rows[1][c]+rows[2][c];oilMoles+=rows[0][c];aqueousMoles+=rows[1][c];}
        var stock=new com.wormzjl.icheme.science.solute.StockContents.Stock(model.set(kg),moles,oilMoles,
                aqueousMoles,rows[1][water]*model.molarMassAt(water),axis.kw(state.temperature()));
        var reading=com.wormzjl.icheme.science.solute.StockContents.of(axis,stock);
        if(reading==null)return null;
        // A stock of no stated tags passes its default contents: the stream reads them, as the stock does, not as stated.
        if(!stated)reading=new com.wormzjl.icheme.science.solute.StockContents.Reading(reading.sulfur(),reading.nickel(),reading.vanadium(),reading.asphaltenes(),reading.resins(),
                reading.cracked(),reading.hydrolysableChloride(),reading.cokeFines(),reading.acidNumber(),reading.salt(),reading.ph(),false);
        var view=FluidView.Contents.of(reading);
        return view==null?null:view.withCarriers(FluidView.Contents.carriers(axis,com.wormzjl.icheme.science.solute.StockContents.carriers(axis,stock),components));
    }

    static FluidView.VesselNozzle unavailable(PhysicalFluidTopology.Contact contact, boolean connected) {
        return new FluidView.VesselNozzle(contact.cell(), contact.direction(), connected, false, null, null);
    }

    private static FluidView.Port directionalSample(PassiveNetwork.PhasePort port,PipeTransfer.Stream stream,double seconds,
                                                    PassiveStepSolver.PipeObservation observation,boolean forward,boolean first,
                                                    boolean pressureAtContact) {
        if(!(stream.massKg()>0))return null;
        var moles=stream.phaseMoles();
        var volumes=stream.phaseVolumes();
        for(int p=0;p<moles.length;p++) {
            for(int c=0;c<moles[p].length;c++)moles[p][c]/=seconds;
            volumes[p]/=seconds;
        }
        Double temperature=null,pressure=null;
        if(observation!=null&&observation.flowing()&&(forward?observation.massFlow()>0:observation.massFlow()<0)) {
            temperature=positive(observation.temperature());
            if (pressureAtContact) pressure=positive(first?observation.firstPressure():observation.secondPressure());
        }
        return new FluidView.Port(port.name(),temperature,pressure,stream.massKg()/seconds,moles,volumes,stream.solids().scale(1/seconds));
    }

    private static Double positive(double value){return Double.isFinite(value)&&value>0?value:null;}

    /** The vessel's geometry and what it gave the atmosphere over the last interval ({@link FluidView.Tank}): the mass of
     * the VENT and SPILL boundary transfers booked at it, over the interval's seconds; none without an interval. */
    public static FluidView.Tank tank(FluidThermodynamics model,PassiveNetwork.Reservoir tank,PassiveIntervalSolver.Result result) {
        var rates=released(model,result,tank.id());
        Double top=tank.empty()?null:tank.state().pressure();
        return new FluidView.Tank(tank.inventory().levelHeight(),tank.inventory().open(),rates[0],rates[1],tank.inventory().volume(),top,top==null?null:top+bottomHead(model,tank),tank.inventory().geometry());
    }
    /** {@link #tank(FluidThermodynamics,PassiveNetwork.Reservoir,PassiveIntervalSolver.Result)} for node {@code node} of
     * {@code graph}, with what its outlets carried over the last slice ({@link Separation.Carried}, a copy of the committed
     * inventory's) for each law that acts on it ({@link Separation#acts}); none where no law acts. */
    public static FluidView.Tank tank(FluidThermodynamics model,PassiveNetwork graph,int node,PassiveIntervalSolver.Result result) {
        var reservoir=graph.reservoirs().get(node);var base=tank(model,reservoir,result);
        var acts=Separation.acts(graph,node);
        if(!acts.any())return base;
        var c=reservoir.inventory().carried();
        var carried=new FluidView.CarryOver(acts.liquids()?c.waterInOil():null,acts.liquids()?c.oilInWater():null,acts.gas()?c.liquidInGas():null);
        return new FluidView.Tank(base.levelHeight(),base.open(),base.ventKgPerSecond(),base.spillKgPerSecond(),base.capacity(),base.topPressure(),base.bottomPressure(),base.geometry(),carried,base.nozzles(),base.desalter(),base.held());
    }
    /**
     * What vessel {@code node} holds ({@link FluidView.Contents}, WP9 P1), from its committed stock: its tags (null: its default
     * contents), its moles, its state's oil liquid and aqueous liquid, water's product at its temperature. Read at the island's
     * bucket, as {@code carried} is: no flash, no solve. Null for an empty vessel, one with neither an oil liquid nor free water,
     * and where {@code axis} is null. No carriers ({@link FluidView.Contents#carriers}).
     */
    public static FluidView.Contents contents(@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.StockContents.Axis axis,PassiveNetwork.Reservoir node) {
        return contents(axis,node,null);
    }
    /** As {@link #contents(com.wormzjl.icheme.science.solute.StockContents.Axis,PassiveNetwork.Reservoir)}, with each carrier's own tags named by {@code components} (the stock's order; null: none). */
    public static FluidView.Contents contents(@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.StockContents.Axis axis,PassiveNetwork.Reservoir node,@org.jetbrains.annotations.Nullable List<String> components) {
        if(axis==null||node.empty())return null;
        var inventory=node.inventory();var state=node.state();
        if(inventory.moles().length!=axis.tags().carrierCount()||state.componentCount()!=axis.tags().carrierCount())return null;
        // Each phase's moles are the stock's own, split by its state's phases (the tag pass's rule): a junction's state
        // stands on another amount than its buffer, and the tags and the acid stand on the buffer.
        double oil=0,aqueous=0;
        var moles=inventory.moles();var total=state.totals();var l=state.liquidAmountsView();var a=state.aqueousAmountsView();
        for(int c=0;c<moles.length;c++)if(total[c]>0){oil+=moles[c]*(l[c]/total[c]);aqueous+=moles[c]*(a[c]/total[c]);}
        int water=axis.tags().water();
        double freeWater=total[water]>0?moles[water]*(Math.max(0,a[water])/total[water]):0;
        return contents(axis,new com.wormzjl.icheme.science.solute.StockContents.Stock(inventory.tags(),moles,oil,
                aqueous,freeWater*axis.tags().molarMassAt(water),axis.kw(state.temperature())),components);
    }
    /**
     * What a desalter unit's contents hold, as {@link #contents(com.wormzjl.icheme.science.solute.StockContents.Axis,PassiveNetwork.Reservoir,List)}
     * reads a vessel's stock: its view state {@code s}'s rows (oil, aqueous, gas) on the world list and its tags {@code tags}
     * (null: its default contents). Null without an axis, a state, or for a state on another list.
     */
    static FluidView.@org.jetbrains.annotations.Nullable Contents contents(@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.StockContents.Axis axis,
            @org.jetbrains.annotations.Nullable FluidView.State s,@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.TagSet tags,@org.jetbrains.annotations.Nullable List<String> components) {
        if(axis==null||s==null)return null;
        var rows=s.phaseMoles();int count=axis.tags().carrierCount();
        if(rows[0].length!=count)return null;
        double[] moles=new double[count];double oil=0,aqueous=0;
        for(int w=0;w<count;w++){moles[w]=rows[0][w]+rows[1][w]+rows[2][w];oil+=rows[0][w];aqueous+=rows[1][w];}
        int water=axis.tags().water();
        return contents(axis,new com.wormzjl.icheme.science.solute.StockContents.Stock(tags,moles,oil,aqueous,
                Math.max(0,rows[1][water])*axis.tags().molarMassAt(water),axis.kw(s.temperature())),components);
    }
    private static FluidView.@org.jetbrains.annotations.Nullable Contents contents(com.wormzjl.icheme.science.solute.StockContents.Axis axis,
            com.wormzjl.icheme.science.solute.StockContents.Stock stock,@org.jetbrains.annotations.Nullable List<String> components) {
        var view=FluidView.Contents.of(com.wormzjl.icheme.science.solute.StockContents.of(axis,stock));
        if(view==null||components==null)return view;
        return view.withCarriers(FluidView.Contents.carriers(axis,com.wormzjl.icheme.science.solute.StockContents.carriers(axis,stock),components));
    }
    /** The same condensed head used by bottom/overflow hydraulic ports; no flash or process advancement. */
    private static double bottomHead(FluidThermodynamics model,PassiveNetwork.Reservoir tank){
        return tank.empty()?0:PortStreams.portHead(model,tank,PassiveNetwork.PhasePort.LIQUID,tank.state());
    }
    /**
     * The condensed head at the bottom of a vessel of {@code geometry} and level height {@code levelHeight} holding {@code s}
     * (a desalter unit's view, whose vessel is no node): {@link PortStreams#portHead}'s law on the view's rows, by the molar
     * masses {@code weights}. Its two liquids stand the denser below, each with the solids by its share of the liquid volume
     * (where {@code portHead} takes each phase's own share of them); a prism's head is its condensed mass times g H / V.
     */
    static double head(FluidView.State s,VesselGeometry geometry,double levelHeight,double[] weights) {
        double[] mass=new double[2];var moles=s.phaseMoles();var volumes=s.phaseVolumes();
        for(int k=0;k<2;k++)for(int w=0;w<weights.length&&w<moles[k].length;w++)mass[k]+=moles[k][w]*weights[w];
        double liquid=volumes[0]+volumes[1],solids=s.solids().massKg();
        if(liquid<=0)return geometry.head(s.solids().volume(),solids,0,0);
        double oil=mass[0]+solids*volumes[0]/liquid,aqueous=mass[1]+solids*volumes[1]/liquid;
        if(geometry.form()==VesselGeometry.Form.PRISM)return PassiveStepSolver.GRAVITY*(oil+aqueous)*levelHeight/s.capacity();
        boolean waterBelow=volumes[0]<=0||volumes[1]>0&&aqueous/volumes[1]>=oil/volumes[0];
        return waterBelow?geometry.head(volumes[1],aqueous,volumes[0],oil):geometry.head(volumes[0],oil,volumes[1],aqueous);
    }
    /** The mass rates (kg/s) the VENT and SPILL boundary transfers of {@code result} took to the atmosphere at node
     * {@code nodeId} (at every node when null), over the interval's seconds: {@code [vent, spill]}; zeros without an
     * interval. */
    static double[] released(FluidThermodynamics model,PassiveIntervalSolver.Result result,Long nodeId) {
        double[] weights=model.molecularWeights(),rates=new double[2];double seconds=result==null?0:result.advancedSeconds();
        if(!(seconds>0))return rates;
        for(var b:result.boundaries()) {
            boolean vent=b.kind()==ConservativeTransport.BoundaryTransfer.Kind.VENT;
            if(!vent&&b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.SPILL||nodeId!=null&&b.nodeId()!=nodeId)continue;
            double mass=b.solids().massKg();var n=b.moles();for(int c=0;c<n.length;c++)mass-=n[c]*weights[c];
            rates[vent?0:1]+=mass/seconds;
        }
        rates[0]=Math.max(0,rates[0]);rates[1]=Math.max(0,rates[1]);
        return rates;
    }
    /** The release rates reported on a status line, in kg/s. */
    static String releaseLine(double vent, double spill) {
        var line = new StringJoiner("; ");
        if (vent > 0) line.add(String.format(Locale.ROOT, "venting %.3g kg/s", vent));
        if (spill > 0) line.add(String.format(Locale.ROOT, "spilling %.3g kg/s", spill));
        return line.toString();
    }
    /** The phase that carried the most mass in what a connection drew, or {@link FluidView.Outlet#NONE} if it drew none. */
    static int leading(PipeTransfer.Stream stream,double[] weights) {
        var n=stream.phaseMoles();int leading=FluidView.Outlet.NONE;double largest=0;
        for(int p=0;p<3;p++){double mass=0;for(int c=0;c<n[p].length;c++)mass+=n[p][c]*weights[c];if(mass>largest){largest=mass;leading=p;}}
        return leading;
    }
    private static double total(PipeTransfer.Stream stream){double sum=0;for(var phase:stream.phaseMoles())for(double amount:phase)sum+=amount;return sum;}
}
