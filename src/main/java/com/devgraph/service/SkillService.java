package com.devgraph.service;

import com.devgraph.dto.skill.LearningPathResponse;
import com.devgraph.dto.skill.ResourceResponse;
import com.devgraph.dto.skill.SkillDetailResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.devgraph.dto.skill.TechnologyResponse;
import com.devgraph.dto.user.SkillGapResponse;
import com.devgraph.exception.BadRequestException;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.mapper.DtoMapper;
import com.devgraph.model.PrerequisiteEdge;
import com.devgraph.model.Skill;
import com.devgraph.model.SkillGap;
import com.devgraph.repository.CognoDbRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Skill catalogue, gap analysis and learning-order logic.
 */
@Service
public class SkillService {

    private final CognoDbRepository repository;

    public SkillService(CognoDbRepository repository) {
        this.repository = repository;
    }

    // ============================================================= catalogue

    public List<SkillResponse> getAllSkills() {
        return DtoMapper.toSkillResponses(repository.findAllSkills());
    }

    /** A skill plus its immediate graph neighbourhood: prerequisites, successors, tech and resources. */
    public SkillDetailResponse getSkillDetail(String skillId) {
        Skill skill = repository.findSkillById(skillId)
                .orElseThrow(() -> ResourceNotFoundException.of("Skill", skillId));

        return new SkillDetailResponse(
                skill.id(),
                skill.name(),
                skill.category(),
                skill.description(),
                DtoMapper.toSkillResponses(repository.findSkillPrerequisites(skillId)),
                DtoMapper.toSkillResponses(repository.findSkillUnlocks(skillId)),
                DtoMapper.toTechnologyResponses(repository.findSkillTechnologies(skillId)),
                DtoMapper.toResourceResponses(repository.findSkillResources(skillId)));
    }

    /** Query E: {@code (Skill)-[:USES]->(Technology)}. */
    public List<TechnologyResponse> getSkillTechnologies(String skillId) {
        requireSkill(skillId);
        return DtoMapper.toTechnologyResponses(repository.findSkillTechnologies(skillId));
    }

    /** Query F: {@code (Resource)-[:TEACHES]->(Skill)}. */
    public List<ResourceResponse> getSkillResources(String skillId) {
        requireSkill(skillId);
        return DtoMapper.toResourceResponses(repository.findSkillResources(skillId));
    }

    // ============================================================ skill gap

    /**
     * The gap between the user's target role and what they already know.
     *
     * <p>The subtraction itself happens inside CognoDB (see
     * {@link com.devgraph.repository.CypherQueries#CALCULATE_SKILL_GAP}); this method
     * orders the result so the missing skills come back in a sensible learning sequence
     * rather than an arbitrary one.
     */
    public SkillGapResponse getSkillGap(String userId) {
        SkillGap gap = repository.calculateSkillGap(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));

        List<Skill> missing = gap.hasTargetRole()
                ? orderByPrerequisites(gap.missingSkills(),
                        repository.findPrerequisiteEdgesForRole(gap.targetRole().id()))
                : gap.missingSkills();

        return new SkillGapResponse(
                gap.hasTargetRole() ? gap.targetRole().name() : null,
                names(gap.currentSkills()),
                names(missing));
    }

    // ========================================================= learning path

    /**
     * Query D: the shortest PREREQUISITE_OF chain between two skills.
     *
     * <p>Both endpoints are validated first so an unknown id produces a 404 rather than
     * an empty path that looks like "these skills are unrelated".
     */
    public LearningPathResponse getLearningPath(String fromSkillId, String toSkillId) {
        if (fromSkillId.equals(toSkillId)) {
            throw new BadRequestException("The start and end skill must be different.");
        }
        repository.findSkillById(fromSkillId)
                .orElseThrow(() -> ResourceNotFoundException.of("Skill", fromSkillId));
        repository.findSkillById(toSkillId)
                .orElseThrow(() -> ResourceNotFoundException.of("Skill", toSkillId));

        List<Skill> steps = repository.findLearningPath(fromSkillId, toSkillId);
        int hops = steps.isEmpty() ? 0 : steps.size() - 1;

        return new LearningPathResponse(
                fromSkillId, toSkillId, hops, DtoMapper.toSkillResponses(steps));
    }

    // ====================================================== learning order

    /**
     * Orders skills so that a prerequisite always appears before the skill it unlocks.
     *
     * <p>A depth-bounded traversal can return the same skill through several paths and in
     * no particular order, so a plain list of missing skills is not directly actionable.
     * This is a Kahn topological sort over the sub-graph induced by {@code skills}: edges
     * whose other endpoint is outside the set are ignored, because a prerequisite the user
     * already holds must not delay anything.
     *
     * <p>Ties are broken alphabetically so the output is deterministic, and any skills left
     * over by a cycle in the data are appended rather than dropped - bad data degrades the
     * ordering, it never loses a recommendation.
     */
    public List<Skill> orderByPrerequisites(List<Skill> skills, List<PrerequisiteEdge> edges) {
        if (skills.size() < 2) {
            return skills;
        }

        Map<String, Skill> byId = new LinkedHashMap<>();
        for (Skill skill : skills) {
            byId.put(skill.id(), skill);
        }

        Map<String, Set<String>> successors = new HashMap<>();
        Map<String, Integer> inDegree = new HashMap<>();
        byId.keySet().forEach(id -> {
            successors.put(id, new LinkedHashSet<>());
            inDegree.put(id, 0);
        });

        for (PrerequisiteEdge edge : edges) {
            String from = edge.fromSkillId();
            String to = edge.toSkillId();
            if (from.equals(to) || !byId.containsKey(from) || !byId.containsKey(to)) {
                continue;
            }
            if (successors.get(from).add(to)) {
                inDegree.merge(to, 1, Integer::sum);
            }
        }

        Comparator<String> byName = Comparator.comparing(id -> byId.get(id).name(),
                Comparator.nullsLast(String::compareToIgnoreCase));

        List<String> ready = new ArrayList<>();
        inDegree.forEach((id, degree) -> {
            if (degree == 0) {
                ready.add(id);
            }
        });
        ready.sort(byName);

        Deque<String> queue = new ArrayDeque<>(ready);
        List<Skill> ordered = new ArrayList<>(skills.size());
        Set<String> emitted = new HashSet<>();

        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!emitted.add(current)) {
                continue;
            }
            ordered.add(byId.get(current));

            List<String> unlocked = new ArrayList<>();
            for (String next : successors.get(current)) {
                if (inDegree.merge(next, -1, Integer::sum) == 0) {
                    unlocked.add(next);
                }
            }
            unlocked.sort(byName);
            unlocked.forEach(queue::addLast);
        }

        // Anything still unemitted sits on a cycle; keep it rather than silently drop it.
        byId.forEach((id, skill) -> {
            if (!emitted.contains(id)) {
                ordered.add(skill);
            }
        });

        return List.copyOf(ordered);
    }

    private static List<String> names(List<Skill> skills) {
        return skills.stream().map(Skill::name).toList();
    }

    /** Turns an unknown skill id into a 404 rather than a silently empty list. */
    private Skill requireSkill(String skillId) {
        return repository.findSkillById(skillId)
                .orElseThrow(() -> ResourceNotFoundException.of("Skill", skillId));
    }
}
