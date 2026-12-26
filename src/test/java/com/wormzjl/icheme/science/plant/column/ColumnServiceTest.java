package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A column's service from its request to its operating point, its set points and back (step b1 of the amine column's plant plan). */
class ColumnServiceTest {
    private static final double DUTY = 7.5e6;
    private static final V3ColumnInput REGENERATOR = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, .45, 0, 373.15, 16, 3, 2e5, DUTY).withColumnDiameter(3);

    private static ColumnDesign design(V3ColumnInput input) {
        return ColumnDesign.of(input, new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of()));
    }

    private static V3ColumnInput with(List<V3ColumnSpecification> specifications, List<V3SideDrawSpec> draws, List<V3SteamFeedSpec> steam) {
        var r = REGENERATOR;
        return new V3ColumnInput(r.schemaVersion(), r.packageId(), r.assayId(), r.componentBasis(), r.feedComponentMolarFlowsMolPerSecond(), r.feedTemperatureKelvin(), r.stageCount(), r.feedStageNumber(),
                r.topPressurePascal(), r.stagePressureDropPascal(), specifications, draws, steam, List.of(), r.columnDiameterMetres()).withChemistry(r.chemistry());
    }

    private static V3ColumnInput fed(double[] flows) {
        return fed(flows, REGENERATOR.chemistry());
    }

    private static V3ColumnInput fed(double[] flows, com.wormzjl.icheme.science.column.v3.V3Chemistry chemistry) {
        var r = REGENERATOR;
        return new V3ColumnInput(r.schemaVersion(), r.packageId(), r.assayId(), r.componentBasis(), flows, r.feedTemperatureKelvin(), r.stageCount(), r.feedStageNumber(),
                r.topPressurePascal(), r.stagePressureDropPascal(), chemistry != null ? r.specifications() : List.of(new V3ColumnSpecification.CondenserOutletTemperature(323.15),
                new V3ColumnSpecification.OrganicRefluxRatio(2), new V3ColumnSpecification.ReboilerDuty(DUTY)), List.of(), List.of(), List.of(), r.columnDiameterMetres()).withChemistry(chemistry);
    }

    /** What the player saves gives back the request it was solved at, chemistry and total reflux with it. */
    @Test
    void anAmineDesignGivesBackItsRequest() {
        var trays = design(REGENERATOR).trays();
        assertEquals(ColumnService.AMINE, trays.components().service(), "the request's service, whatever the choices say");
        assertEquals(REGENERATOR, trays.operating().input(trays, 3));
    }

    /** A running column's set points are per mole of the network's feed, whose gas is bound: fewer moles than the design's axis holds, for the same duty. */
    @Test
    void setPointsArePerMoleOfTheNetworksFeed() {
        var point = design(REGENERATOR).trays().operating();
        var set = Setpoints.of(point, ColumnService.AMINE);
        double apparent = Arrays.stream(REGENERATOR.feedComponentMolarFlowsMolPerSecond()).sum();
        System.out.printf(java.util.Locale.ROOT, "AMINE_SETPOINTS apparent %.1f mol/s, network %.1f mol/s, reboiler %.1f J/mol%n", apparent, set.feedRate(), set.reboilerPerFeed());
        // 147.3 mol/s of amine at a loading of 0.45: nearly all of the 66.3 mol/s of gas is bound.
        assertTrue(apparent - set.feedRate() > 60 && apparent - set.feedRate() < 66.4, () -> "bound " + (apparent - set.feedRate()));
        assertEquals(DUTY, set.reboilerPerFeed() * set.feedRate(), 1e-6);
        assertEquals(point.feedRate(), Setpoints.of(point).feedRate(), 0);
    }

    @Test
    void whatAnAmineColumnDoesNotTakeIsRefusedWithItsReason() {
        refused(SolventService.NO_DRAWS, with(REGENERATOR.specifications(), List.of(new V3SideDrawSpec(8, 5)), List.of()));
        refused(SolventService.NO_STEAM, with(REGENERATOR.specifications(), List.of(), List.of(new V3SteamFeedSpec(17, 5, 450))));
        refused(SolventService.NO_DUTY, with(List.of(new V3ColumnSpecification.CondenserOutletTemperature(323.15), new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(0)), List.of(), List.of()));
        refused("A column with reflux ratio in amine service cannot be held as an operating point yet",
                with(List.of(new V3ColumnSpecification.CondenserOutletTemperature(323.15), new V3ColumnSpecification.OrganicRefluxRatio(2), new V3ColumnSpecification.ReboilerDuty(DUTY)), List.of(), List.of()));
        double[] flows = REGENERATOR.feedComponentMolarFlowsMolPerSecond();
        flows[1] = 0;
        refused("The column is set to amine solvent; its feed holds no amine: add one, or set another service", fed(flows));
    }

    private static V3ColumnInput at(double top) {
        var r = REGENERATOR;
        return new V3ColumnInput(r.schemaVersion(), r.packageId(), r.assayId(), r.componentBasis(), r.feedComponentMolarFlowsMolPerSecond(), r.feedTemperatureKelvin(), r.stageCount(), r.feedStageNumber(),
                top, r.stagePressureDropPascal(), r.specifications(), List.of(), List.of(), List.of(), r.columnDiameterMetres()).withChemistry(r.chemistry());
    }

    private static EquipmentShape built(ColumnTrays trays) {
        return EquipmentShape.column(3, trays, EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(3));
    }

    /** Under vacuum a column in amine service takes a vacuum pump; a steam ejector's condensed steam has no outlet there (S33). */
    @Test
    void underVacuumItTakesAVacuumPump() {
        refused(SolventService.NO_EJECTOR, at(.5e5));
        for (var vacuum : ColumnComponents.Vacuum.values()) {
            assertEquals(!vacuum.pump(), ColumnService.AMINE.refusesEjector(.5e5, vacuum));
            assertFalse(ColumnService.AMINE.refusesEjector(2e5, vacuum), "no vacuum to hold");
            assertFalse(ColumnService.HYDROCARBON.refusesEjector(.5e5, vacuum));
            if (vacuum.pump()) assertEquals(vacuum, ColumnDesign.of(at(.5e5), ColumnComponents.Choices.DEFAULT.withVacuum(vacuum)).components().vacuum());
        }
    }

    /** What a built column asks of its saved point is one reading: the request and the set points Start takes, or why its service runs on neither. */
    @Test
    void aSavedPointAsksOrSaysWhyNot() {
        var trays = design(REGENERATOR).trays();
        var good = ColumnPoint.of(built(trays));
        assertNull(good.refusal());
        assertEquals(REGENERATOR, good.input());
        assertEquals(Setpoints.of(trays.operating(), ColumnService.AMINE), good.setpoints(), "per mole of the network's feed");

        // A steam ejector saved before it was refused.
        var ejector = ColumnDesign.of(at(.5e5), ColumnComponents.Choices.DEFAULT.withVacuum(ColumnComponents.Vacuum.LIQUID_RING)).trays();
        said(SolventService.NO_EJECTOR, ejector.withComponents(ejector.components().withVacuum(ColumnComponents.Vacuum.EJECTOR)).withOperating(ejector.operating()));

        // A feed without amine, as an absorber's gas is.
        double[] flows = REGENERATOR.feedComponentMolarFlowsMolPerSecond();
        flows[1] = 0;
        var gas = design(fed(flows, null)).trays();
        assertNull(ColumnPoint.of(built(gas)).refusal(), "a hydrocarbon column runs on it");
        said("The column is set to amine solvent; its feed holds no amine: add one, or set another service", gas.withComponents(gas.components().withService(ColumnService.AMINE)).withOperating(gas.operating()));

        assertEquals(new ColumnPoint(null, null, Refusal.NO_OPERATING_POINT.text()), ColumnPoint.of(built(trays.withOperating(null))));
        assertEquals(Refusal.NO_OPERATING_POINT.text(), ColumnPoint.of(null).refusal());
    }

    /** An absorber's design keeps its request, its solvent beside the gas; its set point is the solvent's flow in kg/s. */
    @Test
    void anAbsorberGivesBackItsRequestAndItsSolventsFlow() {
        for (var c : List.of(AbsorberTestCase.treater(), AbsorberTestCase.oil())) {
            var trays = design(c.design()).trays();
            assertTrue(trays.components().absorber(), "whatever condenser the choices name");
            assertEquals(c.amine() == null ? ColumnService.HYDROCARBON : ColumnService.AMINE, trays.components().service());
            assertEquals(c.design(), trays.operating().input(trays, c.design().columnDiameterMetres()));
            var point = ColumnPoint.of(built(trays));
            assertNull(point.refusal());
            assertTrue(point.setpoints().absorber());
            assertEquals(Arrays.stream(c.gas()).sum(), point.setpoints().feedRate(), 1e-9);
            if (c.amine() != null) assertEquals(1.35, point.setpoints().solventFlow(), .01);
            // The operating point through its saved tags.
            var tag = new net.minecraft.nbt.CompoundTag();
            com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.writeShape(tag, built(trays));
            var read = com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.readShape(tag);
            assertEquals(built(trays), read.shape());
            assertEquals(List.of(), read.repairs());
        }
    }

    /** The amine comes in with the solvent: a gas alone, or a solvent without amine, is told so. */
    @Test
    void anAbsorberWithoutAnAmineSaysSo() {
        var c = AbsorberTestCase.treater();
        var trays = design(c.design()).trays();
        var o = trays.operating();
        var flows = new java.util.ArrayList<>(o.solvent().flows());
        flows.set(o.components().indexOf(AbsorberTestCase.MDEA), 0.0);
        var water = new com.wormzjl.icheme.science.equipment.ColumnOperatingPoint(o.packageId(), o.assayId(), o.components(), o.feed(), o.feedTemperature(), o.topPressure(), o.stageDrop(), 0, 0, 0,
                List.of(), List.of(), List.of(), null, new com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.Solvent(flows, o.solvent().temperature()));
        said("The column is set to amine solvent; its solvent holds no amine: add one, or set another service", trays.withOperating(water));
    }

    /** What an absorber has none of. */
    @Test
    void anAbsorberTakesNoExchangerAndNoVacuum() {
        var none = ColumnComponents.Condenser.NONE;
        for (var refused : List.<org.junit.jupiter.api.function.Executable>of(
                () -> new ColumnComponents(none, ColumnComponents.Pump.STANDARD, List.of(), false, true),
                () -> new ColumnComponents(none, ColumnComponents.Pump.STANDARD, List.of(), true, false),
                () -> new ColumnComponents(none, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, false)))
            assertEquals(ColumnComponents.ABSORBER_ALONE, assertThrows(IllegalArgumentException.class, refused).getMessage());
        var c = AbsorberTestCase.treater();
        refused(ColumnComponents.ABSORBER_ALONE, AbsorberTestCase.design(.5e5, 15, 1, 100, AbsorberTestCase.MDEA, c.gas(), 318.15, new SolventService(AbsorberTestCase.MDEA, AbsorberTestCase.AXIS).apparent(c.solvent()), 323.15));
        // The kind without a condenser follows the request alone.
        assertThrows(IllegalArgumentException.class, () -> ColumnDesign.of(REGENERATOR, ColumnComponents.Choices.DEFAULT.withCondenser(none)));
    }

    private static void said(String reason, ColumnTrays trays) {
        var point = ColumnPoint.of(built(trays));
        assertEquals(reason, point.refusal());
        assertNull(point.input());
        assertEquals(trays.operating().feedRate(), point.setpoints().feedRate(), 0, "what the page still shows");
    }

    private static void refused(String reason, V3ColumnInput input) {
        assertEquals(reason, assertThrows(IllegalArgumentException.class, () -> design(input)).getMessage());
    }
}
