package com.busbooking;

import static org.assertj.core.api.Assertions.assertThat;

import com.busbooking.dto.HealthResponse;
import com.busbooking.service.HealthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class BusBookingApplicationTests {

    @Autowired
    private HealthService healthService;

    @Test
    void contextLoadsAndFlywayRunsSuccessfully() {
        HealthResponse health = healthService.getHealth();
        assertThat(health.status()).isEqualTo("UP");
        assertThat(health.database().status()).isEqualTo("UP");
        assertThat(health.dataMode()).isEqualTo("SAMPLE");
    }
}
