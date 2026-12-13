package dev.otectus.mcaquests.mixin;

import dev.otectus.mcaquests.event.VillagerProfessionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * Observes live server-side villager profession transitions through vanilla's
 * {@link Villager#setVillagerData(VillagerData)}, which MCA's {@code VillagerEntityMCA} delegates to
 * via {@code super.setVillagerData(data)}. References only vanilla types so no MCA package appears in
 * the constant pool.
 */
@Mixin(Villager.class)
public abstract class VillagerProfessionMixin {

    @Unique
    @Nullable
    private VillagerProfession mcaquests$previousProfession;

    @Inject(method = "setVillagerData", at = @At("HEAD"))
    private void mcaquests$capturePreviousProfession(VillagerData data, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        this.mcaquests$previousProfession = self.level().isClientSide()
                ? null
                : self.getVillagerData().getProfession();
    }

    @Inject(method = "setVillagerData", at = @At("TAIL"))
    private void mcaquests$onVillagerDataChanged(VillagerData data, CallbackInfo ci) {
        VillagerProfession previous = this.mcaquests$previousProfession;
        this.mcaquests$previousProfession = null;
        Villager self = (Villager) (Object) this;
        if (previous == null || !(self.level() instanceof ServerLevel level)) {
            return;
        }
        VillagerProfession current = self.getVillagerData().getProfession();
        if (previous != current && level.getEntity(self.getUUID()) == self) {
            VillagerProfessionEvents.onVillagerProfessionChanged(level, self, previous, current);
        }
    }
}
