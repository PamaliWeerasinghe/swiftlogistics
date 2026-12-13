package com.example.route_driver;

import com.example.route_driver.controller.RouteDriverController;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RouteDriverUnitTests {
    @Test
    void acceptsAllDeliveryStatusTransitions() {
        assertTrue(RouteDriverController.isValidDeliveryStatus("IN_TRANSIT"));
        assertTrue(RouteDriverController.isValidDeliveryStatus("DELIVERED"));
        assertTrue(RouteDriverController.isValidDeliveryStatus("FAILED_ATTEMPT"));
        assertFalse(RouteDriverController.isValidDeliveryStatus(null));
        assertFalse(RouteDriverController.isValidDeliveryStatus("PICKED_UP"));
    }

    @Test
    void invalidStatusReturnsBadRequestAndNullPayloadDoesNotCrash() {
        RouteDriverController controller = new RouteDriverController();
        assertEquals(400, controller.updateDeliveryStatus("ORD-1", new HashMap<>()).getStatusCode().value());
        assertEquals(400, controller.updateDeliveryStatus("ORD-1", null).getStatusCode().value());
        assertEquals(404, controller.updateDeliveryStatus("UNKNOWN", Map.of("status", "DELIVERED")).getStatusCode().value());
    }
}
