package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Common atmospheric boundary for Newton, conservative reconstruction and accepted presentation. */
public final class TowerExchange {
    private TowerExchange() {}
    /** Every tower's rates at {@code states}, {@code flows} and the phase draws {@code draws} (null: every end draws its bulk), by node identity. */
    static Map<Long,Rates> readings(PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,double[][] draws,FluidThermodynamics model){
        Map<Long,Rates> result=null;
        for(int node=0;node<graph.reservoirs().size();node++)if(graph.reservoirs().get(node).inventory().tower()!=null){
            if(result==null)result=new HashMap<>();
            result.put(graph.reservoirs().get(node).id(),at(graph,node,states,flows,draws,model));
        }
        return result==null?Map.of():result;
    }
    /** At rest nothing arrives: each tower's draught, fans and basin surface alone. */
    static Map<Long,Rates> atRest(PassiveNetwork graph,FluidThermodynamics model){
        boolean tower=false;for(var node:graph.reservoirs())tower|=node.inventory().tower()!=null;
        if(!tower)return Map.of();
        return readings(graph,graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),new double[graph.pipes().size()],null,model);
    }
    /**
     * What leaves for the air (the fill's result: the arriving gas, the nozzle's vapour, the fill's exchange) and the
     * basin surface's heat; only the spray exchanges mass. {@code inletFlow}: the liquid the sprays bring, kg/s.
     */
    public record Rates(TowerTransfer.Result fill,double surfaceWatt,double inletTemperature,double inletFlow,String status) {
        public Rates {
            Objects.requireNonNull(fill);Objects.requireNonNull(status);
            for(double value:new double[]{surfaceWatt,inletTemperature,inletFlow})
                if(!Double.isFinite(value))throw new IllegalArgumentException("Nonfinite tower reading");
        }
        /** Component {@code c}'s loss to the air, kg/s (a gain negative). */
        public double loss(int c){return fill.loss(c);}
        /** The net mass the stream loses to the air, kg/s. */
        public double massLoss(){return fill.evaporation();}
        /** Water's loss to the air, kg/s. */
        public double waterLoss(){return fill.waterLoss();}
        public double energyWatt(){return fill.energyWatt()+surfaceWatt;}
        public double coolingDutyWatt(){return fill.dutyWatt()+surfaceWatt;}
    }
    /**
     * The stream the sprays deliver to {@code node} (COOLING_TOWER_PLAN.md 3.1), at {@code states} and {@code flows}:
     * per spray edge the stream its donor end draws, {@code draws[edge]} (D11's six mass flows) or the donor's bulk where
     * that is null; the pinned phases read on the step's start state, the graph's.
     */
    static TowerTransfer.Stream stream(PassiveNetwork graph,int node,List<FluidThermodynamics.State> states,double[] flows,double[][] draws,FluidThermodynamics model) {
        var stream=TowerTransfer.Stream.none(model.componentCount());
        for(int edge=0;edge<flows.length;edge++){
            var pipe=graph.pipes().get(edge);boolean first=pipe.first()==node;
            if(!first&&pipe.second()!=node||pipe.portAt(node)!=PassiveNetwork.PhasePort.SPRAY)continue;
            double incoming=first?-flows[edge]:flows[edge];int donor=first?pipe.second():pipe.first();
            if(!(incoming>0)||!(states.get(donor).mass()>0))continue;
            stream=stream.plus(TowerTransfer.Stream.of(model,incoming,draws==null?null:draws[edge],states.get(donor),graph.reservoirs().get(donor).state()));
        }
        return stream;
    }
    public static Rates at(PassiveNetwork graph,int node,List<FluidThermodynamics.State> states,double[] flows,double[][] draws,FluidThermodynamics model) {
        return at(graph,node,states.get(node).temperature(),stream(graph,node,states,flows,draws,model),model);
    }
    /**
     * One tower's last two exchanges in one pass's equations (batch 2026-12-23-codebase-optimization): of the last
     * whole-island residual, and of the last Jacobian column. An exchange is a function of the delivered stream and the
     * basin's temperature alone ({@link #at(PassiveNetwork,int,double,TowerTransfer.Stream,FluidThermodynamics)}; the tower
     * and whether its basin holds anything are the graph's), so where both stand to the bit it is the same exchange: the
     * columns of the basin's own amounts, and of every connection and neighbour that is no spray, read the residual's.
     */
    static final class Reading {
        private final TowerTransfer.Stream[] streams=new TowerTransfer.Stream[2];
        private final double[] basins=new double[2];
        private final Rates[] rates=new Rates[2];
        /** {@link TowerExchange#at(PassiveNetwork,int,List,double[],double[][],FluidThermodynamics)}, kept as the residual's
         * where {@code whole}, else as the column's. */
        Rates at(PassiveNetwork graph,int node,List<FluidThermodynamics.State> states,double[] flows,double[][] draws,FluidThermodynamics model,boolean whole) {
            double basin=states.get(node).temperature();var stream=stream(graph,node,states,flows,draws,model);
            for(int i=0;i<2;i++)if(rates[i]!=null&&Double.compare(basins[i],basin)==0&&streams[i].same(stream))return rates[i];
            var read=TowerExchange.at(graph,node,basin,stream,model);
            int slot=whole?0:1;streams[slot]=stream;basins[slot]=basin;rates[slot]=read;
            return read;
        }
    }
    /** The same spray boundary for steady throughflow, with the feed state expressed per second and no stored basin. */
    public static Rates spray(FluidThermodynamics model,CoolingTower tower,FluidThermodynamics.State feed) {
        var inlet=feed.mass()>0?TowerTransfer.Stream.of(model,feed.mass(),null,feed,feed):TowerTransfer.Stream.none(model.componentCount());
        return exchange(tower,feed.temperature(),inlet,model,0);
    }
    /** {@code node}'s rates for the delivered {@code stream}, its basin at {@code basinTemperature}. */
    static Rates at(PassiveNetwork graph,int node,double basinTemperature,TowerTransfer.Stream stream,FluidThermodynamics model) {
        var basin=graph.reservoirs().get(node);var tower=basin.inventory().tower();
        return exchange(tower,basinTemperature,stream,model,basin.empty()?0:TowerTransfer.surfaceWatt(tower,basinTemperature));
    }
    private static Rates exchange(CoolingTower tower,double basinTemperature,TowerTransfer.Stream stream,FluidThermodynamics model,double surfaceWatt) {
        double inlet=stream.liquidMass(),temperature=inlet>0?stream.temperature():basinTemperature;
        var prepared=TowerTransfer.prepare(model,stream);
        boolean target=tower.mode()==CoolingTower.Mode.TARGET_TEMPERATURE;
        // Fans without power stand (W5, fanLimit 0): the tower runs on its stack draught alone.
        double speed=tower.fanSpeed(target&&inlet>0&&tower.fanLimit()>0?TowerTransfer.targetSpeed(model,tower,prepared,basinTemperature):0);
        var fill=TowerTransfer.spray(model,tower,prepared,basinTemperature,speed);
        String status=target&&inlet>0&&Math.abs(fill.outletTemperature()-tower.setPoint())>.1?"TARGET_LIMIT: leaving-liquid temperature target unavailable"
            :inlet==0?"NO_SPRAY: basin surface exchange only":"RUNNING";
        return new Rates(fill,surfaceWatt,temperature,inlet,status);
    }
}
