package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;

/** Display-only reduction of accepted graph/history. No thermo calls, solver work or state mutation. */
public final class PipePresentation {
    private PipePresentation(){}
    /** A mover's accepted discharge history supplies its flow/phase display instead of a junction's resident stock. */
    static List<PhysicalFluidTopology.View> actuatorMappings(PhysicalFluidTopology.Device device,PassiveNetwork graph) {
        var result=new ArrayList<PhysicalFluidTopology.View>();
        for(var pipe:graph.pipes())if(graph.reservoirs().get(pipe.first()).id()==device.id()&&!(pipe.control() instanceof FlowControl.Passive))
            result.add(new PhysicalFluidTopology.View(0,pipe.id(),true));
        return List.copyOf(result);
    }
    /** Last accepted incoming streams, including solids; normalize each island's interval before summing. */
    static FluidView.PipeInfo boundaryInflow(long identity,Collection<IslandCoordinator.Snapshot> snapshots,int components) {
        var total=new Sum(components);
        for(var snapshot:snapshots) {
            var result=snapshot.lastResult().orElse(null);if(result==null||!(result.advancedSeconds()>0))continue;
            var incoming=new HashMap<Long,Boolean>();var graph=snapshot.graph();
            for(var pipe:graph.pipes()) {
                if(graph.reservoirs().get(pipe.second()).id()==identity)incoming.put(pipe.id(),true);
                else if(graph.reservoirs().get(pipe.first()).id()==identity)incoming.put(pipe.id(),false);
            }
            for(var transfer:result.pipeTransfers()) {
                var forward=incoming.get(transfer.pipeId());
                if(forward!=null)total.add(forward?transfer.forward():transfer.reverse(),1/result.advancedSeconds());
            }
        }
        return new FluidView.PipeInfo(total.finish(),List.of(),false,false);
    }
    /**
     * A pipe device's page over the interval: its contents from all the fluid that passed either way (composition, phases),
     * averaged over its mapped pipes (a junction: what left it); its flow and each connection's mass rate the net transport
     * a meter reads ({@link PipeTransfer#netMassKg}, D11, as the DCS stream sample), a junction's the net outflows it sent.
     */
    public static FluidView.PipeInfo inspect(PhysicalFluidTopology.Device device,PassiveNetwork graph,
            List<PhysicalFluidTopology.View> mappings,List<PipeTransfer> history,double seconds,int components){
        if(!Double.isFinite(seconds)||seconds<0)throw new IllegalArgumentException("Invalid history interval");
        // The mapped pipes alone, in the mappings' order: an island has hundreds, a device lies on one to three.
        var ids=new LinkedHashSet<Long>();for(var mapping:mappings)ids.add(mapping.pipeId());
        var pipes=new HashMap<Long,PassiveNetwork.Pipe>();if(!ids.isEmpty())for(var p:graph.pipes())if(ids.contains(p.id()))pipes.put(p.id(),p);
        ids.retainAll(pipes.keySet());
        var transfers=new HashMap<Long,PipeTransfer>();for(var t:history)transfers.put(t.pipeId(),t);
        int node=-1;for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==device.id())node=i;
        boolean junction=device.hydraulicKind()==TopologyCompiler.Kind.PIPE&&node>=0&&graph.reservoirs().get(node).junction();
        double divisor=junction?1:Math.max(1,ids.size());
        var total=new Sum(components);var metrics=new ArrayList<FluidView.PipeConnection>();boolean reversal=false;
        double netMass=0,netMoles=0;
        for(long id:ids){
            var pipe=pipes.get(id);var t=transfers.get(id);
            double mass=0,volume=0;boolean reverse=false;
            if(t!=null){
                mass=Math.abs(t.netMassKg());
                volume=volume(t.forward())+volume(t.reverse());reverse=t.netMassKg()<0;
                reversal|=t.forward().massKg()>0&&t.reverse().massKg()>0;
                if(junction){
                    // Out of the junction: forward where it is the pipe's first end, reverse where its second.
                    double sign=pipe.first()==node?1:pipe.second()==node?-1:0;
                    if(sign>0)total.add(t.forward(),1);
                    else if(sign<0)total.add(t.reverse(),1);
                    netMass+=Math.max(0,sign*t.netMassKg());netMoles+=Math.max(0,sign*t.netMoles());
                }else{
                    total.add(t.forward(),1/divisor);total.add(t.reverse(),1/divisor);
                    netMass+=mass/divisor;netMoles+=Math.abs(t.netMoles())/divisor;
                }
            }
            double length=pipe.sections().stream().mapToDouble(PipeResistance.Geometry::length).sum();
            double difference=Math.abs(graph.reservoirs().get(pipe.first()).state().pressure()-graph.reservoirs().get(pipe.second()).state().pressure());
            metrics.add(new FluidView.PipeConnection(id,seconds>0?mass/seconds:0,
                seconds>0?volume/seconds/device.geometry().area():0,difference/length,reverse));
        }
        return new FluidView.PipeInfo(total.finish(),metrics,junction,reversal,null,netMass,netMoles);
    }
    /** Replace the single-interval speed with the server's previous-five-seconds bulk volume rate. */
    static FluidView.PipeInfo withBulkSpeed(FluidView.PipeInfo info,Map<Long,Double> volumeRates,double area) {
        var connections=info.connections().stream().map(c->new FluidView.PipeConnection(c.pipeId(),
            c.massRateKgPerSecond(),volumeRates.getOrDefault(c.pipeId(),0.0)/area,
            c.pressureDropPascalPerMetre(),c.reverse())).toList();
        return info.withConnections(connections);
    }
    /** The gross mass, kg, of a transfer: forward plus reverse. */
    static double mass(PipeTransfer transfer){return transfer.forward().massKg()+transfer.reverse().massKg();}
    static double volume(PipeTransfer.Stream stream){return Arrays.stream(stream.phaseVolumes()).sum()+stream.solids().volume();}
    private static final class Sum {
        private double mass;
        private final double[][] moles;
        private final double[] volumes=new double[3];
        private final SolidInventory.Accumulator solids=new SolidInventory.Accumulator();
        Sum(int count){moles=new double[3][count];}
        void add(PipeTransfer.Stream stream,double weight){
            mass+=stream.massKg()*weight;var n=stream.phaseMoles();var v=stream.phaseVolumes();
            for(int p=0;p<3;p++){volumes[p]+=v[p]*weight;for(int c=0;c<moles[p].length;c++)moles[p][c]+=n[p][c]*weight;}
            solids.add(stream.solids(),weight);
        }
        PipeTransfer.Stream finish(){return new PipeTransfer.Stream(mass,moles,volumes,solids.finish());}
    }
    /** Ephemeral, server-thread-owned transport history. Never advances process state or survives topology changes. */
    static final class SpeedWindow {
        private static final long TICKS = 100;
        private static final double SECONDS = 5.0;
        private record Span(long start, long end, Map<Long, Double> volumePerTick) {}
        private final ArrayDeque<Span> spans = new ArrayDeque<>();
        private long cachedAt = Long.MIN_VALUE;
        private Map<Long, Double> cached = Map.of();
        /**
         * Each pipe's gross volume, m³, and mass, kg (forward plus reverse), over every interval accepted since {@link #origin}, through
         * {@link #through}: a level loop's totaliser of its valve (code base review, LEVEL_LOOP_REVIEW.md option A2). State,
         * never a fact: it starts again with the window.
         */
        private final Map<Long, double[]> totals = new HashMap<>();
        private long origin = -1, through = -1;

        void accepted(long start, long end, List<PipeTransfer> transfers) {
            if (end <= start) throw new IllegalArgumentException("Empty transport interval");
            if (!spans.isEmpty() && start < spans.getLast().end())
                throw new IllegalArgumentException("Overlapping transport intervals");
            // A gap (an interval not booked here) breaks the totaliser: it starts again at this interval.
            if (origin < 0 || start != through) {
                totals.clear();
                origin = start;
            }
            var rates = new HashMap<Long, Double>();
            for (var transfer : transfers) {
                double volume = volume(transfer.forward()) + volume(transfer.reverse());
                rates.put(transfer.pipeId(), volume / (end - start));
                var total = totals.computeIfAbsent(transfer.pipeId(), id -> new double[2]);
                total[0] += volume;
                total[1] += mass(transfer);
            }
            through = end;
            spans.addLast(new Span(start, end, Map.copyOf(rates)));
            prune(end);
            cachedAt = Long.MIN_VALUE;
        }

        /** The tick the totaliser started from, or -1 before the first accepted interval. */
        long origin() {
            return origin;
        }

        /** The tick the totaliser stands at: the end of the last accepted interval, or -1. */
        long through() {
            return through;
        }

        /** Pipe {@code pipe}'s gross volume from {@link #origin} through {@link #through}, m³. */
        double total(long pipe) {
            var total = totals.get(pipe);
            return total == null ? 0 : total[0];
        }

        /** Pipe {@code pipe}'s gross mass from {@link #origin} through {@link #through}, kg. */
        double totalMass(long pipe) {
            var total = totals.get(pipe);
            return total == null ? 0 : total[1];
        }

        /** Accepted gross volume within the previous 100 online ticks, divided by five seconds.
         * Partial intervals use their recorded interval-average rate; missing/startup history contributes zero. */
        Map<Long, Double> volumeRates(long onlineTick) {
            if (cachedAt == onlineTick) return cached;
            prune(onlineTick);
            var result = new HashMap<Long, Double>();
            for (var span : spans) {
                long overlap = Math.min(onlineTick, span.end()) - Math.max(onlineTick - TICKS, span.start());
                if (overlap > 0) span.volumePerTick().forEach((pipe, rate) ->
                    result.merge(pipe, rate * overlap / SECONDS, Double::sum));
            }
            cached = Map.copyOf(result);
            cachedAt = onlineTick;
            return cached;
        }

        private void prune(long end) {
            while (!spans.isEmpty() && spans.getFirst().end() <= end - TICKS) spans.removeFirst();
        }
    }

    // ---- a sight glass: a display-only reduction of accepted transport; no inventory, equilibrium or optical model is calculated ----
    /**
     * {@code speed}: the liquid's speed along {@code flowDirection}, m/s, held as the wire carries it: one unsigned byte in
     * steps of {@link #SPEED_STEP} (0 to 5.1 m/s, faster reads as 5.1; the bubbles' fastest crossing is reached well below).
     */
    public record SightGlass(int argb,int bubbles,PhysicalFluidTopology.Direction flowDirection,double speed) {
        public static final double SPEED_STEP=.02;
        public static final SightGlass CLEAR=new SightGlass(0,0,null);
        public SightGlass{
            if(bubbles<0||bubbles>255||(argb>>>24==0&&(bubbles!=0||flowDirection!=null))||(bubbles>0&&flowDirection==null)||!(speed>=0)||(flowDirection==null&&speed!=0))throw new IllegalArgumentException("Invalid sight glass display");
            speed=speedOf(speedByte(speed));
        }
        public SightGlass(int argb,int bubbles,PhysicalFluidTopology.Direction flowDirection){this(argb,bubbles,flowDirection,0);}
        public static int speedByte(double speed){return (int)Math.min(255,Math.round(speed/SPEED_STEP));}
        public static double speedOf(int value){if(value<0||value>255)throw new IllegalArgumentException("Invalid sight glass speed");return value/50.0;}
    }

    /** Colour and illustrative multiphase motion; speed uses the existing five-online-second window. */
    public static SightGlass sightGlass(FluidView view,List<String> components,double[] weights,MaterialCatalog catalog,String packageId,List<PhysicalFluidTopology.View> mappings) {
        return sightGlass(view,components,weights,catalog,packageId,mappings,Double.NaN);
    }
    /**
     * The glass of {@code view} whose moved stream is one dense fluid of liquid-like weight {@code dense} on the server's own
     * state ({@code FluidWorldAuthority.denseWeight}; NaN for any other stream: the slots' volumes, as before). One dense fluid
     * has no interface and makes no bubbles: the glass is the whole stream's liquid colour with its opacity times
     * {@code dense}, clear at or below reduced density 0.5 (the gas's reading), the liquid slot's colour from 1, where the
     * stream sits in that slot and {@code dense} is 1 (P2 of batch 2026-11-16-supercritical-followups, item 7).
     */
    public static SightGlass sightGlass(FluidView view,List<String> components,double[] weights,MaterialCatalog catalog,String packageId,List<PhysicalFluidTopology.View> mappings,double dense) {
        var info=view.pipeInfo();
        if(info==null||info.connections().stream().noneMatch(c->c.velocityMetresPerSecond()>0))return SightGlass.CLEAR;
        var moved=info.contents();var volumes=moved.phaseVolumes();
        if(dense>=0) {
            double all=volumes[0]+volumes[1]+volumes[2];if(!(all>0))return SightGlass.CLEAR;
            var phases=moved.phaseMoles();double[] fluid=new double[components.size()];
            for(int c=0;c<fluid.length;c++)fluid[c]=phases[0][c]+phases[1][c]+phases[2][c];
            int full=turbid(TankDisplay.mix(fluid,components,weights,catalog,packageId),new double[]{all,0,0},moved.solids().volume());
            int alpha=(int)Math.round((full>>>24)*Math.min(1,dense));
            var flow=flow(info,mappings);
            return alpha==0?SightGlass.CLEAR:new SightGlass(alpha<<24|full&0xFFFFFF,0,flow.direction(),flow.speed());
        }
        if(!(volumes[0]+volumes[1]>0))return SightGlass.CLEAR;
        var phases=moved.phaseMoles();double[] liquid=new double[components.size()];
        for(int c=0;c<liquid.length;c++)liquid[c]=phases[0][c]+phases[1][c];
        // Bubble density follows gas occupancy, r/(1+r) for gas/liquid ratio r; haze remains independent.
        var flow=flow(info,mappings);
        int bubbles=flow.direction()==null?0:bubbleStrength(volumes);
        return new SightGlass(turbid(TankDisplay.mix(liquid,components,weights,catalog,packageId),volumes,moved.solids().volume()),bubbles,flow.direction(),flow.speed());
    }
    /** Accepted graph direction, resolved at this physical section rather than between distant graph endpoints. */
    static PhysicalFluidTopology.Direction flowDirection(FluidView.PipeInfo info,List<PhysicalFluidTopology.View> mappings){return flow(info,mappings).direction();}
    /** The section's flow: the direction above and the speed of the same connection, m/s (0 with no direction). */
    record Flow(PhysicalFluidTopology.Direction direction,double speed){}
    static Flow flow(FluidView.PipeInfo info,List<PhysicalFluidTopology.View> mappings){
        double speed=0;PhysicalFluidTopology.Direction direction=null;
        for(var connection:info.connections())if(connection.velocityMetresPerSecond()>speed)
            for(var mapping:mappings)if(mapping.pipeId()==connection.pipeId()&&Double.isFinite(mapping.tap())&&mapping.flowDirection()!=null){
                speed=connection.velocityMetresPerSecond();
                direction=connection.reverse()?PhysicalFluidTopology.opposite(mapping.flowDirection()):mapping.flowDirection();
                break;
            }
        return new Flow(direction,direction==null?0:speed);
    }
    static int bubbleStrength(double[] volumes){
        double liquid=volumes[0]+volumes[1];
        return liquid>0&&volumes[2]>0?Math.max(1,(int)Math.round(255*(volumes[2]/(liquid+volumes[2])))):0;
    }

    /** Presentation policy, also used by the offline render sheets; does not change material appearances or physics. */
    static int turbid(int base,double[] volumes,double solids) {
        if(!(volumes[0]+volumes[1]>0))return 0;
        double haze=haze(volumes,solids),white=.25*haze;
        int alpha=Math.max(200,base>>>24);
        alpha=(int)Math.round(alpha+(255-alpha)*haze);
        return alpha<<24|whiten(base>>16&255,white)<<16|whiten(base>>8&255,white)<<8|whiten(base&255,white);
    }

    private static double haze(double[] volumes,double solids){
        double total=volumes[0]+volumes[1]+volumes[2]+solids,squares=0;
        for(double volume:volumes){double fraction=volume/total;squares+=fraction*fraction;}
        double fraction=solids/total;return Math.clamp(2*(1-squares-fraction*fraction),0,1);
    }

    private static int whiten(int channel,double amount){return (int)Math.round(channel+(255-channel)*amount);}

    /** A pump's accepted operating condition on its status line, presented without changing its island's solver status;
     * {@code delivered} as for {@link #shortfall}. */
    static String pumpStatus(String islandStatus,FlowControl.Mover pump,FlowControl.Mode mode,String inletReason,double delivered) {
        String condition=switch(mode) {
            case MOVER_LAW->{String shortfall=shortfall(pump,mode,delivered);yield shortfall.isEmpty()?"pump running":"ERROR: "+shortfall;}
            case PUMP_SUCTION_LIMIT->"ERROR: pump cavitating: suction pressure limit reached";
            case INLET_WRONG_PHASE->inletReason.isBlank()?"ERROR: pump inlet is dry or has the wrong phase":inletReason;
            case CLOSED->pump.targetVolumeFlow()==0?"pump off":"ERROR: pump cannot drive forward flow";
            default->throw new IllegalArgumentException("Invalid pump operating mode: "+mode);
        };
        return condition.startsWith("ERROR:")?condition+" / "+islandStatus:islandStatus+" / "+condition;
    }
    /**
     * A set-flow mover on its law delivers its set flow until its relief lifts or a velocity cap holds it (batch
     * 2026-11-03-rotating-machinery, form F2b); {@code delivered} is the share of its set flow it moved, NaN for a machine,
     * which has none. Below what rounds to 100 % the requested flow is unavailable, and this says so; empty otherwise.
     */
    static String shortfall(FlowControl.Mover mover,FlowControl.Mode mode,double delivered) {
        return mode==FlowControl.Mode.MOVER_LAW&&delivered<.995
                ?String.format(Locale.ROOT,"%s delivers %.0f %% of its set flow; requested flow unavailable",mover.deviceName(),100*Math.max(0,delivered)):"";
    }
}
