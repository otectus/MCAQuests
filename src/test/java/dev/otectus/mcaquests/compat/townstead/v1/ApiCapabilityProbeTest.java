package dev.otectus.mcaquests.compat.townstead.v1;

import com.aetherianartificer.townstead.api.v1.model.NeedLevel;
import com.aetherianartificer.townstead.api.v1.model.NeedsSnapshot;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.compat.TownsteadSettingsView;
import dev.otectus.mcaquests.compat.TownsteadStatus;
import dev.otectus.mcaquests.support.TestBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capability health on the typed bridge (1.8.2): a capability binds only when the members it stands on are
 * present in the installed API, a permissive default is not evidence, and a missing or drifted member takes
 * down exactly its own capabilities.
 */
class ApiCapabilityProbeTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void tearDown() {
        ApiTownsteadBridge.resetDriftForTest();
    }

    @Test
    @DisplayName("an API that implements every facade binds every capability, with nothing missing")
    void fullApiBindsEverything() {
        ApiTownsteadBridge bridge = new ApiTownsteadBridge(new FakeTownsteadApi());
        assertEquals(EnumSet.allOf(TownsteadCapability.class), bridge.capabilities());
        assertEquals(TownsteadStatus.FULL, bridge.status());
        assertTrue(bridge.unresolvedMembers().isEmpty(), bridge.unresolvedMembers().toString());
    }

    @Test
    @DisplayName("a settings API that is only the permissive default is not bound, and nothing else is lost")
    void defaultSettingsAreNotEvidence() {
        FakeTownsteadApi api = new FakeTownsteadApi();
        api.settingsImplemented = false;
        ApiTownsteadBridge bridge = new ApiTownsteadBridge(api);
        assertFalse(bridge.has(TownsteadCapability.READ_SETTINGS));
        assertEquals(TownsteadStatus.PARTIAL, bridge.status());
        assertTrue(bridge.unresolvedMembers().contains("settings (absent)"), bridge.unresolvedMembers().toString());
        assertTrue(bridge.has(TownsteadCapability.READ_CAREERS));
        assertTrue(bridge.has(TownsteadCapability.READ_VILLAGER));
        assertTrue(bridge.settings(null).isEmpty(), "an unbound settings capability is never read");
    }

    @Test
    @DisplayName("each member names exactly the capabilities that stand on it")
    void dependents() {
        assertEquals(Set.of(TownsteadCapability.READ_VILLAGER, TownsteadCapability.READ_NEEDS,
                        TownsteadCapability.READ_SCHEDULE, TownsteadCapability.READ_PROFESSION),
                ApiCapabilityProbe.dependents("villagers.snapshot"));
        assertEquals(Set.of(TownsteadCapability.READ_STOCK), ApiCapabilityProbe.dependents("work.countItem"));
        assertEquals(Set.of(), ApiCapabilityProbe.dependents("villagers.record"),
                "the resident register enriches; losing it costs no capability");
        assertEquals(Set.of(), ApiCapabilityProbe.dependents("an.unknown.member"));
    }

    @Test
    @DisplayName("every capability is stood on by at least one member, so none can bind by default")
    void everyCapabilityHasMembers() {
        EnumSet<TownsteadCapability> listed = EnumSet.noneOf(TownsteadCapability.class);
        ApiCapabilityProbe.members().forEach(member -> listed.addAll(member.capabilities()));
        assertEquals(EnumSet.allOf(TownsteadCapability.class), listed);
    }

    @Test
    @DisplayName("world settings come back as the switched-off systems and the per-need switches")
    void settingsRead() {
        FakeTownsteadApi api = new FakeTownsteadApi();
        api.settings.off.add("careers");
        api.settings.flags.put("needs.hunger.enableVillagerHunger", true);
        api.settings.flags.put("needs.thirst.enableVillagerThirst", false);
        TownsteadSettingsView view = new ApiTownsteadBridge(api).settings(null).orElseThrow();
        assertEquals(Set.of("careers"), view.disabled());
        assertFalse(view.systemEnabled("careers"));
        assertTrue(view.systemEnabled("work"));
        assertTrue(view.systemEnabled("a_system_nobody_has_heard_of"), "unknown ids read as on, as Townstead's do");
        assertFalse(view.needEnabled("townstead:thirst"));
        assertTrue(view.needEnabled("townstead:hunger"));
        assertTrue(view.needEnabled("townstead:temperature"), "a need with no reported switch reads as on");
        assertTrue(view.known());
    }

    @Test
    @DisplayName("a missing body temperature is unavailable, never extreme cold, and short need names resolve")
    void temperatureSentinel() {
        NeedLevel off = new NeedLevel(NeedsSnapshot.TEMPERATURE, 370, 0, 600, 370, "comfortable", false, false);
        NeedsSnapshot missing = new NeedsSnapshot(80, 0f, 0f, 10, 0, 0f, 14, false, true, Integer.MIN_VALUE, 0,
                Map.of(NeedsSnapshot.TEMPERATURE, off));
        TownsteadNeedsView view = ApiTownsteadBridge.needsView(missing);
        assertNull(view.bodyTemperatureTenths(), "the sentinel never reaches a path");
        assertNull(view.temperature());
        assertTrue(view.bodyTemperature().isEmpty());
        assertFalse(view.level("temperature").orElseThrow().enabled());

        NeedLevel cold = new NeedLevel(NeedsSnapshot.TEMPERATURE, 350, 0, 600, 370, "chilly", false, true);
        NeedsSnapshot chilly = new NeedsSnapshot(80, 0f, 0f, 10, 0, 0f, 14, false, true, 350, 120,
                Map.of(NeedsSnapshot.TEMPERATURE, cold));
        TownsteadNeedsView reading = ApiTownsteadBridge.needsView(chilly);
        assertEquals(35.0D, reading.temperature());
        assertEquals("chilly", reading.levels().get("temperature").band(), "short names alias the full ids");
        assertEquals("chilly", reading.levels().get("townstead:temperature").band());
    }

    @Test
    @DisplayName("a drifted 0.8 member takes down its own capability and leaves the legacy ones bound")
    void driftOnANewMember() {
        ApiTownsteadBridge bridge = new ApiTownsteadBridge(new FakeTownsteadApi());
        ApiTownsteadBridge.reportDrift("work.countItem", new NoSuchMethodError("WorkApi.countItem"));
        assertFalse(bridge.has(TownsteadCapability.READ_STOCK));
        assertTrue(bridge.has(TownsteadCapability.READ_WORK), "orders do not stand on the stock count");
        assertTrue(bridge.has(TownsteadCapability.READ_VILLAGER));
        assertEquals(TownsteadStatus.PARTIAL, bridge.status());
    }
}
