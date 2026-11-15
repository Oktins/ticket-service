package by.ticketflow.ticket.routing.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настройки запуска маршрутизации.
 *
 * @param afterCommitEnabled маршрутизировать по правилам сразу после создания, когда ИИ выключен
 * @param fallback           резервная джоба для обращений без исполнителя
 */
@ConfigurationProperties(prefix = "ticketflow.routing")
public record RoutingProperties(
        @DefaultValue("true") boolean afterCommitEnabled,
        @DefaultValue Fallback fallback) {

    public record Fallback(@DefaultValue("true") boolean enabled, @DefaultValue("100") int batchSize) {
    }
}
