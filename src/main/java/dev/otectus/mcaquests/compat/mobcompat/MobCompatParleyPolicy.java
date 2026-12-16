package dev.otectus.mcaquests.compat.mobcompat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure parley, bargain, truce, and attack-shatter policy for natively hostile {@code mcamobcompat}
 * factions (Illagers and Witches).
 *
 * <p>Kept independent of Minecraft world state so unit tests can exercise every signal, bribe truce,
 * raid override, and attack-shatter state transition directly.
 */
public final class MobCompatParleyPolicy {

    /** Narrative knowledge flag granting permanent diplomatic access to Illager quests. */
    public static final String ILLAGER_PACT_FLAG = "mcaquests:illager_pact";

    /** Narrative knowledge flag granting permanent coven accord with Witches. */
    public static final String WITCH_ACCORD_FLAG = "mcaquests:witch_accord";

    /** Loose emeralds required when sneaking to buy an Illager parley truce. */
    public static final int ILLAGER_EMERALD_BRIBE_COUNT = 4;

    /** Minimum ticks between repeated sneak hint messages per player and faction. */
    public static final long HINT_THROTTLE_TICKS = 100L;

    public enum Faction {
        ILLAGER,
        WITCH
    }

    /** Inputs deciding whether a non-raiding Pillager/Illager accepts an Illager Parley. */
    public record IllagerSignals(
            boolean inActiveRaid,
            boolean shattered,
            boolean hasOminousBanner,
            boolean hasBadOmen,
            boolean crimeOutlawOrWanted,
            boolean hasActiveIllagerQuest,
            boolean hasIllagerPact,
            boolean hasActiveBribeTruce) {
    }

    /** Inputs deciding whether a non-raiding Witch accepts a Witch's Bargain. */
    public record WitchSignals(
            boolean inActiveRaid,
            boolean shattered,
            boolean holdingAlchemicalOffering,
            boolean accompaniedByTamedCat,
            boolean hasActiveWitchQuest,
            boolean hasWitchAccord,
            boolean hasActiveBribeTruce) {
    }

    private MobCompatParleyPolicy() {
    }

    public static boolean canParley(IllagerSignals signals) {
        if (signals.inActiveRaid() || signals.shattered()) {
            return false;
        }
        return signals.hasOminousBanner()
                || signals.hasBadOmen()
                || signals.crimeOutlawOrWanted()
                || signals.hasActiveIllagerQuest()
                || signals.hasIllagerPact()
                || signals.hasActiveBribeTruce();
    }

    public static boolean canBargain(WitchSignals signals) {
        if (signals.inActiveRaid() || signals.shattered()) {
            return false;
        }
        return signals.holdingAlchemicalOffering()
                || signals.accompaniedByTamedCat()
                || signals.hasActiveWitchQuest()
                || signals.hasWitchAccord()
                || signals.hasActiveBribeTruce();
    }

    /**
     * Thread-safe per-(player, faction) tracker for temporary bribe truces, attack-shatter
     * cooldowns, and throttled sneak hints.
     */
    public static final class TruceTracker {

        private record Key(UUID playerId, Faction faction) {
        }

        private final Map<Key, Long> truceUntil = new ConcurrentHashMap<>();
        private final Map<Key, Long> shatteredUntil = new ConcurrentHashMap<>();
        private final Map<Key, Long> lastHintTick = new ConcurrentHashMap<>();

        /**
         * Grants a temporary bribe truce unless this faction is currently shattered from a recent
         * attack by {@code playerId}. Returns {@code true} if granted, {@code false} if refused.
         */
        public boolean grantTruce(UUID playerId, Faction faction, long now, int durationTicks) {
            if (isShattered(playerId, faction, now)) {
                return false;
            }
            truceUntil.put(new Key(playerId, faction), now + Math.max(1L, durationTicks));
            return true;
        }

        /** Shatters any active truce and bars parley/bargain until {@code now + durationTicks}. */
        public void shatter(UUID playerId, Faction faction, long now, int durationTicks) {
            Key key = new Key(playerId, faction);
            truceUntil.remove(key);
            shatteredUntil.put(key, now + Math.max(1L, durationTicks));
        }

        public boolean isTruceActive(UUID playerId, Faction faction, long now) {
            Key key = new Key(playerId, faction);
            Long expiry = truceUntil.get(key);
            if (expiry == null) {
                return false;
            }
            if (expiry <= now) {
                truceUntil.remove(key, expiry);
                return false;
            }
            return true;
        }

        public boolean isShattered(UUID playerId, Faction faction, long now) {
            Key key = new Key(playerId, faction);
            Long expiry = shatteredUntil.get(key);
            if (expiry == null) {
                return false;
            }
            if (expiry <= now) {
                shatteredUntil.remove(key, expiry);
                return false;
            }
            return true;
        }

        public boolean shouldSendHint(UUID playerId, Faction faction, long now, long cooldownTicks) {
            Key key = new Key(playerId, faction);
            Long prev = lastHintTick.get(key);
            if (prev == null || now - prev >= Math.max(0L, cooldownTicks)) {
                lastHintTick.put(key, now);
                return true;
            }
            return false;
        }

        public void clear() {
            truceUntil.clear();
            shatteredUntil.clear();
            lastHintTick.clear();
        }
    }
}
