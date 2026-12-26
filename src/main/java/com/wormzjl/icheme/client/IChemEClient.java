package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.gui.screens.inventory.ProcessSimulatorScreen;
import com.wormzjl.icheme.registry.ModMenus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class IChemEClient {
    private IChemEClient() {
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.PROCESS_SIMULATOR.get(), ProcessSimulatorScreen::new);
        event.register(ModMenus.FLUID_DEVICE.get(),com.wormzjl.icheme.client.gui.screens.inventory.FluidDeviceScreen::new);
        event.register(ModMenus.CONTROL_PANEL.get(),com.wormzjl.icheme.client.gui.screens.inventory.ControlPanelScreen::new);
        event.register(ModMenus.ALARM_BEACON.get(),com.wormzjl.icheme.client.gui.screens.inventory.AlarmBeaconScreen::new);
        event.register(ModMenus.GAUGE.get(), com.wormzjl.icheme.client.gui.screens.inventory.GaugeScreen::new);
        event.register(ModMenus.ASSEMBLY.get(), com.wormzjl.icheme.client.gui.screens.inventory.AssemblyScreen::new);
        event.register(ModMenus.MACHINE.get(), com.wormzjl.icheme.client.gui.screens.inventory.MachineScreen::new);
        event.register(ModMenus.SUBSTATION.get(), com.wormzjl.icheme.client.gui.screens.inventory.SubstationScreen::new);
        event.register(ModMenus.FEEDER.get(), com.wormzjl.icheme.client.gui.screens.inventory.FeederScreen::new);
        event.register(ModMenus.CATALYST_SHOP.get(), com.wormzjl.icheme.client.gui.screens.inventory.CatalystShopScreen::new);
        event.register(ModMenus.REACTOR_CATALYST.get(), com.wormzjl.icheme.client.gui.screens.inventory.ReactorCatalystScreen::new);
        event.register(ModMenus.ADSORBER_CHARGE.get(), com.wormzjl.icheme.client.gui.screens.inventory.AdsorberChargeScreen::new);
        event.register(ModMenus.PIPELINE_TOOL.get(), com.wormzjl.icheme.client.gui.screens.inventory.PipelineToolScreen::new);
    }

    /** Common code reaches client-only classes through {@link com.wormzjl.icheme.ClientHooks}, so a dedicated server never loads them. */
    @SubscribeEvent
    public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        com.wormzjl.icheme.ClientHooks.install(new ClientHookCalls());
    }

    /** The display wall's face, drawn by its origin panel (control system brief 20). */
    @SubscribeEvent
    public static void registerRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(com.wormzjl.icheme.registry.ModBlockEntities.DISPLAY_PANEL.get(), DisplayWallRenderer::new);
    }

    /** Resource reloads invalidate the guide's pages and the display walls' font-dependent geometry. */
    @SubscribeEvent
    public static void registerReloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
            com.wormzjl.icheme.client.gui.tutorial.GuideClient.reloaded();
            DisplayWallTextures.reloaded();
        });
    }

    /** The field guide's key (batch 2026-11-12-tutorial-system, P1): default H. */
    @SubscribeEvent
    public static void registerKeys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        event.register(com.wormzjl.icheme.client.gui.tutorial.GuideClient.KEY);
        event.register(com.wormzjl.icheme.client.pollution.PollutionMapClient.LAYER_KEY);
    }

    /** The field guide's one-line tracker, at the top left. */
    @SubscribeEvent
    public static void registerLayers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) {
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "guide_hud"), com.wormzjl.icheme.client.gui.tutorial.GuideHud::render);
    }

    /** The guide key opens the field guide while no screen is open. */
    @SubscribeEvent
    public static void key(net.neoforged.neoforge.client.event.InputEvent.Key event) {
        com.wormzjl.icheme.client.gui.tutorial.GuideClient.key(event);
    }

    /** The field guide asks the server for this player's tutorial progress (batch 2026-11-12-tutorial-system, P1). */
    @SubscribeEvent
    public static void loggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        com.wormzjl.icheme.client.gui.tutorial.GuideClient.hello();
    }

    /** Fluid device identities belong to a world: the remembered last-delivered views go with it. */
    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        com.wormzjl.icheme.network.FluidNetwork.forgetDelivered();
        TankRenderer.clear();
        EquipmentBodyRenderer.release();
        EquipmentReflectionRenderer.release();
        SightGlassRenderer.clear();
        MoverSounds.clear();
        DriverSounds.clear();
        com.wormzjl.icheme.client.fx.sound.FxSounds.clear();
        com.wormzjl.icheme.client.fx.state.ProcessStates.clear();
    }

}
