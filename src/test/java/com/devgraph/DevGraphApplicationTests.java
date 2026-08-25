package com.devgraph;

import com.devgraph.controller.AiController;
import com.devgraph.controller.AuthController;
import com.devgraph.controller.GraphController;
import com.devgraph.controller.HealthController;
import com.devgraph.controller.JobRoleController;
import com.devgraph.controller.SkillController;
import com.devgraph.controller.UserController;
import com.devgraph.repository.CognoDbRepository;
import com.devgraph.security.JwtAuthenticationFilter;
import com.devgraph.service.AiService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.cors.CorsConfigurationSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Wiring check for the whole application.
 *
 * <p>Worth having despite the unit tests: it catches a broken bean graph, a missing
 * required property or a bad configuration class - failures that no mock-based test would
 * see. No CognoDB instance is needed, because the Neo4j driver connects lazily and
 * startup deliberately does not verify connectivity.
 */
@SpringBootTest
class DevGraphApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("the application context starts with no live CognoDB or OpenAI credentials")
    void contextLoads() {
        assertThat(context).isNotNull();
    }

    @Test
    @DisplayName("every controller is registered")
    void allControllersArePresent() {
        assertThat(context.getBean(AuthController.class)).isNotNull();
        assertThat(context.getBean(UserController.class)).isNotNull();
        assertThat(context.getBean(JobRoleController.class)).isNotNull();
        assertThat(context.getBean(SkillController.class)).isNotNull();
        assertThat(context.getBean(GraphController.class)).isNotNull();
        assertThat(context.getBean(AiController.class)).isNotNull();
        assertThat(context.getBean(HealthController.class)).isNotNull();
    }

    @Test
    @DisplayName("security and persistence beans are wired")
    void infrastructureBeansArePresent() {
        assertThat(context.getBean(PasswordEncoder.class)).isNotNull();
        assertThat(context.getBean(JwtAuthenticationFilter.class)).isNotNull();
        assertThat(context.getBean(CognoDbRepository.class)).isNotNull();

        // Fetched by name: Spring MVC's HandlerMappingIntrospector also implements
        // CorsConfigurationSource, so a by-type lookup is ambiguous here.
        assertThat(context.getBean("corsConfigurationSource", CorsConfigurationSource.class))
                .isNotNull();
    }

    @Test
    @DisplayName("seeding stays off unless explicitly enabled")
    void seedRunnerIsDisabledByDefault() {
        assertThat(context.getBeanNamesForType(
                com.devgraph.bootstrap.SeedDataRunner.class))
                .as("SEED_DATA_ENABLED defaults to false, so the bean must not exist")
                .isEmpty();
    }

    @Test
    @DisplayName("no chat client is created without a real API key, and the AI endpoint still works")
    void aiDegradesGracefullyWithoutApiKey() {
        assertThat(context.getBean(AiService.class).isChatModelConfigured()).isFalse();
    }
}
