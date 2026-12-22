package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.world.item.CatalystDesignCodec;
import java.util.ArrayList;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

/**
 * The tags of a trickle-bed reactor's design (batch 2026-12-11-catalyst-trickle-bed, S1.6): what a process simulator's Send to
 * block stores beside the reactor's shape ({@link SentDesignTags}, key {@code Reactor}), what a constructor's draft keeps
 * ({@link EquipmentConstructorBlockEntity#writeDesign}) and what a built reactor's shell keeps beside its shape
 * ({@link EquipmentShellBlockEntity#reactorDesign}). Equipment facts (AGENTS.md): fields by name, append-only. SI throughout.
 *
 * <ul>
 *     <li>{@code Diameter}: the vessel's inside diameter, m.</li>
 *     <li>{@code Zones}: top first, each {@code Height} (m), {@code CatalystKilograms} (kg) and, where it holds one, its
 *     {@code Catalyst}, the catalyst item's design component through {@link NbtOps} ({@link CatalystDesignCodec}).</li>
 *     <li>{@code Distributors}: top first, each {@code Quench} (whether it injects) and {@code ValveCapacity} (kg/s).</li>
 *     <li>{@code Thermowells}: each {@code Zone} (0 at the top) and {@code Depth} (m below that zone's top).</li>
 *     <li>{@code OutletPressure}, Pa absolute, and {@code QuenchSets}, kg/s, one a distributor.</li>
 * </ul>
 *
 * <p>Read whole or refused: a missing or damaged field, or a value {@link ReactorDesign#checked(ReactorDesign)} refuses, throws,
 * naming it, and the reader that called keeps the entry as saved. The catalog is not checked here: a design travels by value,
 * as a catalyst item's does, and the reactor checks it against its own records.
 */
public final class ReactorDesignTags {
    private ReactorDesignTags() {
    }

    public static CompoundTag write(ReactorDesign design) {
        var tag = new CompoundTag();
        tag.putDouble("Diameter", design.diameterMetres());
        var zones = new ListTag();
        for (var zone : design.zones()) {
            var z = new CompoundTag();
            z.putDouble("Height", zone.heightMetres());
            z.putDouble("CatalystKilograms", zone.catalystKilograms());
            zone.catalyst().ifPresent(c -> z.put("Catalyst", CatalystDesignCodec.CODEC.encodeStart(NbtOps.INSTANCE, c).getOrThrow()));
            zones.add(z);
        }
        tag.put("Zones", zones);
        var distributors = new ListTag();
        for (var d : design.distributors()) {
            var t = new CompoundTag();
            t.putBoolean("Quench", d.quench());
            t.putDouble("ValveCapacity", d.valveCapacityKilogramsPerSecond());
            distributors.add(t);
        }
        tag.put("Distributors", distributors);
        var wells = new ListTag();
        for (var w : design.thermowells()) {
            var t = new CompoundTag();
            t.putInt("Zone", w.zone());
            t.putDouble("Depth", w.depthMetres());
            wells.add(t);
        }
        tag.put("Thermowells", wells);
        tag.putDouble("OutletPressure", design.sets().outletPascal());
        var sets = new ListTag();
        for (double set : design.sets().quenchKilogramsPerSecond()) sets.add(DoubleTag.valueOf(set));
        tag.put("QuenchSets", sets);
        return tag;
    }

    /**
     * The design {@code tag} holds, checked ({@link ReactorDesign#checked(ReactorDesign)}).
     *
     * @throws IllegalArgumentException for a missing, damaged or refused field, named
     */
    public static ReactorDesign read(CompoundTag tag) {
        double diameter = number(tag, "Diameter");
        var zones = new ArrayList<ReactorDesign.Zone>();
        var savedZones = list(tag, "Zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < savedZones.size(); i++) {
            var z = savedZones.getCompound(i);
            String at = "Zones[" + i + "].";
            Optional<CatalystDesign> catalyst = Optional.empty();
            if (z.contains("Catalyst")) {
                var parsed = CatalystDesignCodec.CODEC.parse(NbtOps.INSTANCE, z.get("Catalyst"));
                if (parsed.error().isPresent()) throw new IllegalArgumentException(at + "Catalyst: " + parsed.error().get().message());
                catalyst = parsed.result();
            }
            zones.add(new ReactorDesign.Zone(number(z, "Height", at), catalyst, number(z, "CatalystKilograms", at)));
        }
        var distributors = new ArrayList<ReactorDesign.Distributor>();
        var savedDistributors = list(tag, "Distributors", Tag.TAG_COMPOUND);
        for (int i = 0; i < savedDistributors.size(); i++) {
            var d = savedDistributors.getCompound(i);
            String at = "Distributors[" + i + "].";
            if (!d.contains("Quench", Tag.TAG_BYTE)) throw new IllegalArgumentException(at + "Quench: missing");
            distributors.add(new ReactorDesign.Distributor(d.getBoolean("Quench"), number(d, "ValveCapacity", at)));
        }
        var wells = new ArrayList<ReactorDesign.Thermowell>();
        var savedWells = list(tag, "Thermowells", Tag.TAG_COMPOUND);
        for (int i = 0; i < savedWells.size(); i++) {
            var w = savedWells.getCompound(i);
            String at = "Thermowells[" + i + "].";
            if (!w.contains("Zone", Tag.TAG_INT)) throw new IllegalArgumentException(at + "Zone: missing");
            wells.add(new ReactorDesign.Thermowell(w.getInt("Zone"), number(w, "Depth", at)));
        }
        var savedSets = list(tag, "QuenchSets", Tag.TAG_DOUBLE);
        var sets = new double[savedSets.size()];
        for (int i = 0; i < sets.length; i++) sets[i] = savedSets.getDouble(i);
        var design = new ReactorDesign(diameter, zones, distributors, wells, new ReactorDesign.Sets(number(tag, "OutletPressure"), sets));
        return ReactorDesign.checked(design);
    }

    private static double number(CompoundTag tag, String key) {
        return number(tag, key, "");
    }

    private static double number(CompoundTag tag, String key, String at) {
        if (!tag.contains(key, Tag.TAG_DOUBLE)) throw new IllegalArgumentException(at + key + ": missing");
        return tag.getDouble(key);
    }

    /** The list under {@code key} of elements of {@code type}; an empty list has no element type. */
    private static ListTag list(CompoundTag tag, String key, int type) {
        if (!tag.contains(key, Tag.TAG_LIST)) throw new IllegalArgumentException(key + ": missing");
        var list = (ListTag) tag.get(key);
        if (!list.isEmpty() && list.getElementType() != type) throw new IllegalArgumentException(key + ": damaged");
        return list;
    }
}
