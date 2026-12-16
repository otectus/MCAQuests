package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates a calm, strictly capped 3-item return-from-absence briefing after multi-day offline gaps
 * (Runecraft §14 / returnSummaryMinAbsenceDays), updating {@code PlayerQuestData#lastSeenBusinessDay}.
 */
public final class ReturnSummaryService {

    public static final int MAX_RETURN_ITEMS = 3;

    public record ReturnSummaryItem(String kind, Component line) {
    }

    public record ReturnSummaryResult(
            long absenceDays,
            long currentBusinessDay,
            List<ReturnSummaryItem> items) {
    }

    private ReturnSummaryService() {
    }

    /** Evaluates absence, computes top &lt;=3 highlights, and updates player lastSeenBusinessDay. */
    public static ReturnSummaryResult evaluateOnLogin(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return new ReturnSummaryResult(0L, 1L, List.of());
        }
        long currentDay = BusinessClockSavedData.get(server).currentBusinessDay();
        int minAbsence = 3;
        try {
            minAbsence = McaQuestsConfig.COMMON.returnSummaryMinAbsenceDays.get();
        } catch (IllegalStateException ignored) {
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return new ReturnSummaryResult(0L, currentDay, List.of());
        }
        long previousDay = data.lastSeenBusinessDay();
        long gap = previousDay <= 0L ? 0L : Math.max(0L, currentDay - previousDay);
        data.setLastSeenBusinessDay(currentDay);

        if (gap < minAbsence) {
            return new ReturnSummaryResult(gap, currentDay, List.of());
        }

        List<ReturnSummaryItem> items = new ArrayList<>(MAX_RETURN_ITEMS);
        // Priority 1: world history landmark / major developments while absent
        List<HistoricalRecord> recent = WorldHistorySavedData.get(server).recent(8);
        for (int i = recent.size() - 1; i >= 0 && items.size() < MAX_RETURN_ITEMS; i--) {
            HistoricalRecord rec = recent.get(i);
            if (rec.retentionTier() == RetentionTier.LANDMARK || rec.significance() == HistorySignificance.EPOCH) {
                items.add(new ReturnSummaryItem("landmark", ChroniclePerspectiveRenderer.render(
                        rec, ChroniclePerspective.TOWN_CHRONICLE, player, null, null).text()));
            }
        }
        // Priority 2: paused/ready active commitments
        for (ActiveQuest aq : data.active()) {
            if (items.size() >= MAX_RETURN_ITEMS) break;
            if (aq.suspendedTicks() > 0L || aq.situationSuspendedTicks() > 0L) {
                items.add(new ReturnSummaryItem("paused_commitment",
                        Component.translatable("mcaquests.return_summary.item.paused", aq.questId().getPath())));
            } else {
                items.add(new ReturnSummaryItem("active_commitment",
                        Component.translatable("mcaquests.return_summary.item.active", aq.questId().getPath())));
            }
        }
        // Priority 3: general recent chronicle activity fallback up to 3 items
        for (int i = recent.size() - 1; i >= 0 && items.size() < MAX_RETURN_ITEMS; i--) {
            HistoricalRecord rec = recent.get(i);
            if (rec.retentionTier() != RetentionTier.LANDMARK && rec.significance() != HistorySignificance.EPOCH) {
                items.add(new ReturnSummaryItem("chronicle", ChroniclePerspectiveRenderer.render(
                        rec, ChroniclePerspective.TOWN_CHRONICLE, player, null, null).text()));
            }
        }
        return new ReturnSummaryResult(gap, currentDay, List.copyOf(items));
    }
}
