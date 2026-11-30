package by.ticketflow.ticket.report.application;

import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.report.api.ReportDtos.DashboardResponse;
import by.ticketflow.ticket.report.api.ReportDtos.ReportResponse;
import by.ticketflow.ticket.report.infrastructure.ReportRepository;
import by.ticketflow.ticket.report.infrastructure.ReportRepository.Period;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReportService {

    private record Metric(String key, String title) {}

    private static final List<Metric> AI_METRICS = List.of(
            new Metric("classified", "Всего классификаций"), new Metric("applied", "Автоприменено"),
            new Metric("accepted", "Принято"), new Metric("modified", "Изменено"),
            new Metric("rejected", "Отклонено"), new Metric("failed", "Ошибки ИИ"),
            new Metric("pending", "Ожидают решения"),
            new Metric("automation", "Доля автоклассификации ИИ, %"),
            new Metric("accuracy", "Точность ИИ, %"),
            new Metric("latency", "Ср. задержка ИИ, с"), new Metric("questions", "Вопросов ассистенту"),
            new Metric("helped", "Помогло"), new Metric("deflection", "Доля предотвращённых обращений, %"));

    private final ReportRepository repository;
    private final SettingsService settings;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public DashboardResponse dashboard(Long groupId) {
        Instant now = clock.instant();
        return new DashboardResponse(now, repository.counters(groupId), repository.dueTickets(groupId, now, false),
                repository.dueTickets(groupId, now, true),
                repository.load(groupId, settings.getInt("routing.max_active_tickets_per_agent")),
                repository.byPriority(groupId));
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ReportResponse report(ReportCode code, LocalDate from, LocalDate to, Long groupId) {
        Period period = period(from, to, groupId);
        List<Map<String, Object>> rows;
        List<Map<String, Object>> series = List.of();
        Map<String, Object> totals = null;
        switch (code) {
            case R1 -> {
                var result = repository.sla(period);
                rows = result.stream().filter(row -> !Boolean.TRUE.equals(row.get("total"))).toList();
                totals = result.stream().filter(row -> Boolean.TRUE.equals(row.get("total"))).findFirst().orElse(null);
            }
            case R2 -> rows = repository.agents(period);
            case R3 -> {
                rows = repository.categories(period);
                series = repository.series(period);
            }
            case R4 -> {
                var values = repository.ai(period);
                rows = AI_METRICS.stream().map(metric -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("key", metric.key());
                    row.put("metric", metric.title());
                    row.put("value", values.get(metric.key()));
                    return row;
                }).toList();
            }
            default -> throw new IllegalStateException("Неизвестный отчёт");
        }
        return new ReportResponse(code.name(), code.title(), period.from(), period.to(), groupId,
                code.columns(), rows, totals, series);
    }

    private Period period(LocalDate from, LocalDate to, Long groupId) {
        LocalDate end = to == null ? LocalDate.now(clock.withZone(SlaCalculator.MINSK)) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        long difference = ChronoUnit.DAYS.between(start, end);
        if (difference < 0 || difference >= 366 || end.getYear() > 9999 || start.getYear() < 1) {
            throw new BusinessRuleViolationException("Выберите период от 1 до 366 дней");
        }
        return new Period(start, end, start.atStartOfDay(SlaCalculator.MINSK).toInstant(),
                end.plusDays(1).atStartOfDay(SlaCalculator.MINSK).toInstant(), groupId);
    }
}
