package dev.otectus.mcaquests.quest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Acceptance binds every anchored objective's destination (1.8.1).
 *
 * <p>{@code QuestManager.accept} needs a running server and a live offer session, so this reads the source,
 * as {@code PayloadRegistryTest} reads the network registration: with comments removed, {@code accept} must
 * call {@code bindDestinations} after it binds the copy's villagers and before the copy is added to the
 * player's quests. The NeoForge port of 1.8.1 once had the call land inside a javadoc, where it compiled and
 * did nothing — every destination was then bound lazily, from whoever happened to be loaded.
 */
class AcceptBindsDestinationsTest {

    private static final String ACCEPT =
            "public static boolean accept(ServerPlayer player, Entity villager, ResourceLocation questId)";
    private static final String VILLAGERS = "bindVillagerTargets(player, villager, accepted, active);";
    private static final String DESTINATIONS = "bindDestinations(player, villager, accepted, active);";
    private static final String ADDED = "data.add(active);";

    @Test
    @DisplayName("accept() binds destinations right after villagers, before the copy is added")
    void acceptBindsDestinations() throws IOException {
        String code = stripComments(Files.readString(dev.otectus.mcaquests.support.TestPaths.of(
                "src/main/java/dev/otectus/mcaquests/quest/QuestManager.java")));
        String accept = body(code, ACCEPT);
        int villagers = accept.indexOf(VILLAGERS);
        int destinations = accept.indexOf(DESTINATIONS);
        int added = accept.indexOf(ADDED);
        assertTrue(villagers >= 0, "accept() binds the copy's villagers");
        assertTrue(destinations > villagers, "accept() binds destinations after its villagers");
        assertTrue(added > destinations, "before the copy is added to the player's quests");
        assertEquals(destinations, accept.lastIndexOf(DESTINATIONS), "exactly once");
    }

    /** The braces-balanced body of the method whose declaration is {@code signature}. */
    private static String body(String code, String signature) {
        int at = code.indexOf(signature);
        assertTrue(at >= 0, "QuestManager declares " + signature);
        int open = code.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return code.substring(open, i + 1);
            }
        }
        throw new AssertionError("unbalanced braces after " + signature);
    }

    /**
     * Java source with every comment replaced by a space. String and character literals are kept, so a
     * {@code "//"} inside one is not mistaken for a comment, and a brace inside one never reaches
     * {@link #body} unbalanced, because only comments are removed.
     */
    static String stripComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '/' && next == '/') {
                while (i < source.length() && source.charAt(i) != '\n') {
                    i++;
                }
                out.append(' ');
            } else if (c == '/' && next == '*') {
                int end = source.indexOf("*/", i + 2);
                i = end < 0 ? source.length() : end + 2;
                out.append(' ');
            } else if (c == '"' || c == '\'') {
                int start = i++;
                while (i < source.length() && source.charAt(i) != c) {
                    i += source.charAt(i) == '\\' ? 2 : 1;
                }
                i = Math.min(source.length(), i + 1);
                out.append(source, start, i);
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    @Test
    @DisplayName("the comment stripper keeps code and literals and drops comments")
    void stripperSelfCheck() {
        String stripped = stripComments("a(); // x();\n/* y(); */ b(\"//not a comment\"); /** z(); */ c('/');");
        assertTrue(stripped.contains("a();") && stripped.contains("b(\"//not a comment\");") && stripped.contains("c('/');"));
        assertTrue(!stripped.contains("x();") && !stripped.contains("y();") && !stripped.contains("z();"));
    }
}
