package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wormzjl.icheme.client.gui.control.WallDetails;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * A display wall's face in the world (control system brief 20, section 4.3), drawn by its origin panel: one quad over the
 * whole wall, {@link #FRONT} in front of the panels' screens, with the wall's picture ({@link DisplayWallTextures}), full
 * bright with no shading ({@code RenderType.text}). Labels and trend traces can draw directly in front of that quad at the
 * game's render resolution. Before the first view the words "NO DATA LINK" (no cable at the
 * wall's socket) or "WAITING". A panel of a group that forms no wall shows the group's state on its lower-left panel.
 * The render box is the whole wall.
 */
public final class DisplayWallRenderer implements BlockEntityRenderer<DisplayPanelBlockEntity> {
    /** How far in front of the screens the face is drawn, blocks: half a model pixel. */
    public static final double FRONT = .5 / 16;
    /** The words' scale on the picture's px. */
    private static final float WORDS = 3;
    /** Outward offsets on the picture's px. Traces sit between the background and the labels. */
    private static final float TRACE_DEPTH = .25f, LABEL_DEPTH = .5f;

    public DisplayWallRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(DisplayPanelBlockEntity panel, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var facing = panel.getBlockState().getValue(DisplayPanelBlock.FACING);
        if (!panel.origin()) {
            if (panel.state() != WallShapes.State.WALL && !panel.getBlockState().getValue(DisplayPanelBlock.LEFT)
                    && !panel.getBlockState().getValue(DisplayPanelBlock.DOWN))
                words(pose, buffers, facing, 1, 1, Component.translatable("gui.icheme.control.wall.state." + panel.state().name().toLowerCase(java.util.Locale.ROOT)).getString());
            return;
        }
        int cols = panel.cols(), rows = panel.rows();
        var pos = panel.getBlockPos();
        var texture = DisplayWallTextures.texture(pos);
        if (texture == null) {
            var mc = Minecraft.getInstance();
            boolean linked = mc.level != null && panel.dataPort() != null && DataControlRenderer.connected(mc.level, panel.dataPort());
            var received = DisplayWallViews.get(pos);
            String status = received == null ? "" : received.view().getString("status");
            if (status.isEmpty()) status = linked ? "waiting" : "no_link";
            words(pose, buffers, facing, cols, rows, Component.translatable("gui.icheme.control.wall." + status).getString());
            return;
        }
        var r = DisplayWallClient.right(facing);
        var n = facing.getNormal();
        double front = DisplayWallClient.SCREEN + FRONT;
        // The lower-left corner of the face, from the origin cell's corner.
        double x = .5 - r.x * .5 + n.getX() * front, y = 0, z = .5 - r.z * .5 + n.getZ() * front;
        float x0 = (float) x, z0 = (float) z, x1 = (float) (x + r.x * cols), z1 = (float) (z + r.z * cols), y0 = (float) y, y1 = rows;
        var m = pose.last().pose();
        var v = buffers.getBuffer(RenderType.text(texture));
        // Counter-clockwise seen from the front; the target's rows run from its bottom, so the picture's top is v = 1.
        v.addVertex(m, x0, y0, z0).setColor(255, 255, 255, 255).setUv(0, 0).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y0, z1).setColor(255, 255, 255, 255).setUv(1, 0).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y1, z1).setColor(255, 255, 255, 255).setUv(1, 1).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x0, y1, z0).setColor(255, 255, 255, 255).setUv(0, 1).setLight(LightTexture.FULL_BRIGHT);

        var picture = DisplayWallTextures.picture(pos);
        if (picture == null || (picture.details().strokes().isEmpty() && picture.details().labels().isEmpty())) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = (camera.x - pos.getX() - .5) * n.getX() + (camera.z - pos.getZ() - .5) * n.getZ();
        if (distance > front + LABEL_DEPTH / WallPainter.CELL) drawDetails(picture, m, buffers, facing, rows);
    }

    private static void drawDetails(DisplayWallTextures.Picture picture, Matrix4f pose, MultiBufferSource buffers,
                                    Direction facing, int rows) {
        var details = picture.details();
        var transform = new Matrix4f(pose).mul(face(facing, rows));
        if (!details.strokes().isEmpty()) {
            // Text background's untextured quads share the wall's full-bright lighting and distance fog.
            var vertices = buffers.getBuffer(RenderType.textBackground());
            for (var stroke : details.strokes()) drawTrace(vertices, transform, stroke);
        }
        var labels = details.labels();
        var glyphs = picture.labelGlyphs();
        var font = Minecraft.getInstance().font;
        var labelPose = new Matrix4f();
        for (int i = 0; i < labels.size(); i++) {
            var label = labels.get(i);
            labelPose.set(transform).translate(label.x(), label.y(), LABEL_DEPTH).scale(label.scale(), label.scale(), 1);
            font.drawInBatch(glyphs.get(i), 0, 0, label.colour(), false, labelPose, buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
    }

    /** A square cap closes the joins between segments and keeps a single sample visible. */
    private static void drawTrace(VertexConsumer vertices, Matrix4f pose, WallDetails.Stroke stroke) {
        float dx = stroke.x1() - stroke.x0(), dy = stroke.y1() - stroke.y0();
        float length = (float) Math.sqrt(dx * dx + dy * dy), half = stroke.width() / 2;
        float capX = length == 0 ? half : dx * half / length, capY = length == 0 ? 0 : dy * half / length;
        float x0 = stroke.x0() - capX, y0 = stroke.y0() - capY;
        float x1 = stroke.x1() + capX, y1 = stroke.y1() + capY;
        int colour = stroke.colour();
        vertices.addVertex(pose, x0 + capY, y0 - capX, TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(pose, x0 - capY, y0 + capX, TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(pose, x1 - capY, y1 + capX, TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(pose, x1 + capY, y1 - capX, TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
    }

    /** {@code text} at the middle of a face of {@code cols} by {@code rows} panels, on the picture's px. */
    private static void words(PoseStack pose, MultiBufferSource buffers, Direction facing, int cols, int rows, String text) {
        var font = Minecraft.getInstance().font;
        pose.pushPose();
        pose.last().pose().mul(face(facing, rows));
        float scale = WORDS * Math.min(1, cols * WallPainter.CELL / (WORDS * Math.max(1, font.width(text)) + 16f));
        pose.translate(cols * WallPainter.CELL / 2f, rows * WallPainter.CELL / 2f, 0);
        pose.scale(scale, scale, 1);
        font.drawInBatch(text, -font.width(text) / 2f, -font.lineHeight / 2f, 0xffeaf1f5, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0xff1a1d20, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    /**
     * From the origin cell's corner to the face's picture px: x to the viewer's right, y down, z toward the viewer (a mirror,
     * as a sign's text frame), {@link WallPainter#CELL} px a block, the top-left corner of a face {@code rows} high.
     */
    private static Matrix4f face(Direction facing, int rows) {
        var r = DisplayWallClient.right(facing);
        var n = facing.getNormal();
        double front = DisplayWallClient.SCREEN + FRONT;
        float s = 1f / WallPainter.CELL;
        var m = new Matrix4f();
        m.translate((float) (.5 - r.x * .5 + n.getX() * front), rows, (float) (.5 - r.z * .5 + n.getZ() * front));
        // Columns: x along the right, y down, z along the normal.
        var basis = new Matrix4f((float) r.x * s, 0, (float) r.z * s, 0, 0, -s, 0, 0, n.getX() * s, 0, n.getZ() * s, 0, 0, 0, 0, 1);
        return m.mul(basis);
    }

    @Override
    public AABB getRenderBoundingBox(DisplayPanelBlockEntity panel) {
        var pos = panel.getBlockPos();
        if (!panel.origin()) return new AABB(pos);
        var r = DisplayWallClient.right(panel.getBlockState().getValue(DisplayPanelBlock.FACING));
        var far = Vec3.atLowerCornerOf(pos).add(r.scale(panel.cols() - 1)).add(0, panel.rows() - 1, 0);
        var near = Vec3.atLowerCornerOf(pos);
        return new AABB(Math.min(near.x, far.x), near.y, Math.min(near.z, far.z), Math.max(near.x, far.x) + 1, far.y + 1, Math.max(near.z, far.z) + 1);
    }

    /** The face is the origin's alone: drawn while any of the wall's render box is seen, not only the origin's section. */
    @Override
    public boolean shouldRenderOffScreen(DisplayPanelBlockEntity panel) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return (int) DisplayWallClient.KEEP_REACH;
    }
}
