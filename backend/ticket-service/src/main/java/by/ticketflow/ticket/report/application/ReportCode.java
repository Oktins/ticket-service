package by.ticketflow.ticket.report.application;

import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.report.api.ReportDtos.Column;
import by.ticketflow.ticket.report.api.ReportDtos.ColumnType;

import java.util.List;
import java.util.Locale;

import static by.ticketflow.ticket.report.api.ReportDtos.ColumnType.*;

public enum ReportCode {
    R1("Соблюдение SLA", List.of(
            c("group_name", "Группа", STRING), c("priority", "Приоритет", STRING),
            c("resolved", "Решено", INT), c("in_time", "Решено в срок", INT),
            c("sla_percent", "% в срок", PERCENT), c("first_breaches", "Нарушений первого ответа", INT),
            c("first_hours", "Ср. время первого ответа, раб. ч", HOURS),
            c("resolution_hours", "Ср. время решения, раб. ч", HOURS))),
    R2("Эффективность агентов", List.of(
            c("agent", "Агент", STRING), c("assigned", "Назначено за период", INT),
            c("resolved", "Решено", INT), c("active", "Активных сейчас", INT),
            c("resolution_hours", "Ср. время решения, раб. ч", HOURS),
            c("sla_percent", "% в SLA", PERCENT), c("csat", "Ср. оценка", DECIMAL),
            c("reopened", "Переоткрытий", INT))),
    R3("Категории и динамика", List.of(
            c("category", "Категория", STRING), c("count", "Обращений", INT), c("share", "Доля, %", PERCENT))),
    R4("Эффективность ИИ", List.of(c("metric", "Показатель", STRING), c("value", "Значение", DECIMAL)));

    private final String title;
    private final List<Column> columns;

    ReportCode(String title, List<Column> columns) {
        this.title = title;
        this.columns = columns;
    }

    public String title() {
        return title;
    }

    public List<Column> columns() {
        return columns;
    }

    public static ReportCode parse(String raw) {
        try {
            return valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new NotFoundException("Отчёт не найден");
        }
    }

    private static Column c(String key, String title, ColumnType type) {
        return new Column(key, title, type);
    }
}
