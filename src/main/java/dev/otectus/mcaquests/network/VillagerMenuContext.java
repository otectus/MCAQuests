package dev.otectus.mcaquests.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-authoritative contextual metadata for a quest giver displayed in the CINEMATIC header
 * (relationship status, settlement affiliation, village standing, and optional ecosystem badges).
 *
 * <p>Optional ecosystem entries are populated only when the corresponding companion mod is installed
 * and yields a meaningful non-empty fact — never empty placeholders.
 */
public record VillagerMenuContext(
        Component relationship,
        Component settlement,
        Component standing,
        List<Component> badges,
        String crestKind) {

    public static final int MAX_BADGES = 4;

    public static final VillagerMenuContext EMPTY = new VillagerMenuContext(
            Component.empty(), Component.empty(), Component.empty(), List.of(), "default");

    public VillagerMenuContext {
        relationship = relationship == null ? Component.empty() : relationship;
        settlement = settlement == null ? Component.empty() : settlement;
        standing = standing == null ? Component.empty() : standing;
        if (badges == null || badges.isEmpty()) {
            badges = List.of();
        } else {
            List<Component> clean = new ArrayList<>(Math.min(MAX_BADGES, badges.size()));
            for (Component badge : badges) {
                if (badge != null && !badge.getString().isBlank()) {
                    clean.add(badge);
                    if (clean.size() >= MAX_BADGES) {
                        break;
                    }
                }
            }
            badges = List.copyOf(clean);
        }
        crestKind = crestKind == null || crestKind.isBlank() ? "default" : crestKind;
    }

    public static void encode(FriendlyByteBuf buf, VillagerMenuContext ctx) {
        VillagerMenuContext safe = ctx == null ? EMPTY : ctx;
        NetComponents.write(buf, safe.relationship);
        NetComponents.write(buf, safe.settlement);
        NetComponents.write(buf, safe.standing);
        buf.writeCollection(safe.badges, NetComponents::write);
        buf.writeUtf(safe.crestKind, 32);
    }

    public static VillagerMenuContext decode(FriendlyByteBuf buf) {
        return new VillagerMenuContext(
                NetComponents.read(buf),
                NetComponents.read(buf),
                NetComponents.read(buf),
                PacketCollections.readList(buf, NetComponents::read),
                buf.readUtf(32));
    }
}
