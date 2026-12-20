package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.CircumstanceSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Client-side immutable cache for world circumstances, emergent opportunities, pending branching
 * quest choices, and chronicle entries synchronized from the server (MED-07, LOW-05 / T4.2).
 */
public final class ClientWorldAffairsData {

    private static volatile List<CircumstanceSummary> circumstances = List.of();
    private static volatile List<OpportunitySummary> opportunities = List.of();
    private static volatile Map<String, PendingQuestChoices> choicesByInstance = Map.of();
    private static volatile List<ChronicleSummary> chronicle = List.of();
    private static volatile long affairsRevision;

    private ClientWorldAffairsData() {
    }

    public static synchronized void update(S2CSyncWorldAffairsPacket packet) {
        List<CircumstanceSummary> nextCirc = List.copyOf(packet.circumstances());
        List<OpportunitySummary> nextOpps = List.copyOf(packet.opportunities());
        Map<String, PendingQuestChoices> nextMap = new LinkedHashMap<>();
        for (PendingQuestChoices p : packet.pendingChoices()) {
            nextMap.put(p.instanceKey(), p);
        }
        Map<String, PendingQuestChoices> immutableChoices = Collections.unmodifiableMap(nextMap);
        List<ChronicleSummary> nextChron = List.copyOf(packet.chronicle());

        boolean changed = !sameCircumstances(circumstances, nextCirc)
                || !sameOpportunities(opportunities, nextOpps)
                || !sameChoiceMap(choicesByInstance, immutableChoices)
                || !sameChronicle(chronicle, nextChron);

        circumstances = nextCirc;
        opportunities = nextOpps;
        choicesByInstance = immutableChoices;
        chronicle = nextChron;
        if (changed) {
            affairsRevision++;
            ClientRevision.bump();
        }
    }

    /** Monotonic revision incremented only when world-affairs snapshot content actually changes. */
    public static long affairsRevision() {
        return affairsRevision;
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

    public static Optional<PendingQuestChoices> pendingChoicesFor(String instanceKey) {
        if (instanceKey == null || instanceKey.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(choicesByInstance.get(instanceKey));
    }

    public static List<ChronicleSummary> chronicle() {
        return chronicle;
    }

    /**
     * Exact structural equality for pending choices over instance, node, choice IDs, localized
     * label/tooltip text, availability, and unavailable reason (MED-07 / T4.2).
     */
    public static boolean samePendingChoices(@Nullable PendingQuestChoices a, @Nullable PendingQuestChoices b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (!Objects.equals(a.instanceKey(), b.instanceKey())
                || !Objects.equals(a.questId(), b.questId())
                || !Objects.equals(a.currentNodeId(), b.currentNodeId())
                || a.choices().size() != b.choices().size()) {
            return false;
        }
        for (int i = 0; i < a.choices().size(); i++) {
            ChoiceEntry x = a.choices().get(i);
            ChoiceEntry y = b.choices().get(i);
            if (!Objects.equals(x.choiceId(), y.choiceId())
                    || x.available() != y.available()
                    || !x.label().getString().equals(y.label().getString())
                    || !x.tooltip().getString().equals(y.tooltip().getString())
                    || !x.unavailableReason().getString().equals(y.unavailableReason().getString())) {
                return false;
            }
        }
        return true;
    }

    /** Compact structural hash of pending choices for {@link JournalLayoutKey} without text measurement. */
    public static int choicesHashFor(Iterable<String> instanceKeys) {
        int h = 1;
        Map<String, PendingQuestChoices> map = choicesByInstance;
        for (String key : instanceKeys) {
            PendingQuestChoices p = map.get(key);
            if (p == null) {
                continue;
            }
            h = 31 * h + Objects.hashCode(p.instanceKey());
            h = 31 * h + Objects.hashCode(p.currentNodeId());
            for (ChoiceEntry c : p.choices()) {
                h = 31 * h + Objects.hashCode(c.choiceId());
                h = 31 * h + (c.available() ? 1231 : 1237);
                h = 31 * h + c.label().getString().hashCode();
                h = 31 * h + c.tooltip().getString().hashCode();
                h = 31 * h + c.unavailableReason().getString().hashCode();
            }
        }
        return h;
    }

    public static synchronized void clear() {
        boolean hadData = !circumstances.isEmpty() || !opportunities.isEmpty()
                || !choicesByInstance.isEmpty() || !chronicle.isEmpty();
        circumstances = List.of();
        opportunities = List.of();
        choicesByInstance = Map.of();
        chronicle = List.of();
        if (hadData) {
            affairsRevision++;
            ClientRevision.bump();
        }
    }

    private static boolean sameChoiceMap(Map<String, PendingQuestChoices> a, Map<String, PendingQuestChoices> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (Map.Entry<String, PendingQuestChoices> e : a.entrySet()) {
            if (!samePendingChoices(e.getValue(), b.get(e.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameCircumstances(List<CircumstanceSummary> a, List<CircumstanceSummary> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            CircumstanceSummary x = a.get(i);
            CircumstanceSummary y = b.get(i);
            if (!Objects.equals(x.id(), y.id())
                    || !Objects.equals(x.typeId(), y.typeId())
                    || !Objects.equals(x.status(), y.status())
                    || x.severity() != y.severity()
                    || x.urgency() != y.urgency()
                    || x.stage() != y.stage()
                    || !x.title().getString().equals(y.title().getString())
                    || !x.description().getString().equals(y.description().getString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameOpportunities(List<OpportunitySummary> a, List<OpportunitySummary> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            OpportunitySummary x = a.get(i);
            OpportunitySummary y = b.get(i);
            if (!Objects.equals(x.opportunityId(), y.opportunityId())
                    || x.revision() != y.revision()
                    || x.canClaim() != y.canClaim()
                    || !Objects.equals(x.reasonKey(), y.reasonKey())
                    || x.claimedByMe() != y.claimedByMe()
                    || x.claimCount() != y.claimCount()
                    || x.maxParticipants() != y.maxParticipants()
                    || !Objects.equals(x.status(), y.status())
                    || !x.title().getString().equals(y.title().getString())
                    || !x.contextLine().getString().equals(y.contextLine().getString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameChronicle(List<ChronicleSummary> a, List<ChronicleSummary> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            ChronicleSummary x = a.get(i);
            ChronicleSummary y = b.get(i);
            if (!Objects.equals(x.recordId(), y.recordId())
                    || x.gameTime() != y.gameTime()
                    || !x.summary().getString().equals(y.summary().getString())) {
                return false;
            }
        }
        return true;
    }
}
