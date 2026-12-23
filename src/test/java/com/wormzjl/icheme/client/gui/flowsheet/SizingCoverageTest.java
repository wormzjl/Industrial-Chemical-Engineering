package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.EjectorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.FlareSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingCoverage;
import com.wormzjl.icheme.science.flowsheet.sizing.StillSizing;
import com.wormzjl.icheme.science.equipment.BatchStillOptions;
import com.wormzjl.icheme.science.flowsheet.sizing.TankSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.TurbineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S5's coverage gate (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} work package S5): every kind of equipment declares its
 * sizing or why it has none ({@link SizingCoverage}), a kind the simulator runs is sized, and each size class builds the kinds that name it,
 * so Send to block stores the real equipment. The switch fails the compile for a new kind; this test fails for a wrong answer.
 */
public class SizingCoverageTest {
    /** A size of every type the stage proposes, each on the constructor's grid, and a valve, which no kind builds. */
    public static List<UnitSize> samples() {
        var out = new ArrayList<UnitSize>();
        out.add(new PumpSizing.Size(UnitSize.grid(EquipmentShape.Kind.PUMP)[2]));
        double shell = UnitSize.grid(EquipmentShape.Kind.EXCHANGER)[2];
        out.add(new ExchangerSizing.Size(false, 3, shell, UnitDesign.of(EquipmentShape.Kind.EXCHANGER).defaultLength(shell)));
        double kettle = UnitSize.grid(EquipmentShape.Kind.KETTLE)[2];
        out.add(new ExchangerSizing.Size(true, 1, kettle, UnitDesign.of(EquipmentShape.Kind.KETTLE).defaultLength(kettle)));
        double bay = UnitSize.grid(EquipmentShape.Kind.AIR_COOLER)[0];
        out.add(new AirCoolerSizing.Size(bay, UnitDesign.of(EquipmentShape.Kind.AIR_COOLER).defaultLength(bay), new ProcessUnit.Bank(3, 2), 2));
        for (var type : List.of(UnitType.VERTICAL_HEATER, UnitType.CABIN_HEATER)) {
            double d = UnitSize.grid(type.kind())[1];
            out.add(new HeaterSizing.Size(type, 1, d, UnitDesign.of(type.kind()).defaultLength(d)));
        }
        for (var type : List.of(UnitType.PISTON, UnitType.TURBO)) {
            double d = UnitSize.grid(type.kind())[0];
            out.add(new CompressorSizing.Size(type, d, UnitDesign.of(type.kind()).defaultLength(d)));
        }
        for (var type : List.of(UnitType.FLOATING_ROOF, UnitType.SPHERE)) {
            double d = UnitSize.grid(type.kind())[1];
            out.add(new TankSizing.Size(type, 2, d, UnitDesign.of(type.kind()).defaultLength(d)));
        }
        out.add(new DrumSizing.Size(UnitType.STANDING_DRUM, 1.5, 4, false));
        out.add(new DrumSizing.Size(UnitType.LYING_DRUM, 2.5, 8, true));
        var components = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                new ColumnComponents.Units(3, 2, List.of(2)));
        out.add(new ColumnSizing.Size(4, new ColumnTrays(30, 20, List.of(10), List.of(31), List.of(new ColumnTrays.Pumparound(10, 8)), components)));
        out.add(new EjectorSizing.Size(UnitSize.grid(EquipmentShape.Kind.EJECTOR)[3]));
        out.add(new TurbineSizing.Size(1250, MachineDuty.Steam.HP, 350));
        out.add(new FlareSizing.Size(UnitSize.grid(EquipmentShape.Kind.FLARE_STACK)[4]));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.ChimneySizing.Size(EquipmentShape.Kind.STEEL_STACK, 1, 30));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.ChimneySizing.Size(EquipmentShape.Kind.BRICK_CHIMNEY, 2.5, 60));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size(3.5, 16));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing.Size(1.8, 2));
        // The shell boiler's rating (batch 2026-12-04-steam-generation WP9), built as WP4's SHELL_BOILER.
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size(3.5e6));
        out.add(new StillSizing.Size(StillSizing.pots().get(4), new BatchStillOptions(BatchStillOptions.Heater.LIQUID, BatchStillOptions.Condenser.BUILT_IN, 4)));
        for (var type : com.wormzjl.icheme.science.machine.VacuumPump.Type.values()) out.add(new com.wormzjl.icheme.science.flowsheet.sizing.VacuumPumpSizing.Size(type, 2));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size(com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE, 3, false));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.PrimeMoverSizing.Size(com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE, 4, true));
        out.add(new ValveSizing.Size(.3));
        // The cooling towers, each at a geometry its tile can hold: two induced cells across two rows, and a natural shell.
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 10, 2,
                new com.wormzjl.icheme.science.equipment.TowerBank(2, 2)));
        out.add(new com.wormzjl.icheme.science.flowsheet.sizing.CoolingTowerSizing.Size(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, 60,
                com.wormzjl.icheme.science.fluid.network.CoolingTower.naturalHeight(60), com.wormzjl.icheme.science.equipment.TowerBank.ONE));
        // A trickle bed of two zones, a quench between them and a thermowell (batch 2026-12-11-catalyst-trickle-bed, S1.7).
        out.add(reactor());
        // The Pump tile's plunger pump (batch 2026-11-15-supercritical-fluids, S8), last: ConstructorColumnTest reads the samples by index.
        out.add(new PumpSizing.Plunger(2));
        return out;
    }

    /** The sample trickle bed: 1.5 m across, two zones of the reference catalyst with a quench between, one thermowell, at 60 bar. */
    public static com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size reactor() {
        var catalyst = java.util.Optional.of(com.wormzjl.icheme.science.material.MaterialCatalog.bundled().catalysts().designs()
                .get(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.REFERENCE_CATALYST).design());
        var zone = new com.wormzjl.icheme.science.reactor.ReactorDesign.Zone(4, catalyst, 0);
        return new com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size(new com.wormzjl.icheme.science.reactor.ReactorDesign(1.5, List.of(zone, zone),
                List.of(new com.wormzjl.icheme.science.reactor.ReactorDesign.Distributor(true, 2)), List.of(new com.wormzjl.icheme.science.reactor.ReactorDesign.Thermowell(1, 2)),
                new com.wormzjl.icheme.science.reactor.ReactorDesign.Sets(6e6, new double[]{1})));
    }

    /** The payload Send to block carries with {@code size}: a trickle bed's setup, none for any other. */
    public static com.wormzjl.icheme.science.reactor.ReactorDesign payload(UnitSize size) {
        return size instanceof com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size reactor ? reactor.design() : null;
    }

    @Test
    void everyKindDeclaresItsSizingOrWhyItHasNone() {
        for (var kind : EquipmentShape.Kind.values()) {
            var entry = SizingCoverage.of(kind);
            assertNotNull(entry, kind.name());
            if (entry.size() == null) assertFalse(entry.reason().isBlank(), kind.name());
        }
    }

    /** A kind the simulator runs (a lit tile) has a size class: a run gives its numbers, so the tab rates it and Send to block stores it. */
    @Test
    void aKindTheSimulatorRunsIsSized() {
        for (var kind : EquipmentShape.Kind.values())
            if (FlowsheetCatalog.of(kind).coverage() == FlowsheetCatalog.Coverage.MODELLED) assertNotNull(SizingCoverage.of(kind).size(), kind + " runs but nothing sizes it");
    }

    /** Each size class builds only kinds that name it, every class the stage has is named by a kind or builds none, and every named class is sampled. */
    @Test
    void eachSizeClassBuildsTheKindsThatNameIt() {
        var built = EnumSet.noneOf(EquipmentShape.Kind.class);
        var sampled = new HashSet<Class<?>>();
        for (var size : samples()) {
            sampled.add(size.getClass());
            var shape = size.shape();
            if (size.getClass() == SizingCoverage.NO_KIND) {
                assertNull(shape, "a valve is laid with the pipe tool");
                continue;
            }
            assertNotNull(shape, size.toString());
            assertEquals(size.getClass(), SizingCoverage.of(shape.kind()).size(), size + " builds a " + shape.kind());
            built.add(shape.kind());
        }
        for (var kind : EquipmentShape.Kind.values())
            if (SizingCoverage.of(kind).size() != null) assertTrue(built.contains(kind), kind + " is named by a size class no sample builds");
        for (var permitted : UnitSize.class.getPermittedSubclasses()) assertTrue(sampled.contains(permitted), permitted.getSimpleName() + " has no sample");
    }
}
