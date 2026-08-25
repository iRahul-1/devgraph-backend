package com.devgraph.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata and the bearer-token scheme, so Swagger UI's "Authorize" button
 * can be used to exercise the protected endpoints.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI devGraphOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("DevGraph AI API")
                        .version("v1")
                        .description("""
                                AI-assisted developer career and learning-path API backed by CognoDB,
                                a managed graph database accessed with openCypher over Bolt.

                                Authentication: call POST /api/auth/login, then send the returned token
                                as `Authorization: Bearer <token>`. Only the two /api/auth endpoints and
                                /api/health are public.""")
                        .license(new License().name("Take-home assignment")))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT issued by POST /api/auth/login")));
    }
}
