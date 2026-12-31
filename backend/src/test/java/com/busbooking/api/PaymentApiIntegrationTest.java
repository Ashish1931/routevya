package com.busbooking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.BusBookingApplication;
import com.busbooking.config.BookingExpiryProperties;
import com.busbooking.config.PaymentProperties;
import com.busbooking.controller.BookingController;
import com.busbooking.controller.PaymentController;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusOperator;
import com.busbooking.entity.BusRoute;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.City;
import com.busbooking.entity.Payment;
import com.busbooking.entity.PaymentEvent;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.BusType;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.entity.enums.ScheduleStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
import com.busbooking.repository.BookingPassengerRepository;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusOperatorRepository;
import com.busbooking.repository.BusRepository;
import com.busbooking.repository.BusRouteRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.CityRepository;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.repository.SeatRepository;
import com.busbooking.service.BookingExpirySweepBatchService;
import com.busbooking.service.BookingExpirySweepService;
import com.busbooking.service.payment.BookingConfirmationService;
import com.busbooking.service.payment.PaymentCryptoAndMoney;
import com.busbooking.service.payment.PaymentEventReceiptService;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderEventType;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import com.busbooking.service.payment.SimulatedSandboxPaymentProvider;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@ActiveProfiles("test")
class PaymentApiIntegrationTest {

    static {
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    private static final Instant START_UTC = Instant.parse("2027-01-10T10:00:00Z");

    @TestConfiguration
    static class MutableClockConfig {
        @Bean
        @Primary
        MutableClock testPaymentClock() {
            return new MutableClock(START_UTC);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private MutableClock clock;
    @Autowired private PaymentProperties paymentProperties;
    @Autowired private CityRepository cityRepository;
    @Autowired private BusOperatorRepository operatorRepository;
    @Autowired private BusRepository busRepository;
    @Autowired private BusRouteRepository routeRepository;
    @Autowired private BusScheduleRepository scheduleRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingPassengerRepository passengerRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentEventRepository eventRepository;
    @Autowired private BookingExpirySweepBatchService sweepBatchService;
    @Autowired private PaymentEventReceiptService receiptService;
    @Autowired private BookingConfirmationService confirmationService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper = new ObjectMapper();
    private BusSchedule schedule;
    private Seat l1, l2;

    @BeforeEach
    void setUp() {
        clock.set(START_UTC);
        cleanAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        City pnq = cityRepository.save(new City("PNQ", "Pune", "Maharashtra", true));
        City bom = cityRepository.save(new City("BOM", "Mumbai", "Maharashtra", true));
        BusOperator op = operatorRepository.save(new BusOperator("OP_PAY", "Demo Coach", "Test", true));
        Bus bus = busRepository.save(new Bus(op, "PAY-BUS-1", "Sleeper", BusType.AC_SLEEPER, 2, "[]", true));
        l1 = seatRepository.save(new Seat(bus, "L1", SeatDeck.LOWER, SeatType.SLEEPER, 1, 1));
        l2 = seatRepository.save(new Seat(bus, "L2", SeatDeck.LOWER, SeatType.SLEEPER, 1, 2));
        BusRoute route = routeRepository.save(new BusRoute(pnq, bom, 150, 210, true, true));
        schedule = scheduleRepository.save(new BusSchedule(
                route, bus, java.time.LocalDate.of(2027, 1, 15),
                Instant.parse("2027-01-15T01:30:00Z"),
                Instant.parse("2027-01-15T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
    }

    @AfterEach
    void tearDown() {
        cleanAll();
    }

    private void cleanAll() {
        eventRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingSeatRepository.deleteAll();
        passengerRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.deleteAll();
        scheduleRepository.deleteAll();
        routeRepository.deleteAll();
        busRepository.deleteAll();
        operatorRepository.deleteAll();
        cityRepository.deleteAll();
    }

    @Test
    void completesSimulatedPaymentConfirmsBookingIgnoresClientAmountAndDeduplicatesWebhooks() throws Exception {
        String token = createDraft(l1, "asha@example.com", "+919876543210");

        // Status before any payment attempt -> latestPayment = null, simulated notice present
        mockMvc.perform(get("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.bookingStatus", is("DRAFT")))
                .andExpect(jsonPath("$.simulated", is(true)))
                .andExpect(jsonPath("$.notice", is(SimulatedSandboxPaymentProvider.SIMULATED_NOTICE)))
                .andExpect(jsonPath("$.latestPayment", is(nullValue())));

        // Client attempts to forge amountInr=1.00 -> server ignores it and uses 699.00
        String initPayload = """
                { "paymentMethodHint": "UPI", "amountInr": 1.00, "currency": "USD" }
                """;
        MvcResult initRes = mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initPayload))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.amountInr", is(699.00)))
                .andExpect(jsonPath("$.currency", is("INR")))
                .andExpect(jsonPath("$.simulated", is(true)))
                .andReturn();

        JsonNode initJson = objectMapper.readTree(initRes.getResponse().getContentAsString());
        String paymentRef = initJson.get("paymentRef").asString();
        String providerOrderId = initJson.get("providerOrderId").asString();
        String originalSession = initJson.get("checkoutSession").asString();
        assertThat(originalSession).startsWith("SIM_SES_").doesNotStartWith("REPLAY:");
        assertThat(initJson.get("checkoutSessionStatus").asString()).isEqualTo("READY");

        // Duplicate identical initiation replays 200 OK with same paymentRef and REAL checkoutSession (never REPLAY:...)
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initPayload))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.paymentRef", is(paymentRef)))
                .andExpect(jsonPath("$.providerOrderId", is(providerOrderId)))
                .andExpect(jsonPath("$.checkoutSession", is(originalSession)))
                .andExpect(jsonPath("$.checkoutSessionStatus", is("READY")));

        // Reusing same Idempotency-Key with DIFFERENT request fingerprint -> 409 conflict
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "CARD" }
                                """))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST")));

        // Invalid signature webhook -> 401, zero events persisted, booking remains DRAFT
        String rawWebhook = webhookBody("evt-cap-1", "CAPTURED", paymentRef, providerOrderId, "SIM_PAY_1", 69900L);
        mockMvc.perform(post("/api/v1/payments/webhooks/SIMULATED")
                        .header(SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, "deadbeef")
                        .header(SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, clock.instant().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawWebhook))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("INVALID_WEBHOOK_SIGNATURE")));
        assertThat(eventRepository.count()).isZero();

        // Valid signed CAPTURED webhook confirms booking & seats atomically
        postSignedWebhook(rawWebhook).andExpect(status().isOk());

        Payment payment = paymentRepository.findByPaymentRef(paymentRef).orElseThrow();
        Booking booking = bookingRepository.findById(payment.getBooking().getId()).orElseThrow();
        List<BookingSeat> seats = bookingSeatRepository.findByBooking_Id(booking.getId());
        PaymentEvent event = eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-cap-1").orElseThrow();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getCapturedAtUtc()).isNotNull();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(seats).allMatch(s -> s.getAllocationStatus() == SeatAllocationStatus.CONFIRMED);
        assertThat(event.getProcessingStatus()).isEqualTo(PaymentEventProcessingStatus.PROCESSED);
        assertThat(event.getPayment().getId()).isEqualTo(payment.getId());

        // Duplicate PROCESSED webhook -> 200 OK no-op
        postSignedWebhook(rawWebhook).andExpect(status().isOk());
        assertThat(eventRepository.count()).isEqualTo(1);

        // Stale out-of-order FAILED webhook never downgrades CAPTURED -> IGNORED
        String staleFailed = webhookBody("evt-fail-stale", "FAILED", paymentRef, providerOrderId, "SIM_PAY_1", 69900L);
        postSignedWebhook(staleFailed).andExpect(status().isOk());
        assertThat(paymentRepository.findByPaymentRef(paymentRef).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.CAPTURED);
        assertThat(eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-fail-stale").orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.IGNORED);
    }

    @Test
    void handlesFailedRetryPendingAndLateCaptureAfterExpiryWithoutStealingRebookedSeat() throws Exception {
        String tokenA = createDraft(l1, "first@example.com", "+919111111111");

        // Attempt 1 fails -> retry with new key succeeds in creating Attempt 2 (PENDING)
        JsonNode p1 = initiate(tokenA, "idem-a-1", "UPI");
        postSignedWebhook(webhookBody("evt-a-fail", "FAILED", p1.get("paymentRef").asString(),
                p1.get("providerOrderId").asString(), "SIM_PAY_FAIL", 69900L))
                .andExpect(status().isOk());
        assertThat(paymentRepository.findByPaymentRef(p1.get("paymentRef").asString()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.FAILED);

        JsonNode p2 = initiate(tokenA, "idem-a-2", "UPI");
        String ref2 = p2.get("paymentRef").asString();
        String ord2 = p2.get("providerOrderId").asString();

        // Advance past 15-min hold -> expiry sweep cancels PENDING payment, expires booking A & seat L1
        clock.set(START_UTC.plus(16, ChronoUnit.MINUTES));
        BookingExpirySweepService sweep = new BookingExpirySweepService(
                bookingRepository,
                sweepBatchService,
                new BookingExpiryProperties(true, 60_000L, 0L, 50),
                clock
        );
        sweep.sweepExpiredDrafts();

        Payment cancelledBySweep = paymentRepository.findByPaymentRef(ref2).orElseThrow();
        Booking bookingA = bookingRepository.findById(cancelledBySweep.getBooking().getId()).orElseThrow();
        assertThat(cancelledBySweep.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(bookingA.getStatus()).isEqualTo(BookingStatus.EXPIRED);

        // Customer B books seat L1 cleanly after A expired
        String tokenB = createDraft(l1, "second@example.com", "+919222222222");
        JsonNode pB = initiate(tokenB, "idem-b-1", "UPI");
        Booking bookingB = bookingRepository.findById(
                paymentRepository.findByPaymentRef(pB.get("paymentRef").asString()).orElseThrow().getBooking().getId()
        ).orElseThrow();

        // Late verified CAPTURED webhook arrives for A's cancelled payment!
        postSignedWebhook(webhookBody("evt-a-late-cap", "CAPTURED", ref2, ord2, "SIM_PAY_LATE_A", 69900L))
                .andExpect(status().isOk());

        Payment lateA = paymentRepository.findByPaymentRef(ref2).orElseThrow();
        assertThat(lateA.getStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(lateA.getCapturedAtUtc()).isNotNull();
        assertThat(lateA.getFailureReason()).isEqualTo(BookingConfirmationService.REASON_CAPTURED_AFTER_HOLD_EXPIRY);
        assertThat(bookingRepository.findById(bookingA.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.EXPIRED);

        // Customer B's hold on L1 is completely untouched!
        assertThat(bookingRepository.findById(bookingB.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.DRAFT);
        assertThat(bookingSeatRepository.findByBooking_Id(bookingB.getId()).get(0).getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.HELD);

        // Running expiry sweep again must NEVER overwrite REFUND_PENDING payment
        clock.set(START_UTC.plus(40, ChronoUnit.MINUTES));
        sweep.sweepExpiredDrafts();
        assertThat(paymentRepository.findByPaymentRef(ref2).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.REFUND_PENDING);
    }

    @Test
    void routesAmbiguousCorrelationToNeedsReviewResumesReceivedEventAndEnforcesNoStore() throws Exception {
        String token = createDraft(l1, "corr@example.com", "+919333333333");
        String token2 = createDraft(l2, "corr2@example.com", "+919444444444");
        JsonNode p1 = initiate(token, "idem-c-1", "UPI");
        JsonNode p2 = initiate(token2, "idem-c-2", "UPI");

        // Missing headers & unknown token -> 400 / generic 404 with no-store
        mockMvc.perform(get("/api/v1/bookings/current/payments"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("MISSING_BOOKING_TOKEN")));
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, "bad-token")
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "k1"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("BOOKING_NOT_FOUND")));

        // Contradictory correlation (p1's paymentRef with p2's providerOrderId) -> FAILED_NEEDS_REVIEW
        String contradictory = webhookBody("evt-mismatch", "CAPTURED",
                p1.get("paymentRef").asString(), p2.get("providerOrderId").asString(), "SIM_PAY_X", 69900L);
        postSignedWebhook(contradictory).andExpect(status().isOk());
        assertThat(eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-mismatch").orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW);
        assertThat(paymentRepository.findByPaymentRef(p1.get("paymentRef").asString()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.PENDING);
        assertThat(paymentRepository.findByPaymentRef(p2.get("paymentRef").asString()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.PENDING);

        // Pre-seeded interrupted RECEIVED event (payment_id = NULL) resumes cleanly on retry!
        String ref1 = p1.get("paymentRef").asString();
        String ord1 = p1.get("providerOrderId").asString();
        String rawResume = webhookBody("evt-resume", "CAPTURED", ref1, ord1, "SIM_PAY_RES", 69900L);
        eventRepository.saveAndFlush(new PaymentEvent(
                "SIMULATED", "evt-resume", ref1, ord1, "SIM_PAY_RES",
                "CAPTURED", PaymentCryptoAndMoney.sha256Hex(rawResume.getBytes(StandardCharsets.UTF_8)),
                PaymentEventProcessingStatus.RECEIVED, clock.instant()
        ));
        postSignedWebhook(rawResume).andExpect(status().isOk());
        assertThat(eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-resume").orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.PROCESSED);
        assertThat(paymentRepository.findByPaymentRef(ref1).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.CAPTURED);
    }

    @Test
    void quarantinesConflictingDuplicateWebhookPayloadsAndPreservesEventIntegrity() throws Exception {
        String token = createDraft(l1, "dup@example.com", "+919555555555");
        JsonNode p1 = initiate(token, "idem-dup-1", "UPI");
        String ref1 = p1.get("paymentRef").asString();
        String ord1 = p1.get("providerOrderId").asString();
        Payment payment = paymentRepository.findByPaymentRef(ref1).orElseThrow();
        Long bookingId = payment.getBooking().getId();

        // 1. Pre-seed interrupted FAILED receipt in RECEIVED state.
        String originalFailedBody = webhookBody("evt-dup-conflict", "FAILED", ref1, ord1, "SIM_PAY_FAIL_1", 69900L);
        eventRepository.saveAndFlush(new PaymentEvent(
                "SIMULATED",
                "evt-dup-conflict",
                ref1,
                ord1,
                "SIM_PAY_FAIL_1",
                "FAILED",
                PaymentCryptoAndMoney.sha256Hex(originalFailedBody.getBytes(StandardCharsets.UTF_8)),
                PaymentEventProcessingStatus.RECEIVED,
                clock.instant()
        ));

        // Attacker / bug reuses evt-dup-conflict with a signed CAPTURED payload -> MUST be quarantined!
        String conflictingCapturedBody = webhookBody("evt-dup-conflict", "CAPTURED", ref1, ord1, "SIM_PAY_FAIL_1", 69900L);
        postSignedWebhook(conflictingCapturedBody).andExpect(status().isOk());

        PaymentEvent quarantined = eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-dup-conflict").orElseThrow();
        assertThat(quarantined.getProcessingStatus()).isEqualTo(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW);
        assertThat(quarantined.getEventType()).isEqualTo("FAILED");
        assertThat(quarantined.getPayment()).isNull();
        assertThat(paymentRepository.findByPaymentRef(ref1).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.DRAFT);

        // 2. Identical duplicate event with a RECEIVED receipt still resumes cleanly.
        String resumeBody = webhookBody("evt-dup-resume", "CAPTURED", ref1, ord1, "SIM_PAY_RES_2", 69900L);
        eventRepository.saveAndFlush(new PaymentEvent(
                "SIMULATED",
                "evt-dup-resume",
                ref1,
                ord1,
                "SIM_PAY_RES_2",
                "CAPTURED",
                PaymentCryptoAndMoney.sha256Hex(resumeBody.getBytes(StandardCharsets.UTF_8)),
                PaymentEventProcessingStatus.RECEIVED,
                clock.instant()
        ));
        postSignedWebhook(resumeBody).andExpect(status().isOk());

        assertThat(eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-dup-resume").orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.PROCESSED);
        assertThat(paymentRepository.findByPaymentRef(ref1).orElseThrow().getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        // 3. Duplicate already marked PROCESSED remains a no-op; conflicting payload with same ID cannot alter state.
        postSignedWebhook(resumeBody).andExpect(status().isOk());
        String conflictingAfterProcessed = webhookBody("evt-dup-resume", "FAILED", ref1, ord1, "SIM_PAY_RES_2", 69900L);
        postSignedWebhook(conflictingAfterProcessed).andExpect(status().isOk());

        PaymentEvent processed = eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-dup-resume").orElseThrow();
        assertThat(processed.getProcessingStatus()).isEqualTo(PaymentEventProcessingStatus.PROCESSED);
        assertThat(paymentRepository.findByPaymentRef(ref1).orElseThrow().getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void rejectsPaymentInitiationForCancelledDepartedExpiredOrReleasedSeatHoldWithoutCreatingPayment() throws Exception {
        // 1. Cancelled schedule -> 409 SCHEDULE_NOT_BOOKABLE, no payment row created.
        String tokenCancelled = createDraft(l1, "canc@example.com", "+919666666661");
        jdbcTemplate.update("UPDATE bus_schedules SET status = 'CANCELLED' WHERE id = ?", schedule.getId());

        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, tokenCancelled)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-sched-canc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "UPI" }
                                """))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("SCHEDULE_NOT_BOOKABLE")));
        assertThat(paymentRepository.count()).isZero();

        // 2. Restore schedule, create draft, advance clock past departure -> 410 SCHEDULE_DEPARTED.
        jdbcTemplate.update("UPDATE bus_schedules SET status = 'SCHEDULED' WHERE id = ?", schedule.getId());
        String tokenDeparted = createDraft(l2, "dept@example.com", "+919666666662");
        clock.set(schedule.getDepartureAtUtc().plus(Duration.ofMinutes(1)));

        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, tokenDeparted)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-sched-dept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "UPI" }
                                """))
                .andExpect(status().isGone())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("SCHEDULE_DEPARTED")));
        assertThat(paymentRepository.count()).isZero();

        // 3. Expired booking while schedule is still in the future -> 410 BOOKING_DRAFT_EXPIRED.
        clock.set(START_UTC.plus(16, ChronoUnit.MINUTES));
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, tokenCancelled)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-bk-exp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "UPI" }
                                """))
                .andExpect(status().isGone())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("BOOKING_DRAFT_EXPIRED")));
        assertThat(paymentRepository.count()).isZero();

        // 4. Released seat hold on an active unexpired draft -> 409 SEAT_HOLD_INVALID.
        clock.set(START_UTC);
        BusSchedule freshSchedule = scheduleRepository.saveAndFlush(new BusSchedule(
                schedule.getRoute(), schedule.getBus(), java.time.LocalDate.of(2027, 1, 20),
                Instant.parse("2027-01-20T01:30:00Z"),
                Instant.parse("2027-01-20T05:00:00Z"),
                new BigDecimal("699.00"), ScheduleStatus.SCHEDULED, true
        ));
        String releasedToken = mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "scheduleId": %d,
                                  "contactEmail": "rel@example.com",
                                  "contactPhone": "+919666666663",
                                  "passengers": [
                                    { "seatId": %d, "fullName": "Rel Rider", "age": 27, "gender": "MALE" }
                                  ]
                                }
                                """.formatted(freshSchedule.getId(), l1.getId())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER);
        BookingSeat releasedSeat = bookingSeatRepository.findAll().stream()
                .filter(bs -> bs.getSchedule().getId().equals(freshSchedule.getId()))
                .findFirst().orElseThrow();
        releasedSeat.setAllocationStatus(SeatAllocationStatus.RELEASED);
        bookingSeatRepository.saveAndFlush(releasedSeat);

        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, releasedToken)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "idem-seat-rel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "UPI" }
                                """))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("SEAT_HOLD_INVALID")));
        assertThat(paymentRepository.count()).isZero();
    }

    @Test
    void quarantinedEventCannotProceedIntoStageBAndProcessedEventCannotBeDowngraded() throws Exception {
        String token = createDraft(l1, "race@example.com", "+919777777771");
        JsonNode p1 = initiate(token, "idem-race-1", "UPI");
        String ref1 = p1.get("paymentRef").asString();
        String ord1 = p1.get("providerOrderId").asString();
        Payment payment = paymentRepository.findByPaymentRef(ref1).orElseThrow();
        Long bookingId = payment.getBooking().getId();

        // Case A: Original valid CAPTURED webhook persisted RECEIVED receipt, paused before Stage B.
        String originalCaptured = webhookBody("evt-race-q", "CAPTURED", ref1, ord1, "SIM_PAY_RQ", 69900L);
        PaymentEventReceiptService.ReceiptResult receipt = receiptService.insertReceivedEvent(
                new VerifiedWebhookEvent("SIMULATED", "evt-race-q", ProviderEventType.CAPTURED,
                        ref1, ord1, "SIM_PAY_RQ", 69900L, "INR", clock.instant()),
                PaymentCryptoAndMoney.sha256Hex(originalCaptured.getBytes(StandardCharsets.UTF_8))
        );

        // Conflicting signed duplicate arrives and quarantines the receipt BEFORE original enters Stage B.
        String conflictingFailed = webhookBody("evt-race-q", "FAILED", ref1, ord1, "SIM_PAY_RQ", 69900L);
        postSignedWebhook(conflictingFailed).andExpect(status().isOk());
        assertThat(eventRepository.findById(receipt.eventId()).orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW);

        // Original request resumes into Stage B -> MUST return NEEDS_REVIEW with ZERO state mutations.
        BookingConfirmationService.ConfirmationResult stageBResult = confirmationService.processVerifiedEvent(
                receipt.eventId(),
                schedule.getId(),
                payment.getId(),
                new VerifiedWebhookEvent("SIMULATED", "evt-race-q", ProviderEventType.CAPTURED,
                        ref1, ord1, "SIM_PAY_RQ", 69900L, "INR", clock.instant())
        );
        assertThat(stageBResult).isEqualTo(BookingConfirmationService.ConfirmationResult.NEEDS_REVIEW);

        PaymentEvent afterRace = eventRepository.findById(receipt.eventId()).orElseThrow();
        assertThat(afterRace.getProcessingStatus()).isEqualTo(PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW);
        assertThat(afterRace.getPayment()).isNull();
        assertThat(paymentRepository.findByPaymentRef(ref1).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.DRAFT);
        assertThat(bookingSeatRepository.findByBooking_Id(bookingId))
                .allMatch(seat -> seat.getAllocationStatus() == SeatAllocationStatus.HELD);

        // Case B: Legitimate event commits PROCESSED first -> subsequent quarantine attempt is a no-op.
        String validBody = webhookBody("evt-race-win", "CAPTURED", ref1, ord1, "SIM_PAY_RW", 69900L);
        postSignedWebhook(validBody).andExpect(status().isOk());
        PaymentEvent processed = eventRepository.findByProviderAndProviderEventId("SIMULATED", "evt-race-win").orElseThrow();
        assertThat(processed.getProcessingStatus()).isEqualTo(PaymentEventProcessingStatus.PROCESSED);

        boolean downgraded = receiptService.markNeedsReview(processed.getId());
        assertThat(downgraded).isFalse();
        assertThat(eventRepository.findById(processed.getId()).orElseThrow().getProcessingStatus())
                .isEqualTo(PaymentEventProcessingStatus.PROCESSED);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void ineligiblePendingPaymentReplaySuppressesCheckoutSessionAndLateCaptureStillMarksRefundPending() throws Exception {
        // Create PENDING payment while eligible on seat l1.
        String token = createDraft(l1, "inelig@example.com", "+919888888881");
        JsonNode p1 = initiate(token, "idem-inelig-1", "UPI");
        String ref1 = p1.get("paymentRef").asString();
        String ord1 = p1.get("providerOrderId").asString();
        Long bookingId = paymentRepository.findByPaymentRef(ref1).orElseThrow().getBooking().getId();

        // 1. Booking hold expired -> replay suppresses session (NOT_APPLICABLE, null session, no new payment).
        clock.set(START_UTC.plus(16, ChronoUnit.MINUTES));
        assertPendingReplaySuppressed(token, "idem-inelig-1", ref1, ord1);
        assertThat(paymentRepository.count()).isEqualTo(1);

        // 2. Schedule cancelled (restore clock so booking itself is unexpired) -> suppressed.
        clock.set(START_UTC);
        jdbcTemplate.update("UPDATE bus_schedules SET status = 'CANCELLED' WHERE id = ?", schedule.getId());
        assertPendingReplaySuppressed(token, "idem-inelig-1", ref1, ord1);
        assertThat(paymentRepository.count()).isEqualTo(1);

        // 3. Schedule departed -> suppressed.
        jdbcTemplate.update("UPDATE bus_schedules SET status = 'SCHEDULED' WHERE id = ?", schedule.getId());
        clock.set(schedule.getDepartureAtUtc().plus(Duration.ofMinutes(1)));
        assertPendingReplaySuppressed(token, "idem-inelig-1", ref1, ord1);
        assertThat(paymentRepository.count()).isEqualTo(1);

        // 4. Seat allocation no longer HELD (restore valid future clock) -> suppressed.
        clock.set(START_UTC);
        BookingSeat seat = bookingSeatRepository.findByBooking_Id(bookingId).get(0);
        seat.setAllocationStatus(SeatAllocationStatus.RELEASED);
        bookingSeatRepository.saveAndFlush(seat);
        assertPendingReplaySuppressed(token, "idem-inelig-1", ref1, ord1);
        assertThat(paymentRepository.count()).isEqualTo(1);
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.DRAFT);

        // Another customer validly holds seat l1; late CAPTURED webhook for original payment -> REFUND_PENDING.
        String tokenB = createDraft(l1, "other@example.com", "+919888888882");
        Long bookingBId = bookingRepository.findDetailedByAccessTokenHash(
                context.getBean(com.busbooking.service.BookingTokenService.class).sha256Hex(tokenB)
        ).orElseThrow().getId();

        postSignedWebhook(webhookBody("evt-inelig-late", "CAPTURED", ref1, ord1, "SIM_PAY_INELIG", 69900L))
                .andExpect(status().isOk());

        Payment afterLateCap = paymentRepository.findByPaymentRef(ref1).orElseThrow();
        assertThat(afterLateCap.getStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(afterLateCap.getCapturedAtUtc()).isNotNull();
        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus()).isEqualTo(BookingStatus.DRAFT);
        assertThat(bookingSeatRepository.findByBooking_Id(bookingBId).get(0).getAllocationStatus())
                .isEqualTo(SeatAllocationStatus.HELD);
    }

    private void assertPendingReplaySuppressed(String token, String key, String paymentRef, String orderId) throws Exception {
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "UPI" }
                                """))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.paymentRef", is(paymentRef)))
                .andExpect(jsonPath("$.providerOrderId", is(orderId)))
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.checkoutSession", is(nullValue())))
                .andExpect(jsonPath("$.checkoutSessionStatus", is("NOT_APPLICABLE")));
    }

    private String createDraft(Seat seat, String email, String phone) throws Exception {
        String body = """
                {
                  "scheduleId": %d,
                  "contactEmail": "%s",
                  "contactPhone": "%s",
                  "passengers": [
                    { "seatId": %d, "fullName": "Demo Rider", "age": 28, "gender": "FEMALE" }
                  ]
                }
                """.formatted(schedule.getId(), email, phone, seat.getId());
        return mockMvc.perform(post("/api/v1/bookings/drafts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(BookingController.BOOKING_TOKEN_HEADER);
    }

    private JsonNode initiate(String token, String idempotencyKey, String methodHint) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .header(BookingController.BOOKING_TOKEN_HEADER, token)
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "paymentMethodHint": "%s" }
                                """.formatted(methodHint)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private org.springframework.test.web.servlet.ResultActions postSignedWebhook(String rawBody) throws Exception {
        String ts = clock.instant().toString();
        byte[] bytes = rawBody.getBytes(StandardCharsets.UTF_8);
        String sig = SimulatedSandboxPaymentProvider.computeSignatureHex(paymentProperties.webhookSecret(), ts, bytes);
        return mockMvc.perform(post("/api/v1/payments/webhooks/SIMULATED")
                .header(SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, sig)
                .header(SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, ts)
                .contentType(MediaType.APPLICATION_JSON)
                .content(bytes));
    }

    private static String webhookBody(
            String eventId,
            String eventType,
            String paymentRef,
            String providerOrderId,
            String providerPaymentId,
            long amountPaise
    ) {
        return """
                {"eventId":"%s","eventType":"%s","paymentRef":"%s","providerOrderId":"%s","providerPaymentId":"%s","amountPaise":%d,"currency":"INR"}
                """.formatted(eventId, eventType, paymentRef, providerOrderId, providerPaymentId, amountPaise).trim();
    }

    static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        MutableClock(Instant initial) {
            this(initial, ZoneOffset.UTC);
        }

        private MutableClock(Instant initial, ZoneId zone) {
            this.current = new AtomicReference<>(initial);
            this.zone = zone;
        }

        void set(Instant next) {
            current.set(next);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current.get(), zone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
