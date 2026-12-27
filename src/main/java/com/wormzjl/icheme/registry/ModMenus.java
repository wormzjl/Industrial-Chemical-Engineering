package com.wormzjl.icheme.registry;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.inventory.ProcessSimulatorMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, IChemE.MOD_ID);
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.FluidDeviceMenu>> FLUID_DEVICE=MENU_TYPES.register("fluid_device",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.FluidDeviceMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.wormzjl.icheme.world.inventory.PipelineToolMenu>> PIPELINE_TOOL =
            MENU_TYPES.register("pipeline_tool", () -> IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.PipelineToolMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<ProcessSimulatorMenu>> PROCESS_SIMULATOR =
            MENU_TYPES.register(
                    "process_simulator",
                    () -> IMenuTypeExtension.create(ProcessSimulatorMenu::new)
            );

    public static final DeferredHolder<MenuType<?>, MenuType<com.wormzjl.icheme.world.inventory.GaugeMenu>> GAUGE = MENU_TYPES.register("gauge", () -> IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.GaugeMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.wormzjl.icheme.world.inventory.AssemblyMenu>> ASSEMBLY = MENU_TYPES.register("assembly", () -> IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.AssemblyMenu::new));

    /** A machine's own page (batch 2026-11-03-rotating-machinery, W7). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.wormzjl.icheme.world.inventory.MachineMenu>> MACHINE = MENU_TYPES.register("machine", () -> IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.MachineMenu::new));
    /** An electrical substation's own page (batch 2026-12-01-control-system, brief 18). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.wormzjl.icheme.world.inventory.SubstationMenu>> SUBSTATION = MENU_TYPES.register("substation", () -> IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.SubstationMenu::new));

    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.ControlPanelMenu>> CONTROL_PANEL=MENU_TYPES.register("control_panel",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.ControlPanelMenu::new));
    // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9).
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.AlarmBeaconMenu>> ALARM_BEACON=MENU_TYPES.register("alarm_beacon",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.AlarmBeaconMenu::new));
    // Batch 2026-12-09-boiler-revision D8: a solid fire's feeder, the first menu with item slots.
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.FeederMenu>> FEEDER=MENU_TYPES.register("feeder",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.FeederMenu::new));
    /** A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2). */
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.ReactorCatalystMenu>> REACTOR_CATALYST=MENU_TYPES.register("reactor_catalyst",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.ReactorCatalystMenu::new));
    /** An adsorber set's adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1). */
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.AdsorberChargeMenu>> ADSORBER_CHARGE=MENU_TYPES.register("adsorber_charge",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.AdsorberChargeMenu::new));
    // Batch 2026-12-12-catalyst-item-shop C1.4: the catalyst shop, its input and output slots.
    public static final DeferredHolder<MenuType<?>,MenuType<com.wormzjl.icheme.world.inventory.CatalystShopMenu>> CATALYST_SHOP=MENU_TYPES.register("catalyst_shop",()->IMenuTypeExtension.create(com.wormzjl.icheme.world.inventory.CatalystShopMenu::new));
    private ModMenus() {
    }

    public static void register(IEventBus modEventBus) {
        MENU_TYPES.register(modEventBus);
    }
}
