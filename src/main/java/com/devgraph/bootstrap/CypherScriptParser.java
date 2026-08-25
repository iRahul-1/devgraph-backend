package com.devgraph.bootstrap;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a {@code .cypher} script into individual statements.
 *
 * <p>The Bolt protocol runs one statement per call, so a multi-statement script has to be
 * split client-side. The rules are deliberately narrow, matching the conventions documented
 * at the top of {@code seed.cypher}: {@code //} line comments are dropped, blank lines are
 * ignored, and a statement ends at a semicolon that terminates a line. That is enough for a
 * script we control, and it avoids shipping a Cypher lexer to solve a build-time problem.
 */
public final class CypherScriptParser {

    private CypherScriptParser() {
    }

    public static List<String> parse(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String rawLine : script.lines().toList()) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("//")) {
                continue;
            }

            current.append(rawLine).append('\n');

            if (line.endsWith(";")) {
                addStatement(statements, current, true);
            }
        }

        // A trailing statement without its semicolon is still worth running.
        addStatement(statements, current, false);
        return List.copyOf(statements);
    }

    private static void addStatement(List<String> statements, StringBuilder buffer,
                                     boolean stripTrailingSemicolon) {
        String statement = buffer.toString().strip();
        buffer.setLength(0);

        if (stripTrailingSemicolon && statement.endsWith(";")) {
            statement = statement.substring(0, statement.length() - 1).strip();
        }
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
    }
}
