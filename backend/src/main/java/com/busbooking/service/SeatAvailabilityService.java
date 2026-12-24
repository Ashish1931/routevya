package com.busbooking.service;

import com.busbooking.config.TimeConfig;
import com.busbooking.dto.SeatAvailabilityStatus;
import com.busbooking.dto.SeatMapItemDto;
import com.busbooking.dto.SeatMapResponse;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.exception.BadRequestException;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingSeatRepository;
import com.busbooking.repository.BusScheduleRepository;
import com.busbooking.repository.SeatRepository;
import com.busbooking.repository.projection.SeatAllocationView;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes a read-only seat map and availability snapshot for a scheduled departure.
 *
 * <p>Status mapping rules evaluated at {@code clock.instant()} (UTC):
 * <ul>
 *   <li>{@code RELEASED} / {@code EXPIRED} allocations are ignored ({@code AVAILABLE}).</li>
 *   <li>{@code CANCELLED} / {@code EXPIRED} bookings do not block seats ({@code AVAILABLE}).</li>
 *   <li>{@code CONFIRMED} bookings with active allocations resolve to {@code BOOKED} (do not expire).</li>
 *   <li>{@code DRAFT} bookings with {@code CONFIRMED} allocation resolve to {@code BOOKED} defensively.</li>
 *   <li>{@code DRAFT} bookings with {@code HELD} allocation resolve to {@code HELD} only when
 *       {@code expiresAtUtc > nowUtc}; otherwise {@code AVAILABLE} (expired hold).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class SeatAvailabilityService {

    private final BusScheduleRepository scheduleRepository;
    private final SeatRepository seatRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final Clock clock;

    public SeatAvailabilityService(
            BusScheduleRepository scheduleRepository,
            SeatRepository seatRepository,
            BookingSeatRepository bookingSeatRepository,
            Clock clock
    ) {
        this.scheduleRepository = scheduleRepository;
        this.seatRepository = seatRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.clock = clock;
    }

    public SeatMapResponse getSeatMap(Long scheduleId) {
        if (scheduleId == null || scheduleId <= 0) {
            throw new BadRequestException("scheduleId must be a positive integer.");
        }

        BusSchedule schedule = scheduleRepository.findDetailedById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found with id: " + scheduleId));

        Bus bus = schedule.getBus();
        Instant nowUtc = clock.instant();

        List<Seat> physicalSeats = seatRepository.findByBus_IdOrderByDeckAscRowNumAscColNumAsc(bus.getId());
        if (bus.getTotalSeats() != physicalSeats.size()) {
            throw new ConflictException(
                    "SEAT_LAYOUT_NOT_CONFIGURED",
                    "Seat layout is not fully configured for this schedule."
            );
        }

        List<SeatAllocationView> activeAllocations =
                bookingSeatRepository.findActiveAllocationViews(schedule.getId(), bus.getId());

        Map<Long, SeatAvailabilityStatus> seatStatuses = new HashMap<>();
        for (SeatAllocationView allocation : activeAllocations) {
            SeatAvailabilityStatus resolved = resolveStatus(allocation, nowUtc);
            if (resolved == SeatAvailabilityStatus.AVAILABLE) {
                continue;
            }
            seatStatuses.merge(allocation.seatId(), resolved, SeatAvailabilityService::higherPrecedence);
        }

        List<SeatMapItemDto> items = new ArrayList<>(physicalSeats.size());
        int availableCount = 0;
        int heldCount = 0;
        int bookedCount = 0;

        for (Seat seat : physicalSeats) {
            SeatAvailabilityStatus status = seatStatuses.getOrDefault(seat.getId(), SeatAvailabilityStatus.AVAILABLE);
            switch (status) {
                case AVAILABLE -> availableCount++;
                case HELD -> heldCount++;
                case BOOKED -> bookedCount++;
            }
            items.add(new SeatMapItemDto(
                    seat.getId(),
                    seat.getSeatCode(),
                    seat.getDeck(),
                    seat.getSeatType(),
                    seat.getRowNum(),
                    seat.getColNum(),
                    status
            ));
        }

        boolean isSample = schedule.isSample()
                || bus.isSample()
                || bus.getOperator().isSample()
                || schedule.getRoute().isSample();

        return new SeatMapResponse(
                schedule.getId(),
                schedule.getStatus(),
                schedule.getServiceDate(),
                schedule.getDepartureAtUtc(),
                schedule.getArrivalAtUtc(),
                TimeConfig.TRAVEL_ZONE.getId(),
                bus.getId(),
                bus.getModelName(),
                bus.getBusType(),
                bus.getOperator().getName(),
                schedule.getBaseFareInr(),
                isSample,
                nowUtc,
                items.size(),
                availableCount,
                heldCount,
                bookedCount,
                items
        );
    }

    static SeatAvailabilityStatus resolveStatus(SeatAllocationView allocation, Instant nowUtc) {
        if (allocation.allocationStatus() == SeatAllocationStatus.RELEASED
                || allocation.allocationStatus() == SeatAllocationStatus.EXPIRED) {
            return SeatAvailabilityStatus.AVAILABLE;
        }
        BookingStatus bookingStatus = allocation.bookingStatus();
        if (bookingStatus == BookingStatus.CANCELLED || bookingStatus == BookingStatus.EXPIRED) {
            return SeatAvailabilityStatus.AVAILABLE;
        }
        if (bookingStatus == BookingStatus.CONFIRMED
                || allocation.allocationStatus() == SeatAllocationStatus.CONFIRMED) {
            return SeatAvailabilityStatus.BOOKED;
        }
        // DRAFT + HELD: hold blocks seat only while expiresAtUtc is strictly in the future.
        if (allocation.expiresAtUtc() != null && allocation.expiresAtUtc().isAfter(nowUtc)) {
            return SeatAvailabilityStatus.HELD;
        }
        return SeatAvailabilityStatus.AVAILABLE;
    }

    private static SeatAvailabilityStatus higherPrecedence(
            SeatAvailabilityStatus existing,
            SeatAvailabilityStatus incoming
    ) {
        if (existing == SeatAvailabilityStatus.BOOKED || incoming == SeatAvailabilityStatus.BOOKED) {
            return SeatAvailabilityStatus.BOOKED;
        }
        if (existing == SeatAvailabilityStatus.HELD || incoming == SeatAvailabilityStatus.HELD) {
            return SeatAvailabilityStatus.HELD;
        }
        return SeatAvailabilityStatus.AVAILABLE;
    }
}
