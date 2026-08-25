package com.devgraph.service;

import com.devgraph.dto.role.JobRoleDetailResponse;
import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.mapper.DtoMapper;
import com.devgraph.model.JobRole;
import com.devgraph.repository.CognoDbRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/** Read-only access to the career targets users can aim at. */
@Service
public class JobRoleService {

    private final CognoDbRepository repository;

    public JobRoleService(CognoDbRepository repository) {
        this.repository = repository;
    }

    public List<JobRoleResponse> getAllRoles() {
        return repository.findAllRoles().stream().map(DtoMapper::toJobRoleResponse).toList();
    }

    /**
     * Role detail including the skills it REQUIRES and the companies that HIRES_FOR it,
     * i.e. two hops of context in one response.
     */
    public JobRoleDetailResponse getRoleDetail(String roleId) {
        JobRole role = repository.findRoleById(roleId)
                .orElseThrow(() -> ResourceNotFoundException.of("JobRole", roleId));

        return new JobRoleDetailResponse(
                role.id(),
                role.name(),
                role.description(),
                DtoMapper.toSkillResponses(repository.findRequiredSkills(roleId)),
                repository.findHiringCompanies(roleId));
    }
}
