package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/**
 * SCRATCH (batch 2026-12-25-pressure-swing-adsorption, W2): never committed under {@code src/test}. It writes the hold-gate
 * captures ({@code src/test/resources/fluid/held/<name>/}) again at this build's state format, where the format step changed
 * nothing a capture holds (62 to 63: the check valves' cycle states end the topology, and no capture has one). Each unit's format number, one
 * byte before the state's length, is stepped; the units' digests, the core's {@code StateFormat} and its manifest follow. It
 * asserts that nothing else changes and that the capture loads {@code EXACT}. A step that changes an island's or another
 * captured unit's state cannot be written this way. Output: {@code tmp/held-format/<name>/}.
 */
class HeldFormatScratchTest {
    static final int FROM=62,TO=FluidCheckpointCodec.VERSION;
    static final Path IN=Path.of("src/test/resources/fluid/held"),OUT=Path.of("tmp/held-format");

    @Test void run() throws Exception {
        EventPathWorld.time=SimulationTime.of(4);
        try{for(var name:List.of("owner-1801","run1-1808","run1-1808-stopped","report-2056"))rewrite(name);}finally{EventPathWorld.time=SimulationTime.ONLINE;}
    }

    /** The place of the format's byte in the unit {@code [from, to)}: the state it names, its length after it, ends the unit. */
    private static int format(byte[] bytes,int from,int to) {
        var places=new ArrayList<Integer>();
        for(int i=from;i<to-1;i++) {
            if(bytes[i]!=FROM)continue;
            long length=0;int at=i+1,shift=0;
            while(at<to&&shift<35){int b=bytes[at++];length|=(long)(b&127)<<shift;shift+=7;if(b>=0)break;}
            if(at+length==to)places.add(i);
        }
        assertEquals(1,places.size(),"one place reads as the format: "+places);
        return places.getFirst();
    }

    private static void rewrite(String name) throws Exception {
        var dir=IN.resolve(name);
        var root=NbtIo.readCompressed(dir.resolve("icheme_fluid_core.dat"),NbtAccounter.unlimitedHeap());
        var core=root.getCompound("data");
        assertEquals(FROM,core.getInt("StateFormat"));
        assertArrayEquals(FluidCheckpointCodec.manifest(core),core.getByteArray("SHA256"),name+": the saved manifest is its core's");
        var packs=new HashMap<Long,byte[]>();
        for(long pack:core.getLongArray("Packs"))try(var in=new GZIPInputStream(Files.newInputStream(dir.resolve("icheme_fluid/fluid-"+pack+".pack.gz")))){packs.put(pack,in.readAllBytes());}
        var islands=core.getCompound("Islands");
        long[] pack=islands.getLongArray("Pack"),offset=islands.getLongArray("Offset");int[] length=islands.getIntArray("Length");
        byte[] digests=islands.getByteArray("SHA256").clone();
        for(int i=0;i<pack.length;i++) {
            byte[] bytes=packs.get(pack[i]);int from=(int)offset[i];
            assertArrayEquals(FluidCheckpointCodec.sha256(bytes,from,length[i]),Arrays.copyOfRange(digests,32*i,32*i+32),name+": the saved digest of island unit "+i);
            bytes[format(bytes,from,from+length[i])]=(byte)TO;
            System.arraycopy(FluidCheckpointCodec.sha256(bytes,from,length[i]),0,digests,32*i,32);
        }
        islands.putByteArray("SHA256",digests);
        var topology=core.getCompound("Topology");
        byte[] bytes=packs.get(topology.getLong("Pack"));int from=(int)topology.getLong("Offset"),size=topology.getInt("Length");
        assertArrayEquals(FluidCheckpointCodec.sha256(bytes,from,size),topology.getByteArray("SHA256"),name+": the saved topology digest");
        bytes[format(bytes,from,from+size)]=(byte)TO;
        topology.putByteArray("SHA256",FluidCheckpointCodec.sha256(bytes,from,size));
        core.putInt("StateFormat",TO);
        core.putByteArray("SHA256",FluidCheckpointCodec.manifest(core));
        var model=EventPathWorld.timed(FluidThermodynamics.forNetwork(FluidTestSupport.beforeTheAmines(),FluidPresetCatalog.NETWORK_PACKAGE));
        var loaded=com.wormzjl.icheme.science.material.MaterialRuntime.with(FluidTestSupport.beforeTheAmines(),FluidPresetCatalog.NETWORK_PACKAGE,
                ()->FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,packs)).load(core,key->key.on(model)));
        assertEquals(FluidCheckpointStore.Route.EXACT,loaded.route(),name+": "+loaded.reason());
        var to=OUT.resolve(name);Files.createDirectories(to.resolve("icheme_fluid"));
        NbtIo.writeCompressed(root,to.resolve("icheme_fluid_core.dat"));
        for(var e:packs.entrySet()) {
            var out=new ByteArrayOutputStream();try(var gz=new GZIPOutputStream(out)){gz.write(e.getValue());}
            Files.write(to.resolve("icheme_fluid/fluid-"+e.getKey()+".pack.gz"),out.toByteArray());
        }
        System.out.println("FORMAT "+name+": "+pack.length+" island units and the topology from "+FROM+" to "+TO+"; loads "+loaded.route());
    }
}
