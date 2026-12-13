package dev.otectus.mcaquests.compat.runic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Purely reflection-isolated bridge for {@code runic_gods} ({@code Runic Gods}).
 */
public final class RunicGodsCompat implements CompatProvider, ProfessionSkillProvider {

    public static final String MOD_ID = "runic_gods";
    private static final String API_CLS = "com.otectus.runic_gods.compat.RunicGodsAPI";
    private static final String EVENTS_CLS = "com.otectus.runic_gods.compat.RunicGodsEvents$";

    private static volatile boolean initialized;
    private static volatile boolean apiBound;
    @Nullable private static volatile Method getFavorMethod;
    @Nullable private static volatile Method addFavorMethod;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) {
            return;
        }
        Class<?> api = ReflectiveEvents.classOrNull(API_CLS);
        getFavorMethod = ReflectiveEvents.methodOrNull(api, "getPlayerFavor", ServerPlayer.class);
        if (getFavorMethod == null) {
            getFavorMethod = ReflectiveEvents.methodOrNull(api, "getPlayerFavor", Player.class);
        }
        addFavorMethod = ReflectiveEvents.methodOrNull(api, "addFavor", ServerPlayer.class, float.class);
        if (addFavorMethod == null) {
            addFavorMethod = ReflectiveEvents.methodOrNull(api, "addFavor", ServerPlayer.class, int.class);
        }
        apiBound = api != null && getFavorMethod != null;
        if (apiBound) {
            IntegrationContracts.registerSkillProvider(new RunicGodsCompat());
            subscribeEvents();
            McaQuests.LOGGER.info("[MCA: Quests] Bound Runic Gods reflection bridge.");
        }
    }

    private static void subscribeEvents() {
        ReflectiveEvents.subscribeReflective(EVENTS_CLS + "DevotionCompletedEvent", ev -> publishGodEvent(ev, "devotion"));
        ReflectiveEvents.subscribeReflective(EVENTS_CLS + "MonumentRaisedEvent", ev -> publishGodEvent(ev, "monument"));
        ReflectiveEvents.subscribeReflective(EVENTS_CLS + "PlayerBoundEvent", ev -> publishGodEvent(ev, "bound"));
        ReflectiveEvents.subscribeReflective(EVENTS_CLS + "TierChangeEvent", ev -> publishGodEvent(ev, "tier"));
    }

    private static void publishGodEvent(Object ev, String kind) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || ev == null) return;
        Object pObj = ReflectiveEvents.callNoArg(ev, "getPlayer");
        List<java.util.UUID> players = pObj instanceof ServerPlayer sp ? List.of(sp.getUUID()) : List.of();
        ReflectiveEvents.publishNarrative(server,
                NarrativeEventTypes.RELIGIOUS_CELEBRATION.id(),
                MOD_ID, true, Level.OVERWORLD.location(), OptionalInt.empty(),
                List.of(), players, Map.of("kind", kind),
                "runic_gods:" + kind + ":" + (server.overworld().getGameTime() / 20L));
    }

    @Override
    public String providerId() {
        return MOD_ID;
    }

    @Override
    public OptionalInt getSkillLevel(ServerPlayer player, String skillId) {
        if (!apiBound || getFavorMethod == null || player == null || skillId == null
                || !skillId.startsWith("divine_favor:")) {
            return OptionalInt.empty();
        }
        Object val = ReflectiveEvents.invoke(null, getFavorMethod, player);
        return val instanceof Number n ? OptionalInt.of(n.intValue()) : OptionalInt.empty();
    }

    @Override
    public boolean grantSkillXpOrLevels(ServerPlayer player, String skillId, int delta) {
        Method addM = addFavorMethod;
        if (!apiBound || addM == null || player == null || skillId == null
                || !skillId.startsWith("divine_favor:")) {
            return false;
        }
        Class<?>[] params = addM.getParameterTypes();
        Object amount = (params.length >= 2 && params[1] == float.class)
                ? Float.valueOf((float) delta)
                : Integer.valueOf(delta);
        ReflectiveEvents.invoke(null, addM, player, amount);
        return true;
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.runic_gods.name");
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
        return List.of(new CompatCapability("divine_favor", present && apiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED, "RunicGodsAPI"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }
}
