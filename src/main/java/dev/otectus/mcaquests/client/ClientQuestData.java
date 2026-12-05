package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.quest.QuestLogEntry;

import java.util.List;

/** Client-side cache of the player's active quests, updated by {@code QuestLogSyncS2CPacket}. */
public final class ClientQuestData {

    private static volatile List<QuestLogEntry> active = List.of();
    /** Transient HUD toggle driven by the keybind; the config's showQuestTrackerHud stays the master switch. */
    private static volatile boolean hudVisible = true;

    private ClientQuestData() {
    }

    public static void update(List<QuestLogEntry> entries) {
        List<QuestLogEntry> next = List.copyOf(entries);
        dev.otectus.mcaquests.client.map.MapSyncDirtyFlag.set();
        // The server resends the whole log about once a second. An unchanged resend keeps the list it would
        // replace (1.8.2), so anything watching this list by identity -- a journal deciding whether to
        // rebuild -- sees a change only when there is one.
        if (sameContent(next, active)) {
            return;
        }
        active = next;
        ClientRevision.bump();
    }

    /**
     * True when two logs say the same thing. Records compare by value, except for the item drawn beside an
     * objective: a decoded {@code ItemStack} is a new object every time, so icons are compared as stacks.
     */
    static boolean sameContent(List<QuestLogEntry> a, List<QuestLogEntry> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            QuestLogEntry x = a.get(i);
            QuestLogEntry y = b.get(i);
            if (x.equals(y)) {
                continue;
            }
            if (x.objectives().size() != y.objectives().size() || !withoutIcons(x).equals(withoutIcons(y))) {
                return false;
            }
            for (int j = 0; j < x.objectives().size(); j++) {
                if (!net.minecraft.world.item.ItemStack.matches(x.objectives().get(j).icon(),
                        y.objectives().get(j).icon())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static QuestLogEntry withoutIcons(QuestLogEntry e) {
        List<dev.otectus.mcaquests.network.CardObjective> plain = e.objectives().stream()
                .map(o -> new dev.otectus.mcaquests.network.CardObjective(o.text(), o.current(), o.required(), o.state(),
                        net.minecraft.world.item.ItemStack.EMPTY, o.delivered(), o.available(), o.delivery(),
                        o.giftCapable(), o.reason()))
                .toList();
        return new QuestLogEntry(e.questId(), e.villagerUuid(), e.title(), e.giverName(), e.chainLabel(), plain,
                e.ready(), e.suspended(), e.tracked(), e.deadlineGameTime(), e.townsteadContext(), e.notes(),
                e.hasArea(), e.instanceKey(), e.description(), e.rewards(), e.suspensionReason());
    }

    /**
     * Re-issues the active list under a new identity with the same entries (1.8.2), so a journal that watches
     * {@link #active()} by identity -- Townstead 0.8.0's does -- notices a change to something it shows beside
     * the active quests, such as the completion archive, which arrives separately.
     */
    static void reissue() {
        active = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(active));
    }

    public static List<QuestLogEntry> active() {
        return active;
    }

    public static boolean isHudVisible() {
        return hudVisible;
    }

    public static void toggleHud() {
        hudVisible = !hudVisible;
    }

    /**
     * Drops the cached log on logout, so no quest of the world just left can show on the next one's
     * tracker. The HUD toggle is deliberately kept: it is this player's display preference, not
     * anything the server told us.
     */
    public static void clear() {
        active = List.of();
        ClientRevision.bump();
    }
}
