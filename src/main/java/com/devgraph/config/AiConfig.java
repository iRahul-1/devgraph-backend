package com.devgraph.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/**
 * Spring AI wiring.
 *
 * <p>The graph half of this application has to stay usable without an OpenAI account,
 * which drives two decisions:
 *
 * <ul>
 *   <li>{@code spring.ai.openai.api-key} falls back to {@link #PLACEHOLDER_API_KEY}
 *       rather than an empty string, because Spring AI's OpenAI auto-configuration
 *       asserts the key is non-blank and would otherwise fail the whole context.</li>
 *   <li>The {@link ChatClient} bean is only created for a real key. When it is absent,
 *       {@link com.devgraph.service.AiService} answers from the graph alone instead of
 *       failing the request.</li>
 * </ul>
 */
@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    /** Sentinel meaning "no OPENAI_API_KEY was supplied". */
    public static final String PLACEHOLDER_API_KEY = "not-configured";

    private static final String API_KEY_PROPERTY = "spring.ai.openai.api-key";

    /**
     * The grounding contract for the assistant. Instructing the model to treat the graph
     * context as its only source of facts is what keeps generated learning paths
     * consistent with the data actually in CognoDB.
     */
    public static final String SYSTEM_PROMPT = """
            You are DevGraph AI, a developer career assistant.

            Use ONLY the provided graph context when making factual claims about the user's \
            skills, target role, prerequisites, technologies and learning path.

            Do not invent skills or relationships that are not present in the context.

            Explain recommendations clearly.

            When recommending a learning order, respect prerequisite relationships.

            Keep the answer concise: at most three short paragraphs or a short list. \
            Address the user directly. If the context is empty or does not cover the \
            question, say so plainly and suggest what the user should set up first \
            (for example choosing a target role or adding their current skills).
            """;

    @Bean
    @Conditional(OpenAiKeyConfigured.class)
    public ChatClient devGraphChatClient(
            ChatClient.Builder builder,
            @Value("${spring.ai.openai.base-url:}") String baseUrl,
            @Value("${spring.ai.openai.chat.completions-path:}") String completionsPath,
            @Value("${spring.ai.openai.chat.options.model:}") String model) {

        // Log the resolved endpoint - never the key. A mistyped base URL or completions
        // path otherwise surfaces only as an opaque URI error on the first request, with
        // nothing in the logs to say which value was wrong.
        log.info("AI assistant enabled: model={}, endpoint={}{}", model, baseUrl, completionsPath);
        return builder.defaultSystem(SYSTEM_PROMPT).build();
    }

    /** True only when a real API key is present, not the placeholder. */
    static class OpenAiKeyConfigured implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String apiKey = context.getEnvironment().getProperty(API_KEY_PROPERTY, "");
            boolean configured = StringUtils.hasText(apiKey)
                    && !PLACEHOLDER_API_KEY.equals(apiKey.trim());

            if (!configured) {
                log.warn("No OPENAI_API_KEY configured. /api/ai/advice will return a "
                        + "deterministic answer derived from the CognoDB graph instead of "
                        + "calling an LLM.");
            }
            return configured;
        }
    }
}
