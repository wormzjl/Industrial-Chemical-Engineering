package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.flowsheet.unit.BatchStillUnit;
import com.wormzjl.icheme.science.flowsheet.unit.CoolerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.EjectorUnit;
import com.wormzjl.icheme.science.flowsheet.unit.ExchangerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FiredHeaterUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FilterUnit;
import com.wormzjl.icheme.science.flowsheet.unit.FlareUnit;
import com.wormzjl.icheme.science.flowsheet.unit.MixerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.MoverUnit;
import com.wormzjl.icheme.science.flowsheet.unit.SplitterUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TurbineUnit;
import com.wormzjl.icheme.science.flowsheet.unit.ValveUnit;
import com.wormzjl.icheme.science.flowsheet.unit.VesselUnit;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The tiles that run, by the stable type strings a flowsheet file holds (batch 2026-11-02-process-simulator, plan section 3.2).
 * One tile for each function: a drum's or a heater's kind is the sizing stage's, and the run needs none. A type this list does not
 * hold reads as a placeholder. Sheet files have no compatibility (owner, 2026-11-04): a renamed type or port gets no alias.
 */
public final class UnitTypes {
    private static final Map<String, UnitModel> MODELS = Map.ofEntries(
            Map.entry("valve", new ValveUnit()),
            Map.entry("mixer", new MixerUnit()),
            Map.entry("splitter", new SplitterUnit()),
            Map.entry("filter", new FilterUnit()),
            Map.entry("drum", new VesselUnit(false)),
            Map.entry("storage_tank", new VesselUnit(true)),
            // The electric desalter (batch 2026-11-16-solute-reaction-system, WP6 P5a).
            Map.entry("desalter", new com.wormzjl.icheme.science.flowsheet.unit.DesalterUnit()),
            // The adsorber set on the pressure swing laws (batch 2026-12-25-pressure-swing-adsorption, S1), and the placeholder gas purifier the hydroprocessing sheets still run.
            Map.entry(com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, new com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit()),
            Map.entry(com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE, new com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit()),
            // The trickle-bed reactor (batch 2026-12-11-catalyst-trickle-bed, S1.1).
            Map.entry(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE, new com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit()),
            Map.entry("exchanger", new ExchangerUnit(false)),
            Map.entry("kettle", new ExchangerUnit(true)),
            // The shell boiler (batch 2026-12-04-steam-generation WP9); a kettle in steam service is the kettle's door.
            Map.entry("shell_boiler", new com.wormzjl.icheme.science.flowsheet.unit.ShellBoilerUnit()),
            Map.entry("cooler", new CoolerUnit()),
            Map.entry(CoolingTowerUnit.INDUCED, new CoolingTowerUnit(true)),
            Map.entry(CoolingTowerUnit.NATURAL, new CoolingTowerUnit(false)),
            Map.entry("fired_heater", new FiredHeaterUnit()),
            Map.entry("flare", new FlareUnit()),
            Map.entry("chimney", new com.wormzjl.icheme.science.flowsheet.unit.ChimneyUnit()),
            Map.entry("batch_still", new BatchStillUnit()),
            Map.entry("column", new ColumnUnit()),
            Map.entry("pump", new MoverUnit(new FlowControl.Pump(1, 1))),
            Map.entry("compressor", new MoverUnit(new FlowControl.Compressor(1, 2))),
            Map.entry("ejector", new EjectorUnit()),
            Map.entry("vacuum_pump", new com.wormzjl.icheme.science.flowsheet.unit.VacuumPumpUnit()),
            Map.entry("combustion_engine", new com.wormzjl.icheme.science.flowsheet.unit.PrimeMoverUnit(com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE)),
            Map.entry("gas_turbine", new com.wormzjl.icheme.science.flowsheet.unit.PrimeMoverUnit(com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE)),
            Map.entry("steam_turbine", new TurbineUnit()));

    private UnitTypes() {
    }

    /** The model of {@code type}, null if this version has none. */
    public static @Nullable UnitModel model(String type) {
        return MODELS.get(type);
    }
}
