package com.busbooking.service;

import com.busbooking.config.AppProperties;
import com.busbooking.dto.HealthResponse;
import com.busbooking.dto.HealthResponse.DatabaseStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    private static final Logger log = LoggerFactory.getLogger(HealthService.class);
    private static final int VALIDATION_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;
    private final AppProperties appProperties;

    public HealthService(DataSource dataSource, AppProperties appProperties) {
        this.dataSource = dataSource;
        this.appProperties = appProperties;
    }

    public HealthResponse getHealth() {
        DatabaseStatus dbStatus = checkDatabase();
        String overallStatus = "UP".equals(dbStatus.status()) ? "UP" : "DEGRADED";

        return new HealthResponse(
                overallStatus,
                appProperties.name(),
                appProperties.dataMode(),
                dbStatus,
                Instant.now()
        );
    }

    private DatabaseStatus checkDatabase() {
        try (Connection connection = dataSource.getConnection()) {
            boolean valid = connection.isValid(VALIDATION_TIMEOUT_SECONDS);
            if (!valid) {
                return new DatabaseStatus("DOWN", "unknown");
            }
            String product = connection.getMetaData().getDatabaseProductName();
            return new DatabaseStatus("UP", product);
        } catch (SQLException ex) {
            log.warn("Database health check failed: SQLState={}", ex.getSQLState());
            return new DatabaseStatus("DOWN", "unavailable");
        }
    }
}
