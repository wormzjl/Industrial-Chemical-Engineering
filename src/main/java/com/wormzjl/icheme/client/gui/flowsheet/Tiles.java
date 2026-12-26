package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The palette (batch 2026-11-02-process-simulator, plan sections 3.2 and 3.5): its categories and tiles, one for each function.
 * A lit tile has a process model on day one; an unlit one is drawn so the list stays whole, and its hover says why it is off. A tile's
 * {@code type} is the stable string a flowsheet file holds, or {@link #FEED} or {@link #PRODUCT}, which draw a stream, not a unit.
 * The list is public data, so the coverage gate of W9 can read it. Texts are keys under {@code gui.icheme.}.
 */
public final class Tiles {
    public static final String KEY = "flowsheet.", FEED = "feed", PRODUCT = "product";

    /** A tile: its stable type, its symbol, whether it has a process model. */
    public record Tile(String type, Symbol symbol, boolean lit) {
        /** Its name's key. */
        public String name() {
            return KEY + "tile." + type;
        }

        /** Caption for the two-line palette slots. */
        public String caption() {
            return switch (type) {
                case CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL, com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE -> name() + ".short";
                default -> name();
            };
        }
    }

    public record Category(String id, List<Tile> tiles) {
        public Category {
            tiles = List.copyOf(tiles);
        }

        public String name() {
            return KEY + "category." + id;
        }
    }

    public static final List<Category> CATEGORIES = List.of(
            new Category("streams", List.of(new Tile(FEED, Symbol.FEED, true), new Tile(PRODUCT, Symbol.PRODUCT, true))),
            new Category("piping", List.of(new Tile("valve", Symbol.VALVE, true), new Tile("mixer", Symbol.MIXER, true), new Tile("splitter", Symbol.SPLITTER, true), new Tile("filter", Symbol.FILTER, true))),
            new Category("vessels", List.of(new Tile("column", Symbol.COLUMN_TOP, true), new Tile("drum", Symbol.DRUM, true),
                    // The electric desalter (batch 2026-11-16-solute-reaction-system, WP6 P5a): on the lying drum's symbol until its own is baked.
                    new Tile("desalter", Symbol.LYING, true), new Tile("storage_tank", Symbol.TANK, true), new Tile(com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, Symbol.ADSORBER, true), new Tile("cyclone", Symbol.CYCLONE, false),
                    // The batch still (batch 2026-11-09-batch-distiller): lit since W7, on its own symbol (owner O4).
                    new Tile("batch_still", Symbol.STILL, true))),
            new Category("heat", List.of(new Tile("exchanger", Symbol.EXCHANGER, true), new Tile("kettle", Symbol.KETTLE, true),
                    // The shell boiler (batch 2026-12-04-steam-generation WP9): on the lying drum's symbol until its own is baked.
                    new Tile("shell_boiler", Symbol.LYING, true), new Tile("cooler", Symbol.AIR_COOLER, true), new Tile("fired_heater", Symbol.HEATER, true),
                    new Tile(CoolingTowerUnit.INDUCED, Symbol.INDUCED_TOWER, true), new Tile(CoolingTowerUnit.NATURAL, Symbol.COOLING_TOWER, true), new Tile("flare", Symbol.FLARE, true),
                    // A chimney (batch 2026-11-10-chimney): on the flare's stack symbol until its own is baked.
                    new Tile("chimney", Symbol.FLARE, true))),
            new Category("machines", List.of(new Tile("pump", Symbol.PUMP, true), new Tile("compressor", Symbol.COMPRESSOR, true))),
            // The vacuum sub-category (batch 2026-11-10-vacuum-pump, owner V4 A): the steam ejector and the vacuum pump, on the compressor's symbol.
            new Category("vacuum", List.of(new Tile("ejector", Symbol.EJECTOR, true), new Tile("vacuum_pump", Symbol.COMPRESSOR, true))),
            // The power category (batch 2026-11-10-prime-movers, owner P3 A): the steam turbine moved in, the combustion engine on the compressor's symbol and the gas turbine on the turbine's.
            new Category("power", List.of(new Tile("steam_turbine", Symbol.TURBINE, true), new Tile("combustion_engine", Symbol.COMPRESSOR, true), new Tile("gas_turbine", Symbol.TURBINE, true))),
            new Category("reactors", List.of(new Tile("stirred_reactor", Symbol.REACTOR, false), new Tile("trickle_bed", Symbol.TRICKLE, true), new Tile("ebullated_bed", Symbol.EBULLATED, false), new Tile("fcc_converter", Symbol.FCC, false), new Tile("delayed_coker", Symbol.COKER, false))),
            new Category("solid_fuel", List.of(new Tile("cfb_boiler", Symbol.CFB, false), new Tile("fluid_bed_gasifier", Symbol.FLUID_GAS, false), new Tile("grate_boiler", Symbol.GRATE, false), new Tile("fixed_bed_gasifier", Symbol.FIXED_GAS, false))));

    private Tiles() {
    }

    public static List<Tile> all() {
        var all = new ArrayList<Tile>();
        for (var category : CATEGORIES) all.addAll(category.tiles());
        return all;
    }

    /** The tile of {@code type}, or null: a removed type has none. The placeholder gas purifier's is off the palette. */
    public static @Nullable Tile tile(String type) {
        if (type.equals(com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE)) return new Tile(com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE, Symbol.ADSORBER, true);
        for (var tile : all()) if (tile.type().equals(type)) return tile;
        return null;
    }

    /** The symbol of a unit of {@code type}, or null where this version has none: a placeholder then stands in. A column's is its top slice. */
    public static @Nullable Symbol symbol(String type) {
        var tile = tile(type);
        return tile == null ? null : tile.symbol();
    }

    /**
     * A unit's symbol: its tile's, until the sizing holds its type (plan section 3.10), the type the player keeps or the one its
     * size is built as. A lying drum with a boot shows the boot.
     */
    public static @Nullable Symbol symbol(Flowsheet.Unit unit, SizingFacts sizing) {
        var tile = symbol(unit.type());
        if (tile == null) return null;
        var facts = sizing.unit(unit.id());
        var type = facts.mode()==SizingFacts.Mode.FIXED&&facts.type() != null ? facts.type() : SizingFacts.UnitFacts.typeOf(facts.size());
        if (!builtAs(unit.type(), type)) return tile;
        return switch (type) {
            case VERTICAL_HEATER -> Symbol.HEATER;
            case CABIN_HEATER -> Symbol.CABIN;
            case FLOATING_ROOF -> Symbol.TANK;
            case SPHERE -> Symbol.SPHERE;
            case STANDING_DRUM -> Symbol.DRUM;
            case LYING_DRUM -> facts.size() instanceof DrumSizing.Size drum && drum.boot() ? Symbol.BOOT_DRUM : Symbol.LYING;
            case PISTON -> Symbol.COMPRESSOR;
            case TURBO -> Symbol.TURBO;
            // The Cooler's two (C2): on Water it is drawn as the exchanger it is (owner, 2026-11-03).
            case AIR_COOLER -> Symbol.AIR_COOLER;
            case WATER_COOLER -> Symbol.EXCHANGER;
            // The Pump tile's two (batch 2026-11-15-supercritical-fluids, S8): both on the pump's symbol.
            case CENTRIFUGAL_PUMP, PLUNGER -> Symbol.PUMP;
        };
    }

    /** The types each typed tile is built as. */
    private static final java.util.Map<String, List<UnitType>> TYPED = java.util.Map.of(
            "fired_heater", List.of(UnitType.VERTICAL_HEATER, UnitType.CABIN_HEATER),
            "storage_tank", List.of(UnitType.FLOATING_ROOF, UnitType.SPHERE),
            "drum", List.of(UnitType.STANDING_DRUM, UnitType.LYING_DRUM),
            "compressor", List.of(UnitType.PISTON, UnitType.TURBO),
            // The Pump tile's two (batch 2026-11-15-supercritical-fluids, S8): a sheet saved before has no type and reads as Auto.
            "pump", List.of(UnitType.CENTRIFUGAL_PUMP, UnitType.PLUNGER),
            "cooler", List.of(UnitType.AIR_COOLER, UnitType.WATER_COOLER));

    /** The types tile {@code tile} is built as (plan section 3.10), none for an untyped tile; the Sizing tab's type keys. */
    public static List<UnitType> types(@Nullable String tile) {
        return TYPED.getOrDefault(tile, List.of());
    }

    /** Whether a unit of tile {@code tile} can be built as {@code type}: an exchanger's size is no Water cooler on an exchanger tile. */
    public static boolean builtAs(@Nullable String tile, @Nullable UnitType type) {
        return type != null && TYPED.getOrDefault(tile, List.of()).contains(type);
    }

    /** A removed type's own name, as a person would write it. */
    public static String typeName(String type) {
        return Door.upper(type.replace('_', ' '));
    }

    /** The name's key of a unit of {@code type}, a removed one's too. */
    public static String name(String type) {
        return tile(type) == null ? KEY + "tile.removed" : tile(type).name();
    }

    /** The prefix of a tag; the next free number follows it. */
    public static String prefix(String type) {
        return switch (type) {
            case "valve" -> "V";
            case "mixer" -> "M";
            case "splitter" -> "TEE";
            case "filter" -> "F";
            case "column" -> "T";
            case "drum" -> "D";
            case "desalter" -> "V";
            // The trickle-bed reactor (batch 2026-12-11-catalyst-trickle-bed, S1.4).
            case "trickle_bed" -> "R";
            case "storage_tank" -> "TK";
            case "exchanger", "kettle", "cooler" -> "E";
            case "shell_boiler" -> "B";
            case CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL -> "CT";
            case "fired_heater" -> "H";
            case "flare" -> "FL";
            case "chimney" -> "CH";
            case "batch_still" -> "BS";
            case "pump" -> "P";
            case "compressor" -> "K";
            case "ejector" -> "J";
            case "vacuum_pump" -> "VP";
            case "steam_turbine" -> "ST";
            case "combustion_engine" -> "G";
            case "gas_turbine" -> "GT";
            default -> "X";
        };
    }
}
