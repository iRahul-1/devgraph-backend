package com.devgraph.mapper;

import com.devgraph.dto.auth.UserSummaryResponse;
import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.dto.skill.ResourceResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.devgraph.dto.skill.TechnologyResponse;
import com.devgraph.model.JobRole;
import com.devgraph.model.Resource;
import com.devgraph.model.Skill;
import com.devgraph.model.Technology;
import com.devgraph.model.User;

import java.util.List;

/** Domain record to API DTO conversion. Keeps the wire contract independent of the model. */
public final class DtoMapper {

    private DtoMapper() {
    }

    public static UserSummaryResponse toUserSummary(User user) {
        return new UserSummaryResponse(user.id(), user.name(), user.email());
    }

    public static SkillResponse toSkillResponse(Skill skill) {
        return new SkillResponse(skill.id(), skill.name(), skill.category(), skill.description());
    }

    public static List<SkillResponse> toSkillResponses(List<Skill> skills) {
        return skills.stream().map(DtoMapper::toSkillResponse).toList();
    }

    public static JobRoleResponse toJobRoleResponse(JobRole role) {
        return role == null ? null : new JobRoleResponse(role.id(), role.name(), role.description());
    }

    public static TechnologyResponse toTechnologyResponse(Technology technology) {
        return new TechnologyResponse(technology.id(), technology.name(), technology.description());
    }

    public static List<TechnologyResponse> toTechnologyResponses(List<Technology> technologies) {
        return technologies.stream().map(DtoMapper::toTechnologyResponse).toList();
    }

    public static ResourceResponse toResourceResponse(Resource resource) {
        return new ResourceResponse(resource.id(), resource.title(), resource.url(), resource.type());
    }

    public static List<ResourceResponse> toResourceResponses(List<Resource> resources) {
        return resources.stream().map(DtoMapper::toResourceResponse).toList();
    }
}
