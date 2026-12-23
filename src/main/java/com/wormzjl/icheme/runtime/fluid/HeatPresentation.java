package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ExchangerBlueprint;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.AirCooled;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.HeatLaw;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * What a heat unit's screen shows beyond its side's own readings (batch 2026-10-27-heat-exchanger-design,
 * HEAT_GUI_PLAN.md section 1, fluid-16): the actuator its control moves and that actuator's effort, the controller's
 * limit, the stream at every inlet and outlet of the unit (both sides), and an exchanger's control lines part by part.
 * Presentation reads of the islands as last committed, made where the side's view is built at a bucket: nothing here
 * solves, applies an input or advances time.
 */
final class HeatPresentation {
    private HeatPresentation() {}

    /** The authority's reads this needs, each a cached presentation read. */
    interface Source {
        @Nullable WorldTopologyLedger.Registration registration(long id);
        /** The island device {@code device} belongs to, as last presented, or null for none. */
        @Nullable IslandCoordinator.Snapshot island(long device);
        @Nullable FluidWorldAuthority.Lines lines(long side);
        /** The lines side {@code side} asks for ({@link FluidWorldAuthority#asked}): its control's, unless a column serves it. */
        default ExchangerBlueprint.Lines asked(long side){var r=registration(side);return r==null||r.device().heat()==null?ExchangerBlueprint.Lines.NONE:r.device().heat().lines();}
        /** Whether a column sets side {@code side}'s flow (owner, 2026-12-01: "Automatic for columns"). */
        default boolean columnServed(long side){return false;}
        default @Nullable ExchangerTrim trim(long side){return null;}
        default List<PhysicalFluidTopology.View> pipeViews(long device){return List.of();}
        default @Nullable FluidView.Integrity wall(long side){return null;}
        default @Nullable Double fouling(long side){return null;}
        @Nullable WorldTopologyLedger.Registration at(PhysicalFluidTopology.Position position);
        /** The view of a device on an exchanger's lines (a tee, a valve, a metered pipe), for the stream at it. */
        FluidView view(long device);
        /** What {@code stream} carries of {@code donor}'s stock's tags by the engine's donor rule; null where it reads none. */
        default FluidView.@Nullable Contents contents(PassiveNetwork.Reservoir donor, FluidView.Port stream){return null;}
        /** The menu axis' molecular weights, kg/mol. */
        double[] weights();
        /** The pressure at port {@code port} of {@code node}: its state's, plus the condensed head at a bottom port. */
        double portPressure(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port);
    }

    /** {@code heat}, the view of side {@code id}, with its actuator, effort and limit, the unit's ports and its lines. */
    static FluidView.Heat complete(FluidView.Heat heat,long id,HeatUnit unit,@Nullable HeatLaw law,Source source) {
        var ownPorts=ports(id,unit,source);var ports=new ArrayList<FluidView.Port>(ownPorts);
        var partner=unit.partner()==0?null:source.registration(unit.partner());
        var otherPorts=partner==null||partner.device().heat()==null?List.<FluidView.Port>of():ports(unit.partner(),partner.device().heat(),source);
        for(var p:otherPorts)if(ports.stream().noneMatch(q->q.role().equals(p.role())))ports.add(p);
        var lines=lines(id,unit,partner==null?null:partner.device().heat(),source);
        String limit=law instanceof HeatSide side?side.limit().name():law instanceof AirCooled cooled?cooled.limit().name():"NONE";
        String actuator;Double effort;
        var reported=source.lines(id);boolean complete=reported!=null&&reported.status()==FluidWorldAuthority.Lines.Status.COMPLETE;
        switch(unit.unit()) {
            case PRIME_MOVER->{actuator="none";effort=null;}
            case FIRED_HEATER->{actuator="burners";effort=heat.maximumWatt()!=null&&heat.maximumWatt()>0?Math.clamp(Math.abs(heat.heatWatt())/heat.maximumWatt(),0,1):null;}
            // The louvers and fans: one effort, the air's share of full fans (the owner's test of 2026-10-28).
            case AIR_COOLER->{actuator="louvers";effort=law instanceof AirCooled cooled?cooled.draught():heat.fans();}
            default->{
                if(unit.pool()){actuator="none";effort=null;}
                // A side a column serves: the column sets its flow through its feed station, whatever the player's mode; "column"
                // until the station is complete (its water flows as its line lets it).
                else if(source.columnServed(id)){actuator=complete?"column_valve":"column";effort=null;}
                else if(unit.control().mode()==HeatUnit.Mode.RATIO){actuator=complete?"feed_valve":"none";effort=null;}
                else if(complete&&unit.lines()==ExchangerBlueprint.Lines.BYPASS) {
                    // The real bypass valve: the share of the side's feed it passes around the unit.
                    actuator="bypass_valve";
                    var valve=lines==null?null:lines.part(ExchangerBlueprint.bypassValve(unit.side()).part());
                    var inlet=ports.isEmpty()?null:ports.getFirst();
                    double bypassed=valve==null||valve.massFlow()==null?0:Math.abs(valve.massFlow()),through=inlet==null?0:Math.abs(inlet.massFlow());
                    effort=bypassed+through>0?bypassed/(bypassed+through):null;
                }
                else if(unit.physicalBypassOnly()){actuator=unit.fittedBypass()?"bypass_valve":"none";effort=null;}
                else{actuator="bypass";effort=heat.bypass();}
            }
        }
        heat=heat.with(actuator,effort,limit,ports,lines);
        if(unit.unit()!=HeatSides.Unit.EXCHANGER)return heat;
        var own=exchangerSide(id,unit,ownPorts,source);
        var otherHeat=partner==null?null:partner.device().heat();
        var other=otherHeat==null?null:exchangerSide(unit.partner(),otherHeat,otherPorts,source);
        boolean tube=unit.side()==HeatSides.Side.TUBE;
        var settings=unit.fittedBypass()?unit.trim():otherHeat!=null&&otherHeat.fittedBypass()?otherHeat.trim():null;
        return heat.withExchanger(new FluidView.Exchanger(unit.exchangerBypass(),tube?own:other,tube?other:own,settings));
    }

    /** The two plant nozzles are distinct from a fitted bypass's tees. Read all from this side's one accepted interval; {@code ports} are the side's ({@link #ports}). */
    private static FluidView.ExchangerSide exchangerSide(long id,HeatUnit unit,List<FluidView.Port> ports,Source source) {
        var island=source.island(id);
        var result=island==null?null:island.lastResult().orElse(null);
        FluidView.Port nozzleIn=null,nozzleOut=null,inlet=null,outlet=null;
        Double duty=null,flow=null,share=null,opening=null,exchangerOpening=null,ua=null,uaClean=null;
        var wall=source.wall(id);
        String status=unit.fittedBypass()?"UNAVAILABLE":"NONE";
        if(result!=null&&result.advancedSeconds()>0) {
            var graph=island.graph();
            var roles=roles(unit.side());
            double[] flows=result.averageMassFlows();
            long identity=PhysicalFluidTopology.sideIdentity(id);
            for(int i=0;i<graph.pipes().size();i++) {
                var pipe=graph.pipes().get(i);
                if(pipe.id()!=identity)continue;
                // A side's two ports are its nozzles, at its pipe's flow; a kettle's shell's are its connections.
                boolean nozzles=!unit.pool()&&graph.reservoirs().get(pipe.first()).id()==id;
                nozzleIn=nozzles?ports.getFirst():port(roles[0],graph.reservoirs().get(pipe.first()),flows[i],source);
                nozzleOut=nozzles?ports.getLast():port(roles[1],graph.reservoirs().get(pipe.second()),flows[i],source);
                duty=ExchangerCoupling.heat(result,identity)/result.advancedSeconds();
                if(pipe.heat() instanceof HeatSide law&&law.conductance()!=null) {
                    ua=law.conductance().ua();
                    uaClean=law.conductance().clean();
                }
                break;
            }
            if(unit.fittedBypass()) {
                var trim=source.trim(id);
                if(trim!=null) {
                    inlet=tie(roles[0],trim.feed(),trim.feedFace(),true,graph,flows,source);
                    outlet=tie(roles[1],trim.product(),trim.productFace(),false,graph,flows,source);
                    var bypassValve=valveReading(trim.valve(),graph,result,flows);
                    var passageValve=valveReading(trim.exchangerValve(),graph,result,flows);
                    if(bypassValve!=null) {
                        flow=bypassValve.flow();
                        opening=bypassValve.opening();
                    }
                    if(passageValve!=null)exchangerOpening=passageValve.opening();
                    Double feed=inlet==null?null:inlet.massFlow();
                    double passage=nozzleIn==null?0:nozzleIn.massFlow();
                    boolean reversed=feed!=null&&feed<0||flow!=null&&flow<0||passage<0||outlet!=null&&outlet.massFlow()<0
                            ||passageValve!=null&&passageValve.flow()<0;
                    if(feed!=null&&feed>0&&flow!=null&&!reversed&&flow<=feed)share=flow/feed;
                    if(reversed)status="REVERSED";
                    else if(trim.available()&&feed!=null&&outlet!=null&&flow!=null&&passageValve!=null) {
                        if(feed==0)status="DRY";
                        else if(opening!=null&&opening>=1)status="FULLY_OPEN";
                        else if(opening!=null&&opening==0)status="FULLY_CLOSED";
                        else if(flow==0)status="DRY";
                        else status="READY";
                    }
                }
            } else {
                inlet=nozzleIn;
                outlet=nozzleOut;
            }
        }
        return new FluidView.ExchangerSide(inlet,outlet,nozzleIn,nozzleOut,duty,source.fouling(id),ua,uaClean,
                wall,flow,share,opening,status,exchangerOpening);
    }

    private record ValveReading(double flow,@Nullable Double opening) {}

    private static @Nullable ValveReading valveReading(long id,PassiveNetwork graph,PassiveIntervalSolver.Result result,double[] flows) {
        if(id==0)return null;
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);
            if(graph.reservoirs().get(pipe.first()).id()!=id||!(pipe.control() instanceof FlowControl.ControlValve))continue;
            Double opening=null;
            var mode=result.endpointModes().get(i);
            if(mode==FlowControl.Mode.CLOSED)opening=0.0;
            else if(mode==FlowControl.Mode.VALVE_OPEN)opening=1.0;
            else if(mode==FlowControl.Mode.VALVE_REGULATING)
                for(var observation:result.observations())if(observation.pipe()==pipe.id()&&observation.density()>0) {
                    opening=FlowControl.opening(result.endpointFlows()[i],result.endpointHeads()[i],observation.density(),pipe.controlArea());
                    break;
                }
            return new ValveReading(flows[i],opening);
        }
        return null;
    }

    /** Follow the exact local tee leg rather than adding interval flows from the body and branch. */
    private static @Nullable FluidView.Port tie(String role,long tee,PhysicalFluidTopology.Direction face,boolean inlet,
                                                 PassiveNetwork graph,double[] flows,Source source) {
        var tie=ExchangerTrim.tie(tee,face,inlet,graph,source.pipeViews(tee));
        return tie==null?null:port(role,graph.reservoirs().get(tie.node()),tie.flow().flow(graph,flows),source);
    }

    /** The nozzle roles of a side's inlet and outlet. */
    static String[] roles(HeatSides.Side side) {
        return switch(side) {
            case TUBE->new String[]{"TUBE_INLET","TUBE_OUTLET"};
            case SHELL->new String[]{"SHELL_INLET","SHELL_OUTLET"};
            case PROCESS->new String[]{"PROCESS_INLET","PROCESS_OUTLET"};
            case CONVECTION->new String[]{"CONVECTION_INLET","CONVECTION_OUTLET"};
            case RADIANT->new String[]{"RADIANT_INLET","RADIANT_OUTLET"};
            case BURNER->new String[]{"FUEL","FUEL"};
            case POT->new String[]{"CHARGE","DRAIN"};
            case WATER->new String[]{"WATER_INLET","WATER_OUTLET"};
            case EXHAUST->new String[]{"FEEDWATER","STEAM"};
        };
    }

    /**
     * A side's two ports: its inlet node (the nozzle's cell) and its outlet junction, both at the flow of its own pipe; a
     * kettle's shell, its feed, vapour and liquid connections. Each port's phases are its node's holdup scaled to that flow:
     * at steady state a junction holds what passes it.
     */
    private static List<FluidView.Port> ports(long id,HeatUnit unit,Source source) {
        int components=source.weights().length;
        var island=source.island(id);
        if(unit.pool())return island==null?List.of():poolPorts(id,island,source);
        var roles=roles(unit.side());
        boolean furnace=unit.unit()==HeatSides.Unit.FIRED_HEATER;
        var result=island==null?null:island.lastResult().orElse(null);
        // The furnace's list distinguishes an unavailable interval from an accepted zero on either coil.
        if(furnace&&(result==null||!(result.advancedSeconds()>0)))return List.of();
        if(island==null)return unmeasured(roles,components);
        var graph=island.graph();int in=-1,pipe=-1;
        for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id)in=i;
        for(int i=0;i<graph.pipes().size();i++)if(graph.pipes().get(i).id()==PhysicalFluidTopology.sideIdentity(id))pipe=i;
        if(in<0||pipe<0)return furnace?List.of():unmeasured(roles,components);
        double flow=result==null?0:result.averageMassFlows()[pipe];
        return List.of(port(roles[0],graph.reservoirs().get(in),flow,source),port(roles[1],graph.reservoirs().get(graph.pipes().get(pipe).second()),flow,source));
    }

    private static List<FluidView.Port> unmeasured(String[] roles,int components) {
        return List.of(empty(roles[0],0,components),empty(roles[1],0,components));
    }

    private static FluidView.Port empty(String role,double flow,int components){return new FluidView.Port(role,null,null,flow,new double[3][components],new double[3]);}

    static FluidView.Port port(String role,PassiveNetwork.Reservoir node,double flow,Source source) {
        double[] weights=source.weights();
        if(node.empty())return empty(role,flow,weights.length);
        var state=FluidView.State.from(node.state(),Math.max(1e-12,node.state().volume()));
        double[][] moles=state.phaseMoles();double[] volumes=state.phaseVolumes();
        double mass=0;for(var phase:moles)for(int c=0;c<phase.length&&c<weights.length;c++)mass+=phase[c]*weights[c];
        double scale=mass>0?Math.abs(flow)/mass:0;
        for(var phase:moles)for(int c=0;c<phase.length;c++)phase[c]*=scale;
        for(int p=0;p<3;p++)volumes[p]*=scale;
        // The stream's tags, the node's it reads (owner, 2026-12-01: every stream shows its contents).
        var port=new FluidView.Port(role,state.temperature(),state.pressure(),flow,moles,volumes);
        return port.withContents(source.contents(node,port));
    }

    /**
     * A kettle's shell's ports (W7): each of its connections, named by its port class (the FEED nozzle is bulk, the
     * VAPOUR_OUTLET vapour, the LIQUID_OUTLET liquid), with what it carried over the interval. An outflow is at the shell's
     * temperature and the port's pressure; the feed at its far end's.
     */
    static List<FluidView.Port> poolPorts(long id,IslandCoordinator.Snapshot island,Source source) {
        var graph=island.graph();int node=-1;
        for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==id)node=i;
        if(node<0)return List.of();
        var result=island.lastResult().orElse(null);double seconds=result==null?0:result.advancedSeconds();
        double[] q=result==null?new double[graph.pipes().size()]:result.averageMassFlows();
        Map<Long,PipeTransfer> transfers=new HashMap<>();if(result!=null)for(var t:result.pipeTransfers())transfers.put(t.pipeId(),t);
        var shell=graph.reservoirs().get(node);var ports=new ArrayList<FluidView.Port>();int components=source.weights().length;
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);
            for(int end=0;end<2;end++) {
                if((end==0?pipe.first():pipe.second())!=node)continue;
                var phasePort=end==0?pipe.firstPort():pipe.secondPort();
                String role=switch(phasePort){case VAPOR->"VAPOUR_OUTLET";case LIQUID->"LIQUID_OUTLET";case BULK->"FEED";default->null;};
                if(role==null)continue;
                final String named=role;if(ports.stream().anyMatch(p->p.role().equals(named)))continue;
                double out=end==0?q[i]:-q[i];boolean feed=role.equals("FEED");
                var far=graph.reservoirs().get(end==0?pipe.second():pipe.first());
                var at=feed&&out<0?far:shell;
                Double temperature=at.empty()?null:at.state().temperature();
                Double pressure=at.empty()?null:feed&&out<0?far.state().pressure():source.portPressure(shell,phasePort);
                // The stream it carried: forward is first to second.
                var transfer=transfers.get(pipe.id());
                double[][] moles=new double[3][components];double[] volumes=new double[3];
                if(transfer!=null&&seconds>0) {
                    var stream=(end==0)==(out>=0)?transfer.forward():transfer.reverse();
                    var n=stream.phaseMoles();var v=stream.phaseVolumes();
                    for(int p=0;p<3;p++){volumes[p]=v[p]/seconds;for(int c=0;c<components&&c<n[p].length;c++)moles[p][c]=n[p][c]/seconds;}
                }
                // The stream's tags: the shell's stock's for an outflow, the far end's for an inflow.
                var stream=new FluidView.Port(role,temperature,pressure,feed?-out:out,moles,volumes);
                ports.add(stream.withContents(source.contents(out>=0?shell:far,stream)));
            }
        }
        return ports;
    }

    /**
     * An exchanger's lines (W8) as its sides' screens draw them: every part the design of both sides' controls asks for,
     * each in the state its last report gave it (none before a check) with the stream at it. Null for another unit, or an
     * exchanger whose sides ask for no lines.
     */
    private static @Nullable FluidView.Lines lines(long id,HeatUnit unit,@Nullable HeatUnit partner,Source source) {
        if(unit.unit()!=HeatSides.Unit.EXCHANGER)return null;
        var own=source.asked(id);var other=partner==null?ExchangerBlueprint.Lines.NONE:source.asked(unit.partner());
        var design=unit.side()==HeatSides.Side.TUBE?new ExchangerBlueprint.Design(own,other):new ExchangerBlueprint.Design(other,own);
        if(!design.any())return null;
        var reported=source.lines(id);var otherReported=unit.partner()==0?null:source.lines(unit.partner());
        var states=new HashMap<Blueprint.Slot,AssemblyReport.SlotReport>();
        for(var lines:new FluidWorldAuthority.Lines[]{otherReported,reported})if(lines!=null)for(var s:lines.slots())states.put(s.slot(),s);
        String dimension=source.registration(id)==null?null:source.registration(id).device().position().dimension();
        var parts=new ArrayList<FluidView.Part>();
        for(var slot:ExchangerBlueprint.of(design).slots()) {
            if(slot.equals(ExchangerBlueprint.EXCHANGER))continue;
            var r=states.get(slot);
            Double temperature=null,flow=null;
            if(r!=null&&r.member()!=AssemblyReport.NONE&&dimension!=null) {
                var at=net.minecraft.core.BlockPos.of(r.member());
                var found=source.at(new PhysicalFluidTopology.Position(dimension,at.getX(),at.getY(),at.getZ()));
                if(found!=null) {
                    var view=source.view(found.device().id());
                    // A tee is a junction: its temperature. A valve or a metered line: its flow.
                    if(slot.part().endsWith("_tee")) {
                        if(view.state()!=null)temperature=view.state().temperature();
                        else if(view.pipeInfo()!=null&&view.pipeInfo().reading()!=null)temperature=view.pipeInfo().reading().temperature();
                    }else flow=view.massFlow();
                }
            }
            parts.add(new FluidView.Part(slot.part(),r==null?"NOT_VALIDATED":r.state().name(),r==null?"":truncate(r.detail()),r==null?AssemblyReport.NONE:r.at(),temperature,flow));
        }
        return new FluidView.Lines(own==ExchangerBlueprint.Lines.NONE?"NONE":reported==null?"NOT_VALIDATED":reported.status().name(),reported==null?0:reported.missing(),parts);
    }

    private static String truncate(String detail){return detail.length()>64?detail.substring(0,64):detail;}
}
