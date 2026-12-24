package com.busbooking.api;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.config.BookingNoStoreInterceptor;
import com.busbooking.controller.BookingController;
import com.busbooking.exception.GlobalExceptionHandler;
import com.busbooking.service.BookingDraftService;
import com.busbooking.service.BookingRetrievalService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BookingNoStoreErrorHeaderTest {

    @Test
    void setsNoStoreHeaderEvenOnUnexpected500Response() throws Exception {
        BookingDraftService draftService = mock(BookingDraftService.class);
        BookingRetrievalService retrievalService = mock(BookingRetrievalService.class);
        when(retrievalService.getCurrentDraft(anyString())).thenThrow(new RuntimeException("boom"));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BookingController(draftService, retrievalService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(new BookingNoStoreInterceptor())
                .build();

        mockMvc.perform(get("/api/v1/bookings/current")
                        .header(BookingController.BOOKING_TOKEN_HEADER, "a".repeat(43)))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status", is(500)))
                .andExpect(jsonPath("$.message", is("An unexpected error occurred.")));
    }
}
