package com.busbooking.entity;

import com.busbooking.entity.enums.PassengerGender;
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
@Table(name = "booking_passengers")
public class BookingPassenger {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(name = "age", nullable = false)
    private int age;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false, length = 24)
    private PassengerGender gender;

    protected BookingPassenger() {}

    public BookingPassenger(Booking booking, String fullName, int age, PassengerGender gender) {
        this.booking = booking;
        this.fullName = fullName;
        this.age = age;
        this.gender = gender;
    }

    public Long getId() { return id; }
    public Booking getBooking() { return booking; }
    public String getFullName() { return fullName; }
    public int getAge() { return age; }
    public PassengerGender getGender() { return gender; }
}
