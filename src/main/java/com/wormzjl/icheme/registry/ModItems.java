package com.wormzjl.icheme.registry;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.world.item.GaugeSettings;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineFittingItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    /** Persistent item settings, synchronized through the ordinary inventory protocol. */
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, IChemE.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GaugeSettings>> GAUGE_SETTINGS = COMPONENTS.register("gauge_settings", () -> DataComponentType.<GaugeSettings>builder().persistent(GaugeSettings.CODEC).networkSynchronized(GaugeSettings.STREAM_CODEC).build());
    /** The bore in metres used for laying or resizing. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PipeLayingToolItem.Settings>> PIPE_LAYING_SETTINGS =
            COMPONENTS.register("pipe_laying_settings", () -> DataComponentType.<PipeLayingToolItem.Settings>builder()
                    .persistent(PipeLayingToolItem.Settings.CODEC).networkSynchronized(PipeLayingToolItem.Settings.STREAM_CODEC).build());
    /** Automatic rack preference for fluid pipes. A tool without the component prefers racks. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> PIPE_LAYING_SNAP_TO_RACK =
            COMPONENTS.register("pipe_laying_snap_to_rack", () -> DataComponentType.<Boolean>builder()
                    .persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL).build());
    /** The tool's primary paint, 0xRRGGBB; absent: bare steel ({@link com.wormzjl.icheme.science.equipment.Paint#BARE}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PIPE_LAYING_PAINT = linePaint("pipe_laying_paint");
    /** The tool's secondary paint, 0xRRGGBB or bare; absent: the primary paint, as the flanges took before it existed. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PIPE_LAYING_SECONDARY = linePaint("pipe_laying_secondary");
    /** Absent by default: lay fluid pipe. The persisted names are independent of the wire enum order. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PipelineToolMode>> PIPE_LAYING_MODE =
            COMPONENTS.register("pipe_laying_mode", () -> DataComponentType.<PipelineToolMode>builder()
                    .persistent(com.mojang.serialization.Codec.STRING.comapFlatMap(name -> {
                        try {
                            return com.mojang.serialization.DataResult.success(PipelineToolMode.valueOf(name));
                        } catch (IllegalArgumentException unknown) {
                            return com.mojang.serialization.DataResult.error(() -> "Unknown pipe tool mode: " + name);
                        }
                    }, PipelineToolMode::name))
                    .networkSynchronized(net.minecraft.network.codec.StreamCodec.of(
                            (buffer, mode) -> buffer.writeEnum(mode), buffer -> buffer.readEnum(PipelineToolMode.class))).build());
    /** An orifice plate's bore ratio (batch 2026-11-15-fluid-interfaces, W6): 0.20 to 0.80 in steps of 0.05; absent: 0.50. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Double>> ORIFICE_SETTINGS = COMPONENTS.register("orifice_settings",
            () -> DataComponentType.<Double>builder().persistent(com.mojang.serialization.Codec.DOUBLE.validate(beta -> com.wormzjl.icheme.science.fluid.network.Orifice.valid(beta)
                            ? com.mojang.serialization.DataResult.success(com.wormzjl.icheme.science.fluid.network.Orifice.snap(beta))
                            : com.mojang.serialization.DataResult.error(() -> "An orifice plate's bore ratio is 0.20 to 0.80 in steps of 0.05, not " + beta)))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.DOUBLE).build());
    /** A respirator's fitted filter (batch 2026-11-18-respirator): its remaining capacity, index-seconds, 0 (spent) to 600; absent: no filter. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Double>> RESPIRATOR_FILTER = COMPONENTS.register("respirator_filter",
            () -> DataComponentType.<Double>builder().persistent(com.wormzjl.icheme.world.item.RespiratorFilterCodec.CODEC)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.DOUBLE).build());
    /** A catalyst item's design, by value (batch 2026-12-12-catalyst-item-shop, C1.1); absent: a blank catalyst. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.wormzjl.icheme.science.catalyst.CatalystDesign>> CATALYST_DESIGN = COMPONENTS.register("catalyst_design",
            () -> DataComponentType.<com.wormzjl.icheme.science.catalyst.CatalystDesign>builder().persistent(com.wormzjl.icheme.world.item.CatalystDesignCodec.CODEC)
                    .networkSynchronized(com.wormzjl.icheme.world.item.CatalystDesignCodec.STREAM_CODEC).build());
    /** A catalyst item's wear, exact: items of one slice stack (C1.1). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.wormzjl.icheme.science.catalyst.CatalystState>> CATALYST_STATE = COMPONENTS.register("catalyst_state",
            () -> DataComponentType.<com.wormzjl.icheme.science.catalyst.CatalystState>builder().persistent(com.wormzjl.icheme.world.item.CatalystStateCodec.CODEC)
                    .networkSynchronized(com.wormzjl.icheme.world.item.CatalystStateCodec.STREAM_CODEC).build());
    /** The id of the adsorbent an adsorbent item is (batch 2026-12-25-pressure-swing-adsorption, W1); absent: a blank item. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> ADSORBENT_ID = COMPONENTS.register("adsorbent_id",
            () -> DataComponentType.<String>builder().persistent(com.wormzjl.icheme.world.item.AdsorbentItem.ID_CODEC)
                    .networkSynchronized(com.wormzjl.icheme.world.item.AdsorbentItem.ID_STREAM_CODEC).build());
    /** The respirator's wearable material: no armour, no toughness, no durability; the worn look's texture is {@code textures/models/armor/respirator_layer_1.png}. */
    private static final DeferredRegister<net.minecraft.world.item.ArmorMaterial> ARMOR_MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, IChemE.MOD_ID);
    public static final DeferredHolder<net.minecraft.world.item.ArmorMaterial, net.minecraft.world.item.ArmorMaterial> RESPIRATOR_MATERIAL = ARMOR_MATERIALS.register("respirator",
            () -> new net.minecraft.world.item.ArmorMaterial(java.util.Map.of(net.minecraft.world.item.ArmorItem.Type.HELMET, 0), 0,
                    net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER, () -> net.minecraft.world.item.crafting.Ingredient.EMPTY,
                    java.util.List.of(new net.minecraft.world.item.ArmorMaterial.Layer(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "respirator"))), 0, 0));
    private static DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> linePaint(String name) {
        return COMPONENTS.register(name, () -> DataComponentType.<Integer>builder()
                .persistent(com.mojang.serialization.Codec.INT.validate(rgb -> com.wormzjl.icheme.science.equipment.Paint.line(rgb) ? com.mojang.serialization.DataResult.success(rgb)
                        : com.mojang.serialization.DataResult.error(() -> "A line's paint is 0xRRGGBB or -1 (bare), not " + rgb)))
                .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.INT).build());
    }

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(IChemE.MOD_ID);
    public static final DeferredItem<BlockItem> DATA_CABLE=ITEMS.registerSimpleBlockItem(ModBlocks.DATA_CABLE);
    public static final DeferredItem<BlockItem> POWER_CABLE=ITEMS.registerSimpleBlockItem(ModBlocks.POWER_CABLE);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> LOCAL_CONTROLLER=ITEMS.registerSimpleBlockItem(ModBlocks.LOCAL_CONTROLLER);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> DCS=ITEMS.registerSimpleBlockItem(ModBlocks.DCS);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> POLLUTION_MONITOR=ITEMS.registerSimpleBlockItem(ModBlocks.POLLUTION_MONITOR);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> DISPLAY_PANEL=ITEMS.registerSimpleBlockItem(ModBlocks.DISPLAY_PANEL);
    public static final DeferredItem<BlockItem> FLUID_RESERVOIR=ITEMS.registerSimpleBlockItem("fluid_reservoir",ModBlocks.FLUID_RESERVOIR);
    public static final DeferredItem<BlockItem> FLUID_PIPE=ITEMS.registerSimpleBlockItem("fluid_pipe",ModBlocks.FLUID_PIPE);
    public static final DeferredItem<PipelineFittingItem> FLUID_PUMP=fitting("fluid_pump",Instrument.Type.PUMP);
    public static final DeferredItem<PipelineFittingItem> FLUID_COMPRESSOR=fitting("fluid_compressor",Instrument.Type.COMPRESSOR);
    public static final DeferredItem<PipelineFittingItem> PRESSURE_CONTROL_VALVE=fitting("pressure_control_valve",Instrument.Type.PRESSURE_VALVE);
    public static final DeferredItem<BlockItem> FLUID_GENERATOR=ITEMS.registerSimpleBlockItem("fluid_generator",ModBlocks.FLUID_GENERATOR);
    public static final DeferredItem<BlockItem> GAS_INTAKE=ITEMS.registerSimpleBlockItem("gas_intake",ModBlocks.GAS_INTAKE);
    public static final DeferredItem<BlockItem> LIQUID_HOPPER=ITEMS.registerSimpleBlockItem("liquid_hopper",ModBlocks.LIQUID_HOPPER);
    public static final DeferredItem<BlockItem> WATER_INTAKE=ITEMS.registerSimpleBlockItem("water_intake",ModBlocks.WATER_INTAKE);
    public static final DeferredItem<BlockItem> WASTE_OUTFALL=ITEMS.registerSimpleBlockItem("waste_outfall",ModBlocks.WASTE_OUTFALL);
    public static final DeferredItem<BlockItem> DIVERTER_VALVE=ITEMS.registerSimpleBlockItem("diverter_valve",ModBlocks.DIVERTER_VALVE);
    public static final DeferredItem<BlockItem> FLUID_VOID=ITEMS.registerSimpleBlockItem("fluid_void",ModBlocks.FLUID_VOID);
    public static final DeferredItem<PipelineFittingItem> INLINE_FILTER=fitting("inline_filter",Instrument.Type.FILTER);
    public static final DeferredItem<BlockItem> PIPE_RACK=ITEMS.registerSimpleBlockItem("pipe_rack",ModBlocks.PIPE_RACK);
    public static final DeferredItem<com.wormzjl.icheme.world.item.RecoveredSolidsItem> RECOVERED_SOLIDS=ITEMS.registerItem("recovered_solids",com.wormzjl.icheme.world.item.RecoveredSolidsItem::new);
    public static final DeferredItem<BlockItem> EQUIPMENT_CONSTRUCTOR=ITEMS.registerSimpleBlockItem("equipment_constructor",ModBlocks.EQUIPMENT_CONSTRUCTOR);
    public static final DeferredItem<BlockItem> SHAFT=ITEMS.registerSimpleBlockItem("shaft",ModBlocks.SHAFT);
    public static final DeferredItem<BlockItem> CREATIVE_POWER=ITEMS.registerSimpleBlockItem("creative_power",ModBlocks.CREATIVE_POWER);
    public static final DeferredItem<BlockItem> CREATIVE_MOTOR=ITEMS.registerSimpleBlockItem("creative_motor",ModBlocks.CREATIVE_MOTOR);
    public static final DeferredItem<net.minecraft.world.item.Item> FLUID_DEBUGGER=ITEMS.registerSimpleItem("fluid_debugger",new net.minecraft.world.item.Item.Properties().stacksTo(1));
    public static final DeferredItem<PipeLayingToolItem> PIPE_LAYING_TOOL =
            ITEMS.registerItem("pipe_laying_tool", PipeLayingToolItem::new);
    public static final DeferredItem<PipelineFittingItem> PIPELINE_SIGHT_GLASS=fitting("pipeline_sight_glass",Instrument.Type.SIGHT_GLASS);
    public static final DeferredItem<PipelineFittingItem> PIPELINE_SHUTOFF_VALVE=fitting("pipeline_shutoff_valve",Instrument.Type.SHUTOFF);
    public static final DeferredItem<PipelineFittingItem> PIPELINE_CHECK_VALVE=fitting("pipeline_check_valve",Instrument.Type.CHECK);
    // Batch 2026-11-15-fluid-interfaces, pipe fittings (W6, W7).
    /** A restriction orifice plate (W6): its bore ratio on the item ({@link #ORIFICE_SETTINGS}). */
    public static final DeferredItem<PipelineFittingItem> ORIFICE_PLATE=fitting("orifice_plate",Instrument.Type.ORIFICE);
    /** An automated shutoff valve (W7): open or closed by hand or by a loop. */
    public static final DeferredItem<PipelineFittingItem> AUTOMATED_SHUTOFF_VALVE=fitting("automated_shutoff_valve",Instrument.Type.ACTUATED_VALVE);
    // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9).
    public static final DeferredItem<net.minecraft.world.item.BlockItem> ALARM_BEACON=ITEMS.registerSimpleBlockItem(ModBlocks.ALARM_BEACON);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> POLLUTED_SOIL=ITEMS.registerSimpleBlockItem(ModBlocks.POLLUTED_SOIL);

    public static final DeferredItem<BlockItem> PROCESS_SIMULATOR = ITEMS.registerSimpleBlockItem(
            "process_simulator",
            ModBlocks.PROCESS_SIMULATOR
    );

    public static final DeferredItem<com.wormzjl.icheme.world.item.GaugeItem> PRESSURE_GAUGE = ITEMS.registerItem("pressure_gauge", p -> new com.wormzjl.icheme.world.item.GaugeItem(p, GaugeSettings.PRESSURE));
    public static final DeferredItem<com.wormzjl.icheme.world.item.GaugeItem> TEMPERATURE_GAUGE = ITEMS.registerItem("temperature_gauge", p -> new com.wormzjl.icheme.world.item.GaugeItem(p, GaugeSettings.TEMPERATURE));
    public static final DeferredItem<com.wormzjl.icheme.world.item.AccessoryWrenchItem> ACCESSORY_WRENCH = ITEMS.registerItem("accessory_wrench", com.wormzjl.icheme.world.item.AccessoryWrenchItem::new);
    /** A pump repair kit (W10b): used on a pump casing or an in-line pump, it restores the pump's health. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.RepairKitItem> REPAIR_KIT = ITEMS.registerItem("repair_kit", com.wormzjl.icheme.world.item.RepairKitItem::new);
    /** The handheld pollution meter (batch 2026-11-15-pollution-system, WP8): held, it reads the cube's air; used, the full reading in chat. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.PollutionMeterItem> POLLUTION_METER = ITEMS.registerItem("pollution_meter", com.wormzjl.icheme.world.item.PollutionMeterItem::new);
    /** The respirator (batch 2026-11-18-respirator): worn on the head (or a Curios head slot), it divides the breathed index by 50 while its filter lasts. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.RespiratorItem> RESPIRATOR = ITEMS.registerItem("respirator", com.wormzjl.icheme.world.item.RespiratorItem::new);
    /** The respirator's consumable filter: one combined cartridge for every channel (owner). */
    public static final DeferredItem<com.wormzjl.icheme.world.item.RespiratorFilterItem> RESPIRATOR_FILTER_ITEM = ITEMS.registerItem("respirator_filter", com.wormzjl.icheme.world.item.RespiratorFilterItem::new);
    /** Ash (batch 2026-12-09-boiler-revision D7): 80 kg of a solid fire's bottom ash, given at its ash outlet. */
    public static final DeferredItem<net.minecraft.world.item.Item> ASH = ITEMS.registerSimpleItem("ash");
    /** A catalyst (batch 2026-12-12-catalyst-item-shop, C1.2): 100 kg an item, its design and wear on it by value. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.CatalystItem> CATALYST = ITEMS.registerItem("catalyst", com.wormzjl.icheme.world.item.CatalystItem::new);
    /** An adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1): 100 kg an item, its record's id on it. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.AdsorbentItem> ADSORBENT = ITEMS.registerItem("adsorbent", com.wormzjl.icheme.world.item.AdsorbentItem::new);
    /** The catalyst shop (C1.3): designs, makes and regenerates catalysts. */
    public static final DeferredItem<BlockItem> CATALYST_SHOP = ITEMS.registerSimpleBlockItem("catalyst_shop", ModBlocks.CATALYST_SHOP);

    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> PRESSURE_PROBE=sensor("pressure_probe",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE);
    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> TEMPERATURE_PROBE=sensor("temperature_probe",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE);
    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> FLOWMETER=sensor("flowmeter",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW);
    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> DIGITAL_LEVEL_METER=sensor("digital_level_meter",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.LEVEL);
    /** A steam turbine's speed pickup (W3): mounted on its coupling guard, it works the turbine's governor valve. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> SPEED_SENSOR=sensor("speed_sensor",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.SPEED);
    /** The composition sensor, an analyser (batch 2026-12-01-control-system, brief 6): a reservoir's sample tap or a straight pipe. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.SensorItem> COMPOSITION_SENSOR=sensor("composition_sensor",com.wormzjl.icheme.runtime.instrument.Sensor.Kind.COMPOSITION);
    private static DeferredItem<com.wormzjl.icheme.world.item.SensorItem> sensor(String name,com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind){return ITEMS.registerItem(name,p->new com.wormzjl.icheme.world.item.SensorItem(p,kind));}
    public static final DeferredItem<com.wormzjl.icheme.world.item.LiquidLevelGaugeItem> LIQUID_LEVEL_GAUGE = ITEMS.registerItem("liquid_level_gauge", com.wormzjl.icheme.world.item.LiquidLevelGaugeItem::new);
    /** A drum's gas blanketing valve (batch 2026-11-11-gas-blanketing): fitted and removed as the tank's level gauge is. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.LiquidLevelGaugeItem> GAS_BLANKETING_VALVE = ITEMS.registerItem("gas_blanketing_valve", p -> new com.wormzjl.icheme.world.item.LiquidLevelGaugeItem(p, "gas_blanketing_valve"));

    /** A pressure safety valve (batch 2026-11-11-gas-blanketing): fitted on a drum's second top flange or on a pipe, and removed, as the gas blanketing valve is. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.LiquidLevelGaugeItem> PRESSURE_SAFETY_VALVE = ITEMS.registerItem("pressure_safety_valve", p -> new com.wormzjl.icheme.world.item.LiquidLevelGaugeItem(p, "pressure_safety_valve"));
    /** The Field Guide (batch 2026-11-12-tutorial-system, D3): given at first join by the tutorial root's reward; using it opens the guide. */
    public static final DeferredItem<com.wormzjl.icheme.world.item.FieldGuideItem> FIELD_GUIDE = ITEMS.registerItem("field_guide", com.wormzjl.icheme.world.item.FieldGuideItem::new);
    /**
     * The equipment reference items (batch 2026-11-12-tutorial-system, P3; owner decisions D8, O1): one per structure kind,
     * {@code equipment_<kind>}, in {@code Kind} order; no recipe, no loot. A {@code Kind} renamed later needs an alias here.
     */
    public static final java.util.Map<com.wormzjl.icheme.science.equipment.EquipmentShape.Kind, DeferredItem<com.wormzjl.icheme.world.item.EquipmentInfoItem>> EQUIPMENT_INFO = equipmentInfo();

    private static java.util.Map<com.wormzjl.icheme.science.equipment.EquipmentShape.Kind, DeferredItem<com.wormzjl.icheme.world.item.EquipmentInfoItem>> equipmentInfo() {
        var out = new java.util.EnumMap<com.wormzjl.icheme.science.equipment.EquipmentShape.Kind, DeferredItem<com.wormzjl.icheme.world.item.EquipmentInfoItem>>(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.class);
        for (var kind : com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.values())
            out.put(kind, ITEMS.registerItem(com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo.itemId(kind), p -> new com.wormzjl.icheme.world.item.EquipmentInfoItem(p, kind)));
        return java.util.Collections.unmodifiableMap(out);
    }

    private ModItems() {
    }

    private static DeferredItem<PipelineFittingItem> fitting(String name,Instrument.Type type){return ITEMS.registerItem(name,p->new PipelineFittingItem(p,type));}

    /** Registers the item settings components and the items. */
    public static void register(IEventBus modEventBus) {
        COMPONENTS.register(modEventBus);
        ARMOR_MATERIALS.register(modEventBus);
        ITEMS.register(modEventBus);
    }
}
