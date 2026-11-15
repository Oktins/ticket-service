package by.ticketflow.ticket.assistant.application;

import by.ticketflow.contracts.ReplyDraftRequest;
import by.ticketflow.contracts.ReplyDraftResponse;
import by.ticketflow.contracts.SelfServiceRequest;
import by.ticketflow.contracts.SelfServiceResponse;

/**
 * Порт синхронных функций ИИ-ассистента. Реализация — адаптер REST к ai-assistant-service.
 * Любая неудача после повторов — {@code AiUnavailableException} (HTTP 503, код AI_UNAVAILABLE).
 */
public interface AssistantClient {

    ReplyDraftResponse replyDraft(ReplyDraftRequest request);

    SelfServiceResponse selfService(SelfServiceRequest request);

    /** Отвечает ли ИИ-сервис на проверку состояния. */
    boolean available();
}
