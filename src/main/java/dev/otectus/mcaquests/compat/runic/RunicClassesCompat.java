package dev.otectus.mcaquests.compat.runic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Purely reflection-isolated bridge for {@code runicclasses} ({@code Runic Classes}).
 */
public final class RunicClassesCompat implements CompatProvider, ProfessionSkillProvider {

    public static final String MOD_ID = "runicclasses";
    private static final String HELPER_CLS = "com.otectus.runicclasses.service.ClassHelper";
    private static volatile boolean initialized;
    private static volatile boolean apiBound;
    @Nullable private static volatile Method appliedClassMethod;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) {
            return;
        }
        Class<?> helper = ReflectiveEvents.classOrNull(HELPER_CLS);
        appliedClassMethod = ReflectiveEvents.methodOrNull(helper, "appliedClass", Player.class);
        apiBound = appliedClassMethod != null;
        if (apiBound) {
            IntegrationContracts.registerSkillProvider(new RunicClassesCompat());
            McaQuests.LOGGER.info("[MCA: Quests] Bound Runic Classes reflection bridge.");
        }
    }

    @Override
    public String providerId() {
        return MOD_ID;
    }

    @Override
    public OptionalInt getSkillLevel(ServerPlayer player, String skillId) {
        return OptionalInt.empty();
    }

    @Override
    public boolean grantSkillXpOrLevels(ServerPlayer player, String skillId, int delta) {
        return false;
    }

    @Override
    public Optional<String> getActiveClass(ServerPlayer player) {
        if (!apiBound || appliedClassMethod == null || player == null) {
            return Optional.empty();
        }
        Object raw = ReflectiveEvents.invoke(null, appliedClassMethod, player);
        if (raw instanceof Optional<?> opt) {
            return opt.map(Object::toString);
        }
        return raw != null ? Optional.of(raw.toString()) : Optional.empty();
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.runicclasses.name");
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
        return List.of(new CompatCapability("classes", present && apiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED, "ClassHelper.appliedClass"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }
}
