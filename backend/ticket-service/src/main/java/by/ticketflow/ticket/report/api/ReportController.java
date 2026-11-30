package by.ticketflow.ticket.report.api;

import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.report.api.ReportDtos.DashboardResponse;
import by.ticketflow.ticket.report.api.ReportDtos.ReportResponse;
import by.ticketflow.ticket.report.application.ReportCode;
import by.ticketflow.ticket.report.application.ReportCsv;
import by.ticketflow.ticket.report.application.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('SUPERVISOR', 'ADMIN')")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reports;

    @Operation(summary = "Дашборд SLA и загрузка агентов")
    @GetMapping("/dashboard/sla")
    public DashboardResponse dashboard(@RequestParam(required = false) Long groupId) {
        return reports.dashboard(groupId);
    }

    @Operation(summary = "Сформировать отчёт R1–R4")
    @GetMapping("/reports/{code}")
    public ReportResponse report(@PathVariable String code,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long groupId) {
        return reports.report(ReportCode.parse(code), from, to, groupId);
    }

    @Operation(summary = "Выгрузить отчёт в CSV")
    @GetMapping("/reports/{code}/export")
    public ResponseEntity<byte[]> export(@PathVariable String code,
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long groupId) {
        if (!"csv".equalsIgnoreCase(format)) {
            throw new RequestValidationException("Поддерживается только формат CSV");
        }
        var report = reports.report(ReportCode.parse(code), from, to, groupId);
        String filename = report.code() + "_" + report.from() + "_" + report.to() + ".csv";
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(ReportCsv.encode(report));
    }
}
