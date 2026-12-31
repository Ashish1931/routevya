package com.busbooking.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.busbooking.controller.BookingController;
import com.busbooking.exception.GlobalExceptionHandler;
import com.busbooking.service.BookingDraftService;
import com.busbooking.service.BookingRetrievalService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ProductionLoggingConfigTest {

    @Test
    void prodYamlDisablesHibernateJdbcErrorLoggingAndSeedLocations() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load("application-prod", new ClassPathResource("application-prod.yml"));
        assertThat(sources).isNotEmpty();

        PropertySource<?> prod = sources.get(0);
        assertThat(prod.getProperty("spring.jpa.properties.hibernate.jdbc.log.errors")).isEqualTo(false);
        assertThat(prod.getProperty("spring.jpa.show-sql")).isEqualTo(false);
        assertThat(prod.getProperty("spring.flyway.locations[0]")).isEqualTo("classpath:db/migration");
        assertThat(prod.getProperty("spring.flyway.locations[1]")).isNull();
        assertThat(prod.getProperty("app.sample-seed.refresh-enabled")).isEqualTo(false);
        assertThat(prod.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(prod.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(prod.getProperty("springdoc.api-docs.enabled")).isEqualTo(false);
        assertThat(prod.getProperty("springdoc.swagger-ui.enabled")).isEqualTo(false);
    }

    @Test
    void baseYamlAndTestYamlDoNotDisableHibernateJdbcErrorLogging() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        PropertySource<?> base = loader.load("application", new ClassPathResource("application.yml")).get(0);
        PropertySource<?> test = loader.load("application-test", new ClassPathResource("application-test.yml")).get(0);

        assertThat(base.getProperty("spring.jpa.properties.hibernate.jdbc.log.errors")).isNull();
        assertThat(test.getProperty("spring.jpa.properties.hibernate.jdbc.log.errors")).isNull();
        assertThat(base.getProperty("springdoc.api-docs.enabled")).isNull();
        assertThat(base.getProperty("springdoc.swagger-ui.enabled")).isNull();
        assertThat(test.getProperty("springdoc.api-docs.enabled")).isNull();
        assertThat(test.getProperty("springdoc.swagger-ui.enabled")).isNull();
    }

    @Test
    void prodGlobalExceptionHandlerDoesNotLogSensitiveExceptionMessagesOrStackTrace() throws Exception {
        String sensitiveToken = "secret-plaintext-token-01234567890123456789";
        String sensitiveHash = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        String sensitiveEmail = "private.user@example.com";

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            BookingDraftService draftService = mock(BookingDraftService.class);
            BookingRetrievalService retrievalService = mock(BookingRetrievalService.class);
            RuntimeException nested = new RuntimeException(
                    "Duplicate entry '" + sensitiveHash + "' email=" + sensitiveEmail
            );
            when(retrievalService.getCurrentDraft(anyString()))
                    .thenThrow(new IllegalStateException("Leak " + sensitiveToken, nested));

            MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BookingController(draftService, retrievalService))
                    .setControllerAdvice(new GlobalExceptionHandler(prodEnv))
                    .addInterceptors(new BookingNoStoreInterceptor())
                    .build();

            MvcResult result = mockMvc.perform(get("/api/v1/bookings/current")
                            .header(BookingController.BOOKING_TOKEN_HEADER, sensitiveToken))
                    .andExpect(status().isInternalServerError())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.status", is(500)))
                    .andExpect(jsonPath("$.message", is("An unexpected error occurred.")))
                    .andExpect(jsonPath("$.errorRef", notNullValue()))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(sensitiveToken, sensitiveHash, sensitiveEmail);

            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage())
                    .contains("IllegalStateException")
                    .contains("RuntimeException")
                    .contains("ref=")
                    .doesNotContain(sensitiveToken, sensitiveHash, sensitiveEmail);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void nonProdGlobalExceptionHandlerRetainsDiagnosticsWithThrowable() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");

        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            GlobalExceptionHandler handler = new GlobalExceptionHandler(devEnv);
            handler.handleUnexpected(new IllegalStateException("dev diagnostic message"));

            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getThrowableProxy()).isNotNull();
            assertThat(event.getFormattedMessage()).contains("ref=");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
