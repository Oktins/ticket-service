package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import by.ticketflow.ticket.sla.infrastructure.SlaPolicyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Отдельный бин, чтобы {@code @Cacheable} не обходился самовызовом из {@code SlaService}.
 */
@Service
@RequiredArgsConstructor
public class SlaPolicyProvider {

    private final SlaPolicyRepository repository;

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
}
