package com.wormzjl.icheme.client;

import com.wormzjl.icheme.science.equipment.DesalterPlantPorts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UtilityPlantPorts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared flange ring, direction arrow and label for the plant connections of previewed and installed equipment: an
 * exchanger with a bypass fitted (its four ids) and a desalter (crude and wash water in, desalted crude and brine out;
 * owner, 2026-11-27, "you need markers on the inlet to make it obvious for users about where to connect oil and where to
 * connect water, as well as outlets"); and the utilities, a shell boiler and a cooling tower (feedwater, fuel, steam and
 * blowdown; warm water, makeup, cold water and blowdown; owner, 2026-12-11, "Port indicator for boiler and water cooler").
 */
final class ConnectionMarkers {
    private static final int SEGMENTS = 12;
    private static final double LABEL_RANGE = 18;

    /** One connection in the world: its cell and face, its label, its colour and whether its stream comes in. */
    record Mark(BlockPos cell, Direction face, Component label, int rgb, boolean inlet) {
        BlockPos firstPipe() { return cell.relative(face); }

        Vec3 outward() { return Vec3.atLowerCornerOf(face.getNormal()); }

        Vec3 centre() { return cell.getCenter().add(outward().scale(.51)); }

        /** An exchanger's connection: its id and its role ("T1 · Tube inlet"). */
        static Mark exchanger(BlockPos cell, Direction face, ExchangerPlantPorts.Id id) {
            var label = Component.literal(id.name() + " · ").append(Component.translatable(
                    "gui.icheme.fluid.overview.exchanger." + id.role().name().toLowerCase(java.util.Locale.ROOT)));
            return new Mark(cell, face, label, id.rgb(), id.inlet());
        }

        /** A desalter's connection: what joins there ("Crude in"). */
        static Mark desalter(BlockPos cell, Direction face, DesalterPlantPorts.Id id) {
            return new Mark(cell, face, Component.translatable(id.key()), id.rgb(), id.inlet());
        }

        /** A utility unit's connection: what joins there ("Feedwater in"). */
        static Mark utility(BlockPos cell, Direction face, UtilityPlantPorts.Id id) {
            return new Mark(cell, face, Component.translatable(id.key()), id.rgb(), id.inlet());
        }
    }

    /** A connection in the equipment's local grid, before it stands at an origin. */
    record Local(ShapeRasterizer.Cell cell, Mark mark) {
        Mark at(BlockPos origin) {
            return new Mark(origin.offset(cell.x(), cell.y(), cell.z()), mark.face(), mark.label(), mark.rgb(), mark.inlet());
        }
    }

    private ConnectionMarkers() {}

    /**
     * The marked connections of {@code shape} in its local grid: an exchanger's where a bypass is fitted (its ports on
     * {@code bypass}), a desalter's, a shell boiler's and a cooling tower's always; none for another kind.
     */
    static List<Local> of(EquipmentShape shape, @Nullable ExchangerBypassRoute bypass) {
        var out = new ArrayList<Local>(4);
        if (shape.exchangerBypass().fitted())
            for (var port : ExchangerPlantPorts.of(shape, bypass))
                out.add(new Local(port.cell(), Mark.exchanger(BlockPos.ZERO, Direction.values()[port.face().ordinal()], port.id())));
        for (var port : DesalterPlantPorts.of(shape))
            out.add(new Local(port.at().cell(), Mark.desalter(BlockPos.ZERO, Direction.values()[port.at().face().ordinal()], port.id())));
        for (var port : UtilityPlantPorts.of(shape))
            out.add(new Local(port.at().cell(), Mark.utility(BlockPos.ZERO, Direction.values()[port.at().face().ordinal()], port.id())));
        return List.copyOf(out);
    }

    static void draw(LineToolMarkers markers, String prefix, Mark mark) {
        String slot = prefix + mark.cell().asLong() + ":" + mark.face().ordinal();
        var centre = mark.centre();
        var out = mark.outward();
        var right = mark.face().getAxis() == Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        var up = out.cross(right);
        var previous = centre.add(right.scale(.24));
        for (int i = 1; i <= SEGMENTS; i++) {
            double angle = 2 * Math.PI * i / SEGMENTS;
            var next = centre.add(right.scale(.24 * Math.cos(angle))).add(up.scale(.24 * Math.sin(angle)));
            markers.line(slot + ":ring:" + i, previous, next, mark.rgb());
            previous = next;
        }

        var near = centre.add(out.scale(.035));
        var far = centre.add(out.scale(.54));
        var head = mark.inlet() ? near : far;
        var shoulder = head.add(out.scale(mark.inlet() ? .15 : -.15));
        markers.line(slot + ":stem", near, far, mark.rgb());
        markers.line(slot + ":left", shoulder.add(right.scale(.1)), head, mark.rgb());
        markers.line(slot + ":right", shoulder.add(right.scale(-.1)), head, mark.rgb());
        markers.line(slot + ":top", shoulder.add(up.scale(.1)), head, mark.rgb());
        markers.line(slot + ":bottom", shoulder.add(up.scale(-.1)), head, mark.rgb());
    }

    static void labels(RenderLevelStageEvent event, List<Mark> marks) {
        if (marks.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var pose = event.getPoseStack();
        var camera = event.getCamera();
        var buffers = mc.renderBuffers().bufferSource();
        boolean drew = false;
        for (var mark : marks) {
            var position = mark.centre().add(mark.outward().scale(.32)).add(0, .29, 0);
            var relative = position.subtract(camera.getPosition());
            if (relative.lengthSqr() > LABEL_RANGE * LABEL_RANGE) continue;
            var label = mark.label();
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            pose.mulPose(camera.rotation());
            pose.scale(.018F, -.018F, .018F);
            mc.font.drawInBatch(label, -mc.font.width(label) / 2f, 0, 0xFF000000 | mark.rgb(), true,
                    pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0xA020262B, LightTexture.FULL_BRIGHT);
            pose.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch();
    }
}
