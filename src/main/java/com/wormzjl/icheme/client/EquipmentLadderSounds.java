package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.level.block.EquipmentInteriorBlock;
import com.wormzjl.icheme.world.level.block.EquipmentShellBlock;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.SoundType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the local player a footstep while climbing an equipment ladder's position-dependent climb zone, up or down, at
 * vanilla's ladder cadence ({@code Entity.move}): the climb adds 0.6 × |Δy| a tick to a running distance, and a step plays
 * each time that distance passes the next whole number, one step per 1/0.6 ≈ 1.67 blocks. Client only: the step plays
 * through {@code LocalPlayer.playSound}, so only the climbing player hears it.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class EquipmentLadderSounds {
    /** Vanilla's step distance per block moved. */
    private static final double STEP_SHARE = .6;
    /** The rolling ladder moves at most .3 blocks per tick. A jump, a fall or a position correction can be larger. */
    private static final double MAX_RISE = .32;

    private static @Nullable LocalPlayer climber;
    /** The running step distance and the value at which the next step plays, as vanilla's {@code moveDist} and {@code nextStep}. */
    private static double distance, nextStep = 1;

    private EquipmentLadderSounds() {}

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        if (player != climber) {
            climber = player;
            distance = 0;
            nextStep = 1;
        }

        // This event sees player movement before the separate client tick hook lifts players with a floating roof.
        double climb = Math.abs(player.getY() - player.yo);
        if (climb == 0 || climb > MAX_RISE || !player.isAlive() || player.isSilent()
                || player.onGround() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.isInWater() || !onEquipmentLadder(player)) return;

        distance += STEP_SHARE * climb;
        if (distance <= nextStep) return;

        nextStep = (int) distance + 1;
        var metal = SoundType.METAL;
        player.playSound(metal.getStepSound(), metal.getVolume() * .15F, metal.getPitch());
    }

    private static boolean onEquipmentLadder(LocalPlayer player) {
        // onClimbable first refreshes the cached ladder position, including NeoForge's bounding-box ladder option.
        if (!player.onClimbable()) return false;
        var pos = player.getLastClimbablePos().orElse(null);
        if (pos == null) return false;
        var state = player.level().getBlockState(pos);
        var block = state.getBlock();
        // Let vanilla handle steps if a data pack adds this block to the climbable tag.
        return !state.is(BlockTags.CLIMBABLE)
                && (block instanceof EquipmentShellBlock || block instanceof EquipmentInteriorBlock || block instanceof PipeRackBlock);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        climber = null;
    }
}
