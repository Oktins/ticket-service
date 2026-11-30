package by.ticketflow.ticket.calendar.application;

import by.ticketflow.ticket.calendar.domain.BusinessCalendarDay;
import by.ticketflow.ticket.calendar.domain.IsDayOffResponseParser;
import by.ticketflow.ticket.calendar.infrastructure.BusinessCalendarRepository;
import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.CalendarSource;
import by.ticketflow.ticket.common.domain.DayType;
import by.ticketflow.ticket.common.exception.ExternalServiceUnavailableException;
import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.sla.domain.BusinessDayClassifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Производственный календарь Республики Беларусь.
 * <p>
 * Тип дня берётся из кэша, затем из таблицы {@code business_calendar}. Если года ещё нет,
 * сервис один раз запрашивает isdayoff.ru. Ошибка внешнего API не прерывает бизнес-операцию:
 * недостающие дни заполняются правилом DEFAULT (суббота и воскресенье нерабочие).
 * День с источником MANUAL синхронизация не перезаписывает.
 * При старте текущий и следующий год подгружаются асинхронно.
 */
@Slf4j
@Service
public class BusinessCalendarService implements BusinessDayClassifier {

    private final BusinessCalendarRepository repository;
    private final ProductionCalendarClient client;
    private final IsDayOffResponseParser parser;
    private final CacheManager cacheManager;
    private final Clock clock;
    private final by.ticketflow.ticket.common.config.CalendarProperties properties;
    private final TransactionTemplate requiresNew;
    private final ConcurrentHashMap<Integer, Object> locks = new ConcurrentHashMap<>();

    public BusinessCalendarService(
            BusinessCalendarRepository repository,
            ProductionCalendarClient client,
            IsDayOffResponseParser parser,
            CacheManager cacheManager,
            Clock clock,
            by.ticketflow.ticket.common.config.CalendarProperties properties,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.client = client;
        this.parser = parser;
        this.cacheManager = cacheManager;
        this.clock = clock;
        this.properties = properties;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.CALENDAR_DAYS, key = "#date")
    public DayType dayType(LocalDate date) {
        return repository.findById(date)
                .map(BusinessCalendarDay::getDayType)
                .orElseGet(() -> {
                    ensurePresent(date.getYear());
                    return repository.findById(date)
                            .map(BusinessCalendarDay::getDayType)
                            .orElseGet(() -> defaultType(date));
                });
    }

    public Instant addBusinessDays(Instant start, int count) {
        return new by.ticketflow.ticket.sla.domain.SlaCalculator(this::dayType).addBusinessDays(start, count);
    }

    public List<BusinessCalendarDay> year(int year) {
        validateYear(year);
        ensurePresent(year);
        return repository.findBetween(start(year), end(year));
    }

    public int syncFromApi(int year) {
        validateYear(year);
        syncYear(year);
        return (int) repository.countBetween(start(year), end(year));
    }

    @Scheduled(cron = "${ticketflow.calendar.resync-cron:0 0 3 * * *}", zone = "Europe/Minsk")
    public void scheduledResync() {
        if (!properties.resyncEnabled()) {
            return;
        }
        resyncYearsWithDefaults();
    }

    /**
     * Повторно загружает годы, в которых остались дни DEFAULT после неудачного isdayoff.
     */
    public void resyncYearsWithDefaults() {
        int year = LocalDate.now(clock).getYear();
        resyncYear(year);
        resyncYear(year + 1);
    }

    private void resyncYear(int year) {
        if (repository.countBySource(start(year), end(year), CalendarSource.DEFAULT) == 0) {
            return;
        }
        try {
            syncYear(year);
        } catch (ExternalServiceUnavailableException exception) {
            log.warn("Повторная синхронизация календаря {} не удалась: {}", year, exception.getMessage());
        }
    }

    public void override(LocalDate date, DayType dayType) {
        requiresNew.executeWithoutResult(status ->
                repository.upsertManual(date, dayType.name(), clock.instant()));
        evict();
        log.info("Calendar day {} set to {} manually", date, dayType);
    }

    public void ensurePresent(int year) {
        synchronized (locks.computeIfAbsent(year, key -> new Object())) {
            if (repository.countBetween(start(year), end(year)) >= Year.of(year).length()) {
                return;
            }
            warmYear(year);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmOnStartup() {
        if (!properties.syncOnStartup()) {
            return;
        }
        int year = LocalDate.now(clock).getYear();
        CompletableFuture.runAsync(() -> {
            warmYear(year);
            warmYear(year + 1);
        });
    }

    private void warmYear(int year) {
        try {
            syncYear(year);
        } catch (ExternalServiceUnavailableException exception) {
            log.warn("Календарь {} не загружен из isdayoff, используется DEFAULT: {}", year, exception.getMessage());
            fillDefaults(year);
        }
    }

    private void syncYear(int year) {
        String body = client.fetchYear(year);
        List<DayType> days = parser.parse(year, body);
        Instant syncedAt = clock.instant();
        requiresNew.executeWithoutResult(status -> {
            LocalDate date = start(year);
            for (DayType dayType : days) {
                repository.upsertUnlessManual(date, dayType.name(), CalendarSource.ISDAYOFF.name(), syncedAt);
                date = date.plusDays(1);
            }
        });
        evict();
        log.info("Calendar {} synchronized from isdayoff, days={}", year, days.size());
    }

    private void fillDefaults(int year) {
        Instant syncedAt = clock.instant();
        requiresNew.executeWithoutResult(status -> {
            LocalDate date = start(year);
            LocalDate end = end(year);
            while (!date.isAfter(end)) {
                repository.insertDefaultIfAbsent(date, defaultType(date).name(), syncedAt);
                date = date.plusDays(1);
            }
        });
        evict();
    }

    public static DayType defaultType(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return DayType.NON_WORKING;
        }
        return DayType.WORKING;
    }

    private void evict() {
        Cache cache = cacheManager.getCache(CacheConfig.CALENDAR_DAYS);
        if (cache != null) {
            cache.clear();
        }
    }

    private static void validateYear(int year) {
        if (year < 2000 || year > 2100) {
            throw new RequestValidationException("Год календаря должен быть в диапазоне 2000–2100");
        }
    }

    private static LocalDate start(int year) {
        return LocalDate.of(year, 1, 1);
    }

    private static LocalDate end(int year) {
        return LocalDate.of(year, 12, 31);
    }
}
