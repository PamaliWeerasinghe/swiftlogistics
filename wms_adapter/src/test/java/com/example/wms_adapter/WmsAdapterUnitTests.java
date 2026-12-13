package com.example.wms_adapter;

import com.example.wms_adapter.dto.OrderDTO;
import com.example.wms_adapter.listener.WmsAdapterListener;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WmsAdapterUnitTests {
    @Test
    void formatsOutboundDispatchPayload() {
        String command = WmsAdapterListener.formatDispatchCommand(
                new OrderDTO("ORD-1", "CLI-1", "42 Galle Road"));
        assertEquals("WMS_DISPATCH|ORD-1|CLI-1|1|42 Galle Road\n", command);
    }

    @Test
    void parsesAckAndRejectsErrorOrUnexpectedResponses() {
        assertEquals("ALLOCATED", WmsAdapterListener.parseResponse("ACK|ALLOCATED"));
        assertThrows(IllegalArgumentException.class, () -> WmsAdapterListener.parseResponse("ERR|NO_STOCK"));
        assertThrows(IllegalArgumentException.class, () -> WmsAdapterListener.parseResponse(null));
        assertThrows(IllegalArgumentException.class, () -> WmsAdapterListener.parseResponse("UNKNOWN"));
    }

    @Test
    void rejectsNullOrIncompleteOrders() {
        assertThrows(IllegalArgumentException.class, () -> WmsAdapterListener.formatDispatchCommand(null));
        assertThrows(IllegalArgumentException.class,
                () -> WmsAdapterListener.formatDispatchCommand(new OrderDTO("ORD-1", "", "")));
    }
}
