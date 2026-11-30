package by.ticketflow.ticket.report.application;

import by.ticketflow.ticket.report.api.ReportDtos.Column;
import by.ticketflow.ticket.report.api.ReportDtos.ReportResponse;
import by.ticketflow.ticket.common.domain.Priority;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class ReportCsv {

    private ReportCsv() {}

    public static byte[] encode(ReportResponse report) {
        StringBuilder csv = new StringBuilder("\uFEFF");
        append(csv, report.columns().stream().map(Column::title).toList());
        for (Map<String, Object> row : report.rows()) {
            appendRow(csv, report.columns(), row);
        }
        if (report.totals() != null) {
            appendRow(csv, report.columns(), report.totals());
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendRow(StringBuilder csv, List<Column> columns, Map<String, Object> row) {
        append(csv, columns.stream().map(column -> format(column.key(), row.get(column.key()))).toList());
    }

    private static String format(String key, Object value) {
        if (value == null) return "";
        if (value instanceof BigDecimal decimal) return decimal.toPlainString().replace('.', ',');
        if (value instanceof Number number) return number.toString().replace('.', ',');
        if ("priority".equals(key)) {
            return switch (Priority.valueOf(value.toString())) {
                case CRITICAL -> "Критический";
                case HIGH -> "Высокий";
                case MEDIUM -> "Средний";
                case LOW -> "Низкий";
            };
        }
        String text = value.toString();
        String trimmed = text.stripLeading();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0 ? "'" + text : text;
    }

    private static void append(StringBuilder csv, List<String> cells) {
        csv.append(cells.stream().map(ReportCsv::quote).collect(Collectors.joining(";"))).append("\r\n");
    }

    private static String quote(String cell) {
        if (cell.contains(";") || cell.contains("\"") || cell.contains("\r") || cell.contains("\n")) {
            return "\"" + cell.replace("\"", "\"\"") + "\"";
        }
        return cell;
    }
}
