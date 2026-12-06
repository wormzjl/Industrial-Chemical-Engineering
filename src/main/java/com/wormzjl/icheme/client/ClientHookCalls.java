package com.wormzjl.icheme.client;

import com.wormzjl.icheme.ClientHooks;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.client.gui.tutorial.GuideClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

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
}
