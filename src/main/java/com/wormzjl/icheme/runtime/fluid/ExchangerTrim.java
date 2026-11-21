package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Construction facts used to bind an exchanger's physical split and mix. No chunk or block-entity reads. */
record ExchangerTrim(long feed, PhysicalFluidTopology.Direction feedFace, long product,
                     PhysicalFluidTopology.Direction productFace, long valve, boolean available, long exchangerValve) {
    record Tie(ExchangerRelay.FlowTap flow,int node) {}

    static @Nullable Tie tie(long device,PhysicalFluidTopology.Direction face,boolean inlet,
                             PassiveNetwork graph,List<PhysicalFluidTopology.View> views) {
        if(device==0)return null;
        for(var view:views) {
            if(view.flowDirection()==null)continue;
            for(var pipe:graph.pipes()) {
                if(pipe.id()!=view.pipeId())continue;
                if(graph.reservoirs().get(pipe.first()).id()==device&&view.flowDirection()==face)
                    return new Tie(new ExchangerRelay.FlowTap(pipe.id(),!inlet),pipe.first());
                if(graph.reservoirs().get(pipe.second()).id()==device&&PhysicalFluidTopology.opposite(view.flowDirection())==face)
                    return new Tie(new ExchangerRelay.FlowTap(pipe.id(),inlet),pipe.second());
                break;
            }
        }
        return null;
    }

    record Owned(PhysicalFluidTopology.Position origin, ExchangerBypass side, ExchangerBypassRoute route,
                 List<Long> pipes, UUID meter) {

        static @Nullable Owned from(PhysicalFluidTopology.Position origin, WorldTopologyLedger.Structure structure) {
            var route=ExchangerBypassRoute.of(structure.shape());
            if(route==null||structure.bypassMeter()==null||structure.bypassPipes().size()!=route.pipes().size())return null;
            return new Owned(origin,structure.shape().exchangerBypass(),route,structure.bypassPipes(),structure.bypassMeter());
        }

        PhysicalFluidTopology.Position at(com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell cell) {
            return new PhysicalFluidTopology.Position(origin.dimension(),origin.x()+cell.x(),origin.y()+cell.y(),origin.z()+cell.z());
        }

        long tee(PhysicalFluidTopology.Position at, PhysicalFluidTopology.Direction face) {
            if(at.equals(at(route.feed()))&&face==direction(route.feedFace()))return pipes.getFirst();
            if(at.equals(at(route.product()))&&face==direction(route.productFace()))return pipes.getLast();
            return 0;
        }

        ExchangerTrim bind(FluidWorldAuthority world,long fitted) {
            long feed=0,product=0,valve=0;
            int cv1=route.exchangerValveIndex();
            long exchangerValve=cv1<0?0:pipes.get(cv1);
            boolean intact=true;
            for(int i=0;i<pipes.size();i++) {
                var pipe=route.pipes().get(i);
                var cell=pipe.cell();
                var id=pipes.get(i);
                var record=world.registrations().get(id);
                var intended=at(cell);
                if(record==null||record.device().held()||record.device().suspendedBy()!=0||!record.device().position().equals(intended)) {
                    intact=false;
                    continue;
                }
                var device=record.device();
                if(cell.equals(route.split()))feed=id;
                if(cell.equals(route.mixer()))product=id;
                if(i==route.valveIndex()) {
                    if(device.control() instanceof FlowControl.ControlValve)valve=id;
                    intact &= meteredValve(world,device,pipe,meter);
                } else if(i==cv1) {
                    intact &= meteredValve(world,device,pipe,null);
                }
                if(device.joints()!=pipe.joints()||device.cutoff()==PhysicalFluidTopology.Cutoff.CLOSED
                        ||!Objects.equals(world.registry.owner(fitted),world.registry.owner(id)))intact=false;
            }
            return new ExchangerTrim(feed,direction(route.splitFeedFace()),product,direction(route.mixerProductFace()),valve,
                    intact&&feed>0&&product>0&&valve>0&&world.registry.owner(fitted)!=null,exchangerValve);
        }

        private static boolean meteredValve(FluidWorldAuthority world,PhysicalFluidTopology.Device device,
                                            ExchangerBypassRoute.Pipe pipe,@Nullable UUID requiredMeter) {
            if(!(device.control() instanceof FlowControl.ControlValve law)||law.bare()||device.facing()!=direction(pipe.facing())
                    ||requiredMeter!=null&&!requiredMeter.equals(law.sensor()))return false;
            return world.instruments().sensors(device.id()).stream()
                    .anyMatch(s->s.instance().equals(law.sensor())&&s.kind()==Sensor.Kind.FLOW);
        }

        private static PhysicalFluidTopology.Direction direction(Face face) {
            return PhysicalFluidTopology.Direction.valueOf(face.name());
        }
    }
}
