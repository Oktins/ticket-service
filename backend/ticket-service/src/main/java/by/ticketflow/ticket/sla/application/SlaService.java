package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import by.ticketflow.ticket.sla.infrastructure.SlaPolicyRepository;
import by.ticketflow.ticket.ticket.domain.Ticket;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SlaService {

    private final SlaPolicyRepository repository;
    private final SlaPolicyProvider policies;
    private final SlaCalculator calculator;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<SlaPolicy> list() {
        return repository.findAllByOrderByIdAsc();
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
                .orElseThrow(() -> new NotFoundException("SLA-политика не найдена"));
        policy.setName(name.trim());
        policy.setFirstResponseMinutes(firstResponseMinutes);
        policy.setResolutionMinutes(resolutionMinutes);
        policy.setActive(active);
        return policy;
    }

    @Transactional
    public void applyInitial(Ticket ticket, Instant baseline) {
        assignDeadlines(ticket, baseline, clock.instant());
    }

    @Transactional
    public void recalculate(Ticket ticket, Instant baseline) {
        assignDeadlines(ticket, baseline, clock.instant());
    }

    /**
     * Добавляет рабочие минуты текущей паузы к накопленному счётчику и заново
     * считает все три срока от {@code created_at}.
     */
    @Transactional
    public void applyPause(Ticket ticket, Instant pausedAt, Instant now) {
        if (pausedAt == null || ticket.getCreatedAt() == null) {
            return;
        }
        long paused = calculator.businessMinutesBetween(pausedAt, now);
        long total = (long) ticket.getSlaPausedMinutes() + paused;
        ticket.setSlaPausedMinutes(total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total);
        ticket.setSlaPausedAt(null);
        assignDeadlines(ticket, ticket.getCreatedAt(), now);
    }

    private void assignDeadlines(Ticket ticket, Instant baseline, Instant now) {
        SlaPolicyView policy = policies.active(ticket.getPriority());
        ticket.setSlaPolicy(repository.getReferenceById(policy.id()));
        long paused = ticket.getSlaPausedMinutes();
        long warningMinutes = Math.round(policy.resolutionMinutes() * 0.8d);
        ticket.setFirstResponseDueAt(calculator.addBusinessMinutes(baseline, policy.firstResponseMinutes() + paused));
        ticket.setResolutionWarningAt(calculator.addBusinessMinutes(baseline, warningMinutes + paused));
        ticket.setResolutionDueAt(calculator.addBusinessMinutes(baseline, policy.resolutionMinutes() + paused));
        if (ticket.getSlaStatus() == SlaStatus.AT_RISK && ticket.getResolutionWarningAt().isAfter(now)) {
            ticket.setSlaStatus(SlaStatus.ON_TRACK);
        }
    }
}
