package dev.otectus.mcaquests.compat.mobcompat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.AnyOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import dev.otectus.mcaquests.quest.condition.leaf.CompatCapabilityCondition;
import dev.otectus.mcaquests.quest.condition.leaf.HeartsCondition;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies classification, sub-role mapping, exclusive/outlaw rules, parley/witch-bargain state
 * transitions, and {@code mcaquests:mobcompat_character} condition evaluation &amp; codec inlining.
 */
class MobCompatArchetypeAndParleyTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static Map<String, String> loadEnglishLocale() throws Exception {
        JsonObject root = JsonParser.parseString(
                Files.readString(dev.otectus.mcaquests.support.TestPaths.of("src/main/resources/assets/mcaquests/lang/en_us.json"),
                        StandardCharsets.UTF_8)).getAsJsonObject();
        Map<String, String> out = new LinkedHashMap<>();
        root.entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsString()));
        return out;
    }

    @Test
    @DisplayName("all 14 MobCompat adapter families and sub-roles classify cleanly and have curated lang keys")
    void allAdaptersAndSubRolesClassifyAndHaveLangKeys() throws Exception {
        Map<String, String> en = loadEnglishLocale();

        record Case(String adapter, String actorType, String detectedSubRole,
                    MobCompatArchetype expectedArch, String expectedSubRole) {
        }

        List<Case> cases = List.of(
                new Case("mcamobcompat:pillagers", "minecraft:pillager", null, MobCompatArchetype.PILLAGER, "raider"),
                new Case("mcamobcompat:pillagers", "minecraft:pillager", "captain", MobCompatArchetype.PILLAGER, "captain"),
                new Case("mcamobcompat:witches", "minecraft:witch", null, MobCompatArchetype.WITCH, "witch"),
                new Case("mcamobcompat:witches", "specialmobs:domination_witch", null, MobCompatArchetype.WITCH, "witch"),
                new Case("mcamobcompat:vindicators", "minecraft:vindicator", null, MobCompatArchetype.ILLAGER_WARRIOR, "vindicator"),
                new Case("mcamobcompat:evokers", "minecraft:evoker", null, MobCompatArchetype.ILLAGER_CASTER, "evoker"),
                new Case("mcamobcompat:illusioners", "minecraft:illusioner", null, MobCompatArchetype.ILLAGER_CASTER, "illusioner"),
                new Case("mcamobcompat:enchant_with_mob", "enchantwithmob:enchanter", null, MobCompatArchetype.ILLAGER_CASTER, "enchanter"),
                new Case("mcamobcompat:irons_spellbooks", "irons_spellbooks:necromancer", null, MobCompatArchetype.ILLAGER_CASTER, "necromancer"),
                new Case("mcamobcompat:goety", "goety:minister", null, MobCompatArchetype.ILLAGER_CASTER, "minister"),
                new Case("mcamobcompat:irons_artifice", "irons_artifice:artificer", null, MobCompatArchetype.ILLAGER_ARTIFICER, "artificer"),
                new Case("mcamobcompat:illage_and_spillage", "illageandspillage:freakager", null, MobCompatArchetype.ILLAGER_ARTIFICER, "freakager"),
                new Case("mcamobcompat:illager_invasion", "illagerinvasion:archivist", null, MobCompatArchetype.ILLAGER_CASTER, "archivist"),
                new Case("mcamobcompat:savage_and_ravage", "savageandravage:trickster", null, MobCompatArchetype.ILLAGER_WARRIOR, "trickster"),
                new Case("mcamobcompat:it_takes_a_pillage", "takesapillage:skirmisher", null, MobCompatArchetype.ILLAGER_WARRIOR, "skirmisher"),
                new Case("mcamobcompat:friends_and_foes", "friendsandfoes:iceologer", null, MobCompatArchetype.ILLAGER_CASTER, "iceologer"),
                new Case("mcamobcompat:other_illagers", "mod:firecaller", null, MobCompatArchetype.ILLAGER_ARTIFICER, "firecaller"),
                new Case("mcamobcompat:wandering_traders", "minecraft:wandering_trader", null, MobCompatArchetype.WANDERING_TRADER, "wandering_trader"),
                new Case("mcamobcompat:wandering_traders", "vinery:wandering_winemaker", null, MobCompatArchetype.WANDERING_WINEMAKER, "wandering_winemaker"),
                new Case("mcamobcompat:irons_wizards", "irons_spellbooks:priest", null, MobCompatArchetype.IRONS_WIZARD, "priest"),
                new Case("mcamobcompat:irons_wizards", "irons_spellbooks:apothecarist", null, MobCompatArchetype.IRONS_WIZARD, "apothecarist"),
                new Case("mcamobcompat:irons_wizards", "irons_spellbooks:pyromancer", null, MobCompatArchetype.IRONS_WIZARD, "pyromancer"),
                new Case("mcamobcompat:irons_wizards", "irons_spellbooks:cryomancer", null, MobCompatArchetype.IRONS_WIZARD, "cryomancer"),
                new Case("mcamobcompat:ribbits", "ribbits:ribbit", "ribbits:sorcerer", MobCompatArchetype.RIBBIT, "sorcerer"),
                new Case("mcamobcompat:ribbits", "ribbits:ribbit", "ribbits:gardener", MobCompatArchetype.RIBBIT, "gardener"),
                new Case("mcamobcompat:ribbits", "ribbits:ribbit", "ribbits:fisherman", MobCompatArchetype.RIBBIT, "fisherman"),
                new Case("mcamobcompat:ribbits", "ribbits:ribbit", "ribbits:merchant", MobCompatArchetype.RIBBIT, "merchant"),
                new Case("mcamobcompat:ribbits", "ribbits:ribbit", null, MobCompatArchetype.RIBBIT, "nitwit"),
                new Case("mcamobcompat:guard_ribbits", "guardribbits:guard_ribbit", null, MobCompatArchetype.GUARD_RIBBIT, "guard_ribbit"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold", null, MobCompatArchetype.KOBOLD, "kobold"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_warrior", null, MobCompatArchetype.KOBOLD, "warrior"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_enchanter", null, MobCompatArchetype.KOBOLD, "enchanter"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_engineer", null, MobCompatArchetype.KOBOLD, "engineer"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_pirate", null, MobCompatArchetype.KOBOLD, "pirate"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_captain", null, MobCompatArchetype.KOBOLD, "captain"),
                new Case("mcamobcompat:kobolds", "kobolds:kobold_rascal", null, MobCompatArchetype.KOBOLD, "rascal"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_villager", null, MobCompatArchetype.DWARF, "villager"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_blacksmith", null, MobCompatArchetype.DWARF, "blacksmith"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_innkeeper", null, MobCompatArchetype.DWARF, "innkeeper"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_jeweler", null, MobCompatArchetype.DWARF, "jeweler"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_guard", null, MobCompatArchetype.DWARF, "guard"),
                new Case("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_king", null, MobCompatArchetype.DWARF, "king"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:bartender_goblin", null, MobCompatArchetype.GOBLIN, "bartender"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:merchant", null, MobCompatArchetype.GOBLIN, "merchant"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:wanderer_goblin", null, MobCompatArchetype.GOBLIN, "wanderer"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:blacksmith_goblin", null, MobCompatArchetype.GOBLIN, "blacksmith"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:bard", null, MobCompatArchetype.GOBLIN, "bard"),
                new Case("mcamobcompat:goblins_tyranny", "goblins_tyranny:drunk_gobs", null, MobCompatArchetype.GOBLIN, "drunk"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph", null, MobCompatArchetype.SEA_DWELLER, "resident"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_farmer", null, MobCompatArchetype.SEA_DWELLER, "farmer"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_blacksmith", null, MobCompatArchetype.SEA_DWELLER, "blacksmith"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_architect", null, MobCompatArchetype.SEA_DWELLER, "architect"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_hunter", null, MobCompatArchetype.SEA_DWELLER, "hunter"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_collector", null, MobCompatArchetype.SEA_DWELLER, "collector"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_coral_orange", null, MobCompatArchetype.SEA_DWELLER, "coral_orange"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_coral_yellow", null, MobCompatArchetype.SEA_DWELLER, "coral_yellow"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_polar", null, MobCompatArchetype.SEA_DWELLER, "polar"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_river", null, MobCompatArchetype.SEA_DWELLER, "river"),
                new Case("mcamobcompat:sea_dwellers", "seadwellers:mermorph_cavern", null, MobCompatArchetype.SEA_DWELLER, "cavern"),
                new Case("mcamobcompat:guardvillagers", "guardvillagers:guard", null, MobCompatArchetype.GUARD_VILLAGER, "guard_villager"),
                new Case("mcamobcompat:recruits", "recruits:commander", null, MobCompatArchetype.RECRUIT, "commander"),
                new Case("mcamobcompat:workers", "workers:miner", null, MobCompatArchetype.WORKER, "miner")
        );

        for (Case c : cases) {
            MobCompatArchetype arch = MobCompatArchetype.classify(c.adapter, c.actorType, "neutral");
            assertEquals(c.expectedArch, arch, "Adapter mismatch for " + c.adapter + " / " + c.actorType);
            String sub = MobCompatArchetype.inferSubRole(arch, c.actorType, c.detectedSubRole);
            assertEquals(c.expectedSubRole, sub, "Sub-role mismatch for " + c.actorType);

            String roleKey = arch.roleKey(sub);
            assertTrue(en.containsKey(roleKey) && !en.get(roleKey).isBlank(),
                    "Missing role translation key in en_us.json: " + roleKey);
            assertTrue(en.containsKey(arch.badgeKey()) && !en.get(arch.badgeKey()).isBlank(),
                    "Missing badge translation key in en_us.json: " + arch.badgeKey());
        }

        // Every archetype's defaultRoleKey and badgeKey must exist in en_us.json even for unknown modded sub-roles
        for (MobCompatArchetype arch : MobCompatArchetype.values()) {
            assertTrue(en.containsKey(arch.defaultRoleKey()), "Missing default role key: " + arch.defaultRoleKey());
            assertTrue(en.containsKey(arch.badgeKey()), "Missing badge key: " + arch.badgeKey());
            assertEquals(arch.defaultRoleKey(), arch.roleKey("completely_unknown_addon_subrole"));
        }
    }

    @Test
    @DisplayName("outlaw, species exclusivity, crime exemption, and crest semantics hold by archetype")
    void semanticFlagsByArchetype() {
        assertTrue(MobCompatArchetype.PILLAGER.isOutlaw());
        assertTrue(MobCompatArchetype.WITCH.isOutlaw());
        assertTrue(MobCompatArchetype.PILLAGER.isCrimeExempt());
        assertTrue(MobCompatArchetype.WITCH.isCrimeExempt());
        assertTrue(MobCompatArchetype.GOBLIN.isCrimeExempt());
        assertFalse(MobCompatArchetype.GUARD_VILLAGER.isCrimeExempt());

        assertTrue(MobCompatArchetype.RIBBIT.isSpeciesExclusive());
        assertTrue(MobCompatArchetype.SEA_DWELLER.isSpeciesExclusive());
        assertTrue(MobCompatArchetype.IRONS_WIZARD.isSpeciesExclusive());
        assertFalse(MobCompatArchetype.GUARD_VILLAGER.isSpeciesExclusive());
        assertFalse(MobCompatArchetype.RECRUIT.isSpeciesExclusive());
        assertFalse(MobCompatArchetype.WORKER.isSpeciesExclusive());

        assertEquals("crime", MobCompatArchetype.PILLAGER.crestKind());
        assertEquals("crime", MobCompatArchetype.WITCH.crestKind());
        assertEquals("guard", MobCompatArchetype.GUARD_RIBBIT.crestKind());
        assertEquals("guard", MobCompatArchetype.GUARD_VILLAGER.crestKind());
        assertEquals("mobcompat", MobCompatArchetype.KOBOLD.crestKind());
    }

    @Test
    @DisplayName("Illager Parley and Witch's Bargain respect signals, raids, truces, and attack shatters")
    void parleyAndBargainStateMachine() {
        assertFalse(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, false, false, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, true, false, false, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, true, false, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, false, true, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, false, false, true, false, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, false, false, false, true, false)));
        assertTrue(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, false, false, false, false, false, false, true)));
        // Active raids and shatters always override positive signals
        assertFalse(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                true, false, true, true, true, true, true, true)));
        assertFalse(MobCompatParleyPolicy.canParley(new MobCompatParleyPolicy.IllagerSignals(
                false, true, true, true, true, true, true, true)));

        assertFalse(MobCompatParleyPolicy.canBargain(new MobCompatParleyPolicy.WitchSignals(
                false, false, false, false, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canBargain(new MobCompatParleyPolicy.WitchSignals(
                false, false, true, false, false, false, false)));
        assertTrue(MobCompatParleyPolicy.canBargain(new MobCompatParleyPolicy.WitchSignals(
                false, false, false, true, false, false, false)));
        assertFalse(MobCompatParleyPolicy.canBargain(new MobCompatParleyPolicy.WitchSignals(
                true, false, true, true, true, true, true)));

        MobCompatParleyPolicy.TruceTracker tracker = new MobCompatParleyPolicy.TruceTracker();
        UUID player = UUID.randomUUID();
        assertTrue(tracker.grantTruce(player, MobCompatParleyPolicy.Faction.ILLAGER, 100L, 600));
        assertTrue(tracker.isTruceActive(player, MobCompatParleyPolicy.Faction.ILLAGER, 200L));
        assertFalse(tracker.isTruceActive(player, MobCompatParleyPolicy.Faction.ILLAGER, 700L));

        // Shattering revokes active truce and blocks re-bribe until shatter expires
        assertTrue(tracker.grantTruce(player, MobCompatParleyPolicy.Faction.WITCH, 1000L, 600));
        tracker.shatter(player, MobCompatParleyPolicy.Faction.WITCH, 1100L, 600);
        assertFalse(tracker.isTruceActive(player, MobCompatParleyPolicy.Faction.WITCH, 1101L));
        assertTrue(tracker.isShattered(player, MobCompatParleyPolicy.Faction.WITCH, 1500L));
        assertFalse(tracker.grantTruce(player, MobCompatParleyPolicy.Faction.WITCH, 1500L, 600));
        assertFalse(tracker.isShattered(player, MobCompatParleyPolicy.Faction.WITCH, 1700L));
        assertTrue(tracker.grantTruce(player, MobCompatParleyPolicy.Faction.WITCH, 1700L, 600));

        // Hint throttle
        assertTrue(tracker.shouldSendHint(player, MobCompatParleyPolicy.Faction.ILLAGER, 100L, 100L));
        assertFalse(tracker.shouldSendHint(player, MobCompatParleyPolicy.Faction.ILLAGER, 150L, 100L));
        assertTrue(tracker.shouldSendHint(player, MobCompatParleyPolicy.Faction.ILLAGER, 200L, 100L));
    }

    @Test
    @DisplayName("mobcompat_character condition parses, evaluates filters & present=false, and isolates trees")
    void conditionCodecAndTreeEvaluation() {
        String jsonStr = """
                {
                  "type": "mcaquests:mobcompat_character",
                  "adapters": ["mcamobcompat:ribbits"],
                  "archetypes": ["ribbit"],
                  "sub_roles": ["sorcerer", "gardener"]
                }
                """;
        JsonElement raw = JsonParser.parseString(jsonStr);
        QuestCondition decoded = ConditionTypes.CODEC.parse(JsonOps.INSTANCE, raw)
                .getOrThrow(msg -> new AssertionError(msg));
        assertTrue(decoded instanceof MobCompatCharacterCondition);
        MobCompatCharacterCondition cond = (MobCompatCharacterCondition) decoded;

        MobCompatBridge.ProxyCharacterInfo sorcerer = new MobCompatBridge.ProxyCharacterInfo(
                null, null, null, "mcamobcompat:ribbits", "ribbits:ribbit",
                "resident", "active", false, false, true, true, "sorcerer", MobCompatArchetype.RIBBIT);
        MobCompatBridge.ProxyCharacterInfo dwarf = new MobCompatBridge.ProxyCharacterInfo(
                null, null, null, "mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_king",
                "resident", "active", false, false, true, true, "king", MobCompatArchetype.DWARF);

        assertTrue(cond.matches(sorcerer));
        assertFalse(cond.matches(dwarf));
        assertFalse(cond.matches(null));

        MobCompatCharacterCondition absentOnly = new MobCompatCharacterCondition(
                List.of(), List.of(), List.of(), List.of(), List.of(), false);
        assertTrue(absentOnly.matches(null));
        assertFalse(absentOnly.matches(sorcerer));
        assertFalse(MobCompatCharacterCondition.requiresMobCompatCharacter(absentOnly));

        QuestCondition wrapped = new AllOfCondition(List.of(
                new CompatCapabilityCondition("mcamobcompat", "character_api", true),
                new HeartsCondition(Optional.of(10), Optional.empty()),
                cond
        ));
        assertTrue(MobCompatCharacterCondition.requiresMobCompatCharacter(wrapped));
        assertTrue(MobCompatCharacterCondition.matchesCharacterConditions(wrapped, sorcerer));
        assertFalse(MobCompatCharacterCondition.matchesCharacterConditions(wrapped, dwarf));

        QuestCondition inverted = new NotCondition(cond);
        assertFalse(MobCompatCharacterCondition.requiresMobCompatCharacter(inverted));

        QuestCondition either = new AnyOfCondition(List.of(
                cond,
                new MobCompatCharacterCondition(List.of(), List.of("dwarf"), List.of(), List.of(), List.of(), true)
        ));
        assertTrue(MobCompatCharacterCondition.requiresMobCompatCharacter(either));
        assertTrue(MobCompatCharacterCondition.matchesCharacterConditions(either, sorcerer));
        assertTrue(MobCompatCharacterCondition.matchesCharacterConditions(either, dwarf));
    }
}
