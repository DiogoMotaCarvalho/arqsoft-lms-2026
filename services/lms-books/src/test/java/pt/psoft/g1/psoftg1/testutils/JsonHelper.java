package pt.psoft.g1.psoftg1.testutils;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Based on https://github.com/Yoh0xFF/java-spring-security-example */
public class JsonHelper {

    public static <T> String toJson(final ObjectMapper objectMapper, final T object)
            throws JacksonException {
        return objectMapper.writeValueAsString(object);
    }

    public static <T> T fromJson(
            final ObjectMapper objectMapper, final String payload, final Class<T> clazz)
            throws JacksonException {
        return objectMapper.readValue(payload, clazz);
    }

    public static <T> T fromJson(
            final ObjectMapper objectMapper, final String payload, final TypeReference<T> clazz)
            throws JacksonException {
        return objectMapper.readValue(payload, clazz);
    }
}
