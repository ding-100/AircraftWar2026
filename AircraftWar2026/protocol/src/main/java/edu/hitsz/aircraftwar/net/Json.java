package edu.hitsz.aircraftwar.net;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

public final class Json {
    private static final Gson GSON = new Gson();

    private Json() {
    }

    public static String encode(Object value) {
        return GSON.toJson(value);
    }

    public static <T> T decode(String text, Class<T> type) {
        try {
            T value = GSON.fromJson(text, type);
            if (value != null) {
                return value;
            }
        } catch (JsonParseException exception) {
            throw new IllegalArgumentException("Invalid JSON", exception);
        }
        throw new IllegalArgumentException("Missing JSON value");
    }
}
