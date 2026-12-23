package com.busbooking.entity;

import com.busbooking.entity.enums.BusType;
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

@Entity
@Table(name = "buses")
public class Bus {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operator_id", nullable = false)
    private BusOperator operator;

    @Column(name = "registration_code", nullable = false, unique = true, length = 32)
    private String registrationCode;

    @Column(name = "model_name", nullable = false, length = 120)
    private String modelName;

    @Enumerated(EnumType.STRING)
    @Column(name = "bus_type", nullable = false, length = 24)
    private BusType busType;

    @Column(name = "total_seats", nullable = false)
    private int totalSeats;

    @Column(name = "amenities_json", length = 1000)
    private String amenitiesJson;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected Bus() {}

    public Bus(
            BusOperator operator,
            String registrationCode,
            String modelName,
            BusType busType,
            int totalSeats,
            String amenitiesJson,
            boolean sample
    ) {
        this.operator = operator;
        this.registrationCode = registrationCode;
        this.modelName = modelName;
        this.busType = busType;
        this.totalSeats = totalSeats;
        this.amenitiesJson = amenitiesJson;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public BusOperator getOperator() { return operator; }
    public String getRegistrationCode() { return registrationCode; }
    public String getModelName() { return modelName; }
    public BusType getBusType() { return busType; }
    public int getTotalSeats() { return totalSeats; }
    public String getAmenitiesJson() { return amenitiesJson; }
    public boolean isSample() { return sample; }
}
