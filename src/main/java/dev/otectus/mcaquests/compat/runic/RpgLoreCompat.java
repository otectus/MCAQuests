package dev.otectus.mcaquests.compat.runic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Purely reflection-isolated bridge for {@code rpg_lore} ({@code RPG Lore} / Codex).
 */
public final class RpgLoreCompat implements CompatProvider {

    public static final String MOD_ID = "rpg_lore";
    private static final String ACQ_CLS = "com.rpglore.acquisition.LoreAcquisitionService";
    private static final String EVENT_CLS = "com.rpglore.acquisition.LoreCollectedEvent";
    private static volatile boolean initialized;
    private static volatile boolean apiBound;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) {
            return;
        }
        apiBound = ReflectiveEvents.classOrNull(ACQ_CLS) != null;
        if (apiBound) {
            ReflectiveEvents.subscribeReflective(EVENT_CLS, ev -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) return;
                Object pObj = ReflectiveEvents.callNoArg(ev, "getPlayer");
                if (pObj instanceof ServerPlayer sp) {
                    String loreId = String.valueOf(ReflectiveEvents.callNoArg(ev, "getLoreId"));
                    ReflectiveEvents.publishNarrative(server,
                            NarrativeEventTypes.ARTIFACT_DISCOVERED.id(),
                            MOD_ID, true, sp.level().dimension().location(), OptionalInt.empty(),
                            List.of(), List.of(sp.getUUID()),
                            Map.of("lore_id", loreId),
                            "rpg_lore:" + sp.getUUID() + ":" + loreId);
                }
            });
            McaQuests.LOGGER.info("[MCA: Quests] Bound RPG Lore reflection bridge.");
        }
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.rpg_lore.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of(MOD_ID);
    }

    @Override
    public CompatStatus status() {
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) return CompatStatus.ABSENT;
        return apiBound ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        boolean present = ReflectiveEvents.isModLoaded(MOD_ID);
        return List.of(new CompatCapability("codex", present && apiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED, "LoreAcquisitionService + LoreCollectedEvent"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }
}
