package com.devgraph.service;

import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.devgraph.dto.user.UserProfileResponse;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.mapper.DtoMapper;
import com.devgraph.model.JobRole;
import com.devgraph.model.UserProfile;
import com.devgraph.repository.CognoDbRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Everything a signed-in user can do to their own node in the graph.
 *
 * <p>Every method takes the user id resolved from the JWT, so a caller can only ever
 * modify their own {@code HAS_SKILL} and {@code TARGETS} edges.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final CognoDbRepository repository;

    public UserService(CognoDbRepository repository) {
        this.repository = repository;
    }

    /** Profile with the target role and held skills, loaded in one traversal. */
    public UserProfileResponse getProfile(String userId) {
        UserProfile profile = repository.findUserProfile(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));

        List<SkillResponse> skills = DtoMapper.toSkillResponses(profile.skills());
        JobRoleResponse targetRole = DtoMapper.toJobRoleResponse(profile.targetRole());

        return new UserProfileResponse(
                profile.user().id(),
                profile.user().name(),
                profile.user().email(),
                targetRole,
                skills);
    }

    /**
     * Creates {@code (User)-[:HAS_SKILL]->(Skill)}. Idempotent: adding a skill twice
     * leaves a single edge.
     */
    public SkillResponse addSkill(String userId, String skillId) {
        if (!repository.addSkillToUser(userId, skillId)) {
            throw missingUserOrSkill(userId, skillId);
        }
        log.debug("Linked user {} to skill {}", userId, skillId);
        return DtoMapper.toSkillResponse(repository.findSkillById(skillId)
                .orElseThrow(() -> ResourceNotFoundException.of("Skill", skillId)));
    }

    /** Deletes the {@code HAS_SKILL} edge. The Skill node itself is shared and stays. */
    public void removeSkill(String userId, String skillId) {
        if (!repository.removeSkillFromUser(userId, skillId)) {
            throw missingUserOrSkill(userId, skillId);
        }
        log.debug("Unlinked user {} from skill {}", userId, skillId);
    }

    /**
     * Points {@code (User)-[:TARGETS]->(JobRole)} at the given role, replacing any
     * previous target so a user always has exactly one.
     */
    public JobRoleResponse setTargetRole(String userId, String roleId) {
        JobRole role = repository.setUserTargetRole(userId, roleId)
                .orElseThrow(() -> {
                    if (repository.findRoleById(roleId).isEmpty()) {
                        return ResourceNotFoundException.of("JobRole", roleId);
                    }
                    return ResourceNotFoundException.of("User", userId);
                });

        log.debug("User {} now targets role {}", userId, roleId);
        return DtoMapper.toJobRoleResponse(role);
    }

    /**
     * A write that matched nothing means one of the two nodes is absent, or - for a
     * removal - the edge was not there. The extra lookups only happen on this error
     * path, and they buy a precise message instead of a vague 404.
     */
    private ResourceNotFoundException missingUserOrSkill(String userId, String skillId) {
        if (repository.findSkillById(skillId).isEmpty()) {
            return ResourceNotFoundException.of("Skill", skillId);
        }
        if (repository.findUserById(userId).isEmpty()) {
            return ResourceNotFoundException.of("User", userId);
        }
        return new ResourceNotFoundException(
                "Skill '" + skillId + "' is not linked to this user.");
    }
}
