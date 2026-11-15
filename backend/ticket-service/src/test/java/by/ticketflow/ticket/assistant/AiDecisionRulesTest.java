package by.ticketflow.ticket.assistant;

import by.ticketflow.ticket.assistant.domain.AiDecision;
import by.ticketflow.ticket.assistant.domain.AiDecisionRules;
import by.ticketflow.ticket.assistant.domain.AiDecisionRules.Effect;
import by.ticketflow.ticket.assistant.domain.AiDecisionRules.Outcome;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.ConflictException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiDecisionRulesTest {

    @ParameterizedTest
    @CsvSource({
            "PENDING, ACCEPT, ACCEPTED, APPLY_SUGGESTED",
            "PENDING, MODIFY, MODIFIED, APPLY_GIVEN",
            "PENDING, REJECT, REJECTED, NONE",
            "APPLIED, ACCEPT, ACCEPTED, NONE",
            "APPLIED, MODIFY, MODIFIED, APPLY_GIVEN",
            "APPLIED, REJECT, REJECTED, NONE"
    })
    @DisplayName("Классификация: таблица решений")
    void classification_decisionTable(AiSuggestionStatus status, AiDecision decision,
                                      AiSuggestionStatus expectedStatus, Effect expectedEffect) {
        Outcome outcome = AiDecisionRules.resolve(AiSuggestionType.CLASSIFICATION, status, decision);

        assertThat(outcome).isEqualTo(new Outcome(expectedStatus, expectedEffect));
    }

    @ParameterizedTest
    @EnumSource(value = AiSuggestionStatus.class, names = {"ACCEPTED", "MODIFIED", "REJECTED"})
    @DisplayName("Повторное решение — конфликт")
    void decidedSuggestion_conflict(AiSuggestionStatus status) {
        for (AiSuggestionType type : new AiSuggestionType[]{AiSuggestionType.CLASSIFICATION, AiSuggestionType.REPLY_DRAFT}) {
            for (AiDecision decision : AiDecision.values()) {
                assertThatThrownBy(() -> AiDecisionRules.resolve(type, status, decision))
                        .isInstanceOf(ConflictException.class);
            }
        }
    }

    @Test
    @DisplayName("По неуспешной подсказке решение не принимается")
    void failedSuggestion_rejected() {
        assertThatThrownBy(() -> AiDecisionRules.resolve(
                AiSuggestionType.CLASSIFICATION, AiSuggestionStatus.FAILED, AiDecision.REJECT))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    @DisplayName("Черновик ответа можно только отклонить")
    void replyDraft_onlyReject() {
        assertThat(AiDecisionRules.resolve(AiSuggestionType.REPLY_DRAFT, AiSuggestionStatus.PENDING, AiDecision.REJECT))
                .isEqualTo(new Outcome(AiSuggestionStatus.REJECTED, Effect.NONE));
        assertThatThrownBy(() -> AiDecisionRules.resolve(
                AiSuggestionType.REPLY_DRAFT, AiSuggestionStatus.PENDING, AiDecision.ACCEPT))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> AiDecisionRules.resolve(
                AiSuggestionType.REPLY_DRAFT, AiSuggestionStatus.PENDING, AiDecision.MODIFY))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    @DisplayName("Ответ самообслуживания сотрудник не решает")
    void selfService_notDecidable() {
        assertThatThrownBy(() -> AiDecisionRules.resolve(
                AiSuggestionType.SELF_SERVICE, AiSuggestionStatus.PENDING, AiDecision.REJECT))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
