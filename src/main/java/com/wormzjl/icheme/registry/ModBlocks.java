package com.wormzjl.icheme.registry;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.level.block.ExchangerPipeSupportBlock;
import com.wormzjl.icheme.world.level.block.ProcessSimulatorBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(IChemE.MOD_ID);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> FLUID_RESERVOIR=fluid("fluid_reservoir",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> FLUID_PIPE=fluid("fluid_pipe",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> FLUID_GENERATOR=fluid("fluid_generator",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> FLUID_VOID=fluid("fluid_void",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VOID);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> INLINE_FILTER=fluid("inline_filter",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.FILTER);
    /** A three-way diverter valve (batch 2026-11-09-batch-distiller). */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> DIVERTER_VALVE=fluid("diverter_valve",com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.DIVERTER_VALVE);
    /** A gas intake (batch 2026-11-15-fluid-interfaces, W2): the atmosphere as a generator. */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> GAS_INTAKE=fluid("gas_intake",com.wormzjl.icheme.world.level.block.FluidDeviceBlock::intake);
    /** A liquid hopper (batch 2026-11-15-fluid-interfaces, W4): Forge fluid in, the network's out. */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> LIQUID_HOPPER=fluid("liquid_hopper",com.wormzjl.icheme.world.level.block.FluidDeviceBlock::hopper);
    /** A water intake (batch 2026-11-18-water-intake-outfall): a water body as a generator. */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> WATER_INTAKE=fluid("water_intake",com.wormzjl.icheme.world.level.block.FluidDeviceBlock::waterIntake);
    /** A waste outfall (batch 2026-11-18-water-intake-outfall): a sink open to the air. */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> WASTE_OUTFALL=fluid("waste_outfall",com.wormzjl.icheme.world.level.block.FluidDeviceBlock::outfall);
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.LinePieceBlock> LINE_PIECE=BLOCKS.registerBlock("line_piece",
            com.wormzjl.icheme.world.level.block.LinePieceBlock::new,BlockBehaviour.Properties.of().strength(.5F).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().dynamicShape().noLootTable());
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.ConduitBlock> DATA_CABLE=BLOCKS.registerBlock("data_cable",
            com.wormzjl.icheme.world.level.block.ConduitBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(.5F).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().dynamicShape());
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.ConduitBlock> POWER_CABLE=BLOCKS.registerBlock("power_cable",
            p->new com.wormzjl.icheme.world.level.block.ConduitBlock(p,com.wormzjl.icheme.science.equipment.CableMedium.POWER),BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(.5F).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().dynamicShape());
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.ControlPanelBlock> LOCAL_CONTROLLER=controlPanel("local_controller");
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.DcsBlock> DCS=BLOCKS.registerBlock("dcs",
            com.wormzjl.icheme.world.level.block.DcsBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3).sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion());
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.CreativePowerBlock> CREATIVE_POWER=BLOCKS.registerBlock("creative_power",
            com.wormzjl.icheme.world.level.block.CreativePowerBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(-1,3600000).sound(SoundType.METAL));
    // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9, decisions A1 and A5): its lamp lights the area at block light 12 while lit.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.AlarmBeaconBlock> ALARM_BEACON=BLOCKS.registerBlock("alarm_beacon",
            com.wormzjl.icheme.world.level.block.AlarmBeaconBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(1.5F).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s->s.getValue(com.wormzjl.icheme.world.level.block.AlarmBeaconBlock.STATE).lit()?12:0));
    // Polluted soil (batch 2026-11-18-ground-pollution, G4b): dirt-like, shovel, random ticks for its recovery.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.PollutedSoilBlock> POLLUTED_SOIL=BLOCKS.registerBlock("polluted_soil",
            com.wormzjl.icheme.world.level.block.PollutedSoilBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY).strength(0.5F).sound(SoundType.GRAVEL).randomTicks());
    // A fixed pollution monitor (batch 2026-11-15-pollution-system, WP10): a post-mounted analyser box with a lamp and a data socket.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.PollutionMonitorBlock> POLLUTION_MONITOR=BLOCKS.registerBlock("pollution_monitor",
            com.wormzjl.icheme.world.level.block.PollutionMonitorBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(com.wormzjl.icheme.world.level.block.PollutionMonitorBlock::light));
    // A display panel (control system brief 20): one full-block cabinet of a display wall.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.DisplayPanelBlock> DISPLAY_PANEL=BLOCKS.registerBlock("display_panel",
            com.wormzjl.icheme.world.level.block.DisplayPanelBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2).sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
    private static DeferredBlock<com.wormzjl.icheme.world.level.block.ControlPanelBlock> controlPanel(String name){return BLOCKS.registerBlock(name,
            com.wormzjl.icheme.world.level.block.ControlPanelBlock::new,BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3).sound(SoundType.METAL).noOcclusion());}
    // A pipe rack (batch 2026-10-26-pipe-laying-system): a thin frame, so light and the faces behind it show through; its shape follows its lanes.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.PipeRackBlock> PIPE_RACK=BLOCKS.registerBlock("pipe_rack",com.wormzjl.icheme.world.level.block.PipeRackBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().dynamicShape());
    private static DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> fluid(String name,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind kind) {
        return fluid(name,p->com.wormzjl.icheme.world.level.block.FluidDeviceBlock.create(kind,p));
    }
    private static DeferredBlock<com.wormzjl.icheme.world.level.block.FluidDeviceBlock> fluid(String name,java.util.function.Function<BlockBehaviour.Properties,com.wormzjl.icheme.world.level.block.FluidDeviceBlock> block) {
        var properties=BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
        // Every device model (the inline filter too, a cast basket strainer since 2026-12-01) leaves part of its block space open:
        // none occludes the neighbouring block's faces in the chunk renderer, and light reaches inside each.
        properties.noOcclusion();
        return BLOCKS.registerBlock(name,block,properties);
    }

    public static final DeferredBlock<ProcessSimulatorBlock> PROCESS_SIMULATOR = BLOCKS.registerBlock(
            "process_simulator",
            ProcessSimulatorBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(3.5F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
    );

    /** The catalyst shop (batch 2026-12-12-catalyst-item-shop, C1.3): designs, makes and regenerates catalysts; it solves nothing. */
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.CatalystShopBlock> CATALYST_SHOP = BLOCKS.registerBlock(
            "catalyst_shop",
            com.wormzjl.icheme.world.level.block.CatalystShopBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.5F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
    );

    public static final DeferredBlock<ExchangerPipeSupportBlock> EXCHANGER_PIPE_SUPPORT = BLOCKS.registerBlock(
            "exchanger_pipe_support", ExchangerPipeSupportBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1, 3600000).sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().noLootTable());

    // Parametric vessels (batch 2026-10-15-custom-equipment-rendering): placed whole by EquipmentStructure, no items, no drops.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.EquipmentShellBlock> EQUIPMENT_SHELL = BLOCKS.registerBlock(
            "equipment_shell",
            com.wormzjl.icheme.world.level.block.EquipmentShellBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1.0F, 3600000.0F).sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().dynamicShape().noLootTable()
    );
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.EquipmentInteriorBlock> EQUIPMENT_INTERIOR = BLOCKS.registerBlock(
            "equipment_interior",
            com.wormzjl.icheme.world.level.block.EquipmentInteriorBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1.0F, 3600000.0F).sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noLootTable()
                    // An open tank's cells collide up to its floating roof, which moves (FloatingRoofs); nothing spawns on it.
                    // A dynamic shape leaves the state unsolid, which lets fluids wash it away: forced solid.
                    .dynamicShape().forceSolidOn().isValidSpawn((state, level, position, type) -> false)
    );
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.EquipmentConstructorBlock> EQUIPMENT_CONSTRUCTOR = BLOCKS.registerBlock(
            "equipment_constructor",
            com.wormzjl.icheme.world.level.block.EquipmentConstructorBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5F).sound(SoundType.METAL).noOcclusion()
    );

    // Rotating machinery (batch 2026-11-03-rotating-machinery): a shaft on one axis and the creative motor; their trains are the engine's.
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.ShaftBlock> SHAFT = BLOCKS.registerBlock(
            "shaft",
            properties->net.neoforged.fml.ModList.get().isLoaded("create")?new com.wormzjl.icheme.compat.create.CreateShaftBlock(properties):new com.wormzjl.icheme.world.level.block.ShaftBlock(properties),
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL).noOcclusion()
    );
    public static final DeferredBlock<com.wormzjl.icheme.world.level.block.CreativeMotorBlock> CREATIVE_MOTOR = BLOCKS.registerBlock(
            "creative_motor",
            com.wormzjl.icheme.world.level.block.CreativeMotorBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3.5F).sound(SoundType.METAL).noOcclusion()
    );

    /** Original positional machine loops of the constructed pumps and compressors; ordinary Blocks sound settings apply. */
    private static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(Registries.SOUND_EVENT,IChemE.MOD_ID);
    public static final DeferredHolder<SoundEvent,SoundEvent> PUMP_RUNNING=loop("pump_running");
    public static final DeferredHolder<SoundEvent,SoundEvent> COMPRESSOR_RUNNING=loop("compressor_running");
    /** The triplex plunger pump's own loop (batch 2026-11-16-supercritical-followups, P4), authored at its rated 300 rpm. */
    public static final DeferredHolder<SoundEvent,SoundEvent> PLUNGER_PUMP_RUNNING=loop("plunger_pump_running");
    /** A pump's cavitation crackle and gas churn (W10c, decision D35), played over its casing loop. */
    public static final DeferredHolder<SoundEvent,SoundEvent> PUMP_CAVITATION=loop("pump_cavitation");
    public static final DeferredHolder<SoundEvent,SoundEvent> PUMP_GAS=loop("pump_gas");
    /** The drivers' own loops, apart from their machine's casing loop (decision D26); the generator plays the motor's sound. */
    public static final DeferredHolder<SoundEvent,SoundEvent> MOTOR_RUNNING=loop("motor_running");
    public static final DeferredHolder<SoundEvent,SoundEvent> GENERATOR_RUNNING=loop("generator_running");
    public static final DeferredHolder<SoundEvent,SoundEvent> TURBINE_RUNNING=loop("turbine_running");
    // The prime movers (batch 2026-11-10-prime-movers): a combustion engine and a gas turbine.
    public static final DeferredHolder<SoundEvent,SoundEvent> ENGINE_RUNNING=loop("engine_running");
    /** A medium-speed engine's running loop, authored at 600 rpm (UnitDesign.ENGINE_MEDIUM_LOOP_RPM). */
    public static final DeferredHolder<SoundEvent,SoundEvent> ENGINE_RUNNING_MEDIUM=loop("engine_running_medium");
    public static final DeferredHolder<SoundEvent,SoundEvent> GAS_TURBINE_RUNNING=loop("gas_turbine_running");
    /** A prime mover's start and stop, one-shots on its speed's crossing of zero (batch 2026-11-10-prime-movers, tools/process-sounds/prime_candidates.py). */
    public static final DeferredHolder<SoundEvent,SoundEvent> ENGINE_START_AIR=loop("engine_start_air"),ENGINE_START_ELECTRIC=loop("engine_start_electric"),ENGINE_STOP=loop("engine_stop"),
            GAS_TURBINE_START=loop("gas_turbine_start"),GAS_TURBINE_STOP=loop("gas_turbine_stop");
    /** Process loops (tools/process-sounds): an elevated flare's roar and pilot hiss, a still's burner, firebox and boiling pot. */
    public static final DeferredHolder<SoundEvent,SoundEvent> FLARE_ROAR=loop("flare_roar");
    public static final DeferredHolder<SoundEvent,SoundEvent> FLARE_PILOT=loop("flare_pilot");
    public static final DeferredHolder<SoundEvent,SoundEvent> BURNER_ROAR=loop("burner_roar");
    public static final DeferredHolder<SoundEvent,SoundEvent> FIRE_DRAUGHT=loop("fire_draught");
    public static final DeferredHolder<SoundEvent,SoundEvent> POT_BOIL=loop("pot_boil");
    /** A weeping wall's thin hiss and drips (batch 2026-11-16-fouling-corrosion, WP4, sounds set A). */
    public static final DeferredHolder<SoundEvent,SoundEvent> WALL_WEEP=loop("wall_weep");
    /**
     * The plant's other sources (batch 2026-11-10-custom-shader-system, PROCESS_SOUNDS_REVIEW.md table 1): a gas or steam
     * valve's and a vent's hiss, a liquid valve's rush, its cavitation (the pump's crackle) and its
     * rattling hiss when it flashes, a fan's whoosh, falling water, a
     * gearbox's whine, and a liquid line's water-hammer knock (a one-shot).
     */
    public static final DeferredHolder<SoundEvent,SoundEvent> VALVE_GAS=loop("valve_gas");
    public static final DeferredHolder<SoundEvent,SoundEvent> VALVE_LIQUID=loop("valve_liquid");
    /** A cavitating liquid valve (the pump's cavitation loop) and a flashing one (hiss and plug rattle), owner 2026-11-10. */
    public static final DeferredHolder<SoundEvent,SoundEvent> VALVE_CAVITATING=loop("valve_cavitating");
    public static final DeferredHolder<SoundEvent,SoundEvent> VALVE_FLASHING=loop("valve_flashing");
    public static final DeferredHolder<SoundEvent,SoundEvent> FAN_WHOOSH=loop("fan_whoosh");
    public static final DeferredHolder<SoundEvent,SoundEvent> WATER_FALL=loop("water_fall");
    public static final DeferredHolder<SoundEvent,SoundEvent> GEAR_WHINE=loop("gear_whine");
    /** A desalter's transformer under its field's load (batch 2026-11-16-solute-reaction-system, WP6 P2). */
    public static final DeferredHolder<SoundEvent,SoundEvent> TRANSFORMER_HUM=loop("transformer_hum");
    public static final DeferredHolder<SoundEvent,SoundEvent> PIPE_KNOCK=loop("pipe_knock");
    /** An adsorber set's next bed opening to the tail gas header, a one-shot (batch 2026-12-25-pressure-swing-adsorption). */
    public static final DeferredHolder<SoundEvent,SoundEvent> ADSORBER_SWITCH=loop("adsorber_switch");
    /** A steam ejector's motive jet (batch 2026-11-10-steam-ejector-flow). */
    public static final DeferredHolder<SoundEvent,SoundEvent> EJECTOR_JET=loop("ejector_jet");
    /** A hand valve's quarter turn at the click, a one-shot (owner 2026-11-10: tools/process-sounds/valve_turn_candidates.py). */
    public static final DeferredHolder<SoundEvent,SoundEvent> VALVE_TURN=loop("valve_turn");
    /**
     * The alarm beacon's horn sounds (W9, decision A8; owner jobs 2026-12-04: one a beacon chooses, {@link com.wormzjl.icheme.runtime.control.AlarmSound}):
     * loops, each heard to about 48 blocks, by sound.
     */
    public static final java.util.Map<com.wormzjl.icheme.runtime.control.AlarmSound,DeferredHolder<SoundEvent,SoundEvent>> ALARM_SOUNDS=alarmSounds();
    /** A pipe a blast destroyed (batch 2026-11-15-pollution-system, WP6a; tools/process-sounds/pipe_burst_synth.py): the rupture, then a gas hiss, a liquid gush or nothing. One-shots. */
    public static final DeferredHolder<SoundEvent,SoundEvent> PIPE_BURST_GAS=loop("pipe_burst_gas"),PIPE_BURST_LIQUID=loop("pipe_burst_liquid"),PIPE_BURST_EMPTY=loop("pipe_burst_empty");
    /**
     * The handheld pollution meter's warning clicks (batch 2026-11-15-pollution-system, WP8): one-second one-shots of 1, 3
     * and 8 clicks, played to the holder once a second by the worst level (tools/process-sounds/meter_tick_synth.py).
     */
    public static final DeferredHolder<SoundEvent,SoundEvent> METER_TICK_SLOW=loop("meter_tick_slow"),METER_TICK_MEDIUM=loop("meter_tick_medium"),
            METER_TICK_FAST=loop("meter_tick_fast");
    /** The fixed pollution monitor's horn (WP10): a 2 s one-shot, played at the block every 2 s while its lamp is red (tools/process-sounds/gas_alarm_synth.py). */
    public static final DeferredHolder<SoundEvent,SoundEvent> GAS_ALARM=loop("gas_alarm");
    private static java.util.Map<com.wormzjl.icheme.runtime.control.AlarmSound,DeferredHolder<SoundEvent,SoundEvent>> alarmSounds(){
        var out=new java.util.EnumMap<com.wormzjl.icheme.runtime.control.AlarmSound,DeferredHolder<SoundEvent,SoundEvent>>(com.wormzjl.icheme.runtime.control.AlarmSound.class);
        for(var s:com.wormzjl.icheme.runtime.control.AlarmSound.values())out.put(s,SOUNDS.register(s.asset(),()->SoundEvent.createFixedRangeEvent(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,s.asset()),48)));
        return java.util.Collections.unmodifiableMap(out);
    }
    private static DeferredHolder<SoundEvent,SoundEvent> loop(String name){return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,name)));}

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        SOUNDS.register(modEventBus);
    }
}
