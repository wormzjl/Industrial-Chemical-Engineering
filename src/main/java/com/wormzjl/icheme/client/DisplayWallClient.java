package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.gui.control.ConsoleViews;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The display walls in this client's world (control system brief 20, section 4.3): which walls it watches, where a point of a
 * wall's face lies on its picture, the look line and the right-click. Every 20 ticks it watches the nearest
 * {@link #WATCHED} formed walls within {@link #WATCH_REACH} blocks whose face it sees ({@code ControlNetwork.WallWatch}); a
 * wall it stops watching keeps its last picture until it is {@link #KEEP_REACH} blocks away. It computes nothing of the
 * process: it reads the views the server sent ({@link DisplayWallViews}) and the pictures drawn of them
 * ({@link DisplayWallTextures}).
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class DisplayWallClient {
    private DisplayWallClient() {}

    /** The most walls watched at once (the server's limit). */
    public static final int WATCHED = ControlNetwork.WallWatch.MAX;
    /** How near a wall's centre must be to be watched, and how near it must stay for its picture to be kept, blocks. */
    public static final double WATCH_REACH = 48, KEEP_REACH = 96;
    /** How near a wall must be for the look line, blocks. */
    public static final double LOOK_REACH = 8;
    /** How far in front of its cell's centre a panel's screen lies, blocks: the cabinet stands at the back of its cell. */
    public static final double SCREEN = .5 - DisplayPanelBlock.DEPTH / 16;

    private static final Set<DisplayPanelBlockEntity> PANELS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<BlockPos> WATCHING = new LinkedHashSet<>();
    /** When each watched wall's watch was last sent, in this client's ticks: sent again while it has no view after {@link #ASK_AGAIN}. */
    private static final java.util.Map<BlockPos, Integer> ASKED = new java.util.HashMap<>();
    /** Ticks a watched wall waits for its first view before its watch is sent again (the server may have ignored it). */
    public static final int ASK_AGAIN = 40;
    private static Level level;
    private static int ticks;

    public static void loaded(DisplayPanelBlockEntity panel) {
        PANELS.add(panel);
    }

    public static void unloaded(DisplayPanelBlockEntity panel) {
        PANELS.remove(panel);
    }

    /** Whether the wall at {@code origin} is watched now. */
    public static boolean watching(BlockPos origin) {
        return WATCHING.contains(origin);
    }

    // ---- The wall's geometry ----

    /** The viewer's right on a screen facing {@code facing} (WallShapes' columns). */
    static Vec3 right(Direction facing) {
        var n = facing.getNormal();
        return new Vec3(n.getZ(), 0, -n.getX());
    }

    /** Panel {@code panel}'s wall origin: the cell at its column 0 and row 0. */
    static BlockPos origin(DisplayPanelBlockEntity panel) {
        var facing = panel.getBlockState().getValue(DisplayPanelBlock.FACING);
        var r = right(facing);
        return panel.getBlockPos().offset((int) -Math.round(r.x * panel.col()), -panel.row(), (int) -Math.round(r.z * panel.col()));
    }

    /** The wall's face centre, for distances and visibility. */
    static Vec3 centre(BlockPos origin, Direction facing, int cols, int rows) {
        var r = right(facing);
        var n = facing.getNormal();
        return Vec3.atCenterOf(origin).add(r.scale((cols - 1) / 2.0)).add(0, (rows - 1) / 2.0, 0)
                .add(n.getX() * SCREEN, 0, n.getZ() * SCREEN);
    }

    /** Whether {@code eye} stands in front of the wall's face (its screen faces it). */
    static boolean faces(Vec3 eye, BlockPos origin, Direction facing, int cols, int rows) {
        var n = facing.getNormal();
        var c = centre(origin, facing, cols, rows);
        return (eye.x - c.x) * n.getX() + (eye.z - c.z) * n.getZ() > 0;
    }

    /**
     * Where world point {@code at} on the face of the wall at {@code origin} lies on its picture, px from its top left
     * ({@link WallPainter#CELL} a panel); null outside the face.
     */
    static double @Nullable [] canvas(Vec3 at, BlockPos origin, Direction facing, int cols, int rows) {
        var r = right(facing);
        var corner = Vec3.atCenterOf(origin).subtract(r.scale(.5)).add(0, rows - .5, 0);
        var d = at.subtract(corner);
        double u = (d.x * r.x + d.z * r.z) * WallPainter.CELL, v = -d.y * WallPainter.CELL;
        if (u < 0 || v < 0 || u >= cols * WallPainter.CELL || v >= rows * WallPainter.CELL) return null;
        return new double[]{u, v};
    }

    /** The formed wall panel {@code pos} belongs to, null for none. */
    static @Nullable DisplayPanelBlockEntity formed(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel && panel.wall() != null
                && panel.state() == WallShapes.State.WALL && panel.col() >= 0 && panel.row() >= 0 ? panel : null;
    }

    /** The hit list's item under world point {@code at} on the wall of {@code panel}; null for none or no picture yet. */
    static @Nullable Found found(DisplayPanelBlockEntity panel, Vec3 at) {
        var origin = origin(panel);
        var facing = panel.getBlockState().getValue(DisplayPanelBlock.FACING);
        var picture = DisplayWallTextures.picture(origin);
        if (picture == null) return null;
        var uv = canvas(at, origin, facing, panel.cols(), panel.rows());
        if (uv == null) return null;
        var hit = WallPainter.at(picture.hits(), uv[0], uv[1]);
        return hit == null ? null : new Found(origin, picture.view(), hit);
    }

    /** A hit list item found on a wall: the wall's origin, the view its picture shows, the item. */
    record Found(BlockPos origin, WallView view, WallPainter.Hit hit) {}

    // ---- The right-click ----

    /**
     * A right-click on panel {@code pos} at world point {@code at}: the wall's station menu opens on the server, on the
     * Flowsheet page with the item under the click picked (the console's kept view says so to the screen), or on the Wall page
     * when nothing is under it. False where the panel is no formed wall's.
     */
    public static boolean use(BlockPos pos, Vec3 at) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        var panel = formed(mc.level, pos);
        if (panel == null) return false;
        var found = found(panel, at);
        var origin = origin(panel);
        var pick = found == null ? null : pick(found);
        String kind = pick == null ? found != null && found.hit().kind() == WallPainter.Kind.ALARM ? "alarm" : "" : pick.kind();
        String tab = kind.isEmpty() ? "WALL" : "FLOWSHEET";
        // No zoom kept: the Flowsheet page fits the sheet and centres the pick (ControlFlowsheetPage.open).
        ConsoleViews.keep(panel.wall(), new ConsoleViews.Kept(tab, Double.NaN, Double.NaN, Double.NaN, pick));
        ControlNetwork.openWall(origin, kind, pick == null ? "" : pick.key());
        return true;
    }

    /** What the Flowsheet page picks for a hit list item: a tile, a reading's or a controller's bubble; null for an alarm line. */
    static PlantOverlay.@Nullable Pick pick(Found found) {
        var hit = found.hit();
        return switch (hit.kind()) {
            case TILE -> new PlantOverlay.Pick("tile", hit.key(), "");
            case BUBBLE -> new PlantOverlay.Pick(controller(found.view(), hit.key()) ? "controller" : "instrument", hit.key(), "");
            case READOUT -> new PlantOverlay.Pick("instrument", hit.key(), "");
            case ALARM -> hit.key().isEmpty() ? null : new PlantOverlay.Pick("instrument", hit.key(), "");
        };
    }

    private static boolean controller(WallView view, String key) {
        if (view.plant() == null) return false;
        for (var b : view.plant().bubbles()) if (b.key().equals(key)) return b.controller();
        return false;
    }

    // ---- The look line ----

    /** What the look line says of an item: a tile's name, a bubble's tag and value, a readout's, an alarm's line. */
    static String line(WallView view, WallPainter.Hit hit) {
        return switch (hit.kind()) {
            case TILE -> {
                if (view.plant() != null) for (var t : view.plant().tiles()) if (t.id().equals(hit.key())) yield t.name().isEmpty() ? t.id() : t.name();
                yield hit.key();
            }
            case BUBBLE -> {
                String tag = hit.key();
                if (view.plant() != null)
                    for (var b : view.plant().bubbles())
                        if (b.key().equals(hit.key())) tag = b.controller() ? b.id() + "  " + b.name() : b.id();
                var shown = view.shown().get(hit.key());
                yield shown == null || shown.value().isEmpty() ? tag : tag + "  " + shown.value();
            }
            case READOUT -> {
                for (var r : view.readouts())
                    if (r.key().equals(hit.key())) yield (r.tag() + "  " + r.value() + " " + r.unit()).strip();
                yield hit.key();
            }
            case ALARM -> {
                if (!hit.key().isEmpty()) for (var a : view.alarms()) if (a.key().equals(hit.key())) yield a.line();
                yield view.alarm();
            }
        };
    }

    @SubscribeEvent
    public static void look(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        if (hit.getLocation().distanceToSqr(mc.player.getEyePosition()) > LOOK_REACH * LOOK_REACH) return;
        var panel = formed(mc.level, hit.getBlockPos());
        if (panel == null) return;
        var found = found(panel, hit.getLocation());
        if (found == null) return;
        String line = line(found.view(), found.hit());
        if (line.isEmpty()) return;
        var g = event.getGuiGraphics();
        int width = mc.font.width(line), x = Math.max(4, Math.min(g.guiWidth() / 2 + 14, g.guiWidth() - width - 4)), y = g.guiHeight() / 2 + 12;
        g.fill(x - 3, y - 2, x + width + 3, y + 10, 0xe0202a31);
        g.drawString(mc.font, line, x, y, 0xffeaf1f5, false);
    }

    // ---- The watch ----

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != level) {
            clear();
            level = mc.level;
        }
        if (mc.level == null || mc.player == null || ++ticks % 20 != 0) return;
        var eye = mc.player.getEyePosition();
        record Near(BlockPos origin, double distance) {}
        var near = new ArrayList<Near>();
        var walls = new java.util.HashMap<BlockPos, DisplayPanelBlockEntity>();
        for (var panel : List.copyOf(PANELS)) {
            if (panel.isRemoved() || panel.getLevel() != mc.level || !panel.origin()) continue;
            var facing = panel.getBlockState().getValue(DisplayPanelBlock.FACING);
            var origin = panel.getBlockPos();
            walls.put(origin, panel);
            double distance = centre(origin, facing, panel.cols(), panel.rows()).distanceTo(eye);
            if (distance <= WATCH_REACH && faces(eye, origin, facing, panel.cols(), panel.rows())) near.add(new Near(origin, distance));
        }
        near.sort(Comparator.comparingDouble(Near::distance));
        var wanted = new LinkedHashSet<BlockPos>();
        for (var n : near.subList(0, Math.min(WATCHED, near.size()))) wanted.add(n.origin());
        var watch = new ArrayList<BlockPos>();
        for (var origin : wanted)
            if (!WATCHING.contains(origin) || DisplayWallViews.get(origin) == null && ticks - ASKED.getOrDefault(origin, ticks) >= ASK_AGAIN) {
                watch.add(origin);
                ASKED.put(origin, ticks);
            }
        var drop = new ArrayList<BlockPos>();
        for (var origin : WATCHING) if (!wanted.contains(origin)) drop.add(origin);
        WATCHING.clear();
        WATCHING.addAll(wanted);
        ASKED.keySet().retainAll(wanted);
        if (!watch.isEmpty() || !drop.isEmpty()) ControlNetwork.watchWalls(watch, drop);
        // A picture stays until its wall is gone or KEEP_REACH away; the client tick runs on the render thread.
        var gone = new HashSet<BlockPos>();
        for (var origin : DisplayWallViews.origins()) {
            if (WATCHING.contains(origin)) continue;
            var panel = walls.get(origin);
            if (panel == null || Vec3.atCenterOf(origin).distanceTo(eye) > KEEP_REACH) gone.add(origin);
        }
        for (var origin : gone) {
            DisplayWallViews.forget(origin);
            DisplayWallTextures.free(origin);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        level = null;
    }

    private static void clear() {
        WATCHING.clear();
        ASKED.clear();
        ticks = 0;
        DisplayWallViews.clear();
        DisplayWallTextures.clear();
    }
}
