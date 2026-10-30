package by.ticketflow.ticket.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;

@TestConfiguration
public class TestClockConfiguration {

    @Bean
    @Primary
    Clock clock() {
        return MutableClock.INSTANCE;
    }
}
