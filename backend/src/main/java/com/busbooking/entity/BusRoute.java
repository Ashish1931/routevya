package com.busbooking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "bus_routes")
public class BusRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "origin_city_id", nullable = false)
    private City originCity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destination_city_id", nullable = false)
    private City destinationCity;

    @Column(name = "approx_distance_km", nullable = false)
    private int approxDistanceKm;

    @Column(name = "approx_duration_minutes", nullable = false)
    private int approxDurationMinutes;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected BusRoute() {}

    public BusRoute(
            City originCity,
            City destinationCity,
            int approxDistanceKm,
            int approxDurationMinutes,
            boolean active,
            boolean sample
    ) {
        this.originCity = originCity;
        this.destinationCity = destinationCity;
        this.approxDistanceKm = approxDistanceKm;
        this.approxDurationMinutes = approxDurationMinutes;
        this.active = active;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public City getOriginCity() { return originCity; }
    public City getDestinationCity() { return destinationCity; }
    public int getApproxDistanceKm() { return approxDistanceKm; }
    public int getApproxDurationMinutes() { return approxDurationMinutes; }
    public boolean isActive() { return active; }
    public boolean isSample() { return sample; }
}
