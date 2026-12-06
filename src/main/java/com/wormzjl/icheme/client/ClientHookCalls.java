package com.wormzjl.icheme.client;

import com.wormzjl.icheme.ClientHooks;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ModelledBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PollutionMonitorBlockEntity;
import com.wormzjl.icheme.client.fx.state.ProcessStates;
import com.wormzjl.icheme.client.gui.tutorial.GuideClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The client's side of {@link ClientHooks}, installed by {@link IChemEClient#setup}. */
final class ClientHookCalls implements ClientHooks.Calls {
    @Override
    public <T extends BlockEntity & DataPort.Owner> void socketLoaded(T host) {
        DataControlRenderer.loaded(host);
    }

    @Override
    public void socketUnloaded(BlockEntity host) {
        DataControlRenderer.unloaded(host);
    }

    @Override
    public void socketsChanged(Level level) {
        DataControlRenderer.socketsChanged(level);
    }

    @Override
    public void beaconTracked(AlarmBeaconBlockEntity beacon) {
        AlarmBeaconSounds.track(beacon);
    }

    @Override
    public void beaconForgotten(AlarmBeaconBlockEntity beacon) {
        AlarmBeaconSounds.forget(beacon);
    }

    @Override
    public boolean wallUsed(BlockPos pos, boolean settings) {
        return DisplayWallClient.use(pos, settings);
    }

    @Override
    public boolean guideKey(int keyCode, int scanCode) {
        return GuideClient.KEY.matches(keyCode, scanCode);
    }

    @Override
    public boolean guideMouse(int button) {
        return GuideClient.KEY.matchesMouse(button);
    }

    @Override
    public @org.jetbrains.annotations.Nullable Component guideKeyName() {
        return GuideClient.KEY.isUnbound() ? null : GuideClient.KEY.getTranslatedKeyMessage();
    }

    @Override
    public void openItemGuide(String itemId) {
        var screen = Minecraft.getInstance().screen;
        if (screen != null) GuideClient.openItemGuide(itemId, screen);
    }

    @Override
    public void openGuide() {
        GuideClient.open();
    }

    @Override
    public void openGuidePage(String id) {
        GuideClient.openPage(id);
    }

    @Override
    public void openConstructor(BlockPos position) {
        EquipmentClient.openConstructor(position);
    }

    @Override
    public void monitorLoaded(PollutionMonitorBlockEntity monitor) {
        DataControlRenderer.loaded(monitor);
    }

    @Override
    public void monitorUnloaded(PollutionMonitorBlockEntity monitor) {
        DataControlRenderer.unloaded(monitor);
    }

    @Override
    public void wallPanelLoaded(DisplayPanelBlockEntity panel) {
        DisplayWallClient.loaded(panel);
    }

    @Override
    public void wallPanelUnloaded(DisplayPanelBlockEntity panel) {
        DisplayWallClient.unloaded(panel);
    }

    @Override
    public void rotationDiscovered(BlockPos position) {
        RotationAnimation.discover(position);
    }

    @Override
    public void moverTracked(BlockEntity cell) {
        MoverSounds.track(cell);
    }

    @Override
    public void moverForgotten(BlockEntity cell) {
        MoverSounds.forget(cell);
    }

    @Override
    public void shellTracked(EquipmentShellBlockEntity cell) {
        DriverSounds.track(cell);
        ProcessStates.track(cell);
    }

    @Override
    public void shellForgotten(EquipmentShellBlockEntity cell) {
        DriverSounds.forget(cell);
        ProcessStates.forget(cell);
    }

    @Override
    public void weepsTracked(EquipmentShellBlockEntity cell) {
        WallWeeps.track(cell);
    }

    @Override
    public void weepsForgotten(EquipmentShellBlockEntity cell) {
        WallWeeps.forget(cell);
    }

    @Override
    public void instrumentsForgotten(BlockPos position) {
        InstrumentRenderer.forget(position);
    }

    @Override
    public void sightGlassForgotten(BlockPos position) {
        SightGlassRenderer.forget(position);
    }

    @Override
    public boolean valveClicked(Level level, BlockPos position, BlockState state) {
        return ValveTurnRenderer.clicked(level, position, state);
    }

    @Override
    public void valveTurned(Level level, BlockPos position, BlockState state, int target) {
        ValveTurnRenderer.turned(level, position, state, target);
    }

    @Override
    public boolean valveApart(BlockPos position) {
        return ValveTurns.CLIENT.apart(position.asLong());
    }

    @Override
    public void reflectionUpdated(ModelledBlockEntity entity) {
        PipeReflectionIndex.update(entity);
    }

    @Override
    public void reflectionRemoved(ModelledBlockEntity entity) {
        PipeReflectionIndex.remove(entity);
    }
}
