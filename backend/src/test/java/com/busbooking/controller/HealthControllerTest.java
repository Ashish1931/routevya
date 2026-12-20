package com.busbooking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.busbooking.dto.HealthResponse;
import com.busbooking.dto.HealthResponse.DatabaseStatus;
import com.busbooking.service.HealthService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HealthControllerTest {

    @Test
    void returnsOkWhenServiceIsUp() {
        HealthService service = mock(HealthService.class);
        when(service.getHealth()).thenReturn(new HealthResponse(
                "UP", "Bus Booking Platform", "SAMPLE",
                new DatabaseStatus("UP", "MySQL"), Instant.now()
        ));

        ResponseEntity<HealthResponse> response = new HealthController(service).health();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo("UP");
    }

    @Test
    void returnsServiceUnavailableWhenServiceIsDegraded() {
        HealthService service = mock(HealthService.class);
        when(service.getHealth()).thenReturn(new HealthResponse(
                "DEGRADED", "Bus Booking Platform", "SAMPLE",
                new DatabaseStatus("DOWN", "unavailable"), Instant.now()
        ));

        ResponseEntity<HealthResponse> response = new HealthController(service).health();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().database().status()).isEqualTo("DOWN");
    }
}
