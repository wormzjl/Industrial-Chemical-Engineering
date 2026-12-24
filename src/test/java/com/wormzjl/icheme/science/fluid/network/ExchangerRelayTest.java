package com.wormzjl.icheme.science.fluid.network;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The relay's science (batch 2026-10-27-heat-exchanger-design, plan section 5.2, W3): the quasi-steady wall and the plan. */
class ExchangerRelayTest {
    /** A stream of constant heat capacity 4180 J/kgK and film {@code film} from 250 to 450 K. */
    private static HeatCurve liquid(double film){return HeatCurve.of(List.of(new double[]{0,250,film},new double[]{4180*200,450,film}));}
    private static HeatSide side(double area,double film){var wall=new double[8];java.util.Arrays.fill(wall,300);return new HeatSide(area,new HeatCurve.Films(film,film,film),wall,0,0,1,1);}
    private static double h(double temperature){return 4180*(temperature-250);}

    /**
     * Plan section 5.1: N = 8 cells is within 0.9 % of exact counterflow up to NTU 5 at Cr 0.5. Two liquids of constant heat
     * capacity, films 2000 W/m²K on 10 m² each (UA 10 kW/K), 2 kg/s at 400 K against 4 kg/s at 300 K: NTU 1.2, Cr 0.5.
     */
    @Test void theWallOfTwoLiquidsGivesCounterflowWithinTheCellsError() {
        var hot=new ExchangerRelay.Stream(liquid(2000),h(400),2,side(10,2000),true);
        var cold=new ExchangerRelay.Stream(liquid(2000),h(300),4,side(10,2000),false);
        var wall=ExchangerRelay.wall(hot,cold,null);
        assertTrue(wall.converged(),"converged in "+wall.sweeps()+" sweeps");
        double[] reversed=new double[8];for(int k=0;k<8;k++)reversed[k]=wall.temperatures()[7-k];
        double given=2*(h(400)-ExchangerRelay.outlet(hot,wall.temperatures()));
        double taken=4*(ExchangerRelay.outlet(new ExchangerRelay.Stream(cold.curve(),cold.inlet(),cold.massFlow(),cold.law(),true),reversed)-h(300));
        assertEquals(given,taken,1e-3*given,"what the hot side gives the cold side takes");
        double ntu=10_000/(2*4180.),cr=.5,e=Math.exp(-ntu*(1-cr)),exact=(1-e)/(1-cr*e)*2*4180*100;
        assertEquals(exact,given,.009*exact,"within the 8 cells' error of exact counterflow");
        for(int k=1;k<8;k++)assertTrue(wall.temperatures()[k]<wall.temperatures()[k-1],"the wall falls along the hot stream");
        assertEquals(1,ExchangerRelay.wall(hot,cold,wall.temperatures()).sweeps(),"a converged wall is kept as it is");
    }
    /**
     * W4 (plan section 6): a controlled side's bypass and wall are solved together at the slice start, so the quasi-steady
     * exchanger as planned meets the set point: the cold stream of the counterflow case held at 315 K, where it reaches
     * 331 K without a bypass (NTU 1.2, Cr 0.5). The plan's cost is printed.
     */
    @Test void theBypassAndTheWallMeetTheSetPointTogether() {
        var control=new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,315,0,1);
        var own=new HeatSide(10,new HeatCurve.Films(2000,2000,2000),side(10,2000).wall(),0,0,1,1,control,HeatControl.Limit.NONE);
        var cold=new ExchangerRelay.Stream(liquid(2000),h(300),4,own,true);
        var hot=new ExchangerRelay.Stream(liquid(2000),h(400),2,side(10,2000),false);
        var read=new ExchangerRelay.Read(null,false,0,5,0);
        var planned=ExchangerRelay.plan(own,cold,hot,read,5);
        assertTrue(planned.bypass()>0&&planned.bypass()<1,"bypass "+planned.bypass());assertEquals(HeatControl.Limit.NONE,planned.limit());
        var through=new ExchangerRelay.Stream(cold.curve(),cold.inlet(),cold.massFlow(),planned,true);
        var wall=ExchangerRelay.wall(through,hot,null);
        double mixed=h(300)+planned.withInputs(wall.temperatures(),planned.bypass(),0,1).heat(cold.curve(),cold.inlet(),4)/4;
        assertEquals(h(315),mixed,.02*4180,"the quasi-steady exchanger at the planned bypass meets 315 K within the wall's tolerance");
        long start=System.nanoTime();int runs=50;for(int i=0;i<runs;i++)ExchangerRelay.plan(own,cold,hot,read,5);
        System.out.printf(java.util.Locale.ROOT,"controlled plan from a cold wall: %.3f ms; again from its own wall: same bypass %b%n",(System.nanoTime()-start)/1e6/runs,
                ExchangerRelay.plan(planned,cold,hot,read,5).bypass()==planned.bypass());
    }
    /** Plan section 5.2: a side without flow takes no give-back; a side whose partner is still moves no heat in its cells,
     * takes the whole due and keeps its outlet between the two inlet temperatures. */
    @Test void thePlanMovesNothingWithoutFlowAndGivesBackWithinTheInlets() {
        var own=side(10,2000).withInputs(new double[]{350,350,350,350,350,350,350,350},0,0);
        var partner=new ExchangerRelay.Stream(liquid(2000),h(300),4,side(10,2000),false);
        var still=new ExchangerRelay.Stream(liquid(2000),h(400),0,own,true);
        var planned=ExchangerRelay.plan(own,still,partner,new ExchangerRelay.Read(null,false,1e6,5,0),5);
        assertEquals(0,planned.giveBack(),"no flow, no give-back");
        assertEquals(350,planned.wallTemperature(0),1e-9,"it keeps its last wall");
        var outside=own.withInputs(new double[]{250,298,299,350,399,401,450,500},0,0);
        assertArrayEquals(new double[]{300,300,300,350,399,400,400,400},ExchangerRelay.plan(outside,new ExchangerRelay.Stream(liquid(2000),h(400),0,outside,true),partner,new ExchangerRelay.Read(null,false,0,5,0),5).wall(),1e-9,"held between the two inlets");
        var flowing=new ExchangerRelay.Stream(liquid(2000),h(400),2,own,true);
        var stopped=ExchangerRelay.plan(own,flowing,partner,new ExchangerRelay.Read(null,true,-1e5,5,0),5);
        assertEquals(0,stopped.active(),"a stopped partner: its cells move nothing");
        assertEquals(-1e5/5,stopped.heat(flowing.curve(),flowing.inlet(),2),1e-6*1e5,"the whole due given back over the slice: "+stopped);
        var clamped=ExchangerRelay.plan(own,flowing,partner,new ExchangerRelay.Read(null,true,-1e9,5,0),5);
        assertEquals(h(300),flowing.inlet()+clamped.heat(flowing.curve(),flowing.inlet(),2)/2,1e-6,"a give-back stops at the partner's inlet temperature");
        var owed=ExchangerRelay.plan(own,flowing,partner,new ExchangerRelay.Read(null,true,1e6,5,0),5);
        assertEquals(0,owed.heat(flowing.curve(),flowing.inlet(),2),1e-9,"a hot stream is not heated past its own inlet");
    }
    /**
     * Fault 98 of batch 2026-12-23-test-world-hydroprocessing: a hydrocracker's effluent left its exchanger at -107 °C, between
     * streams at 40 and 325 °C. The heat it owed was bounded as the slice began; in the slice its inlet cooled and its flow
     * fell. At any inlet and flow of the slice the outlet stays between the stream's own inlet and the other side's.
     */
    @Test void theHeatInTransitNeverTakesAnOutletPastTheOtherStream() {
        var own=side(10,2000);var curve=liquid(2000);
        var cold=new ExchangerRelay.Stream(liquid(2000),h(300),4,side(10,2000),false);
        for(boolean stopped:new boolean[]{true,false}) for(double due:new double[]{-1e9,1e9}) {
            double start=due<0?430:310;var other=due<0?cold:new ExchangerRelay.Stream(liquid(2000),h(420),4,side(10,2000),false);double end=due<0?300:420;
            var planned=ExchangerRelay.plan(own,new ExchangerRelay.Stream(curve,h(start),14,own,true),other,new ExchangerRelay.Read(null,stopped,due,20,0),20);
            assertEquals(end,planned.bound(),"the other stream's inlet bounds it");
            for(double inlet:new double[]{430,400,350,310,300,290})for(double flow:new double[]{14,1.3,.01}) {
                double out=curve.temperatureAt(h(inlet)+planned.heat(curve,h(inlet),flow)/flow);
                double wall=stopped?inlet:due<0?planned.coldestWall():planned.hottestWall();
                assertTrue(out>=Math.min(Math.min(inlet,end),wall)-1e-6&&out<=Math.max(Math.max(inlet,end),wall)+1e-6,"stopped "+stopped+", due "+due+", inlet "+inlet+" K, "+flow+" kg/s: outlet "+out+" K");
            }
        }
    }
    /**
     * U-400's E-402 (fault 44 of batch 2026-12-23-test-world-hydroprocessing): effluent with a film fifty times the hydrogen's. Its
     * network was rebuilt, so its flow was not known as the slice began, and it flowed all the same. It gives what it gave the slice
     * before; against a wall at the hydrogen's inlet it gave eight times that, which overheated the hydrogen for 600 ticks.
     */
    @Test void aSideWhoseFlowIsNotKnownGivesWhatItGaveBefore() {
        var effluent=side(170,5000);var hydrogen=new ExchangerRelay.Stream(liquid(200),h(326),3.6,side(170,200),false);
        var read=new ExchangerRelay.Read(null,false,0,20,0);
        var hot=new ExchangerRelay.Stream(liquid(5000),h(430),29,effluent,true);
        var before=ExchangerRelay.plan(effluent,hot,hydrogen,read,20);
        double given=before.heat(hot.curve(),hot.inlet(),29);
        assertTrue(given<-5e5,"the exchanger works: "+given);
        var unknown=ExchangerRelay.plan(before,new ExchangerRelay.Stream(liquid(5000),h(430),0,before,true),hydrogen,read,20);
        assertEquals(given,unknown.heat(hot.curve(),hot.inlet(),29),1e-9*Math.abs(given),"over a slice that began on no known flow");
        double[] inlet=new double[8];java.util.Arrays.fill(inlet,326);
        assertTrue(before.withInputs(inlet,0,0).heat(hot.curve(),hot.inlet(),29)<5*given,"what a wall at the hydrogen's inlet took");
    }
    /**
     * W4 (batch 2026-11-10-column-failure-modes): a column's heating side, a reboiler's tubes, gives the heat it owes the
     * column over the slice, no further than keeps its outlet at the floor (the bottoms plus the approach); the rest stays
     * owed. The cooling read is the same law with the other sign: its outlet stops at the ceiling.
     */
    @Test void aColumnsHeatingSideGivesItsDueDownToTheFloor() {
        var own=side(10,2000);
        var hot=new ExchangerRelay.Stream(liquid(2000),h(400),2,own,true);
        var read=ExchangerRelay.Read.heating(-1e5,5,350,4e4);
        assertTrue(read.gives());assertEquals(-4e4,read.heatRate(),0.,"the heat it is asked to give, negative");
        var planned=ExchangerRelay.plan(own,hot,null,read,5);
        assertEquals(-1e5/5,planned.heat(hot.curve(),hot.inlet(),2),1e-6*1e5,"the whole due over the slice, given");
        var deep=ExchangerRelay.plan(own,hot,null,ExchangerRelay.Read.heating(-1e8,5,350,4e4),5);
        assertEquals(h(350),hot.inlet()+deep.heat(hot.curve(),hot.inlet(),2)/2,1e-6,"a debt past the floor: the outlet stops at the floor");
        var cold=new ExchangerRelay.Stream(liquid(2000),h(340),2,own,true);
        assertEquals(0,ExchangerRelay.plan(own,cold,null,read,5).heat(cold.curve(),cold.inlet(),2),1e-9,"a stream under the floor gives nothing");
        var cooling=ExchangerRelay.Read.column(1e8,5,350,4e4);
        assertFalse(cooling.gives());
        var water=new ExchangerRelay.Stream(liquid(2000),h(300),2,own,true);
        assertEquals(h(350),water.inlet()+ExchangerRelay.plan(own,water,null,cooling,5).heat(water.curve(),water.inlet(),2)/2,1e-6,"the water's outlet stops at its ceiling");
    }
    /**
     * L5 of batch 2026-11-17-column-cold-feed: a pumparound cooler's water takes the heat the column owes it no faster than
     * its wall moves it from the pumparound's own stream. Water 2 kg/s at 300 K, the draw liquid 4 kg/s at 400 K (both
     * 4180 J/kgK), 2e5 W owed over the slice (2e5 W x 5 s), ceiling 350 K. On an oversized surface (1000 m²) the wall could
     * move 836 kW: the ceiling's read stands, bit for bit. On 1 m² of films 2000 W/m²K (UA 1 kW/K, NTU 0.12, Cr 0.5) it
     * moves about 92 kW, UA times its log-mean difference: the water takes that and the rest stays owed. Without the stream
     * (the read before L5) the same surface takes the whole due.
     */
    @Test void aPumparoundCoolerTakesNoMoreThanItsWallMovesFromTheDraw() {
        double due=1e6,seconds=5;var draw=new ExchangerRelay.ColumnStream(liquid(2000),h(400),4);
        var big=side(1000,2000);var water=new ExchangerRelay.Stream(liquid(2000),h(300),2,big,true);
        var ceiling=ExchangerRelay.plan(big,water,null,ExchangerRelay.Read.column(due,seconds,350,0),seconds);
        var bounded=ExchangerRelay.plan(big,water,null,ExchangerRelay.Read.column(due,seconds,350,0,draw),seconds);
        assertEquals(ceiling,bounded,"an oversized surface: the ceiling's read, bit for bit");
        assertEquals(due/seconds,ceiling.heat(water.curve(),water.inlet(),2),1e-6*due,"the whole due over the slice");
        var small=side(1,2000);var narrow=new ExchangerRelay.Stream(liquid(2000),h(300),2,small,true);
        double taken=ExchangerRelay.plan(small,narrow,null,ExchangerRelay.Read.column(due,seconds,350,0,draw),seconds).heat(narrow.curve(),narrow.inlet(),2);
        double hotOut=400-taken/(4*4180.),coldOut=300+taken/(2*4180.),a=hotOut-300,b=400-coldOut,lmtd=(b-a)/Math.log(b/a);
        assertTrue(taken<.6*due/seconds,"a short surface takes less than its due: "+taken+" W");
        assertEquals(1000*lmtd,taken,.02*taken,"UA times the log-mean difference: "+taken+" W");
        assertEquals(due/seconds,ExchangerRelay.plan(small,narrow,null,ExchangerRelay.Read.column(due,seconds,350,0),seconds).heat(narrow.curve(),narrow.inlet(),2),
                1e-6*due,"no stream, the read before L5: the ceiling alone, the whole due on the same surface");
    }
    /**
     * A kettle in steam service (steam generation batch, WP5, plan section 3.4): its tubes read the boiler's drum as a bath at
     * T_sat whose film is the boiling film behind the scale, 1/(1/h_boil + R). A liquid of 4180 J/kgK, 2 kg/s at 400 K, through
     * 10 m² of tube films 2000 W/m²K, against a bath at 350 K: clean (h_boil 5000, R 0) UA = 10/(1/2000 + 1/5000) = 14286 W/K;
     * at R 5e-4 m²K/W the bath film is 1429 W/m²K and UA = 8333 W/K. The heat follows C ΔT (1 − exp(−UA/C)) within the cells'
     * error (C 8360 W/K: 342.4 and 263.9 kW), the planned UA is the series sum exactly, and the side takes no give-back.
     */
    @Test void aBathWhoseFilmHoldsAScaleMovesLessHeatByItsSeriesResistance() {
        var own=side(10,2000);var stream=new ExchangerRelay.Stream(liquid(2000),h(400),2,own,true);
        var read=new ExchangerRelay.Read(null,false,0,0,0);
        double c=2*4180.;
        for(double r:new double[]{0,5e-4}) {
            double film=1/(1/5000.+r),ua=10/(1/2000.+1/film);
            var bath=new ExchangerRelay.Bath(350,film);
            var planned=ExchangerRelay.plan(own,stream,bath,read);
            double heat=-planned.heat(stream.curve(),stream.inlet(),2),expected=c*50*(1-Math.exp(-ua/c));
            assertEquals(expected,heat,.01*expected,"R "+r+": C dT (1 - exp(-UA/C)), UA "+ua+" W/K");
            assertEquals(ua,planned.conductance().ua(),1e-9*ua,"R "+r+": the planned UA is the tubes' film in series with the bath's");
            assertEquals(0,planned.giveBack(),0.,"a bath takes the heat in transit itself: the side gives none back");
        }
        var clean=ExchangerRelay.plan(own,stream,new ExchangerRelay.Bath(350,5000),read).heat(stream.curve(),stream.inlet(),2);
        var scaled=ExchangerRelay.plan(own,stream,new ExchangerRelay.Bath(350,1/(1/5000.+5e-4)),read).heat(stream.curve(),stream.inlet(),2);
        assertTrue(Math.abs(scaled)<.8*Math.abs(clean),"the scale cuts the duty: "+scaled+" against "+clean+" W");
    }
}
