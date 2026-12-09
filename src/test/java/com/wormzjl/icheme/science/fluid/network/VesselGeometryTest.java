package com.wormzjl.icheme.science.fluid.network;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class VesselGeometryTest {
    @Test void independentTenPercentHeightReferences(){
        var drum=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,0,0);
        assertEquals(.32041532283655283,drum.heightAt(.1*drum.capacity()),1e-12);
        var sphere=VesselGeometry.round(VesselGeometry.Form.SPHERE,4,0,0,0);
        assertEquals(.7832004226363669,sphere.heightAt(.1*sphere.capacity()),1e-12);
    }
    @Test void everyProfileIsMonotoneAndRoundTripsIncludingBootAndEndpoints(){
        for(var g:List.of(VesselGeometry.prism(3,2),VesselGeometry.round(VesselGeometry.Form.CYLINDER,4,3,0,0),
                VesselGeometry.round(VesselGeometry.Form.SPHERE,4,0,0,0),
                VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,2,6,0,0),
                VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,0,0),
                VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7),
                VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_CYLINDER,2.4,6,0,0),
                VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_CYLINDER,2.4,6,0,0).withInternals(0,1.8,.522),
                VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,1.5,4.8,0,0).withInternals(.075,1.0125,.324))){
            double previous=-Double.MAX_VALUE;
            for(int i=0;i<=1000;i++){double volume=g.capacity()*i/1000,h=g.heightAt(volume);assertTrue(h>=previous);assertEquals(volume,g.volumeAt(h),1e-12*g.capacity());previous=h;}
            assertEquals(g.capacity(),g.volumeAt(g.height()),1e-12*g.capacity());
        }
    }
    @Test void bootWeirIsAHeightThresholdAndIncludesBootVolume(){
        var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
        assertEquals(0,g.heightAt(g.bootCapacity()),1e-12);
        assertEquals(2.0/3,g.heightAt(g.weirVolume()),1e-12);
        assertTrue(g.weirVolume()>g.bootCapacity());
        assertNotEquals(g.capacity()/3,g.weirVolume(),1e-3);
        assertTrue(g.heightAt(.5*g.bootCapacity())<0);
    }
    /** The head stands over the body bottom, the node's elevation; the boot below is the line below its nozzle. */
    @Test void bootHeadStandsOverTheBodyBottom(){
        var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
        assertEquals(0,g.head(g.bootCapacity(),1000*g.bootCapacity(),0,0),1e-9,"a full boot adds nothing over the body bottom");
        double weir=g.weirVolume();
        assertEquals(PassiveStepSolver.GRAVITY*1000*g.weirHeight(),g.head(weir,1000*weir,0,0),1e-6);
        double water=g.volumeAt(.5),top=g.volumeAt(1.2);
        assertEquals(PassiveStepSolver.GRAVITY*(1000*.5+800*.7),g.head(water,1000*water,top-water,800*(top-water)),1e-6);
        double inBoot=g.volumeAt(-.2),oil=g.volumeAt(.4);
        assertEquals(PassiveStepSolver.GRAVITY*800*.4,g.head(inBoot,1000*inBoot,oil-inBoot,800*(oil-inBoot)),1e-6,"only the layer above the body bottom counts");
    }
    /**
     * Internals (batch 2026-12-09-boiler-revision, D3): a 2.4 m by 6 m flat cylinder whose internals take 0.522 of its volume
     * below 0.75 D (a shell boiler's furnace and tubes). They take 0.42 of the cylinder, leaving 15.75 m³ of the 27.14 m³; below
     * their band the vessel is as without them, inside it the fluid has 0.478 of each slice, above it the internals' whole
     * volume is out. The section is the slope of the volume. Without internals (share 0) the vessel is the plain one.
     */
    @Test void internalsTakeTheirShareOfTheBand(){
        var plain=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_CYLINDER,2.4,6,0,0);
        var g=plain.withInternals(0,1.8,.522);
        double cylinder=Math.PI*2.4*2.4/4*6;
        assertEquals(cylinder,plain.capacity(),1e-12*cylinder,"a flat cylinder's volume, no heads");
        assertEquals(2.4,plain.height());
        assertTrue(plain.lying()&&g.lying());
        assertEquals(cylinder-.522*plain.volumeAt(1.8),g.capacity(),1e-12*cylinder);
        assertEquals(.42,(cylinder-g.capacity())/cylinder,1e-3,"the internals take 0.42 of the cylinder");
        assertEquals(.478*plain.volumeAt(1.2),g.volumeAt(1.2),1e-12*cylinder,"inside the band, 0.478 of the plain vessel's volume");
        assertEquals(plain.volumeAt(2.1)-.522*plain.volumeAt(1.8),g.volumeAt(2.1),1e-12*cylinder,"above it, the internals' whole volume out");
        for(double h:new double[]{.3,1.2,1.79,1.81,2.2}){
            double dh=1e-6,slope=(g.volumeAt(h+dh)-g.volumeAt(h-dh))/(2*dh);
            assertEquals(slope,g.planArea(h),1e-5*plain.planArea(h),"the section is the volume's slope at "+h);
        }
        assertEquals(plain.vapourSection(2.0),g.vapourSection(2.0),1e-12,"over the internals the gas has the whole segment");
        assertTrue(g.vapourSection(1.5)<plain.vapourSection(1.5),"under their top the internals stand in the gas's way");
        assertEquals(plain,plain.withInternals(0,0,0),"share 0 is no internals");
        assertTrue(g.internals());assertFalse(plain.internals());
        // The capacity check extends to the internals: the form's volume less theirs, nothing else.
        assertThrows(IllegalArgumentException.class,()->new VesselGeometry(VesselGeometry.Form.HORIZONTAL_CYLINDER,cylinder,2.4,2.4,6,0,0,false,0,1.8,.522));
        assertThrows(IllegalArgumentException.class,()->plain.withInternals(0,2.5,.5),"internals over the top");
        assertThrows(IllegalArgumentException.class,()->plain.withInternals(1,1,.5),"an empty band");
        assertThrows(IllegalArgumentException.class,()->plain.withInternals(0,1,1),"internals that fill their band");
        assertThrows(IllegalArgumentException.class,()->VesselGeometry.prism(3,2).withInternals(0,1,.5),"a prism has none");
        assertThrows(IllegalArgumentException.class,()->new VesselGeometry(VesselGeometry.Form.HORIZONTAL_CYLINDER,cylinder,2.4,2.4,6,0,0,false,0,1,0),"no share, no band");
    }
    @Test void invalidAndDamagedGeometryRefuses(){
        assertThrows(IllegalArgumentException.class,()->new VesselGeometry(VesselGeometry.Form.SPHERE,1,2,2,0,0,0));
        assertThrows(IllegalArgumentException.class,()->VesselGeometry.prism(Double.NaN,1));
    }
    @Test void onlyADrumHasADemister(){
        assertThrows(IllegalArgumentException.class,()->VesselGeometry.prism(3,2).withDemister(true));
        assertThrows(IllegalArgumentException.class,()->VesselGeometry.round(VesselGeometry.Form.CYLINDER,2,3,0,0).withDemister(true));
        assertThrows(IllegalArgumentException.class,()->VesselGeometry.round(VesselGeometry.Form.SPHERE,2,0,0,0).withDemister(true));
        var standing=VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,2,4,0,0);
        assertFalse(standing.demister());
        var padded=standing.withDemister(true);
        assertTrue(padded.demister());assertNotEquals(standing,padded);
        assertEquals(standing.capacity(),padded.capacity());assertEquals(standing.height(),padded.height());
        assertTrue(VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7).withDemister(true).demister());
    }
}
