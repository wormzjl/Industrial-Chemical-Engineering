package com.wormzjl.icheme.client;

import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.junit.jupiter.api.Test;

import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataControlRendererTest {
    @Test
    void bothCableMediaLeaveTheSocketsShadowAndTakeLightFromTheirOwnCells() {
        var cell = new BlockPos(-35, 68, -19);
        var offset = new Vec3(.42, .5, .5);
        int shadow = LightTexture.pack(0, 2);
        int sky = LightTexture.pack(0, 15);
        LongToIntFunction worldLight = packed -> BlockPos.getX(packed) < cell.getX() + 2 ? shadow : sky;

        var direction = new double[]{1, 0, 0};
        for (var medium : CableMedium.values()) {
            var polygons = ConduitGeometry.lead(direction, new double[]{3.58, 0, 0}, direction, medium);
            var lightmap = new int[4];
            int near = 0, far = 0;
            for (var polygon : polygons) {
                var positions = polygon.positions();
                for (int first = 1; first + 1 < polygon.size(); first += 2) {
                    var corners = new int[]{0, first, first + 1, Math.min(first + 2, polygon.size() - 1)};
                    var vertices = new int[4 * IQuadTransformer.STRIDE];
                    for (int i = 0; i < 4; i++) {
                        int p = i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION;
                        for (int axis = 0; axis < 3; axis++)
                            vertices[p + axis] = Float.floatToIntBits((float) positions[3 * corners[i] + axis]);
                    }
                    CableRenderLight.sampleQuad(cell, offset, vertices, worldLight, lightmap);
                    for (int i = 0; i < 4; i++) {
                        double x = positions[3 * corners[i]] + offset.x;
                        if (x < 1) {
                            assertEquals(shadow, lightmap[i]);
                            near++;
                        } else if (x > 2) {
                            assertEquals(sky, lightmap[i]);
                            far++;
                        }
                    }
                }
            }
            assertTrue(near > 0 && far > 0, "The lead crosses from shade into open light: " + medium);
        }
    }
}
