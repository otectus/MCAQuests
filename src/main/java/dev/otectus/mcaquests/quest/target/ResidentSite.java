package dev.otectus.mcaquests.quest.target;

import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/** The brain owns the assignment. A block, building or activity alone can never establish one.
 * Only acceptance and polling update evidence. Guides and diagnostics read it without side effects. */
public record ResidentSite(@Nullable UUID owner, Component name, Status status, String source,
                           @Nullable FrozenLocation site, String block, Component label) {
    public enum Status { ASSIGNED, UNASSIGNED, UNLOADED, LAST_KNOWN, STALE, CONFLICT, UNREADABLE, UNSUPPORTED }

    public Optional<FrozenLocation> destination() {
        return status == Status.ASSIGNED || status == Status.LAST_KNOWN
                ? Optional.ofNullable(site) : Optional.empty();
    }

    public Component reason() {
        return Component.translatable(switch (status) {
            case UNASSIGNED, STALE -> "mcaquests.site.missing";
            case UNLOADED, LAST_KNOWN -> "mcaquests.site.unloaded";
            default -> "mcaquests.site.unverified";
        }, name, label);
    }

    public static ResidentSite read(@Nullable Entity entity, boolean work) {
        Component label = Component.translatable(work ? "mcaquests.anchor.workstation" : "mcaquests.anchor.home");
        Component name = entity == null ? Component.translatable("mcaquests.anchor.villager")
                : McaCompat.getVillagerDisplayName(entity);
        if (!(entity instanceof LivingEntity resident) || !entity.isAlive())
            return new ResidentSite(null, name, Status.UNLOADED, "none", null, "", label);
        UUID owner = entity.getUUID();
        String source = work ? "JOB_SITE" : "HOME";
        if (!McaCompat.isMcaVillager(entity))
            return new ResidentSite(owner, name, Status.UNSUPPORTED, source, null, "", label);
        try {
            GlobalPos pos = resident.getBrain().getMemory(work ? MemoryModuleType.JOB_SITE : MemoryModuleType.HOME)
                    .orElse(null);
            GlobalPos home = work ? null : McaHandles.homePos(entity);
            BlockPos projected = work ? McaHandles.workplace(entity) : null;
            if (pos == null && home != null) {
                pos = home;
                source = "MCA_HOME";
            }
            if ((projected != null && !BlockPos.ZERO.equals(projected)
                    && (pos == null || !projected.equals(pos.pos()))) || (home != null && !home.equals(pos)))
                return new ResidentSite(owner, name, Status.CONFLICT, source, null, "", label);
            if (pos == null) return new ResidentSite(owner, name, Status.UNASSIGNED, source, null, "", label);
            FrozenLocation location = FrozenLocation.live(pos.pos(), pos.dimension().location(),
                    OptionalInt.empty(), FrozenLocation.Provenance.ENTITY);
            if (work && entity instanceof net.minecraft.world.entity.npc.Villager villager) {
                ServerLevel world = entity.getServer().getLevel(pos.dimension());
                if (world != null && world.hasChunkAt(pos.pos()) && PoiTypes.forState(world.getBlockState(pos.pos()))
                        .filter(villager.getVillagerData().getProfession().heldJobSite()).isEmpty()) {
                    return new ResidentSite(owner, name, Status.STALE, source, location, "", label);
                }
            }
            return verify(entity.getServer(), owner, name, location, source, "", label, work, false);
        } catch (RuntimeException | LinkageError failure) {
            return new ResidentSite(owner, name, Status.UNREADABLE, source, null, "", label);
        }
    }

    private static ResidentSite verify(MinecraftServer server, UUID owner, Component name, FrozenLocation site,
                                       String source, String prior, Component label, boolean work, boolean cached) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, site.dimension()));
        Status status = cached ? Status.LAST_KNOWN : Status.ASSIGNED;
        if (level == null) return new ResidentSite(owner, name, Status.UNREADABLE, source, site, prior, label);
        if (!level.hasChunkAt(site.pos())) return new ResidentSite(owner, name, status, source, site, prior, label);
        var state = level.getBlockState(site.pos());
        String block = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        boolean valid = PoiTypes.forState(state).filter(p -> work
                ? !p.is(PoiTypes.HOME) && !p.is(PoiTypes.MEETING) : p.is(PoiTypes.HOME)).isPresent();
        if (!valid || (!prior.isEmpty() && !prior.equals(block)))
            return new ResidentSite(owner, name, Status.STALE, source, site, prior, label);
        return new ResidentSite(owner, name, status, source, site, block, state.getBlock().getName());
    }

    public static ResidentSite resolve(LocationAnchor anchor, ServerPlayer player, ActiveQuest active,
                                       @Nullable UUID locked, boolean update) {
        boolean work = anchor.type() == LocationAnchor.Type.WORKSTATION;
        VillagerTarget target = anchor.villager().orElse(VillagerTarget.SELF);
        String key = anchor.type().name() + "/" + target.mode().name() + "/"
                + target.profession().map(Object::toString).orElse("") + "/" + target.effectiveRelation()
                + "/" + target.uuid().map(Object::toString).orElse("") + "/" + target.effectiveRequire()
                + "/" + target.role().map(Object::toString).orElse("");
        CompoundTag saved = active.residentSites().getCompound(key);
        UUID owner = saved.hasUUID("owner") ? saved.getUUID("owner") : locked;
        if (owner == null && target.mode() == VillagerTarget.Mode.SELF) owner = active.villagerUuid();
        MinecraftServer server = player.serverLevel().getServer();
        ServerLevel accepted = server.getLevel(ResourceKey.create(Registries.DIMENSION, active.dimension()));
        Entity resident = null;
        if (owner != null) {
            for (ServerLevel level : server.getAllLevels()) {
                resident = level.getEntity(owner);
                if (resident != null) break;
            }
        } else if (accepted != null) {
            resident = target.resolve(player, active, accepted).orElse(null);
        }
        ResidentSite result = read(resident, work);
        if (resident != null && !resident.isAlive() && update) saved.remove("site");
        if (resident == null) {
            Component name = saved.contains("name") ? Component.literal(saved.getString("name"))
                    : active.villagerUuid().equals(owner) ? active.villagerName() : target.describe();
            FrozenLocation last = FrozenLocation.load(saved.getCompound("site"));
            if (last == null || owner == null)
                return new ResidentSite(owner, name, Status.UNLOADED, "none", null, "", result.label);
            result = verify(server, owner, name, last, saved.getString("source"), saved.getString("block"),
                    result.label, work, true);
        }
        if (result.status == Status.ASSIGNED && result.block.isEmpty()
                && result.site.equals(FrozenLocation.load(saved.getCompound("site")))) {
            String block = saved.getString("block");
            var id = net.minecraft.resources.ResourceLocation.tryParse(block);
            if (id != null && !block.isEmpty()) result = new ResidentSite(result.owner, result.name, result.status,
                    result.source, result.site, block, BuiltInRegistries.BLOCK.getOptional(id)
                            .map(net.minecraft.world.level.block.Block::getName).orElse(Component.literal(block)));
        }
        if (update && result.owner != null) {
            saved.putUUID("owner", result.owner);
            saved.putString("status", result.status.name());
            saved.putString("name", result.name.getString());
            if (result.status == Status.ASSIGNED) {
                if (!result.site.equals(FrozenLocation.load(saved.getCompound("site"))) || !result.block.isEmpty())
                    saved.putString("block", result.block);
                saved.put("site", result.site.save());
                saved.putString("source", result.source);
            } else if (result.status == Status.LAST_KNOWN) {
                if (!result.block.isEmpty()) saved.putString("block", result.block);
            } else {
                saved.remove("site");
            }
            active.residentSites().put(key, saved);
        }
        return result;
    }
}
