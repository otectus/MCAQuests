package dev.otectus.mcaquests.compat.runic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.integration.CulturalIdentityProvider;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Purely reflection-isolated bridge for {@code runic_races} ({@code Runic Races}).
 */
public final class RunicRacesCompat implements CompatProvider, CulturalIdentityProvider {

    public static final String MOD_ID = "runic_races";
    private static final String HELPER_CLS = "com.otectus.runic_races.util.RaceHelper";
    private static volatile boolean initialized;
    private static volatile boolean apiBound;
    @Nullable private static volatile Method getRaceIdMethod;
    @Nullable private static volatile Method getRaceFamilyMethod;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) {
            return;
        }
        Class<?> helper = ReflectiveEvents.classOrNull(HELPER_CLS);
        getRaceIdMethod = ReflectiveEvents.methodOrNull(helper, "getRaceId", Player.class);
        getRaceFamilyMethod = ReflectiveEvents.methodOrNull(helper, "getRaceFamily", String.class);
        if (getRaceFamilyMethod == null) {
            getRaceFamilyMethod = ReflectiveEvents.methodOrNull(helper, "getRaceFamily", Player.class);
        }
        apiBound = getRaceIdMethod != null;
        if (apiBound) {
            IntegrationContracts.registerCulturalProvider(new RunicRacesCompat());
            McaQuests.LOGGER.info("[MCA: Quests] Bound Runic Races reflection bridge.");
        }
    }

    @Override
    public String providerId() {
        return MOD_ID;
    }

    @Override
    public Optional<String> getPlayerCultureOrRace(ServerPlayer player) {
        if (!apiBound || getRaceIdMethod == null || player == null) {
            return Optional.empty();
        }
        Object raw = ReflectiveEvents.invoke(null, getRaceIdMethod, player);
        if (raw instanceof Optional<?> opt) {
            return opt.map(Object::toString);
        }
        return raw != null ? Optional.of(raw.toString()) : Optional.empty();
    }

    @Override
    public Optional<String> getPlayerFamilyGroup(ServerPlayer player) {
        Method familyM = getRaceFamilyMethod;
        if (!apiBound || familyM == null || player == null) {
            return Optional.empty();
        }
        Object raw;
        if (familyM.getParameterCount() == 1 && familyM.getParameterTypes()[0] == String.class) {
            Optional<String> raceId = getPlayerCultureOrRace(player);
            if (raceId.isEmpty()) {
                return Optional.empty();
            }
            raw = ReflectiveEvents.invoke(null, familyM, raceId.get());
        } else {
            raw = ReflectiveEvents.invoke(null, familyM, player);
        }
        if (raw instanceof Optional<?> opt) {
            return opt.map(Object::toString).filter(s -> !s.isBlank());
        }
        String text = raw != null ? raw.toString() : "";
        return text.isBlank() ? Optional.empty() : Optional.of(text);
    }

    @Override
    public Optional<String> getNpcHeritage(Entity npc) {
        return Optional.empty();
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.runic_races.name");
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
        return List.of(new CompatCapability("races", present && apiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED, "RaceHelper.getRaceId"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }
}
