package by.ticketflow.ticket.knowledge;

import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService.FoundArticle;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.support.AssistantTestSupport;
import by.ticketflow.ticket.user.domain.UserAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeSearchIT extends AssistantTestSupport {

    @Autowired
    private KnowledgeSearchService search;

    @Test
    @DisplayName("Ранжирование: совпадение в заголовке и по большему числу слов выше; только PUBLISHED")
    void search_ranksAndFiltersByStatus() {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        String word = uniqueWord();
        KnowledgeArticle best = article(author, "Настройка " + word + " на ноутбуке",
                "Клиент " + word + " ставится из каталога программ. После установки импортируйте профиль.",
                ArticleStatus.PUBLISHED, categoryId("NETWORK"));
        KnowledgeArticle weaker = article(author, "Общие правила работы из дома",
                "Для удалённой работы понадобится " + word + ". Остальные инструкции смотрите в других статьях базы знаний.",
                ArticleStatus.PUBLISHED, categoryId("ACCESS"));
        article(author, "Черновик про " + word, "Текст про " + word + " ещё не готов.", ArticleStatus.DRAFT, categoryId("NETWORK"));
        article(author, "Архив про " + word, "Устаревшая статья про " + word + ".", ArticleStatus.ARCHIVED, categoryId("NETWORK"));

        List<FoundArticle> found = search.search("Не работает " + word + " на моём ноутбуке", null, 3);

        assertThat(found).extracting(FoundArticle::id).containsExactly(best.getId(), weaker.getId());
        assertThat(found.getFirst().title()).isEqualTo(best.getTitle());
        assertThat(found.getFirst().excerpt()).contains("«" + word + "»").doesNotContain("<b>");
    }

    @Test
    @DisplayName("Фильтр по категории и лимит")
    void search_filtersByCategoryAndLimits() {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        String word = uniqueWord();
        KnowledgeArticle network = article(author, "Сеть и " + word, "Про " + word + " в сети.",
                ArticleStatus.PUBLISHED, categoryId("NETWORK"));
        KnowledgeArticle access = article(author, "Доступ и " + word, "Про " + word + " и доступ.",
                ArticleStatus.PUBLISHED, categoryId("ACCESS"));

        assertThat(search.search(word, categoryId("NETWORK"), 3)).extracting(FoundArticle::id).containsExactly(network.getId());
        assertThat(search.search(word, categoryId("BILLING"), 3)).isEmpty();
        assertThat(search.search(word, null, 1)).hasSize(1);
        assertThat(search.search(word, null, 3)).extracting(FoundArticle::id)
                .containsExactlyInAnyOrder(network.getId(), access.getId());
    }

    @Test
    @DisplayName("Пустой запрос, незнакомые слова и служебные символы не дают ошибки")
    void search_handlesOddInput() {
        assertThat(search.search("", null, 3)).isEmpty();
        assertThat(search.search(null, null, 3)).isEmpty();
        assertThat(search.search("?!… — : \" ' ( ) & | -", null, 3)).isEmpty();
        assertThat(search.search("зюзюка" + uniqueWord() + " \"or\" -not: (a|b) & 'x'", null, 3)).isEmpty();
    }
}
