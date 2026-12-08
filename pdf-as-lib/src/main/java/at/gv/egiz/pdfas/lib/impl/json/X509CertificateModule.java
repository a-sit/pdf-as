package at.gv.egiz.pdfas.lib.impl.json;

import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdScalarSerializer;

/** Serializes X.509 certificates as Base64 DER and restores them as IAIK certificates. */
public class X509CertificateModule extends SimpleModule {
    public X509CertificateModule() {
        addSerializer(X509Certificate.class, new Serializer());
        var deserializer = new Deserializer();
        addDeserializer(X509Certificate.class, deserializer);
        addDeserializer(iaik.x509.X509Certificate.class, deserializer);
    }

    private static class Serializer extends StdScalarSerializer<X509Certificate> {
        private Serializer() {
            super(X509Certificate.class);
        }

        @Override
        public void serialize(X509Certificate value, JsonGenerator generator, SerializationContext context) {
            try {
                generator.writeBinary(value.getEncoded());
            } catch (CertificateEncodingException e) {
                throw DatabindException.from(generator, "Cannot encode X.509 certificate as DER", e);
            }
        }
    }

    private static class Deserializer extends StdScalarDeserializer<iaik.x509.X509Certificate> {
        private Deserializer() {
            super(iaik.x509.X509Certificate.class);
        }

        @Override
        public iaik.x509.X509Certificate deserialize(JsonParser parser, DeserializationContext context) {
            try {
                return new iaik.x509.X509Certificate(parser.getBinaryValue());
            } catch (CertificateException e) {
                throw DatabindException.from(parser, "Invalid DER X.509 certificate", e);
            }
        }
    }
}
