package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.ScheduledTransfer;
import com.wormzjl.icheme.science.fluid.network.TagTransport;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.HydrocarbonModel;
import java.util.*;

/**
 * Island compound sets (batch 2026-11-04-refinery-compounds, V2, review option B): an island's model is the network
 * package on the island's own compound list ({@link FluidThermodynamics#on}), in the world list's order, water last on
 * every axis. This class moves an island's arrays from one list to another by compound id. A compound at exactly zero is
 * inert in every sum of the model (the review's section 1, V1), so padding a zero or dropping one is exact:
 * <ul>
 * <li>to a list without some of the compounds (a split's part), every array is cut, the states' molar properties and
 * fugacities kept bit for bit;</li>
 * <li>to a list with more (a merge, a growth), every amount is padded with zeros and each state is evaluated again on the
 * new model from its own temperature, pressure and phase amounts ({@link FluidThermodynamics#state}, the checkpoint's own
 * reading), which gives the arriving compounds their fugacities at infinite dilution and every other number as before.</li>
 * </ul>
 * A nonzero amount of a compound the target list lacks is a remap bug: refused, never dropped.
 */
public final class IslandSets {
    /** The most compounds an island carries besides water (owner decision 2026-11-04: 64 + water). */
    public static final int MAXIMUM_COMPOUNDS=64;
    private IslandSets() {}

    /** Where each entry of {@code from}'s axis lands on {@code to}'s (water last on both), -1 where {@code to} has no slot. */
    static int[] map(FluidThermodynamics from,FluidThermodynamics to) {
        var source=from.compounds();var target=to.compounds();var index=new HashMap<String,Integer>();
        for(int i=0;i<target.size();i++)index.put(target.get(i),i);
        int[] map=new int[source.size()+1];
        for(int i=0;i<source.size();i++)map[i]=index.getOrDefault(source.get(i),-1);
        map[source.size()]=target.size();
        return map;
    }
    private static boolean same(FluidThermodynamics from,FluidThermodynamics to){return from==to||from.compounds().equals(to.compounds())&&from.wet()==to.wet();}
    /** {@code to} holds every compound of {@code from}. */
    static boolean covers(FluidThermodynamics to,FluidThermodynamics from){return new HashSet<>(to.compounds()).containsAll(from.compounds());}

    /** Amounts on {@code from}'s axis (length n+1, water last) on {@code to}'s, by id. */
    public static double[] amounts(double[] values,FluidThermodynamics from,FluidThermodynamics to) {
        if(same(from,to))return values.clone();
        return amounts(values,map(from,to),to.componentCount(),"amounts");
    }
    private static double[] amounts(double[] values,int[] map,int width,String what) {
        if(values.length!=map.length)throw new IllegalArgumentException("A "+what+" vector of "+values.length+" entries on an axis of "+map.length);
        var result=new double[width];
        for(int i=0;i<values.length;i++) {
            if(map[i]>=0)result[map[i]]=values[i];
            else if(Double.doubleToRawLongBits(values[i])!=0)throw new IllegalStateException("Island compound set: "+what+" hold "+values[i]+" of a compound the new list does not carry");
        }
        return result;
    }
    /** Conserved amounts (the compounds, then water) on {@code to}'s compound axis, by id, water last on both. */
    private static double[] conserved(double[] values,int[] map,int width) {
        var result=new double[width+1];
        for(int i=0;i<values.length-1;i++) {
            if(map[i]>=0)result[map[i]]=values[i];
            else if(Double.doubleToRawLongBits(values[i])!=0)throw new IllegalStateException("Island compound set: a state holds "+values[i]+" of a compound the new list does not carry");
        }
        result[width]=values[values.length-1];
        return result;
    }

    /**
     * {@code s} on {@code to}: cut when {@code to} lacks only compounds it does not hold (its own numbers kept), evaluated
     * again on {@code to} otherwise ({@link FluidThermodynamics#state}, or {@link FluidThermodynamics#solidState} for a state
     * holding only solids).
     */
    public static FluidThermodynamics.State state(FluidThermodynamics.State s,FluidThermodynamics from,FluidThermodynamics to) {
        if(same(from,to))return s;
        int[] map=map(from,to);int width=to.compounds().size();
        var vapor=conserved(s.vaporAmountsView(),map,width);var liquid=conserved(s.liquidAmountsView(),map,width);var aqueous=conserved(s.aqueousAmountsView(),map,width);
        // A cut keeps every number only between models of the same water (W3b option A: a model without water has no water
        // fugacity to carry).
        if(covers(from,to)&&from.wet()==to.wet())return cut(s,map,width);
        if(!FluidThermodynamics.holdsFluid(s)&&!s.solids().empty())return to.solidState(s.temperature(),s.pressure(),s.solids());
        return to.adoptingState(s.temperature(),s.pressure(),vapor,liquid,aqueous,null).withSolids(s.solids());
    }
    /** {@code s} cut onto a list whose compounds hold all of {@code s}'s: every number kept, the absent compounds' slots
     * and fugacities gone. */
    private static FluidThermodynamics.State cut(FluidThermodynamics.State s,int[] map,int width) {
        return new FluidThermodynamics.State(s.temperature(),s.pressure(),conserved(s.vaporAmountsView(),map,width),conserved(s.liquidAmountsView(),map,width),
                conserved(s.aqueousAmountsView(),map,width),s.volume(),s.enthalpy(),s.internalEnergy(),s.mass(),s.vaporVolume(),s.liquidSlotVolume(),s.aqueousSlotVolume(),
                phase(s.vaporPhase(),map,width),phase(s.liquidPhase(),map,width),phase(s.aqueousPhase(),map,width),s.solids(),s.solidMoments());
    }
    private static HydrocarbonModel.Phase phase(HydrocarbonModel.Phase p,int[] map,int width) {
        if(p==null)return null;
        var source=p.logFugacityView();var cut=new double[width+1];
        for(int i=0;i<source.length-1;i++)if(map[i]>=0)cut[map[i]]=source[i];
        cut[width]=source[source.length-1];
        // The support it was evaluated on, on the cut basis (the kernel's: water last where the list carries it).
        boolean[] carried=null;
        if(p.carried()!=null){
            carried=new boolean[p.carried().length==source.length?width+1:width];
            for(int i=0;i<source.length-1;i++)if(map[i]>=0&&map[i]<carried.length)carried[map[i]]=p.carries(i);
            if(carried.length==width+1)carried[width]=p.carries(source.length-1);
        }
        // The traits are the mixture's root's, not a per-compound list: they carry over unchanged.
        return new HydrocarbonModel.Phase(p.molarVolume(),p.molarEnthalpy(),p.molarInternalEnergy(),p.volumePressureDerivative(),cut,p.vaporLike(),carried,p.traits());
    }
    /**
     * {@code pool} on {@code to}'s list: a still's head (batch 2026-11-09-batch-distiller, W3) is a slice input on the island's
     * list, so on another list it is a plain pot's until the still plans the next slice; every other pool as it is.
     */
    private static com.wormzjl.icheme.science.fluid.network.Pool onList(com.wormzjl.icheme.science.fluid.network.Pool pool,FluidThermodynamics to) {
        if(pool==null||pool.head()==null||pool.head().components()==to.componentCount())return pool;
        return pool.withHead(com.wormzjl.icheme.science.fluid.network.Pool.Head.plain(to.componentCount()));
    }
    /** A node on {@code to}: its state ({@link #state}) and its inventory's amounts by id; everything else as it is. */
    public static PassiveNetwork.Reservoir node(PassiveNetwork.Reservoir n,FluidThermodynamics from,FluidThermodynamics to) {
        if(same(from,to))return n;
        var i=n.inventory();int[] map=map(from,to);
        // The tags move by the moles' own map (WP2 decision D-a).
        var inventory=new PassiveNetwork.Inventory(i.volume(),amounts(i.moles(),map,to.componentCount(),"amounts"),i.internalEnergy(),i.solids(),i.levelHeight(),i.open(),i.geometry(),onList(i.pool(),to),i.tower(),i.rigid()).withBlanket(i.blanket())
                .withTags(i.tags()==null?null:i.tags().mapped(map,to.componentCount())).withPlaceholder(i.placeholder());
        return new PassiveNetwork.Reservoir(n.id(),n.elevation(),state(n.state(),from,to),n.kind(),inventory);
    }
    /** A graph on {@code to}: every node ({@link #node}); its connections carry no amounts. */
    public static PassiveNetwork graph(PassiveNetwork g,FluidThermodynamics from,FluidThermodynamics to) {
        if(same(from,to))return g;
        var nodes=new ArrayList<PassiveNetwork.Reservoir>(g.reservoirs().size());
        for(var n:g.reservoirs())nodes.add(node(n,from,to));
        var transfers=new ArrayList<ScheduledTransfer>(g.scheduledTransfers().size());
        for(var t:g.scheduledTransfers()) {
            if(t instanceof ScheduledTransfer.Injection injection)throw new IllegalStateException("A scheduled injection ("+injection.id()+") cannot move to another compound list");
            transfers.add(t);
        }
        return new PassiveNetwork(nodes,g.pipes(),transfers);
    }
    /** A boundary booking on {@code to}. */
    static ConservativeTransport.BoundaryTransfer boundary(ConservativeTransport.BoundaryTransfer b,FluidThermodynamics from,FluidThermodynamics to) {
        return same(from,to)?boundary(b,null,0):boundary(b,map(from,to),to.componentCount());
    }
    /** {@code b} on the axis {@code map} of {@code width} entries; a null map keeps the amounts (a copy, as {@link #amounts} does). */
    private static ConservativeTransport.BoundaryTransfer boundary(ConservativeTransport.BoundaryTransfer b,int[] map,int width) {
        return new ConservativeTransport.BoundaryTransfer(b.nodeId(),map==null?b.moles().clone():amounts(b.moles(),map,width,"amounts"),b.totalEnergyJoule(),b.solids(),b.solidDirection(),b.kind());
    }
    /** A pipe history stream on {@code to}. */
    static PipeTransfer.Stream stream(PipeTransfer.Stream s,FluidThermodynamics from,FluidThermodynamics to) {
        return same(from,to)?stream(s,null,0):stream(s,map(from,to),to.componentCount());
    }
    private static PipeTransfer.Stream stream(PipeTransfer.Stream s,int[] map,int width) {
        var phases=s.phaseMoles();var moved=new double[phases.length][];
        for(int p=0;p<phases.length;p++)moved[p]=map==null?phases[p].clone():amounts(phases[p],map,width,"amounts");
        return new PipeTransfer.Stream(s.massKg(),moved,s.phaseVolumes(),s.solids());
    }
    static List<TagTransport.Boundary> tagBoundaries(List<TagTransport.Boundary> tags,FluidThermodynamics from,FluidThermodynamics to) {
        return same(from,to)?tags:tagBoundaries(tags,map(from,to),to.componentCount());
    }
    /** Tag bookings on the axis {@code map} of {@code width} carriers ({@link com.wormzjl.icheme.science.solute.TagSet#mapped}). */
    private static List<TagTransport.Boundary> tagBoundaries(List<TagTransport.Boundary> tags,int[] map,int width) {
        if(tags.isEmpty())return tags;
        var out=new ArrayList<TagTransport.Boundary>(tags.size());
        for(var b:tags)out.add(new TagTransport.Boundary(b.nodeId(),b.kind(),b.kg().mapped(map,width),b.direction()));
        return out;
    }
    /** A solved interval on {@code to}: its graph, its boundary bookings (of moles and of tags) and its pipe histories by id. */
    public static PassiveIntervalSolver.Result result(PassiveIntervalSolver.Result r,FluidThermodynamics from,FluidThermodynamics to) {
        if(same(from,to))return r;
        var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>(r.boundaries().size());for(var b:r.boundaries())boundaries.add(boundary(b,from,to));
        var transfers=new ArrayList<PipeTransfer>(r.pipeTransfers().size());for(var t:r.pipeTransfers())transfers.add(new PipeTransfer(t.pipeId(),stream(t.forward(),from,to),stream(t.reverse(),from,to)));
        return new PassiveIntervalSolver.Result(graph(r.graph(),from,to),r.advancedSeconds(),r.averageMassFlows(),r.acceptedSubsteps(),r.rejectedSubsteps(),r.pumpWorkJoule(),boundaries,
                r.rejectionReasons(),r.endpointModes(),r.endpointHeads(),r.endpointFlows(),transfers,r.observations(),r.towers(),tagBoundaries(r.tagBoundaries(),map(from,to),to.componentCount()));
    }

    // ---------------- presentation: the world list ----------------

    /**
     * {@code s} padded onto {@code world}'s list for a presentation read: the amounts and fugacities padded with zeros, every
     * other number kept, nothing evaluated. Only what a view reads (amounts, masses, volumes, temperatures, pressures) is
     * meaningful on it; it never enters a solve.
     */
    static FluidThermodynamics.State padded(FluidThermodynamics.State s,FluidThermodynamics from,FluidThermodynamics world) {
        if(same(from,world))return s;
        int[] map=map(from,world);int width=world.compounds().size();
        return cut(s,map,width);
    }
    /** A node padded onto {@code world}'s list ({@link #padded}): what the ledger books and a view reads, never solved. */
    static PassiveNetwork.Reservoir paddedNode(PassiveNetwork.Reservoir n,FluidThermodynamics from,FluidThermodynamics world) {
        if(same(from,world))return n;
        return paddedNode(n,map(from,world),world);
    }
    /** {@link #paddedNode} on the axis {@code map} of {@code from} onto {@code world}, made once for a whole island (code base review R1). */
    private static PassiveNetwork.Reservoir paddedNode(PassiveNetwork.Reservoir n,int[] map,FluidThermodynamics world) {
        var i=n.inventory();
        return new PassiveNetwork.Reservoir(n.id(),n.elevation(),cut(n.state(),map,world.compounds().size()),n.kind(),
                new PassiveNetwork.Inventory(i.volume(),amounts(i.moles(),map,world.componentCount(),"amounts"),i.internalEnergy(),i.solids(),i.levelHeight(),i.open(),i.geometry(),onList(i.pool(),world),i.tower(),i.rigid()).withBlanket(i.blanket())
                        .withTags(i.tags()==null?null:i.tags().mapped(map,world.componentCount())).withPlaceholder(i.placeholder()));
    }
    private static PassiveNetwork paddedGraph(PassiveNetwork g,int[] map,FluidThermodynamics world) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>(g.reservoirs().size());
        for(var n:g.reservoirs())nodes.add(paddedNode(n,map,world));
        return new PassiveNetwork(nodes,g.pipes(),g.scheduledTransfers());
    }
    /** A node's stock as it was held, and the model it was held on. */
    record Origin(PassiveNetwork.Reservoir node,FluidThermodynamics model) {}
    /**
     * The list a compiled island starts from (owner decisions 2026-11-04): nitrogen (the ambient and the junction
     * placeholder), every compound a node's stock holds (an origin's on the model it was held on, any other node's on the
     * world model it was compiled on), every acid or base whose ions a node's tags hold (WP4b-2: {@link #ions}), every
     * compound whose account a node's tags hold (WPK-2: {@link #accounts}) and every
     * crystal of a filter cake. Water is on every list's conserved basis; the set names {@code Water} where the island holds
     * some (W3b option A: {@link FluidThermodynamics#island}).
     */
    static Set<String> held(PassiveNetwork graph,FluidThermodynamics world,Map<Long,Origin> origins) {
        var set=new HashSet<String>();
        if(world.whole().compounds().contains(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NITROGEN))set.add(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NITROGEN);
        for(var n:graph.reservoirs()){if(n.junction())continue;var o=origins.get(n.id());if(o!=null)held(o.node(),o.model(),set);else held(n,world,set);}
        for(var p:graph.pipes())if(p.filter()!=null)crystals(p.filter().captured(),set);
        return set;
    }
    /** {@code graph}, compiled on {@code world}, on {@code own}: each node with an origin from its stock as it was held, every other node cut from the world list. */
    static PassiveNetwork onto(PassiveNetwork graph,FluidThermodynamics world,FluidThermodynamics own,Map<Long,Origin> origins) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>(graph.reservoirs().size());
        for(var n:graph.reservoirs()) {
            var o=n.junction()?null:origins.get(n.id());
            if(o==null){nodes.add(node(n,world,own));continue;}
            var moved=node(o.node(),o.model(),own);var held=moved.inventory();
            // The compiled node's tags are on the world list: the origin's, on this list, replace them (WP2b).
            nodes.add(new PassiveNetwork.Reservoir(n.id(),n.elevation(),moved.state(),n.kind(),n.inventory().withTags(null).with(held.moles(),held.internalEnergy(),held.solids()).withTags(held.tags())));
        }
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /**
     * The compounds {@code graph} holds on {@code model}: every nonzero amount of a node's inventory or state, every crystal's
     * compound in a node's or a filter's solids; {@code Water} where any of these holds water (W3b option A).
     */
    static void held(PassiveNetwork graph,FluidThermodynamics model,Set<String> into) {
        for(var n:graph.reservoirs())held(n,model,into);
        for(var p:graph.pipes())if(p.filter()!=null)crystals(p.filter().captured(),into);
    }
    /** The compounds node {@code n}'s amounts and state are of; {@code Water} where it holds some. */
    static void amounts(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        var names=model.compounds();var moles=n.inventory().moles();var totals=n.state().totals();
        for(int i=0;i<names.size();i++)if(moles[i]!=0||totals[i]!=0)into.add(names.get(i));
        if(moles[names.size()]!=0||totals[names.size()]!=0)into.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
    }
    static void held(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        amounts(n,model,into);
        crystals(n.inventory().solids(),into);crystals(n.state().solids(),into);
        ions(n,model,into);
        salts(n,model,into);
        accounts(n,model,into);
        cracking(n,model,into);
    }
    /**
     * The thermal cracking law's products (batch 2026-11-16-solute-reaction-system, T2, choice 7 (a)): where node {@code n}'s
     * tags hold {@code cracked} or {@code cracked_paid} (T3 stage 2) above 0, every species the law makes (its gas compounds, its lightest liquid and the cuts of
     * its ladder) and hydrogen sulfide, where the package lists them, so one growth gives every carrier its whole row.
     */
    static void cracking(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        var held=n.inventory().tags();if(held==null||held.zero())return;
        var plan=model.tagModel().cracking();if(plan==null||!(held.total(plan.cracked())>0)&&!(plan.paid()>=0&&held.total(plan.paid())>0))return;
        var whole=model.whole().compounds();var table=plan.table();var species=table.species();
        for(int s:table.ladder())if(whole.contains(species.get(s).id()))into.add(species.get(s).id());
        for(var gas:table.law().gas())if(whole.contains(gas.compound()))into.add(gas.compound());
        if(plan.sulfur()>=0&&whole.contains(com.wormzjl.icheme.science.solute.CrackingPlan.HYDROGEN_SULFIDE))into.add(com.wormzjl.icheme.science.solute.CrackingPlan.HYDROGEN_SULFIDE);
    }
    /**
     * The compounds whose accounts node {@code n}'s tags hold (batch 2026-11-16-solute-reaction-system, WPK-2): the compound
     * of each {@code account} record of the catalog whose tag the stock holds other than 0 (a debt too), where the package
     * lists it, so an island whose vessel holds the account carries the compound it settles into.
     */
    static void accounts(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        var held=n.inventory().tags();if(held==null||held.zero())return;
        var whole=model.whole();var tags=model.tagModel();
        for(var record:whole.catalog().reactions()) {
            if(!(record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Account law))continue;
            String compound=law.compound();
            boolean water=compound.equals(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
            if(into.contains(compound)||!water&&!whole.compounds().contains(compound))continue;
            String tag=record.uses().getFirst().tag();
            for(int t=0;t<tags.tagCount();t++)if(tags.tags().get(t).id().equals(tag)){if(held.total(t)!=0)into.add(compound);break;}
        }
    }
    /**
     * The gases of each salt whose solid node {@code n}'s stock holds (batch 2026-11-16-solute-reaction-system, WP4d-4): per
     * equilibrium record of the catalog whose law names a solid the stock's solids hold, the volatiles of the ionisation
     * records whose ions it uses, where the package lists them, so a vessel that holds the solid can give its gases back.
     */
    static void salts(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        var solids=n.inventory().solids();if(solids.empty())return;
        var whole=model.whole();var catalog=whole.catalog();
        for(var record:catalog.equilibria()) {
            if(!(record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Equilibrium law)||law.solidMaterial()==null)continue;
            boolean held=false;for(var p:solids.populations())if(p.material().id().equals(law.solidMaterial())){held=true;break;}
            if(!held)continue;
            for(var use:record.uses())for(var ionisation:catalog.ionisations())
                if(ionisation.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Ionisation ion&&use.tag().equals(ion.ion())&&ion.volatileId()!=null&&whole.compounds().contains(ion.volatileId()))into.add(ion.volatileId());
        }
    }
    /**
     * The acids and bases whose ions node {@code n}'s tags hold (batch 2026-11-16-solute-reaction-system, plan 7.4, WP4b-2
     * step 4): the volatile of each ionisation record of the catalog whose ion tag the stock holds above 0, where the package
     * lists it, so an island whose vessel holds the ions carries the compound they come back to. A stock without tags (its
     * defaults) holds no ions of a record: no default profile names an ion tag.
     */
    static void ions(PassiveNetwork.Reservoir n,FluidThermodynamics model,Set<String> into) {
        var held=n.inventory().tags();if(held==null||held.zero())return;
        var whole=model.whole();var tags=model.tagModel();
        for(var record:whole.catalog().ionisations()) {
            if(!(record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Ionisation law)||law.volatileId()==null)continue;
            if(into.contains(law.volatileId())||!whole.compounds().contains(law.volatileId()))continue;
            for(int t=0;t<tags.tagCount();t++)if(tags.tags().get(t).id().equals(law.ion())){if(held.total(t)!=0)into.add(law.volatileId());break;}
        }
    }
    /**
     * Closes an island's finished compound {@code set} under the binding of an acid gas to an amine (batch
     * 2026-12-25-amine-absorption, N1; {@link com.wormzjl.icheme.science.solute.BoundGasPlan#close}): read on the whole set and
     * not node by node, since the amine and the gas may stand in two vessels or come from a column's port. A set without an
     * amine keeps its compounds.
     */
    static void boundGas(Set<String> set,FluidThermodynamics model){com.wormzjl.icheme.science.solute.BoundGasPlan.close(set,model.whole().compounds());}
    static void crystals(com.wormzjl.icheme.science.fluid.state.SolidInventory solids,Set<String> into) {
        for(var p:solids.populations()){var crystal=p.material().crystal();if(crystal!=null)into.add(crystal.component());}
    }
    /**
     * Island snapshots on the world list for presentation (V2 stage 5): the views, sight glasses, tank displays, heat
     * presentation and instruments read every island on the world list, so the wire format (fluid-17) and the pickers do not
     * change. The island itself never sees it.
     *
     * <p>An island's stored graph and last interval are immutable and many readers present them (each bucket, a partner's
     * bucket, a control scan, an instrument), so each is padded once and kept while the island holds that very object (batch
     * 2026-12-23-codebase-optimization). The rest of a snapshot moves without them, so it is made at each read, and so is a
     * certified island's preview graph, which is another at every tick. The owner lets an island go when it publishes or
     * leaves ({@link #forget}). Server thread only.</p>
     */
    static final class Presented {
        private record Padded(FluidThermodynamics from,FluidThermodynamics world,PassiveNetwork graph,PassiveNetwork shownGraph,
                              PassiveIntervalSolver.Result last,Optional<PassiveIntervalSolver.Result> shownLast) {}
        private final Map<Long,Padded> kept=new HashMap<>();

        IslandCoordinator.Snapshot of(IslandCoordinator.Snapshot s,FluidThermodynamics from,FluidThermodynamics world) {
            if(same(from,world))return s;
            var held=kept.get(s.id());if(held!=null&&(held.from!=from||held.world!=world))held=null;
            var last=s.lastResult().orElse(null);
            boolean sameGraph=held!=null&&held.graph==s.graph(),sameLast=held!=null&&held.last==last;
            var graph=sameGraph?held.shownGraph:null;var shownLast=sameLast?held.shownLast:null;
            if(!sameGraph||!sameLast) {
                // One axis map for the whole island (code base review R1), not one per node, boundary and stream.
                int[] map=map(from,world);
                if(!sameGraph)graph=paddedGraph(s.graph(),map,world);
                // The interval an island last accepted ends on the graph it stands on.
                if(!sameLast)shownLast=last==null?Optional.empty():Optional.of(paddedResult(last,last.graph()==s.graph()?graph:paddedGraph(last.graph(),map,world),map,world.componentCount()));
                // A preview (payload generation 0) gives its interval alone.
                boolean stored=s.payloadGeneration()!=0;
                kept.put(s.id(),new Padded(from,world,stored?s.graph():held==null?null:held.graph,stored?graph:held==null?null:held.shownGraph,last,shownLast));
            }
            return new IslandCoordinator.Snapshot(s.id(),s.revision(),graph,s.clock(),shownLast,s.status(),s.fences(),s.certificate(),s.payloadGeneration());
        }
        void forget(long island){kept.remove(island);}
        void clear(){kept.clear();}
    }
    /** Interval {@code r} padded onto the axis {@code map} of {@code width} entries, ending on {@code graph}, its own graph padded. */
    private static PassiveIntervalSolver.Result paddedResult(PassiveIntervalSolver.Result r,PassiveNetwork graph,int[] map,int width) {
        var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>(r.boundaries().size());for(var b:r.boundaries())boundaries.add(boundary(b,map,width));
        var transfers=new ArrayList<PipeTransfer>(r.pipeTransfers().size());for(var t:r.pipeTransfers())transfers.add(new PipeTransfer(t.pipeId(),stream(t.forward(),map,width),stream(t.reverse(),map,width)));
        return new PassiveIntervalSolver.Result(graph,r.advancedSeconds(),r.averageMassFlows(),r.acceptedSubsteps(),r.rejectedSubsteps(),r.pumpWorkJoule(),boundaries,
                r.rejectionReasons(),r.endpointModes(),r.endpointHeads(),r.endpointFlows(),transfers,r.observations(),r.towers(),tagBoundaries(r.tagBoundaries(),map,width));
    }
}
