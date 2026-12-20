package dev.otectus.mcaquests.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;

/**
 * Versioned inspection and recovery classification for serialized {@link PlayerQuestData} roots.
 *
 * <p>Recognizes absent {@code schema_version} as v1, explicit v1/v2/v3 as supported schemas, and
 * quarantines future or structurally malformed roots so they can be preserved read-only without
 * silently normalizing or losing newer data.
 */
public final class QuestStateMigration {

    public static final int SUPPORTED_MIN_VERSION = 1;
    public static final int LEGACY_V1 = 1;
    public static final int LEGACY_V2 = 2;
    public static final int CURRENT_SCHEMA_VERSION = 3;

    public enum RootStatus {
        VALID_V1,
        VALID_V2,
        VALID_V3,
        FUTURE_SCHEMA,
        INVALID_SCHEMA,
        MALFORMED_ROOT;

        public boolean isSupported() {
            return this == VALID_V1 || this == VALID_V2 || this == VALID_V3;
        }
    }

    public record Inspection(RootStatus status, int rawVersion, String diagnostic) {
        public boolean isSupported() {
            return status.isSupported();
        }
    }

    private QuestStateMigration() {
    }

    /** Inspects the top-level player NBT root before decoding into scratch state. */
    public static Inspection inspectRoot(@Nullable CompoundTag tag) {
        if (tag == null) {
            return new Inspection(RootStatus.MALFORMED_ROOT, 0, "null_root");
        }
        int version = LEGACY_V1;
        if (tag.contains("schema_version")) {
            if (!tag.contains("schema_version", Tag.TAG_INT)) {
                return new Inspection(RootStatus.INVALID_SCHEMA, -1, "schema_version_not_int");
            }
            version = tag.getInt("schema_version");
            if (version < SUPPORTED_MIN_VERSION) {
                return new Inspection(RootStatus.INVALID_SCHEMA, version, "schema_version_below_min:" + version);
            }
            if (version > CURRENT_SCHEMA_VERSION) {
                return new Inspection(RootStatus.FUTURE_SCHEMA, version, "future_schema_version:" + version);
            }
        }
        String structuralError = validateStructuralTypes(tag);
        if (structuralError != null) {
            return new Inspection(RootStatus.MALFORMED_ROOT, version, structuralError);
        }
        RootStatus status = switch (version) {
            case LEGACY_V1 -> RootStatus.VALID_V1;
            case LEGACY_V2 -> RootStatus.VALID_V2;
            default -> RootStatus.VALID_V3;
        };
        return new Inspection(status, version, "");
    }

    @Nullable
    private static String validateStructuralTypes(CompoundTag tag) {
        if (hasWrongType(tag, "active", Tag.TAG_LIST)) return "malformed_field:active";
        if (hasWrongType(tag, "history", Tag.TAG_COMPOUND)) return "malformed_field:history";
        if (hasWrongType(tag, "titles", Tag.TAG_COMPOUND)) return "malformed_field:titles";
        if (hasWrongType(tag, "stats", Tag.TAG_COMPOUND)) return "malformed_field:stats";
        if (hasWrongType(tag, "offers", Tag.TAG_COMPOUND)) return "malformed_field:offers";
        if (hasWrongType(tag, "pending_items", Tag.TAG_COMPOUND)) return "malformed_field:pending_items";
        if (hasWrongType(tag, "completion_receipts", Tag.TAG_COMPOUND)) return "malformed_field:completion_receipts";
        if (hasWrongType(tag, "external_contracts", Tag.TAG_COMPOUND)) return "malformed_field:external_contracts";
        if (hasWrongType(tag, "held_rewards", Tag.TAG_LIST)) return "malformed_field:held_rewards";
        if (hasWrongType(tag, "guidance", Tag.TAG_COMPOUND)) return "malformed_field:guidance";
        if (hasWrongType(tag, "known_places", Tag.TAG_COMPOUND)) return "malformed_field:known_places";
        if (hasWrongType(tag, "grant_rows", Tag.TAG_LIST)) return "malformed_field:grant_rows";
        if (hasWrongType(tag, "consequence_receipts", Tag.TAG_LIST)) return "malformed_field:consequence_receipts";
        return null;
    }

    private static boolean hasWrongType(CompoundTag tag, String key, int expectedTagType) {
        return tag.contains(key) && !tag.contains(key, expectedTagType);
    }
}
