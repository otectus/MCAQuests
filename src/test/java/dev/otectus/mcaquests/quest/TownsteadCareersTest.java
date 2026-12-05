package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadProfessionDefView;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Career identity (1.8.2): a name is a career only when Townstead's answer answers to it -- by id or genuine
 * alias -- and two mods' careers that share a path are never merged.
 */
class TownsteadCareersTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    private static TownsteadProfessionDefView def(String id, String... aliases) {
        return new TownsteadProfessionDefView(id, Component.literal(id), List.of(aliases),
                List.of("Hand", "Journeyman", "Master Baker"), false, Optional.empty());
    }

    /** A Townstead whose registry holds farmer, a baker aliased from another mod's cook, and two "smiths". */
    private static void registry() {
        Map<String, TownsteadProfessionDefView> byAnyName = Map.of(
                "minecraft:farmer", def("minecraft:farmer"),
                "farmer", def("minecraft:farmer"),
                "townstead:baker", def("townstead:baker", "othermod:cook"),
                "othermod:cook", def("townstead:baker", "othermod:cook"),
                "baker", def("townstead:baker", "othermod:cook"),
                // Townstead's own lookup would fall back to a path match here; both mods have a "smith".
                "smith", def("alpha:smith"),
                "alpha:smith", def("alpha:smith"),
                "beta:smith", def("beta:smith"),
                // A lookup that falls back across namespaces: refused, because farmer does not answer to it.
                "gamma:farmer", def("minecraft:farmer"));
        FakeTownstead.installWith(EnumSet.allOf(TownsteadCapability.class), Map.of(
                "professionDefinition", args -> Optional.ofNullable(byAnyName.get((String) args[0])),
                "professionIds", args -> List.of("minecraft:farmer", "townstead:baker", "alpha:smith", "beta:smith")));
    }

    @Test
    @DisplayName("canonical ids and genuine aliases resolve; namespaces are kept")
    void aliases() {
        registry();
        assertEquals("townstead:baker", TownsteadCareers.canonical("othermod:cook"));
        assertEquals("townstead:baker", TownsteadCareers.canonical("townstead:baker"));
        assertEquals("minecraft:farmer", TownsteadCareers.canonical("farmer"));
        assertTrue(TownsteadCareers.same("othermod:cook", "townstead:baker"));
    }

    @Test
    @DisplayName("a bare path shared by two mods' careers is ambiguous, not merged into the first")
    void ambiguousPath() {
        registry();
        assertTrue(TownsteadCareers.definition("smith").isEmpty());
        assertEquals("minecraft:smith", TownsteadCareers.canonical("smith"),
                "an unresolved bare name is only normalised, never matched to alpha:smith");
        assertFalse(TownsteadCareers.same("alpha:smith", "beta:smith"));
        assertTrue(TownsteadCareers.definition("baker").isPresent(), "a bare path one career owns resolves");
    }

    @Test
    @DisplayName("a namespaced name Townstead resolves to a different career is refused")
    void wrongNamespace() {
        registry();
        assertTrue(TownsteadCareers.definition("gamma:farmer").isEmpty());
    }

    @Test
    @DisplayName("without career profiles names compare the way they did before 1.8.2")
    void legacyComparison() {
        FakeTownstead.install(EnumSet.copyOf(TownsteadCapability.LEGACY));
        assertEquals("minecraft:farmer", TownsteadCareers.canonical("farmer"));
        assertTrue(TownsteadCareers.same("farmer", "minecraft:farmer"));
        assertFalse(TownsteadCareers.same("minecraft:farmer", "minecraft:butcher"));
    }

    @Test
    @DisplayName("the jobless practise no career: Townstead 0.8 reports them as minecraft:none")
    void joblessIsNoTrade() {
        registry();
        assertEquals("", TownsteadCareers.trade("minecraft:none"));
        assertEquals("", TownsteadCareers.trade("none"));
        assertEquals("", TownsteadCareers.trade(""));
        assertEquals("", TownsteadCareers.trade(null));
        assertEquals("minecraft:farmer", TownsteadCareers.trade("farmer"));
        assertEquals("townstead:baker", TownsteadCareers.trade("othermod:cook"));
    }

    @Test
    @DisplayName("a career's own rank name is used with its number; the default ladder otherwise")
    void rankNames() {
        registry();
        Component named = TownsteadCareers.rank("townstead:baker", 3);
        assertEquals("mcaquests.townstead.rank.named",
                ((net.minecraft.network.chat.contents.TranslatableContents) named.getContents()).getKey());
        assertEquals("Master Baker",
                ((net.minecraft.network.chat.contents.TranslatableContents) named.getContents()).getArgs()[1].toString());
        Component fallback = TownsteadCareers.rank("minecraft:farmer", 7);
        assertEquals("mcaquests.townstead.rank.default",
                ((net.minecraft.network.chat.contents.TranslatableContents) fallback.getContents()).getKey());
    }
}
