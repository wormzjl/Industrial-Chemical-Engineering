package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import org.junit.jupiter.api.Test;

/**
 * Batch review F14 and F5: an island vessel and a cut unit never turn into each other in place (the edit is refused, a
 * service change is a rebuild); a unit port's clamp is booked as its MINT record, so the world's closure stays exact.
 */
final class UnitServiceEditTest {
    private static final FluidDeviceSpec.Boiler KETTLE=new FluidDeviceSpec.Boiler(60,0,FluidDeviceSpec.Heater.PROCESS,10e5,10.2e5,3000e-6,true);
    private static final PhysicalFluidTopology.Device DEVICE=PhysicalFluidTopology.Device.builder(5,new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0),Kind.RESERVOIR,
            PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).build();

    @Test void aVesselAndACutUnitNeverTurnIntoEachOtherInPlace(){
        var vessel=FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG);var boiler=vessel.withBoiler(KETTLE);var desalter=vessel.withGridArea(4);
        for(var pair:new FluidDeviceSpec[][]{{vessel,boiler},{vessel,desalter},{boiler,vessel},{desalter,vessel}}) {
            var old=new WorldTopologyLedger.Registration(DEVICE,pair[0],3);
            var refused=assertThrows(IllegalArgumentException.class,()->Placement.refuseUnitChange(old,DEVICE,pair[1]));
            assertTrue(refused.getMessage().contains("a service change is a rebuild"),refused.getMessage());
        }
        // A vessel's and a unit's own edits pass.
        assertDoesNotThrow(()->Placement.refuseUnitChange(new WorldTopologyLedger.Registration(DEVICE,vessel,3),DEVICE,vessel.withBreached(true)));
        assertDoesNotThrow(()->Placement.refuseUnitChange(new WorldTopologyLedger.Registration(DEVICE,boiler,3),DEVICE,vessel.withBoiler(KETTLE.withSet(12e5))));
    }

    @Test void aClampIsBookedAsItsPortsMintRecord(){
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        int n=ledger.snapshot().constructed().moles().length;
        double[] held=new double[n],given=new double[n],minted=new double[n];held[0]=2;given[0]=2.5;given[1]=-1;
        int[] overdrawn={0};
        double clamped=PortAccounts.take(held,given,(i,was,g)->overdrawn[0]++,minted);
        assertEquals(.5,clamped,1e-15);assertEquals(.5,minted[0],1e-15);assertEquals(0,minted[1]);assertEquals(1,overdrawn[0]);assertEquals(0,held[0]);
        ledger.minted(minted);
        double[] back=PortAccounts.back(new double[]{-3,.25});
        assertArrayEquals(new double[]{0,.25},back,0);
        var reversed=new double[n];reversed[1]=back[1];ledger.minted(reversed);
        var constructed=ledger.snapshot().constructed().moles();
        assertEquals(.5,constructed[0],1e-15,"the overdraw's moles, constructed");
        assertEquals(.25,constructed[1],1e-15,"the reversed void's moles, constructed");
        long version=ledger.version();ledger.minted(new double[n]);
        assertEquals(version,ledger.version(),"an empty record books nothing");
    }

    /**
     * A generator booking's entries below 0 are what flowed out of the island back into the port: they return into its
     * account, with the tags the tag pass booked into the port (follow-up of batch review F5). Arithmetic: the account's change
     * is the booking's negative, component by component; its energy falls by the booking's signed energy; its tags lose the
     * gift's and gain the return's. No clamp, no mint.
     */
    @Test void aGeneratorsReturnIsCreditedToItsAccount(){
        var model=new EventPathWorld().model;var tags=model.tagModel();int n=model.components().size(),salts=tags.indexOf("dissolved_salts"),water=model.components().indexOf("Water"),other=water==0?1:0;
        double[] held=new double[n];held[water]=10;held[other]=1;
        var kept=tags.defaults(held);var kg=kept.kg();kg[salts][water]+=.02;kept=tags.set(kg);
        double[] booking=new double[n];booking[water]=4;booking[other]=-.75;
        var out=new double[tags.tagCount()][n];out[salts][water]=.005;var in=new double[tags.tagCount()][n];in[salts][other]=.001;
        double[] before=held.clone();var minted=new double[n];int[] overdrawn={0};
        var gift=PortAccounts.give(held,5e5,kept,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,booking,1.2e5,null,tags.set(out),tags.set(in),tags,model.components(),model.molecularWeights(),(i,was,g)->overdrawn[0]++,minted);
        for(int i=0;i<n;i++)assertEquals(before[i]-booking[i],gift.held()[i],1e-15*Math.max(1,before[i]),"component "+i+": the account less the booking");
        assertEquals(.75,gift.back(),0);assertEquals(.75,gift.returned()[other],0);assertEquals(4,gift.given()[water],0);
        assertEquals(5e5-1.2e5,gift.energy(),0,"the booking's signed energy");
        assertEquals(0,gift.clamped());assertEquals(0,overdrawn[0]);for(double m:minted)assertEquals(0,m);
        var after=gift.tags().kg();
        for(int t=0;t<tags.tagCount();t++)for(int c=0;c<n;c++)assertEquals(kg[t][c]-out[t][c]+in[t][c],after[t][c],1e-18,"tag "+t+" on "+c);
    }

    /**
     * The same through a running boiler ({@link BoilerOperationTest}'s rig): a blowdown booking that gives water and takes
     * nitrogen back. The account changes by exactly the booking's negative in moles, energy and tags (the island's side is
     * the booking), RETURNED counts it, nothing is minted or clamped, and the account as of the booking's start is what it
     * was before the booking (its log carries the return).
     */
    @Test void aRunningBoilersGeneratorReturnClosesItsAccount(){
        var w0=new EventPathWorld();double cap=BoilerOperationTest.capacity(w0);
        var rig=BoilerOperationTest.rig(BoilerOperationTest.SMALL,.8*cap,java.util.Set.of(),true,BoilerOperationTest.TDS,2000e-6);
        var w=rig.w;w.runTo(3000);var cut=w.boilers;var nozzle=BoilerCut.Nozzle.BLOWDOWN;
        long node=BoilerCut.identity(rig.id,nozzle,true);
        var island=w.coordinator.snapshots().stream().filter(s->s.graph().reservoirs().stream().anyMatch(r->r.id()==node)).findFirst().orElseThrow();
        var own=w.coordinator.model(island.id()).components();var world=w.model.components();var tags=w.model.tagModel();
        int water=world.indexOf("Water"),nitrogen=world.indexOf("Nitrogen"),ownWater=own.indexOf("Water"),ownNitrogen=own.indexOf("Nitrogen");
        assertTrue(ownWater>=0&&ownNitrogen>=0,"the blowdown island carries water and nitrogen: "+own);
        var h=cut.unit(rig.id).held(nozzle);var held=h.account().moles();double energy=h.account().energy();var kept=cut.tagsOf(h);
        assertTrue(held[water]>0,"the blowdown account holds water: "+held[water]);
        long start=w.ledger.onlineTick(),end=start+100;
        var was=cut.asOf(rig.id,nozzle,start);
        double gave=.25*held[water],back=.5,joule=3e3;
        var moles=new double[own.size()];moles[ownWater]=gave;moles[ownNitrogen]=-back;
        var ownTags=w.coordinator.model(island.id()).tagModel();int salts=ownTags.indexOf("dissolved_salts");
        var out=new double[ownTags.tagCount()][own.size()];var in=new double[ownTags.tagCount()][own.size()];
        out[salts][ownWater]=.25*kept.get(tags.indexOf("dissolved_salts"),water);in[salts][ownNitrogen]=1e-4;
        var transfer=new com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer(node,moles,joule,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,0,
                com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE);
        var exchange=com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE;
        var result=new com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result(island.graph(),5,new double[0],1,0,0,java.util.List.of(transfer),java.util.Map.of(),java.util.List.of(),new double[0],new double[0],java.util.List.of(),java.util.List.of(),java.util.Map.of(),
                java.util.List.of(new com.wormzjl.icheme.science.fluid.network.TagTransport.Boundary(node,exchange,ownTags.set(out),1),new com.wormzjl.icheme.science.fluid.network.TagTransport.Boundary(node,exchange,ownTags.set(in),-1)));
        long returned=cut.returned(),overdrawn=cut.overdrawn();double clamped=cut.clamped();var constructed=w.ledger.snapshot().constructed().moles();
        cut.booked(island.id(),island.graph(),start,end,result);
        var a=cut.unit(rig.id).held(nozzle);var after=a.account().moles();var tagsAfter=cut.tagsOf(a).kg();var tagsBefore=kept.kg();
        for(int i=0;i<world.size();i++){double expect=held[i]-(i==water?gave:i==nitrogen?-back:0);assertEquals(expect,after[i],1e-12*Math.max(1,held[i]),world.get(i)+": the account less the booking");}
        assertEquals(energy-joule,a.account().energy(),1e-9*Math.max(1,Math.abs(energy)),"the account's energy less the booking's");
        int ws=tags.indexOf("dissolved_salts");
        for(int t=0;t<tags.tagCount();t++)for(int c=0;c<world.size();c++) {
            double expect=tagsBefore[t][c]-(t==ws&&c==water?out[salts][ownWater]:0)+(t==ws&&c==nitrogen?in[salts][ownNitrogen]:0);
            assertEquals(expect,tagsAfter[t][c],1e-15+1e-12*Math.abs(expect),"tag "+t+" on "+world.get(c));
        }
        assertEquals(returned+1,cut.returned(),"RETURNED counts the booking");
        assertEquals(overdrawn,cut.overdrawn());assertEquals(clamped,cut.clamped(),0);
        assertArrayEquals(constructed,w.ledger.snapshot().constructed().moles(),0,"nothing minted");
        var as=cut.asOf(rig.id,nozzle,start);
        for(int i=0;i<world.size();i++)assertEquals(was.moles()[i],as.moles()[i],1e-12*Math.max(1,was.moles()[i]),world.get(i)+": the account as of the booking's start");
        assertEquals(was.energy(),as.energy(),1e-9*Math.max(1,Math.abs(was.energy())),"its energy as of the start");
        var tw=was.tags().kg();var ta=as.tags().kg();
        for(int t=0;t<tw.length;t++)for(int c=0;c<tw[t].length;c++)assertEquals(tw[t][c],ta[t][c],1e-15+1e-12*Math.abs(tw[t][c]),"its tag "+t+" on "+world.get(c)+" as of the start");
        // A -1 tag record with no moles back (the tag pass books one with none): the account gains the tags, its log carries
        // them, and the account as of the booking's start is again what it was before it.
        long second=end,secondEnd=second+100;var before2=cut.asOf(rig.id,nozzle,second);var kept2=cut.tagsOf(cut.unit(rig.id).held(nozzle)).kg();
        var given=new double[own.size()];given[ownWater]=.1*gave;
        var tagOnly=new double[ownTags.tagCount()][own.size()];tagOnly[salts][ownWater]=2e-4;
        cut.booked(island.id(),island.graph(),second,secondEnd,new com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result(island.graph(),5,new double[0],1,0,0,
                java.util.List.of(new com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer(node,given,0,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,0,exchange)),
                java.util.Map.of(),java.util.List.of(),new double[0],new double[0],java.util.List.of(),java.util.List.of(),java.util.Map.of(),
                java.util.List.of(new com.wormzjl.icheme.science.fluid.network.TagTransport.Boundary(node,exchange,ownTags.set(tagOnly),-1))));
        assertEquals(returned+1,cut.returned(),"no moles came back: RETURNED does not count it");
        assertEquals(kept2[ws][water]+tagOnly[salts][ownWater],cut.tagsOf(cut.unit(rig.id).held(nozzle)).get(ws,water),1e-15,"the account gains the tags booked into the port");
        var as2=cut.asOf(rig.id,nozzle,second);var b2=before2.tags().kg();var a2=as2.tags().kg();
        for(int i=0;i<world.size();i++)assertEquals(before2.moles()[i],as2.moles()[i],1e-12*Math.max(1,before2.moles()[i]),world.get(i)+": as of the second booking's start");
        for(int t=0;t<b2.length;t++)for(int c=0;c<b2[t].length;c++)assertEquals(b2[t][c],a2[t][c],1e-15+1e-12*Math.abs(b2[t][c]),"tag "+t+" on "+world.get(c)+" as of the second booking's start");
    }

    /**
     * A void's account receives its -1 records, less its +1 records on the account rows only: there a +1 record is a debt
     * that arrived; on any other row it is back flow, which stays in the island.
     */
    @Test void aVoidReceivesItsArrivalAndItsAccountRowsDebts(){
        var tags=new EventPathWorld().model.tagModel();int n=new EventPathWorld().model.components().size(),rows=tags.tagCount();
        int account=-1,plain=-1;for(int t=0;t<rows;t++){if(tags.accountAt(t)&&account<0)account=t;if(!tags.accountAt(t)&&plain<0)plain=t;}
        assertTrue(plain>=0,"a plain row");
        var in=new double[rows][n];var out=new double[rows][n];in[plain][0]=.3;out[plain][0]=.1;
        if(account>=0){in[account][0]=.2;out[account][0]=.05;}
        var got=PortAccounts.arrived(tags,new com.wormzjl.icheme.science.solute.TagSet[]{tags.set(out),tags.set(in)},n).kg();
        assertEquals(.3,got[plain][0],0,"a plain row: the arrival alone");
        if(account>=0)assertEquals(.2-.05,got[account][0],0,"an account row: the arrival less the debt that arrived");
        var none=PortAccounts.arrived(tags,null,n);assertTrue(none.zero(),"no records: nothing");
    }
    /**
     * Batch review G2: a generator's solids by their direction. What left the port (+1) leaves the stock; what came back (-1)
     * joins the account, its crystals melted into the moles at their energy offset and the rest into the stock. The stock,
     * the moles and the energy close exactly.
     */
    @Test void aGeneratorsReturnedSolidsJoinItsAccount(){
        var model=new EventPathWorld().model;var world=model.components();var weights=model.molecularWeights();int n=world.size(),water=world.indexOf("Water");
        var ice=new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial("icheme:ice","1",917,2100,new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial.Crystal("Water",-333550));
        var sand=new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial("icheme:sand","1",2650,830);
        var size=new com.wormzjl.icheme.science.fluid.state.ParticleSize(".001");
        java.util.function.BiFunction<com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial,Double,com.wormzjl.icheme.science.fluid.state.SolidInventory> of=
                (m,kg)->new com.wormzjl.icheme.science.fluid.state.SolidInventory(java.util.List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(m,size,kg)));
        var stock=of.apply(sand,1.);
        double[] held=new double[n];held[water]=10;double[] booking=new double[n];booking[water]=2;
        var solids=new com.wormzjl.icheme.science.fluid.state.SolidInventory[]{of.apply(sand,.3),of.apply(ice,.018).plus(of.apply(sand,.1))};
        var minted=new double[n];
        var gift=PortAccounts.give(held,5e5,null,stock,booking,1e4,solids,null,null,model.tagModel(),world,weights,(i,was,g)->fail("no overdraw"),minted);
        assertEquals(.8,gift.stock().massKg(),1e-15,"the stock: 1 kg less the 0.3 kg given, plus the 0.1 kg of sand back");
        assertEquals(.1,gift.returnedSolids().massKg(),0,"the inert return");
        assertEquals(.018/weights[water],gift.returned()[water],0,"the ice melts into the account's water");
        assertEquals(10-2+.018/weights[water],gift.held()[water],1e-14,"the account's water");
        assertEquals(.018*-333550,gift.returnedEnergy(),0,"the crystals' energy offset (ice lies below liquid water)");
        assertEquals(5e5-1e4+.018*-333550,gift.energy(),1e-9,"the account's energy: the booking's signed energy, and the melting");
        assertTrue(gift.returnedAny());for(double m:minted)assertEquals(0,m);
    }
}
