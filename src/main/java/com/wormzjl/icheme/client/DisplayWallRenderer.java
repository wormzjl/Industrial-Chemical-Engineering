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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;

/**
 * A display wall's face in the world (control system brief 20, section 4.3), drawn by its origin panel: one quad over the
 * whole wall, {@link #FRONT} in front of the panels' screens, with the wall's picture ({@link DisplayWallTextures}), full
 * bright with no shading ({@code RenderType.text}). Labels and trend traces can draw directly in front of that quad at the
 * game's render resolution. Before the first view the words "NO DATA LINK" (no cable at the
 * wall's socket) or "WAITING". A panel of a group that forms no wall shows the group's state on its lower-left panel.
 * The render box is the whole wall.
 */
public final class DisplayWallRenderer implements BlockEntityRenderer<DisplayPanelBlockEntity> {
    /** Lift the picture one logical pixel off the block face to keep its depth separate from the glass. */
    public static final double FRONT = 1.0 / WallPainter.CELL;
    /** The words' scale on the picture's px. */
    private static final float WORDS = 3;
    /** The trace's outward offset, between the background and the labels. */
    private static final float TRACE_DEPTH = .25f;
    /**
     * The farthest distance, blocks, at which the depth buffer still keeps the details in front of the picture. Minecraft
     * projects with a near plane n = 0.05 block ({@code GameRenderer.getProjectionMatrix}) and a far plane hundreds of
     * blocks out, so the window depth at eye depth z is d = 1 - n/z and dd/dz = n/z^2. A 24-bit depth buffer resolves
     * steps of 2^-24 in d: two surfaces a gap g apart stay apart while g >= z^2 / (n 2^24), out to z = sqrt(g n 2^24). The
     * smallest gap is the traces' and arrows' {@link #TRACE_DEPTH}, 0.25 logical px = 1/512 block: 40.5 blocks (the labels'
     * {@link WallText#DEPTH}, 1/256 block, alone would give 57.2). Face-on at the centre of the view; an oblique look
     * lengthens the gap along the ray. Measured to the face's farthest corner, which bounds every fragment's eye depth.
     * Farther away only the picture draws, without the labels and traces kept out of it for the foreground.
     */
    static final double DETAIL_REACH = Math.sqrt(TRACE_DEPTH / WallPainter.CELL * .05 * (1 << 24));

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

        var picture = DisplayWallTextures.foreground(pos);
        if (picture == null) return;
        var details = picture.details();
        if (details.strokes().isEmpty() && details.labels().isEmpty() && details.arrows().isEmpty()) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double cx = camera.x - pos.getX(), cy = camera.y - pos.getY(), cz = camera.z - pos.getZ();
        double distance = (cx - .5) * n.getX() + (cz - .5) * n.getZ();
        // The face lies in one plane, so the largest offset on each axis gives its farthest corner.
        double fx = Math.max(Math.abs(cx - x0), Math.abs(cx - x1)), fy = Math.max(Math.abs(cy - y0), Math.abs(cy - y1)),
                fz = Math.max(Math.abs(cz - z0), Math.abs(cz - z1));
        if (distance > front + WallText.DEPTH / WallPainter.CELL && fx * fx + fy * fy + fz * fz <= DETAIL_REACH * DETAIL_REACH)
            drawDetails(picture, m, buffers, facing, rows, details.arrows().isEmpty() ? null : DisplayWallTextures.flowDirections(pos));
    }

    private static void drawDetails(DisplayWallTextures.Picture picture, Matrix4f pose, MultiBufferSource buffers,
                                    Direction facing, int rows, @Nullable CompoundTag directions) {
        var details = picture.details();
        var transform = new Matrix4f(pose).mul(face(facing, rows));
        if (!details.strokes().isEmpty()) {
            // Text background's untextured quads share the wall's full-bright lighting and distance fog.
            var vertices = buffers.getBuffer(RenderType.textBackground());
            for (var stroke : details.strokes()) drawTrace(vertices, transform, stroke);
        }
        if (directions != null && !directions.isEmpty()) {
            var vertices = buffers.getBuffer(RenderType.textBackground());
            for (var arrow : details.arrows())
                if (directions.getByte(arrow.stream()) == arrow.direction()) drawArrow(vertices, transform, arrow);
        }
        picture.text().draw(transform, buffers);
    }

    private static void drawArrow(VertexConsumer vertices, Matrix4f pose, WallDetails.Arrow arrow) {
        int colour = arrow.colour();
        for (var row : arrow.rows()) {
            vertices.addVertex(pose, row.x(), row.y(), TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            vertices.addVertex(pose, row.x(), row.bottom(), TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            vertices.addVertex(pose, row.right(), row.bottom(), TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            vertices.addVertex(pose, row.right(), row.y(), TRACE_DEPTH).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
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
        int width = font.width(text), height = font.lineHeight;
        float scale = WORDS * Math.min(1, cols * WallPainter.CELL / (WORDS * Math.max(1, width) + 16f));
        float halfWidth = width / 2f, halfHeight = height / 2f;
        float padding = 1;
        var status = new Matrix4f(pose.last().pose()).mul(face(facing, rows))
                .translate(cols * WallPainter.CELL / 2f, rows * WallPainter.CELL / 2f, 0).scale(scale, scale, 1);
        // Minecraft's font background sits at positive Z, which points toward the viewer on a wall. Draw the backing behind the glyphs.
        var backing = buffers.getBuffer(RenderType.textBackground());
        int colour = 0xff1a1d20;
        backing.addVertex(status, -halfWidth - padding, -halfHeight - padding, 0).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        backing.addVertex(status, -halfWidth - padding, halfHeight, 0).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        backing.addVertex(status, halfWidth + padding, halfHeight, 0).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        backing.addVertex(status, halfWidth + padding, -halfHeight - padding, 0).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        status.translate(0, 0, WallText.DEPTH);
        font.drawInBatch(text, -halfWidth, -halfHeight, 0xffeaf1f5, false, status, buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    /**
     * From the origin cell's corner to the face's picture px: x to the viewer's right, y down, z toward the viewer (a mirror,
     * as a sign's text frame), {@link WallPainter#CELL} px a block, the top-left corner of a face {@code rows} high.
     */
    static Matrix4f face(Direction facing, int rows) {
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
        return DisplayWallClient.bounds(pos, panel.getBlockState().getValue(DisplayPanelBlock.FACING), panel.cols(), panel.rows());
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
