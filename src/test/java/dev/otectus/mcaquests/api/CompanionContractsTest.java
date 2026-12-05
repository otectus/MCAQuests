package dev.otectus.mcaquests.api;

import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Guards binary/reflection compatibility contracts for external consumers:
 * public reflection entry points on {@link ExternalContractApi} and {@link McaQuestsApi} must remain
 * un-overloaded, and {@link QuestCondition} must keep a single SAM method.
 */
class CompanionContractsTest {

    @Test
    @DisplayName("ExternalContractApi public entry points are un-overloaded")
    void externalContractApiHasNoOverloads() {
        List<String> guarded = List.of(
                "contractVersion", "start", "status", "cancel",
                "deliveries", "acknowledgeDelivery", "rewardProgress", "adoptConsumer");
        for (String name : guarded) {
            long count = Arrays.stream(ExternalContractApi.class.getMethods())
                    .filter(m -> Modifier.isPublic(m.getModifiers()) && m.getName().equals(name))
                    .count();
            assertEquals(1L, count, "ExternalContractApi." + name + " must not be overloaded");
        }
    }

    @Test
    @DisplayName("McaQuestsApi receipt entry points are un-overloaded")
    void mcaQuestsApiReceiptsHaveNoOverloads() {
        for (String name : List.of("readCompletionReceipts", "acknowledgeCompletionReceipt")) {
            long count = Arrays.stream(McaQuestsApi.class.getMethods())
                    .filter(m -> Modifier.isPublic(m.getModifiers()) && m.getName().equals(name))
                    .count();
            assertEquals(1L, count, "McaQuestsApi." + name + " must not be overloaded");
        }
    }

    @Test
    @DisplayName("QuestCondition declares only type, test(QuestContext), and describe()")
    void questConditionContractRemainsStable() throws Exception {
        Method[] declared = QuestCondition.class.getDeclaredMethods();
        java.util.Set<String> names = Arrays.stream(declared)
                .map(Method::getName)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.Set.of("type", "test", "describe"), names,
                "QuestCondition must not gain additional methods");
        assertEquals(3, declared.length, "QuestCondition must declare exactly 3 methods");
        Method testMethod = QuestCondition.class.getMethod("test", QuestContext.class);
        assertEquals(List.of(QuestContext.class), Arrays.asList(testMethod.getParameterTypes()));
    }
}
