package com.wormzjl.icheme.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScaledCanvas;
import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.WallDetails;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.client.gui.control.WallViews;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The display walls' pictures (control system brief 20, section 4.3): one {@link TextureTarget} a wall whose view this client
 * holds, drawn by {@link WallPainter} through the game's {@code GuiGraphics} and font at 128 logical pixels per panel.
 * The mirrored pages capture their text for direct world rendering. Trends also captures its data traces.
 * Large walls lower the target's pixel density to stay within the same area budget. Each target keeps its flowsheet
 * layout between repaints. A new view, changed display settings, a resource reload,
 * a wall resize or an unacknowledged alarm's blink redraws the picture (1 s on, 1 s off: in the off phase a bubble or a
 * readout of an alarm not acknowledged draws as an acknowledged one). The drawing runs at the start of a frame
 * ({@code RenderFrameEvent.Pre}), outside the level's rendering, on the render thread; so do the targets' making and freeing.
 * At most one visible wall is repainted per frame, and other walls keep their last picture while they wait.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class DisplayWallTextures {
    private DisplayWallTextures() {}

    /** The pixel area of the original maximum wall at full resolution. */
    private static final int TARGET_PIXEL_BUDGET = 1024 * 640;

    /** A wall's picture: the on-phase view, hit list and foreground drawn with the framebuffer. */
    public record Picture(WallView view, List<WallPainter.Hit> hits, WallDetails details, WallText text) {}

    /** Vanilla can switch active glyph providers without reloading resources. */
    private record FontSettings(String language, boolean unicode, boolean japaneseVariants) {}

    /** Visibility from the last completed level render, available before the next frame starts. */
    private record Visibility(ClientLevel level, Vec3 eye, Frustum frustum) {}

    private record Repaint(DisplayPanelBlockEntity panel, DisplayWallViews.Received received, @Nullable Entry entry,
                           boolean focused, double distance) {}

    /** One wall's target and what it was last drawn from. */
    private static final class Entry {
        final TextureTarget target;
        final ResourceLocation location;
        final WallPainter.LayoutCache layout = new WallPainter.LayoutCache();
        final int cols, rows, pixelsPerPanel;
        long serial = -1, fontGeneration = -1;
        boolean off, blinks;
        @Nullable Picture picture;

        Entry(BlockPos origin, int cols, int rows) {
            this.cols = cols;
            this.rows = rows;
            pixelsPerPanel = targetPixelsPerPanel(cols, rows);
            target = new TextureTarget(cols * pixelsPerPanel, rows * pixelsPerPanel, false, Minecraft.ON_OSX);
            // One fixed location an origin, registered again on a new target: RenderType.text keeps one render type a location.
            location = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,
                    String.format(Locale.ROOT, "display_wall/%d_%d_%d", origin.getX(), origin.getY(), origin.getZ()));
            Minecraft.getInstance().getTextureManager().register(location, new Target(target));
        }

        void free() {
            Minecraft.getInstance().getTextureManager().release(location);
            target.destroyBuffers();
        }
    }

    /** The largest whole pixel density that fits the target budget, equal on both axes. */
    static int targetPixelsPerPanel(int cols, int rows) {
        return Math.min(WallPainter.CELL, (int) Math.sqrt(TARGET_PIXEL_BUDGET / ((long) cols * rows)));
    }

    /** Keeps layout and hit coordinates logical while retaining one framebuffer pixel for a thin pipe or chart line. */
    static Canvas paintCanvas(Canvas target, int pixelsPerPanel) {
        return pixelsPerPanel == WallPainter.CELL ? target : ScaledCanvas.withNativeText(target, (double) pixelsPerPanel / WallPainter.CELL);
    }

    /** Keep mirrored labels out of the downsampled picture where their full glyph area fits the active clip. */
    static @Nullable WallDetails.Capture foregroundCapture(String page, int pixelsPerPanel) {
        return switch (page) {
            case "FLOWSHEET", "TAGS", "TRENDS" -> new WallDetails.Capture(pixelsPerPanel);
            default -> null;
        };
    }

    /** Linear sampling at a distance and sharp pixel edges up close, with no mip levels. */
    private static final class Target extends AbstractTexture {
        private final TextureTarget target;

        Target(TextureTarget target) {
            this.target = target;
        }

        @Override
        public int getId() {
            return target.getColorTextureId();
        }

        @Override
        public void setFilter(boolean blur, boolean mipmap) {
            RenderSystem.assertOnRenderThreadOrInit();
            bind();
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MIN_FILTER, GlConst.GL_LINEAR);
            GlStateManager._texParameter(GlConst.GL_TEXTURE_2D, GlConst.GL_TEXTURE_MAG_FILTER, GlConst.GL_NEAREST);
        }

        @Override
        public void releaseId() {
            // The target owns its texture: DisplayWallTextures frees it with the target.
        }

        @Override
        public void load(ResourceManager manager) {
        }
    }

    private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();
    private static @Nullable Visibility visibility;
    private static @Nullable FontSettings activeFont;
    private static long fontGeneration;

    /** The picture of the wall at {@code origin}, null before its first view. */
    public static @Nullable Picture picture(BlockPos origin) {
        var e = ENTRIES.get(origin);
        return e == null ? null : e.picture;
    }

    /** During a font change, a queued wall can keep its background while waiting for valid atlas coordinates. */
    static @Nullable Picture foreground(BlockPos origin) {
        var e = ENTRIES.get(origin);
        return e != null && e.fontGeneration == fontGeneration ? e.picture : null;
    }

    /** A changed plant must be painted before its signs are used with the arrow positions. */
    static @Nullable CompoundTag flowDirections(BlockPos origin) {
        var e = ENTRIES.get(origin);
        var received = DisplayWallViews.get(origin);
        return e != null && received != null && e.serial == received.serial() ? received.flowDirections() : null;
    }

    /** The texture of the wall at {@code origin}'s picture, null before its first view. */
    public static @Nullable ResourceLocation texture(BlockPos origin) {
        var e = ENTRIES.get(origin);
        return e == null || e.picture == null || hasStatus(origin) ? null : e.location;
    }

    private static boolean hasStatus(BlockPos origin) {
        var received = DisplayWallViews.get(origin);
        return received != null && received.view().contains("status");
    }

    /** Frees the wall at {@code origin}'s target (render thread). */
    public static void free(BlockPos origin) {
        var e = ENTRIES.remove(origin);
        if (e != null) e.free();
    }

    /** Frees every target (render thread): the level unloaded. */
    public static void clear() {
        for (var e : ENTRIES.values()) e.free();
        ENTRIES.clear();
        visibility = null;
        activeFont = null;
    }

    /** Invalidates font-dependent layout on the client thread after a resource reload. */
    static void reloaded() {
        fontGeneration++;
    }

    @SubscribeEvent
    public static void worldRendered(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var level = Minecraft.getInstance().level;
        if (level != null) visibility = new Visibility(level, event.getCamera().getPosition(), event.getFrustum());
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) {
            if (!ENTRIES.isEmpty()) clear();
            return;
        }
        boolean off = Util.getMillis() / 1000 % 2 == 1;
        var fontSettings = new FontSettings(mc.getLanguageManager().getSelected(), mc.options.forceUnicodeFont().get(),
                mc.options.japaneseGlyphVariants().get());
        if (!fontSettings.equals(activeFont)) {
            activeFont = fontSettings;
            fontGeneration++;
        }
        ENTRIES.entrySet().removeIf(entry -> {
            if (DisplayWallViews.get(entry.getKey()) != null) return false;
            entry.getValue().free();
            return true;
        });
        var visible = visibility;
        if (visible == null || visible.level() != level) return;
        BlockPos focus = null;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var panel = DisplayWallClient.formed(level, hit.getBlockPos());
            if (panel != null) focus = DisplayWallClient.origin(panel);
        }
        Repaint next = null;
        for (var origin : DisplayWallViews.origins()) {
            if (!(level.getBlockEntity(origin) instanceof DisplayPanelBlockEntity panel) || !panel.origin()) continue;
            var received = DisplayWallViews.get(origin);
            if (received == null) continue;
            if (received.view().contains("status")) {
                free(origin);
                continue;
            }
            var e = ENTRIES.get(origin);
            if (e != null && (e.cols != panel.cols() || e.rows != panel.rows())) {
                free(origin);
                e = null;
            }
            if (e != null && e.picture != null && e.serial == received.serial() && e.fontGeneration == fontGeneration
                    && (!e.blinks || e.off == off)) continue;
            var facing = panel.getBlockState().getValue(DisplayPanelBlock.FACING);
            int cols = panel.cols(), rows = panel.rows();
            if (!DisplayWallClient.faces(visible.eye(), origin, facing, cols, rows)
                    || !visible.frustum().isVisible(DisplayWallClient.bounds(origin, facing, cols, rows))) continue;
            boolean focused = origin.equals(focus);
            double distance = DisplayWallClient.centre(origin, facing, cols, rows).distanceToSqr(visible.eye());
            if (next == null || takesPriority(focused, distance, next.focused(), next.distance()))
                next = new Repaint(panel, received, e, focused, distance);
        }
        if (next != null) repaint(next, off);
    }

    static boolean takesPriority(boolean focused, double distance, boolean previousFocused, double previousDistance) {
        return focused != previousFocused ? focused : distance < previousDistance;
    }

    private static void repaint(Repaint next, boolean off) {
        var panel = next.panel();
        var received = next.received();
        var e = next.entry();
        if (e == null) {
            var origin = panel.getBlockPos();
            ENTRIES.put(origin, e = new Entry(origin, panel.cols(), panel.rows()));
        }
        boolean fontChanged = e.fontGeneration != fontGeneration;
        if (fontChanged) e.layout.clear();
        var displayUnits = units(received.view());
        var previous = e.picture;
        var view = fontChanged || e.serial != received.serial() || previous == null
                ? WallViews.of(received.view(), null, displayUnits, DisplayWallTextures::tr) : previous.view();
        boolean blinks = blinks(view);
        e.picture = draw(e, view, received.view(), displayUnits, blinks && off, fontChanged ? null : previous);
        e.serial = received.serial();
        e.fontGeneration = fontGeneration;
        e.off = off;
        e.blinks = blinks;
    }

    private static ProgramUnits units(CompoundTag display) {
        var screen = display.getCompound("screen");
        try {
            return new ProgramUnits(TemperatureUnit.valueOf(screen.getString("temperatureUnit")),
                    PressureUnit.valueOf(screen.getString("pressureUnit")), FlowRateUnit.valueOf(screen.getString("flowUnit")));
        } catch (IllegalArgumentException missing) {
            return ProgramUnits.SI;
        }
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    /** Whether something in {@code view} blinks: a bubble or a readout of an alarm not acknowledged. */
    static boolean blinks(WallView view) {
        for (var s : view.shown().values()) if (s.tone() == 2) return true;
        for (var r : view.readouts()) if (r.tone() == 2) return true;
        return false;
    }

    /** {@code view} with its bubbles and readouts of an alarm not acknowledged drawn as acknowledged ones: the blink's off phase. */
    static WallView acknowledged(WallView view) {
        var shown = new HashMap<String, PlantOverlay.Shown>();
        for (var e : view.shown().entrySet())
            shown.put(e.getKey(), e.getValue().tone() == 2 ? new PlantOverlay.Shown(e.getValue().value(), 3) : e.getValue());
        var readouts = new java.util.ArrayList<WallView.Readout>();
        for (var r : view.readouts())
            readouts.add(r.tone() == 2 ? new WallView.Readout(r.key(), r.tag(), r.mode(), r.name(), r.value(), r.unit(), r.fraction(), 3) : r);
        return new WallView(view.title(), view.layout(), view.plant(), shown, readouts, view.alarm(), view.alarms(), view.trends(), view.framed());
    }

    /**
     * Draws {@code view} on {@code e}'s target: the target bound with its own viewport, an orthographic projection in framebuffer
     * pixels, the painter through a {@code GuiGraphics} on the game font, then the main target and the projection back.
     */
    private static Picture draw(Entry e, WallView view, CompoundTag display, ProgramUnits units, boolean blinkOff,
                                @Nullable Picture previous) {
        var mc = Minecraft.getInstance();
        int w = e.cols * e.pixelsPerPanel, h = e.rows * e.pixelsPerPanel;
        String page = display.getCompound("screen").getString("tab");
        var details = foregroundCapture(page, e.pixelsPerPanel);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewStack();
        e.target.setClearColor(0, 0, 0, 1);
        e.target.clear(Minecraft.ON_OSX);
        e.target.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
        modelView.pushMatrix();
        modelView.translation(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        List<WallPainter.Hit> hits;
        try {
            var g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            var target = new TargetCanvas(GuiCanvas.of(g, mc.font), g, new Rect(0, 0, w, h), details);
            try {
                hits = WallPainter.mirror(paintCanvas(target, e.pixelsPerPanel), PanelSkin.DARK, blinkOff ? acknowledged(view) : view,
                        display, e.cols, e.rows, units, DisplayWallTextures::tr, e.layout, details == null ? null : details::stroke,
                        details == null ? null : details::arrow);
            } finally {
                target.done();
            }
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            mc.getMainRenderTarget().bindWrite(true);
        }
        var foreground = details == null ? WallDetails.EMPTY : details.finish();
        var text = previous != null && foreground.labels().equals(previous.details().labels())
                ? previous.text() : WallText.capture(foreground.labels());
        return new Picture(view, hits, foreground, text);
    }

    /**
     * Batches the target's draws through the GUI canvas. Its GL scissor uses target pixels instead of window pixels.
     */
    private static final class TargetCanvas implements Canvas {
        private final Canvas c;
        private final GuiGraphics g;
        private final Rect bounds;
        private final @Nullable WallDetails.Capture details;
        private final ArrayDeque<Rect> clips = new ArrayDeque<>();

        TargetCanvas(Canvas c, GuiGraphics g, Rect bounds, @Nullable WallDetails.Capture details) {
            this.c = c;
            this.g = g;
            this.bounds = bounds;
            this.details = details;
        }

        @Override
        public Measure measure() {
            return c.measure();
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            c.fill(x0, y0, x1, y1, argb);
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            if (!captureText(text, x, y, 1, argb)) c.text(text, x, y, argb);
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            if (!captureText(text, x, y, scale, argb)) c.text(text, x, y, scale, argb);
        }

        private boolean captureText(String text, float x, float y, float scale, int argb) {
            if (details == null) return false;
            var clip = clips.peek();
            return details.label(text, x, y, scale, argb, measure(), clip == null ? bounds : clip);
        }

        @Override
        public void sprite(Sprite sprite, float x0, float y0, float x1, float y1, int argb) {
            c.sprite(sprite, x0, y0, x1, y1, argb);
        }

        @Override
        public void batch(Runnable body) {
            c.batch(body);
        }

        @Override
        public void clip(Rect area) {
            var top = clips.peek();
            if (top == null) top = bounds;
            int x0 = Math.max(top.x(), area.x()), y0 = Math.max(top.y(), area.y());
            int x1 = Math.min(top.right(), area.right()), y1 = Math.min(top.bottom(), area.bottom());
            clips.push(new Rect(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0)));
            apply();
        }

        @Override
        public void unclip() {
            clips.poll();
            apply();
        }

        private void apply() {
            // A batch can be holding text and sprites. Emit them under the old clip before changing it.
            GuiCanvas.drawOut(g);
            var top = clips.peek();
            if (top == null) RenderSystem.disableScissor();
            else RenderSystem.enableScissor(top.x(), bounds.h() - top.bottom(), top.w(), top.h());
        }

        void done() {
            try {
                g.flush();
            } finally {
                if (!clips.isEmpty()) {
                    clips.clear();
                    RenderSystem.disableScissor();
                }
            }
        }
    }
}
