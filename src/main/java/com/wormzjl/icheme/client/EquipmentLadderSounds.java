package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.level.block.EquipmentInteriorBlock;
import com.wormzjl.icheme.world.level.block.EquipmentShellBlock;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

/** Gives the local player a footstep while climbing an equipment ladder's position-dependent climb zone. */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class EquipmentLadderSounds {
    /** Play about every two rungs, with a short minimum gap between sounds. */
    private static final double STEP_DISTANCE = .5;
    private static final int STEP_GAP = 5;
    /** The rolling ladder rises at most .3 blocks per tick. A jump or a position correction can be larger. */
    private static final double MAX_RISE = .32;

    private static @Nullable LocalPlayer climber;
    private static @Nullable Vec3 previousPosition;
    private static int previousTick, lastStepTick;
    private static double distance;

    private EquipmentLadderSounds() {}

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        if (player != climber) {
            climber = player;
            previousPosition = null;
            lastStepTick = player.tickCount - STEP_GAP;
        }

        // This event sees player movement before the separate client tick hook lifts players with a floating roof.
        double rise = player.getY() - player.yo;
        var input = player.input;
        boolean climbingInput = input.jumping || input.forwardImpulse != 0 || input.leftImpulse != 0;
        if (!climbingInput || rise <= 0 || rise > MAX_RISE || !player.isAlive() || player.isSilent()
                || player.onGround() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.isInWater() || !onEquipmentLadder(player)) {
            previousPosition = null;
            return;
        }

        // The old coordinates are captured at tick start. A position update between player ticks breaks the climb.
        if (previousPosition == null || previousTick + 1 != player.tickCount
                || previousPosition.x != player.xo || previousPosition.y != player.yo || previousPosition.z != player.zo) distance = 0;
        previousPosition = player.position();
        previousTick = player.tickCount;
        distance = Math.min(STEP_DISTANCE, distance + rise);
        if (distance < STEP_DISTANCE || player.tickCount - lastStepTick < STEP_GAP) return;

        distance = 0;
        lastStepTick = player.tickCount;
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
        previousPosition = null;
    }
}
