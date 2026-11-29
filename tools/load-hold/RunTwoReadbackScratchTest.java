package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * SCRATCH (tmp/world-run-2/readback, never committed): world run 2's saved world (state 56, saved at 6,809). Prints, asserts nothing:
 * (1) the island from the charge pump's discharge to V-101's crude port, node by node along the path, each pipe's flow and
 * the drop across it; (2) the column's saved state: its table's reference and tick (a job is not saved).
 */
class RunTwoReadbackScratchTest {
    static double density(FluidThermodynamics.State s){return s.volume()>0?s.mass()/s.volume():Double.NaN;}
    static String where(WorldTopologyLedger.Snapshot w,long id){var r=w.active().get(id);return r==null?"-":r.device().kind()+"@"+r.device().position().x()+","+r.device().position().y()+","+r.device().position().z();}

    @Test void readBack() throws Exception {
        var time=SimulationTime.of(4);
        var model=FluidTestSupport.networkModel().withTime(time);
        var folder=Path.of(System.getProperty("user.dir"),"tmp","world-run-2","world","data");
        var loaded=FluidSavedData.read(FluidCheckpointStore.directory(folder,Runnable::run,false),key->key.on(model)).orElseThrow();
        var world=loaded.world().orElseThrow();
        System.out.println("RB events="+world.events().size());for(var e:loaded.checkpoint().islands()){var sn=e.snapshot();System.out.println("RB island="+sn.id()+" committed="+sn.clock().committedTick()+" status="+sn.status());}
        System.out.println("RB tick="+world.onlineTick()+" desalters="+world.desalters().size()+" columns="+world.columns().size()+" islands="+loaded.checkpoint().islands().size());
        for(var u:world.desalters().values()){
            long crude=DesalterCut.identity(u.id(),DesalterCut.Nozzle.CRUDE,true);
            System.out.println("RB desalter="+u.id()+" "+where(world,u.id())+" crude_port="+crude);
            for(var e:loaded.checkpoint().islands()){var s=e.snapshot();var g=s.graph();
                int port=-1;for(int i=0;i<g.reservoirs().size();i++)if(g.reservoirs().get(i).id()==crude)port=i;
                if(port<0)continue;
                var last=s.lastResult().orElse(null);
                System.out.println("RB charge island="+s.id()+" committed="+s.clock().committedTick()+" cadence="+s.clock().cadenceTicks()+" status="+s.status()+" nodes="+g.reservoirs().size()+" pipes="+g.pipes().size());
                // Every node, then the path from the mover's discharge to the port.
                for(int i=0;i<g.reservoirs().size();i++){var r=g.reservoirs().get(i);var st=r.state();
                    System.out.println(String.format(Locale.ROOT,"RB node %d id=%d %s z=%.2f P=%.2fkPa T=%.2fK rho=%.1f %s",i,r.id(),r.kind(),r.elevation(),st.pressure()/1e3,st.temperature(),density(st),where(world,r.id())));}
                int mover=-1;
                var adj=new HashMap<Integer,List<Integer>>();
                for(int k=0;k<g.pipes().size();k++){var p=g.pipes().get(k);
                    adj.computeIfAbsent(p.first(),x->new ArrayList<>()).add(k);adj.computeIfAbsent(p.second(),x->new ArrayList<>()).add(k);
                    double len=0;for(var sec:p.sections())len+=sec.length();
                    System.out.println(String.format(Locale.ROOT,"RB pipe %d id=%d %d->%d control=%s heat=%s sections=%d length=%.2fm bore=%.3f avg=%.5g kg/s %s",k,p.id(),p.first(),p.second(),
                            p.control().getClass().getSimpleName(),p.heat()==null?"-":p.heat().getClass().getSimpleName(),p.sections().size(),len,p.sections().isEmpty()?0:p.sections().get(0).diameter(),
                            last==null?Double.NaN:last.averageMassFlows()[k],where(world,p.id())));
                    if(p.control() instanceof FlowControl.Mover)mover=k;
                }
                if(mover<0){System.out.println("RB no mover in the charge island");continue;}
                var pm=g.pipes().get(mover);int start=pm.second();
                System.out.println("RB mover pipe="+mover+" control="+pm.control()+" suction_node="+pm.first()+" discharge_node="+start);
                // Breadth first from the discharge to the port.
                var prev=new HashMap<Integer,Integer>();var via=new HashMap<Integer,Integer>();var queue=new ArrayDeque<Integer>();queue.add(start);prev.put(start,-1);
                while(!queue.isEmpty()){int n=queue.poll();if(n==port)break;
                    for(int k:adj.getOrDefault(n,List.of())){if(k==mover)continue;var p=g.pipes().get(k);int o=p.first()==n?p.second():p.first();if(prev.containsKey(o))continue;prev.put(o,n);via.put(o,k);queue.add(o);}}
                if(!prev.containsKey(port)){System.out.println("RB no path from the discharge to the port");continue;}
                var path=new ArrayList<Integer>();for(int n=port;n!=-1;n=prev.get(n))path.add(0,n);
                double total=0,head=0;
                for(int j=1;j<path.size();j++){int a=path.get(j-1),b=path.get(j),k=via.get(b);var p=g.pipes().get(k);
                    var sa=g.reservoirs().get(a).state();var sb=g.reservoirs().get(b).state();
                    double drop=sa.pressure()-sb.pressure(),dz=g.reservoirs().get(b).elevation()-g.reservoirs().get(a).elevation(),rho=.5*(density(sa)+density(sb)),stat=rho*9.80665*dz;
                    double len=0;for(var sec:p.sections())len+=sec.length();
                    total+=drop;head+=stat;
                    System.out.println(String.format(Locale.ROOT,"RB path %d->%d pipe=%d control=%s heat=%s length=%.2fm bore=%.3f flow=%.4g kg/s drop=%.2fkPa static=%.2fkPa friction=%.2fkPa Ta=%.1f Tb=%.1f %s",a,b,k,
                            p.control().getClass().getSimpleName(),p.heat()==null?"-":p.heat().getClass().getSimpleName(),len,p.sections().isEmpty()?0:p.sections().get(0).diameter(),
                            last==null?Double.NaN:last.averageMassFlows()[k],drop/1e3,stat/1e3,(drop-stat)/1e3,sa.temperature(),sb.temperature(),where(world,p.id())));}
                System.out.println(String.format(Locale.ROOT,"RB path total drop=%.2fkPa static=%.2fkPa friction=%.2fkPa discharge=%.2fkPa port=%.2fkPa",total/1e3,head/1e3,(total-head)/1e3,
                        g.reservoirs().get(start).state().pressure()/1e3,g.reservoirs().get(port).state().pressure()/1e3));
            }
        }
        for(var c:world.columns().values()){
            for(var st:c.stations()){var r=st.device()==0?null:world.active().get(st.device());
                System.out.println(String.format(java.util.Locale.ROOT,"RB station port=%s index=%d device=%d registered=%s revision=%s ",st.port(),st.index(),st.device(),
                        r==null?"-":String.format(java.util.Locale.ROOT,"%.3fkPa",r.spec().pressure()/1e3),r==null?"-":String.valueOf(r.revision())));}
            var s=c.state();
            System.out.println("RB column="+c.id()+" running="+c.running()+" setpoints="+c.setpoints()+" state="+(s!=null));
            if(s==null)continue;
            var ref=s.table().reference();
            System.out.println(String.format(Locale.ROOT,"RB column table_tick=%d applied=%d solved_condenser_W=%.6g alpha=%.6g feed_T=%.3f feed_h=%.6g steam_ratios=%s steam_T=%s pumparound_ratios=%s",
                    s.tableTick(),s.applied(),s.solvedCondenser(),ref.alpha(),ref.feedTemperature(),ref.feedEnthalpy(),Arrays.toString(ref.steamRatios()),Arrays.toString(ref.steamTemperatures()),Arrays.toString(ref.pumparounds())));
            System.out.println("RB column reference setpoints="+ref.setpoints());
        }
    }
}
