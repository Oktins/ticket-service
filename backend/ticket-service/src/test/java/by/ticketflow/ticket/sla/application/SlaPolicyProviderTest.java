package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import by.ticketflow.ticket.sla.infrastructure.SlaPolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(SlaPolicyProviderTest.Config.class)
class SlaPolicyProviderTest {

    private static final SlaPolicyRepository REPOSITORY = mock(SlaPolicyRepository.class);

    @Autowired
    private SlaPolicyProvider provider;
    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.reset(REPOSITORY);
        cacheManager.getCache(CacheConfig.SLA_POLICIES).clear();
        SlaPolicy policy = new SlaPolicy();
        policy.setId(3L);
        policy.setPriority(Priority.MEDIUM);
        policy.setName("Средний");
        policy.setFirstResponseMinutes(240);
        policy.setResolutionMinutes(1620);
        policy.setActive(true);
        when(REPOSITORY.findByPriorityAndActiveTrue(Priority.MEDIUM)).thenReturn(Optional.of(policy));
    }

    @Test
    void active_secondCall_doesNotHitRepository() {
        assertThat(provider.active(Priority.MEDIUM).resolutionMinutes()).isEqualTo(1620);
        assertThat(provider.active(Priority.MEDIUM).resolutionMinutes()).isEqualTo(1620);
        verify(REPOSITORY, times(1)).findByPriorityAndActiveTrue(Priority.MEDIUM);
    }

    @Configuration
    @EnableCaching
    static class Config {
        @Bean
        CacheManager cacheManager() {
            return new CacheConfig().cacheManager();
        }

        @Bean
        SlaPolicyRepository slaPolicyRepository() {
            return REPOSITORY;
        }

        @Bean
        SlaPolicyProvider slaPolicyProvider(SlaPolicyRepository repository) {
            return new SlaPolicyProvider(repository);
        }
    }
}
