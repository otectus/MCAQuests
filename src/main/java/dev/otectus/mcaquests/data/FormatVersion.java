package dev.otectus.mcaquests.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.Optional;

/**
 * The {@code format_version} / {@code schema_version} marker every quest, project, and situation file
 * may carry (1.7.0, extended in 2.0.0).
 *
 * <p>Files absent of either key or carrying {@code 1..2} parse normally; newer versions are refused
 * explicitly so incompatible datapacks are never silently misread.
 */
public final class FormatVersion {

    /** The newest format this build reads. */
    public static final int SUPPORTED = 2;

    private FormatVersion() {
    }

    /** Why this build will not read the file, or empty when it will. */
    public static Optional<String> refusal(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            return Optional.empty();
        }
        JsonObject obj = json.getAsJsonObject();
        Optional<String> fmtRefusal = checkKey(obj, "format_version");
        if (fmtRefusal.isPresent()) {
            return fmtRefusal;
        }
        return checkKey(obj, "schema_version");
    }

    private static Optional<String> checkKey(JsonObject obj, String key) {
        if (!obj.has(key)) {
            return Optional.empty();
        }
        JsonElement value = obj.get(key);
        if (!(value instanceof JsonPrimitive primitive) || !primitive.isNumber()
                || primitive.getAsDouble() != Math.rint(primitive.getAsDouble())) {
            return Optional.of(key + " must be a whole number, not " + value);
        }
        long version = primitive.getAsLong();
        if (version < 1) {
            return Optional.of(key + " " + version + " is not a format (the first is 1)");
        }
        if (version > SUPPORTED) {
            return Optional.of("this file is written for a newer MCA: Quests (" + key + " " + version
                    + "); this build reads up to version " + SUPPORTED + ". Update MCA: Quests to load it.");
        }
        return Optional.empty();
    }
}
