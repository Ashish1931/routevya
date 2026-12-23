package com.busbooking.entity;

import com.busbooking.entity.enums.SeatAllocationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "booking_seats")
public class BookingSeat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private BusSchedule schedule;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bus_id", nullable = false)
    private Bus bus;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id", nullable = false)
    private Seat seat;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "passenger_id", nullable = false)
    private BookingPassenger passenger;

    @Column(name = "seat_fare_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal seatFareInr;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_status", nullable = false, length = 20)
    private SeatAllocationStatus allocationStatus;

    /**
     * MySQL stored generated columns (1 when HELD/CONFIRMED, NULL otherwise).
     * Excluded from INSERT and UPDATE statements.
     */
    @Column(name = "active_flag", columnDefinition = "TINYINT", insertable = false, updatable = false)
    private Byte activeFlag;

    @Column(name = "active_passenger_flag", columnDefinition = "TINYINT", insertable = false, updatable = false)
    private Byte activePassengerFlag;

    protected BookingSeat() {}

    public BookingSeat(
            Booking booking,
            BusSchedule schedule,
            Bus bus,
            Seat seat,
            BookingPassenger passenger,
            BigDecimal seatFareInr,
            SeatAllocationStatus allocationStatus
    ) {
        this.booking = booking;
        this.schedule = schedule;
        this.bus = bus;
        this.seat = seat;
        this.passenger = passenger;
        this.seatFareInr = seatFareInr;
        this.allocationStatus = allocationStatus;
    }

    public Long getId() { return id; }
    public Booking getBooking() { return booking; }
    public BusSchedule getSchedule() { return schedule; }
    public Bus getBus() { return bus; }
    public Seat getSeat() { return seat; }
    public BookingPassenger getPassenger() { return passenger; }
    public BigDecimal getSeatFareInr() { return seatFareInr; }
    public SeatAllocationStatus getAllocationStatus() { return allocationStatus; }
    public Byte getActiveFlag() { return activeFlag; }
    public Byte getActivePassengerFlag() { return activePassengerFlag; }

    public void setAllocationStatus(SeatAllocationStatus allocationStatus) {
        this.allocationStatus = allocationStatus;
    }
}
