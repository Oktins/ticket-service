package by.ticketflow.ticket.calendar.domain;

import by.ticketflow.ticket.common.domain.CalendarSource;
import by.ticketflow.ticket.common.domain.DayType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(name = "business_calendar")
public class BusinessCalendarDay {

    @Id
    @Column(name = "calendar_date")
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_type", nullable = false, length = 12)
    private DayType dayType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CalendarSource source;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    public BusinessCalendarDay() {
    }

    public BusinessCalendarDay(LocalDate date, DayType dayType, CalendarSource source, Instant syncedAt) {
        this.date = date;
        this.dayType = dayType;
        this.source = source;
        this.syncedAt = syncedAt;
    }
}
