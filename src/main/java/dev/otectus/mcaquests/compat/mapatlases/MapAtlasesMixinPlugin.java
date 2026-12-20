package dev.otectus.mcaquests.compat.mapatlases;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;
import java.util.*;

/** Optional client hook preflight inspects bytes without initializing an atlas class. */
public final class MapAtlasesMixinPlugin implements IMixinConfigPlugin {
    private static final String DISPLAY_V7_MIXIN = "AtlasDisplayV7Mixin";

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) { }
    @Override public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        boolean hand = AtlasHookManifest.HAND_TARGET.equals(target);
        if (FMLEnvironment.dist != Dist.CLIENT || (!hand && !AtlasHookManifest.TARGET.equals(target))) return false;
        try {
            var file = LoadingModList.get().getModFileById("map_atlases");
            if (file == null) return false;
            String ver = file.getMods().stream()
                    .filter(m -> m.getModId().equals("map_atlases"))
                    .map(m -> m.getVersion().toString())
                    .findFirst().orElse("");
            AtlasHookState.loadedVersion(ver);
            boolean version = AtlasHookManifest.isSupportedVersion(ver);
            if (!version) {
                AtlasHookState.failedDescriptor("unsupported atlas version " + ver);
                fail(hand, "unsupported atlas version (" + ver + ")");
                return false;
            }
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(target);
            if (hand) {
                List<String> errors = AtlasHookManifest.inspectHand(node);
                if (!errors.isEmpty()) {
                    String joined = String.join(", ", errors);
                    AtlasHookState.failedDescriptor(joined);
                    fail(true, joined);
                    return false;
                }
                return true;
            }
            boolean v7Mixin = isV7DisplayMixin(mixin);
            List<String> v7Errors = AtlasHookManifest.inspectV7(node);
            List<String> legacyErrors = AtlasHookManifest.inspect(node);
            if (v7Mixin) {
                if (v7Errors.isEmpty()) {
                    AtlasHookState.detectedBranch("v7");
                    AtlasHookState.preflightPassed();
                    return true;
                }
                // Silently skip the v7 mixin when the installed jar matches the 6.7.3 contract.
                if (legacyErrors.isEmpty()) return false;
                String joined = String.join(", ", v7Errors);
                AtlasHookState.failedDescriptor(joined);
                fail(false, joined);
                return false;
            }
            if (legacyErrors.isEmpty()) {
                AtlasHookState.detectedBranch("legacy");
                AtlasHookState.preflightPassed();
                return true;
            }
            // Silently skip the 6.7.3 mixin when the installed jar matches the 7.0.1 contract.
            if (v7Errors.isEmpty()) return false;
            String joined = String.join(", ", legacyErrors);
            AtlasHookState.failedDescriptor(joined);
            fail(false, joined);
            return false;
        } catch (Exception | LinkageError error) {
            fail(hand, "atlas preflight: " + error.getClass().getSimpleName()); return false;
        }
    }
    @Override public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) {
        if (AtlasHookManifest.HAND_TARGET.equals(name)) {
            if (AtlasHookManifest.handHandlerInstalled(node)) AtlasHookState.handAppliedSuccessfully();
            else AtlasHookState.handFailed("held atlas handler missing after transformation");
            return;
        }
        boolean installed = isV7DisplayMixin(mixin)
                ? AtlasHookManifest.handlersInstalledV7(node)
                : AtlasHookManifest.handlersInstalled(node);
        if (installed) AtlasHookState.appliedSuccessfully();
        else AtlasHookState.failed("atlas handlers missing after transformation");
    }
    private static boolean isV7DisplayMixin(String mixin) {
        return mixin != null && (mixin.endsWith("." + DISPLAY_V7_MIXIN) || mixin.equals(DISPLAY_V7_MIXIN));
    }
    private static void fail(boolean hand, String reason) {
        if (hand) AtlasHookState.handFailed(reason); else AtlasHookState.failed(reason);
    }
}
