package at.gv.egiz.pdfas.web.session;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.session.MapSession;
import lombok.NonNull;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.ws.PDFASSignParameters.Connector;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter.SignatureVerificationLevel;
import at.gv.egiz.pdfas.lib.impl.json.X509CertificateModule;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper.PDF_RESPONSE_MODES;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.sl20.utils.SL20Constants;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/** Attribute names define their types; stored JSON can never select a Java class. */
public final class SessionJson {
    private static final @NonNull JsonMapper MAPPER = JsonMapper.builder()
        .addModule(new X509CertificateModule())
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .withCoercionConfig(LogicalType.Textual, coercion -> coercion
            .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
        .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    // maps each permitted session key to its java type; used for type-safe decoding
    private static final @NonNull Map<String, Class<?>> TYPES = Map.ofEntries(
        Map.entry("PDF_PROCESSING_REQUEST", PdfasSignRequest.class),
        Map.entry("PDF_SIGNING_RESULT", PdfasSignResponse.class),
        Map.entry("PDF_STATISTICS", StatisticEvent.class),
        Map.entry("PDF_SL_INTERACTIVE", Connector.class),
        Map.entry("PDF_LOCALE", Locale.class),
        Map.entry("PDF_ERR_DATA", ErrorData.class),
        Map.entry("PDF_RESPONSE_MODE", PDF_RESPONSE_MODES.class),
        Map.entry("PDF_VER_LEVEL", SignatureVerificationLevel.class),
        Map.entry("VERIFICATION_RESULT", VerificationResult.class),
        Map.entry("PDF_STATUS", String.class),
        Map.entry("PDF_ERR_MESSAGE", String.class),
        Map.entry("PDF_ERR_URL", String.class),
        Map.entry("PDF_FILE_NAME", String.class),
        Map.entry("PDF_INVOKE_URL", String.class),
        Map.entry("PDF_INVOKE_TARGET", String.class),
        Map.entry("SIGNATURE_DATA_HASH", String.class),
        Map.entry("QR_CONT", String.class),
        Map.entry("PDF_SESSION_" + SL20Constants.SL20_REQID, String.class));

    private SessionJson() { }

    private record Snapshot(@NonNull String id, @NonNull Instant creationTime, @NonNull Instant lastAccessedTime,
                            @NonNull Duration maxInactiveInterval, @NonNull Map<String, JsonNode> attributes) { }

    public static byte @NonNull[] serialize(@NonNull MapSession session) {
        Map<String, JsonNode> attributes = new LinkedHashMap<>();
        for (String name : session.getAttributeNames()) {
            Object value = session.getAttribute(name);
            if (!type(name).isInstance(value)) {
                throw new IllegalArgumentException("Invalid session attribute type: " + name);
            }
            attributes.put(name, MAPPER.valueToTree(value));
        }
        return MAPPER.writeValueAsBytes(new Snapshot(session.getId(), session.getCreationTime(),
            session.getLastAccessedTime(), session.getMaxInactiveInterval(), attributes));
    }

    public static @NonNull MapSession deserialize(byte @NonNull[] json) {
        Snapshot snapshot = MAPPER.readValue(json, Snapshot.class);
        MapSession session = new MapSession(snapshot.id());
        session.setCreationTime(snapshot.creationTime());
        session.setLastAccessedTime(snapshot.lastAccessedTime());
        session.setMaxInactiveInterval(snapshot.maxInactiveInterval());
        snapshot.attributes().forEach((name, value) ->
            session.setAttribute(name, MAPPER.treeToValue(value, type(name))));
        return session;
    }

    private static @NonNull Class<?> type(@NonNull String name) {
        Class<?> type = TYPES.get(name);
        if (type == null) {
            throw new IllegalArgumentException("Unknown session attribute: " + name);
        }
        return type;
    }
}
