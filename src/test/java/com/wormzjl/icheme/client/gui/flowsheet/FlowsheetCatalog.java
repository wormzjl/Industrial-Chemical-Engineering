package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;

/**
 * New equipment joins the simulator (batch 2026-11-02-process-simulator, plan section 3.10): each kind the game can build and each node the network compiles names its palette tile, and whether that
 * tile runs. The switches have no default, so a new constant fails the compile here. {@code FlowsheetPaletteCoverageTest} holds each to a tile, a port rule and a lang line. One tile may hold several
 * kinds, for a tile is a function: the run needs no drum's or heater's kind.
 */
public final class FlowsheetCatalog {
    public enum Coverage {
        /** A lit tile with a process model. */
        MODELLED,
        /** An unlit tile: drawn so the list stays whole, with no process model yet. */
        DRAWING_ONLY
    }

    /** Where a kind stands: its tile's type and whether it runs. */
    public record Entry(String tile, Coverage coverage) {
    }

    private static final Entry COLUMN = modelled("column"), DRUM = modelled("drum"), TANK = modelled("storage_tank"), EXCHANGER = modelled("exchanger"), KETTLE = modelled("kettle"),
            AIR_COOLER = modelled("cooler"), HEATER = modelled("fired_heater"), PUMP = modelled("pump"), COMPRESSOR = modelled("compressor"),
            INDUCED_TOWER = modelled(CoolingTowerUnit.INDUCED), NATURAL_TOWER = modelled(CoolingTowerUnit.NATURAL),
            EJECTOR = modelled("ejector"), TURBINE = modelled("steam_turbine"), DRIVER = drawn("steam_turbine"), ADSORBER = modelled(com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE), CYCLONE = drawn("cyclone"), STIRRED = drawn("stirred_reactor"),
            TRICKLE = modelled("trickle_bed"), EBULLATED = drawn("ebullated_bed"), FCC = drawn("fcc_converter"), COKER = drawn("delayed_coker"), CFB = drawn("cfb_boiler"),
            FLUID_BED = drawn("fluid_bed_gasifier"), GRATE = drawn("grate_boiler"), FIXED_BED = drawn("fixed_bed_gasifier"), FLARE = modelled("flare"),
            // The batch still (batch 2026-11-09-batch-distiller): drawn only from W2, modelled since W7 (BatchStillUnit).
            STILL = modelled("batch_still"),
            // The chimneys (batch 2026-11-10-chimney): one tile for both forms (ChimneyUnit).
            CHIMNEY = modelled("chimney"),
            // The vacuum pumps (batch 2026-11-10-vacuum-pump, owner V8 A): one tile for both, its type a setting (VacuumPumpUnit).
            VACUUM_PUMP = modelled("vacuum_pump"),
            // The prime movers (batch 2026-11-10-prime-movers, owner P14 A): a tile each (PrimeMoverUnit).
            ENGINE = modelled("combustion_engine"), GAS_TURBINE = modelled("gas_turbine"),
            // The fluid converters (batch 2026-11-12-fluid-conversion): a sheet has no Forge fluid, so they stand on the storage tank's tile, drawn only.
            CONVERTER = drawn("storage_tank"),
            // The electric desalter (batch 2026-11-16-solute-reaction-system, WP6): drawn only on the drum's tile until P5a, its own unit since (DesalterUnit).
            DESALTER = modelled("desalter"),
            // The shell boiler (steam generation batch, WP4) on the sheet's shell boiler tile (WP9, ShellBoilerUnit).
            SHELL_BOILER = modelled("shell_boiler");

    private FlowsheetCatalog() {
    }

    private static Entry modelled(String tile) {
        return new Entry(tile, Coverage.MODELLED);
    }

    private static Entry drawn(String tile) {
        return new Entry(tile, Coverage.DRAWING_ONLY);
    }

    public static Entry of(EquipmentShape.Kind kind) {
        return switch (kind) {
            case DRUM -> DRUM;
            case COLUMN -> COLUMN;
            case TANK, SPHERE -> TANK;
            case EXCHANGER -> EXCHANGER;
            case KETTLE -> KETTLE;
            case AIR_COOLER -> AIR_COOLER;
            case EJECTOR -> EJECTOR;
            case PUMP -> PUMP;
            case COMPRESSOR, CENTRIFUGAL_COMPRESSOR -> COMPRESSOR;
            case VERTICAL_HEATER, CABIN_HEATER -> HEATER;
            case STIRRED_REACTOR -> STIRRED;
            case ADSORBER -> ADSORBER;
            case TRICKLE_BED_REACTOR -> TRICKLE;
            case EBULLATED_BED_REACTOR -> EBULLATED;
            case STEAM_TURBINE -> TURBINE;
            // The drivers and the gearbox (batch 2026-11-03-rotating-machinery) pass shaft power, no stream: until the simulator has a tile
            // of their own, they stand on the steam turbine's tile, drawn only: they are not run (W8, D43).
            case MOTOR, GENERATOR, GEARBOX -> DRIVER;
            case CYCLONE -> CYCLONE;
            case FCC_CONVERTER -> FCC;
            case DELAYED_COKER -> COKER;
            case FLUIDIZED_BED_BOILER -> CFB;
            case FLUIDIZED_BED_GASIFIER -> FLUID_BED;
            case GRATE_BOILER -> GRATE;
            case FIXED_BED_GASIFIER -> FIXED_BED;
            case INDUCED_DRAFT_COOLING_TOWER -> INDUCED_TOWER;
            case NATURAL_DRAFT_COOLING_TOWER -> NATURAL_TOWER;
            case FLARE_STACK -> FLARE;
            case BATCH_STILL -> STILL;
            case STEEL_STACK, BRICK_CHIMNEY -> CHIMNEY;
            case LIQUID_RING_PUMP, DRY_SCREW_PUMP -> VACUUM_PUMP;
            case COMBUSTION_ENGINE -> ENGINE;
            case GAS_TURBINE -> GAS_TURBINE;
            case FLUID_CONVERTER, GAS_CONVERTER -> CONVERTER;
            // The plunger pump (batch 2026-11-15-supercritical-fluids, S8): the Pump tile's second type (PumpSizing.Plunger).
            case PLUNGER_PUMP -> PUMP;
            case DESALTER -> DESALTER;
            // The electrical substation (batch 2026-12-01-control-system) passes power, no stream: drawn only, on the drivers' tile.
            case SUBSTATION -> DRIVER;
            case SHELL_BOILER -> SHELL_BOILER;
        };
    }

    public static Entry of(ConstructorColumn.Equipment equipment) {
        return switch (equipment) {
            case VERTICAL_DRUM, HORIZONTAL_DRUM -> DRUM;
            case COLUMN -> COLUMN;
            case FLOATING_ROOF_TANK, SPHERE -> TANK;
            case ADSORBER -> ADSORBER;
            case CYCLONE -> CYCLONE;
            case EXCHANGER -> EXCHANGER;
            case KETTLE -> KETTLE;
            case AIR_COOLER -> AIR_COOLER;
            case VERTICAL_HEATER, CABIN_HEATER -> HEATER;
            case INDUCED_DRAFT_COOLING_TOWER -> INDUCED_TOWER;
            case NATURAL_DRAFT_COOLING_TOWER -> NATURAL_TOWER;
            case FLARE_STACK -> FLARE;
            case BATCH_STILL -> STILL;
            case STEEL_STACK, BRICK_CHIMNEY -> CHIMNEY;
            case LIQUID_RING_PUMP, DRY_SCREW_PUMP -> VACUUM_PUMP;
            case COMBUSTION_ENGINE -> ENGINE;
            case GAS_TURBINE -> GAS_TURBINE;
            case PUMP -> PUMP;
            case COMPRESSOR, CENTRIFUGAL_COMPRESSOR -> COMPRESSOR;
            case EJECTOR -> EJECTOR;
            case STEAM_TURBINE -> TURBINE;
            // The drivers and the gearbox (batch 2026-11-03-rotating-machinery) pass shaft power, no stream: until the simulator has a tile
            // of their own, they stand on the steam turbine's tile, drawn only: they are not run (W8, D43).
            case MOTOR, GENERATOR, GEARBOX -> DRIVER;
            // The substation (control system brief 18) passes electric power, no stream: on the drivers' tile, drawn only.
            case SUBSTATION -> DRIVER;
            case STIRRED_REACTOR -> STIRRED;
            case TRICKLE_BED_REACTOR -> TRICKLE;
            case EBULLATED_BED_REACTOR -> EBULLATED;
            case FCC_CONVERTER -> FCC;
            case DELAYED_COKER -> COKER;
            case FLUIDIZED_BED_BOILER -> CFB;
            case FLUIDIZED_BED_GASIFIER -> FLUID_BED;
            case GRATE_BOILER -> GRATE;
            case FIXED_BED_GASIFIER -> FIXED_BED;
            case FLUID_CONVERTER, GAS_CONVERTER -> CONVERTER;
            case PLUNGER_PUMP -> PUMP;
            case DESALTER -> DESALTER;
            case SHELL_BOILER -> SHELL_BOILER;
        };
    }

    /** A pipe, a generator and a void are a stream's, which the feed and product tiles draw. */
    public static Entry of(TopologyCompiler.Kind kind) {
        return switch (kind) {
            case RESERVOIR -> TANK;
            case PIPE, GENERATOR -> modelled(Tiles.FEED);
            case VOID -> modelled(Tiles.PRODUCT);
            case PUMP -> PUMP;
            case VALVE -> modelled("valve");
            case FILTER -> modelled("filter");
            // The diverter valve (batch 2026-11-09-batch-distiller): one inlet and three outlets, all its flow to the chosen one. On the sheet it is
            // the splitter, whose chosen outlet takes the rest and whose other two take a share of none.
            case DIVERTER_VALVE -> modelled("splitter");
            case COMPRESSOR -> COMPRESSOR;
            case HEAT_SIDE -> EXCHANGER;
            // A steam turbine registers as a fluid device (W3, reading A37).
            case TURBINE -> TURBINE;
            // A steam ejector registers as a fluid device (batch 2026-11-10-steam-ejector-flow).
            case EJECTOR -> EJECTOR;
        };
    }
}
