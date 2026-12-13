package dev.otectus.mcaquests.narrative;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.RewardTypes;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewObjectivesAndConditionsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("all 4 new objectives, 8 new rewards, and 6 new conditions register and decode from JSON")
    void codecsAndRegistriesRoundTrip() {
        for (String id : List.of("profession_commission", "investigate_clue", "social_activity", "negotiate_agreement")) {
            assertTrue(ObjectiveTypes.exists(ResourceLocation.fromNamespaceAndPath("mcaquests", id)), "Missing objective: " + id);
        }
        for (String id : List.of("professional_recognition", "narrative_consequence", "knowledge_unlock",
                "apprenticeship_grant", "social_invitation", "trade_agreement", "skill_training", "divine_favor")) {
            assertTrue(RewardTypes.exists(ResourceLocation.fromNamespaceAndPath("mcaquests", id)), "Missing reward: " + id);
        }
        for (String id : List.of("circumstance_active", "world_history", "knowledge_flag",
                "profession_recognition", "apprenticeship", "npc_motivation")) {
            assertTrue(ConditionTypes.exists(ResourceLocation.fromNamespaceAndPath("mcaquests", id)), "Missing condition: " + id);
        }

        QuestObjective obj = ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"type":"mcaquests:profession_commission","item":"minecraft:iron_sword","count":2,
                 "profession_category":"blacksmith","requirements":{"min_quality":50,"min_condition":0.8}}
                """)).getOrThrow();
        assertEquals(2, obj.required());

        QuestReward rew = RewardTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"type":"mcaquests:apprenticeship_grant","category":"blacksmith","rank":"journeyman"}
                """)).getOrThrow();
        assertEquals(RewardTypes.APPRENTICESHIP_GRANT, rew.type());

        QuestCondition cond = ConditionTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"type":"mcaquests:profession_recognition","category":"blacksmith","min_score":15}
                """)).getOrThrow();
        assertEquals(ConditionTypes.PROFESSION_RECOGNITION, cond.type());
    }
}
