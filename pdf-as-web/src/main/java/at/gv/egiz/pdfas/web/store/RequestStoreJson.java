package at.gv.egiz.pdfas.web.store;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** JSON snapshots with explicit target types and no polymorphic class metadata. */
public final class RequestStoreJson {
    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    private RequestStoreJson() { }

    public static byte[] serialize(Object value) {
        return MAPPER.writeValueAsBytes(value);
    }

    public static <T> T deserialize(byte[] json, Class<T> type) {
        return MAPPER.readValue(json, type);
    }
}
