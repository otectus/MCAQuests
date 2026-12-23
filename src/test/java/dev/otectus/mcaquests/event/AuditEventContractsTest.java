package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.event.InternalEventPublishers;
import dev.otectus.mcaquests.state.DeadGiversData;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies cross-mod event and mixin contracts:
 * <ul>
 *   <li>{@code MQ-004}: Revived quest givers clear stale death records and pre-acceptance deaths never fail quests</li>
 *   <li>{@code XM-002}: 1-tick {@code (player, entityId, hand)} deduplication for {@code legacyInteractDelivery}</li>
 *   <li>{@code XM-004}: All four {@code VillagerCommandHandler*Mixin} classes declare {@code priority = 950}</li>
 *   <li>{@code XM-012}: All irreversible {@code LivingDeathEvent} observers run at {@code EventPriority.LOWEST}</li>
 * </ul>
 */
class AuditEventContractsTest {

    @AfterEach
    void cleanup() {
        QuestProgressEvents.clearLegacyDeliveryDedup();
    }

    @Test
    @DisplayName("MQ-004: revived givers and pre-acceptance deaths never fail active quests on login reconciliation")
    void deadGiverReconciliationRespectsTimestampsAndRevival() {
        DeadGiversData dead = new DeadGiversData();
        UUID giver = UUID.randomUUID();
        UUID oldQuest = UUID.randomUUID();
        UUID postRevivalQuest = UUID.randomUUID();

        // Villager dies at T=100; quest accepted after revival at T=200 must NOT fail.
        dead.record(giver, 100L);
        assertFalse(QuestProgressEvents.shouldFailOnLoginReconcile(dead, false, giver, postRevivalQuest, 200L),
                "death before quest acceptance must not fail post-revival quest");

        // Quest accepted before death (T=50) DOES fail if villager is not alive in world.
        assertTrue(QuestProgressEvents.shouldFailOnLoginReconcile(dead, false, giver, oldQuest, 50L),
                "confirmed death after acceptance must fail offline quest");

        // If the villager is loaded and alive in the world (resurrected via Staff of Life / MCACorpses),
        // reconciliation clears the stale death record and spares the quest.
        assertFalse(QuestProgressEvents.shouldFailOnLoginReconcile(dead, true, giver, oldQuest, 50L),
                "living giver in world must never fail quest");
        assertFalse(dead.isDead(giver), "revival check must clear stale general death record");

        // Pinned target watches remain intact across general clearDeath so earlier offline deaths still reconcile.
        UUID watchedTarget = UUID.randomUUID();
        UUID watchQuest = UUID.randomUUID();
        dead.watchTarget(watchQuest, watchedTarget, 10L);
        dead.record(watchedTarget, 50L);
        assertTrue(dead.clearDeath(watchedTarget));
        assertTrue(dead.confirmedDeathTick(watchedTarget, watchQuest, 10L).isPresent(),
                "pinned target watch death evidence must survive clearDeath for pre-revival quests");
        assertTrue(dead.confirmedDeathTick(watchedTarget, UUID.randomUUID(), 60L).isEmpty(),
                "post-revival quest accepted after T=50 must not see cleared earlier death");
    }

    @Test
    @DisplayName("XM-002: legacy interact delivery deduplicates EntityInteractSpecific + EntityInteract within 1 tick")
    void legacyInteractDeliveryDedup() {
        UUID player = UUID.randomUUID();
        assertTrue(QuestProgressEvents.claimLegacyDelivery(player, 42, InteractionHand.MAIN_HAND, 1000L));
        assertFalse(QuestProgressEvents.claimLegacyDelivery(player, 42, InteractionHand.MAIN_HAND, 1000L),
                "second event on same tick for same (player, entity, hand) must be suppressed");
        assertTrue(QuestProgressEvents.claimLegacyDelivery(player, 43, InteractionHand.MAIN_HAND, 1000L),
                "different entity on same tick must still be accepted");
        assertTrue(QuestProgressEvents.claimLegacyDelivery(player, 42, InteractionHand.OFF_HAND, 1000L),
                "different hand on same tick must still be accepted");
        assertTrue(QuestProgressEvents.claimLegacyDelivery(player, 42, InteractionHand.MAIN_HAND, 1001L),
                "next tick must be accepted again");

        QuestProgressEvents.forgetLegacyDeliveryPlayer(player);
        assertTrue(QuestProgressEvents.claimLegacyDelivery(player, 42, InteractionHand.MAIN_HAND, 1001L),
                "logout cleanup must drop player's dedup state");
    }

    @Test
    @DisplayName("XM-004: all four VillagerCommandHandler mixins declare @Mixin(priority = 950)")
    void villagerCommandHandlerMixinsHavePriority950() throws Exception {
        List<String> mixins = List.of(
                "dev/otectus/mcaquests/mixin/mca/VillagerCommandHandlerConczinMixin.class",
                "dev/otectus/mcaquests/mixin/mca/VillagerCommandHandlerForgeConczinMixin.class",
                "dev/otectus/mcaquests/mixin/mca/VillagerCommandHandlerForgeMcaMixin.class",
                "dev/otectus/mcaquests/mixin/mca/VillagerCommandHandlerMcaMixin.class"
        );
        ClassLoader loader = AuditEventContractsTest.class.getClassLoader();
        for (String resource : mixins) {
            try (InputStream in = loader.getResourceAsStream(resource)) {
                assertNotNull(in, "Missing compiled mixin class: " + resource);
                ClassNode node = new ClassNode();
                new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
                AnnotationNode mixinAnn = findAnnotation(node.invisibleAnnotations,
                        "Lorg/spongepowered/asm/mixin/Mixin;");
                assertNotNull(mixinAnn, resource + " missing @Mixin annotation");
                Object priority = annotationValue(mixinAnn, "priority");
                assertEquals(950, priority, resource + " must declare priority = 950 (< MCAMobCompatibility 1200)");
            }
        }
    }

    @Test
    @DisplayName("XM-012: all irreversible LivingDeathEvent observers declare EventPriority.LOWEST")
    void allLivingDeathObserversRunAtLowestPriority() throws Exception {
        assertLowestDeathPriority(NarrativeDirector.class, "onLivingDeath");
        assertLowestDeathPriority(InternalEventPublishers.class, "onVillagerDeath");
        assertLowestDeathPriority(QuestProgressEvents.class, "onEntityKilled");
        assertLowestDeathPriority(QuestProgressEvents.class, "onProtectedDeath");
        assertLowestDeathPriority(QuestProgressEvents.class, "onVillagerDeathSituation");
        assertLowestDeathPriority(QuestProgressEvents.class, "onGiverDeath");
        assertLowestDeathPriority(ProjectLifecycleEvents.class, "onSponsorDeath");
        assertLowestDeathPriority(ProjectProgressEvents.class, "onEntityKilled");
    }

    private static void assertLowestDeathPriority(Class<?> owner, String methodName) throws Exception {
        Method m = owner.getDeclaredMethod(methodName, LivingDeathEvent.class);
        SubscribeEvent sub = m.getAnnotation(SubscribeEvent.class);
        assertNotNull(sub, owner.getSimpleName() + "#" + methodName + " missing @SubscribeEvent");
        assertEquals(EventPriority.LOWEST, sub.priority(),
                owner.getSimpleName() + "#" + methodName + " must run at EventPriority.LOWEST");
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (desc.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }
}
