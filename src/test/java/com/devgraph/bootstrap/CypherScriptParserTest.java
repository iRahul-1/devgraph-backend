package com.devgraph.bootstrap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The seed loader splits the script client-side, so a parsing bug would surface as a
 * confusing Cypher syntax error at startup. These tests pin the splitting rules and,
 * more usefully, assert the safety properties of the real {@code seed.cypher} that ships
 * in the jar: MERGE only, and nothing destructive.
 */
class CypherScriptParserTest {

    @Test
    @DisplayName("splits on a trailing semicolon and strips it")
    void splitsStatements() {
        List<String> statements = CypherScriptParser.parse("""
                MATCH (n) RETURN n;
                CREATE (m:Test {id: 'x'});
                """);

        assertThat(statements).containsExactly(
                "MATCH (n) RETURN n",
                "CREATE (m:Test {id: 'x'})");
    }

    @Test
    @DisplayName("keeps multi-line statements intact")
    void keepsMultiLineStatements() {
        List<String> statements = CypherScriptParser.parse("""
                MERGE (s:Skill {id: 'skill-java'})
                SET s.name = 'Java'
                RETURN s;
                """);

        assertThat(statements).hasSize(1);
        assertThat(statements.get(0)).contains("MERGE", "SET", "RETURN");
    }

    @Test
    @DisplayName("drops comments and blank lines")
    void dropsCommentsAndBlankLines() {
        List<String> statements = CypherScriptParser.parse("""
                // a leading comment

                MATCH (n) RETURN n;

                // another comment
                """);

        assertThat(statements).containsExactly("MATCH (n) RETURN n");
    }

    @Test
    @DisplayName("keeps a trailing statement that omits its semicolon")
    void keepsUnterminatedTrailingStatement() {
        assertThat(CypherScriptParser.parse("MATCH (n) RETURN n"))
                .containsExactly("MATCH (n) RETURN n");
    }

    @Test
    @DisplayName("produces nothing for an empty or comment-only script")
    void handlesEmptyScript() {
        assertThat(CypherScriptParser.parse("")).isEmpty();
        assertThat(CypherScriptParser.parse("// nothing here\n")).isEmpty();
    }

    @Test
    @DisplayName("parses the bundled seed.cypher into idempotent, non-destructive statements")
    void parsesTheRealSeedScript() throws IOException {
        String script;
        try (InputStreamReader reader = new InputStreamReader(
                new ClassPathResource("seed.cypher").getInputStream(), StandardCharsets.UTF_8)) {
            script = FileCopyUtils.copyToString(reader);
        }

        List<String> statements = CypherScriptParser.parse(script);

        assertThat(statements)
                .as("node blocks plus relationship blocks")
                .hasSizeGreaterThanOrEqualTo(10);

        assertThat(statements).allSatisfy(statement -> {
            assertThat(statement)
                    .as("seeding must be idempotent, so every statement merges")
                    .contains("MERGE");
            assertThat(statement)
                    .as("seeding must never destroy existing data")
                    .doesNotContain("DELETE", "DETACH", "REMOVE");
            assertThat(statement)
                    .as("a stray semicolon inside a statement would break the split")
                    .doesNotContain(";");
        });
    }
}
