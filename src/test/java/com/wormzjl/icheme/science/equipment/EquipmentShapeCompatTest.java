package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Backward compatibility of saved equipment shapes (batch 2026-10-26-backward-compat, plan section 5.1): a shell's or
 * a constructor's saved shape is read by name, a value the current rules refuse is repaired and named, a kind this build
 * no longer has is retired, and so is a shape saved below shape fields 18 (a draft proposes the default design), and no
 * saved value makes the reader throw.
 */
class EquipmentShapeCompatTest {
    /** A component design with an exchanger condenser, an In-line reflux pump, one pumparound pump and an ejector. */
    static final ColumnComponents COMPONENTS = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.IN_LINE,
            List.of(ColumnComponents.Pump.STANDARD), true, false);

    /** The sump steam turned to the front, the pumparound draw to the left. */
    static final List<ColumnTrays.Turn> TURNS = List.of(new ColumnTrays.Turn(EquipmentShape.Role.STEAM, 1, 0), new ColumnTrays.Turn(EquipmentShape.Role.PUMPAROUND_DRAW, 1, 1));

    /** A two-component feed with one sump steam, one draw and one uniform pumparound cooler. */
    static final ColumnOperatingPoint OPERATING = new ColumnOperatingPoint("icheme:tjl20_methane_nitrogen", "icheme:tia_juana_light_methane",
            List.of("Methane", "Nitrogen"), List.of(10.0, 90.5), 638.15, 250_000, 0, 332.15, 4.17, 0,
            List.of(new ColumnOperatingPoint.Steam(33.3, 533.15)), List.of(13.6), List.of(new ColumnOperatingPoint.Pumparound(-1.284e6,
            com.wormzjl.icheme.science.column.v3.V3PumparoundSpec.Split.UNIFORM)));

    private static final ColumnOperatingPoint.DesignHydraulics HYDRAULICS = new ColumnOperatingPoint.DesignHydraulics(3, 12_450, .74, 15);

    /** The sour water plan's reference stripper as a built column. */
    static EquipmentShape sourWaterColumn() {
        var design = ColumnDesign.of(com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.reference(3).withColumnDiameter(2),
                new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of()));
        return EquipmentShape.column(2, design.trays(), Heading.NORTH, EquipmentShape.minimumSkirt(2));
    }

    /** The amine plan's regenerator as a built column. */
    static EquipmentShape amineColumn() {
        var input = com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.regenerator(com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.MEA, 30, .45, 0, 373.15, 16, 3, 2e5, 7.5e6).withColumnDiameter(3);
        var design = ColumnDesign.of(input, new ColumnComponents.Choices(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of()));
        return EquipmentShape.column(3, design.trays(), Heading.NORTH, EquipmentShape.minimumSkirt(3));
    }

    /** Two absorbers as built: the hydrotreater's amine absorber and one on a lean oil. */
    static List<EquipmentShape> absorbers() {
        var shapes = new ArrayList<EquipmentShape>();
        var amine = new ColumnOperatingPoint("icheme:refinery", "icheme:absorber", List.of("Hydrogen", "HydrogenSulfide", "Methyldiethanolamine", "Water"), List.of(262.0, 1.528, 0.0, .65), 318.15,
                47e5, 700, 0, 0, 0, List.of(), List.of(), List.of(), HYDRAULICS, new ColumnOperatingPoint.Solvent(List.of(0.0, .0255, 5.1, 41.2), 323.15));
        var oil = new ColumnOperatingPoint("icheme:refinery", "icheme:absorber", List.of("Methane", "Propane", "crude_pc03"), List.of(90.0, 10.0, 0.0), 303.15,
                19e5, 700, 0, 0, 0, List.of(), List.of(), List.of(), null, new ColumnOperatingPoint.Solvent(List.of(0.0, 0.0, 50.0), 303.15));
        for (var point : List.of(amine, oil)) {
            var components = new ColumnComponents(ColumnComponents.Condenser.NONE, ColumnComponents.Pump.STANDARD, List.of(), false, false).withService(point == amine ? ColumnService.AMINE : ColumnService.HYDROCARBON);
            shapes.add(EquipmentShape.column(1, new ColumnTrays(15, 16, List.of(), List.of(), List.of(), components).withOperating(point), Heading.EAST, EquipmentShape.minimumSkirt(1)));
        }
        return shapes;
    }

    /** One shape of every kind at its default size, and a lying drum. */
    static List<EquipmentShape> everyKind() {
        var shapes = new ArrayList<EquipmentShape>();
        shapes.add(EquipmentShape.unit(Kind.INDUCED_DRAFT_COOLING_TOWER,8,3,Heading.NORTH,0).withTowerBank(new TowerBank(6,2)));
        shapes.add(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, EquipmentShape.defaultSupport(2, Orientation.VERTICAL)));
        shapes.add(EquipmentShape.drum(2, 6, Orientation.HORIZONTAL, Heading.EAST, EquipmentShape.defaultSupport(2, Orientation.HORIZONTAL)));
        shapes.add(EquipmentShape.column(2, ColumnTrays.simple(20, 10), Heading.SOUTH, EquipmentShape.minimumSkirt(2)));
        // Shape fields 2: a column built from a calculator's design carries its components.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)),
                COMPONENTS), Heading.NORTH, EquipmentShape.minimumSkirt(3)));
        // Shape fields 16: the Process Designer's pump duty and motor rating remain with the column.
        var pump = new ColumnDesignSpecs.Part(Kind.PUMP, null, Metallurgy.STAINLESS_STEEL,
                Map.of(Value.DESIGN_FLOW, 152.4, Value.HEAD, 42.1, Value.SHAFT_POWER, 21_800., Value.MOTOR_RATING, 30_000.));
        var sizing = new ColumnDesignSpecs(Map.of(ColumnBlueprint.pumparoundPump(1), pump));
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21),
                List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS).withDesignSpecs(sizing), Heading.NORTH, EquipmentShape.minimumSkirt(3)));
        // Shape fields 3 (finding F3): side nozzles the player turned.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS, TURNS),
                Heading.EAST, EquipmentShape.minimumSkirt(3)));
        // Shape fields 4 (batch 2026-10-28-column-operation): the operating point the calculator saved with the design.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS, TURNS,
                OPERATING), Heading.WEST, EquipmentShape.minimumSkirt(3)));
        // Shape fields 15: a placed column's clean hydraulic reference.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS, TURNS,
                OPERATING.withHydraulics(HYDRAULICS)), Heading.WEST, EquipmentShape.minimumSkirt(3)));
        // Shape fields 6 (batch 2026-11-02-process-simulator, S3b): two condenser shells, three kettles and two units on the pumparound's cooler.
        var parallel = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                new ColumnComponents.Units(2, 3, List.of(2)));
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), parallel), Heading.SOUTH,
                EquipmentShape.minimumSkirt(3)));
        // Shape fields 7 (COOLER_MODEL_PLAN.md section 6): an air-then-water condenser, two air cooler banks and three trim shells.
        var trimmed = new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                new ColumnComponents.Units(2, 1, List.of(1), 3));
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), trimmed), Heading.EAST,
                EquipmentShape.minimumSkirt(3)));
        for (var kind : Kind.values()) {
            if (!kind.designed()) continue;
            double size = UnitDesign.of(kind).minSize();int length = UnitDesign.of(kind).defaultLength(size);
            shapes.add(EquipmentShape.designed(kind, size, length, Heading.WEST, ProcessUnit.defaultSupport(kind, size, length), ProcessUnit.Bank.ONE, 0));
        }
        // Shape fields 8 (batch 2026-11-03-rotating-machinery): machines' design points other than their size's.
        shapes.add(EquipmentShape.unit(Kind.PUMP, .05, 1, Heading.EAST, 0).withDuty(MachineDuty.pump(120, 60, 4)));
        shapes.add(EquipmentShape.unit(Kind.CENTRIFUGAL_COMPRESSOR, .3, 2, Heading.SOUTH, 6).withDuty(MachineDuty.compressor(20000, 150)));
        shapes.add(EquipmentShape.unit(Kind.STEAM_TURBINE, .3, 1, Heading.NORTH, 0).withDuty(MachineDuty.turbine(2500, MachineDuty.Steam.MP, 10)));
        shapes.add(EquipmentShape.unit(Kind.MOTOR, .75, 1, Heading.NORTH, 2).withDuty(MachineDuty.motor(4500, 6, MachineDuty.Drive.VARIABLE)));
        shapes.add(EquipmentShape.unit(Kind.GENERATOR, .75, 1, Heading.WEST, 0).withDuty(MachineDuty.generator(2000, 2)));
        shapes.add(EquipmentShape.unit(Kind.GEARBOX, .75, 1, Heading.EAST, 0).withDuty(MachineDuty.gearbox(5000)));
        var exchanger = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, Heading.EAST, 3).withExchangerType(ExchangerType.CROSSFLOW);
        shapes.add(exchanger);
        // Shape fields 17 preserve both original fitted routes and the new paired stations by name.
        for (var bypass : EquipmentShape.ExchangerBypass.values()) {
            if (bypass.fitted()) shapes.add(exchanger.withExchangerBypass(bypass));
        }
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)),
                trimmed.withExchangers(new ColumnComponents.Exchangers(ExchangerType.CROSSFLOW, ExchangerType.CROSSFLOW, List.of(ExchangerType.CROSSFLOW)))),
                Heading.NORTH, EquipmentShape.minimumSkirt(3)));
        // Shape fields 11 (batch 2026-11-09-batch-distiller, W2): a batch still's options other than the default.
        shapes.add(EquipmentShape.unit(Kind.BATCH_STILL, 750, 1, Heading.SOUTH, 0)
                .withStill(new BatchStillOptions(BatchStillOptions.Heater.ELECTRIC, BatchStillOptions.Condenser.BUILT_IN, 6)));
        shapes.add(EquipmentShape.unit(Kind.BATCH_STILL, 2000, 1, Heading.EAST, 0)
                .withStill(new BatchStillOptions(BatchStillOptions.Heater.LIQUID, BatchStillOptions.Condenser.NONE, 0)));
        // Shape fields 12 (batch 2026-11-10-vacuum-pump, owner V5): a vacuum top held by a liquid ring pump on the receiver.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)),
                COMPONENTS.withVacuum(ColumnComponents.Vacuum.LIQUID_RING)), Heading.SOUTH, EquipmentShape.minimumSkirt(3)));
        // Shape fields 13 (batch 2026-11-16-fouling-corrosion, WP3): every material of construction but carbon steel.
        shapes.add(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2).withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.STAINLESS_STEEL));
        shapes.add(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, Heading.EAST, 3).withExchangerType(ExchangerType.CROSSFLOW).withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.CHROME_STEEL));
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS), Heading.WEST,
                EquipmentShape.minimumSkirt(3)).withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY));
        // Shape fields 14 (batch 2026-11-17-three-phase-separator): a standing and a lying drum with a demister.
        shapes.add(EquipmentShape.drum(1.5, 5, Orientation.VERTICAL, Heading.NORTH, 2).withDemister(true));
        shapes.add(EquipmentShape.drum(2, 6, Orientation.HORIZONTAL, Heading.EAST, EquipmentShape.defaultSupport(2, Orientation.HORIZONTAL)).withDemister(true));
        // Shape fields 19 (batch 2026-11-24-test-world-desalter, D0): a desalter with its operating pressure (V-101's sizing).
        shapes.add(EquipmentShape.unit(Kind.DESALTER, 4.5, 11, Heading.NORTH, 0).withOperatingPressure(1.421e6));
        // Shape fields 20 (steam generation batch, WP5): a kettle in steam service.
        double kettle = UnitDesign.of(Kind.KETTLE).minSize();int tubes = UnitDesign.of(Kind.KETTLE).defaultLength(kettle);
        shapes.add(EquipmentShape.designed(Kind.KETTLE, kettle, tubes, Heading.EAST, ProcessUnit.defaultSupport(Kind.KETTLE, kettle, tubes), ProcessUnit.Bank.ONE, 0)
                .withService(EquipmentShape.Service.STEAM_GENERATOR));
        // Shape fields 20 (steam generation batch, WP6): a column whose pumparound is cooled by a kettle in steam service.
        shapes.add(EquipmentShape.column(3, new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)),
                COMPONENTS.withCoolerKinds(List.of(ColumnComponents.CoolerKind.KETTLE))), Heading.NORTH, EquipmentShape.minimumSkirt(3)));
        // Shape fields 20 (steam generation batch, WP4): a shell boiler fired by a fuel burner and an electric one (the solid
        // grate's is the kinds' loop's).
        double boiler = UnitDesign.of(Kind.SHELL_BOILER).startSize();int shell = UnitDesign.of(Kind.SHELL_BOILER).defaultLength(boiler);
        shapes.add(EquipmentShape.unit(Kind.SHELL_BOILER, boiler, shell, Heading.EAST, 0).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));
        shapes.add(EquipmentShape.unit(Kind.SHELL_BOILER, boiler, shell, Heading.SOUTH, 0).withBoilerHeater(EquipmentShape.BoilerHeater.ELECTRIC));
        // Shape fields 22 (batch 2026-12-25-amine-absorption): a column in amine service, with the operating point it runs at.
        shapes.add(amineColumn());
        shapes.add(sourWaterColumn());
        // Shape fields 22 (package A2): a column without a condenser, its solvent beside its gas.
        shapes.addAll(absorbers());
        // Shape fields 21 (batch 2026-12-12-reactor-shape-fields, W1): a 3 m trickle bed of three stated zones whose top
        // distributor only redistributes, with stated thermowells.
        shapes.add(statedReactor());
        return shapes;
    }

    /** A 3 m trickle bed of zones 3.5, 4.5 and 6 m, its distributor under the top zone not injecting, seven thermowells. */
    static EquipmentShape statedReactor() {
        int skirt = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultSupport(3, 3);
        return EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, 3, 3, Heading.NORTH, skirt).withZones(List.of(3.5, 4.5, 6.0)).withQuench(0b110)
                .withThermowells(List.of(1.0, 3.0, 5.5, 8.0, 10.5, 13.0, 15.5));
    }

    /**
     * A batch still's options (shape fields 11): saved by name; a still saved without them is below shape fields 18 and
     * retired; an unknown heater or an out-of-range column reads its default and is named, the other options kept.
     */
    @Test
    void aStillsOptionsReadByNameAndAreRepairedOneAtATime() {
        var still = everyKind().stream().filter(s -> s.kind() == Kind.BATCH_STILL && s.still().column()).findFirst().orElseThrow();
        var tag = saved(still);
        assertEquals("electric", tag.getCompound("Still").getString("Heater"));
        assertEquals("built_in", tag.getCompound("Still").getString("Condenser"));
        var old = tag.copy();
        old.remove("Still");
        var read = EquipmentShellBlockEntity.readShape(old);
        assertNull(read.shape());
        assertEquals("batch_still saved below shape fields 18 (no Still)", read.retired());
        var heater = tag.copy();
        heater.getCompound("Still").putString("Heater", "steam");
        read = EquipmentShellBlockEntity.readShape(heater);
        assertEquals(still.withStill(still.still().withHeater(BatchStillOptions.Heater.SOLID)), read.shape());
        assertEquals(List.of("still heater steam -> solid"), read.repairs());
        var stages = tag.copy();
        stages.getCompound("Still").putInt("Stages", 12);
        read = EquipmentShellBlockEntity.readShape(stages);
        assertEquals(still.withStill(still.still().withStages(0)), read.shape());
        assertEquals(List.of("still stages 12 -> 0"), read.repairs());
        // Every other kind writes no still options.
        assertFalse(saved(EquipmentShape.unit(Kind.PUMP, .05, 1, Heading.EAST, 0)).contains("Still"));
    }

    /**
     * The material of construction (shape fields 13): saved by name, only when it is not carbon steel, so a carbon steel
     * shape's tags are those of before the field; a shape saved without it is carbon steel with no repair (so its cells are
     * not stale); a name this build does not have reads carbon steel and is named. Not part of the layout.
     */
    @Test
    void aMaterialReadsByNameAndAnUnknownOneIsRepairedToCarbonSteel() {
        var drum = EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2);
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, drum.material());
        assertFalse(saved(drum).contains("Material"));
        for (var material : com.wormzjl.icheme.science.integrity.Metallurgy.values()) {
            var shape = drum.withMaterial(material);
            var tag = saved(shape);
            assertEquals(material != com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, tag.contains("Material"), material.name());
            var read = EquipmentShellBlockEntity.readShape(tag);
            assertEquals(shape, read.shape(), material.name());
            assertTrue(read.repairs().isEmpty(), material + ": " + read.repairs());
            assertEquals(ShapeRasterizer.legacyStamp(drum), ShapeRasterizer.legacyStamp(shape), "the material is not part of the layout");
            assertEquals(ShapeRasterizer.layoutRevision(drum), ShapeRasterizer.layoutRevision(shape));
        }
        var stainless = saved(drum.withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.STAINLESS_STEEL));
        var old = stainless.copy();
        old.remove("Material");
        var read = EquipmentShellBlockEntity.readShape(old);
        assertEquals(drum, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        var empty = stainless.copy();
        empty.putString("Material", "");
        read = EquipmentShellBlockEntity.readShape(empty);
        assertEquals(drum, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        var unknown = stainless.copy();
        unknown.putString("Material", "TITANIUM");
        read = EquipmentShellBlockEntity.readShape(unknown);
        assertEquals(drum, read.shape());
        assertEquals(List.of("material TITANIUM -> CARBON_STEEL"), read.repairs());
    }

    /** A constructor's draft keeps its material across a save and a load, and builds it only on a structure that registers a fluid device. */
    @Test
    void aConstructorKeepsItsMaterialAcrossAReload() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        var design = fresh.withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY);
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, design);
        var repairs = new ArrayList<String>();
        var read = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertTrue(repairs.isEmpty(), repairs.toString());
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY, read.material());
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY, read.shape(net.minecraft.core.Direction.NORTH).material());
        var plain = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(plain, fresh);
        assertFalse(plain.contains("Material"));
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, EquipmentConstructorBlockEntity.readDesign(plain, fresh, repairs::add).material());
        tag.putString("Material", "TITANIUM");
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add).material());
        assertEquals(List.of("material TITANIUM -> CARBON_STEEL"), repairs);
    }

    /**
     * A desalter's operating pressure (shape fields 19, D0): saved only when set, so a desalter without keeps its tags of
     * before the field; absent reads none with no repair; out of range or on another kind it is dropped and named. Not part
     * of the layout.
     */
    @Test
    void aDesaltersOperatingPressureIsSavedOnlyWhenSet() {
        var desalter = EquipmentShape.unit(Kind.DESALTER, 4.5, 11, Heading.NORTH, 0);
        assertEquals(0, desalter.operatingPressure());
        assertFalse(saved(desalter).contains("OperatingPressure"));
        var set = desalter.withOperatingPressure(1.421e6);
        var tag = saved(set);
        assertEquals(1.421e6, tag.getDouble("OperatingPressure"));
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(set, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        assertEquals(ShapeRasterizer.legacyStamp(desalter), ShapeRasterizer.legacyStamp(set), "the operating pressure is not part of the layout");
        var old = tag.copy();
        old.remove("OperatingPressure");
        assertEquals(desalter, EquipmentShellBlockEntity.readShape(old).shape());
        // Out of range, or on another kind: dropped and named.
        var wrong = tag.copy();
        wrong.putDouble("OperatingPressure", 1e9);
        var repaired = EquipmentShellBlockEntity.readShape(wrong);
        assertEquals(desalter, repaired.shape());
        assertEquals(1, repaired.repairs().size(), repaired.repairs().toString());
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.drum(2, 6, Orientation.HORIZONTAL, Heading.EAST, 1).withOperatingPressure(1e6));
        assertThrows(IllegalArgumentException.class, () -> desalter.withOperatingPressure(5e4));
    }

    /**
     * The largest operating pressure is 20 MPa over the ambient (batch 2026-12-12-pressure-limit-20-mpa): a desalter saved at
     * 15 MPa reads back with no repair; one saved at 21 MPa is dropped and named.
     */
    @Test
    void aDesaltersOperatingPressureReadsUpTo20MegapascalsOverTheAmbient() {
        var desalter = EquipmentShape.unit(Kind.DESALTER, 4.5, 11, Heading.NORTH, 0);
        var high = desalter.withOperatingPressure(15e6);
        var read = EquipmentShellBlockEntity.readShape(saved(high));
        assertEquals(high, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        var over = saved(high);
        over.putDouble("OperatingPressure", 21e6);
        var repaired = EquipmentShellBlockEntity.readShape(over);
        assertEquals(desalter, repaired.shape());
        assertEquals(List.of("operating pressure 2.1E7 Pa on a desalter -> none"), repaired.repairs());
        assertThrows(IllegalArgumentException.class, () -> desalter.withOperatingPressure(21e6));
    }

    /**
     * A drum's demister (shape fields 14): saved only when it has one, so a drum without keeps its tags of before the
     * field; absent reads none with no repair; one saved on a structure that is no drum is dropped and named. Not part of
     * the layout; only a drum carries it.
     */
    @Test
    void aDemisterIsSavedOnlyWhenADrumHasOne() {
        for (var orientation : Orientation.values()) {
            var drum = EquipmentShape.drum(2, 6, orientation, Heading.NORTH, EquipmentShape.defaultSupport(2, orientation));
            assertFalse(drum.demister());
            assertFalse(saved(drum).contains("Demister"));
            var padded = drum.withDemister(true);
            var tag = saved(padded);
            assertTrue(tag.getBoolean("Demister"));
            var read = EquipmentShellBlockEntity.readShape(tag);
            assertEquals(padded, read.shape());
            assertTrue(read.repairs().isEmpty(), read.repairs().toString());
            assertTrue(padded.fluidGeometry().demister());
            assertEquals(drum.fluidGeometry().withDemister(true), padded.fluidGeometry());
            assertEquals(ShapeRasterizer.legacyStamp(drum), ShapeRasterizer.legacyStamp(padded), "the demister is not part of the layout");
            assertEquals(ShapeRasterizer.layoutRevision(drum), ShapeRasterizer.layoutRevision(padded));
            assertEquals(ShapeRasterizer.layout(drum).shell(), ShapeRasterizer.layout(padded).shell());
            var old = tag.copy();
            old.remove("Demister");
            assertEquals(drum, EquipmentShellBlockEntity.readShape(old).shape());
        }
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, Heading.EAST, 3).withDemister(true));
        var pump = saved(EquipmentShape.unit(Kind.PUMP, .05, 1, Heading.EAST, 0));
        pump.putBoolean("Demister", true);
        var read = EquipmentShellBlockEntity.readShape(pump);
        assertFalse(read.shape().demister());
        assertEquals(List.of("demister on a pump -> none"), read.repairs());
    }

    /**
     * A kettle's service (shape fields 20, steam generation batch, WP5): saved by name only off its default, read with no
     * repair; part of the layout (boiler revision M: a steam generator's lines carry its valves; chosen at build time, as a
     * shell boiler's heater is); absent reads a reboiler; on a structure that is no kettle, or a name this build does not
     * have, it reads a reboiler, a named repair.
     */
    @Test
    void aKettlesServiceIsSavedByNameAndIsPartOfTheLayout() {
        double size = UnitDesign.of(Kind.KETTLE).minSize();int length = UnitDesign.of(Kind.KETTLE).defaultLength(size);
        var reboiler = EquipmentShape.designed(Kind.KETTLE, size, length, Heading.EAST, ProcessUnit.defaultSupport(Kind.KETTLE, size, length), ProcessUnit.Bank.ONE, 0);
        assertEquals(EquipmentShape.Service.REBOILER, reboiler.service());
        assertFalse(saved(reboiler).contains("Service"), "a reboiler keeps the image it had before the field");
        var steam = reboiler.withService(EquipmentShape.Service.STEAM_GENERATOR);
        assertTrue(steam.steamService());
        var tag = saved(steam);
        assertEquals("STEAM_GENERATOR", tag.getString("Service"));
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(steam, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        // Boiler revision M (batch 2026-12-09-boiler-revision): the steam generator's valves make the service part of the layout.
        assertNotEquals(ShapeRasterizer.legacyStamp(reboiler), ShapeRasterizer.legacyStamp(steam), "the service is part of the layout");
        assertEquals(ShapeRasterizer.layoutRevision(reboiler), ShapeRasterizer.layoutRevision(steam));
        assertEquals(reboiler.nozzles().stream().map(EquipmentShape.Nozzle::role).toList(), steam.nozzles().stream().map(EquipmentShape.Nozzle::role).toList(), "steam service adds no nozzle");
        var old = tag.copy();old.remove("Service");
        assertEquals(reboiler, EquipmentShellBlockEntity.readShape(old).shape());
        var unknown = tag.copy();unknown.putString("Service", "NO_SUCH_SERVICE");
        var repaired = EquipmentShellBlockEntity.readShape(unknown);
        assertEquals(reboiler, repaired.shape());
        assertEquals(List.of("service NO_SUCH_SERVICE on a kettle -> reboiler"), repaired.repairs());
        var drum = saved(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2));drum.putString("Service", "STEAM_GENERATOR");
        var onDrum = EquipmentShellBlockEntity.readShape(drum);
        assertEquals(EquipmentShape.Service.REBOILER, onDrum.shape().service());
        assertEquals(List.of("service STEAM_GENERATOR on a drum -> reboiler"), onDrum.repairs());
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, Heading.EAST, 3).withService(EquipmentShape.Service.STEAM_GENERATOR));
    }

    /**
     * A shell boiler's heater (shape fields 20, steam generation batch, WP4): saved by name only off the solid grate, read with
     * no repair; part of the layout (the burner adds its FUEL nozzle under the front, a fired heater its stack); absent reads
     * the grate; on a structure that is no shell boiler, or a name this build does not have, it reads the grate, a named repair.
     */
    @Test
    void aShellBoilersHeaterIsSavedByNameAndShapesItsLayout() {
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        double size = design.startSize();int length = design.defaultLength(size);
        var solid = EquipmentShape.unit(Kind.SHELL_BOILER, size, length, Heading.EAST, 0);
        assertEquals(EquipmentShape.BoilerHeater.SOLID, solid.boilerHeater());
        assertFalse(saved(solid).contains("BoilerHeater"), "the solid grate is the default: no key");
        var fuel = solid.withBoilerHeater(EquipmentShape.BoilerHeater.FUEL);
        var tag = saved(fuel);
        assertEquals("FUEL", tag.getString("BoilerHeater"));
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(fuel, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        var roles = fuel.nozzles().stream().map(EquipmentShape.Nozzle::role).toList();
        assertEquals(List.of(EquipmentShape.Role.FEEDWATER, EquipmentShape.Role.VAPOUR_OUTLET, EquipmentShape.Role.DRAIN, EquipmentShape.Role.FUEL), roles,
                "the boiler unit's nozzles in order: BULK 0, VAPOUR 0, LIQUID 0, BULK 1");
        assertEquals(List.of(EquipmentShape.Role.FEEDWATER, EquipmentShape.Role.VAPOUR_OUTLET, EquipmentShape.Role.DRAIN), solid.nozzles().stream().map(EquipmentShape.Nozzle::role).toList(),
                "no solids pair: the grate takes items from its slot");
        var electric = solid.withBoilerHeater(EquipmentShape.BoilerHeater.ELECTRIC);
        assertNotEquals(ShapeRasterizer.layout(solid).shell(), ShapeRasterizer.layout(electric).shell(), "the electric boiler has no stack");
        var old = tag.copy();old.remove("BoilerHeater");
        assertEquals(solid, EquipmentShellBlockEntity.readShape(old).shape());
        var unknown = tag.copy();unknown.putString("BoilerHeater", "NO_SUCH_HEATER");
        var repaired = EquipmentShellBlockEntity.readShape(unknown);
        assertEquals(solid, repaired.shape());
        assertEquals(List.of("boiler heater NO_SUCH_HEATER on a shell_boiler -> solid"), repaired.repairs());
        var drum = saved(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2));drum.putString("BoilerHeater", "ELECTRIC");
        var onDrum = EquipmentShellBlockEntity.readShape(drum);
        assertEquals(EquipmentShape.BoilerHeater.SOLID, onDrum.shape().boilerHeater());
        assertEquals(List.of("boiler heater ELECTRIC on a drum -> solid"), onDrum.repairs());
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));
    }

    /**
     * A trickle bed's stated zones, thermowells and quench mask (shape fields 21, batch 2026-12-12-reactor-shape-fields, W1.2):
     * saved by name only when stated and read back with no repair; absent reads the computed beds, three thermowells a bed and
     * every distributor injecting; a damaged, out-of-range or misplaced one is dropped, a named repair, the rest kept.
     */
    @Test
    void aTrickleBedsStatedFieldsRoundTripAndRepairByName() {
        var stated = statedReactor();
        var plain = EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, 3, 3, Heading.NORTH, stated.support());
        var bare = saved(plain);
        for (var key : List.of("ZoneHeights", "Thermowells", "QuenchMask")) assertFalse(bare.contains(key), key + " is written only when stated");
        var tag = saved(stated);
        assertEquals(3, tag.getList("ZoneHeights", net.minecraft.nbt.Tag.TAG_DOUBLE).size());
        assertEquals(7, tag.getList("Thermowells", net.minecraft.nbt.Tag.TAG_DOUBLE).size());
        assertEquals(0b110, tag.getInt("QuenchMask"));
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(stated, read.shape());
        assertTrue(read.repairs().isEmpty(), read.repairs().toString());
        var old = tag.copy();old.remove("ZoneHeights");old.remove("Thermowells");old.remove("QuenchMask");
        var absent = EquipmentShellBlockEntity.readShape(old);
        assertEquals(plain, absent.shape());
        assertTrue(absent.repairs().isEmpty());
        // A zone over 7 m: the zones are dropped; the mask and the thermowells, inside the computed beds' 16.6 m, stay.
        var tall = tag.copy();var zones = new net.minecraft.nbt.ListTag();
        for (double h : List.of(3.5, 7.5, 6.0)) zones.add(net.minecraft.nbt.DoubleTag.valueOf(h));
        tall.put("ZoneHeights", zones);
        var repaired = EquipmentShellBlockEntity.readShape(tall);
        assertEquals(plain.withQuench(0b110).withThermowells(stated.thermowells()), repaired.shape());
        assertEquals(List.of("zone heights [3.5, 7.5, 6.0] on a trickle_bed_reactor -> computed"), repaired.repairs());
        var damaged = tag.copy();damaged.putString("Thermowells", "1, 2");
        var unwelled = EquipmentShellBlockEntity.readShape(damaged);
        assertEquals(stated.withThermowells(List.of()), unwelled.shape());
        assertEquals(List.of("thermowells damaged on a trickle_bed_reactor -> three a bed"), unwelled.repairs());
        var mask = tag.copy();mask.putInt("QuenchMask", 0b010);
        var masked = EquipmentShellBlockEntity.readShape(mask);
        assertEquals(EquipmentShape.ALL_QUENCH, masked.shape().quenchMask());
        assertEquals(List.of("quench mask 2 on a trickle_bed_reactor -> every distributor"), masked.repairs());
        var drum = saved(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2));
        drum.put("ZoneHeights", tag.get("ZoneHeights").copy());drum.putInt("QuenchMask", 0);drum.put("Thermowells", tag.get("Thermowells").copy());
        var onDrum = EquipmentShellBlockEntity.readShape(drum);
        assertEquals(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 2), onDrum.shape());
        assertEquals(List.of("zone heights [3.5, 4.5, 6.0] on a drum -> computed", "quench mask 0 on a drum -> every distributor",
                "thermowells [1.0, 3.0, 5.5, 8.0, 10.5, 13.0, 15.5] on a drum -> three a bed"), onDrum.repairs());
    }

    /**
     * A saved reactor whose skirt is under its zones' least support (the main thread, 2026-12-12): the 1 m reactor of four
     * 0.5 m zones saved on 3 m loads on 5 m, its zones, mask and thermowells kept, with one repair line; nothing else changes.
     */
    @Test
    void aSavedReactorsSkirtRisesToItsZonesLeastSupport() {
        var kind = Kind.TRICKLE_BED_REACTOR;
        var zones = List.of(.5, .5, .5, .5);
        var wells = List.of(.5, 1.5, 2.5);
        var raised = EquipmentShape.unit(kind, 1, 4, Heading.NORTH, 5).withZones(zones).withQuench(0b101).withThermowells(wells);
        assertEquals(5, ProcessUnit.minSupport(kind, 1, 4, zones, 0b101));
        var tag = saved(raised);
        tag.putInt("Support", 3);
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(raised, read.shape());
        assertEquals(List.of("support 3 -> 5 (its zones' least)"), read.repairs());
    }

    /**
     * A saved trickle bed whose stated zones allow a lower skirt than its computed beds keeps that skirt: four 7 m zones in a
     * 0.4 m pilot stand on 3 m, where its computed four beds need 5 m; a lower skirt still rises to the zones' least.
     */
    @Test
    void aSavedReactorKeepsTheLowerSkirtItsZonesAllow() {
        var kind = Kind.TRICKLE_BED_REACTOR;
        var tall = List.of(7., 7., 7., 7.);
        int computed = ProcessUnit.minSupport(kind, .4, 4), least = ProcessUnit.minSupport(kind, .4, 4, tall, EquipmentShape.ALL_QUENCH);
        assertEquals(List.of(5, 3), List.of(computed, least));
        var low = EquipmentShape.unit(kind, .4, 4, Heading.NORTH, computed).withStated(least, tall, EquipmentShape.ALL_QUENCH).withThermowells(List.of(1., 20.));
        var read = EquipmentShellBlockEntity.readShape(saved(low));
        assertEquals(List.of(), read.repairs());
        assertEquals(low, read.shape());
        var tag = saved(low);
        tag.putInt("Support", 2);
        read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(low, read.shape());
        assertEquals(List.of("support 2 -> 3 (its zones' least)"), read.repairs());
        // Zones it refuses are dropped, and the skirt read on the computed beds' least says it rose.
        tag = saved(low);
        var refused = new net.minecraft.nbt.ListTag();
        for (double h : List.of(9., 7., 7., 7.)) refused.add(net.minecraft.nbt.DoubleTag.valueOf(h));
        tag.put("ZoneHeights", refused);
        read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(computed, read.shape().support());
        assertTrue(read.repairs().contains("support 3 -> 5"), read.repairs().toString());
    }

    /** A constructor's draft keeps its demister across a save and a load and a form switch, and builds it only on a drum. */
    @Test
    void aConstructorKeepsItsDemisterAcrossAReload() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        assertFalse(fresh.demister());
        var design = fresh.withDemister(true);
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, design);
        assertTrue(tag.getBoolean("Demister"));
        var repairs = new ArrayList<String>();
        var read = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertTrue(repairs.isEmpty(), repairs.toString());
        assertEquals(design, read);
        assertTrue(read.shape(net.minecraft.core.Direction.NORTH).demister());
        var plain = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(plain, fresh);
        assertFalse(plain.contains("Demister"));
        assertFalse(EquipmentConstructorBlockEntity.readDesign(plain, fresh, repairs::add).demister());
        assertTrue(repairs.isEmpty(), repairs.toString());
        // A form that builds no drum keeps the choice and builds without.
        var column = new EquipmentConstructorBlockEntity.Design(design.diameter(), design.tangentLength(), VesselPlacement.Form.COLUMN,
                Math.max(design.support(), EquipmentShape.minimumSkirt(design.diameter())), design.placement(), design.trays(), design.connections(), design.paint(), design.bank(), design.boot(), 0, null, List.of(),
                design.towerBank(), design.name(), design.duty(), design.exchangerType(), design.still(), design.material(), true);
        assertTrue(column.demister());
        assertFalse(column.shape(net.minecraft.core.Direction.NORTH).demister());
    }

    /**
     * A shell boiler's heater rides on the draft's still heater (no payload field of its own): a fuel or electric draft
     * survives a save and a load and builds that boiler heater, a landed boiler gives its heater back to the draft, and a
     * still heater on any other form builds a solid (no) boiler heater.
     */
    @Test
    void aConstructorKeepsItsBoilerHeaterAcrossAReload() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        for (var heater : EquipmentShape.BoilerHeater.values()) {
            var boiler = fresh.landed(new SentDesign("H-101", "", 1,
                    EquipmentShape.unit(Kind.SHELL_BOILER, 1.6, 4, Heading.NORTH, 0).withBoilerHeater(heater), null));
            assertEquals(VesselPlacement.Form.SHELL_BOILER, boiler.form());
            assertEquals(heater.still(), boiler.still().heater());
            var tag = new CompoundTag();
            EquipmentConstructorBlockEntity.writeDesign(tag, boiler);
            var repairs = new ArrayList<String>();
            var read = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
            assertTrue(repairs.isEmpty(), repairs.toString());
            assertEquals(boiler, read);
            assertEquals(heater, read.shape(net.minecraft.core.Direction.NORTH).boilerHeater());
            assertEquals(heater, EquipmentShape.BoilerHeater.of(heater.still()));
        }
        var liquid = fresh.withStill(fresh.still().withHeater(com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.LIQUID));
        assertEquals(EquipmentShape.BoilerHeater.SOLID, liquid.shape(net.minecraft.core.Direction.NORTH).boilerHeater());
    }

    @Test
    void obsoleteSingleValveLayoutsAreRefused() {
        var shape = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, Heading.EAST, 3);
        var draft = EquipmentConstructorBlockEntity.Design.DEFAULT.landed(new SentDesign(
                "E-101", "", 1, shape, null));
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, draft);
        tag.putString("ExchangerBypass", "SHELL");
        assertThrows(IllegalArgumentException.class, () -> EquipmentConstructorBlockEntity.readDesign(tag, draft, ignored -> {}));
        var built = saved(shape);
        built.putString("ExchangerBypass", "SHELL");
        assertThrows(IllegalArgumentException.class, () -> EquipmentShellBlockEntity.readShape(built));
        built.remove("ExchangerBypass");
        assertEquals("exchanger saved below shape fields 18 (no ExchangerBypass)", EquipmentShellBlockEntity.readShape(built).retired());
    }

    private static CompoundTag saved(EquipmentShape shape) {
        var tag = new CompoundTag();EquipmentShellBlockEntity.writeShape(tag, shape);return tag;
    }

    @Test
    void everyKindRoundTripsThroughItsSavedFieldsWithNoRepair() {
        for (var shape : everyKind()) {
            var read = EquipmentShellBlockEntity.readShape(saved(shape));
            assertEquals(shape, read.shape(), shape.kind().toString());
            assertTrue(read.repairs().isEmpty(), shape.kind() + ": " + read.repairs());
        }
    }

    /**
     * Member counts (S3b, shape fields 6): a design saved without them is below shape fields 18 and retired; a count out of
     * range reads 1 and is named, the kinds and the other counts kept.
     */
    @Test
    void memberCountsAreRequiredAndAreRepairedOneAtATime() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null && s.trays().components().units().condenser() > 1).findFirst().orElseThrow();
        var tag = saved(built);
        var components = tag.getCompound("Components");
        assertEquals(2, components.getInt("CondenserUnits"));
        var older = tag.copy();
        for (var key : List.of("CondenserUnits", "KettleUnits", "CoolerUnits")) older.getCompound("Components").remove(key);
        var read = EquipmentShellBlockEntity.readShape(older);
        assertEquals("column saved below shape fields 18 (no Components.CondenserUnits)", read.retired());
        var wrong = tag.copy();
        wrong.getCompound("Components").putInt("CondenserUnits", ColumnComponents.MAX_UNITS + 1);
        wrong.getCompound("Components").putIntArray("CoolerUnits", new int[]{0});
        read = EquipmentShellBlockEntity.readShape(wrong);
        assertEquals(List.of("condenser units 7 -> 1", "pumparound cooler 1 units 0 -> 1"), read.repairs());
        assertEquals(new ColumnComponents.Units(1, 3, List.of(1)), read.shape().trays().components().units(), "the kettle's count kept");
        assertEquals(built.trays().components().condenser(), read.shape().trays().components().condenser());
    }

    /** The water trim's count (shape fields 7): a design saved without it is retired; a count out of range reads 1 and is named. */
    @Test
    void theTrimCountIsRequiredAndIsRepaired() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null
                && s.trays().components().condenser() == ColumnComponents.Condenser.AIR_THEN_WATER).findFirst().orElseThrow();
        var tag = saved(built);
        assertEquals(3, tag.getCompound("Components").getInt("TrimUnits"));
        assertEquals("AIR_THEN_WATER", tag.getCompound("Components").getString("Condenser"), "saved by name");
        var older = tag.copy();
        older.getCompound("Components").remove("TrimUnits");
        var read = EquipmentShellBlockEntity.readShape(older);
        assertEquals("column saved below shape fields 18 (no Components.TrimUnits)", read.retired());
        var wrong = tag.copy();
        wrong.getCompound("Components").putInt("TrimUnits", 0);
        read = EquipmentShellBlockEntity.readShape(wrong);
        assertEquals(List.of("trim units 0 -> 1"), read.repairs());
        assertEquals(new ColumnComponents.Units(2, 1, List.of(1), 1), read.shape().trays().components().units(), "the other counts kept");
    }

    /**
     * A pumparound's cooler kind (shape fields 20, WP6): saved by name only where a pumparound has a kettle, so an exchanger
     * design keeps the image it had before the field; a design saved without it reads every pumparound an exchanger with no
     * repair; a name this build does not have reads an exchanger and is named.
     */
    @Test
    void aPumparoundsCoolerKindReadsByNameAndAnUnknownOneIsAnExchanger() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null && s.trays().components().anyKettleCooler()).findFirst().orElseThrow();
        var tag = saved(built);
        var kinds = tag.getCompound("Components").getList("CoolerKinds", net.minecraft.nbt.Tag.TAG_STRING);
        assertEquals(1, kinds.size());
        assertEquals("KETTLE", kinds.getString(0), "saved by name");
        assertFalse(saved(everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null && !s.trays().components().anyKettleCooler()).findFirst().orElseThrow())
                .getCompound("Components").contains("CoolerKinds"), "an exchanger design writes no field");
        var older = tag.copy();
        older.getCompound("Components").remove("CoolerKinds");
        var read = EquipmentShellBlockEntity.readShape(older);
        assertEquals(List.of(), read.repairs());
        assertEquals(ColumnComponents.CoolerKind.EXCHANGER, read.shape().trays().components().coolerKind(0), "a design saved before it: an exchanger");
        var unknown = tag.copy();
        var names = new net.minecraft.nbt.ListTag();names.add(net.minecraft.nbt.StringTag.valueOf("AIR_FIN"));
        unknown.getCompound("Components").put("CoolerKinds", names);
        read = EquipmentShellBlockEntity.readShape(unknown);
        assertEquals(List.of("pumparound 1 cooler kind AIR_FIN -> EXCHANGER"), read.repairs());
        assertEquals(ColumnComponents.CoolerKind.EXCHANGER, read.shape().trays().components().coolerKind(0));
    }

    /**
     * A column's service (shape fields 22): saved by name only where it is not hydrocarbon, so a design keeps the image it had
     * before the field and one saved without it reads hydrocarbon with no repair; a name this build does not have reads
     * hydrocarbon and is named. The operating point's request is solved with the service's chemistry.
     */
    @Test
    void aColumnsServiceReadsByNameAndAnUnknownOneIsHydrocarbon() {
        var built = amineColumn();
        assertEquals(ColumnService.AMINE, built.trays().components().service());
        var tag = saved(built);
        assertEquals("AMINE", tag.getCompound("Components").getString("Service"), "saved by name");
        var same = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(built, same.shape());
        assertEquals(List.of(), same.repairs());
        assertEquals("Monoethanolamine", com.wormzjl.icheme.science.plant.column.AqueousService.amineOf(same.shape().trays().operating().input(same.shape().trays(), 3)));
        assertFalse(saved(everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null && s.trays().components().service() == ColumnService.HYDROCARBON).findFirst().orElseThrow())
                .getCompound("Components").contains("Service"), "a hydrocarbon design writes no field");
        var older = tag.copy();
        older.getCompound("Components").remove("Service");
        var read = EquipmentShellBlockEntity.readShape(older);
        assertEquals(List.of(), read.repairs());
        assertEquals(ColumnService.HYDROCARBON, read.shape().trays().components().service(), "a design saved before it: hydrocarbon");
        var unknown = tag.copy();
        unknown.getCompound("Components").putString("Service", "BRINE");
        read = EquipmentShellBlockEntity.readShape(unknown);
        assertEquals(List.of("column service BRINE -> HYDROCARBON"), read.repairs());
        assertEquals(ColumnService.HYDROCARBON, read.shape().trays().components().service());
        assertNotNull(read.shape().trays().operating(), "the rest of the design is kept");
    }

    /**
     * What holds a vacuum top (shape fields 12): saved by name only where it is not the ejector, so a design saved before it reads
     * the ejector; a name this build does not have never makes the reader throw.
     */
    @Test
    void theVacuumReadsTheEjectorWhenAbsent() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null
                && s.trays().components().vacuum() == ColumnComponents.Vacuum.LIQUID_RING).findFirst().orElseThrow();
        var tag = saved(built);
        assertEquals("LIQUID_RING", tag.getCompound("Components").getString("Vacuum"), "saved by name");
        assertTrue(built.trays().components().vacuumPump());
        var older = tag.copy();
        older.getCompound("Components").remove("Vacuum");
        var read = EquipmentShellBlockEntity.readShape(older);
        assertEquals(List.of(), read.repairs());
        assertEquals(ColumnComponents.Vacuum.EJECTOR, read.shape().trays().components().vacuum(), "a design saved before it: the ejector");
        assertFalse(saved(read.shape()).getCompound("Components").contains("Vacuum"), "the ejector writes no field");
        var unknown = tag.copy();
        unknown.getCompound("Components").putString("Vacuum", "ION_PUMP");
        assertNotNull(EquipmentShellBlockEntity.readShape(unknown).shape());
    }

    @Test
    void aKindThisBuildNoLongerHasIsRetired() {
        var tag = saved(everyKind().getFirst());tag.putString("Kind", "pressure_cooker");
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertNull(read.shape());assertEquals("pressure_cooker", read.retired());
    }

    @Test
    void outOfRangeSizesAreClampedAndSnappedAndEachRepairIsNamed() {
        var tag = saved(EquipmentShape.drum(2, 4, Orientation.VERTICAL, Heading.NORTH, 0));
        tag.putDouble("Diameter", 2.3);tag.putDouble("TangentLength", 70);tag.putString("Front", "up");
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(2.5, read.shape().diameter());assertEquals(EquipmentShape.MAX_TANGENT_LENGTH, read.shape().tangentLength());assertEquals(Heading.NORTH, read.shape().front());
        assertTrue(read.repairs().containsAll(List.of("front up -> north", "diameter 2.3 -> 2.5", "length 70.0 -> 64.0")), read.repairs().toString());
        // A unit's size snaps to its own grid and range.
        var cyclone = EquipmentShape.unit(Kind.CYCLONE, 2.0, 1, Heading.NORTH, 8);var unit = saved(cyclone);
        unit.putDouble("Diameter", UnitDesign.of(Kind.CYCLONE).maxSize() * 3);
        var big = EquipmentShellBlockEntity.readShape(unit).shape();
        assertEquals(UnitDesign.of(Kind.CYCLONE).maxSize(), big.diameter(), 1e-9);
    }

    /**
     * A shape below shape fields 18 (decision D1): a shell tag without a field its kind's writer always writes is retired,
     * its saved kind named with the field, and its structure is removed whole; a draft without one proposes the default
     * design, a named repair. The optional fields (a material, a demister, a column's turns, operating point or components,
     * a vacuum pump) stay optional.
     */
    @Test
    void aShapeOrADraftBelowShapeFields18IsRetiredOrReset() {
        int checked = 0;
        for (var shape : everyKind()) {
            var tag = saved(shape);
            assertNull(EquipmentShellBlockEntity.belowShapeFields(tag), shape.toString());
            for (var key : tag.getAllKeys()) {
                var less = tag.copy();less.remove(key);
                var below = EquipmentShellBlockEntity.belowShapeFields(less);
                if (List.of("Material", "Demister", "Components", "Turns", "Operating", "OperatingPressure", "Service", "BoilerHeater", "ZoneHeights", "Thermowells", "QuenchMask", "Name").contains(key)) {
                    assertNull(below, key + " is optional: " + shape);
                    continue;
                }
                assertEquals(key, below, shape.toString());
                var read = EquipmentShellBlockEntity.readShape(less);
                assertNull(read.shape(), key);
                assertEquals(less.getString("Kind") + " saved below shape fields 18 (no " + key + ")", read.retired());
                checked++;
            }
        }
        assertTrue(checked > 200, "required fields checked: " + checked);
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        var draft = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(draft, fresh.withMaterial(Metallurgy.STAINLESS_STEEL));
        for (var key : List.of("ExchangerBypass", "Offsets", "TowerBank")) {
            var less = draft.copy();less.remove(key);
            var repairs = new ArrayList<String>();
            assertEquals(fresh, EquipmentConstructorBlockEntity.readDesign(less, fresh, repairs::add), key);
            assertEquals(List.of("draft saved below shape fields 18 (no " + key + ") -> the default design"), repairs);
        }
    }

    /**
     * A machine's design point (shape fields 8) reads by name; one this build cannot read (an unknown drive or steam
     * class, a value out of its ranges) is dropped and named, and the machine takes its size's. A machine saved without
     * the field is below shape fields 18 and retired.
     */
    @Test
    void aMachinesDesignPointReadsByNameAndAnUnreadableOneTakesItsSizes() {
        var motor = EquipmentShape.unit(Kind.MOTOR, .75, 1, Heading.NORTH, 0).withDuty(MachineDuty.motor(250, 2, MachineDuty.Drive.VARIABLE));
        var tag = saved(motor);
        assertEquals("VARIABLE", tag.getCompound("Duty").getString("Drive"), "drives saved by name");
        tag.getCompound("Duty").putString("Drive", "hydraulic");
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(motor.withDuty(UnitDesign.of(Kind.MOTOR).duty(250, 1)), read.shape());
        assertEquals(1, read.repairs().size(), read.repairs().toString());
        assertTrue(read.repairs().getFirst().startsWith("duty (no drive hydraulic) -> its size's"), read.repairs().toString());
        var pump = saved(EquipmentShape.unit(Kind.PUMP, .25, 1, Heading.NORTH, 0).withDuty(MachineDuty.pump(400, 80, 4)));
        pump.getCompound("Duty").putDouble("Head", 5000);
        var repaired = EquipmentShellBlockEntity.readShape(pump);
        assertFalse(repaired.repairs().isEmpty());
        assertEquals(UnitDesign.of(Kind.PUMP).duty(repaired.shape().diameter(), 1), repaired.shape().duty());
        // Without the field: below shape fields 18.
        var old = saved(EquipmentShape.unit(Kind.PUMP, .25, 1, Heading.NORTH, 0).withDuty(MachineDuty.pump(400, 80, 4)));
        old.remove("Duty");
        assertEquals("pump saved below shape fields 18 (no Duty)", EquipmentShellBlockEntity.readShape(old).retired());
        // The retired condensing turbine kind has no alias.
        var turbine = saved(EquipmentShape.unit(Kind.STEAM_TURBINE, 1, 1, Heading.SOUTH, 0));
        turbine.putString("Kind", "condensing_turbine");
        assertEquals("condensing_turbine", EquipmentShellBlockEntity.readShape(turbine).retired());
    }

    /**
     * The 65 and 80 mm discharges (batch 2026-12-04-test-world-pump-control, owner P2). A pump saved at 0.1 m with a rated flow
     * of 21.2 to 54.3 m³/h, which the 0.05 m grid sized to 0.1 m, keeps its design point and reads at the bore that design point
     * gives now: 31.5 m³/h at 65 mm, 50 at 80 mm. The read names the change, so the placed cells are stale and the structure is
     * rebuilt (EquipmentRefresh.placedRevision). A pump saved at 0.065 or 0.08 m, and one at 0.1 m whose flow still needs it,
     * reads as saved with no repair.
     */
    @Test
    void aPumpSavedAtTheOldGridReadsAtItsDesignPointsBoreAndIsRefreshed() throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        record Case(double saved, double flow, double read) {}
        for (var c : List.of(new Case(.1, 31.5, .065), new Case(.1, 50, .08), new Case(.1, 63, .1), new Case(.15, 120, .125), new Case(.125, 132, .125), new Case(.065, 35.8, .065), new Case(.08, 54, .08))) {
            var tag = TagParser.parseTag("{Diameter:" + c.saved() + "d,Duty:{BaseSpeed:0.0d,Drive:\"FIXED\",Exhaust:0.0d,Flow:" + c.flow()
                    + "d,Head:100.0d,Poles:2,PolytropicHead:0.0d,Power:0.0d},Front:\"north\",Kind:\"pump\",Orientation:\"horizontal\",Outlet:0,Support:0,TangentLength:1.0d}");
            var read = EquipmentShellBlockEntity.readShape(tag);
            assertEquals(c.read(), read.shape().diameter(), 0, c.toString());
            assertEquals(c.flow(), read.shape().duty().flow(), 0, c + ": the design point is kept");
            assertEquals(100, read.shape().duty().head(), 0, c.toString());
            if (c.read() == c.saved()) assertEquals(List.of(), read.repairs(), c.toString());
            else {
                assertEquals(List.of("sizes " + c.saved() + " x 1.0 -> " + c.read() + " x 1.0 (its design point's)"), read.repairs(), c.toString());
                assertEquals(EquipmentRefresh.STALE, EquipmentRefresh.placedRevision(read.shape(), true, ShapeRasterizer.layoutRevision(read.shape())), c + ": its cells are stale");
            }
        }
    }

    /** Any saved value: the reader gives a valid shape or a retired kind, and never throws. */
    @Test
    void anySavedValueReadsToAValidShapeOrARetiredKind() {
        var random = new Random(20261026);
        var kinds = new ArrayList<String>();for (var kind : Kind.values()) kinds.add(kind.name().toLowerCase(Locale.ROOT));kinds.add("retired_unit");
        var headings = List.of("north", "east", "south", "west", "up", "");
        int retired = 0, repaired = 0;
        for (int i = 0; i < 3000; i++) {
            double diameter = random.nextInt(20) == 0 ? Double.NaN : -5 + 35 * random.nextDouble(), length = -5 + 105 * random.nextDouble();
            int[] garbage = random.ints(random.nextInt(8), -3, 40).toArray();
            var saved = new ShapeRepair.Saved(kinds.get(random.nextInt(kinds.size())), headings.get(random.nextInt(headings.size())), random.nextBoolean() ? "horizontal" : "sideways",
                    diameter, length, random.nextInt(45) - 5, random.nextBoolean() ? ColumnTrays.simple(5 + random.nextInt(40), 2).encode() : garbage,
                    random.nextBoolean() ? null : garbage, random.nextBoolean(), random.nextInt(8) - 2, random.nextBoolean() ? null : garbage,
                    null, List.of(), null, null);
            var read = assertDoesNotThrow(() -> ShapeRepair.read(saved), saved.toString());
            if (read.retired() != null) {
                retired++;assertEquals("retired_unit", read.retired());continue;
            }
            assertNotNull(read.shape());if (!read.repairs().isEmpty()) repaired++;
            if (i % 100 == 0) assertNotEquals(0, ShapeRasterizer.legacyStamp(read.shape()), "the repaired shape is drawn: " + read.shape());
        }
        assertTrue(retired > 0 && repaired > 1000, "retired " + retired + ", repaired " + repaired);
    }

    /** A column's components are read by name; one this build cannot read is dropped and named, the column kept (batch 2026-10-26-multi-machine-framework). */
    @Test
    void aColumnsComponentsReadByNameAndAnUnknownKindIsRepairedAway() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().components() != null).findFirst().orElseThrow();
        var tag = saved(built);
        assertEquals("EXCHANGER", tag.getCompound("Components").getString("Condenser"), "kinds saved by name");
        tag.getCompound("Components").putString("RefluxPump", "jet_pump");
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(built.trays().withComponents(null), read.shape().trays());
        assertEquals(1, read.repairs().size(), read.repairs().toString());
        assertTrue(read.repairs().getFirst().startsWith("components (reflux pump: unknown kind jet_pump)"), read.repairs().toString());
        // A field that is not a compound is named too.
        var broken = saved(built);broken.putInt("Components", 7);
        assertFalse(EquipmentShellBlockEntity.readShape(broken).repairs().isEmpty());
    }

    /**
     * A column's turned nozzles are read by role name (finding F3); a turn this build cannot read is dropped and named,
     * and that nozzle takes its side by itself; the other turns and the column are kept.
     */
    @Test
    void aColumnsTurnsReadByNameAndAnUnreadableTurnIsDropped() {
        var built = everyKind().stream().filter(s -> s.trays() != null && !s.trays().turns().isEmpty()).findFirst().orElseThrow();
        var tag = saved(built);
        assertEquals("STEAM", tag.getList("Turns", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getString("Role"), "roles saved by name");
        tag.getList("Turns", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).putString("Role", "sidecar");
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(built.trays().withTurns(TURNS.subList(1, 2)), read.shape().trays());
        assertEquals(1, read.repairs().size(), read.repairs().toString());
        assertTrue(read.repairs().getFirst().startsWith("turn sidecar 1 (no role sidecar) -> automatic"), read.repairs().toString());
        // A side out of range, a nozzle turned twice and a field that is not a list are named too.
        var twice = saved(built);
        var list = twice.getList("Turns", net.minecraft.nbt.Tag.TAG_COMPOUND);
        list.getCompound(0).putInt("Side", 4);list.add(list.getCompound(1).copy());
        var repairs = EquipmentShellBlockEntity.readShape(twice).repairs();
        assertEquals(2, repairs.size(), repairs.toString());
        var broken = saved(built);broken.putInt("Turns", 7);
        assertEquals(built.trays().withTurns(List.of()), EquipmentShellBlockEntity.readShape(broken).shape().trays());
        assertEquals(1, EquipmentShellBlockEntity.readShape(broken).repairs().size());
    }

    /**
     * A column's operating point (batch 2026-10-28-column-operation) reads by name; one this build cannot read (an unknown
     * pumparound split, a missing value, a field that is not a compound) is dropped and named, the column and its
     * components kept: such a column cannot run, as a column built before the field.
     */
    @Test
    void aColumnsOperatingPointReadsByNameAndAnUnreadableOneIsRepairedAway() {
        var built = everyKind().stream().filter(s -> s.trays() != null && s.trays().operating() != null).findFirst().orElseThrow();
        var tag = saved(built);
        assertTrue(tag.getCompound("Operating").contains("Hydraulics"));
        assertTrue(tag.getCompound("Operating").getCompound("Hydraulics").isEmpty());
        var withoutHydraulics = tag.copy();
        withoutHydraulics.getCompound("Operating").remove("Hydraulics");
        assertThrows(IllegalArgumentException.class, () -> EquipmentShellBlockEntity.readShape(withoutHydraulics));
        assertNull(EquipmentShellBlockEntity.readShape(tag).shape().trays().operating().hydraulics());
        assertEquals("UNIFORM", tag.getCompound("Operating").getList("PumparoundSplits", net.minecraft.nbt.Tag.TAG_STRING).getString(0), "splits saved by name");
        var split = tag.copy();
        split.getCompound("Operating").getList("PumparoundSplits", net.minecraft.nbt.Tag.TAG_STRING).set(0, net.minecraft.nbt.StringTag.valueOf("SPRAY"));
        var read = EquipmentShellBlockEntity.readShape(split);
        assertEquals(built.trays().withOperating(null), read.shape().trays());
        assertEquals(List.of("operating point (no pumparound split SPRAY) -> none"), read.repairs());
        var missing = tag.copy();
        missing.getCompound("Operating").remove("RefluxRatio");
        assertEquals(1, EquipmentShellBlockEntity.readShape(missing).repairs().size());
        var broken = tag.copy();
        broken.putInt("Operating", 7);
        assertThrows(IllegalArgumentException.class, () -> EquipmentShellBlockEntity.readShape(broken));
        // Without a component design an operating point is refused with it.
        var noComponents = tag.copy();
        noComponents.putInt("Components", 7);
        assertNull(EquipmentShellBlockEntity.readShape(noComponents).shape().trays().operating());
    }

    @Test
    void anUnreadableHydraulicReferenceLeavesTheOperatingPointIntact() {
        var referenced = everyKind().stream().filter(s -> s.trays() != null && s.trays().operating() != null
                && s.trays().operating().hydraulics() != null).findFirst().orElseThrow();
        var tag = saved(referenced);
        tag.getCompound("Operating").getCompound("Hydraulics").putInt("MaximumFloodTray", referenced.trays().trays() + 2);
        var read = EquipmentShellBlockEntity.readShape(tag);
        assertEquals(OPERATING, read.shape().trays().operating());
        assertEquals(List.of("design hydraulics (limiting tray outside the tray stack) -> unavailable"), read.repairs());
    }

    /**
     * A constructor builds a column from an imported design only (plan section 4.5): the import sets the form, the
     * diameter, the trays and components and a skirt at least the column's least; a design the player sends keeps the
     * import; the imported column round-trips through the constructor's tags.
     */
    @Test
    void aConstructorBuildsAColumnFromItsImportedDesignOnly() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        assertFalse(new EquipmentConstructorBlockEntity.Design(fresh.diameter(), fresh.tangentLength(), VesselPlacement.Form.COLUMN, EquipmentShape.minimumSkirt(2),
                fresh.placement(), fresh.trays(), fresh.connections(), fresh.paint(), fresh.bank(), false, 0).buildable(), "no import, no column");
        var reference = new ColumnOperatingPoint.DesignHydraulics(6, 12_450, .74, 15);
        var point = OPERATING.withHydraulics(reference);
        var column = new ColumnDesign(new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS).withOperating(point), 6);
        var imported = fresh.imported(column);
        assertTrue(imported.buildable());
        assertEquals(VesselPlacement.Form.COLUMN, imported.form());
        var shape = imported.shape(net.minecraft.core.Direction.SOUTH);
        assertEquals(6, shape.diameter());
        assertEquals(column.trays(), shape.trays(), "the trays carry the components and the operating point into the shape");
        assertEquals(reference, shape.trays().operating().hydraulicsAt(shape.diameter()));
        assertTrue(imported.support() >= EquipmentShape.minimumSkirt(6));
        assertEquals(fresh.placement(), imported.placement());
        // The player's edit (a drum diameter, other trays) keeps the imported column.
        var edited = new EquipmentConstructorBlockEntity.Design(2, imported.tangentLength(), VesselPlacement.Form.COLUMN, imported.support(), imported.placement(),
                ColumnTrays.simple(5, 2), imported.connections(), imported.paint(), imported.bank(), false, 0);
        var kept = imported.keepingColumn(edited);
        assertEquals(column, kept.column());
        assertEquals(shape, kept.shape(net.minecraft.core.Direction.SOUTH));
        // The constructor's tags: written and read with no repair.
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, imported);
        var repairs = new ArrayList<String>();
        var read = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertEquals(column, read.column());
        assertEquals(shape, read.shape(net.minecraft.core.Direction.SOUTH));
        assertEquals(List.of(), repairs);
    }

    @Test
    void aConstructorDesignIsRepairedKeepingItsPlacementAndPaint() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        var tag = new CompoundTag();EquipmentConstructorBlockEntity.writeDesign(tag, fresh);
        tag.putDouble("Diameter", 0.2);tag.putInt("TangentLength", 4);tag.putString("Form", "vertical");tag.putInt("Support", 0);
        tag.putIntArray("Offsets", new int[]{3, -1, 0});tag.putIntArray("Paint", new Paint(0x123456, 0x654321).encode());
        var repairs = new ArrayList<String>();
        var design = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertEquals(EquipmentShape.MIN_DRUM_DIAMETER, design.diameter());assertEquals(new VesselPlacement(3, -1, 0), design.placement());
        assertEquals(new Paint(0x123456, 0x654321), design.paint());assertTrue(repairs.contains("diameter 0.2 -> 1.0"), repairs.toString());
        // A form this build no longer has: the default shape, with the saved placement and paint.
        tag.putString("Form", "pressure_cooker");repairs.clear();
        var retired = EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add);
        assertEquals(fresh.form(), retired.form());assertEquals(new VesselPlacement(3, -1, 0), retired.placement());assertEquals(new Paint(0x123456, 0x654321), retired.paint());
        assertEquals(1, repairs.size(), repairs.toString());
    }

    /**
     * Finding F2 (batch 2026-10-26-multi-machine-framework): a constructor keeps every form's fields across a reload in
     * any form, as it keeps them across a form switch (a drum's side connections and boot, the trays, the air cooler's
     * bank, the drum length while a column is shown). Each design reads back as it was written, with no repair.
     */
    @Test
    void aConstructorKeepsEveryFormsFieldsAcrossAReload() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        var trays = ColumnTrays.simple(12, 6);
        var bank = new ProcessUnit.Bank(3, 2);
        int saddles = EquipmentShape.minimumBootSupport(2, 6);
        // A lying drum with a boot and its side connection; the trays and the bank belong to the other forms.
        var lying = new EquipmentConstructorBlockEntity.Design(2, 6, VesselPlacement.Form.LENGTHWISE, saddles, fresh.placement(), trays,
                EquipmentShape.defaultConnections(2, 6, Orientation.HORIZONTAL, saddles, true), fresh.paint(), bank, true, 0);
        var designs = new ArrayList<>(List.of(lying,
                // Standing, its bottom outlet turned: the boot waits for the drum to lie again.
                new EquipmentConstructorBlockEntity.Design(2, 6, VesselPlacement.Form.VERTICAL, 3, fresh.placement(), trays,
                        EquipmentShape.defaultConnections(2, 6, Orientation.VERTICAL, 3, false, 2), fresh.paint(), bank, true, 2),
                lying.imported(new ColumnDesign(new ColumnTrays(20, 15, List.of(8), List.of(21), List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS), 6))));
        for (var kind : List.of(Kind.AIR_COOLER, Kind.PUMP)) {
            double d = UnitDesign.of(kind).minSize();
            int length = UnitDesign.of(kind).defaultLength(d);
            var form = VesselPlacement.Form.valueOf(kind.name());
            designs.add(new EquipmentConstructorBlockEntity.Design(d, length, form, ProcessUnit.defaultSupport(kind, d, length), fresh.placement(), trays,
                    lying.connections(), fresh.paint(), bank, true, 0));
        }
        for (var design : designs) {
            var tag = new CompoundTag();
            EquipmentConstructorBlockEntity.writeDesign(tag, design);
            var repairs = new ArrayList<String>();
            assertEquals(design, EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add), design.form()::name);
            assertEquals(List.of(), repairs, design.form()::name);
        }
    }

    /**
     * A machine's design point as the constructor steps it (option A, batch 2026-11-03-rotating-machinery): every setting
     * to both ends, every pole count, the variable drive and every steam class make a valid design whose sizes follow it,
     * and it reads back as written. A machine draft saved without it (no {@code Duty}) proposes the default design.
     */
    @Test
    void aConstructorKeepsAMachinesDesignPointAcrossAReload() {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        int checked = 0;
        for (var kind : Kind.values()) {
            if (!kind.designed() || !UnitDesign.of(kind).hasDuty()) continue;
            var design = UnitDesign.of(kind);
            var form = VesselPlacement.Form.valueOf(kind.name());
            double d = UnitDesign.of(kind).sizes().getFirst();
            var start = design.duty(d, UnitDesign.of(kind).defaultLength(d));
            var points = new ArrayList<MachineDuty>();
            for (int steps : new int[]{-1000, 1, 1000})
                for (var setting : List.of("flow", "head", "power", "exhaust")) points.add(design.step(start, setting, steps));
            if (start.poles() != 0) for (int poles : kind == Kind.PUMP ? List.of(2, 4) : MachineDuty.POLES) points.add(start.withPoles(poles));
            if (kind == Kind.MOTOR) points.add(start.withDrive(MachineDuty.Drive.VARIABLE));
            if (start.steam() != null)
                for (var steam : MachineDuty.Steam.values()) points.add(design.step(design.step(start, "exhaust", 1000).withSteam(steam), "power", 1000));
            for (var point : points) {
                var made = new EquipmentConstructorBlockEntity.Design(0, 0, form, ProcessUnit.minSupport(kind, design.size(point), design.length(point)), fresh.placement(),
                        fresh.trays(), List.of(), fresh.paint(), ProcessUnit.Bank.ONE, false, 0, null, List.of(), TowerBank.ONE, point);
                assertEquals(point, made.duty(), kind::name);
                assertEquals(design.size(point), made.diameter(), kind::name);
                var tag = new CompoundTag();
                EquipmentConstructorBlockEntity.writeDesign(tag, made);
                var repairs = new ArrayList<String>();
                assertEquals(made, EquipmentConstructorBlockEntity.readDesign(tag, fresh, repairs::add), kind::name);
                assertEquals(List.of(), repairs, kind::name);
                checked++;
            }
            // Saved without its design point: below shape fields 18, the default design.
            var old = new CompoundTag();
            EquipmentConstructorBlockEntity.writeDesign(old, new EquipmentConstructorBlockEntity.Design(0, 0, form, ProcessUnit.minSupport(kind, design.size(points.getLast()),
                    design.length(points.getLast())), fresh.placement(), fresh.trays(), List.of(), fresh.paint(), ProcessUnit.Bank.ONE, false, 0, null, List.of(), TowerBank.ONE,
                    points.getLast()));
            old.remove("Duty");
            var reset = new ArrayList<String>();
            assertEquals(fresh, EquipmentConstructorBlockEntity.readDesign(old, fresh, reset::add), kind::name);
            assertEquals(List.of("draft saved below shape fields 18 (no Duty) -> the default design"), reset, kind::name);
        }
        assertTrue(checked > 60, "design points checked: " + checked);
    }

    // ---------------- the corpus: the saved shell tags of the baseline, shape fields 18 ----------------

    private static final Path CORPUS = Path.of("src/test/resources/compat/equipment");
    /**
     * The shape fields' revision, 18 the baseline: the corpus file this build's tags are kept in. Raise it with a shape-field change (2: a
     * column's components; 3: a column's turned nozzles; 4: a column's operating point; 5: a tower's cell bank; 6: a
     * column's member counts; 7: a column's water trim count and its air-then-water condenser; 8: a machine's design
     * point; 11: a batch still's options; 12: what holds a column's vacuum top; 13: the material of construction; 14: a
     * drum's demister; 15: a column's clean hydraulic reference; 16: designer specifications by assembly slot; 19: a
     * desalter's operating pressure; 20: a kettle's service; 21: a trickle bed's stated zones, thermowells and quench mask;
     * 22: a column's service).
     */
    private static final int SHAPE_FIELDS = 22;


    /**
     * The baseline corpus file's saved shell tags read with no repair, to the shapes recorded beside them. The file of this
     * build's shape fields must exist (AGENTS.md: a shape-field change adds one); when it is missing the test writes it
     * under {@code build/compat/equipment/} to be copied into the corpus.
     */
    @Test
    void everyCorpusShapeReadsAsItWasSaved() throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        var current = CORPUS.resolve("shapes-" + SHAPE_FIELDS + ".snbt");
        if (!Files.exists(current)) {
            var written = Path.of("build/compat/equipment/shapes-" + SHAPE_FIELDS + ".snbt");Files.createDirectories(written.getParent());
            var lines = new ArrayList<String>();
            for (var shape : everyKind()) {
                var entry = new CompoundTag();entry.put("Saved", saved(shape));entry.putString("Expected", shape.toString().replace(", solvent=null]", "]").replace(", quenchMask=7]", "]").replace(", thermowells=[]]", "]").replace(", zoneHeights=[]]", "]").replace(", boilerHeater=SOLID]", "]").replace(", service=REBOILER]", "]").replace(", feedRate=0.0, washRatio=0.0]", "]").replace(", operatingPressure=0.0]", "]"));lines.add(entry.toString());
            }
            Files.write(written, lines, StandardCharsets.UTF_8);
            fail("No corpus file of shape fields " + SHAPE_FIELDS + ": copy " + written.toAbsolutePath() + " to " + current);
        }
        int rederived = 0;
        try (var files = Files.list(CORPUS)) {
            // The shapes images read whole; the repair images (everyRepairImageReadsRepairedAndNamed) do not.
            for (var file : files.filter(f -> f.getFileName().toString().startsWith("shapes-")).sorted().toList())
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    var entry = TagParser.parseTag(line);
                    var tag = entry.getCompound("Saved");
                    var read = EquipmentShellBlockEntity.readShape(tag);
                    assertNotNull(read.shape(), file + ": " + line);
                    // Shape fields 19: a shape with no operating pressure prints as it did before the field; shape fields 20: so
                    // does a shape in its default service; shape fields 21: so does a shape with no stated zones, thermowells or
                    // quench mask, each stripped on its own.
                    String expected = entry.getString("Expected"), shown = read.shape().toString().replace(", solvent=null]", "]").replace(", quenchMask=7]", "]").replace(", thermowells=[]]", "]").replace(", zoneHeights=[]]", "]").replace(", boilerHeater=SOLID]", "]").replace(", service=REBOILER]", "]").replace(", feedRate=0.0, washRatio=0.0]", "]").replace(", operatingPressure=0.0]", "]");
                    // A machine whose saved design point gives other sizes now reads at them, its design point kept (batch
                    // 2026-12-04-test-world-pump-control, owner D1 "re-derive size"): the 125 mm discharge takes the pump of
                    // 120 m³/h saved at 0.15 m. The repair is named and only the sizes differ from what was saved.
                    if (!read.repairs().isEmpty()) {
                        double savedSize = tag.getDouble("Diameter"), savedLength = tag.getDouble("TangentLength");
                        assertEquals(List.of("sizes " + savedSize + " x " + savedLength + " -> " + read.shape().diameter() + " x " + read.shape().tangentLength() + " (its design point's)"),
                                read.repairs(), file + ": " + line);
                        expected = expected.replace("diameter=" + savedSize + ",", "diameter=" + read.shape().diameter() + ",")
                                .replace("tangentLength=" + savedLength + ",", "tangentLength=" + read.shape().tangentLength() + ",");
                        rederived++;
                    }
                    assertEquals(expected, shown, file.toString());
                }
        }
        assertEquals(1, rederived, "corpus shapes read at their design point's sizes: the 0.15 m pump of 120 m³/h, now 125 mm");
    }

    /** A saved name this build does not have, in a repair image: {@code NO_SUCH_} and capitals. */
    private static final java.util.regex.Pattern UNKNOWN_NAME = java.util.regex.Pattern.compile("NO_SUCH_[A-Z_]*");

    /**
     * Every repair image (finding E10, batch 2026-11-13-codebase-review): an exchanger type this build does not have, in a
     * shell's tag, a column shell's components, a column design and a constructor's draft, reads as standard; each repair is
     * named, in order; and the read equals the read of the same tag saved with standard, which reads whole. The strict
     * column-design read still refuses it.
     */
    @Test
    void everyRepairImageReadsRepairedAndNamed() throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        var fresh = EquipmentConstructorBlockEntity.Design.DEFAULT;
        int images = 0;
        try (var files = Files.list(CORPUS)) {
            for (var file : files.filter(f -> f.getFileName().toString().startsWith("repairs-")).sorted().toList())
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    images++;
                    var entry = TagParser.parseTag(line);
                    var saved = entry.getCompound("Saved");
                    var standard = TagParser.parseTag(UNKNOWN_NAME.matcher(line).replaceAll("STANDARD")).getCompound("Saved");
                    var expected = new ArrayList<String>();
                    for (var repair : entry.getList("Repairs", net.minecraft.nbt.Tag.TAG_STRING)) expected.add(repair.getAsString());
                    var repairs = new ArrayList<String>();
                    var whole = new ArrayList<String>();
                    String read, reference;
                    switch (entry.getString("Reader")) {
                        case "shell" -> {
                            for (var tag : List.of(saved, standard)) {
                                if (tag.getString("Kind").equalsIgnoreCase("exchanger")) tag.putString("ExchangerBypass", "NONE");
                                if (tag.getString("Kind").equalsIgnoreCase("column")) tag.put("DesignerSpecs", new net.minecraft.nbt.ListTag());
                            }
                            var shape = EquipmentShellBlockEntity.readShape(saved);
                            assertNotNull(shape.shape(), line);
                            repairs.addAll(shape.repairs());
                            var twin = EquipmentShellBlockEntity.readShape(standard);
                            whole.addAll(twin.repairs());
                            read = shape.shape().toString();
                            reference = twin.shape().toString();
                        }
                        case "column" -> {
                            saved.put("DesignerSpecs", new net.minecraft.nbt.ListTag());
                            standard.put("DesignerSpecs", new net.minecraft.nbt.ListTag());
                            read = com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.read(saved, repairs::add).toString();
                            reference = com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.read(standard, whole::add).toString();
                            assertThrows(IllegalArgumentException.class, () -> com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.read(saved));
                        }
                        case "constructor" -> {
                            saved.putString("ExchangerBypass", "NONE");
                            standard.putString("ExchangerBypass", "NONE");
                            read = EquipmentConstructorBlockEntity.readDesign(saved, fresh, repairs::add).toString();
                            reference = EquipmentConstructorBlockEntity.readDesign(standard, fresh, whole::add).toString();
                        }
                        default -> throw new AssertionError(file + ": reader " + entry.getString("Reader"));
                    }
                    assertEquals(expected, repairs, file + ": " + line);
                    assertTrue(whole.isEmpty(), file + ": " + whole);
                    assertEquals(reference, read, file + ": " + line);
                }
        }
        assertEquals(4, images, "the shell, column shell, column design and constructor images");
    }

    /** A malformed exchanger configuration (a field of the wrong type, too many coolers) is refused, as before E10; only a name is repaired. */
    @Test
    void aMalformedExchangerConfigurationIsStillRefused() {
        var parent = new CompoundTag();
        parent.putInt("Exchangers", 3);
        assertThrows(IllegalArgumentException.class, () -> com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.readExchangers(parent));
        var exchangers = new CompoundTag();
        exchangers.putString("Condenser", "STANDARD");
        exchangers.putInt("Trim", 1);
        exchangers.put("Coolers", new net.minecraft.nbt.ListTag());
        parent.put("Exchangers", exchangers);
        assertThrows(IllegalArgumentException.class, () -> com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.readExchangers(parent));
        exchangers.putString("Trim", "STANDARD");
        var coolers = new net.minecraft.nbt.ListTag();
        for (int i = 0; i <= ColumnTrays.MAX_PUMPAROUNDS; i++) coolers.add(net.minecraft.nbt.StringTag.valueOf("STANDARD"));
        exchangers.put("Coolers", coolers);
        assertThrows(IllegalArgumentException.class, () -> com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.readExchangers(parent));
        coolers.remove(0);
        assertEquals(ColumnTrays.MAX_PUMPAROUNDS, com.wormzjl.icheme.world.level.block.entity.ColumnDesignTags.readExchangers(parent).coolers().size());
    }
}
