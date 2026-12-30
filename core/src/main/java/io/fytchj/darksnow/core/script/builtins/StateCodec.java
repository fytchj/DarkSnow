package io.fytchj.darksnow.core.script.builtins;

import io.fytchj.darksnow.core.script.runtime.Values;
import java.util.Locale;
import org.bukkit.NamespacedKey;

/**
 * Type-tagged encoding for script state stored in persistent data.
 */
final class StateCodec {

    private static final String NAMESPACE = "darksnow";

    private StateCodec() {
    }

    static NamespacedKey key(String scriptName, String key) {
        String scriptHash = Integer.toHexString(scriptName == null ? 0 : scriptName.hashCode());
        return new NamespacedKey(NAMESPACE, "st_" + scriptHash + "_" + sanitize(key));
    }

    static NamespacedKey expiryKey(String scriptName, String key) {
        String scriptHash = Integer.toHexString(scriptName == null ? 0 : scriptName.hashCode());
        return new NamespacedKey(NAMESPACE, "sx_" + scriptHash + "_" + sanitize(key));
    }

    static String encode(Object value) {
        if (value == null) {
            return "s:";
        }
        if (value instanceof Boolean bool) {
            return "b:" + bool;
        }
        if (value instanceof Number number) {
            return "n:" + number.doubleValue();
        }
        return "s:" + Values.toDisplayString(value);
    }

    static Object decode(String stored) {
        if (stored.startsWith("b:")) {
            return Boolean.parseBoolean(stored.substring(2));
        }
        if (stored.startsWith("n:")) {
            try {
                return Double.parseDouble(stored.substring(2));
            } catch (NumberFormatException exception) {
                return 0.0;
            }
        }
        if (stored.startsWith("s:")) {
            return stored.substring(2);
        }
        return stored;
    }

    static String sanitize(String raw) {
        String value = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length() && builder.length() < 64; i++) {
            char c = value.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
                builder.append(c);
            } else {
                builder.append('_');
            }
        }
        return builder.length() == 0 ? "key" : builder.toString();
    }
}
