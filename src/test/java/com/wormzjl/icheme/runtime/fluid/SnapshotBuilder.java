package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.machine.ElectricStore;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A test's {@link WorldTopologyLedger.Snapshot}: the seven fields of the snapshot's empty form, then only the later facts
 * the test names; every other fact at the empty form's value (none, {@link WorldTopologyLedger.Restated#NONE},
 * {@link WorldTopologyLedger.Builds#NONE}).
 */
final class SnapshotBuilder {
    private final long onlineTick, nextIdentity;
    private final Map<Long, WorldTopologyLedger.Registration> active;
    private final List<WorldTopologyLedger.Event> events;
    private final WorldTopologyLedger.MaterialTotal constructed, destroyed;
    private final WorldTopologyLedger.FluidBasis basis;
    private Map<UUID, WorldTopologyLedger.RecoveredSolid> recoveries = Map.of();
    private WorldTopologyLedger.Restated restated = WorldTopologyLedger.Restated.NONE;
    private Map<Long, ColumnUnit> columns = Map.of();
    private Map<Long, ShaftUnit> shafts = Map.of();
    private Map<Long, ElectricStore.Facts> stores = Map.of();
    private Map<Long, Double> health = Map.of();
    private WorldTopologyLedger.Builds builds = WorldTopologyLedger.Builds.NONE;

    private SnapshotBuilder(long onlineTick, long nextIdentity, Map<Long, WorldTopologyLedger.Registration> active,
                            List<WorldTopologyLedger.Event> events, WorldTopologyLedger.MaterialTotal constructed,
                            WorldTopologyLedger.MaterialTotal destroyed, WorldTopologyLedger.FluidBasis basis) {
        this.onlineTick = onlineTick;
        this.nextIdentity = nextIdentity;
        this.active = active;
        this.events = events;
        this.constructed = constructed;
        this.destroyed = destroyed;
        this.basis = basis;
    }

    static SnapshotBuilder of(long onlineTick, long nextIdentity, Map<Long, WorldTopologyLedger.Registration> active,
                              List<WorldTopologyLedger.Event> events, WorldTopologyLedger.MaterialTotal constructed,
                              WorldTopologyLedger.MaterialTotal destroyed, WorldTopologyLedger.FluidBasis basis) {
        return new SnapshotBuilder(onlineTick, nextIdentity, active, events, constructed, destroyed, basis);
    }

    SnapshotBuilder recoveries(Map<UUID, WorldTopologyLedger.RecoveredSolid> value) { recoveries = value; return this; }

    SnapshotBuilder restated(WorldTopologyLedger.Restated value) { restated = value; return this; }

    SnapshotBuilder columns(Map<Long, ColumnUnit> value) { columns = value; return this; }

    SnapshotBuilder shafts(Map<Long, ShaftUnit> value) { shafts = value; return this; }

    SnapshotBuilder stores(Map<Long, ElectricStore.Facts> value) { stores = value; return this; }

    SnapshotBuilder health(Map<Long, Double> value) { health = value; return this; }

    SnapshotBuilder builds(WorldTopologyLedger.Builds value) { builds = value; return this; }

    WorldTopologyLedger.Snapshot build() {
        return new WorldTopologyLedger.Snapshot(onlineTick, nextIdentity, active, events, constructed, destroyed, basis, recoveries,
                restated, columns, shafts, stores, health, builds, Map.of(), Map.of(), Map.of());
    }
}
