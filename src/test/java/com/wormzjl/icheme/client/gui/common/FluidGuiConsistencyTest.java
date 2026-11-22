package com.wormzjl.icheme.client.gui.common;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.client.gui.common.DeviceMeters.PhaseRatioBasis;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;

import com.wormzjl.icheme.client.gui.common.ProcessUi.NumericDraft;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FluidGuiConsistencyTest {
    @Test void moverReadingsUseTheStaticDischargeObservationAndEquipmentShaft() {
        HeatControlColumn.Texts texts = (key, args) -> key;
        var observation = new FluidView.Reading(298.15, 450_000, false);
        var view = new FluidView(1, 1, 2, 2, "REST", null, 0, List.of())
                .withPipeInfo(FluidView.PipeInfo.empty(1).withReading(observation))
                .withDrive(new FluidView.Drive("STEAM_TURBINE", 33_000, 0, "RUNNING", 3300, false, .6, 11_600));
        var in = new DeviceColumn.Input(Kind.COMPRESSOR, true, true, true, "kPa", "°C", "/min",
                DeviceColumn.Valve.NONE, null, false, null, null, List.of(), null,
                List.of(new DeviceColumn.Meter("shaft_power", "11.6", "kW", null)), null, null, null);
        var rows = RotatingOverview.rows(in, view, PressureUnit.KILOPASCAL, 3000, false, texts);
        var group = assertInstanceOf(Column.Group.class, rows.get(1));
        assertEquals("device_group.readings", group.title());
        var readings = group.rows().stream().map(row -> assertInstanceOf(Column.Reading.class, row)).toList();
        assertEquals(List.of("reading:discharge_pressure", "reading:shaft_duty", "reading:shaft_speed"),
                readings.stream().map(Column.Reading::key).toList());
        assertEquals(List.of("450.0000", "11.6", "1800"), readings.stream().map(Column.Reading::value).toList());
        assertEquals(List.of("kPa", "kW", "rpm"), readings.stream().map(Column.Reading::unit).toList());
        assertEquals(group, RotatingOverview.rows(in, view, PressureUnit.KILOPASCAL, 3000, true, texts).getFirst());
        var waiting = assertInstanceOf(Column.Group.class,
                RotatingOverview.waitingRows(true, PressureUnit.KILOPASCAL, texts).getFirst());
        assertTrue(waiting.rows().stream().allMatch(row -> ((Column.Reading) row).value().equals("—")));
    }

    @Test void stackShowsItsReadingsBeforeTheFirstPublication() {
        HeatControlColumn.Texts texts = (key, args) -> key;
        var temperature = TemperatureUnit.KELVIN;
        var pressure = PressureUnit.BAR;
        var flow = FlowRateUnit.PER_HOUR;
        var chimney = new FluidView.Chimney(1, .02, 430, 10, .05, 100, .8, "FLOWING");
        var published = DeviceMeters.chimneyReadings(chimney, temperature, pressure, flow, texts);

        for (var kind : List.of(BoundaryFigure.Kind.STEEL_CHIMNEY, BoundaryFigure.Kind.BRICK_CHIMNEY)) {
            var rows = BoundaryOverview.waitingRows(kind, temperature, pressure, flow, texts);
            assertEquals(1, rows.size());
            var group = assertInstanceOf(Column.Group.class, rows.getFirst());
            assertEquals("device_group.readings", group.title());
            var pending = group.rows().stream().map(row -> assertInstanceOf(Column.Reading.class, row)).toList();
            assertEquals(published.stream().map(DeviceColumn.Meter::key).toList(),
                    pending.stream().map(Column.Reading::label).toList());
            assertEquals(List.of("kg/h", "kg/h", "K", "m/s", "%", "bar"),
                    pending.stream().map(Column.Reading::unit).toList());
            assertTrue(pending.stream().allMatch(reading -> reading.value().equals("—")));
            assertTrue(published.stream().noneMatch(reading -> reading.value().equals("—")));
        }
    }

    @Test void aDeviceWithNoSnapshotOrLocalTypeStillHasAReadingsGroup() {
        var rows = BoundaryOverview.waitingRows(null, TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL,
                FlowRateUnit.PER_MINUTE, (key, args) -> key);
        var group = assertInstanceOf(Column.Group.class, rows.getFirst());
        assertEquals(1, group.rows().size());
        assertEquals("overview.waiting", assertInstanceOf(Column.Paragraph.class, group.rows().getFirst()).text());
    }

    @Test void fluidStatusKeepsOperatingClausesAroundAnExtrapolationNotice(){
        String running="DUTY INSUFFICIENT / STEADY: 90 s; release to air";
        String notice="; outside data range: Methane liquid viscosity extrapolated below 90.69 K (+2 more)";
        String alarms=" / CONTROL_CONFLICT: holding last accepted opening / NO POWER";
        assertEquals(running,FluidStatus.forDisplay(running+notice,InformationDetail.NORMAL));
        assertEquals(running+alarms,FluidStatus.forDisplay(running+notice+alarms,InformationDetail.NORMAL));
        assertEquals(running+notice+alarms,FluidStatus.forDisplay(running+notice+alarms,InformationDetail.DETAILED));
        String held="HELD (phases): pump inlet dry";
        assertEquals(held,FluidStatus.forDisplay(held,InformationDetail.NORMAL));
    }

    @Test void sharedDeviceFramesFitThePlayersSmallestGuiWindow(){
        for(int width=320;width<=1600;width+=7)for(int height=240;height<=900;height+=31){
            assertTrue(FluidGuiLayout.imageWidth(width)<=width-16);
            assertTrue(FluidGuiLayout.imageHeight(height)<=height-16);
            assertTrue(FluidGuiLayout.doorView(height)>0);
        }
    }
    @Test void switchingUnitsPreservesUntouchedSiAndConvertsEditedValues() {
        double exact=101325.123456789;var pressure=new NumericDraft(exact,PressureUnit.KILOPASCAL);
        for(int cycle=0;cycle<100;cycle++)for(var unit:PressureUnit.values()){pressure=pressure.in(unit);assertEquals(Double.doubleToRawLongBits(exact),Double.doubleToRawLongBits(pressure.si()));}
        pressure=pressure.in(PressureUnit.BAR);pressure.text("2.5");assertEquals(250000,pressure.si());assertEquals(.25,pressure.in(PressureUnit.MEGAPASCAL).value());
        var flow=new NumericDraft(.0123456789,FlowRateUnit.PER_SECOND);
        for(int i=0;i<100;i++){flow=flow.in(FlowRateUnit.PER_MINUTE).in(FlowRateUnit.PER_HOUR).in(FlowRateUnit.PER_SECOND);assertEquals(.0123456789,flow.si());}
        // The flow key steps per second, per minute, per hour (owner: "add a min between s and h").
        assertEquals(FlowRateUnit.PER_MINUTE,FlowRateUnit.PER_SECOND.next());assertEquals(FlowRateUnit.PER_SECOND,FlowRateUnit.PER_SECOND.next().next().next());
        assertEquals(60,FlowRateUnit.PER_MINUTE.display(1),1e-12);
        var temp=new NumericDraft(298.123456789,TemperatureUnit.CELSIUS);assertEquals(298.123456789,temp.in(TemperatureUnit.KELVIN).in(TemperatureUnit.CELSIUS).si());
        flow.text("NaN");var invalid=flow;assertThrows(IllegalArgumentException.class,()->invalid.in(FlowRateUnit.PER_HOUR));assertEquals("NaN",flow.text());
    }
    @Test void everyPressureUnitRetainsGaugeResolutionAndItsOwnLabel() {
        assertEquals("101325.0 Pa",PressureUnit.PASCAL.format(101325));assertEquals("101.3250 kPa",PressureUnit.KILOPASCAL.format(101325));
        assertEquals("1.013250 bar",PressureUnit.BAR.format(101325));assertEquals("0.1013250 MPa",PressureUnit.MEGAPASCAL.format(101325));
        assertEquals("0.0 Pa",PressureUnit.PASCAL.format(-.04));assertEquals("—",PressureUnit.BAR.format(Double.NaN));
        assertEquals(PressureUnit.PASCAL,PressureUnit.PASCAL.next().next().next().next());
    }
    @Test void phaseBasesUseActualPhaseAmountsAndOnlyDefinedCrystalMoles() {
        var ice=new SolidMaterial("icheme:ice","1",900,2000,new SolidMaterial.Crystal("Water",0));
        var sand=new SolidMaterial("icheme:sand","1",2000,1000);
        var solids=new SolidInventory(List.of(new SolidInventory.Population(ice,new ParticleSize(".001"),.018),new SolidInventory.Population(sand,new ParticleSize(".001"),.2)));
        var components=List.of("Nitrogen","Water");var weights=List.of(.028,.018);double[][] moles={{1,0},{0,2},{3,1}};double[] volumes={.1,.2,.7};
        assertArrayEquals(new double[]{.1,.2,.7,.00012},PhaseRatioBasis.VOLUME.amounts(volumes,moles,solids,components,weights),1e-12);
        assertArrayEquals(new double[]{.028,.036,.102,.218},PhaseRatioBasis.MASS.amounts(volumes,moles,solids,components,weights),1e-12);
        assertArrayEquals(new double[]{1,2,4,1},PhaseRatioBasis.MOLAR.amounts(volumes,moles,solids,components,weights),1e-12);
        assertTrue(PhaseRatioBasis.MOLAR.excludesCustomSolids(solids));assertFalse(PhaseRatioBasis.MASS.excludesCustomSolids(solids));
        assertEquals(PhaseRatioBasis.VOLUME,PhaseRatioBasis.VOLUME.next().next().next());
        assertThrows(IllegalArgumentException.class,()->PhaseRatioBasis.MASS.amounts(volumes,moles,solids,components,List.of(.028,0.0)));
    }
    @Test void sharedControlsFitEverySupportedScreenWidth() {
        for(int width=300;width<=790;width++){
            var footer=FluidGuiLayout.footer(width);assertEquals(6,footer.size());int end=4;
            for(var slot:footer){assertTrue(slot.x()>=end+6);assertTrue(slot.width()>=32);end=slot.x()+slot.width();assertTrue(end<=width-10);}
            // The display keys' strip stands clear of Apply and inside the door's edge, under the divider (height - 49).
            for(int i=2;i<6;i++)assertEquals(40,footer.get(i).width());
            var strip=FluidGuiLayout.softKeys(width,254);var apply=footer.get(1);
            assertTrue(strip.x()>=apply.x()+apply.width()+4);assertTrue(strip.right()<=width-5);assertTrue(strip.y()>254-47&&strip.bottom()<=254-4);
            for(int count=1;count<=4;count++)for(var slot:FluidGuiLayout.tabs(width,count)){assertTrue(slot.x()>=10);assertTrue(slot.x()+slot.width()<=width-10);}
        }
    }
    /**
     * The Control tab's columns (HEAT_GUI_PLAN.md section 2; layout C, GUI_TOOLKIT_PLAN.md section 10) at every supported
     * width: the drawing keeps at least 100 px (a third of the design grid); from about 460 px two columns, each at least
     * 120 px with 12 px between them, else one column of 150 to 240 px; the scrollbar after them, inside the screen.
     */
    @Test void theControlTabsColumnsFitEverySupportedScreenWidth() {
        boolean split=false;
        for(int width=300;width<=790;width++){
            var c=FluidGuiLayout.control(width);
            assertTrue(c.drawingRight()-10>=100,"drawing at "+width);
            assertTrue(c.leftX()>=c.drawingRight()+10,"the columns right of the drawing at "+width);
            if(c.split()){
                split=true;
                assertTrue(c.leftWidth()>=120&&c.rightWidth()>=FluidGuiLayout.SPLIT_MIN,"two columns at "+width);
                assertEquals(c.leftX()+c.leftWidth()+12,c.rightX());
            }else{
                assertTrue(c.rightWidth()>=150&&c.rightWidth()<=240,"one column at "+width);
                assertEquals(c.leftX(),c.rightX());
                assertTrue(!split,"two columns from some width on, at "+width);
            }
            assertTrue(c.scrollX()>=c.rightX()+c.rightWidth()&&c.scrollX()+8<=width-6,"scrollbar at "+width);
        }
        assertTrue(FluidGuiLayout.control(464).split(),"two columns at 464 px: the 480 by 270 GUI");
        assertThrows(IllegalArgumentException.class,()->FluidGuiLayout.control(299));
    }
}
