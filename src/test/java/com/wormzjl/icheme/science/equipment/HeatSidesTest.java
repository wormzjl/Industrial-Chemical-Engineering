package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.fluid.network.ConvectionCoil;
import com.wormzjl.icheme.science.fluid.network.FiredCoil;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The passages of a unit's heat sides (batch 2026-10-27-heat-exchanger-design, work package W2, plan section 5.1). */
class HeatSidesTest {
    private static final double WATER_DENSITY=998,WATER_VISCOSITY=1.0e-3;

    @Test void manyChannelsLoseWhatOneLosesAtItsShareOfTheFlow() {
        var one=new PipeResistance.Geometry(12,.0148,HeatSides.TUBE_ROUGHNESS,8);
        var many=one.withChannels(630);
        for(double flow:new double[]{.01,1,50,163}) {
            var single=PipeResistance.evaluate(one,flow/630,WATER_DENSITY,WATER_VISCOSITY);var whole=PipeResistance.evaluate(many,flow,WATER_DENSITY,WATER_VISCOSITY);
            assertEquals(single.pressureDrop(),whole.pressureDrop(),1e-12*single.pressureDrop());
            assertEquals(single.massFlowDerivative()/630,whole.massFlowDerivative(),1e-12*whole.massFlowDerivative());
            assertEquals(single.reynolds(),whole.reynolds(),1e-9*single.reynolds());
        }
        assertEquals(630*one.area(),many.area(),1e-15);
        // One channel is the pipe it always was: the same doubles.
        assertEquals(PipeResistance.evaluate(new PipeResistance.Geometry(10,.05,.000045,0),.1,1000,.001),PipeResistance.evaluate(new PipeResistance.Geometry(10,.05,.000045,0,1),.1,1000,.001));
        assertThrows(IllegalArgumentException.class,()->one.withChannels(0));
    }
    /** Plan section 5.1's example, shell 1 m and tubes 6 m: about 4 kPa at 50 kg/s of water (0.46 m/s), about 35 kPa at the design velocity of 1.5 m/s. */
    @Test void theExampleExchangersTubeSideLosesWhatThePlanStates() {
        var tubes=HeatSides.tubePassage(1,6);
        assertEquals(630,tubes.channels());assertEquals(12,tubes.length());
        assertEquals(.46,50/(WATER_DENSITY*tubes.area()),.01);
        assertEquals(4000,PipeResistance.evaluate(tubes,50,WATER_DENSITY,WATER_VISCOSITY).pressureDrop(),400);
        double design=1.5*WATER_DENSITY*tubes.area();
        assertEquals(163,design,2);
        assertEquals(35000,PipeResistance.evaluate(tubes,design,WATER_DENSITY,WATER_VISCOSITY).pressureDrop(),3500);
        var shell=HeatSides.shellPassage(1,6);
        assertEquals(.1,shell.area(),.001);assertEquals(15,shell.length());
    }
    @Test void anExchangerHasATubeAndAShellSideOnTheTubeSurface() {
        var shape=EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER,1,6,EquipmentShape.Heading.SOUTH,2);
        var sides=HeatSides.of(shape);
        assertEquals(2,sides.size());
        assertEquals(HeatSides.Side.TUBE,sides.get(0).side());assertEquals(HeatSides.Side.SHELL,sides.get(1).side());
        for(var side:sides)assertEquals(450,side.area(),1e-9);
        assertEquals(EquipmentShape.Role.TUBE_INLET,sides.get(0).inlet());assertEquals(EquipmentShape.Role.SHELL_OUTLET,sides.get(1).outlet());
        assertTrue(shape.fluidDevice());
        // One node per side, each at its first inlet's cell; the first is the structure's fluid cell.
        var cells=ShapeRasterizer.fluidCells(shape);
        assertEquals(2,cells.size());assertNotEquals(cells.get(0),cells.get(1));assertEquals(cells.getFirst(),ShapeRasterizer.fluidCell(shape));
    }
    /**
     * A kettle (W7, plan section 8): one heat side, its tubes over the bundle's surface, and its shell a vessel, a lying drum
     * 1.6 bundles across over its 0.9 L + 0.3 m cylinder, registered after the tubes at its lowest inside cell.
     */
    @Test void aKettleHasItsTubesAndItsShellIsAVessel() {
        for(var shape:new EquipmentShape[]{EquipmentShape.unit(EquipmentShape.Kind.KETTLE,1,6,EquipmentShape.Heading.SOUTH,2),EquipmentShape.unit(EquipmentShape.Kind.KETTLE,.5,2,EquipmentShape.Heading.EAST,2),
                EquipmentShape.unit(EquipmentShape.Kind.KETTLE,2,10,EquipmentShape.Heading.NORTH,2)}) {
            var sides=HeatSides.of(shape);
            assertEquals(1,sides.size(),shape.toString());assertEquals(HeatSides.Side.TUBE,sides.getFirst().side());
            assertEquals(UnitRatings.tubeSurface(shape.diameter(),shape.tangentLength()),sides.getFirst().area(),1e-9);
            assertTrue(HeatSides.pool(shape.kind())&&shape.fluidDevice());
            double dk=UnitRatings.kettleShell(shape.diameter()),length=.9*shape.tangentLength()+.3;
            assertEquals(Math.PI*dk*dk*length/4+Math.PI*dk*dk*dk/12,shape.volume(),1e-9,shape.toString());assertEquals(dk,shape.levelHeight(),1e-12);
            var cells=ShapeRasterizer.fluidCells(shape);
            assertEquals(2,cells.size());assertNotEquals(cells.get(0),cells.get(1));
            assertTrue(ShapeRasterizer.layout(shape).shell().contains(cells.get(1)),"the pool's node is a shell cell: "+shape);
            for(var port:ShapeRasterizer.ports(shape))if(shape.nozzles().get(port.nozzle()).role().name().startsWith("TUBE_"))
                assertNotEquals(cells.get(1),port.cell(),"the pool's node is none of its tubes' cells: "+shape);
        }
        // Batch 2026-12-25-amine-absorption, L1: a 1.75 m shell's pool to the top of its bundle, 0.05 to 0.675 of the diameter, less the tubes' 0.324 of the band.
        var shell=HeatSides.kettleShell(1,6);double low=.05*shell.diameter(),high=.675*shell.diameter();
        assertEquals(shell.volumeAt(high)-.324*(shell.volumeAt(high)-shell.volumeAt(low)),HeatSides.kettlePool(shell),1e-9);
        assertTrue(HeatSides.kettlePool(shell)>.45*shell.capacity()&&HeatSides.kettlePool(shell)<.55*shell.capacity(),"about half of the shell");
        assertNull(HeatSides.heatSide(HeatSides.Unit.KETTLE,HeatSides.Side.SHELL,56,0,0,5,null),"a kettle's shell has no passage law: its pool rides on its vessel");
        assertNotNull(HeatSides.heatSide(HeatSides.Unit.KETTLE,HeatSides.Side.TUBE,56,0,0,5,null));
    }
    /**
     * A steam kettle (batch 2026-12-09-boiler-revision, D1 to D3): one dimension, its shell's diameter. Over the seven bundles
     * the row shows the shells 0.75 to 3.25 m and the tubes follow at 3.1 shells, 3, 4, 5, 7, 8, 9 and 10 m; the stored size
     * stays the bundle. In reboiler service the kettle keeps its two rows. Its bundle lies on the shell's bottom, its lowest tubes
     * 0.05 Ds up; in steam service its drum holds the bundle's band (0.05 to 0.675 Ds at 0.324), in reboiler service its pool
     * keeps its volume.
     */
    @Test void aSteamKettleHasOneDimensionAndItsBundleOnTheBottom() {
        var design=UnitDesign.of(EquipmentShape.Kind.KETTLE);
        var steam=EquipmentShape.Service.STEAM_GENERATOR;var reboiler=EquipmentShape.Service.REBOILER;
        var shells=new java.util.ArrayList<String>();var tubes=new java.util.ArrayList<Integer>();
        for(double bundle:design.sizes()){shells.add(design.sizeText(bundle,steam));tubes.add(design.defaultLength(bundle,steam));
            assertTrue(design.defaultLength(bundle,steam)>=design.minLength(bundle),"the tubes within the range at "+bundle);}
        assertEquals(java.util.List.of("0.75","1.25","1.5","2.0","2.5","2.75","3.25"),shells);
        assertEquals(java.util.List.of(3,4,5,7,8,9,10),tubes);
        // Steam service from the 1.25 m shell (the main thread's option 2 under the owner's decision D); reboiler from the least.
        assertEquals(.75,design.minSize(steam));assertEquals("1.25",design.sizeText(design.minSize(steam),steam));
        assertEquals(.75,design.snap(.5,steam));assertEquals(.75,design.step(.75,-1,steam));assertEquals(1,design.step(.75,1,steam));
        assertEquals(design.minSize(),design.minSize(reboiler));assertEquals(.5,design.snap(.5,reboiler));
        assertEquals("kettle_shell",design.sizeRow(steam));assertNull(design.lengthRow(steam));assertTrue(design.fixedProportions(steam));
        assertEquals("bundle",design.sizeRow(reboiler));assertEquals("tubes",design.lengthRow(reboiler));assertFalse(design.fixedProportions(reboiler));
        assertEquals(design.defaultLength(1),design.defaultLength(1,reboiler));
        assertEquals(.05*1.5,HeatSides.kettleBundleBottom(1.5),1e-15);
        var kettle=EquipmentShape.unit(EquipmentShape.Kind.KETTLE,1,5,EquipmentShape.Heading.NORTH,2);
        var pool=kettle.fluidGeometry();assertFalse(pool.internals(),"a reboiler's pool keeps its volume");
        var drum=kettle.withService(steam).fluidGeometry();
        assertTrue(drum.internals());assertEquals(.075,drum.internalsLow(),1e-12);assertEquals(.075+1.5/1.6,drum.internalsHigh(),1e-12);
        assertEquals(HeatSides.KETTLE_TUBE_SHARE,drum.internalsShare());
        assertEquals(drum.capacity(),kettle.withService(steam).volume(),1e-12);assertTrue(drum.capacity()<pool.capacity());
    }
    /**
     * Plan section 4: an air cooler's process stream sees air at 25 °C through UA_eff = C (1 − e^(−UA/C)) per m² of bundle
     * face: 2.44 (liquid and condensing: both process films 5000 W/m²K since decision D15, the liquid 2.15 at 2000 before)
     * and 0.43 (gas) kW/K with the fans running; natural draught, a quarter of the air and its film, leaves 0.65, 0.65 and
     * 0.29 (the liquid 0.63 before).
     */
    @Test void anAirCoolersFilmsAreTheAirsEffectiveConductancePerPhase() {
        double[][] perFace={{2435.7,2435.7,426.3},{650.5,650.5,293.3}};
        for(int fans=1;fans>=0;fans--) {
            var films=HeatSides.airFilms(fans);double[] expected=perFace[1-fans];
            assertEquals(expected[0],5*films.wallLiquid(),.5);assertEquals(expected[1],5*films.wallTwoPhase(),.5);assertEquals(expected[2],5*films.wallGas(),.5);
        }
        assertThrows(IllegalArgumentException.class,()->HeatSides.airFilms(1.5));
        // The largest bay, warm water at 85 °C in 25 °C air with every tube meeting fresh air: about 1.78 MW (1.6 MW on the
        // 2000 W/m²K liquid film before decision D15; plan section 4).
        assertEquals(1.78e6,HeatSides.airFilms(1).wallLiquid()*5*12.2*60,.05e6);
    }
    /** An air cooler bank has one process side over 5 m² of bare tube per m² of face, the bays' tubes in one pass each. */
    @Test void anAirCoolerHasOneProcessSideOverItsBaysTubes() {
        var bay=EquipmentShape.unit(EquipmentShape.Kind.AIR_COOLER,3,6,EquipmentShape.Heading.SOUTH,4);
        var sides=HeatSides.of(bay);
        assertEquals(1,sides.size());var side=sides.getFirst();
        assertEquals(HeatSides.Side.PROCESS,side.side());assertEquals(EquipmentShape.Role.PROCESS_INLET,side.inlet());assertEquals(EquipmentShape.Role.PROCESS_OUTLET,side.outlet());
        double face=UnitRatings.bundleFace(3,6);
        assertEquals(5*face,side.area(),1e-9);
        // 174 tubes of 21.2 mm bore, 6 m, two header turns: water at 1.5 m/s loses about 10 kPa.
        assertEquals(174,side.passage().channels());assertEquals(6,side.passage().length());
        double design=1.5*WATER_DENSITY*side.passage().area();
        assertEquals(10000,PipeResistance.evaluate(side.passage(),design,WATER_DENSITY,WATER_VISCOSITY).pressureDrop(),2000);
        assertEquals(1,ShapeRasterizer.fluidCells(bay).size());assertTrue(bay.fluidDevice());
        // Fan power at full speed, 1 kW per m² of face, and by the fan laws an eighth of it at half speed.
        assertEquals(1000*face,HeatSides.fanPower(side.area(),1),1e-6);assertEquals(125*face,HeatSides.fanPower(side.area(),.5),1e-6);
        assertEquals(0,HeatSides.fanPower(side.area(),0));
        assertInstanceOf(com.wormzjl.icheme.science.fluid.network.AirCooled.class,HeatSides.heatSide(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,side.area(),1,0),"an air cooler's side has its own law, its fans the actuator (W4)");
        assertNull(HeatSides.heatSide(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,450,0,0),"an exchanger's side waits for its partner (W3)");
    }
    /**
     * A fired heater (W6, plan section 4): a convection and a radiant coil, 30 % and 70 % of the datasheet duty at 15 and
     * 35 kW/m² of bare tube. The radiant coil fires towards the set point up to its share; the convection coil takes the
     * flue gas it leaves over 54.9 W/m²K (F1), each naming the other.
     */
    @Test void aFiredHeatersCoilsShareItsDatasheetDuty() {
        for(var shape:new EquipmentShape[]{EquipmentShape.unit(EquipmentShape.Kind.VERTICAL_HEATER,4,8,EquipmentShape.Heading.NORTH,3),
                EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER,6,12,EquipmentShape.Heading.WEST,3)}) {
            var sides=HeatSides.of(shape);double duty=1e6*UnitRatings.heaterDuty(shape.kind(),shape.diameter(),shape.tangentLength());
            assertEquals(2,sides.size());assertTrue(shape.fluidDevice());
            var convection=sides.get(0);var radiant=sides.get(1);
            assertEquals(HeatSides.Side.CONVECTION,convection.side());assertEquals(EquipmentShape.Role.CONVECTION_INLET,convection.inlet());assertEquals(EquipmentShape.Role.CONVECTION_OUTLET,convection.outlet());
            assertEquals(HeatSides.Side.RADIANT,radiant.side());assertEquals(EquipmentShape.Role.RADIANT_INLET,radiant.inlet());assertEquals(EquipmentShape.Role.RADIANT_OUTLET,radiant.outlet());
            assertEquals(.3*duty,HeatSides.coilDuty(HeatSides.Side.CONVECTION,convection.area(),1),1e-9*duty);
            assertEquals(.7*duty,HeatSides.coilDuty(HeatSides.Side.RADIANT,radiant.area(),1),1e-9*duty);
            // Two coil nodes, then the burners at the fuel nozzle (batch 2026-11-09-furnace-fuel-power).
            var cells=ShapeRasterizer.fluidCells(shape);assertEquals(3,cells.size());assertEquals(3,new java.util.HashSet<>(cells).size());
            var fuel=ShapeRasterizer.ports(shape).stream().filter(p->shape.nozzles().get(p.nozzle()).role()==HeatSides.BURNER_ROLE).findFirst().orElseThrow();
            assertEquals(fuel.cell(),cells.getLast());assertTrue(HeatSides.burners(shape.kind()));
            var radiantCoil=assertInstanceOf(FiredCoil.class,HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.RADIANT,radiant.area(),1,573.15,7,null));
            assertEquals(573.15,radiantCoil.setTemperature());assertEquals(.7*duty,radiantCoil.duty(),1e-9*duty);assertEquals(7,radiantCoil.partner());
            var convectionCoil=assertInstanceOf(ConvectionCoil.class,HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.CONVECTION,convection.area(),0,573.15,8,null));
            assertEquals(54.9*convection.area(),convectionCoil.conductance(),1e-9*duty);assertEquals(8,convectionCoil.radiant());assertEquals(0,convectionCoil.flue(),"no flue gas until planned");
        }
        assertEquals(6.29e6,1e6*UnitRatings.heaterDuty(EquipmentShape.Kind.VERTICAL_HEATER,4,8),1e4);
        // A 10 MW heater's radiant coil: one pass of 380 m, about 1 bar of oil at 2 m/s; 40 MW takes five passes.
        var coil=HeatSides.heaterPassage(200,10);
        assertEquals(1,coil.channels());assertEquals(379,coil.length(),1);
        double oil=750;
        assertEquals(1e5,PipeResistance.evaluate(coil,2*oil*coil.area(),oil,1e-3).pressureDrop(),2e4);
        assertEquals(5,HeatSides.heaterPassage(800,40).channels());
    }
}
