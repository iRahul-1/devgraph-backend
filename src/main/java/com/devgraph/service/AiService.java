package com.devgraph.service;

import com.devgraph.config.AiConfig;
import com.devgraph.dto.ai.AiAdviceRequest;
import com.devgraph.dto.ai.AiAdviceResponse;
import com.devgraph.exception.AiUnavailableException;
import com.devgraph.model.GraphContext;
import com.devgraph.model.PrerequisiteEdge;
import com.devgraph.model.Skill;
import com.devgraph.repository.CognoDbRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The retrieval-augmented assistant.
 *
 * <p>The flow is deliberately one-directional:
 * <pre>
 *   question -> fixed Cypher queries -> graph context -> prompt -> ChatClient -> answer
 * </pre>
 *
 * <p>The model never sees or produces Cypher. Retrieval is done by a fixed set of
 * parameterised, reviewed queries keyed on the caller's own user id, so a prompt cannot
 * widen the data the assistant is able to read. That rules out the whole class of
 * text-to-Cypher injection problems an autonomous query agent would introduce.
 *
 * <p>Only the prose {@code answer} comes from the LLM. {@code recommendedSkills} and
 * {@code reasoning} are computed from the graph, so the structured part of the response
 * cannot contain a skill or prerequisite that CognoDB does not actually hold - even if the
 * model hallucinates in its prose.
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    /** Keeps the prompt (and the recommendation list) usefully short. */
    private static final int MAX_RECOMMENDATIONS = 5;
    private static final int MAX_CONTEXT_ITEMS = 12;
    private static final int MAX_REASONS = 5;

    private final CognoDbRepository repository;
    private final SkillService skillService;

    /**
     * Absent when no OpenAI key is configured; see
     * {@link com.devgraph.config.AiConfig}. Resolved lazily through the provider so this
     * service has no hard dependency on the AI stack being wired up.
     */
    private final ObjectProvider<ChatClient> chatClientProvider;

    public AiService(CognoDbRepository repository,
                     SkillService skillService,
                     ObjectProvider<ChatClient> chatClientProvider) {
        this.repository = repository;
        this.skillService = skillService;
        this.chatClientProvider = chatClientProvider;
    }

    /**
     * Answers a career question for the given user.
     *
     * @param userId taken from the verified JWT, never from the request body
     */
    public AiAdviceResponse getAdvice(String userId, AiAdviceRequest request) {
        GraphContext context = repository.loadGraphContext(userId);

        List<Skill> recommended = recommendNextSkills(context);
        List<String> reasoning = buildReasoning(context, recommended);
        String graphContextText = renderContext(context);

        String answer = generateAnswer(request.question(), graphContextText, context, recommended);

        return new AiAdviceResponse(
                answer,
                recommended.stream().map(Skill::name).toList(),
                reasoning);
    }

    /** Exposed for tests and for the prompt-inspection path; contains no secrets. */
    public String buildGraphContext(String userId) {
        return renderContext(repository.loadGraphContext(userId));
    }

    // ================================================= graph-derived answers

    /**
     * The missing skills, ordered so prerequisites come first, capped to a realistic
     * short list. Ordering is what turns a set of gaps into a study plan.
     */
    List<Skill> recommendNextSkills(GraphContext context) {
        if (context.missingSkills().isEmpty()) {
            return List.of();
        }
        return skillService.orderByPrerequisites(context.missingSkills(), context.prerequisites())
                .stream()
                .limit(MAX_RECOMMENDATIONS)
                .toList();
    }

    /**
     * One justification per recommendation, phrased from a real edge in the graph:
     * either a prerequisite the user already holds, or an earlier recommendation.
     */
    List<String> buildReasoning(GraphContext context, List<Skill> recommended) {
        if (recommended.isEmpty()) {
            return List.of();
        }

        Set<String> heldNames = context.currentSkills().stream()
                .map(Skill::name)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Set<String> recommendedNames = recommended.stream()
                .map(Skill::name)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        List<String> reasons = new ArrayList<>();
        Set<String> seenBefore = new LinkedHashSet<>();

        for (Skill skill : recommended) {
            List<String> prerequisiteNames = context.prerequisites().stream()
                    .filter(edge -> edge.toSkillId().equals(skill.id()))
                    .map(PrerequisiteEdge::fromSkillName)
                    .distinct()
                    .toList();

            String held = prerequisiteNames.stream().filter(heldNames::contains).findFirst().orElse(null);
            String earlier = prerequisiteNames.stream()
                    .filter(name -> recommendedNames.contains(name) && seenBefore.contains(name))
                    .findFirst()
                    .orElse(null);

            if (held != null) {
                reasons.add(skill.name() + " builds directly on " + held + ", which you already have.");
            } else if (earlier != null) {
                reasons.add(earlier + " is a prerequisite of " + skill.name()
                        + ", so learn it in that order.");
            } else if (context.hasTargetRole()) {
                reasons.add(context.targetRole().name() + " requires " + skill.name() + ".");
            } else {
                reasons.add(skill.name() + " is missing from your current skill set.");
            }

            seenBefore.add(skill.name());
            if (reasons.size() >= MAX_REASONS) {
                break;
            }
        }

        return List.copyOf(reasons);
    }

    /**
     * Renders the retrieved sub-graph as the plain-text block handed to the model.
     *
     * <p>Every line corresponds to nodes and edges that were actually returned by a query,
     * which is what makes the model's factual claims auditable against the database.
     */
    String renderContext(GraphContext context) {
        StringBuilder text = new StringBuilder();

        text.append("Target role:\n");
        text.append(context.hasTargetRole()
                        ? context.targetRole().name()
                        : "(none selected yet)")
                .append('\n');

        if (context.hasTargetRole() && StringUtils.hasText(context.targetRole().description())) {
            text.append("Target role description:\n")
                    .append(context.targetRole().description()).append('\n');
        }

        appendSkillNames(text, "\nCurrent skills:", context.currentSkills());
        appendSkillNames(text, "\nSkills required by the target role:", context.requiredSkills());
        appendSkillNames(text, "\nMissing skills:", context.missingSkills());

        text.append("\nPrerequisite relationships:\n");
        if (context.prerequisites().isEmpty()) {
            text.append("(none)\n");
        } else {
            context.prerequisites().stream()
                    .limit(MAX_CONTEXT_ITEMS * 2L)
                    .forEach(edge -> text.append(edge.fromSkillName())
                            .append(" -> ").append(edge.toSkillName()).append('\n'));
        }

        text.append("\nRelevant technologies:\n");
        if (context.technologies().isEmpty()) {
            text.append("(none)\n");
        } else {
            context.technologies().stream()
                    .limit(MAX_CONTEXT_ITEMS)
                    .forEach(tech -> text.append(tech.skillName())
                            .append(" uses ").append(tech.technologyName()).append('\n'));
        }

        text.append("\nRelevant learning resources:\n");
        if (context.resources().isEmpty()) {
            text.append("(none)\n");
        } else {
            context.resources().stream()
                    .limit(MAX_CONTEXT_ITEMS)
                    .forEach(resource -> text.append(resource.skillName())
                            .append(": ").append(resource.title())
                            .append(" (").append(resource.url()).append(")\n"));
        }

        return text.toString();
    }

    private static void appendSkillNames(StringBuilder text, String heading, List<Skill> skills) {
        text.append(heading).append('\n');
        if (skills.isEmpty()) {
            text.append("(none)\n");
            return;
        }
        skills.stream().limit(MAX_CONTEXT_ITEMS)
                .forEach(skill -> text.append(skill.name()).append('\n'));
    }

    // ============================================================= LLM call

    private String generateAnswer(String question,
                                  String graphContextText,
                                  GraphContext context,
                                  List<Skill> recommended) {

        ChatClient chatClient = chatClientProvider.getIfAvailable();
        if (chatClient == null) {
            return fallbackAnswer(context, recommended);
        }

        String userMessage = """
                Graph context retrieved from the CognoDB graph database:
                ---
                %s---

                User question:
                %s
                """.formatted(graphContextText, question);

        try {
            String answer = chatClient.prompt()
                    .system(AiConfig.SYSTEM_PROMPT)
                    .user(userMessage)
                    .call()
                    .content();

            return StringUtils.hasText(answer) ? answer.trim() : fallbackAnswer(context, recommended);

        } catch (RuntimeException ex) {
            // Never leak the provider's message (it can echo the request) to the client.
            throw new AiUnavailableException("Chat model call failed.", ex);
        }
    }

    /**
     * Deterministic answer used when no LLM is configured. It only states facts already
     * present in the graph context, so the endpoint stays honest and demonstrable without
     * an OpenAI account.
     */
    private String fallbackAnswer(GraphContext context, List<Skill> recommended) {
        log.debug("Answering from the graph only - no chat model is configured.");

        if (!context.hasTargetRole()) {
            return "No target role is set yet, so I cannot work out a learning path. "
                    + "Pick a target role with PUT /api/users/me/target-role/{roleId} and add the "
                    + "skills you already have, then ask again. "
                    + "(The AI assistant is not configured, so this answer is derived directly "
                    + "from the graph.)";
        }

        if (recommended.isEmpty()) {
            return "According to the graph you already hold every skill that "
                    + context.targetRole().name() + " requires. "
                    + "(The AI assistant is not configured, so this answer is derived directly "
                    + "from the graph.)";
        }

        String order = recommended.stream().map(Skill::name)
                .reduce((first, second) -> first + ", then " + second)
                .orElse("");

        return "To reach " + context.targetRole().name()
                + ", the graph shows " + context.missingSkills().size()
                + " missing skill(s). Respecting the prerequisite edges, learn them in this order: "
                + order + ". "
                + "(The AI assistant is not configured, so this answer is derived directly "
                + "from the graph rather than from a language model.)";
    }

    /** Whether a chat model is wired up. Used by the health endpoint and by tests. */
    public boolean isChatModelConfigured() {
        return chatClientProvider.getIfAvailable() != null;
    }
}
