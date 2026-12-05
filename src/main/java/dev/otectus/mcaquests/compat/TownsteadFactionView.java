package dev.otectus.mcaquests.compat;

import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * The Townstead faction holding a settlement, and how firmly it is governed (1.8.2). Read-only.
 *
 * <p><b>A Townstead faction id is not an MCA: Kingdoms settlement, nor an MCA: Reputation community.</b>
 * The three are different identities owned by different mods, and nothing in MCA: Quests equates them or
 * pays the same standing twice through them.
 *
 * @param kind       the faction kind, such as {@code townstead:village_council}
 * @param status     Townstead's lowercase status word
 * @param legitimacy 0 to 100 when the faction's form keeps it
 * @param band       Townstead's word for the legitimacy, such as {@code accepted}
 * @param provider   another mod that governs the faction in Townstead's place, such as {@code mcacapitals}
 */
public record TownsteadFactionView(ResourceLocation id, ResourceLocation kind, String name, String status,
                                   boolean holdsLand, int memberCount, Optional<ResourceLocation> parent,
                                   Optional<UUID> head, OptionalInt legitimacy, Optional<String> band,
                                   Optional<String> provider) {

    public TownsteadFactionView {
        name = name == null ? "" : name;
        status = status == null ? "" : status;
        parent = parent == null ? Optional.empty() : parent;
        head = head == null ? Optional.empty() : head;
        legitimacy = legitimacy == null ? OptionalInt.empty() : legitimacy;
        band = band == null ? Optional.empty() : band;
        provider = provider == null ? Optional.empty() : provider;
    }

    /** The same faction, with what its governance said about it. */
    public TownsteadFactionView withGovernance(Optional<UUID> head, OptionalInt legitimacy, Optional<String> band,
                                               Optional<String> provider) {
        return new TownsteadFactionView(id, kind, name, status, holdsLand, memberCount, parent, head, legitimacy,
                band, provider);
    }
}
