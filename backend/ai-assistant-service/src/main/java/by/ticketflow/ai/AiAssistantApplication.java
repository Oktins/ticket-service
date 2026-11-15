package by.ticketflow.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * ИИ-ассистент: получает запросы на анализ обращений из Kafka, вызывает LLM и публикует результат.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AiAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiAssistantApplication.class, args);
    }
}
