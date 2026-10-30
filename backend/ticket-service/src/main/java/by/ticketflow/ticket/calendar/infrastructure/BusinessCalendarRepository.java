package by.ticketflow.ticket.calendar.infrastructure;

import by.ticketflow.ticket.calendar.domain.BusinessCalendarDay;
import by.ticketflow.ticket.common.domain.CalendarSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface BusinessCalendarRepository extends JpaRepository<BusinessCalendarDay, LocalDate> {

    @Query("""
            select day from BusinessCalendarDay day
             where day.date >= :from and day.date <= :to
             order by day.date
            """)
    List<BusinessCalendarDay> findBetween(LocalDate from, LocalDate to);

    @Query("""
            select count(day) from BusinessCalendarDay day
             where day.date >= :from and day.date <= :to
            """)
    long countBetween(LocalDate from, LocalDate to);

    @Query("""
            select count(day) from BusinessCalendarDay day
             where day.date >= :from and day.date <= :to and day.source = :source
            """)
    long countBySource(LocalDate from, LocalDate to, CalendarSource source);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO business_calendar (calendar_date, day_type, source, synced_at)
            VALUES (:date, :dayType, :source, :syncedAt)
            ON CONFLICT (calendar_date) DO UPDATE
               SET day_type = EXCLUDED.day_type,
                   source = EXCLUDED.source,
                   synced_at = EXCLUDED.synced_at
             WHERE business_calendar.source <> 'MANUAL'
            """, nativeQuery = true)
    void upsertUnlessManual(LocalDate date, String dayType, String source, Instant syncedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO business_calendar (calendar_date, day_type, source, synced_at)
            VALUES (:date, :dayType, 'DEFAULT', :syncedAt)
            ON CONFLICT (calendar_date) DO NOTHING
            """, nativeQuery = true)
    void insertDefaultIfAbsent(LocalDate date, String dayType, Instant syncedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO business_calendar (calendar_date, day_type, source, synced_at)
            VALUES (:date, :dayType, 'MANUAL', :syncedAt)
            ON CONFLICT (calendar_date) DO UPDATE
               SET day_type = EXCLUDED.day_type,
                   source = 'MANUAL',
                   synced_at = EXCLUDED.synced_at
            """, nativeQuery = true)
    void upsertManual(LocalDate date, String dayType, Instant syncedAt);
}
