package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.NORTH;

/** Scratch probe (removed before the commit): random builds, breaks and generator edits on a small grid, looking for the
 * 0.43.0 crash "Water in a phase of a list without water" thrown from a topology change's carry. */
class WetDryCarryProbeTest {
    private static FluidDeviceSpec water(double p){return new FluidDeviceSpec(1,300,p,FluidDeviceSpec.water(EventPathWorld.CATALOG).composition());}
    private static FluidDeviceSpec methane(EventPathWorld w,double p) {
        var n=new double[w.model.componentCount()];n[w.model.components().indexOf("Nitrogen")]=.5;n[w.model.components().indexOf("Methane")]=.5;
        return new FluidDeviceSpec(1,300,p,n);
    }
    @Test void probe() {
        int seeds=Integer.getInteger("probe.seeds",150),steps=Integer.getInteger("probe.steps",50);
        int crashes=0,others=0;
        for(int seed=1;seed<=seeds;seed++) {
            var r=new Random(seed);var w=new EventPathWorld();var placed=new LinkedHashMap<Long,int[]>();var generators=new ArrayList<Long>();
            var log=new ArrayList<String>();var taken=new HashSet<String>();
            try {
                for(int step=0;step<steps;step++) {
                    int a=r.nextInt(100);
                    if(a<45||placed.size()<4) {
                        int x=r.nextInt(6),z=r.nextInt(4);if(!taken.add(x+","+z))continue;
                        int k=r.nextInt(100);Kind kind=k<60?Kind.PIPE:k<72?Kind.RESERVOIR:k<88?Kind.GENERATOR:Kind.VOID;
                        FluidDeviceSpec spec=kind==Kind.GENERATOR?(r.nextBoolean()?water(2e5+r.nextInt(3)*1e5):methane(w,2e5+r.nextInt(3)*1e5)):null;
                        long id=w.place(x,0,z,kind,NORTH,EventPathWorld.defaultControl(kind),spec,.05);
                        placed.put(id,new int[]{x,z});if(kind==Kind.GENERATOR)generators.add(id);
                        log.add("t"+w.ledger.onlineTick()+" place "+kind+" "+x+","+z+(spec==null?"":" "+(spec.composition()[spec.composition().length-1]>0?"water":"methane"))+" id="+id);
                    } else if(a<70) {
                        var ids=new ArrayList<>(placed.keySet());long id=ids.get(r.nextInt(ids.size()));var at=placed.remove(id);taken.remove(at[0]+","+at[1]);generators.remove(id);
                        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id,null)),w.ledger.nextIdentity(),null);
                        log.add("t"+w.ledger.onlineTick()+" remove "+at[0]+","+at[1]+" id="+id);
                    } else if(!generators.isEmpty()) {
                        long id=generators.get(r.nextInt(generators.size()));var reg=w.registry.registrations().get(id);if(reg==null)continue;
                        boolean wet=r.nextBoolean();var spec=wet?water(2e5+r.nextInt(3)*1e5):methane(w,2e5+r.nextInt(3)*1e5);
                        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(reg.device(),spec,reg.revision()+1))),w.ledger.nextIdentity(),null);
                        log.add("t"+w.ledger.onlineTick()+" edit generator id="+id+" to "+(wet?"water":"methane"));
                    }
                    int ticks=1+r.nextInt(r.nextInt(4)==0?200:20);
                    for(int t=0;t<ticks;t++)w.tick();
                }
            } catch(Throwable e) {
                String m=String.valueOf(e.getMessage());
                if(m.contains("list without water")) {
                    crashes++;
                    System.out.println("PROBE_CRASH seed="+seed+" "+e);
                    for(var line:log)System.out.println("PROBE_CRASH   "+line);
                    var trace=e.getStackTrace();for(int i=0;i<Math.min(14,trace.length);i++)System.out.println("PROBE_CRASH     at "+trace[i]);
                } else {
                    others++;System.out.println("PROBE_OTHER seed="+seed+" "+e);
                }
            }
        }
        System.out.println("PROBE_SUMMARY seeds="+seeds+" crashes="+crashes+" others="+others);
    }
}
