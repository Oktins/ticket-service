package by.ticketflow.ticket.support;

import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.knowledge.infrastructure.KnowledgeArticleRepository;
import by.ticketflow.ticket.user.domain.UserAccount;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.UUID;

/**
 * Тесты функций ассистента: ai-assistant-service заменён WireMock.
 * Статьи создаются со своим уникальным словом, поэтому поиск не цепляет статьи других тестов.
 */
public abstract class AssistantTestSupport extends RoutingTestSupport {

    protected static final WireMockServer AI = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    protected static final String SELF_SERVICE = "/internal/v1/ai/self-service";
    protected static final String REPLY_DRAFT = "/internal/v1/ai/reply-draft";

    static {
        AI.start();
    }

    @DynamicPropertySource
    static void assistant(DynamicPropertyRegistry registry) {
        registry.add("ticketflow.assistant.base-url", AI::baseUrl);
    }

    @Autowired
    protected KnowledgeArticleRepository articleRepository;

    @BeforeEach
    void resetAi() {
        AI.resetAll();
    }

    protected static String uniqueWord() {
        return "квазар" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected KnowledgeArticle article(UserAccount author, String title, String content, ArticleStatus status, Long categoryId) {
        KnowledgeArticle article = new KnowledgeArticle();
        article.setTitle(title);
        article.setContent(content);
        article.setStatus(status);
        article.setAuthor(author);
        if (categoryId != null) {
            Category category = categoryRepository.findById(categoryId).orElseThrow();
            article.setCategory(category);
        }
        if (status == ArticleStatus.PUBLISHED) {
            article.setPublishedAt(MutableClock.INSTANCE.instant());
        }
        return articleRepository.saveAndFlush(article);
    }
}
