package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.BoundedCache;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToIntFunction;

/**
 * Socket leads and rack cables in their host cell's chunk model (batch 2026-12-04-test-world-pump-control, bench F2 and
 * F3). The host's block entity hands over each lead's and cable's look ({@link ConduitBlockEntity#LEADS},
 * {@link PipeRackBlockEntity#CABLES}); at chunk build the model bakes each look once, position-free, with its medium's
 * {@link ConduitModel.Finish}, and copies it into the cell with every vertex lit by {@link DrumSurfaceLight#sample} at its
 * world position: the light the per-frame path read before, now read once per chunk build. NeoForge merges a vertex's baked
 * light with the cell's flat light by the brighter of each channel, as for the shells.
 */
public final class CableBake {
    private CableBake() {}

    /** The cell's leads and cables, lit for its place. */
    static final ModelProperty<List<BakedQuad>> LIT = new ModelProperty<>();

    private record LeadLook(Direction outward, Vec3 end, CableMedium medium) {}

    /** A look baked with a finish; the finish is compared by identity, so a resource reload (new sprites) bakes again. */
    private record Unlit(ConduitModel.Finish finish, Record look) {}

    private static final BoundedCache<Unlit, List<BakedQuad>> UNLIT = new BoundedCache<>(4096);

    /** {@code data} with {@link #LIT} for the leads and cables it names, lit from {@code level}'s light round {@code pos}; unchanged where it names none. */
    static ModelData light(@Nullable BlockAndTintGetter level, BlockPos pos, ModelData data) {
        var leads = data.get(ConduitBlockEntity.LEADS);
        var cables = data.get(PipeRackBlockEntity.CABLES);
        if ((leads == null || leads.isEmpty()) && (cables == null || cables.isEmpty())) return data;
        var at = pos.immutable();
        LongToIntFunction light;
        if (level == null) light = packed -> 0;
        else {
            var cursor = new BlockPos.MutableBlockPos();
            light = DrumSurfaceLight.cached(at, packed -> LevelRenderer.getLightColor(level, cursor.set(packed)));
        }
        var quads = quads(leads, cables, at, light);
        return quads.isEmpty() ? data : data.derive().with(LIT, quads).build();
    }

    /** The quads of {@code leads} and {@code cables} in the cell at {@code pos}, each vertex lit by {@link DrumSurfaceLight#sample} from {@code light}. */
    public static List<BakedQuad> quads(@Nullable List<ConduitBlockEntity.Lead> leads, @Nullable List<PipeRackBlockEntity.CableLook> cables,
                                        BlockPos pos, LongToIntFunction light) {
        var out = new ArrayList<BakedQuad>();
        if (leads != null)
            for (var lead : leads) {
                var finish = ConduitModel.finish(lead.medium());
                if (finish == null) continue;
                var look = new LeadLook(lead.outward(), lead.end(), lead.medium());
                var unlit = UNLIT.computeIfAbsent(new Unlit(finish, look), k -> finish.bake(leadPolygons(look.outward(), look.end(), look.medium())));
                place(unlit, lead.offset().x, lead.offset().y, lead.offset().z, pos, light, out);
            }
        if (cables != null)
            for (var cable : cables) {
                var finish = ConduitModel.finish(cable.geometry().medium());
                if (finish == null) continue;
                var unlit = UNLIT.computeIfAbsent(new Unlit(finish, cable),
                        k -> finish.bake(ConduitGeometry.lane(cable.rack(), cable.lane(), cable.geometry(), cable.marked())));
                place(unlit, 0, 0, 0, pos, light, out);
            }
        return List.copyOf(out);
    }

    /** A lead's polygons round its port centre: it leaves along {@code outward} and enters its cable at {@code end}, along {@code outward} again. */
    public static List<Mesh.Polygon> leadPolygons(Direction outward, Vec3 end, CableMedium medium) {
        var step = new double[] {outward.getStepX(), outward.getStepY(), outward.getStepZ()};
        return ConduitGeometry.lead(step, new double[] {end.x, end.y, end.z}, step.clone(), medium);
    }

    /** Copies of {@code quads} shifted by the offset into the cell, each vertex's lightmap sampled at its world position. */
    private static void place(List<BakedQuad> quads, double ox, double oy, double oz, BlockPos pos, LongToIntFunction light, List<BakedQuad> out) {
        for (var quad : quads) {
            var vertices = quad.getVertices().clone();
            for (int vertex = 0; vertex < vertices.length; vertex += IQuadTransformer.STRIDE) {
                int p = vertex + IQuadTransformer.POSITION;
                double x = ox + Float.intBitsToFloat(vertices[p]), y = oy + Float.intBitsToFloat(vertices[p + 1]),
                        z = oz + Float.intBitsToFloat(vertices[p + 2]);
                vertices[p] = Float.floatToRawIntBits((float) x);
                vertices[p + 1] = Float.floatToRawIntBits((float) y);
                vertices[p + 2] = Float.floatToRawIntBits((float) z);
                vertices[vertex + IQuadTransformer.UV2] = DrumSurfaceLight.sample(pos, x, y, z, light);
            }
            out.add(new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion()));
        }
    }
}
