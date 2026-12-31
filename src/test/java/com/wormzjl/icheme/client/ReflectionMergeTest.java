package com.wormzjl.icheme.client;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

/** A square's reflection mesh is packed away from the render thread (batch 2026-12-30-reactor-world-crash). */
class ReflectionMergeTest {
    private static final BlockPos CORNER = new BlockPos(-64, 0, 32);
    private static final LongToIntFunction OPEN = pos -> BlockPos.getY(pos) > 71 ? 15 : 12;

    private static List<ReflectionMerge.Member> members() {
        var lying = EquipmentShape.drum(2, 6, Orientation.HORIZONTAL, Heading.EAST, 2, List.of(), false);
        var standing = EquipmentShape.drum(1.5, 4, Orientation.VERTICAL, Heading.NORTH, 0, List.of(), false);
        return List.of(new ReflectionMerge.Member(new BlockPos(-60, 70, 40), lying), new ReflectionMerge.Member(new BlockPos(-40, 70, 50), standing),
                new ReflectionMerge.Member(new BlockPos(-50, 70, 58), lying));
    }

    private static byte[] bytes(ByteBuffer buffer) {
        var out = new byte[buffer.remaining()];
        buffer.duplicate().get(out);
        return out;
    }

    @Test
    void workersPackingAtOnceMakeTheSameMeshAsOneThread() {
        try (var alone = ReflectionMerge.of(CORNER, members(), List.of(), RenderDetail.NORMAL, OPEN, 0)) {
            assertNotNull(alone.mesh);
            assertTrue(alone.mesh.drawState().indexCount() > 0);
            ReflectionMerge.clear();
            var jobs = List.of(1, 2, 3, 4).stream().map(k -> CompletableFuture.supplyAsync(() -> ReflectionMerge.of(CORNER, members(), List.of(), RenderDetail.NORMAL, OPEN, 0))).toList();
            for (var job : jobs)
                try (var packed = job.join()) {
                    assertNotNull(packed.mesh);
                    assertEquals(alone.mesh.drawState(), packed.mesh.drawState());
                    assertArrayEquals(bytes(alone.mesh.vertexBuffer()), bytes(packed.mesh.vertexBuffer()));
                    assertArrayEquals(bytes(alone.mesh.indexBuffer()), bytes(packed.mesh.indexBuffer()));
                    assertEquals(alone.box, packed.box);
                    assertEquals(alone.size, packed.size);
                }
        }
    }

    @Test
    void theLightIsReadOnlyByTheThreadThatPacks() throws Exception {
        Set<Thread> readers = java.util.Collections.synchronizedSet(new HashSet<>());
        var worker = new Thread(() -> ReflectionMerge.of(CORNER, members(), List.of(), RenderDetail.NORMAL, pos -> {
            readers.add(Thread.currentThread());
            return 15;
        }, 0).close());
        worker.start();
        worker.join();
        assertEquals(Set.of(worker), readers);
    }

    @Test
    void aSquareWithNothingToDrawHasNoMeshAndStillCloses() {
        try (var empty = ReflectionMerge.of(CORNER, List.of(), List.of(), RenderDetail.NORMAL, OPEN, 0)) {
            assertNull(empty.mesh);
            assertNull(empty.box);
        }
    }
}
