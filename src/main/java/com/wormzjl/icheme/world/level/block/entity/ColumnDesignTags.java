package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.ShapeRepair;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * The tags of a saved column design (batch 2026-10-26-multi-machine-framework): the trays, the diameter and the
 * components, whose kinds are saved by name; and the side nozzles a player turned (finding F3), roles by name. A column
 * shell's and a constructor's components and turns are equipment facts (AGENTS.md): their fields are append-only and read
 * through {@link ShapeRepair}.
 */
public final class ColumnDesignTags {
    static final String DESIGNER_SPECS = "DesignerSpecs";

    private ColumnDesignTags() {
    }

    public static CompoundTag write(ColumnDesign design) {
        var tag = writeComponents(design.components());
        tag.putIntArray("Trays", design.trays().encode());
        tag.putDouble("Diameter", design.diameter());
        if (design.trays().operating() != null) tag.put("Operating", writeOperating(design.trays().operating()));
        writeSpecs(tag, design.trays().designSpecs());
        return tag;
    }

    /** @throws IllegalArgumentException for a missing, invalid or inconsistent field, or one {@link #read(CompoundTag, java.util.function.Consumer)} repairs */
    public static ColumnDesign read(CompoundTag tag) {
        return read(tag, repair -> {
            throw new IllegalArgumentException(repair);
        });
    }

    /**
     * The design, a component count out of range read as 1 and an exchanger type this build does not have read as standard,
     * each named to {@code repairs} ({@link ShapeRepair.SavedComponents#resolve(java.util.function.Consumer)}).
     *
     * @throws IllegalArgumentException for a missing, invalid or inconsistent field
     */
    public static ColumnDesign read(CompoundTag tag, java.util.function.Consumer<String> repairs) {
        if (!tag.contains("Trays", Tag.TAG_INT_ARRAY) || !tag.contains("Diameter", Tag.TAG_DOUBLE)) throw new IllegalArgumentException("design trays or diameter missing");
        int[] trays = tag.getIntArray("Trays");
        if (trays.length > ColumnTrays.MAX_ENCODED) throw new IllegalArgumentException("design trays overlong");
        var operating = savedOperating(tag, "Operating");
        var layout = ColumnTrays.decode(trays).withComponents(saved(tag).resolve(repairs)).withDesignSpecs(readSpecs(tag));
        return new ColumnDesign(layout.withOperating(operating == null ? null : operating.resolve(layout.trays(), repairs)),
                tag.getDouble("Diameter"));
    }

    static void writeSpecs(CompoundTag tag, ColumnDesignSpecs specs) {
        var list = new ListTag();
        var slots = new ArrayList<>(specs.parts().keySet());
        slots.sort(Comparator.comparing(Slot::part).thenComparingInt(Slot::index));
        for (var slot : slots) {
            var part = specs.parts().get(slot);
            var entry = new CompoundTag();
            entry.putString("Part", slot.part());
            entry.putInt("Index", slot.index());
            entry.putString("Kind", part.kind().name());
            if (part.exchangerType() != null) entry.putString("Exchanger", part.exchangerType().name());
            entry.putString("Material", part.material().name());
            var values = new CompoundTag();
            part.values().forEach((key, value) -> values.putDouble(key.name(), value));
            entry.put("Values", values);
            list.add(entry);
        }
        tag.put(DESIGNER_SPECS, list);
    }

    static ColumnDesignSpecs readSpecs(CompoundTag tag) {
        if (!(tag.get(DESIGNER_SPECS) instanceof ListTag list) || list.size() > ColumnDesignSpecs.MAX_PARTS)
            throw new IllegalArgumentException("Missing or invalid column designer specifications");
        var parts = new HashMap<Slot, ColumnDesignSpecs.Part>();
        for (var element : list) {
            if (!(element instanceof CompoundTag entry) || !entry.contains("Part", Tag.TAG_STRING)
                    || !entry.contains("Index", Tag.TAG_INT) || !entry.contains("Values", Tag.TAG_COMPOUND))
                throw new IllegalArgumentException("invalid designer part");
            var slot = new Slot(entry.getString("Part"), entry.getInt("Index"));
            var kind = EquipmentShape.Kind.valueOf(entry.getString("Kind"));
            var exchanger = entry.contains("Exchanger") ? ExchangerType.valueOf(entry.getString("Exchanger")) : null;
            var material = Metallurgy.valueOf(entry.getString("Material"));
            var valuesTag = entry.getCompound("Values");
            if (valuesTag.size() > Value.values().length) throw new IllegalArgumentException("too many designer values");
            var values = new EnumMap<Value, Double>(Value.class);
            for (var key : valuesTag.getAllKeys()) values.put(Value.valueOf(key), number(valuesTag, key));
            if (parts.putIfAbsent(slot, new ColumnDesignSpecs.Part(kind, exchanger, material, values)) != null)
                throw new IllegalArgumentException("duplicate designer part");
        }
        return new ColumnDesignSpecs(parts);
    }

    /**
     * The operating point's fields (batch 2026-10-28-column-operation): the package, assay and component ids, the feed
     * rates, the scalar values by name, the steam (rates and temperatures), the draw rates, the pumparound duties and their
     * splits by name.
     */
    public static CompoundTag writeOperating(ColumnOperatingPoint point) {
        var tag = new CompoundTag();
        tag.putString("Package", point.packageId());
        tag.putString("Assay", point.assayId());
        var ids = new ListTag();
        for (var id : point.components()) ids.add(StringTag.valueOf(id));
        tag.put("Components", ids);
        tag.put("Feed", doubles(point.feed().stream().mapToDouble(Double::doubleValue).toArray()));
        tag.putDouble("FeedTemperature", point.feedTemperature());
        tag.putDouble("TopPressure", point.topPressure());
        tag.putDouble("StageDrop", point.stageDrop());
        tag.putDouble("CondenserTemperature", point.condenserTemperature());
        tag.putDouble("RefluxRatio", point.refluxRatio());
        tag.putDouble("ReboilerDuty", point.reboilerDuty());
        tag.put("SteamFlows", doubles(point.steam().stream().mapToDouble(ColumnOperatingPoint.Steam::flow).toArray()));
        tag.put("SteamTemperatures", doubles(point.steam().stream().mapToDouble(ColumnOperatingPoint.Steam::temperature).toArray()));
        tag.put("Draws", doubles(point.draws().stream().mapToDouble(Double::doubleValue).toArray()));
        tag.put("PumparoundDuties", doubles(point.pumparounds().stream().mapToDouble(ColumnOperatingPoint.Pumparound::duty).toArray()));
        var splits = new ListTag();
        for (var p : point.pumparounds()) splits.add(StringTag.valueOf(p.split().name()));
        tag.put("PumparoundSplits", splits);
        var hydraulics = new CompoundTag();
        if (point.hydraulics() != null) {
            var reference = point.hydraulics();
            hydraulics.putDouble("Diameter", reference.diameter());
            hydraulics.putDouble("TotalPressureDrop", reference.totalPressureDropPascal());
            hydraulics.putDouble("MaximumFloodFraction", reference.maximumFloodFraction());
            hydraulics.putInt("MaximumFloodTray", reference.maximumFloodTray());
        }
        tag.put("Hydraulics", hydraulics);
        // An absorber's solvent (shape fields 22); written only where the column has no condenser.
        if (point.solvent() != null) {
            tag.put("SolventFlows", doubles(point.solvent().rates()));
            tag.putDouble("SolventTemperature", point.solvent().temperature());
        }
        return tag;
    }

    /**
     * The operating point saved under {@code key} in {@code parent}, as written: null when the key is absent (a design
     * without one); a field that is not a compound, or a missing value, reads as one the point refuses, which the shape's
     * reader names as repaired.
     */
    public static @Nullable ShapeRepair.SavedOperating savedOperating(CompoundTag parent, String key) {
        if (!parent.contains(key)) return null;
        var tag = parent.contains(key, Tag.TAG_COMPOUND) ? parent.getCompound(key) : new CompoundTag();
        int limit = com.wormzjl.icheme.science.column.v3.V3ComponentBasis.MAX_COMPONENTS + 1;
        if (!tag.contains("Hydraulics", Tag.TAG_COMPOUND))
            throw new IllegalArgumentException("Missing column hydraulic reference field");
        var hydraulics = tag.getCompound("Hydraulics");
        var reference = !hydraulics.isEmpty() ? new ShapeRepair.SavedHydraulics(number(hydraulics, "Diameter"),
                number(hydraulics, "TotalPressureDrop"), number(hydraulics, "MaximumFloodFraction"),
                hydraulics.contains("MaximumFloodTray", Tag.TAG_INT) ? hydraulics.getInt("MaximumFloodTray") : 0) : null;
        return new ShapeRepair.SavedOperating(tag.getString("Package"), tag.getString("Assay"), strings(tag, "Components", limit), readDoubles(tag, "Feed", limit),
                number(tag, "FeedTemperature"), number(tag, "TopPressure"), number(tag, "StageDrop"), number(tag, "CondenserTemperature"),
                number(tag, "RefluxRatio"), number(tag, "ReboilerDuty"), readDoubles(tag, "SteamFlows", ColumnTrays.MAX_STEAM + 1),
                readDoubles(tag, "SteamTemperatures", ColumnTrays.MAX_STEAM + 1), readDoubles(tag, "Draws", ColumnTrays.MAX_DRAWS + 1),
                readDoubles(tag, "PumparoundDuties", ColumnTrays.MAX_PUMPAROUNDS + 1), strings(tag, "PumparoundSplits", ColumnTrays.MAX_PUMPAROUNDS + 1),
                reference, tag.contains("SolventFlows") ? new ShapeRepair.SavedSolvent(readDoubles(tag, "SolventFlows", limit), number(tag, "SolventTemperature")) : null);
    }

    private static ListTag doubles(double[] values) {
        var list = new ListTag();
        for (double v : values) list.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        return list;
    }

    private static double[] readDoubles(CompoundTag tag, String key, int limit) {
        if (!(tag.get(key) instanceof ListTag list)) return new double[] {Double.NaN};
        double[] out = new double[Math.min(list.size(), limit)];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i) instanceof net.minecraft.nbt.NumericTag n ? n.getAsDouble() : Double.NaN;
        return out;
    }

    private static List<String> strings(CompoundTag tag, String key, int limit) {
        var out = new ArrayList<String>();
        if (tag.get(key) instanceof ListTag list)
            for (int i = 0; i < Math.min(list.size(), limit); i++) out.add(list.get(i) instanceof StringTag s ? s.getAsString() : "");
        return out;
    }

    private static double number(CompoundTag tag, String key) {
        return tag.get(key) instanceof net.minecraft.nbt.NumericTag n ? n.getAsDouble() : Double.NaN;
    }

    /**
     * The components' fields: the condenser, the reflux pump, the pumparound pumps by name, and the two flags; the member
     * counts (shape fields 6): the condenser's, the kettle's and each pumparound cooler's units in parallel; the water trim's
     * shells (shape fields 7).
     */
    public static CompoundTag writeComponents(ColumnComponents components) {
        var tag = new CompoundTag();
        tag.putString("Condenser", components.condenser().name());
        tag.putString("RefluxPump", components.refluxPump().name());
        var pumps = new ListTag();
        for (var pump : components.pumparoundPumps()) pumps.add(StringTag.valueOf(pump.name()));
        tag.put("PumparoundPumps", pumps);
        tag.putBoolean("Ejector", components.ejector());
        tag.putBoolean("Kettle", components.kettle());
        tag.putInt("CondenserUnits", components.units().condenser());
        tag.putInt("KettleUnits", components.units().kettle());
        tag.putIntArray("CoolerUnits", components.units().coolers().stream().mapToInt(Integer::intValue).toArray());
        tag.putInt("TrimUnits", components.units().trim());
        tag.put("Exchangers",writeExchangers(components.exchangers()));
        // What holds a vacuum top, by name (shape fields 12); written only where it is not the ejector, the design before it.
        if (components.vacuum() != ColumnComponents.Vacuum.EJECTOR) tag.putString("Vacuum", components.vacuum().name());
        // What cools each pumparound, by name (shape fields 20, steam generation batch); written only where a pumparound has a
        // kettle in steam service, so a design of exchangers keeps the image it had before the field.
        if (components.anyKettleCooler()) {
            var kinds = new ListTag();
            for (var kind : components.coolerKinds()) kinds.add(StringTag.valueOf(kind.name()));
            tag.put("CoolerKinds", kinds);
        }
        // The property model the column runs on, by name (shape fields 22); written only where it is not hydrocarbon, the design before it.
        if (components.service() != ColumnService.HYDROCARBON) tag.putString("Service", components.service().name());
        return tag;
    }

    /** The turned nozzles' fields: one compound per turn, its role by name, its number and the side it faces. */
    public static ListTag writeTurns(List<ColumnTrays.Turn> turns) {
        var list = new ListTag();
        for (var turn : turns) {
            var tag = new CompoundTag();
            tag.putString("Role", turn.role().name());
            tag.putInt("Index", turn.index());
            tag.putInt("Side", turn.side());
            list.add(tag);
        }
        return list;
    }

    /**
     * The turns saved under {@code key} in {@code parent}, as written: none when the key is absent (a column whose nozzles
     * all take their sides by themselves); an entry that is not a compound, or a field that is not a list, reads as a
     * turn with no role, which the reader drops and names.
     */
    public static List<ShapeRepair.SavedTurn> savedTurns(CompoundTag parent, String key) {
        if (!parent.contains(key)) return List.of();
        if (!(parent.get(key) instanceof ListTag list)) return List.of(new ShapeRepair.SavedTurn("", 0, 0));
        var turns = new ArrayList<ShapeRepair.SavedTurn>();
        for (int i = 0; i < Math.min(list.size(), ColumnTrays.MAX_TURNS + 1); i++)
            turns.add(list.get(i) instanceof CompoundTag tag ? new ShapeRepair.SavedTurn(tag.getString("Role"), tag.getInt("Index"), tag.getInt("Side"))
                    : new ShapeRepair.SavedTurn("", 0, 0));
        return turns;
    }

    /**
     * The component design saved under {@code key} in {@code parent}, as written: null when the key is absent (a column
     * without one); a field that is not a compound reads as one with no kinds, which the shape's reader names as repaired.
     */
    public static @Nullable ShapeRepair.SavedComponents saved(CompoundTag parent, String key) {
        if (!parent.contains(key)) return null;
        return saved(parent.contains(key, Tag.TAG_COMPOUND) ? parent.getCompound(key) : new CompoundTag());
    }

    /**
     * The component fields of {@code tag} as written, before any rule reads them; a missing kind reads as an empty name, a
     * missing count, or one of another type, as 0, which the reader names.
     */
    private static ShapeRepair.SavedComponents saved(CompoundTag tag) {
        var pumps = new ArrayList<String>();
        if (tag.get("PumparoundPumps") instanceof ListTag list)
            for (int i = 0; i < Math.min(list.size(), ColumnTrays.MAX_PUMPAROUNDS + 1); i++)
                pumps.add(list.get(i) instanceof StringTag name ? name.getAsString() : String.valueOf(list.get(i)));
        int[] coolers = tag.get("CoolerUnits") instanceof net.minecraft.nbt.IntArrayTag array ? array.getAsIntArray() : tag.contains("CoolerUnits") ? new int[] {0} : new int[0];
        if (coolers.length > ColumnTrays.MAX_PUMPAROUNDS + 1) coolers = java.util.Arrays.copyOf(coolers, ColumnTrays.MAX_PUMPAROUNDS + 1);
        return new ShapeRepair.SavedComponents(tag.getString("Condenser"), tag.getString("RefluxPump"), pumps, tag.getBoolean("Ejector"), tag.getBoolean("Kettle"),
                count(tag, "CondenserUnits"), count(tag, "KettleUnits"), coolers, count(tag, "TrimUnits"),readExchangers(tag),
                // What holds a vacuum top, by name: the ejector where none is written (the writer leaves it out); resolved with the other kinds.
                tag.contains("Vacuum") ? tag.getString("Vacuum") : ColumnComponents.Vacuum.EJECTOR.name(),
                // What cools each pumparound, by name: every one an exchanger where none is written (the writer leaves it out).
                strings(tag, "CoolerKinds", ColumnTrays.MAX_PUMPAROUNDS + 1),
                // The property model, by name: hydrocarbon where none is written (the writer leaves it out).
                tag.contains("Service") ? tag.getString("Service") : ColumnService.HYDROCARBON.name());
    }

    public static CompoundTag writeExchangers(ColumnComponents.Exchangers types) {
        var tag=new CompoundTag();tag.putString("Condenser",types.condenser().name());tag.putString("Trim",types.trim().name());
        var coolers=new ListTag();for(var type:types.coolers())coolers.add(StringTag.valueOf(type.name()));tag.put("Coolers",coolers);return tag;
    }
    /**
     * The exchanger types of {@code parent} by name, as written: every one standard when absent (a design saved before them).
     * A name this build does not have is read by {@link ShapeRepair#exchangerType}, which repairs it and names the repair.
     *
     * @throws IllegalArgumentException for a field of the wrong type, or more coolers than a column has pumparounds
     */
    public static ShapeRepair.SavedExchangers readExchangers(CompoundTag parent) {
        if(!parent.contains("Exchangers"))return ShapeRepair.SavedExchangers.STANDARD;
        if(!parent.contains("Exchangers",Tag.TAG_COMPOUND))throw new IllegalArgumentException("Invalid exchanger configurations");
        var tag=parent.getCompound("Exchangers");
        if(!tag.contains("Condenser",Tag.TAG_STRING)||!tag.contains("Trim",Tag.TAG_STRING))throw new IllegalArgumentException("Invalid exchanger configurations");
        var coolers=new ArrayList<String>();
        if(!(tag.get("Coolers") instanceof ListTag list)||list.size()>ColumnTrays.MAX_PUMPAROUNDS)throw new IllegalArgumentException("Invalid cooler configurations");
        for(var value:list){if(!(value instanceof StringTag name))throw new IllegalArgumentException("Invalid cooler configurations");coolers.add(name.getAsString());}
        return new ShapeRepair.SavedExchangers(tag.getString("Condenser"),tag.getString("Trim"),coolers);
    }

    private static int count(CompoundTag tag, String key) {
        return tag.get(key) instanceof net.minecraft.nbt.IntTag n ? n.getAsInt() : 0;
    }
}
