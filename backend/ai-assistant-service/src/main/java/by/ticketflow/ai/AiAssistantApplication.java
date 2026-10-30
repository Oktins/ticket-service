package by.ticketflow.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Каркас ИИ-ассистента. Бизнес-логика, Kafka и вызовы LLM подключаются на этапе 3.
 */
@SpringBootApplication
public class AiAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiAssistantApplication.class, args);
    }
}
