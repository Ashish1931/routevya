package com.busbooking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "bus_operators")
public class BusOperator {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "support_note", length = 255)
    private String supportNote;

    @Column(name = "is_sample", nullable = false)
    private boolean sample = true;

    protected BusOperator() {}

    public BusOperator(String code, String name, String supportNote, boolean sample) {
        this.code = code;
        this.name = name;
        this.supportNote = supportNote;
        this.sample = sample;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getSupportNote() { return supportNote; }
    public boolean isSample() { return sample; }
}
