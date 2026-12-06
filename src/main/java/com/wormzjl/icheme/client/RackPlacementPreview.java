package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shows the support that would join the racks next to the placement cell. A blocked placement is drawn red. */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class RackPlacementPreview {
    private static final ResourceLocation PLATE = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "block/painted_shell");
    private static final RenderType TYPE = RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);
    private static final int FRAME = 0xB0D8FF, ALPHA = 140;
    /** Previews kept for the frames shown; a frame is its shape and its steel bits, a handful in play. */
    private static final int CACHE = 32;
    private static final Map<RackGeometry.Rack, List<Mesh.Polygon>> PREVIEWS = new LinkedHashMap<>(CACHE, .75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<RackGeometry.Rack, List<Mesh.Polygon>> eldest) {
            return size() > CACHE;
        }
    };

    /** The rack a click would place now: its cell, its frame and whether the cell takes it. Render thread only. */
    private record Shown(BlockPos cell, RackGeometry.Rack frame, boolean refused) {
    }

    private static @Nullable Shown shown;

    private RackPlacementPreview() {
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        shown = mc.level == null || mc.player == null || mc.screen != null ? null : aimed(mc.level, mc.player, mc.hitResult);
    }

    /** The rack the player's click at {@code hit} would place, or null where it would place none. */
    private static @Nullable Shown aimed(Level level, Player player, @Nullable HitResult hit) {
        var hand = hand(player);
        if (hand == null || !(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) return null;
        var context = new BlockPlaceContext(player, hand, player.getItemInHand(hand), block);
        var cell = context.getClickedPos();
        if (level.isOutsideBuildHeight(cell) || !level.hasChunkAt(cell)) return null;
        var state = ModBlocks.PIPE_RACK.get().getStateForPlacement(context);
        boolean refused = !context.canPlace() || !level.isUnobstructed(state, cell, CollisionContext.of(player)) || !level.getWorldBorder().isWithinBounds(cell);
        return new Shown(cell, PipeRackBlock.gridFrame(level, cell), refused);
    }

    /** The hand that would place a rack: the main hand holding one, else the off hand holding one beside an empty main hand. */
    private static @Nullable InteractionHand hand(Player player) {
        var rack = ModItems.PIPE_RACK.get();
        if (player.getMainHandItem().is(rack)) return InteractionHand.MAIN_HAND;
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().is(rack) ? InteractionHand.OFF_HAND : null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var at = shown;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || at == null) return;
        var mc = Minecraft.getInstance();
        var sprite = mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS).getSprite(PLATE);
        var preview = PREVIEWS.computeIfAbsent(at.frame, frame -> RackGeometry.polygons(frame, List.of()));
        var buffers = mc.renderBuffers().bufferSource();
        var consumer = buffers.getBuffer(TYPE);
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        ghost(consumer, pose, camera, sprite, at.cell, preview, at.refused ? LineToolMarkers.REFUSED : FRAME);
        buffers.endBatch(TYPE);
    }

    /** {@code polygons} drawn translucent in {@code colour} on the plate sprite at {@code cell}, as the laying tool draws its ghost. */
    private static void ghost(VertexConsumer consumer, PoseStack pose, Vec3 camera, TextureAtlasSprite sprite, BlockPos cell, List<Mesh.Polygon> polygons, int colour) {
        pose.pushPose();
        pose.translate(cell.getX() - camera.x, cell.getY() - camera.y, cell.getZ() - camera.z);
        var last = pose.last();
        for (var polygon : polygons) {
            double[] p = polygon.positions(), uv = polygon.uvs(), n = polygon.normals();
            // A fan of quads, as the chunk model bakes it; a last single triangle repeats its final vertex.
            for (int first = 1; first + 1 < polygon.size(); first += 2)
                for (int corner : new int[]{0, first, first + 1, Math.min(first + 2, polygon.size() - 1)})
                    consumer.addVertex(last, (float) p[3 * corner], (float) p[3 * corner + 1], (float) p[3 * corner + 2])
                            .setColor(colour >> 16 & 0xFF, colour >> 8 & 0xFF, colour & 0xFF, ALPHA)
                            .setUv(sprite.getU((float) uv[2 * corner]), sprite.getV((float) uv[2 * corner + 1]))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                            .setNormal(last, (float) n[3 * corner], (float) n[3 * corner + 1], (float) n[3 * corner + 2]);
        }
        pose.popPose();
    }
}
