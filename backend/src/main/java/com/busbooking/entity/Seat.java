package com.busbooking.entity;

import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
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
@Table(name = "seats")
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bus_id", nullable = false)
    private Bus bus;

    @Column(name = "seat_code", nullable = false, length = 10)
    private String seatCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "deck", nullable = false, length = 10)
    private SeatDeck deck;

    @Enumerated(EnumType.STRING)
    @Column(name = "seat_type", nullable = false, length = 10)
    private SeatType seatType;

    @Column(name = "row_num", nullable = false)
    private int rowNum;

    @Column(name = "col_num", nullable = false)
    private int colNum;

    protected Seat() {}

    public Seat(Bus bus, String seatCode, SeatDeck deck, SeatType seatType, int rowNum, int colNum) {
        this.bus = bus;
        this.seatCode = seatCode;
        this.deck = deck;
        this.seatType = seatType;
        this.rowNum = rowNum;
        this.colNum = colNum;
    }

    public Long getId() { return id; }
    public Bus getBus() { return bus; }
    public String getSeatCode() { return seatCode; }
    public SeatDeck getDeck() { return deck; }
    public SeatType getSeatType() { return seatType; }
    public int getRowNum() { return rowNum; }
    public int getColNum() { return colNum; }
}
