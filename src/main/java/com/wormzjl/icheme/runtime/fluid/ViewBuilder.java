package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.*;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import java.util.*;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.ViewIndex;

/**
 * The views and status lines the presentation host reads, for {@link FluidWorldAuthority} (code base review R8): a
 * device's {@link FluidView} from its island as presented, with its status line (its local faults, a device in
 * no island, a mover's refusal, a line's junctions) and its groups (the drive, the pump, the still's page), over one
 * index per presented island per bucket. Every read is of committed or cached state: queued events are not applied, a
 * certified island is previewed, never materialised, and nothing solves.
 */
final class ViewBuilder {
    private final FluidWorldAuthority authority;
    ViewBuilder(FluidWorldAuthority authority){this.authority=authority;}
    /**
     * A casing's or a steam turbine's Drive group (W7, owner decision D31, option A): its train's driver (a turbine is its
     * own), its status and speed, the casing's share and shaft power; {@code NO DRIVER} for a casing with none, where it
     * stands closed; null for a device with no shaft unit. A read of what the trains last decided.
     */
    private FluidView.Drive drive(long id){
        var own=authority.shafts.unitOfDevice(id);if(own==null)return null;
        var mine=authority.shafts.view(own.id());double share=mine==null?0:Math.max(0,mine.share()),power=mine==null?0:mine.shaftPower();
        var driver=own.kind().driver()?own:authority.shafts.driverOf(id);
        if(driver==null)return new FluidView.Drive("",0,0,"NO DRIVER",0,false,0,power);
        var v=authority.shafts.view(driver.id());String status=v==null?"":v.status();if(status.length()>256)status=status.substring(0,256);
        return new FluidView.Drive(authority.shafts.kindOf(driver.id()).name(),driver.ratedPower(),driver.poles(),status,v==null?0:v.speed(),
                false,share,power,driver==own?control(own):null);
    }
    /**
     * A steam turbine's, a gas turbine's or a combustion engine's own settings for its device page (owner 2026-12-12 and
     * 2026-12-21: its switch, its mode and its set point stand on the page its right-click opens), or null for another part:
     * the unit's own settings and, for a fuelled set, its last fired supply and the supply full fuel needs, as the machine page
     * reads them (a read of cached data).
     */
    private FluidView.DriverControl control(ShaftUnit u){
        boolean turbine=u.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE;
        if(!(turbine||u.kind().primeMover())||!(u.designSpeed()>0))return null;
        var s=u.settings();
        if(turbine)return new FluidView.DriverControl(s.running(),s.mode().name(),s.setPoint(),s.powerLimit(),u.designSpeed(),null,null);
        var movers=authority.shafts.primeMovers();var fuel=movers==null?null:movers.view(u.id());
        double required=fuel!=null?fuel.required():Double.NaN;
        if(!(required>0)){var model=u.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE?com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE:com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE;
            var m=com.wormzjl.icheme.science.machine.PrimeMover.ofRating(model,u.ratedPower());if(m==null)return null;required=m.required();}
        Double supply=fuel!=null&&Double.isFinite(fuel.supply())&&fuel.supply()>=0?fuel.supply():null;
        return new FluidView.DriverControl(s.running(),s.mode().name(),s.setPoint(),s.powerLimit(),u.designSpeed(),supply,required);
    }
    /**
     * A pump's readings (W10d, owner decision D37): its suction as its last committed slice read it and its health (W10b),
     * a constructed centrifugal pump's design for its curve; null for a device that is no pump. A read of what the engine
     * last committed: no solve.
     */
    private FluidView.Pump pump(long id,WorldTopologyLedger.Registration registration){
        if(!MachineHealth.pump(registration))return null;var h=authority.health.health(id);if(h==null)return null;
        var s=authority.health.suction(id);
        var curve=registration.device().control() instanceof FlowControl.Machine machine&&machine.law() instanceof com.wormzjl.icheme.science.machine.CentrifugalPump law
                ?new FluidView.Curve(law.ratedFlow(),law.ratedHead(),law.efficiency(),law.ratedSpeed()):null;
        // Its life in play time: the health left over the wear rate per process second, over the factor (W5).
        double rate=authority.health.rate(id),life=h>0&&rate>0?h/rate/authority.model.time().factor():Double.NaN;
        return new FluidView.Pump(finite(s.available()),finite(s.required()),finite(s.gas()),Math.clamp(h,0,1),curve,finite(life));
    }
    private static Double finite(double value){return Double.isFinite(value)?value:null;}
    /** Whether a device's node shows its stock's contents: a vessel, a generator, and a junction (a pipe's, a filter's, a heat side's). */
    static boolean contentsNode(TopologyCompiler.Kind kind,PassiveNetwork.Reservoir node){
        return kind==TopologyCompiler.Kind.RESERVOIR||kind==TopologyCompiler.Kind.GENERATOR||node.junction();
    }
    /**
     * Batch still {@code pot}'s page (W6), a read: the engine's cached view, the player's settings, what a data-network
     * controller holds instead (wherever its plan is in force, whatever its value; brief 17), and a solid
     * still's fuel slot as its pot's cell holds it. Null for no still or none in the engine yet.
     */
    private FluidView.Still stillView(long pot) {
        var u=authority.topology.still(pot);var v=authority.stills.view(pot);if(u==null||v==null)return null;
        boolean column=u.condenser()&&u.stages()>0;
        // A controller's plan in force, whatever its value (control system brief 17): its line stands while the plan does.
        double firing=authority.stills.plannedFiring(pot),reflux=authority.stills.plannedReflux(pot);
        Double heldFiring=Double.isFinite(firing)?Math.clamp(firing,0,1):null;
        boolean heldValve=column&&!Double.isNaN(reflux);
        boolean heldClosed=heldValve&&reflux==Double.POSITIVE_INFINITY;
        Double heldReflux=heldValve&&!heldClosed&&reflux>=0?reflux:null;
        String fuel="";int count=0;double energy=0;
        if(u.heater()==BatchStill.Heater.SOLID) {
            var stack=stillFuel(pot);
            if(!stack.isEmpty())fuel=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            count=fuelItems(pot);energy=fuelStock(pot);
        }
        double effective=v.reflux();
        var alarms=v.alarms().stream().map(a->a.text).toList();
        return new FluidView.Still(u.heater().name(),u.stages(),u.condenser(),u.design().rating(),u.firing(),u.closedValve()?StillUnit.DEFAULT_REFLUX:u.reflux(),u.closedValve(),
                heldFiring,heldReflux,heldClosed,
                positive(v.potTemperature()),positive(v.headTemperature()),Math.max(0,finiteOr(v.level())),Math.max(0,finiteOr(v.filled())),Math.max(0,finiteOr(v.heat())),
                Math.max(0,finiteOr(v.distillateFlow())),Math.max(0,finiteOr(v.ventFlow())),Math.clamp(finiteOr(v.condensed()),0,1),
                column&&Double.isFinite(effective)&&effective>=0?effective:null,v.status().name(),alarms,fuel,count,Math.max(0,finiteOr(energy)),Math.max(0,finiteOr(u.burning())));
    }
    /** A temperature, K, or null where unknown (NaN before the first slice or column answer). */
    private static Double positive(double value){return Double.isFinite(value)&&value>0?value:null;}
    private static double finiteOr(double value){return Double.isFinite(value)?value:0;}
    /** A solid fire's next fuel: the first of its fuel slots that holds an item (D7), else none. */
    /** The items in a solid fire's three fuel slots (none for a unit with no slots). */
    private int fuelItems(long pot) {
        var slot = authority.stillFuel(pot);
        int items = 0;
        if (slot != null) for (int i = 0; i < ItemSlots.FUEL; i++) items += slot.getStackInSlot(i).getCount();
        return items;
    }
    /** The heat of the items in a solid fire's three fuel slots, J ({@link EquipmentShellBlockEntity#fuelEnergy} an item). */
    private double fuelStock(long pot) {
        var slot = authority.stillFuel(pot);
        double heat = 0;
        if (slot != null) for (int i = 0; i < ItemSlots.FUEL; i++) {
            var stack = slot.getStackInSlot(i);
            if (!stack.isEmpty()) heat += stack.getCount() * EquipmentShellBlockEntity.fuelEnergy(stack);
        }
        return heat;
    }
    private net.minecraft.world.item.ItemStack stillFuel(long pot) {
        var slot = authority.stillFuel(pot);
        if (slot != null) for (int i = 0; i < ItemSlots.FUEL; i++) if (!slot.getStackInSlot(i).isEmpty()) return slot.getStackInSlot(i);
        return net.minecraft.world.item.ItemStack.EMPTY;
    }
    /**
     * The stream pipe {@code id} carries: a junction its own node, another pipe the observation its gauge reads (the donor's
     * temperature, the pressure at the block). A still pipe keeps the last flowing temperature seen, or, with none, what lies
     * in it at rest, both marked still. Null where the pipe has no observation yet.
     */
    private @org.jetbrains.annotations.Nullable FluidView.Reading lineReading(long id,FluidView view) {
        // Fluid passed: a net flow, or a reversal that may balance to none (the connections' rates are net, D11).
        boolean moving=view.pipeInfo().changedDirection()||view.pipeInfo().connections().stream().anyMatch(c->c.massRateKgPerSecond()>0);
        FluidView.Reading now;
        if(view.state()!=null)now=new FluidView.Reading(view.state().temperature(),view.state().pressure(),moving);
        else {
            var reading=authority.instrumentPipeReading(id);
            if(reading==null||!(reading.temperature()>0)||!Double.isFinite(reading.pressure()))return authority.lastLines.get(id)==null?null:authority.lastLines.get(id).still();
            now=new FluidView.Reading(reading.temperature(),reading.pressure(),reading.flowing());
        }
        if(now.flowing()){authority.lastLines.put(id,now);return now;}
        var last=authority.lastLines.get(id);
        return last==null?now:new FluidView.Reading(last.temperature(),now.pressure(),false);
    }
    /** A device's view, as a presentation read: queued events are not applied (they apply on the engine's tick), and a
     * certified island is previewed at now, never materialised, booked or woken by it (code base review R5). */
    /** A device in no island: the column that holds it and runs it (C7, plan section 13), or why it has none. */
    /** Held devices and the contacts of held pipes, derived again when the registry's facts change. */
    private Map<Long,List<Long>> heldBeside=Map.of();
    private long heldBesideVersion=-1;
    /**
     * The status clause for the held device itself or pipes that would meet it. The client's screen translates it.
     */
    private String heldClause(long id) {
        if(heldBesideVersion!=authority.topology.version()) {
            heldBesideVersion=authority.topology.version();var held=new ArrayList<WorldTopologyLedger.Registration>();
            for(var r:authority.topology.active().values())if(r.device().held())held.add(r);
            held.sort(Comparator.comparingLong(r->r.device().id()));
            heldBeside=authority.registry.heldBeside(held);
        }
        var near=heldBeside.getOrDefault(id,List.of());if(near.isEmpty())return "";
        var first=authority.topology.active().get(near.getFirst());if(first==null)return "";
        var p=first.device().position();
        return FluidWorldAuthority.HELD_DEVICE+p.x()+", "+p.y()+", "+p.z()+(near.size()>1?" (and "+(near.size()-1)+" more)":"")+" / ";
    }
    private String islandless(PhysicalFluidTopology.Device d,long id){
        var u=d.suspendedBy()==0?null:authority.topology.column(d.suspendedBy());
        if(u!=null)return "COLUMN: part of the column at "+u.master().x()+", "+u.master().y()+", "+u.master().z()+", running";
        return !authority.topology.active().containsKey(id)?"WAITING: topology event":Objects.requireNonNullElse(authority.registry.diagnostic(id),"NO FLOW: no hydraulic boundary");
    }

    /** Only the shared solve state applies to every member. Detailed diagnostics belong to the island snapshot. */
    static String deviceSolveStatus(String islandStatus) {
        if (islandStatus.equals(FluidPropertyReloadGuard.HOLD)) return islandStatus;
        if (islandStatus.startsWith("STEADY: no flow")) return "STEADY: no flow";
        if (islandStatus.startsWith("STEADY:")) return "STEADY";
        if (islandStatus.startsWith("HELD")) return "HELD";
        if (islandStatus.startsWith("WAITING:")) return "WAITING";
        if (islandStatus.startsWith("REVALIDATING:")) return "REVALIDATING";
        int notice = islandStatus.indexOf(';');
        return notice < 0 ? islandStatus : islandStatus.substring(0, notice);
    }

    static String withVesselReleases(String status, FluidView.Tank tank) {
        String releases = TankOutlets.releaseLine(tank.ventKgPerSecond(), tank.spillKgPerSecond());
        return releases.isEmpty() ? status : status + " / " + releases;
    }
    /** The bucket the indexes belong to (its island cache, by identity), and the indexes. */
    private Map<Long,IslandCoordinator.Snapshot> indexedFor;
    private final Map<Long,ViewIndex> viewIndexes=new HashMap<>();
    /** Island {@code island} as {@code islands} presents it, with its index: built once per bucket (code base review R2). */
    private ViewIndex index(long island,Map<Long,IslandCoordinator.Snapshot> islands) {
        var snapshot=islands.computeIfAbsent(island,authority::presentation);
        if(indexedFor!=islands){indexedFor=islands;viewIndexes.clear();}
        var index=viewIndexes.get(island);
        if(index==null||index.snapshot!=snapshot){index=new ViewIndex(snapshot);viewIndexes.put(island,index);}
        return index;
    }
    /** The other coil can belong to another island with a different committed interval. */
    private FluidView.Coil partnerCoil(long id, Map<Long,IslandCoordinator.Snapshot> islands) {
        Long owner = authority.registry.owner(id);
        if (owner == null) return null;
        var ix = index(owner, islands);
        long pipeId = PhysicalFluidTopology.sideIdentity(id);
        var edge = ix.pipes.get(pipeId);
        if (edge == null) return null;
        var law = ix.snapshot.graph().pipes().get(edge).heat();
        double seconds = ix.snapshot.lastResult().map(PassiveIntervalSolver.Result::advancedSeconds).orElse(0.0);
        Double dutyLimit = law instanceof FiredCoil coil ? coil.duty() : null;
        Double deposit = authority.integrity.kindOf(id) == Integrity.Kind.HEAT_SIDE ? authority.integrity.fouling(id) : null;
        var registration = authority.registrations().get(id);
        return new FluidView.Coil(seconds > 0 ? ix.heat(pipeId) / seconds : 0, dutyLimit, deposit,
                registration == null ? null : wall(id, registration));
    }

    /**
     * The liquid-like weight of what device {@code id} shows, on the server's own state of the island {@code islands} presents
     * ({@link DenseReadings}): a node's contents, else the stream its pipes moved over the last interval (each side from the
     * node it left; a junction's own contents). NaN where that is not one dense fluid, or where the device is in no island.
     * It reads the island's presented snapshot on the island's own list, which {@link #view} pads onto the world's: the weight
     * is the one fluid's root's (its traits carry over the padding) and does not depend on the list. A scan of the snapshot,
     * outside the bucket's index cache: no solve, no remapping.
     */
    double denseWeight(long id) {
        var registration=authority.registrations().get(id);Long owner=authority.registry.owner(id);if(registration==null||owner==null)return Double.NaN;
        var snapshot=authority.runtime.coordinator().presentation(owner);var graph=snapshot.graph();
        int at=-1;for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id){at=i;break;}
        if(at>=0&&(registration.device().kind()!=TopologyCompiler.Kind.PIPE||graph.reservoirs().get(at).junction()))return DenseReadings.weight(graph,at);
        var result=snapshot.lastResult().orElse(null);if(result==null)return Double.NaN;
        double[] sums=new double[3];
        for(var mapping:authority.registry.pipeViews(id))for(var pipe:graph.pipes()){if(pipe.id()!=mapping.pipeId())continue;
            for(var t:result.pipeTransfers())if(t.pipeId()==pipe.id())DenseReadings.add(graph,pipe,t,sums);
            break;}
        return DenseReadings.moved(sums);
    }
    /**
     * Vessel {@code id}'s contents and geometry for a level loop: the state and the tank's geometry that {@link #view} gives
     * on a fresh island cache, read from the same presented snapshot, the same node (the last of the id's, as the index keeps)
     * and the same rules (no state for an empty node or a filter, no tank but on a vessel's node). Null where that view has
     * no tank; a vessel that holds nothing has no state and reads 0, as its sensor does. No index, no status, no outlets, and no view counted.
     */
    @org.jetbrains.annotations.Nullable LevelRead levelRead(long id) {
        var registration=authority.registrations().get(id);if(registration==null||registration.device().kind()!=TopologyCompiler.Kind.RESERVOIR||registration.device().filter())return null;
        Long owner=authority.registry.owner(id);
        // A desalter unit's vessel is no node: its contents as its last cycle's table states them (DesalterOperation.shown).
        if(owner==null&&authority.topology.desalter(id)!=null){var shown=authority.desalters.operation().shown(id,registration.spec().geometry().capacity());
            return shown==null?null:new LevelRead(shown.state(),registration.spec().geometry());}
        if(owner==null&&StorageCut.cut(registration)){var shown=authority.storages.operation().shown(id,registration.spec().geometry().capacity());
            return shown==null?null:new LevelRead(shown.state(),registration.spec().geometry());}
        if(owner==null)return null;
        var reservoirs=authority.presentation(owner).graph().reservoirs();
        int at=-1;for(int i=reservoirs.size()-1;i>=0;i--)if(reservoirs.get(i).id()==id){at=i;break;}
        if(at<0)return null;var node=reservoirs.get(at);if(node.empty())return new LevelRead(null,node.inventory().geometry());
        return new LevelRead(FluidView.State.from(node.state(),node.kind()==PassiveNetwork.NodeKind.RESERVOIR?node.inventory().volume():node.state().volume()),node.inventory().geometry());
    }
    /** Heat readings reuse the same bucket indexes for both coil entry points and the fuel receiver. */
    private FluidView heatReadings(FluidView view, long id, HeatUnit heat, HeatLaw law,
                                   Map<Long,IslandCoordinator.Snapshot> islands) {
        if (heat == null) return view;
        if(heat.burners()) {
            if (view.heat() == null) {
                // Even if this coil has no graph yet, the partner and receiver can have published readings.
                var control = heat.control();
                view = view.withHeat(new FluidView.Heat(heat.unit().name(), heat.side().name(), heat.partner()!=0,
                        control.target(), 0, null, null, control.share(), control.target(), null, null));
            }
            long b=authority.burners.burnersOf(heat.side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT?id:heat.partner());
            var fired=b==0?null:authority.burners.view(b);
            if(fired!=null) {
                var alarms=fired.alarms().stream().map(a->a.text).toList();
                view=view.withHeat(view.heat().withFuel(new FluidView.Fuel(fired.fuelFlow(),fired.heatingValue(),fired.fired(),fired.asked(),fired.fanDraw(),alarms,bufferPressure(b,islands))));
                var fans=authority.electric.power(b);if(fans!=null)view=view.withPower(fans);
                for(var a:alarms)if(!view.status().contains(a))view=view.withStatus(view.status()+" / "+a);
            }
        }
        if(view.heat()==null&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER)
            view=view.withHeat(new FluidView.Heat(heat.unit().name(),heat.side().name(),heat.partner()!=0,0,0,null,null,null,null,null,null));
        if(view.heat()!=null) {
            var source=authority.heatSource(islands);
            view=view.withHeat(HeatPresentation.complete(view.heat(),id,heat,law,source));
            // A heat side's fouling deposit (batch 2026-11-16-fouling-corrosion, WP5): its Rf.
            if(authority.integrity.kindOf(id)==Integrity.Kind.HEAT_SIDE)view=view.withHeat(view.heat().withFouling(authority.integrity.fouling(id)));
            // The unit's UA (decision D16 of the same batch) as its side's last plan read it; a kettle's pool page, which plans
            // none of its own, reads its tube side's from that side's island. Cached readings only: nothing is computed here.
            var conductance=conductance(law);
            if(heat.pool()&&heat.partner()!=0) {
                var tubes=source.island(heat.partner());long tube=PhysicalFluidTopology.sideIdentity(heat.partner());
                if(tubes!=null)for(var p:tubes.graph().pipes())if(p.id()==tube)conductance=conductance(p.heat());
            }
            if(conductance!=null)view=view.withHeat(view.heat().withConductance(conductance.ua(),conductance.clean()));
            if (heat.burners() && heat.partner() != 0) view = view.withHeat(view.heat().withPartnerCoil(partnerCoil(heat.partner(), islands)));
        }
        return view;
    }

    private Double bufferPressure(long burner, Map<Long,IslandCoordinator.Snapshot> islands) {
        var registration = authority.registrations().get(burner);
        Long owner = authority.registry.owner(burner);
        if (registration == null || !registration.device().bufferedBurner() || owner == null) return null;
        var ix = index(owner, islands);
        Integer at = ix.nodes.get(burner);
        if (at == null) return null;
        var receiver = ix.snapshot.graph().reservoirs().get(at);
        return receiver.empty() ? 0.0 : receiver.state().pressure();
    }

    FluidView view(long id,Map<Long,IslandCoordinator.Snapshot> islands) {
        FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.viewBuilds);var registration=authority.registrations().get(id);if(registration==null)return new FluidView(id,0,0,authority.topology.onlineTick(),"REMOVED",null,0,List.of());
        Long owner=authority.registry.owner(id);
        if(owner==null&&authority.topology.desalter(id)!=null)return unitView(id,registration,islands);
        if(owner==null&&BoilerCut.cut(registration))return boilerView(id,registration,islands);
        if(owner==null&&ReactorCut.cut(registration))return reactorView(id,registration,islands);
        if(owner==null&&PurifierCut.cut(registration))return purifierView(id,registration,islands);
        if(owner==null&&StorageCut.cut(registration))return storageView(id,registration,islands);
        if (owner == null) {
            var view = new FluidView(id,registration.revision(),0,authority.topology.onlineTick(),heldClause(id)+islandless(registration.device(),id),null,0,List.of());
            var drive=drive(id);
            if(drive!=null)view=view.withDrive(drive);
            var heat = registration.device().heat();
            if (heat != null && (heat.burners() || heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER)) {
                view = heatReadings(view, id, heat, null, islands);
                var integrity = wall(id, registration);
                if (integrity != null) view = view.withIntegrity(integrity, null);
            }
            return withBoundaryNozzles(view, registration.device(), islands);
        }
        var ix=index(owner,islands);var snapshot=ix.snapshot;FluidView.State state=null;int nodeIndex=-1;boolean empty=false;
        Integer at=ix.nodes.get(id);
        if(at!=null){nodeIndex=at;var node=snapshot.graph().reservoirs().get(at);empty=node.empty();if(!empty)state=FluidView.State.from(node.state(),node.kind()==PassiveNetwork.NodeKind.RESERVOIR?node.inventory().volume():node.state().volume());}
        InlineFilter filter=null;if(registration.device().filter()){state=null;Integer p=ix.pipes.get(PhysicalFluidTopology.filterIdentity(id));if(p!=null)filter=snapshot.graph().pipes().get(p).filter();}
        var mappings=registration.device().actuator()?PipePresentation.actuatorMappings(registration.device(),snapshot.graph()):authority.registry.pipeViews(id);
        var history=new ArrayList<PipeTransfer>();double flow=0;Double devicePressureChange=null;String status=deviceSolveStatus(snapshot.status());
        FluidView.Reading dischargeReading=null;
        PassiveNetwork.Pipe pumpRun=null;
        // Decision D54: a placed tank holds nothing until something fills it.
        if(empty)status="EMPTY: holds nothing / "+status;
        if(snapshot.lastResult().isPresent()) {
            var result=snapshot.lastResult().orElseThrow();var q=result.averageMassFlows();
            for(int i:ix.incident(nodeIndex)){var pipe=snapshot.graph().pipes().get(i);if(pipe.first()==nodeIndex)flow+=q[i];if(pipe.second()==nodeIndex)flow-=q[i];}
            for(var mapping:mappings){var values=ix.transfers.get(mapping.pipeId());if(values!=null)history.addAll(values);}
            if(!history.isEmpty())flow=(history.getFirst().forward().massKg()-history.getFirst().reverse().massKg())/result.advancedSeconds();
            if(registration.device().actuator())for(int i:ix.incident(nodeIndex)){var pipe=snapshot.graph().pipes().get(i);if(pipe.first()==nodeIndex&&!(pipe.control() instanceof FlowControl.Passive)){flow=q[i];devicePressureChange=result.endpointHeads()[i];var mode=result.endpointModes().get(i);
                if(pipe.control() instanceof FlowControl.Valve&&ix.dependent().get(i))status+=" / CONTROL_CONFLICT: dependent control constraints; holding last accepted opening";
                else if(pipe.control() instanceof FlowControl.Valve&&ix.standing().get(i)&&result.endpointModes().get(i)!=FlowControl.Mode.VALVE_REGULATING)status+=" / STANDING_OPEN: a lower flow target on this line regulates";
                // A control valve's trim (batch 2026-11-16-fouling-corrosion): ERODED TRIM, or TRIM FAILED while it stands open.
                if(pipe.control() instanceof FlowControl.ControlValve){var trim=authority.health.trimStatus(id);if(!trim.isEmpty())status+=" / "+trim;}
                if(pipe.control() instanceof FlowControl.Mover mover) {
                    if (mover.liquid()) pumpRun=pipe;
                    var observed=ix.observation(pipe.id());
                    if (observed!=null) {
                        // Before a shut check valve the head is the valve's, not the machine's (PipeObservation.onItsMover).
                        if (observed.shutEnd()==1) devicePressureChange=observed.firstPressure()-snapshot.graph().reservoirs().get(pipe.first()).state().pressure();
                        // Built movers start the hydraulic run at their suction cell. Read at the physical outlet's datum.
                        double pressure=observed.firstPressure();
                        for (var port:registration.device().ports()) {
                            if(port.role()!=PhysicalFluidTopology.ConnectionRole.DISCHARGE)continue;
                            pressure=observed.pressure(0,port.cell().y());
                            break;
                        }
                        if(pressure>0&&Double.isFinite(pressure)&&observed.temperature()>0&&Double.isFinite(observed.temperature()))
                            dischargeReading=new FluidView.Reading(observed.temperature(),pressure,observed.flowing());
                    }
                    String inlet=mode==FlowControl.Mode.INLET_WRONG_PHASE?inletReason(snapshot.graph(),i,result.advancedSeconds()):"";
                    // The share of its set flow a set-flow mover moved, on its suction's density; a machine has no set flow.
                    var drawn=snapshot.graph().reservoirs().get(pipe.first());
                    double delivered=mover instanceof FlowControl.Machine||drawn.empty()||!(mover.targetVolumeFlow()>0)?Double.NaN
                            :q[i]/(drawn.state().mass()/drawn.state().volume())/mover.targetVolumeFlow();
                    if(mover.liquid())status=PipePresentation.pumpStatus(status,mover,mode,inlet,delivered);
                    if(!mover.liquid()){status+=" / "+mode;if(!inlet.isEmpty())status+=" / "+inlet;var shortfall=PipePresentation.shortfall(mover,mode,delivered);if(!shortfall.isEmpty())status+=" / "+shortfall;}
                    status=FluidWorldAuthority.withHealth(status,mover,authority.health.status(id),Integrity.constructed(registration));
                    // The limit the mover's law holds: a set-flow pump's setting is the rise for water and scales with its
                    // supply's density, the stream its supply walk ends at (owner decision D11, A2); a compressor's is the ratio over
                    // the suction pressure; a machine's reads the suction stream it draws (decision D4).
                    if(!snapshot.graph().reservoirs().get(pipe.first()).empty()&&mode!=FlowControl.Mode.INLET_WRONG_PHASE&&mode!=FlowControl.Mode.PUMP_SUCTION_LIMIT) {var suction=snapshot.graph().reservoirs().get(pipe.first()).state();
                        double density=mover instanceof FlowControl.Pump?InletPhase.density(authority.model,NetworkReduction.reopened(snapshot.graph()),i,mover.targetVolumeFlow(),result.advancedSeconds()):suction.mass()/suction.volume();
                        double limit=mover.riseLimit(density,suction.pressure(),authority.model.pumpReferenceDensity(),com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.suctionKappa(authority.model,mover,suction));
                        status+=String.format(java.util.Locale.ROOT,mover.liquid()?" (limit %.0f Pa on this fluid)":" (limit %.0f Pa at this suction)",limit);}
                }else{status+=" / "+mode;
                    // A steam turbine's health word (N4): WET EXHAUST, or FAILED first.
                    if(pipe.control() instanceof FlowControl.Turbine)status=FluidWorldAuthority.withHealth(status,pipe.control(),authority.health.status(id),Integrity.constructed(registration));}}}
        }
        // A generator or a void in several islands (owner decision D17) reads the status of its owner (the lowest island) and
        // the net flow of all of them.
        if(registration.device().fixed())for(long other:authority.registry.islands(id))if(other!=owner) {
            var sharedIndex=index(other,islands);var shared=sharedIndex.snapshot;if(shared.lastResult().isEmpty())continue;var q=shared.lastResult().orElseThrow().averageMassFlows();
            Integer found=sharedIndex.nodes.get(id);int index=found==null?-1:found;
            for(int i:sharedIndex.incident(index)){var pipe=shared.graph().pipes().get(i);if(pipe.first()==index)flow+=q[i];if(pipe.second()==index)flow-=q[i];}
        }
        // A filter's and a heat side's own pipe (batch 2026-10-27-heat-exchanger-design): the drop across the cake or the passage.
        long own=filter!=null?PhysicalFluidTopology.filterIdentity(id):registration.device().kind()==TopologyCompiler.Kind.HEAT_SIDE?PhysicalFluidTopology.sideIdentity(id):0;
        Integer ownAt=own==0?null:ix.pipes.get(own);var ownPipe=ownAt==null?null:snapshot.graph().pipes().get(ownAt);
        if(ownPipe!=null)devicePressureChange=snapshot.graph().reservoirs().get(ownPipe.first()).state().pressure()-snapshot.graph().reservoirs().get(ownPipe.second()).state().pressure();
        // A fired heater's radiant coil firing at its maximum short of what it should do (batch 2026-10-27-heat-exchanger-design,
        // owner Q11): it names its outlet's shortfall from the set point. The convection coil takes the flue gas as it comes (F1).
        if(ownPipe!=null&&ownPipe.heat() instanceof com.wormzjl.icheme.science.fluid.network.FiredCoil coil&&coil.firing()>0&&coil.firing()<1) {
            double shortfall=coil.setTemperature()-snapshot.graph().reservoirs().get(ownPipe.second()).state().temperature();
            status=(shortfall>0?String.format(java.util.Locale.ROOT,"DUTY INSUFFICIENT: outlet %.1f K below the set point / ",shortfall):"")+status;
        }
        // A side's controller short of its target (W4, plan section 6): its actuator at an end, or held back by its low limit.
        if(ownPipe!=null)status=FluidWorldAuthority.controlStatus(ownPipe.heat(),registration.device().heat())+status;
        // A side's lines (W8): whether its control works the real valves.
        if(registration.device().heat()!=null)status=authority.linesStatus(id,registration.device().heat())+status;
        if(filter!=null&&filter.clogged())status="filter clogged / "+status;
        var closures=snapshot.lastResult().map(PassiveIntervalSolver.Result::rejectionReasons).orElse(Map.of());
        for(var mapping:mappings){Integer p=ix.pipes.get(mapping.pipeId());if(p==null)continue;var pipe=snapshot.graph().pipes().get(p);if(pipe.blockedDirections()!=0&&pipe.filter()==null)status=FluidWorldAuthority.solidClosure(mapping.pipeId(),closures)+" / "+status;}
        // The vessel's and the device's clauses ({@link #clauses}).
        status=clauses(id,registration,status,"");
        var active=authority.topology.active().get(id);
        var routes=new ArrayList<FluidView.PipeRoute>();
        for(var historyEntry:history){Integer p=ix.pipes.get(historyEntry.pipeId());if(p==null)continue;var pipe=snapshot.graph().pipes().get(p);
            routes.add(new FluidView.PipeRoute(pipe.id(),nodeLabel(snapshot.graph().reservoirs().get(pipe.first()).id()),nodeLabel(snapshot.graph().reservoirs().get(pipe.second()).id())));
        }
        double seconds=snapshot.lastResult().map(PassiveIntervalSolver.Result::advancedSeconds).orElse(0.0);
        var view=new FluidView(id,registration.revision(),snapshot.clock().committedTick(),authority.topology.onlineTick(),status,state,flow,history,devicePressureChange,
                seconds,routes,filter);
        var installed = active == null ? registration.device() : active.device();
        if (registration.device().hydraulicKind() == TopologyCompiler.Kind.PUMP
                && installed.control() instanceof FlowControl.Mover mover && mover.liquid())
            view=view.withBoundaryNozzles(pumpNozzles(installed,ix,pumpRun,state,dischargeReading));
        if(registration.device().kind()==TopologyCompiler.Kind.RESERVOIR&&nodeIndex>=0) {
            var result=snapshot.lastResult().orElse(null);
            var contacts=authority.registry.tankContacts(id);
            var tank=TankOutlets.tank(authority.model,snapshot.graph(),nodeIndex,result);
            if(active!=null) {
                var device=active.device();
                // Each stream's contents by the engine's donor rule (the contents display): the committed stock and the accepted stream, no flash.
                tank=tank.withNozzles(TankOutlets.nozzles(device,nodeIndex,ix,contacts,contact->authority.registry.nozzleAttached(device,contact),
                        authority.contentsAxis,authority.componentNames));
            }
            view=view.withOutlets(TankOutlets.of(authority.model,snapshot.graph(),nodeIndex,result,PhysicalFluidTopology.faces(contacts)))
                    .withTank(tank).withStatus(withVesselReleases(status,tank));
        }
        // What the stock holds (WP9 P1, P4): a vessel's committed stock; a generator's fixed node, its contents per mole on the
        // state its spec was flashed to at its set temperature and pressure (what it sends out). The node's own state: no flash here.
        // A pipe's, a filter's or a heat side's junction too: the tags pass a junction at its own stock's share per carrier, so its
        // stock's are what it passes. Each with its carriers' own tags (the composition's hover and copy). A sink or a port has none.
        if(nodeIndex>=0&&contentsNode(registration.device().kind(),snapshot.graph().reservoirs().get(nodeIndex)))
            view=view.withContents(TankOutlets.contents(authority.contentsAxis,snapshot.graph().reservoirs().get(nodeIndex),authority.componentNames));
        if(registration.device().kind()==TopologyCompiler.Kind.PIPE||registration.device().filter()||registration.device().actuator()||registration.device().kind()==TopologyCompiler.Kind.HEAT_SIDE)
            view=view.withPipeInfo(PipePresentation.withBulkSpeed(
                PipePresentation.inspect(registration.device(),snapshot.graph(),mappings,history,seconds,authority.componentNames.size()),
                authority.runtime.coordinator().bulkVolumeRates(owner),registration.device().geometry().area()));
        if(registration.spec().tower()!=null) {
            var rates=snapshot.lastResult().map(result->result.towers().get(id)).orElse(null);
            view=view.withTower(new FluidView.Tower(registration.spec().tower(),rates,towerWater(id,registration.spec())));
            if(rates!=null&&!rates.status().equals("RUNNING"))view=view.withStatus(view.status()+" / "+rates.status());
        }
        // A fan unit's power (W5, reading A68): NO POWER, the notice UNMETERED, or its electric draw and store.
        // W7 (reading A86): the draw and the store go to the Power group; NO POWER or UNMETERED stay on the display.
        var power=authority.electric.power(id);if(power!=null){view=view.withPower(power);if(!power.status().isEmpty())view=view.withStatus(view.status()+" / "+power.status());}
        // A casing's or turbine's driver (W7, option A's Drive group; it replaces W3's SHAFT clause, reading A43).
        var drive=drive(id);if(drive!=null)view=view.withDrive(drive);
        var pump=pump(id,registration);if(pump!=null)view=view.withPump(pump);
        // A heat side (batch 2026-10-27-heat-exchanger-design): its outlet junction's temperature, the heat its HEAT boundaries
        // booked over the interval, an air cooler's fans and an exchanger side's bypass as planned, a fired heater's burners,
        // set point and most heat.
        var heat=registration.device().heat();
        if(heat!=null&&ownPipe!=null) {
            var pipe=ownPipe;double joule=ix.heat(own);
            double share=heat.control().share(),outlet=snapshot.graph().reservoirs().get(pipe.second()).state().temperature();
            var coil=pipe.heat() instanceof com.wormzjl.icheme.science.fluid.network.FiredCoil fired?fired:null;
            if(heat.fans())share=seconds>0&&pipe.heat() instanceof AirCooled cooled?cooled.fans():0;
            Double bypass=pipe.heat() instanceof com.wormzjl.icheme.science.fluid.network.HeatSide side?side.bypass():null;
            view=view.withHeat(new FluidView.Heat(heat.unit().name(),heat.side().name(),heat.partner()!=0,outlet,seconds>0?joule/seconds:0,
                    heat.fans()?share:null,heat.fans()?com.wormzjl.icheme.science.equipment.HeatSides.fanPower(heat.area(),share):null,
                    heat.burners()?share:null,heat.burners()?heat.control().target():null,coil!=null?coil.duty():null,bypass));
            if (pipe.heat() instanceof com.wormzjl.icheme.science.fluid.network.ExhaustCoil gas && gas.directional()) {
                double duty=seconds>0?joule/seconds:0;
                view=view.withHeat(view.heat().withStackTemperature(com.wormzjl.icheme.science.fluid.network.ExhaustCoil.stack(gas.gasInlet(),gas.flue(),duty)));
                if (flow<0) view=view.withStatus(view.status()+" / REVERSE WATER FLOW");
            }
        }
        // A kettle's shell (W7): the heat its pool took over the interval, booked at its key, at the pool's temperature.
        if(heat!=null&&heat.pool()&&nodeIndex>=0) {
            long key=PhysicalFluidTopology.sideIdentity(id);double joule=ix.heat(key);
            view=view.withHeat(new FluidView.Heat(heat.unit().name(),heat.side().name(),true,snapshot.graph().reservoirs().get(nodeIndex).state().temperature(),seconds>0?joule/seconds:0,
                    null,null,null,null,null,null));
        }
        view=heatReadings(view,id,heat,ownPipe==null?null:ownPipe.heat(),islands);
        // A batch still's pot (batch 2026-11-09-batch-distiller, W3): its status and alarms on the status line, an electric one's power.
        if(registration.device().stillPot()) {
            var line=authority.stills.statusLine(id);if(!line.isEmpty()&&!view.status().contains(line))view=view.withStatus(view.status()+" / "+line);
            // W6: the still's page, its settings, what a controller holds and its fuel slot.
            var still=stillView(id);if(still!=null)view=view.withStill(still);
        }
        // A fluid converter's vessel (batch 2026-11-12-fluid-conversion, W5): its page; its status word and alarms on the status line.
        if(authority.converters.unit(id)!=null) {
            var c=authority.converterView(id,view);
            if(c!=null) {
                view=view.withConverter(c);
                var word=c.status().replace('_',' ');if(!word.isEmpty()&&!view.status().contains(word))view=view.withStatus(view.status()+" / "+word);
                for(var a:c.alarms())if(!view.status().contains(a))view=view.withStatus(view.status()+" / "+a);
            }
        }
        // A flare stack (batch 2026-11-09-flare-stack): its flow, heat, gas and status; its alarms on the status line.
        if(registration.device().flare()) {
            var f=authority.flares.view(id);
            if(f!=null) {
                view=view.withFlare(new FluidView.Flare(f.massFlow(),f.heat(),f.heatingValue(),f.flameTemperature(),f.limit(),f.rated(),registration.device().geometry().diameter(),f.status().name()));
                for(var a:f.alarms())if(!view.status().contains(a.text))view=view.withStatus(view.status()+" / "+a.text);
            }
        }
        // A chimney (batch 2026-11-10-chimney): its release, gas and status; its status line names the flow and the solids.
        if(registration.device().chimney()) {
            var c=authority.chimneys.view(id);
            if(c!=null) {
                view=view.withChimney(new FluidView.Chimney(c.massFlow(),c.solids(),c.temperature(),c.exitVelocity(),c.opacity(),c.draft(),registration.device().geometry().diameter(),c.status().name()));
                var line=c.line();if(!view.status().contains(line))view=view.withStatus(view.status()+" / "+line);
            }
        }
        // A pressure safety valve (batch 2026-11-11-gas-blanketing): what its run out of the guarded node relieved, and whether
        // that run is the open stub to the atmosphere.
        if(registration.spec().relief()>0) {
            double relieved=0;boolean open=true;var q=snapshot.lastResult().map(PassiveIntervalSolver.Result::averageMassFlows).orElse(null);
            for(int i:ix.incident(nodeIndex)){var pipe=snapshot.graph().pipes().get(i);
                if(pipe.control() instanceof FlowControl.PressureValve&&pipe.first()==nodeIndex){open=pipe.id()==PhysicalFluidTopology.reliefIdentity(id);if(q!=null)relieved=Math.max(0,q[i]);}}
            view=view.withRelief(new FluidView.Relief(relieved,open));
        }
        // A plain pipe's line reading (OWNER_TEST_REVIEW.md section 6): the stream it carries, as its gauge reads it.
        if(view.pipeInfo()!=null) {
            if(dischargeReading!=null) view=view.withPipeInfo(view.pipeInfo().withReading(dischargeReading));
            else if(registration.device().kind()==TopologyCompiler.Kind.PIPE&&!(registration.device().control() instanceof FlowControl.Mover))
                view=view.withPipeInfo(view.pipeInfo().withReading(lineReading(id,view)));
            // A check valve's mark; one that parts its line reads the upstream one, its own two lines beside it.
            if(CheckCut.fitted(active)){var c=authority.checks.shown(id);view=view.withPipeInfo(view.pipeInfo().withCheck(new FluidView.Check(active.device().unitBoundary(),c.kilograms(),c.passes(),c.settled())));}
        }
        if(registration.device().kind()==TopologyCompiler.Kind.VOID) {
            var sources=new ArrayList<IslandCoordinator.Snapshot>();
            for(long island:authority.registry.islands(id))sources.add(islands.computeIfAbsent(island,authority::presentation));
            // Independent boundary islands can have different intervals: combine rates, expressed as one second of transport.
            view=view.withPipeInfo(PipePresentation.boundaryInflow(id,sources,authority.componentNames.size()),1);
        }
        // The wall's Integrity group and a control valve's Trim (batch 2026-11-16-fouling-corrosion, WP4): reads of what the walls
        // and the machine health last booked. Their words are on the status line already (above, and the valve's trim clause).
        var integrity=wall(id,registration);var trim=trim(id,registration);
        if(integrity!=null||trim!=null)view=view.withIntegrity(integrity,trim);
        return withBoundaryNozzles(view, active == null ? registration.device() : active.device(), islands);
    }

    /**
     * Device {@code id}'s status clauses around {@code status}, in their order on the line: its water body or ground water, a
     * breach, a fouled wall, {@code unit} (a desalter unit's clause, {@link DesalterStatus#clause}; empty for none), the
     * wall's own words, a burning coke's, the compiler's, a configuration event's, an unbound inventory's and a held
     * device's.
     */
    private String clauses(long id,WorldTopologyLedger.Registration registration,String status,String unit) {
        // A vessel a blast or corrosion breached (batch 2026-11-15-pollution-system, WP6b) stands open until the Equipment
        // Constructor repairs it; a heat side so failed stands closed (batch 2026-11-16-fouling-corrosion, WP2). The wall's own
        // words (THIN WALL, WEEPING, LEAKING, WRECKED, and a heat side's FOULED, WP5) come first.
        String wall=authority.integrity.status(id);
        boolean heatSide=registration.device().kind()==TopologyCompiler.Kind.HEAT_SIDE;
        // A water intake with no water body (batch 2026-11-18-water-intake-outfall): its switch is off, its boundary closed.
        if(FluidWorldAuthority.waterIntake(registration)&&!registration.device().generatorEnabled())status=FluidWorldAuthority.NO_WATER_BODY+": the strainer touches no water body of "+WaterBody.WATER_BODY+" blocks / "+status;
        // Its column's ground water (batch 2026-11-18-ground-pollution, G5): named, never delivered.
        else{String ground=authority.groundWater(registration);if(!ground.isEmpty())status=ground+" / "+status;}
        if(registration.spec().breached()&&!heatSide)status="BREACHED: open to the air, repair with the Equipment Constructor / "+status;
        else if(registration.spec().breached()&&wall.isEmpty())status="LEAKING: tube leak / "+status;
        if(authority.integrity.fouled(id))status="FOULED / "+status;
        // A desalter's clause is said once: NO FIELD replaces the store's NO POWER (unitView).
        if(!unit.isEmpty())status=unit+" / "+status;
        if(!wall.isEmpty())status=wall+" / "+status;
        // CK-2b: a coked side that burns says so, with the coke left and the burn's notices.
        String decoking=authority.reactions.decokeStatus(id);
        if(!decoking.isEmpty())status=decoking+" / "+status;
        if(authority.registry.diagnostic(id)!=null)status=authority.registry.diagnostic(id)+" / "+status;
        var active=authority.topology.active().get(id);if(active==null||active.revision()!=registration.revision())status="WAITING: configuration event / "+status;
        if(authority.unboundBindings.contains(id))status="UNBOUND: saved inventory retained / "+status;
        return heldClause(id)+status;
    }

    /**
     * Desalter unit {@code id}'s view (batch 2026-11-26-desalter-unit, step 8). Its vessel is no island node, so the view
     * reads what the unit's last cycle left ({@link DesalterOperation#shown}, arithmetic on its table in force) and what its
     * port islands' last slices carried through each nozzle; cached data only, nothing solved. Its tick is its last cycle's,
     * its seconds a cycle's. The status is the unit's notices on RUNNING (WAITING before its first table), with the desalter's
     * clause (WP6 P4) and the vessel's; the store's NO POWER is said as NO FIELD.
     */
    private FluidView unitView(long id,WorldTopologyLedger.Registration registration,Map<Long,IslandCoordinator.Snapshot> islands) {
        var operation=authority.desalters.operation();
        var spec=registration.spec();var geometry=spec.geometry();double capacity=geometry.capacity();
        var shown=operation.shown(id,capacity);var reading=operation.reading(id);
        var state=shown==null?null:shown.state();
        String status=state==null?"WAITING: the unit's first table":"RUNNING";
        if(reading!=null)for(var notice:reading.notices())status=notice+" / "+status;
        var desalter=reading==null?null:DesalterStatus.readings(authority.electric.powered(id),reading.salt(),authority.contentsAxis);
        status=clauses(id,registration,status,DesalterStatus.clause(desalter));
        // Its nozzles and their lines: each nozzle's line ends at its port node, in its port island ({@link DesalterCut}).
        var device=registration.device();
        var nozzles=new ArrayList<FluidView.VesselNozzle>();var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=authority.model.molecularWeights();
        double head=state==null?0:TankOutlets.head(state,geometry,spec.levelHeight(),weights),flow=0;
        var seen=new HashMap<PassiveNetwork.PhasePort,Integer>();
        for(var port:device.ports()) {
            int index=seen.merge(port.port(),1,Integer::sum)-1;
            var contact=new PhysicalFluidTopology.Contact(port.cell(),port.face());
            var nozzle=DesalterCut.Nozzle.of(port.port(),index);
            long node=nozzle==null?0:DesalterCut.port(id,nozzle).id();
            Long island=nozzle==null?null:authority.registry.portOwner(node);
            FluidWorldAuthority.ViewIndex ix=island==null?null:index(island,islands);
            Integer at=ix==null?null:ix.nodes.get(node);
            PassiveNetwork.Pipe line=null;int end=-1;
            if(at!=null)for(int i:ix.incident(at)){line=ix.snapshot.graph().pipes().get(i);end=line.first()==at?0:1;break;}
            if(line==null){nozzles.add(TankOutlets.unavailable(contact,authority.registry.nozzleAttached(device,contact)));continue;}
            nozzles.add(TankOutlets.nozzleSample(contact,true,end==0?line.firstPort():line.secondPort(),at,ix,line,true,authority.contentsAxis,authority.componentNames));
            var outlet=TankOutlets.outlet(line,end,ix.snapshot.lastResult().orElse(null),weights,head,port.face());
            outlets.add(outlet);flow+=outlet.massFlow();
        }
        double seconds=authority.model.time().seconds(DesalterOperation.CYCLE_TICKS);
        var view=new FluidView(id,registration.revision(),shown==null?0:shown.tick(),authority.topology.onlineTick(),status,state,flow,List.of(),null,seconds,List.of(),null);
        Double top=state==null?null:state.pressure();
        var tank=new FluidView.Tank(spec.levelHeight(),spec.vented(),0,0,capacity,top,top==null?null:top+head,geometry,shown==null?null:shown.carried(),List.copyOf(nozzles),desalter).withHeld(authority.desalters.held(id,spec));
        view=view.withOutlets(List.copyOf(outlets)).withTank(tank).withStatus(withVesselReleases(status,tank));
        if(state!=null)view=view.withContents(TankOutlets.contents(authority.contentsAxis,state,shown.tags(),shown.pH(),authority.componentNames));
        var power=authority.electric.power(id);
        if(power!=null){view=view.withPower(power);if(!power.status().isEmpty()&&!(desalter!=null&&power.status().equals("NO POWER")))view=view.withStatus(view.status()+" / "+power.status());}
        var integrity=wall(id,registration);
        if(integrity!=null)view=view.withIntegrity(integrity,null);
        return view;
    }

    /**
     * A trickle-bed reactor's view: its vessel is no island's member, so its
     * nozzles are sampled from their port islands, as a boiler's are, and its page ({@link FluidView.Reactor}) is its last
     * cycle's readings and its facts. A read of cached data: nothing here solves.
     */
    private FluidView reactorView(long id,WorldTopologyLedger.Registration registration,Map<Long,IslandCoordinator.Snapshot> islands) {
        var spec=registration.spec();var geometry=spec.geometry();var x=spec.reactor();
        var shown=authority.reactors.operation().shown(id);
        var unit=authority.topology.reactor(id);
        var device=registration.device();
        var nozzles=new ArrayList<FluidView.VesselNozzle>();var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=authority.model.molecularWeights();double flow=0;
        var seen=new HashMap<PassiveNetwork.PhasePort,Integer>();
        for(var port:device.ports()) {
            int index=seen.merge(port.port(),1,Integer::sum)-1;
            var nozzle=ReactorCut.Nozzle.of(port.port(),index);
            var outlet=unitNozzle(device,port,nozzle==null?0:ReactorCut.identity(id,nozzle,true),islands,weights,nozzles);
            if(outlet==null)continue;
            outlets.add(outlet);if(nozzle==ReactorCut.Nozzle.EFFLUENT)flow+=outlet.massFlow();
        }
        int zones=x.zones();
        var catalyst=new double[zones];
        if(unit!=null)for(int z=0;z<zones&&z<unit.zones().size();z++)catalyst[z]=unit.zones().get(z).catalystKilograms();
        var sets=x.quenchSets();for(int k=0;k<sets.length;k++)if(!x.injects(k))sets[k]=0;
        var readings=shown==null?null:shown.readings();
        // The zone rows: per zone its catalyst's design name ("" for none), its activity and
        // its pore mouths' fill by metals (the last cycle's, on the table's pellets), its sulfided and sintered shares and its
        // coke (kg/kg, the facts), its capacity (kg: whole items of its design, as loading counts them); per distributor its
        // valve's opening (the quench it passed over its capacity); per zone its inlet temperature (the
        // temperature under each distributor), the bed's inlet and outlet (the last zone's inlet plus its rise); the
        // allowed pressure drop (the weakest catalyst's crush strength, the bound the table's PRESSURE_DROP_HIGH reads); the
        // hydrogen consumed per kg of feed taken (mol/kg). Cached reads only.
        var designNames=new ArrayList<String>();
        double[] sulfided=new double[zones],sintered=new double[zones],coke=new double[zones],capacity=new double[zones];
        double allowed=Double.NaN;
        for(int z=0;z<zones;z++){
            var zone=unit==null||z>=unit.zones().size()?null:unit.zones().get(z);
            var design=zone==null||!zone.holds()?null:zone.design();
            designNames.add(design==null?"":design.name());
            if(zone!=null&&zone.holds()){sulfided[z]=zone.state().sulfided();sintered[z]=zone.state().sintered();coke[z]=zone.state().coke();}
            if(design!=null){
                capacity[z]=ReactorCatalyst.capacity(x,z,design)*com.wormzjl.icheme.world.item.CatalystItem.KILOGRAMS;
                try{double crush=com.wormzjl.icheme.science.catalyst.Pellet.of(design,com.wormzjl.icheme.science.material.MaterialRuntime.active().catalysts()).crushStrength();
                    if(!(allowed<=crush))allowed=crush;}catch(IllegalArgumentException refused){}
            }
        }
        var takes=shown==null?new double[0]:shown.quenchKilogramsPerSecond();
        var openings=new double[zones-1];
        for(int k=0;k<openings.length;k++)openings[k]=k<takes.length&&x.injects(k)?takes[k]/x.valveCapacity(k):0;
        var rise=readings==null?new double[0]:readings.zoneRise();var inlets=readings==null?new double[0]:readings.zoneInletKelvin();
        Double bedIn=inlets.length==0?null:finite(inlets[0]);
        Double bedOut=inlets.length==0?null:finite(inlets[inlets.length-1]+rise[inlets.length-1]);
        // What a controller holds of the valves' flow sets, as a desalter's page says it: kg/s, -1 for a valve no plan holds.
        var quenchHeld=new double[sets.length];
        for(int k=0;k<quenchHeld.length;k++){
            double held=x.injects(k)?authority.reactors.held(id,k):Double.NaN;
            quenchHeld[k]=Double.isNaN(held)?-1:held;
        }
        // The page travels as JSON (no non-finite number): a value that is not finite reads null, or 0 in an array.
        var page=new FluidView.Reactor(x.outletSet(),sets,catalyst,finite(shown==null?null:shown.feedKilogramsPerSecond()),finite(shown==null?null:shown.hydrogenKilogramsPerSecond()),
                finite(readings==null?new double[0]:readings.wellKelvin()),finite(rise),finite(readings==null?new double[0]:readings.zoneMeanKelvin()),finite(readings==null?null:readings.averageKelvin()),
                finite(readings==null?null:readings.pressureDrop()),finite(takes),finite(readings==null?null:readings.sulfurRemoved()),
                finite(readings==null?null:readings.nitrogenRemoved()),shown==null?List.of():shown.conditions().stream().map(Enum::name).sorted().toList(),
                shown==null?List.of():shown.table().stream().map(Enum::name).sorted().toList(),
                designNames,finite(shown==null?new double[0]:shown.zoneActivity()),sulfided,finite(shown==null?new double[0]:shown.zoneMouthFill()),sintered,coke,capacity,
                finite(openings),finite(inlets),bedIn,bedOut,finite(allowed),finite(shown==null?null:shown.hydrogenPerFeed()),
                authority.reactorRunning(id),quenchHeld);
        String status=shown==null?"WAITING: the unit's first cycle":"RUNNING";
        if(shown!=null)for(var notice:shown.notices())status=notice+" / "+status;
        double seconds=authority.model.time().seconds(ReactorOperation.CYCLE_TICKS);
        var view=new FluidView(id,registration.revision(),authority.topology.onlineTick(),authority.topology.onlineTick(),clauses(id,registration,status,""),null,flow,List.of(),null,seconds,List.of(),null);
        var tank=new FluidView.Tank(spec.levelHeight(),spec.vented(),0,0,geometry.capacity(),null,null,geometry,null,List.copyOf(nozzles),null);
        view=view.withOutlets(List.copyOf(outlets)).withTank(tank).withReactor(page);
        var integrity=wall(id,registration);
        if(integrity!=null)view=view.withIntegrity(integrity,null);
        return view;
    }

    /** Samples a unit's declared {@code port} from the island its port node {@code node} ends (0: none) into {@code nozzles}; what its line passes, or null where none is known. */
    private FluidView.Outlet unitNozzle(PhysicalFluidTopology.Device device,PhysicalFluidTopology.Port port,long node,Map<Long,IslandCoordinator.Snapshot> islands,double[] weights,List<FluidView.VesselNozzle> nozzles) {
        return unitNozzle(device,port,node,islands,weights,nozzles,0);
    }
    /** {@link #unitNozzle(PhysicalFluidTopology.Device,PhysicalFluidTopology.Port,long,Map,double[],List)} of a vessel with the liquid head {@code head} at its foot, Pa. */
    private FluidView.Outlet unitNozzle(PhysicalFluidTopology.Device device,PhysicalFluidTopology.Port port,long node,Map<Long,IslandCoordinator.Snapshot> islands,double[] weights,List<FluidView.VesselNozzle> nozzles,double head) {
        var contact=new PhysicalFluidTopology.Contact(port.cell(),port.face());
        Long island=node==0?null:authority.registry.portOwner(node);
        FluidWorldAuthority.ViewIndex ix=island==null?null:index(island,islands);
        Integer at=ix==null?null:ix.nodes.get(node);
        PassiveNetwork.Pipe line=null;int end=-1;
        if(at!=null)for(int i:ix.incident(at)){line=ix.snapshot.graph().pipes().get(i);end=line.first()==at?0:1;break;}
        if(line==null){nozzles.add(TankOutlets.unavailable(contact,authority.registry.nozzleAttached(device,contact)));return null;}
        nozzles.add(TankOutlets.nozzleSample(contact,true,end==0?line.firstPort():line.secondPort(),at,ix,line,true,authority.contentsAxis,authority.componentNames));
        return TankOutlets.outlet(line,end,ix.snapshot.lastResult().orElse(null),weights,head,port.face());
    }

    /**
     * A storage tank's view (batch 2026-12-25-amine-absorption): its contents, its level and what it vents and spills as its last cycle left them
     * ({@link StorageOperation#shown}), its nozzles from their port islands. A read of cached data: nothing here solves.
     */
    private FluidView storageView(long id,WorldTopologyLedger.Registration registration,Map<Long,IslandCoordinator.Snapshot> islands) {
        var spec=registration.spec();var geometry=spec.geometry();var device=registration.device();
        var shown=authority.storages.operation().shown(id,geometry.capacity());var state=shown==null?null:shown.state();
        String status=shown==null?"WAITING: the tank's first cycle":"RUNNING";
        if(shown!=null)for(var notice:shown.notices())status=notice+" / "+status;
        if(authority.storages.unit(id).contents().empty())status="EMPTY: holds nothing / "+status;
        var nozzles=new ArrayList<FluidView.VesselNozzle>();var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=authority.model.molecularWeights();double head=shown==null?0:shown.head(),flow=0;
        var seen=new HashMap<PassiveNetwork.PhasePort,Integer>();
        for(var port:device.ports()) {
            int index=seen.merge(port.port(),1,Integer::sum)-1;
            var nozzle=StorageCut.Nozzle.of(port.port(),index);
            var outlet=unitNozzle(device,port,nozzle==null?0:StorageCut.identity(id,nozzle,true),islands,weights,nozzles,head);
            if(outlet!=null){outlets.add(outlet);flow+=outlet.massFlow();}
        }
        double seconds=authority.model.time().seconds(StorageOperation.CYCLE_TICKS);
        var view=new FluidView(id,registration.revision(),shown==null?0:shown.tick(),authority.topology.onlineTick(),clauses(id,registration,status,""),state,flow,List.of(),null,seconds,List.of(),null);
        Double top=state==null?null:state.pressure();
        var tank=new FluidView.Tank(spec.levelHeight(),spec.vented(),shown==null?0:shown.vented(),shown==null?0:shown.spilled(),geometry.capacity(),top,top==null?null:top+head,geometry,null,List.copyOf(nozzles),null);
        view=view.withOutlets(List.copyOf(outlets)).withTank(tank);
        view=view.withStatus(withVesselReleases(view.status(),tank));
        return state==null?view:view.withContents(TankOutlets.contents(authority.contentsAxis,state,shown.tags(),shown.pH(),authority.componentNames));
    }

    /**
     * A gas purifier's view (batch 2026-12-23-test-world-hydroprocessing, PG): its nozzles from their port islands, its page
     * ({@link FluidView.Purifier}) its last cycle's readings and its set. A read of cached data: nothing here solves.
     */
    private FluidView purifierView(long id,WorldTopologyLedger.Registration registration,Map<Long,IslandCoordinator.Snapshot> islands) {
        var spec=registration.spec();var geometry=spec.geometry();var device=registration.device();
        var shown=authority.purifiers.operation().shown(id);
        var nozzles=new ArrayList<FluidView.VesselNozzle>();var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=authority.model.molecularWeights();int index=0;
        for(var port:device.ports()) {
            var nozzle=PurifierCut.Nozzle.of(port.port(),index++);
            var outlet=unitNozzle(device,port,nozzle==null?0:PurifierCut.identity(id,nozzle,true),islands,weights,nozzles);
            if(outlet!=null)outlets.add(outlet);
        }
        boolean fed=shown!=null&&shown.feed()>0;var bed=shown==null?null:shown.bed();var charge=authority.purifiers.unit(id).charge();
        var page=new FluidView.Purifier(spec.purifier().productSet(),shown==null?null:shown.feed(),shown==null?null:shown.product(),shown==null?null:shown.offGas(),shown==null?null:shown.hydrogen(),shown==null?null:shown.hydrogenLost(),
                fed?finite(shown.temperature()):null,fed?shown.sulfideIn():null,fed?shown.sulfideOut():null,authority.adsorberBeds(id),bed==null?null:program(bed.program()),bed==null||bed.pending()==null?null:program(bed.pending()),
                charge.holds()?new FluidView.PurifierCharge(charge.adsorbent(),authority.adsorberChargeItems(id),authority.adsorberChargeCapacity(id)):null,
                bed==null?null:new FluidView.PurifierBed(bed.phase(),bed.seconds(),finite(bed.purity()),finite(bed.recovery()),finite(bed.speed()),finite(bed.lift()),finite(bed.drop()),finite(bed.hottest()),finite(bed.tailTemperature()),finite(bed.holdup())),
                shown==null?List.of():shown.said().stream().map(s->s.notice().name()).toList(),authority.purifiers.held(id));
        String status=shown==null?"WAITING: the unit's first cycle":"RUNNING";
        if(shown!=null)for(var notice:shown.notices())status=notice+" / "+status;
        var view=new FluidView(id,registration.revision(),authority.topology.onlineTick(),authority.topology.onlineTick(),clauses(id,registration,status,""),null,shown==null?0:shown.feed(),List.of(),null,authority.model.time().seconds(PurifierOperation.CYCLE_TICKS),List.of(),null);
        return view.withOutlets(List.copyOf(outlets)).withTank(new FluidView.Tank(spec.levelHeight(),spec.vented(),0,0,geometry.capacity(),null,null,geometry,null,List.copyOf(nozzles),null)).withPurifier(page);
    }

    /** The settings of {@code p} as the page reads them: the product's pressure is the beds' less a bed's drop. */
    private static FluidView.PurifierProgram program(com.wormzjl.icheme.science.adsorption.SwingSequencer.Program p) {
        var mode=switch(p.mode()){case TIME->FluidDeviceSpec.Purifier.StepMode.TIME;case FEED_VOLUME->FluidDeviceSpec.Purifier.StepMode.FEED_VOLUME;};
        return new FluidView.PurifierProgram(p.high()-com.wormzjl.icheme.science.adsorption.AdsorbentBed.PRESSURE_DROP,p.low(),mode,p.adsorptionSeconds(),p.volumes(),p.purge(),p.equalizations());
    }

    private static Double finite(Double value){return value==null||!Double.isFinite(value)?null:value;}
    private static double[] finite(double[] values){var out=values.clone();for(int i=0;i<out.length;i++)if(!Double.isFinite(out[i]))out[i]=0;return out;}

    /**
     * Boiler unit {@code id}'s view (steam generation batch, WP8). Its drum is no island node: the view reads its last cycle's
     * reading ({@link BoilerOperation#reading}), its saved scale and what its port islands' last slices carried through each
     * nozzle; cached data only, nothing solved. Its tick is the online tick, its seconds a cycle's. The status is the unit's
     * notices and alarms on RUNNING (WAITING before its first cycle).
     */
    private FluidView boilerView(long id,WorldTopologyLedger.Registration registration,Map<Long,IslandCoordinator.Snapshot> islands) {
        var spec=registration.spec();var geometry=spec.geometry();
        var reading=authority.boilers.operation().reading(id);
        var unit=authority.topology.boiler(id);
        var page=BoilerView.of(spec,reading,unit==null?0:unit.scaleKg(),authority.boilers.held(id,spec),
                unit==null?null:unit.contents().account().moles(),authority.model.components().indexOf(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER),
                supply(id,spec.boiler(),unit));
        String status=reading==null?"WAITING: the unit's first cycle":"RUNNING";
        if(reading!=null){for(var notice:reading.notices())status=notice+" / "+status;for(var alarm:page.alarms())status=EquipmentAlarm.valueOf(alarm).text+" / "+status;}
        var device=registration.device();
        var nozzles=new ArrayList<FluidView.VesselNozzle>();var outlets=new ArrayList<FluidView.Outlet>();
        double[] weights=authority.model.molecularWeights();double flow=0;
        var seen=new HashMap<PassiveNetwork.PhasePort,Integer>();var shellPorts=new ArrayList<FluidView.Port>();
        for(var port:device.ports()) {
            int index=seen.merge(port.port(),1,Integer::sum)-1;
            var contact=new PhysicalFluidTopology.Contact(port.cell(),port.face());
            var nozzle=BoilerCut.Nozzle.of(port.port(),index);
            long node=nozzle==null?0:BoilerCut.identity(id,nozzle,true);
            Long island=nozzle==null?null:authority.registry.portOwner(node);
            FluidWorldAuthority.ViewIndex ix=island==null?null:index(island,islands);
            Integer at=ix==null?null:ix.nodes.get(node);
            PassiveNetwork.Pipe line=null;int end=-1;
            if(at!=null)for(int i:ix.incident(at)){line=ix.snapshot.graph().pipes().get(i);end=line.first()==at?0:1;break;}
            if(line==null){nozzles.add(TankOutlets.unavailable(contact,authority.registry.nozzleAttached(device,contact)));continue;}
            var sample=TankOutlets.nozzleSample(contact,true,end==0?line.firstPort():line.secondPort(),at,ix,line,true,authority.contentsAxis,authority.componentNames);
            nozzles.add(sample);
            var shellPort=poolPort(nozzle,sample);if(shellPort!=null)shellPorts.add(shellPort);
            var outlet=TankOutlets.outlet(line,end,ix.snapshot.lastResult().orElse(null),weights,0,port.face());
            outlets.add(outlet);flow+=outlet.massFlow();
        }
        double seconds=authority.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        var view=new FluidView(id,registration.revision(),authority.topology.onlineTick(),authority.topology.onlineTick(),clauses(id,registration,status,""),null,flow,List.of(),null,seconds,List.of(),null);
        // The drum's pressure is the page's (FluidView.Boiler.pressure): the tank carries its geometry and nozzles, no island
        // state and so no pressures (FluidNetwork.MenuData: a tank's pressures stand with its state).
        var tank=new FluidView.Tank(spec.levelHeight(),spec.vented(),0,0,geometry.capacity(),null,null,geometry,null,List.copyOf(nozzles),null);
        view=view.withOutlets(List.copyOf(outlets)).withTank(tank).withBoiler(page);
        // A kettle's shell in steam service (WP5): its pool's heat record, so the screen draws the kettle (WP8, the main thread's
        // option a). The tubes' ports from their own island (HeatPresentation.complete), the shell's from its nozzles' samples.
        var heat=device.heat();
        if(heat!=null&&heat.pool())view=view.withHeat(poolHeat(id,heat,reading==null?0:reading.firing(),drumTemperature(reading,spec.boiler()),shellPorts,islands));
        // The drum water's dissolved solids and hardness on the inventory card's Contents (the page's readings, mg/kg).
        if(page.tds()!=null||page.hardness()!=null)view=view.withContents(boilerContents(page));
        // A fitted safety valve (D4): what it relieved at the last cycle, and whether its outlet is open to the air (no island holds it).
        if(spec.relief()>0&&device.reliefPort()!=null)
            view=view.withRelief(new FluidView.Relief(reading==null?0:Math.max(0,reading.relief()),authority.registry.portOwner(BoilerCut.identity(id,BoilerCut.Nozzle.RELIEF,true))==null));
        var integrity=wall(id,registration);
        if(integrity!=null)view=view.withIntegrity(integrity,null);
        return view;
    }

    /**
     * A boiler kettle's pool heat record: unit and side, the heat its tubes gave at the last cycle ({@code heatWatt}, W), the
     * tubes' ports as {@link HeatPresentation#complete} reads them for any pool, then {@code shellPorts} under the roles a pool's
     * own ports take (the drum is no node, so the pool reads none of its own).
     */
    private FluidView.Heat poolHeat(long id,HeatUnit heat,double heatWatt,double outlet,List<FluidView.Port> shellPorts,Map<Long,IslandCoordinator.Snapshot> islands) {
        var h=new FluidView.Heat(heat.unit().name(),heat.side().name(),heat.partner()!=0,outlet,Double.isFinite(heatWatt)?heatWatt:0,null,null,null,null,null,null);
        h=HeatPresentation.complete(h,id,heat,null,authority.heatSource(islands));
        var ports=new ArrayList<>(h.ports());
        for(var p:shellPorts)if(ports.stream().noneMatch(q->q.role().equals(p.role())))ports.add(p);
        return h.with(h.actuator(),h.effort(),h.limit(),List.copyOf(ports),h.lines());
    }

    /**
     * A steam kettle's pool outlet temperature, K: the drum's at its last cycle (saturated at its pressure), before one the
     * saturation at its drum set ({@link com.wormzjl.icheme.science.fluid.network.BoilerTable}), 373.15 K before the steam
     * table is built.
     */
    private double drumTemperature(BoilerOperation.Reading reading,FluidDeviceSpec.Boiler boiler) {
        if(reading!=null&&reading.temperature()>0&&Double.isFinite(reading.temperature()))return reading.temperature();
        var table=authority.boilers.operation().tableNow();
        double t=table==null?Double.NaN:table.saturationTemperature(boiler.set());
        return t>0&&Double.isFinite(t)?t:373.15;
    }

    /**
     * Boiler nozzle {@code nozzle}'s stream from its {@code sample} under a pool's role (feed water {@code FEED}, steam
     * {@code VAPOUR_OUTLET}, blowdown {@code LIQUID_OUTLET}), its rate positive in the role's direction; null for the fuel or
     * a nozzle with no stream.
     */
    static FluidView.Port poolPort(BoilerCut.Nozzle nozzle,FluidView.VesselNozzle sample) {
        if(nozzle==null||sample==null)return null;
        String role=switch(nozzle){case FEEDWATER->"FEED";case STEAM->"VAPOUR_OUTLET";case BLOWDOWN->"LIQUID_OUTLET";case FUEL,RELIEF->null;};
        if(role==null)return null;
        var along=nozzle.inlet()?sample.entering():sample.leaving();var against=nozzle.inlet()?sample.leaving():sample.entering();
        var p=along!=null?along:against;if(p==null)return null;
        double rate=along!=null?p.massFlow():-p.massFlow();
        return new FluidView.Port(role,p.temperature(),p.pressure(),rate,p.phaseMoles(),p.phaseVolumes(),p.solids(),p.contents());
    }

    /**
     * Shell boiler {@code id}'s supply for its page (WP8, after WP4): a solid heater's slot as the still's
     * ({@link #stillFuel}, which serves a solid boiler's slot too) and its burning item's heat left ({@link BoilerUnit#heatLeft});
     * a fuel heater's fuel flow at its last firing ({@link BoilerOperation#fuelFlow}); an electric heater's store
     * ({@link ElectricStores#fieldJoules}); null for a kettle. A solid heater's ash pit fill ({@link FluidWorldAuthority#stillAshFill}).
     */
    private FluidView.BoilerSupply supply(long id,FluidDeviceSpec.Boiler boiler,BoilerUnit unit) {
        if(boiler==null)return null;
        return switch(boiler.heater()) {
            case SOLID->{
                var stack=stillFuel(id);String fuel="";
                if(!stack.isEmpty())fuel=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                int count=fuelItems(id);double energy=fuelStock(id);
                Double pit=authority.stillAshFill(id);
                yield new FluidView.BoilerSupply(fuel,count,Math.max(0,finiteOr(energy)),unit==null?0:Math.max(0,finiteOr(unit.heatLeft())),null,null,null,
                        pit!=null&&Double.isFinite(pit)?Math.clamp(pit,0,1):null);
            }
            case FUEL->{
                double flow=authority.boilers.operation().fuelFlow(id,boiler.heater());
                // The burner's buffer (D9): the FUEL account over one minute of rated firing at the last cycle.
                var reading=authority.boilers.operation().reading(id);double fill=reading==null?Double.NaN:reading.fuelBuffer();
                yield new FluidView.BoilerSupply("",0,0,0,Double.isFinite(flow)&&flow>=0?flow:null,null,Double.isFinite(fill)&&fill>=0?fill:null);
            }
            case ELECTRIC->{Double stored=null;if(authority.electric!=null){double j=authority.electric.fieldJoules(id);if(Double.isFinite(j)&&j>=0)stored=j;}yield new FluidView.BoilerSupply("",0,0,0,null,stored,null);}
            case PROCESS,COLUMN->null;
        };
    }

    /**
     * Tower {@code id}'s basin water treatment for its page and its {@code tds} channel (WP8 after WP7): the stored target, a
     * controller's hold, the last sample's dissolved solids and the rates in force ({@link TowerCut}); null for a basin no
     * tower unit runs.
     */
    private FluidView.TowerWater towerWater(long id,FluidDeviceSpec spec) {
        var towers=authority.towers;
        if(towers==null||authority.topology.tower(id)==null)return null;
        var sample=towers.sample(id);var rates=towers.rates(id);
        Double tds=sample==null?null:finiteOrNull(sample.concentration());
        return new FluidView.TowerWater(spec.towerTarget(),towers.held(id),tds,rates==null?null:finiteOrNull(rates[0]),rates==null?null:finiteOrNull(rates[1]),
                towers.alarms(id).stream().sorted().map(Enum::name).toList());
    }
    private static Double finiteOrNull(double v){return Double.isFinite(v)&&v>=0?v:null;}

    /** The drum water's Contents: its hardness and total dissolved solids, mg/kg, and their conductivity (WP1's fields). */
    static FluidView.Contents boilerContents(FluidView.Boiler page) {
        Double tds=page.tds()==null?null:page.tds()*1e6,hardness=page.hardness()==null?null:page.hardness()*1e6;
        Double conductivity=tds==null?null:tds*com.wormzjl.icheme.science.solute.TagUnits.CONDUCTIVITY_PER_TDS;
        return new FluidView.Contents(null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,true,List.of(),hardness,null,tds,conductivity,null,null);
    }

    private FluidView withBoundaryNozzles(FluidView view, PhysicalFluidTopology.Device device,
                                          Map<Long, IslandCoordinator.Snapshot> islands) {
        if (!device.boundaryOverview()) return view;
        var samples = new HashMap<PhysicalFluidTopology.Contact, FluidView.VesselNozzle>();
        for (long island : authority.registry.islands(device.id())) {
            var index = index(island, islands);
            int node = index.nodes.getOrDefault(device.id(), -1);
            for (int edge : index.incident(node)) {
                var pipe = index.snapshot.graph().pipes().get(edge);
                var contact = authority.registry.boundaryContact(island, device.id(), pipe.id());
                if (contact == null) continue;
                var port = pipe.first() == node ? pipe.firstPort() : pipe.secondPort();
                // The hydraulic end of a stack is its tip. Its inlet has no published pressure of its own.
                samples.put(contact, TankOutlets.nozzleSample(contact, true, port, node, index, pipe, !device.atmospheric(),
                        authority.contentsAxis, authority.componentNames));
            }
        }
        var nozzles = new ArrayList<FluidView.VesselNozzle>();
        for (var contact : device.mechanicalContacts()) {
            var sample = samples.get(contact);
            nozzles.add(sample != null ? sample
                    : TankOutlets.unavailable(contact, authority.registry.nozzleAttached(device, contact)));
        }
        return view.withBoundaryNozzles(nozzles);
    }

    /** A pump's accepted transport has one donor per direction and no inventory between its two flanges. */
    private List<FluidView.VesselNozzle> pumpNozzles(PhysicalFluidTopology.Device device,
            FluidWorldAuthority.ViewIndex index, PassiveNetwork.Pipe run, FluidView.State suctionState,
            FluidView.Reading dischargeReading) {
        var suction = pumpContact(device, false);
        var discharge = pumpContact(device, true);
        if (suction == null || discharge == null) return List.of();
        boolean suctionConnected = authority.registry.nozzleAttached(device, suction);
        boolean dischargeConnected = authority.registry.nozzleAttached(device, discharge);
        if (run == null || !suctionConnected || !dischargeConnected)
            return List.of(TankOutlets.unavailable(suction, suctionConnected), TankOutlets.unavailable(discharge, dischargeConnected));
        var transport = TankOutlets.nozzleSample(suction, true, PassiveNetwork.PhasePort.BULK, run.first(), index,
                run, false, authority.contentsAxis, authority.componentNames);
        Double suctionPressure = suctionState == null ? null : suctionState.pressure();
        Double dischargePressure = dischargeReading == null ? null : dischargeReading.pressure();
        return List.of(
                new FluidView.VesselNozzle(suction.cell(), suction.direction(), true, transport.sampled(),
                        pumpPort(transport.leaving(), suctionPressure), pumpPort(transport.entering(), suctionPressure)),
                new FluidView.VesselNozzle(discharge.cell(), discharge.direction(), true, transport.sampled(),
                        pumpPort(transport.entering(), dischargePressure), pumpPort(transport.leaving(), dischargePressure)));
    }

    private static PhysicalFluidTopology.Contact pumpContact(PhysicalFluidTopology.Device device, boolean discharge) {
        if (device.ports().isEmpty())
            return new PhysicalFluidTopology.Contact(device.position(), discharge ? device.facing() : PhysicalFluidTopology.opposite(device.facing()));
        var role = discharge ? PhysicalFluidTopology.ConnectionRole.DISCHARGE : PhysicalFluidTopology.ConnectionRole.SUCTION;
        for (var port : device.ports())
            if (port.role() == role) return new PhysicalFluidTopology.Contact(port.cell(), port.face());
        return null;
    }

    private static FluidView.Port pumpPort(FluidView.Port sample, Double pressure) {
        if (sample == null) return null;
        return new FluidView.Port(sample.role(), sample.temperature(), pressure, sample.massFlow(),
                sample.phaseMoles(), sample.phaseVolumes(), sample.solids(), sample.contents());
    }

    /** Device {@code id}'s wall as its Integrity group shows it, or null for a device whose wall is not booked. */
    FluidView.Integrity wall(long id,WorldTopologyLedger.Registration registration){
        var w=authority.integrity.wall(id);if(w==null)return null;
        double used=w.allowance()>0?Math.clamp(w.loss()/w.allowance(),0,1):0;
        double life=w.rate()>0?w.life()/authority.model.time().factor():Double.NaN;
        return new FluidView.Integrity(used,Double.isFinite(w.rate())?Math.max(0,w.rate()):0,w.mechanism()==null?"":w.mechanism().name(),finite(life),registration.spec().metallurgy().name());
    }
    /** Control valve {@code id}'s trim as its Trim group shows it, or null for a device that is no trimmed control valve. */
    FluidView.Trim trim(long id,WorldTopologyLedger.Registration registration){
        if(!MachineHealth.trim(registration))return null;
        Double recorded=authority.health.health(id);double h=recorded==null?1:Math.clamp(recorded,0,1);
        double rate=authority.health.rate(id),life=h>0&&rate>0?h/rate/authority.model.time().factor():Double.NaN;
        var fault=authority.health.fault(id);
        return new FluidView.Trim(h,finite(life),fault==null||!(rate>0)?"":fault.name());
    }
    /**
     * Why a mover is refused (decision D6), as the solver's inlet check states it on the committed state the next slice
     * decides on ({@link InletPhase#reason}), with the node the supply walk ended at named as a device. Pure arithmetic on
     * the committed state's stored phase amounts: no solve and no flash. Its transport closures read as open, as that
     * slice reads them (owner decision D33, {@link NetworkReduction#reopened}).
     */
    private String inletReason(PassiveNetwork graph,int edge,double seconds) {
        var mover=(FlowControl.Mover)graph.pipes().get(edge).control();
        var supply=InletPhase.supply(authority.model,NetworkReduction.reopened(graph),edge,mover.targetVolumeFlow(),seconds);
        return InletPhase.reason(mover,supply).replace("from node "+supply.nodeId()+")","from "+authority.deviceLabel(supply.nodeId())+")");
    }
    private String nodeLabel(long id) {
        var registration=authority.topology.active().get(id);if(registration==null)return "Junction "+id;
        var p=registration.device().position();return p.x()+", "+p.y()+", "+p.z();
    }
    /** The unit's UA a heat law carries as planned (D16): an exchanger side's or an air cooler's; null for any other law. */
    private static com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Conductance conductance(com.wormzjl.icheme.science.fluid.network.HeatLaw law) {
        return law instanceof com.wormzjl.icheme.science.fluid.network.HeatSide side?side.conductance()
                :law instanceof com.wormzjl.icheme.science.fluid.network.AirCooled cooled?cooled.conductance():null;
    }
}
