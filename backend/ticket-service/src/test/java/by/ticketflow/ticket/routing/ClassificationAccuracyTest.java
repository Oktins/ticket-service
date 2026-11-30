package by.ticketflow.ticket.routing;

import by.ticketflow.ticket.admin.infrastructure.CategoryKeywordRepository;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier.CategoryRules;
import by.ticketflow.ticket.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ClassificationAccuracyTest extends IntegrationTestBase {

    @Autowired
    CategoryKeywordRepository keywords;

    @Test
    void rulesReachMinimumCategoryAccuracyOnControlSet() throws Exception {
        var cases = JsonMapper.shared().readTree(Path.of("../../docs/eval/control-set.json").toFile());
        var expectedCodes = new java.util.HashSet<String>();
        cases.forEach(entry -> expectedCodes.add(entry.path("category").asText()));
        var rules = categoryRepository.findAll().stream()
                .filter(category -> expectedCodes.contains(category.getCode()))
                .map(category -> new CategoryRules(category.getId(), category.getCode(),
                        keywords.findByCategoryIdOrderByKeywordAsc(category.getId()).stream()
                                .collect(Collectors.toMap(item -> item.getKeyword(), item -> (int) item.getWeight()))))
                .toList();
        var codes = rules.stream().collect(Collectors.toMap(CategoryRules::id, CategoryRules::code));
        var classifier = new RuleBasedClassifier();
        var byCategory = new LinkedHashMap<String, Integer>();
        int correct = 0;
        int priority = 0;
        long started = System.nanoTime();
        for (var entry : cases) {
            var result = classifier.classify(entry.path("subject").asText(), entry.path("description").asText(), rules, null);
            String expected = entry.path("category").asText();
            boolean hit = expected.equals(codes.get(result.categoryId()));
            byCategory.merge(expected, hit ? 1 : 0, Integer::sum);
            correct += hit ? 1 : 0;
            priority += result.priority().name().equals(entry.path("priority").asText()) ? 1 : 0;
        }
        double mean = (System.nanoTime() - started) / (1_000_000.0 * cases.size());
        StringBuilder text = new StringBuilder("# Классификация по правилам\n\n")
                .append("- Категория: ").append(correct).append(" / ").append(cases.size()).append('\n')
                .append("- Приоритет: ").append(priority).append(" / ").append(cases.size()).append('\n')
                .append("- Среднее время: ").append(String.format(java.util.Locale.ROOT, "%.2f мс%n", mean))
                .append("\n| Категория | Верно из 6 |\n|---|---|\n");
        byCategory.forEach((code, count) -> text.append("| ").append(code).append(" | ").append(count).append(" |\n"));
        Files.writeString(Path.of("target/results-rules.md"), text);
        assertThat(cases.size()).isEqualTo(48);
        assertThat((double) correct / cases.size()).isGreaterThanOrEqualTo(0.60);
    }
}
