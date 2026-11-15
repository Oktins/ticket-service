package by.ticketflow.ticket.common.config;

import by.ticketflow.ticket.calendar.domain.IsDayOffResponseParser;
import by.ticketflow.ticket.sla.domain.BusinessDayClassifier;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import by.ticketflow.ticket.ticket.domain.TicketStateMachine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
@EnableScheduling
public class AppConfig {

    public static final ZoneId MINSK = ZoneId.of("Europe/Minsk");

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock clock() {
        return Clock.system(MINSK);
    }

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(Instant.now(clock));
    }

    @Bean
    public SlaCalculator slaCalculator(BusinessDayClassifier days) {
        return new SlaCalculator(days);
    }

    @Bean
    public RuleBasedClassifier ruleBasedClassifier() {
        return new RuleBasedClassifier();
    }

    @Bean
    public TicketStateMachine ticketStateMachine() {
        return new TicketStateMachine();
    }

    @Bean
    public IsDayOffResponseParser isDayOffResponseParser() {
        return new IsDayOffResponseParser();
    }

    @Bean
    public RestClient isDayOffRestClient(CalendarProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(properties.readTimeout());
        return RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.baseUrl()))
                .requestFactory(factory)
                .build();
    }

    private static String trimTrailingSlash(String url) {
        if (url == null) {
            return "https://isdayoff.ru";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
