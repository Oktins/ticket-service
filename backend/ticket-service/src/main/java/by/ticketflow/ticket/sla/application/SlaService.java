package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import by.ticketflow.ticket.sla.infrastructure.SlaPolicyRepository;
import by.ticketflow.ticket.ticket.domain.Ticket;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SlaService {

    private final SlaPolicyRepository repository;
    private final SlaCalculator calculator;

    @Transactional(readOnly = true)
    public List<SlaPolicy> list() {
        return repository.findAllByOrderByIdAsc();
    }

    @Cacheable(cacheNames = CacheConfig.SLA_POLICIES, key = "#priority.name()")
    @Transactional(readOnly = true)
    public SlaPolicyView active(Priority priority) {
        SlaPolicy policy = repository.findByPriorityAndActiveTrue(priority)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Нет активной SLA-политики для приоритета " + priority));
        return new SlaPolicyView(
                policy.getId(),
                policy.getPriority(),
                policy.getName(),
                policy.getFirstResponseMinutes(),
                policy.getResolutionMinutes(),
                policy.isActive());
    }

    @CacheEvict(cacheNames = CacheConfig.SLA_POLICIES, allEntries = true)
    @Transactional
    public SlaPolicy update(Long id, String name, int firstResponseMinutes, int resolutionMinutes, boolean active) {
        if (firstResponseMinutes <= 0) {
            throw new BusinessRuleViolationException("Срок первого ответа должен быть больше нуля");
        }
        if (resolutionMinutes <= firstResponseMinutes) {
            throw new BusinessRuleViolationException("Срок решения должен быть больше срока первого ответа");
        }
        SlaPolicy policy = repository.findById(id)
                .orElseThrow(() -> new by.ticketflow.ticket.common.exception.NotFoundException("SLA-политика не найдена"));
        policy.setName(name.trim());
        policy.setFirstResponseMinutes(firstResponseMinutes);
        policy.setResolutionMinutes(resolutionMinutes);
        policy.setActive(active);
        return policy;
    }

    @Transactional(readOnly = true)
    public void applyInitial(Ticket ticket, Instant baseline) {
        assign(ticket, baseline, active(ticket.getPriority()));
    }

    @Transactional(readOnly = true)
    public void recalculate(Ticket ticket, Instant baseline) {
        assign(ticket, baseline, active(ticket.getPriority()));
    }

    public void shiftOpenDeadlines(Ticket ticket, Instant pausedAt, Instant now) {
        if (pausedAt == null) {
            return;
        }
        long paused = calculator.businessMinutesBetween(pausedAt, now);
        ticket.setFirstResponseDueAt(shiftIfFuture(ticket.getFirstResponseDueAt(), paused, now));
        ticket.setResolutionWarningAt(shiftIfFuture(ticket.getResolutionWarningAt(), paused, now));
        ticket.setResolutionDueAt(shiftIfFuture(ticket.getResolutionDueAt(), paused, now));
        ticket.setSlaPausedAt(null);
    }

    private void assign(Ticket ticket, Instant baseline, SlaPolicyView policy) {
        ticket.setSlaPolicy(repository.getReferenceById(policy.id()));
        ticket.setFirstResponseDueAt(calculator.addBusinessMinutes(baseline, policy.firstResponseMinutes()));
        long warningMinutes = Math.round(policy.resolutionMinutes() * 0.8d);
        ticket.setResolutionWarningAt(calculator.addBusinessMinutes(baseline, warningMinutes));
        ticket.setResolutionDueAt(calculator.addBusinessMinutes(baseline, policy.resolutionMinutes()));
    }

    private Instant shiftIfFuture(Instant due, long minutes, Instant now) {
        if (due == null || minutes <= 0 || !due.isAfter(now)) {
            return due;
        }
        return calculator.addBusinessMinutes(due, minutes);
    }
}
