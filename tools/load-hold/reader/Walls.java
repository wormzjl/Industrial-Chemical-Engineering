package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** SCRATCH: each heat side's saved wall facts (fouling, salt, coke) and registration revision in each pack. */
public final class Walls {
    public static void main(String[] args) throws Exception {
        var folder=Path.of(args[0]);
        var model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),"icheme:refinery").withTime(SimulationTime.of(4));
        var coreTag=net.minecraft.nbt.NbtIo.readCompressed(folder.resolve(FluidCheckpointStore.CORE_NAME),net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data");
        var core=FluidCheckpointCodec.readCore(coreTag);
        var byKey=new HashMap<FluidCheckpointCodec.PackageKey,FluidThermodynamics>();
        for(var p:core.packages())byKey.put(p.key(),p.key().on(model));
        for(int a=1;a<args.length;a++){long number=Long.parseLong(args[a].split("@")[0]),online=Long.parseLong(args[a].split("@")[1]);
            byte[] d=Files.readAllBytes(folder.resolve(FluidCheckpointStore.UNIT_DIRECTORY).resolve("fluid-"+number+".pack"));var b=ByteBuffer.wrap(d);
            var offsets=new ArrayList<Integer>();
            for(int o=16;o+30<=d.length;o++)if(b.getInt(o)==FluidCheckpointCodec.UNIT_MAGIC&&d[o+4]==FluidCheckpointCodec.UNIT_ENVELOPE)offsets.add(o);
            for(int n=0;n<offsets.size();n++){int o=offsets.get(n),len=(n+1<offsets.size()?offsets.get(n+1):d.length)-o;if(d[o+5]!=2)continue;long gen=b.getLong(o+22);
                var sections=FluidCheckpointCodec.topologySections(d,o,len,gen);var world=FluidCheckpointCodec.topology(d,sections,online,key->{var known=byKey.get(key);return known!=null?known:key.on(model);});
                System.out.println("WL pack "+number+" integrity records="+world.integrity().size());
                for(var e:new TreeMap<>(world.integrity()).entrySet()){var r=world.active().get(e.getKey());var f=e.getValue();
                    if(r==null||!String.valueOf(r.device().kind()).equals("HEAT_SIDE"))continue;
                    double coke=FoulingLaw.cokeResistance(f.cokeLoad());
                    System.out.println(String.format(Locale.ROOT,"WL   pack %d side %d @%d,%d,%d rev=%d suspendedBy=%d fouling=%.4e salt=%.4e kg/m2 coke=%.4e kg/m2 (Rf_coke=%.4e) level(fouling+coke)=%d wallLoss=%.4g wrecked=%s",number,e.getKey(),
                            r.device().position().x(),r.device().position().y(),r.device().position().z(),r.revision(),r.device().suspendedBy(),f.fouling(),f.saltLoad(),f.cokeLoad(),coke,FoulingLaw.level(f.fouling()+coke),f.wallLoss(),f.wrecked()));}
            }
        }
    }
}
