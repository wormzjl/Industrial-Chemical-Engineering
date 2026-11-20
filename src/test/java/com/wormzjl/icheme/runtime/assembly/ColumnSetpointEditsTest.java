package com.wormzjl.icheme.runtime.assembly;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColumnSetpointEditsTest {
    @Test
    void preserveUnrelatedEditsWhenAnotherOperatorUpdatesReflux() {
        var published = List.of(670.0, 360.0, 1.25, 13800.0);
        var localDraft = List.of(600.0, 360.0, 1.50, 13800.0);
        var consoleDraft = List.of(670.0, 360.0, 2.25, 13800.0);
        var projected = AssemblyService.mergeSetpoints(published, published, localDraft);
        projected = AssemblyService.mergeSetpoints(projected, published, consoleDraft);
        assertEquals(List.of(600.0, 360.0, 2.25, 13800.0), projected);

        var localReversal = List.of(670.0, 360.0, 1.50, 13800.0);
        assertEquals(List.of(670.0, 360.0, 2.25, 13800.0),
                AssemblyService.mergeSetpoints(projected, localDraft, localReversal));
    }
}
