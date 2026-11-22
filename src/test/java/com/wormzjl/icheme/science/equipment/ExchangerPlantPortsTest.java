package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ExchangerPlantPortsTest {
    @Test
    void pairedPortsUseOnlyTheTwoStationTerminalsAndTheOppositePassNozzles() {
        for (var heading : Heading.values())
            for (var configuration : ExchangerType.CATALOG)
                for (var fitted : List.of(ExchangerBypass.TUBE_PAIRED, ExchangerBypass.SHELL_PAIRED)) {
                    var direct = EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, heading, 2)
                            .withExchangerType(configuration);
                    var paired = direct.withExchangerBypass(fitted);
                    var route = ExchangerBypassRoute.of(paired);
                    var ports = ExchangerPlantPorts.of(paired, route);
                    var label = heading + "/" + configuration + "/" + fitted;

                    assertEquals(List.of(Id.T1, Id.T2, Id.S1, Id.S2),
                            ports.stream().map(ExchangerPlantPorts.Port::id).toList(), label);
                    assertEquals(Set.copyOf(route.externalPipeCells(paired)), ports.stream()
                            .map(ExchangerPlantPorts.Port::firstPipe).collect(Collectors.toSet()), label);
                    assertTrue(ports.stream().noneMatch(port -> route.reservedCells().contains(port.firstPipe())), label);

                    var feed = ports.get(fitted.tube() ? 0 : 2);
                    var product = ports.get(fitted.tube() ? 1 : 3);
                    assertEquals(route.feed(), feed.cell(), label);
                    assertEquals(route.product(), product.cell(), label);
                    assertEquals(Face.valueOf(heading.name()), fitted.tube() ? feed.face() : product.face(), label);
                    assertEquals(feed.face().opposite(), product.face(), label);
                    assertTrue(feed.id().inlet(), label);
                    assertFalse(product.id().inlet(), label);

                    var barePorts = ExchangerPlantPorts.of(direct);
                    for (var port : ports) {
                        if (!ExchangerPlantPorts.fitted(paired, port.id()))
                            assertEquals(barePorts.get(port.id().ordinal()), port, label);
                    }
                }
    }

    @Test
    void shellInletAndOutletShareTheirColourAndHaveOppositeDirections() {
        assertTrue(Id.S1.inlet());
        assertFalse(Id.S2.inlet());
        assertEquals(Id.S1.rgb(), Id.S2.rgb());
        assertEquals(Id.T1.rgb(), Id.T2.rgb());
        assertNotEquals(Id.T1.rgb(), Id.S1.rgb());
    }
}
