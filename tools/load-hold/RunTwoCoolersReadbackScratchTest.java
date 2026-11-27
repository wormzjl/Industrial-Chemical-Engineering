package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * SCRATCH (tmp/world-run-2/readback, never committed): world run 2's save (online tick 7,627). Prints, asserts nothing:
 * the three pumparound coolers' utility sides, partners and stores, and each tube side's enthalpy rise against its HEAT
 * boundaries, with E-101's two sides and H-102's coils as controls (brief READBACK-COOLERS.md).
 */
class RunTwoCoolersReadbackScratchTest {
    static String where(WorldTopologyLedger.Snapshot w,long id){var r=w.active().get(id);return r==null?"-":r.device().kind()+"@"+r.device().position().x()+","+r.device().position().y()+","+r.device().position().z();}
    static String f(double v){return String.format(Locale.ROOT,"%.6g",v);}

    @Test void readBack() throws Exception {
        var time=SimulationTime.of(4);
        var model=FluidTestSupport.networkModel().withTime(time);
        var folder=Path.of(System.getProperty("user.dir"),"tmp","world-run-2","world","data");
        var loaded=FluidSavedData.read(FluidCheckpointStore.directory(folder,Runnable::run,false),key->key.on(model)).orElseThrow();
        var world=loaded.world().orElseThrow();
        var islands=loaded.checkpoint().islands();
        // A. The world.
        System.out.println("RC A tick="+world.onlineTick()+" islands="+islands.size()+" cycle_s="+f(time.seconds(100)));
        for(var e:islands){var s=e.snapshot();System.out.println("RC A island="+s.id()+" committed="+s.clock().committedTick()+" cadence="+s.clock().cadenceTicks()+" status="+s.status());}
        // C. Every heat side.
        var heatSides=new ArrayList<Long>();
        for(var r:world.active().values()){var h=r.device().heat();if(h==null)continue;heatSides.add(r.device().id());
            System.out.println("RC C side id="+r.device().id()+" "+where(world,r.device().id())+" unit="+h.unit()+" side="+h.side()+" area="+f(h.area())+" partner="+h.partner()
                    +" transit_J="+f(h.transitJoule())+" control="+h.control()+" suspendedBy="+r.device().suspendedBy());}
        var transits=world.heatTransits();
        System.out.println("RC C heatTransits="+transits);
        var tubes=new LinkedHashMap<Long,String>();
        for(var c:world.columns().values()){
            // B. The column.
            var t=c.totals();
            System.out.println("RC B column="+c.id()+" running="+c.running()+" reboiler_J="+f(t.reboiler())+" condenser_J="+f(t.condenser())+" pumparounds_J="+f(t.pumparounds()));
            System.out.println("RC B utilities.pumparounds="+c.utilities().pumparounds()+" size="+c.utilities().pumparounds().size()+" reboiler="+c.utilities().reboiler());
            System.out.println("RC B members.pumparounds="+c.members().pumparounds()+" size="+c.members().pumparounds().size());
            var sp=c.setpoints();double[] per=sp.pumparoundsPerFeed();double cycle=time.seconds(100);
            for(int j=0;j<per.length;j++){double w=per[j]*sp.designFeedRate();
                System.out.println("RC B pumparound="+j+" set_W="+f(w)+" cycle_J="+f(w*cycle)+" hold_J="+f(12*w*cycle));
                // D. Its utility sides.
                for(long side:c.utilities().pumparound(j)){
                    var r=world.active().get(side);
                    if(r==null){System.out.println("RC D pumparound="+j+" side="+side+" registered=false");continue;}
                    var h=r.device().heat();long partner=h==null?0:h.partner();var pr=partner==0?null:world.active().get(partner);
                    var ph=pr==null?null:pr.device().heat();
                    long key=PhysicalFluidTopology.sideIdentity(Math.min(side,partner));
                    double store=transits.getOrDefault(key,0.);
                    System.out.println("RC D pumparound="+j+" side="+side+" "+where(world,side)+" registered=true heat_side="+(h==null?"-":h.side())+" partner="+partner+" "+where(world,partner)
                            +" partner_side="+(ph==null?"-":ph.side())+" partner_points_back="+(ph!=null&&ph.partner()==side)+" partner_suspendedBy="+(pr==null?"-":pr.device().suspendedBy())
                            +" key="+key+" store_J="+f(store)+" store_cycles="+f(store/(Math.abs(w)*cycle)));
                    tubes.put(side,"pumparound "+j);if(partner!=0)tubes.put(partner,"pumparound "+j+" partner");
                }
            }
        }
        // The controls and every other heat side (E-101, H-102 and the rest), after the pumparounds'.
        for(long id:heatSides){var h=world.active().get(id).device().heat();tubes.putIfAbsent(id,"side "+h.unit());}
        // E. Each side's own pipe in its island.
        for(var entry:tubes.entrySet()){long side=entry.getKey();long pipeId=PhysicalFluidTopology.sideIdentity(side);
            var r=world.active().get(side);long partner=r==null||r.device().heat()==null?0:r.device().heat().partner();
            boolean found=false;
            for(var e:islands){var s=e.snapshot();var g=s.graph();
                for(int k=0;k<g.pipes().size();k++){var pipe=g.pipes().get(k);if(pipe.id()!=pipeId)continue;found=true;
                    var a=g.reservoirs().get(pipe.first()).state();var b=g.reservoirs().get(pipe.second()).state();
                    double ha=a.mass()>0?a.enthalpy()/a.mass():Double.NaN,hb=b.mass()>0?b.enthalpy()/b.mass():Double.NaN;
                    var last=s.lastResult().orElse(null);
                    double flow=last==null?Double.NaN:last.averageMassFlows()[k];
                    System.out.println("RC E "+entry.getValue()+" side="+side+" "+where(world,side)+" island="+s.id()+" committed="+s.clock().committedTick()+" status="+s.status()
                            +" pipe="+k+" first="+pipe.first()+" second="+pipe.second());
                    System.out.println("RC E   first T="+f(a.temperature())+"K P="+f(a.pressure()/1e3)+"kPa h="+f(ha)+"J/kg  second T="+f(b.temperature())+"K P="+f(b.pressure()/1e3)+"kPa h="+f(hb)+"J/kg");
                    System.out.println("RC E   flow="+f(flow)+"kg/s flow*(h2-h1)="+f(flow*(hb-ha)/1e3)+"kW flow*(h1-h2)="+f(flow*(ha-hb)/1e3)+"kW heat="+pipe.heat());
                    if(last==null){System.out.println("RC E   last=-");continue;}
                    double sec=last.advancedSeconds();
                    System.out.println("RC E   advancedSeconds="+f(sec));
                    var ids=Set.of(pipeId,side,partner,PhysicalFluidTopology.sideIdentity(partner));
                    for(var bt:last.boundaries())if(bt.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&ids.contains(bt.nodeId()))
                        System.out.println("RC E   HEAT nodeId="+bt.nodeId()+" J="+f(bt.totalEnergyJoule())+" kW="+f(sec>0?bt.totalEnergyJoule()/sec/1e3:Double.NaN));
                }
            }
            if(!found)System.out.println("RC E "+entry.getValue()+" side="+side+" pipe="+pipeId+" in no island");
        }
    }
}
