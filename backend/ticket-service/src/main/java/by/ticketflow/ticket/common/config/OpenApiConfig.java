package by.ticketflow.ticket.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER = "bearer-jwt";

    @Bean
    public OpenAPI ticketFlowOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("TicketFlow API")
                        .version("v1")
                        .description("API тикет-сервиса: аутентификация, обращения, SLA и администрирование справочников."))
                .addSecurityItem(new SecurityRequirement().addList(BEARER))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .name(BEARER)
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Access JWT. Получите токен через POST /api/v1/auth/login.")));
    }

    @Bean
    public GroupedOpenApi authApi() {
        return GroupedOpenApi.builder().group("auth").displayName("Аутентификация").pathsToMatch("/api/v1/auth/**").build();
    }

    @Bean
    public GroupedOpenApi ticketApi() {
        return GroupedOpenApi.builder().group("tickets").displayName("Обращения").pathsToMatch("/api/v1/tickets/**").build();
    }

    @Bean
    public GroupedOpenApi referenceApi() {
        return GroupedOpenApi.builder()
                .group("reference")
                .displayName("Справочники")
                .pathsToMatch("/api/v1/categories", "/api/v1/support-groups", "/api/v1/support-groups/**")
                .build();
    }

    @Bean
    public GroupedOpenApi adminApi() {
        return GroupedOpenApi.builder().group("admin").displayName("Администрирование").pathsToMatch("/api/v1/admin/**").build();
    }
}
