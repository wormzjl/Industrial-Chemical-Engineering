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
    private static final FluidDeviceSpec.Boiler KETTLE=new FluidDeviceSpec.Boiler(60,0,FluidDeviceSpec.Heater.PROCESS,10e5,10.2e5,3000e-6,1);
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
}
