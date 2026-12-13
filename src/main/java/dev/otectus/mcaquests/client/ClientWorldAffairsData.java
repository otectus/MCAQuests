package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.CircumstanceSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-side immutable cache for world circumstances, emergent opportunities, pending branching
 * quest choices, and chronicle entries synchronized from the server.
 */
public final class ClientWorldAffairsData {

    private static volatile List<CircumstanceSummary> circumstances = List.of();
    private static volatile List<OpportunitySummary> opportunities = List.of();
    private static volatile Map<String, PendingQuestChoices> choicesByInstance = Map.of();
    private static volatile List<ChronicleSummary> chronicle = List.of();

    private ClientWorldAffairsData() {
    }

    public static void update(S2CSyncWorldAffairsPacket packet) {
        circumstances = List.copyOf(packet.circumstances());
        opportunities = List.copyOf(packet.opportunities());
        Map<String, PendingQuestChoices> map = new LinkedHashMap<>();
        for (PendingQuestChoices p : packet.pendingChoices()) {
            map.put(p.instanceKey(), p);
        }
        choicesByInstance = Collections.unmodifiableMap(map);
        chronicle = List.copyOf(packet.chronicle());
        ClientRevision.bump();
    }

    public static List<CircumstanceSummary> circumstances() {
        return circumstances;
    }

    public static List<OpportunitySummary> opportunities() {
        return opportunities;
    }

    public static List<ChoiceEntry> choicesFor(String instanceKey) {
        if (instanceKey == null || instanceKey.isEmpty()) {
            return List.of();
        }
        PendingQuestChoices pending = choicesByInstance.get(instanceKey);
        return pending == null ? List.of() : pending.choices();
    }

    public static List<ChronicleSummary> chronicle() {
        return chronicle;
    }

    public static void clear() {
        circumstances = List.of();
        opportunities = List.of();
        choicesByInstance = Map.of();
        chronicle = List.of();
        ClientRevision.bump();
    }
}
