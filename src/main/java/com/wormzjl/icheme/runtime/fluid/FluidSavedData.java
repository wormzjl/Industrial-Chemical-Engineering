package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.Function;

/**
 * The world's fluid checkpoint as overworld saved data, independent of chunk residency: the core record of checkpoint
 * format {@link FluidCheckpointCodec#VERSION} is this saved data's file, and its island and topology units live in pack
 * files beside it ({@link FluidCheckpointStore}). A save is prepared on the server thread - the live authority is
 * captured (certified islands are materialised) and only the units whose island changed since they were written are
 * encoded - and committed on Minecraft's IO worker: the new pack, then the core record, each written atomically. The
 * dirty mark stays per tick, so online time is never lost at a save; an unchanged island costs nothing but its index
 * row.
 */
public final class FluidSavedData extends SavedData {
    public static final String DATA_NAME="icheme_fluid_core";
    private final Thread owner=Thread.currentThread();
    private final Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models;
    private final FluidCheckpointStore store;
    /** What this data was made or read with; none once the live authority is bound ({@link #bindCapture}), so no island's state of the load or of the last save stays in memory. */
    private FluidCheckpointCodec.Checkpoint checkpoint;
    private Optional<WorldTopologyLedger.Snapshot> world=Optional.empty();
    private FluidCheckpointStore.Route route=FluidCheckpointStore.Route.EXACT;private String reason="";
    /** How the load read this data, and (rebuilt from facts) why: the authority logs it and names it on rebuilt islands. */
    public FluidCheckpointStore.Route route(){return route;}
    public String reason(){return reason;}
    public record Capture(FluidCheckpointCodec.Checkpoint checkpoint,WorldTopologyLedger.Snapshot world) {}
    private java.util.function.Supplier<Capture> capture;
    /**
     * What one save cost: on the server thread, capturing the live authority (which materialises certified islands)
     * and preparing the save (encoding the changed units and the core record); and, for a save committed on the
     * calling thread, writing the new pack and the core record ({@code writeNanos}, 0 for a save committed on the IO
     * worker). {@code stats} says what was encoded, reused and moved, and how many bytes.
     */
    public record SaveTiming(long captureNanos,long encodeNanos,long writeNanos,FluidCheckpointStore.Stats stats) {
        public long totalNanos(){return captureNanos+encodeNanos;}
        public int islands(){return stats.islands();}
        public int payloadsEncoded(){return stats.encoded();}
        public int payloadsReused(){return stats.reused();}
        public int unitsCopied(){return stats.copied();}
        /** Bytes of every island unit the core record references, written now or before. */
        public long payloadBytes(){return stats.islandBytes();}
        public long topologyBytes(){return stats.topologyBytes();}
        public boolean topologyEncoded(){return stats.topologyEncoded();}
        /** Bytes this save wrote: the new pack (0 when none) and the core record. */
        public long bytes(){return stats.packBytes()+stats.coreBytes();}
    }
    private SaveTiming lastSave;

    /** Saved data kept in memory ({@link FluidCheckpointStore#memory}): tests and tools. */
    public FluidSavedData(FluidCheckpointCodec.Checkpoint checkpoint,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models){this(checkpoint,models,FluidCheckpointStore.memory());}
    public FluidSavedData(FluidCheckpointCodec.Checkpoint checkpoint,WorldTopologyLedger.Snapshot world,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models){this(checkpoint,world,models,FluidCheckpointStore.memory());}
    public FluidSavedData(FluidCheckpointCodec.Checkpoint checkpoint,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,FluidCheckpointStore store) {
        this.checkpoint=Objects.requireNonNull(checkpoint);this.models=Objects.requireNonNull(models);this.store=Objects.requireNonNull(store);
    }
    public FluidSavedData(FluidCheckpointCodec.Checkpoint checkpoint,WorldTopologyLedger.Snapshot world,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,FluidCheckpointStore store) {
        this(checkpoint,models,store);this.world=Optional.of(Objects.requireNonNull(world));
    }
    private void owned(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Fluid SavedData must be captured on its server thread");}
    public FluidCheckpointCodec.Checkpoint checkpoint(){owned();return checkpoint;}
    /** Empty for a checkpoint saved without its world topology (a core-only fixture). */
    public Optional<WorldTopologyLedger.Snapshot> world(){owned();return world;}
    public FluidCheckpointStore store(){return store;}
    /** Snapshot live authority only at the server's save boundary, before its asynchronous file write. From here on every save takes its islands from {@code capture}: {@link #checkpoint} is let go. */
    public void bindCapture(java.util.function.Supplier<Capture> capture){owned();this.capture=Objects.requireNonNull(capture);checkpoint=new FluidCheckpointCodec.Checkpoint(List.of());}
    public void replace(FluidCheckpointCodec.Checkpoint next){owned();checkpoint=Objects.requireNonNull(next);setDirty();}
    /** The cost of the last save, or null before the first. */
    public SaveTiming lastSave(){owned();return lastSave;}
    /** Forgets where every unit is stored, so the next save encodes and writes them all: a cold save. */
    public void clearPayloadCache(){owned();store.forget();}

    private FluidCheckpointStore.Plan prepare() {
        owned();long started=System.nanoTime();
        var saving=checkpoint;
        if(capture!=null){var current=capture.get();saving=current.checkpoint;world=Optional.of(current.world);setDirty();}
        var islands=saving.islands();
        long captured=System.nanoTime();
        // The world epoch: the topology's online tick, or for a core-only checkpoint its most advanced island.
        long epoch=world.map(WorldTopologyLedger.Snapshot::onlineTick).orElseGet(()->islands.stream().mapToLong(i->i.snapshot().clock().onlineTick()).max().orElse(0));
        var plan=store.prepare(saving,world,epoch,models);
        lastSave=new SaveTiming(captured-started,System.nanoTime()-captured,0,plan.stats());
        return plan;
    }
    /** Minecraft's save: prepared on the server thread, committed on the IO worker (a flushing save waits for it). */
    @Override public void save(File file,HolderLookup.Provider registries) {
        if(!isDirty())return;
        // The core record must be the file Minecraft reads this saved data from at the next load.
        if(store.backend() instanceof FluidCheckpointStore.Directory directory&&!sameFile(directory.core,file.toPath()))
            throw new IllegalStateException("Fluid saved data asked to save to "+file+" but its store writes "+directory.core);
        store.submit(prepare());
        setDirty(false);
    }
    /** A save committed on the calling thread, after any submitted one: returns the core record it wrote. */
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries) {
        var plan=prepare();long started=System.nanoTime();store.commit(plan);
        lastSave=new SaveTiming(lastSave.captureNanos(),lastSave.encodeNanos(),System.nanoTime()-started,lastSave.stats());
        if(!store.committed())throw new IllegalStateException("Fluid checkpoint save was not written; see the log");
        return tag.merge(plan.core().copy());
    }
    /**
     * Reads the core record and units of {@code store} ({@link FluidCheckpointStore#load}): exactly, or rebuilt from
     * the saved facts when the state cannot be used, which marks the data dirty so the next save writes the rebuilt
     * world.
     */
    public static FluidSavedData load(CompoundTag core,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,FluidCheckpointStore store) {
        return of(store.load(core,models),models,store);
    }
    public static FluidSavedData load(CompoundTag core,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,MaterialCatalog catalog,FluidCheckpointStore store) {
        return of(store.load(core,models,catalog),models,store);
    }
    private static FluidSavedData of(FluidCheckpointStore.Loaded loaded,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,FluidCheckpointStore store) {
        var data=new FluidSavedData(loaded.checkpoint(),models,store);data.world=loaded.world();data.route=loaded.route();data.reason=loaded.reason();
        if(loaded.route()==FluidCheckpointStore.Route.FACTS)data.setDirty();
        return data;
    }
    /** Reads the checkpoint {@code store} committed last, if any. */
    public static Optional<FluidSavedData> read(FluidCheckpointStore store,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models) throws IOException {
        return store.read(models).map(loaded->of(loaded,models,store));
    }
    private static boolean sameFile(Path a,Path b) {
        if(a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize()))return true;
        try{return a.getFileName().equals(b.getFileName())&&Files.isSameFile(a.toAbsolutePath().getParent(),b.toAbsolutePath().getParent());}catch(IOException unknown){return false;}
    }
    /** A world this build cannot read (below the baseline, or written by a newer build) is refused, its files kept. */
    public static FluidSavedData open(MinecraftServer server,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,MaterialCatalog catalog) {
        if(!server.isSameThread())throw new IllegalStateException("Fluid world data requires the server thread");
        var dataFolder=server.getWorldPath(LevelResource.ROOT).resolve("data");
        var store=FluidCheckpointStore.directory(dataFolder,net.neoforged.neoforge.common.IOUtilities::withIOWorker,true);
        var storage=server.overworld().getDataStorage();
        var factory=new SavedData.Factory<>(()->new FluidSavedData(new FluidCheckpointCodec.Checkpoint(List.of()),models,store),(tag,registries)->load(tag,models,catalog,store));
        var existing=storage.get(factory,DATA_NAME);
        var path=dataFolder.resolve(FluidCheckpointStore.CORE_NAME);
        if(existing!=null) {
            // A world save always carries its topology unit; islands without one are a fixture image (the regression
            // harness loads those through load), never a world. No compatibility path: refused.
            if(existing.world.isEmpty()&&!existing.checkpoint.islands().isEmpty())
                throw new IllegalStateException("Fluid checkpoint holds islands but no world topology unit: it is a fixture image, not a world save. Create a fresh world for this development build. Refusing to open: "+path);
            existing.store.cleanOrphans();return existing;
        }
        try {
            Files.readAttributes(path,BasicFileAttributes.class);
            // The storage logs the failure and returns nothing; read the checkpoint again so the refusal names its
            // reason (a newer envelope or facts schema, a checksum, a missing or damaged pack). Nothing is
            // written or deleted: the core record and every pack are left exactly as they are.
            String reason;
            try{load(net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data"),models,catalog,FluidCheckpointStore.directory(dataFolder,Runnable::run,false));reason="unknown reason";}
            catch(IOException|RuntimeException failure){reason=failure.getMessage();}
            throw new IllegalStateException("Existing fluid authority could not be read: "+reason+" Refusing to replace its inventories: "+path);
        }catch(NoSuchFileException missing) {
            var created=factory.constructor().get();storage.set(DATA_NAME,created);created.setDirty();return created;
        }catch(IOException failure){throw new IllegalStateException("Cannot establish whether fluid authority exists",failure);}
    }
}
