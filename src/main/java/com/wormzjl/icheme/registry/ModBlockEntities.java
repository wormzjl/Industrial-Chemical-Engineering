package com.wormzjl.icheme.registry;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.level.block.entity.ProcessSimulatorBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, IChemE.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.CreativePowerBlockEntity>> CREATIVE_POWER=BLOCK_ENTITY_TYPES.register("creative_power",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.CreativePowerBlockEntity::new,ModBlocks.CREATIVE_POWER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.PollutionMonitorBlockEntity>> POLLUTION_MONITOR=BLOCK_ENTITY_TYPES.register("pollution_monitor",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.PollutionMonitorBlockEntity::new,ModBlocks.POLLUTION_MONITOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.LinePieceBlockEntity>> LINE_PIECE=BLOCK_ENTITY_TYPES.register("line_piece",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.LinePieceBlockEntity::new,ModBlocks.LINE_PIECE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity>> DATA_CABLE=BLOCK_ENTITY_TYPES.register("data_cable",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity::new,ModBlocks.DATA_CABLE.get(),ModBlocks.POWER_CABLE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity>> CONTROL_PANEL=BLOCK_ENTITY_TYPES.register("control_panel",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity::new,ModBlocks.LOCAL_CONTROLLER.get(),ModBlocks.DCS.get()).build(null));
    // A display panel (control system brief 20).
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity>> DISPLAY_PANEL=BLOCK_ENTITY_TYPES.register("display_panel",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity::new,ModBlocks.DISPLAY_PANEL.get()).build(null));
    // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9).
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity>> ALARM_BEACON=BLOCK_ENTITY_TYPES.register("alarm_beacon",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity::new,ModBlocks.ALARM_BEACON.get()).build(null));
    // The creative motor's data socket (part C of PUMP_SPEED_SHUT_VALVE_REVIEW.md).
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.CreativeMotorBlockEntity>> CREATIVE_MOTOR=BLOCK_ENTITY_TYPES.register("creative_motor",
            ()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.CreativeMotorBlockEntity::new,ModBlocks.CREATIVE_MOTOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity>> FLUID_DEVICE=BLOCK_ENTITY_TYPES.register("fluid_device",()->BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity::new,
            ModBlocks.FLUID_RESERVOIR.get(),ModBlocks.FLUID_PIPE.get(),ModBlocks.FLUID_GENERATOR.get(),ModBlocks.FLUID_VOID.get(),ModBlocks.INLINE_FILTER.get(),ModBlocks.DIVERTER_VALVE.get(),ModBlocks.GAS_INTAKE.get(),ModBlocks.LIQUID_HOPPER.get(),ModBlocks.WATER_INTAKE.get(),ModBlocks.WASTE_OUTFALL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ProcessSimulatorBlockEntity>>
            PROCESS_SIMULATOR = BLOCK_ENTITY_TYPES.register(
                    "process_simulator",
                    () -> BlockEntityType.Builder.of(
                            ProcessSimulatorBlockEntity::new,
                            ModBlocks.PROCESS_SIMULATOR.get()
                    ).build(null)
            );

    /** The catalyst shop (batch 2026-12-12-catalyst-item-shop, C1.3). */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity>>
            CATALYST_SHOP = BLOCK_ENTITY_TYPES.register("catalyst_shop",
                    () -> BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity::new, ModBlocks.CATALYST_SHOP.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity>>
            EQUIPMENT_SHELL = BLOCK_ENTITY_TYPES.register(
                    "equipment_shell",
                    () -> BlockEntityType.Builder.of(
                            com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity::new,
                            ModBlocks.EQUIPMENT_SHELL.get()
                    ).build(null)
            );
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity>>
            EQUIPMENT_CONSTRUCTOR = BLOCK_ENTITY_TYPES.register(
                    "equipment_constructor",
                    () -> BlockEntityType.Builder.of(
                            com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity::new,
                            ModBlocks.EQUIPMENT_CONSTRUCTOR.get()
                    ).build(null)
            );

    private ModBlockEntities() {
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity>>
            PIPE_RACK = BLOCK_ENTITY_TYPES.register("pipe_rack",
                    () -> BlockEntityType.Builder.of(com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity::new, ModBlocks.PIPE_RACK.get()).build(null));

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITY_TYPES.register(modEventBus);
    }
}
