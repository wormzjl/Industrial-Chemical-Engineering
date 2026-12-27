package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.plant.column.AqueousService;
import com.wormzjl.icheme.science.plant.column.SolventService;
import com.wormzjl.icheme.science.plant.column.SourWaterService;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The property model a column runs on (batch 2026-12-25-amine-absorption, shape fields 22): a fact the player sets with the
 * column's components, saved by name. It says nothing of what stands round the column: an absorber and a regenerator are both in
 * amine service. Which amine it is comes from the feed.
 *
 * <p>A shape read with a name that is no constant here falls back to {@link #HYDROCARBON} with a repair ({@code ShapeRepair}), and the
 * next write drops the name. So a constant that is renamed keeps its old name as an alias in that reader.</p>
 */
public enum ColumnService {
    /** The package's own model. */
    HYDROCARBON,
    /** An aqueous amine that binds carbon dioxide and hydrogen sulfide ({@link V3Chemistry}); all of what its condenser condenses goes back to the column. */
    AMINE,
    /** Water whose ammonia and hydrogen sulfide ionise one another: a stripper, which returns its condensate as an amine's regenerator does. */
    SOUR_WATER;

    /** The service of a column's request. */
    public static ColumnService of(V3ColumnInput input) {
        return input.chemistry() == null ? HYDROCARBON : AqueousService.amineOf(input) != null ? AMINE : SOUR_WATER;
    }

    /** Whether a condenser in this service returns all of its condensate ({@link Overhead#RETURNS_ALL}). */
    boolean returnsCondensate() {
        return this != HYDROCARBON;
    }

    /**
     * Whether a column in this service cannot stand at {@code topPressure}, Pa, on {@code vacuum}: one that returns all of its
     * condensate has no water outlet for a steam ejector's condensed steam, so under vacuum it takes a vacuum pump (S33).
     */
    public boolean refusesEjector(double topPressure, ColumnComponents.Vacuum vacuum) {
        return returnsCondensate() && ColumnComponents.ejectorRequired(topPressure) && !vacuum.pump();
    }

    /** Whether an absorber runs in this service: a sour water has no solvent to take a gas up with. */
    public boolean absorbs() {
        return this != SOUR_WATER;
    }

    /**
     * Why a column with a condenser in this service does not take what a player gave it, in words; null where it takes all of it.
     *
     * @param draws whether it has side draws, {@code trays} stripping steam on a tray, {@code sump} live steam into the sump, {@code duty} a reboiler's
     */
    public @Nullable String refuses(boolean draws, boolean trays, boolean sump, boolean duty, double topPressure, ColumnComponents.Vacuum vacuum) {
        if (this == HYDROCARBON) return null;
        boolean amine = this == AMINE;
        if (draws) return amine ? SolventService.NO_DRAWS : SourWaterService.NO_DRAWS;
        if (trays || amine && sump) return amine ? SolventService.NO_STEAM : SourWaterService.NO_STEAM;
        if (!duty && !sump) return amine ? SolventService.NO_DUTY : SourWaterService.NO_DUTY;
        return refusesEjector(topPressure, vacuum) ? amine ? SolventService.NO_EJECTOR : SourWaterService.NO_EJECTOR : null;
    }

    /**
     * The chemistry a column in this service solves a solvent of {@code flows} on {@code components} with, its feed or an absorber's
     * solvent; null for the package's own model. A strong acid in the feed is the solve's to add.
     *
     * @throws IllegalArgumentException the refusal a player reads: a feed that does not fit the service
     */
    public @Nullable V3Chemistry chemistry(List<String> components, double[] flows) {
        return chemistry(components, flows, "feed");
    }

    /** The same of the stream a player knows as {@code stream}: an absorber reads the amine of its solvent, for its gas holds none. */
    public @Nullable V3Chemistry chemistry(List<String> components, double[] flows, String stream) {
        return switch (this) {
            case HYDROCARBON -> null;
            case AMINE -> {
                SolventService.amineOf(components, flows, stream);
                yield V3Chemistry.WATER;
            }
            case SOUR_WATER -> {
                SourWaterService.require(components, flows);
                yield V3Chemistry.WATER;
            }
        };
    }

    /** The specification of a column's reflux at {@code ratio}. */
    public V3ColumnSpecification reflux(double ratio) {
        return returnsCondensate() ? new V3ColumnSpecification.TotalReflux() : new V3ColumnSpecification.OrganicRefluxRatio(ratio);
    }

    /**
     * What of {@code input} a player's column, its design and its sheet do not carry, in words; null for a request they carry
     * whole. Each of them refuses the others.
     */
    public static @Nullable String beyond(V3ColumnInput input) {
        if (input.absorber()) {
            if (input.chemistry() != null && of(input) != AMINE) return "chemistry";
            if (input.foaming() != null) return "foaming";
            if (input.trayEfficiencies() != null) return "tray efficiency";
            return input.feedStageNumber() == 1 && input.furtherFeeds().size() == 1 && input.furtherFeeds().getFirst().stageNumber() == input.stageCount() + 1 ? null
                    : "feeds elsewhere than a solvent on the top tray and a gas under the last";
        }
        if (of(input) == HYDROCARBON) return input.beyondThePlantForm();
        if (input.foaming() != null) return "foaming";
        String other = input.withChemistry(null).beyondThePlantForm();
        if (other != null) return other;
        return input.specifications().stream().anyMatch(V3ColumnSpecification.TotalReflux.class::isInstance) ? null
                : of(input) == AMINE ? "reflux ratio in amine service" : "reflux ratio in sour water service";
    }
}
