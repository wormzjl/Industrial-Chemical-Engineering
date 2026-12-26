package com.wormzjl.icheme.registry;

import com.wormzjl.icheme.IChemE;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's creative tabs: the main tab and the equipment guide. A holder of its own, as the blocks and items have, so that {@link IChemE}'s static state (its
 * logger, read by unit tests on repair paths) touches no registry: a registry needs Minecraft bootstrapped.
 */
public final class ModCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, IChemE.MOD_ID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.icheme"))
            .icon(() -> ModItems.PRESSURE_CONTROL_VALVE.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(ModItems.FIELD_GUIDE.get());
                output.accept(ModItems.PROCESS_SIMULATOR.get());
                output.accept(ModItems.PRESSURE_PROBE.get());
                output.accept(ModItems.TEMPERATURE_PROBE.get());
                output.accept(ModItems.FLOWMETER.get());
                output.accept(ModItems.DIGITAL_LEVEL_METER.get());
                output.accept(ModItems.COMPOSITION_SENSOR.get());
                output.accept(ModItems.SPEED_SENSOR.get());
                output.accept(ModItems.PRESSURE_GAUGE.get());
                output.accept(ModItems.TEMPERATURE_GAUGE.get());
                output.accept(ModItems.POLLUTION_METER.get());
                output.accept(ModItems.RESPIRATOR.get());
                output.accept(ModItems.RESPIRATOR_FILTER_ITEM.get());
                output.accept(ModItems.ASH.get());
                output.accept(ModItems.LIQUID_LEVEL_GAUGE.get());
                output.accept(ModItems.GAS_BLANKETING_VALVE.get());
                output.accept(ModItems.PRESSURE_SAFETY_VALVE.get());
                output.accept(ModItems.ACCESSORY_WRENCH.get());
                output.accept(ModItems.REPAIR_KIT.get());
                output.accept(ModItems.PIPE_LAYING_TOOL.get());
                output.accept(ModItems.DATA_CABLE.get());
                    output.accept(ModItems.POWER_CABLE.get());
                output.accept(ModItems.LOCAL_CONTROLLER.get());
                output.accept(ModItems.DCS.get());
                output.accept(ModItems.POLLUTION_MONITOR.get());
                output.accept(ModItems.DISPLAY_PANEL.get());
                output.accept(ModItems.POLLUTED_SOIL.get());
                output.accept(ModItems.PIPE_RACK.get());
                output.accept(ModItems.PIPELINE_SIGHT_GLASS.get());
                output.accept(ModItems.PIPELINE_SHUTOFF_VALVE.get());
                output.accept(ModItems.PIPELINE_CHECK_VALVE.get());
                // Batch 2026-11-15-fluid-interfaces, pipe fittings (W6, W7).
                output.accept(ModItems.ORIFICE_PLATE.get());
                output.accept(ModItems.AUTOMATED_SHUTOFF_VALVE.get());
                // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9).
                output.accept(ModItems.ALARM_BEACON.get());
                output.accept(ModItems.FLUID_RESERVOIR.get());
                output.accept(ModItems.FLUID_PIPE.get());
                output.accept(ModItems.FLUID_PUMP.get());
                output.accept(ModItems.FLUID_COMPRESSOR.get());
                output.accept(ModItems.PRESSURE_CONTROL_VALVE.get());
                output.accept(ModItems.FLUID_GENERATOR.get());
                output.accept(ModItems.GAS_INTAKE.get());
                output.accept(ModItems.LIQUID_HOPPER.get());
                output.accept(ModItems.WATER_INTAKE.get());
                output.accept(ModItems.WASTE_OUTFALL.get());
                output.accept(ModItems.DIVERTER_VALVE.get());
                output.accept(ModItems.FLUID_VOID.get());
                output.accept(ModItems.INLINE_FILTER.get());
                output.accept(ModItems.RECOVERED_SOLIDS.get());
                output.accept(ModItems.FLUID_DEBUGGER.get());
                output.accept(ModItems.EQUIPMENT_CONSTRUCTOR.get());
                // Batch 2026-12-12-catalyst-item-shop (C1.2, C1.3): the shop, and the kinetics' reference catalyst, fresh.
                output.accept(ModItems.CATALYST_SHOP.get());
                var reference = com.wormzjl.icheme.science.material.MaterialRuntime.active().catalysts().designs().get(com.wormzjl.icheme.world.item.CatalystItem.REFERENCE);
                if (reference != null) output.accept(com.wormzjl.icheme.world.item.CatalystItem.fresh(reference.design(), 1));
                // Batch 2026-12-25-pressure-swing-adsorption (W1): one adsorbent, the first by id.
                com.wormzjl.icheme.science.material.MaterialRuntime.active().adsorbents().adsorbents().keySet().stream().findFirst()
                        .ifPresent(id -> output.accept(com.wormzjl.icheme.world.item.AdsorbentItem.stack(id, 1)));
                output.accept(ModItems.SHAFT.get());
                output.accept(ModItems.CREATIVE_MOTOR.get());
                output.accept(ModItems.CREATIVE_POWER.get());
                // The placeholder crude oil (batch 2026-11-15-fluid-interfaces, W3, D9): only while no other mod's fluid is in c:crude_oil.
                if (!ModFluids.othersInTag()) output.accept(ModFluids.CRUDE_OIL_BUCKET.get());
            })
            .build());
    /** The equipment reference items (batch 2026-11-12-tutorial-system, P3), in {@code Kind} order, after the main tab. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EQUIPMENT_GUIDE = CREATIVE_TABS.register("equipment_guide", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.icheme.equipment_guide"))
            .withTabsBefore(MAIN.getId())
            .icon(() -> ModItems.EQUIPMENT_INFO.get(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.BATCH_STILL).get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                for (var item : ModItems.EQUIPMENT_INFO.values()) output.accept(item.get());
            })
            .build());

    private ModCreativeTabs() {
    }

    public static void register(IEventBus modEventBus) {
        CREATIVE_TABS.register(modEventBus);
    }
}
