package by.ticketflow.ticket.routing;

import by.ticketflow.ticket.routing.domain.AgentLoad;
import by.ticketflow.ticket.routing.domain.AgentSelector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSelectorTest {

    private static final Instant EARLIER = Instant.parse("2026-11-10T09:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-12T09:00:00Z");

    @Test
    @DisplayName("Выбирается наименее загруженный агент")
    void select_leastLoaded() {
        var chosen = AgentSelector.select(List.of(
                new AgentLoad(1L, 5, EARLIER), new AgentLoad(2L, 2, LATER), new AgentLoad(3L, 3, EARLIER)), 15);

        assertThat(chosen).map(AgentLoad::agentId).contains(2L);
    }

    @Test
    @DisplayName("При равной нагрузке — тот, кто дольше не получал обращений")
    void select_tie_prefersEarlierLastAssignment() {
        var chosen = AgentSelector.select(List.of(
                new AgentLoad(1L, 2, LATER), new AgentLoad(2L, 2, EARLIER), new AgentLoad(3L, 4, EARLIER)), 15);

        assertThat(chosen).map(AgentLoad::agentId).contains(2L);
    }

    @Test
    @DisplayName("Агент, никогда не получавший обращений, идёт первым")
    void select_tie_prefersNeverAssigned() {
        var chosen = AgentSelector.select(List.of(
                new AgentLoad(1L, 0, EARLIER), new AgentLoad(2L, 0, null)), 15);

        assertThat(chosen).map(AgentLoad::agentId).contains(2L);
    }

    @Test
    @DisplayName("При полном равенстве — меньший id")
    void select_tie_prefersSmallerId() {
        var chosen = AgentSelector.select(List.of(
                new AgentLoad(7L, 1, EARLIER), new AgentLoad(4L, 1, EARLIER), new AgentLoad(9L, 1, EARLIER)), 15);

        assertThat(chosen).map(AgentLoad::agentId).contains(4L);
    }

    @Test
    @DisplayName("Агенты с нагрузкой не ниже лимита отбрасываются")
    void select_skipsAgentsAtLimit() {
        assertThat(AgentSelector.select(List.of(new AgentLoad(1L, 3, null), new AgentLoad(2L, 4, null)), 4))
                .map(AgentLoad::agentId).contains(1L);
        assertThat(AgentSelector.select(List.of(new AgentLoad(1L, 4, null), new AgentLoad(2L, 9, null)), 4)).isEmpty();
        assertThat(AgentSelector.select(List.of(), 4)).isEmpty();
    }
}
