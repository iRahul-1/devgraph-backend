package com.devgraph.service;

import com.devgraph.dto.skill.LearningPathResponse;
import com.devgraph.dto.user.SkillGapResponse;
import com.devgraph.exception.BadRequestException;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.model.JobRole;
import com.devgraph.model.PrerequisiteEdge;
import com.devgraph.model.Skill;
import com.devgraph.model.SkillGap;
import com.devgraph.repository.CognoDbRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Skill-gap calculation, prerequisite ordering and learning-path lookup. */
@ExtendWith(MockitoExtension.class)
class SkillServiceTest {

    private static final String USER_ID = "user-1";
    private static final JobRole JAVA_BACKEND =
            new JobRole("role-java-backend", "Java Backend Developer", "Backend in Java and Spring");

    private static final Skill JAVA = skill("skill-java", "Java");
    private static final Skill SQL = skill("skill-sql", "SQL");
    private static final Skill GIT = skill("skill-git", "Git");
    private static final Skill SPRING_BOOT = skill("skill-spring-boot", "Spring Boot");
    private static final Skill REST_APIS = skill("skill-rest-apis", "REST APIs");
    private static final Skill MICROSERVICES = skill("skill-microservices", "Microservices");
    private static final Skill KAFKA = skill("skill-kafka", "Kafka");
    private static final Skill DOCKER = skill("skill-docker", "Docker");

    @Mock
    private CognoDbRepository repository;

    @InjectMocks
    private SkillService skillService;

    private static Skill skill(String id, String name) {
        return new Skill(id, name, "Category", name + " description");
    }

    private static PrerequisiteEdge edge(Skill before, Skill after) {
        return new PrerequisiteEdge(before.id(), before.name(), after.id(), after.name());
    }

    /** Java -> Spring Boot -> REST APIs -> Microservices -> {Kafka, Docker} */
    private static List<PrerequisiteEdge> backendPrerequisites() {
        return List.of(
                edge(JAVA, SPRING_BOOT),
                edge(SPRING_BOOT, REST_APIS),
                edge(REST_APIS, MICROSERVICES),
                edge(MICROSERVICES, KAFKA),
                edge(MICROSERVICES, DOCKER));
    }

    @Nested
    @DisplayName("skill gap")
    class Gap {

        @Test
        @DisplayName("reports the role, held skills and the missing ones in prerequisite order")
        void calculatesGap() {
            when(repository.calculateSkillGap(USER_ID)).thenReturn(Optional.of(new SkillGap(
                    JAVA_BACKEND,
                    List.of(JAVA, SQL, GIT),
                    // Deliberately shuffled: the service must impose the order.
                    List.of(KAFKA, MICROSERVICES, DOCKER, SPRING_BOOT, REST_APIS))));
            when(repository.findPrerequisiteEdgesForRole(JAVA_BACKEND.id()))
                    .thenReturn(backendPrerequisites());

            SkillGapResponse response = skillService.getSkillGap(USER_ID);

            assertThat(response.targetRole()).isEqualTo("Java Backend Developer");
            assertThat(response.currentSkills()).containsExactly("Java", "SQL", "Git");

            assertThat(response.missingSkills())
                    .as("all gaps are reported, none dropped")
                    .containsExactlyInAnyOrder(
                            "Spring Boot", "REST APIs", "Microservices", "Kafka", "Docker");

            assertThat(response.missingSkills())
                    .as("prerequisites must come before what they unlock")
                    .containsSubsequence("Spring Boot", "REST APIs", "Microservices", "Docker")
                    .containsSubsequence("Microservices", "Kafka");
        }

        @Test
        @DisplayName("returns an empty gap when the user already has every required skill")
        void reportsNoGapWhenFullyQualified() {
            when(repository.calculateSkillGap(USER_ID)).thenReturn(Optional.of(new SkillGap(
                    JAVA_BACKEND, List.of(JAVA, SPRING_BOOT), List.of())));
            when(repository.findPrerequisiteEdgesForRole(JAVA_BACKEND.id())).thenReturn(List.of());

            SkillGapResponse response = skillService.getSkillGap(USER_ID);

            assertThat(response.missingSkills()).isEmpty();
            assertThat(response.currentSkills()).containsExactly("Java", "Spring Boot");
        }

        @Test
        @DisplayName("returns a null target role instead of failing when none is set")
        void handlesMissingTargetRole() {
            when(repository.calculateSkillGap(USER_ID))
                    .thenReturn(Optional.of(new SkillGap(null, List.of(JAVA), List.of())));

            SkillGapResponse response = skillService.getSkillGap(USER_ID);

            assertThat(response.targetRole()).isNull();
            assertThat(response.currentSkills()).containsExactly("Java");
            assertThat(response.missingSkills()).isEmpty();
        }

        @Test
        @DisplayName("404s when the user node does not exist")
        void failsForUnknownUser() {
            when(repository.calculateSkillGap("ghost")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> skillService.getSkillGap("ghost"))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("User");
        }
    }

    @Nested
    @DisplayName("orderByPrerequisites")
    class Ordering {

        @Test
        @DisplayName("ignores edges pointing at skills outside the set being ordered")
        void ignoresOutOfScopeEdges() {
            // Java is already held, so it is not in the list. Its edge must not stop
            // Spring Boot from being treated as immediately learnable.
            List<Skill> ordered = skillService.orderByPrerequisites(
                    List.of(REST_APIS, SPRING_BOOT), backendPrerequisites());

            assertThat(ordered).extracting(Skill::name).containsExactly("Spring Boot", "REST APIs");
        }

        @Test
        @DisplayName("breaks ties alphabetically so the output is deterministic")
        void isDeterministic() {
            List<Skill> ordered = skillService.orderByPrerequisites(
                    List.of(KAFKA, DOCKER), List.of());

            assertThat(ordered).extracting(Skill::name).containsExactly("Docker", "Kafka");
        }

        @Test
        @DisplayName("keeps every skill even when the data contains a cycle")
        void survivesCycles() {
            List<PrerequisiteEdge> cyclic = List.of(
                    edge(SPRING_BOOT, REST_APIS),
                    edge(REST_APIS, SPRING_BOOT));

            List<Skill> ordered = skillService.orderByPrerequisites(
                    List.of(SPRING_BOOT, REST_APIS), cyclic);

            assertThat(ordered).extracting(Skill::name)
                    .containsExactlyInAnyOrder("Spring Boot", "REST APIs");
        }

        @Test
        @DisplayName("passes through a list too short to order")
        void handlesTrivialInput() {
            assertThat(skillService.orderByPrerequisites(List.of(), List.of())).isEmpty();
            assertThat(skillService.orderByPrerequisites(List.of(JAVA), backendPrerequisites()))
                    .containsExactly(JAVA);
        }
    }

    @Nested
    @DisplayName("learning path")
    class LearningPath {

        @Test
        @DisplayName("returns the ordered chain and its hop count")
        void returnsPath() {
            when(repository.findSkillById(JAVA.id())).thenReturn(Optional.of(JAVA));
            when(repository.findSkillById(MICROSERVICES.id())).thenReturn(Optional.of(MICROSERVICES));
            when(repository.findLearningPath(JAVA.id(), MICROSERVICES.id()))
                    .thenReturn(List.of(JAVA, SPRING_BOOT, REST_APIS, MICROSERVICES));

            LearningPathResponse response =
                    skillService.getLearningPath(JAVA.id(), MICROSERVICES.id());

            assertThat(response.steps()).extracting("name")
                    .containsExactly("Java", "Spring Boot", "REST APIs", "Microservices");
            assertThat(response.length())
                    .as("four nodes means three PREREQUISITE_OF hops")
                    .isEqualTo(3);
        }

        @Test
        @DisplayName("returns an empty path with zero length when the skills are unconnected")
        void returnsEmptyPathWhenUnreachable() {
            when(repository.findSkillById(GIT.id())).thenReturn(Optional.of(GIT));
            when(repository.findSkillById(KAFKA.id())).thenReturn(Optional.of(KAFKA));
            when(repository.findLearningPath(GIT.id(), KAFKA.id())).thenReturn(List.of());

            LearningPathResponse response = skillService.getLearningPath(GIT.id(), KAFKA.id());

            assertThat(response.steps()).isEmpty();
            assertThat(response.length()).isZero();
        }

        @Test
        @DisplayName("404s for an unknown endpoint rather than reporting 'not connected'")
        void failsForUnknownSkill() {
            when(repository.findSkillById("skill-nope")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> skillService.getLearningPath("skill-nope", MICROSERVICES.id()))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("skill-nope");
        }

        @Test
        @DisplayName("400s when both endpoints are the same skill")
        void rejectsIdenticalEndpoints() {
            assertThatThrownBy(() -> skillService.getLearningPath(JAVA.id(), JAVA.id()))
                    .isInstanceOf(BadRequestException.class);
        }
    }
}
