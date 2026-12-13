package com.example.ros_adapter;

import com.example.ros_adapter.dto.OrderDTO;
import com.example.ros_adapter.listener.RosAdapterListener;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RosAdapterUnitTests {
    @Test
    void constructsJsonRequestAndIncludesExpectedVehicleAndApiFields() {
        Map<String, Object> request = RosAdapterListener.buildVendorRequest(
                new OrderDTO("ORD-1", "CLI-1", "42 Galle Road"));

        assertEquals("ORD-1", request.get("orderId"));
        assertEquals("CLI-1", request.get("clientId"));
        assertEquals("42 Galle Road", request.get("deliveryAddress"));
        assertEquals("MINIMIZE_TRANSIT_TIME", request.get("optimizationGoal"));
        assertEquals(List.of("VAN-CMB-01", "VAN-CMB-04", "TRUCK-WP-02"), request.get("availableVehicles"));
    }

    @Test
    void rejectsMissingFields() {
        assertThrows(IllegalArgumentException.class, () -> RosAdapterListener.buildVendorRequest(null));
        assertThrows(IllegalArgumentException.class,
                () -> RosAdapterListener.buildVendorRequest(new OrderDTO("ORD-1", "", "")));
    }
}
