package com.busbooking.entity;

import com.busbooking.entity.enums.ScheduleStatus;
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
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "bus_schedules")
public class BusSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "route_id", nullable = false)
    private BusRoute route;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bus_id", nullable = false)
    private Bus bus;

    /** Traveler-facing calendar date in Asia/Kolkata. */
    @Column(name = "service_date", nullable = false)
    private LocalDate serviceDate;

    @Column(name = "departure_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant departureAtUtc;

    @Column(name = "arrival_at_utc", nullable = false, columnDefinition = "DATETIME(3)")
    private Instant arrivalAtUtc;

    @Column(name = "base_fare_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal baseFareInr;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ScheduleStatus status = ScheduleStatus.SCHEDULED;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected BusSchedule() {}

    public BusSchedule(
            BusRoute route,
            Bus bus,
            LocalDate serviceDate,
            Instant departureAtUtc,
            Instant arrivalAtUtc,
            BigDecimal baseFareInr,
            ScheduleStatus status,
            boolean sample
    ) {
        this.route = route;
        this.bus = bus;
        this.serviceDate = serviceDate;
        this.departureAtUtc = departureAtUtc;
        this.arrivalAtUtc = arrivalAtUtc;
        this.baseFareInr = baseFareInr;
        this.status = status;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public BusRoute getRoute() { return route; }
    public Bus getBus() { return bus; }
    public LocalDate getServiceDate() { return serviceDate; }
    public Instant getDepartureAtUtc() { return departureAtUtc; }
    public Instant getArrivalAtUtc() { return arrivalAtUtc; }
    public BigDecimal getBaseFareInr() { return baseFareInr; }
    public ScheduleStatus getStatus() { return status; }
    public boolean isSample() { return sample; }
}
