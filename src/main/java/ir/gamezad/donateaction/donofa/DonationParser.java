package ir.gamezad.donateaction.donofa;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.util.Optional;

/**
 * Parses Laravel Reverb / Pusher WebSocket frames from Donofa into structured DonationEvents.
 */
public final class DonationParser {

    private DonationParser() {
    }

    public static Optional<DonationEvent> parseFrame(String rawFrame) {
        if (rawFrame == null || rawFrame.isBlank()) {
            return Optional.empty();
        }

        JsonObject envelope;
        try {
            JsonElement parsed = JsonParser.parseString(rawFrame);
            if (!parsed.isJsonObject()) {
                return Optional.empty();
            }
            envelope = parsed.getAsJsonObject();
        } catch (JsonSyntaxException e) {
            return Optional.empty();
        }

        String eventName = getString(envelope, "event");
        if (eventName == null || !isDonateCreatedEvent(eventName)) {
            return Optional.empty();
        }

        JsonElement dataElem = envelope.get("data");
        if (dataElem == null || dataElem.isJsonNull()) {
            return Optional.empty();
        }

        JsonObject payload;
        if (dataElem.isJsonObject()) {
            payload = dataElem.getAsJsonObject();
        } else if (dataElem.isJsonPrimitive() && dataElem.getAsJsonPrimitive().isString()) {
            try {
                JsonElement inner = JsonParser.parseString(dataElem.getAsString());
                if (!inner.isJsonObject()) {
                    return Optional.empty();
                }
                payload = inner.getAsJsonObject();
            } catch (JsonSyntaxException e) {
                return Optional.empty();
            }
        } else {
            return Optional.empty();
        }

        return Optional.of(fromPayload(payload));
    }

    static boolean isDonateCreatedEvent(String eventName) {
        String normalized = eventName.trim();
        return normalized.equals("donate.created") || normalized.equals(".donate.created");
    }

    private static DonationEvent fromPayload(JsonObject payload) {
        String id = getString(payload, "id");
        double amount = getDouble(payload, "amount");
        String currency = getString(payload, "currency");
        if (currency == null || currency.isBlank()) {
            currency = getString(payload, "type");
        }
        String name = getString(payload, "name");
        String message = getString(payload, "message");
        if (message == null || message.isBlank()) {
            message = getString(payload, "description");
        }
        String status = getString(payload, "status");

        return new DonationEvent(id, amount, currency, name, message, status, false);
    }

    public static String extractEventName(String rawFrame) {
        if (rawFrame == null || rawFrame.isBlank()) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(rawFrame);
            if (!parsed.isJsonObject()) {
                return null;
            }
            return getString(parsed.getAsJsonObject(), "event");
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    private static String getString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonPrimitive()) {
            return el.getAsString();
        }
        return null;
    }

    private static double getDouble(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return 0.0;
        }
        try {
            return el.getAsDouble();
        } catch (NumberFormatException | UnsupportedOperationException e) {
            return 0.0;
        }
    }
}
