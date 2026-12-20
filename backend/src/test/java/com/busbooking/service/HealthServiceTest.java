package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.busbooking.config.AppProperties;
import com.busbooking.dto.HealthResponse;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class HealthServiceTest {

    @Test
    void returnsUpWhenDatabaseConnectionIsValid() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");

        AppProperties props = new AppProperties(
                "Bus Booking Platform",
                "SAMPLE",
                new AppProperties.Cors(List.of("http://localhost:5173"))
        );

        HealthResponse response = new HealthService(dataSource, props).getHealth();

        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.service()).isEqualTo("Bus Booking Platform");
        assertThat(response.dataMode()).isEqualTo("SAMPLE");
        assertThat(response.database().status()).isEqualTo("UP");
        assertThat(response.database().product()).isEqualTo("MySQL");
        assertThat(response.timestamp()).isNotNull();
    }

    @Test
    void returnsDegradedWhenDatabaseThrowsExceptionWithoutLeakingDetails() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("Access denied for secret-user", "28000"));

        AppProperties props = new AppProperties(
                "Bus Booking Platform",
                "SAMPLE",
                new AppProperties.Cors(List.of())
        );

        HealthResponse response = new HealthService(dataSource, props).getHealth();

        assertThat(response.status()).isEqualTo("DEGRADED");
        assertThat(response.database().status()).isEqualTo("DOWN");
        assertThat(response.database().product()).isEqualTo("unavailable");
    }
}
