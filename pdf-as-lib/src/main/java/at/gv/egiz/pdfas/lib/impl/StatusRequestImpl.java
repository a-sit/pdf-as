/*******************************************************************************
 * <copyright> Copyright 2014 by E-Government Innovation Center EGIZ, Graz, Austria </copyright>
 * PDF-AS has been contracted by the E-Government Innovation Center EGIZ, a
 * joint initiative of the Federal Chancellery Austria and Graz University of
 * Technology.
 * 
 * Licensed under the EUPL, Version 1.1 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 * http://www.osor.eu/eupl/
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 * 
 * This product combines work with different licenses. See the "NOTICE" text
 * file for details on the various modules and licenses.
 * The "NOTICE" text file is part of the distribution. Any derivative works
 * that you distribute must include a readable copy of the "NOTICE" text file.
 ******************************************************************************/
package at.gv.egiz.pdfas.lib.impl;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.utils.ByteRange;
import at.gv.egiz.pdfas.lib.api.sign.SignResult;
import at.gv.egiz.pdfas.lib.impl.status.RequestedSignature;
import at.gv.egiz.pdfas.lib.api.Configuration;
import at.gv.egiz.pdfas.lib.api.PdfAs;
import at.gv.egiz.pdfas.lib.api.SignaturePosition;
import at.gv.egiz.pdfas.lib.impl.json.X509CertificateModule;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.sl.util.BKUHeader;

import java.io.IOException;
import java.io.OutputStream;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import at.gv.egiz.pdfas.lib.api.StatusRequest;
import at.gv.egiz.pdfas.lib.api.sign.SignParameter;
import at.gv.egiz.pdfas.lib.impl.status.OperationStatus;
import jakarta.activation.DataSource;
import lombok.*;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import static at.gv.egiz.pdfas.common.exceptions.ErrorConstants.ERROR_SIG_INVALID_STATUS;

public class StatusRequestImpl {

  private StatusRequestImpl() { }

  static @NonNull Stage1 create(@NonNull OperationStatus status,
                              @NonNull DataSource document) throws IOException {
    try (val input = document.getInputStream()) {
      return new Stage1(status, input.readAllBytes());
    }
  }

  @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
  public static class Stage1 implements StatusRequest.Stage1 {
    @Getter private final @NonNull OperationStatus status;
    final byte @NonNull[] originalDocument;

    @Override public @NonNull SignParameter getSignParameter() { return status.getSignParameter(); }

    @Override
    public @NonNull StatusRequestImpl.Stage2 setCertificate(
        @NonNull X509Certificate certificate, @NonNull String pdfFilter, @NonNull String pdfSubFilter)
        throws PDFASError
    {
      try {
        @NonNull iaik.x509.X509Certificate c;
        if (certificate instanceof iaik.x509.X509Certificate xc) { c = xc; }
        else { c = new iaik.x509.X509Certificate(certificate.getEncoded()); }
        return PdfAsImpl.processCertificate(this, c, pdfFilter, pdfSubFilter);
      } catch (Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, status);
      }
    }
    @Override
    public @NonNull StatusRequestImpl.Stage2 setCertificate(
        byte @NonNull[] encodedCertificate, @NonNull String pdfFilter, @NonNull String pdfSubFilter)
        throws PDFASError
    {
      try {
        return PdfAsImpl.processCertificate(this, new iaik.x509.X509Certificate(encodedCertificate), pdfFilter, pdfSubFilter);
      } catch (Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, status);
      }
    }
  }

  @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
  public static class Stage2 implements StatusRequest.Stage2 {
    @Getter private final @NonNull OperationStatus status;
    @Getter private final byte @NonNull[] signatureData;
    @Getter private final @NonNull ByteRange signatureDataByteRange;
    @Getter private final @NonNull RequestedSignature requestedSignature;

    @Override public @NonNull SignParameter getSignParameter() { return status.getSignParameter(); }

    @Override
    public @NonNull StatusRequestImpl.Stage3 setSignature(byte @NonNull[] signatureValue) throws PDFASError {
      try {
        return PdfAsImpl.processSignature(this, signatureValue);
      } catch (Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, status);
      }
    }
  }

  @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
  public static class Stage3 implements StatusRequest.Stage3 {
    @Getter private final @NonNull OperationStatus status;
    private final byte @NonNull[] signedDocument;
    private final @NonNull SignResult signResult;

    @Override public @NonNull SignParameter getSignParameter() { return status.getSignParameter(); }

    @Override
    public @NonNull SignResult finishSign(@NonNull OutputStream output) throws PDFASError {
      try {
        output.write(signedDocument);
        output.flush();
        return signResult;
      } catch (Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, status);
      }
    }
  }

  private static final JsonMapper SNAPSHOT_MAPPER = JsonMapper.builder()
      .addModule(new X509CertificateModule())
      .addModule(new SimpleModule()
          .addAbstractTypeMapping(SignaturePosition.class, SignaturePositionImpl.class))
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .build();

  public static @NonNull String persistToString(@NonNull StatusRequest request) throws PDFASError {
    try {
      final Snapshot snapshot;
      if (request instanceof Stage1 stage) {
        snapshot = new Snapshot(1, 1, ParameterData.from(stage.getSignParameter()),
            stage.status.getMetaInformations(), stage.originalDocument, null, null, null);
      } else if (request instanceof Stage2 stage) {
        val signature = stage.requestedSignature;
        snapshot = new Snapshot(1, 2, ParameterData.from(stage.getSignParameter()),
            stage.status.getMetaInformations(), stage.signatureData, stage.signatureDataByteRange,
            new RequestedData(signature.getCertificate(), signature.getPdfFilter(), signature.getPdfSubFilter(),
                signature.getSignatureProfileID(), signature.getSignaturePosition(), signature.getTablePos().getWidth()),
            null);
      } else if (request instanceof Stage3 stage) {
        snapshot = new Snapshot(1, 3, ParameterData.from(stage.getSignParameter()),
            stage.status.getMetaInformations(), stage.signedDocument, null, null,
            new ResultData(stage.signResult.getSignerCertificate(), stage.signResult.getSignaturePosition()));
      } else {
        throw new IllegalArgumentException("Unsupported signing stage");
      }
      return SNAPSHOT_MAPPER.writeValueAsString(snapshot);
    } catch (Exception e) {
      throw PDFASError.wrap(ERROR_SIG_INVALID_STATUS, e);
    }
  }

  public static @NonNull StatusRequest restoreFromString(@NonNull PdfAs pdfAs, @NonNull String persisted)
      throws PDFASError {
    try {
      val snapshot = SNAPSHOT_MAPPER.readValue(persisted, Snapshot.class);
      if (snapshot.version != 1) {
        throw new IllegalArgumentException("Unsupported signing snapshot version");
      }
      val status = new OperationStatus(snapshot.parameters.restore(pdfAs));
      status.getMetaInformations().putAll(snapshot.metadata);
      return switch (snapshot.stage) {
        case 1 -> new Stage1(status, snapshot.document);
        case 2 -> {
          val saved = snapshot.requestedSignature;
          val signature = new RequestedSignature(status, (iaik.x509.X509Certificate) saved.certificate,
              saved.pdfFilter, saved.pdfSubFilter);
          signature.setSignatureProfileID(Objects.requireNonNull(saved.profile));
          if (saved.position != null) signature.setSignaturePosition(saved.position);
          signature.getTablePos().setWidth(saved.tableWidth);
          yield new Stage2(status, snapshot.document, snapshot.byteRange, signature);
        }
        case 3 -> new Stage3(status, snapshot.document,
            new SignResultImpl(snapshot.result.certificate, snapshot.result.position, status.getMetaInformations()));
        default -> throw new IllegalArgumentException("Unsupported signing stage");
      };
    } catch (Exception e) {
      throw PDFASError.wrap(ERROR_SIG_INVALID_STATUS, e);
    }
  }

  private record Snapshot(int version, int stage, ParameterData parameters, Map<String, String> metadata,
                          byte[] document, ByteRange byteRange, RequestedData requestedSignature, ResultData result) { }

  private record RequestedData(X509Certificate certificate, String pdfFilter, String pdfSubFilter,
                               String profile, SignaturePosition position, float tableWidth) { }

  private record ResultData(X509Certificate certificate, SignaturePosition position) { }

  private record HeaderData(String name, String value) { }

  private record ParameterData(Map<String, String> overrides, String profile, String position,
                               String placeholderId, boolean placeholderSearchEnabled, String transactionId,
                               Map<String, String> preprocessorArguments, Map<String, String> signatureBlockArguments,
                               List<HeaderData> headers) {
    static ParameterData from(SignParameter parameter) {
      if (parameter.getPlainSigner() != null || parameter.getOutputStream() != null
          || parameter.getDataSource() != null
          || (parameter instanceof SignParameterImpl impl && impl.getSuspendingSigner() != null)) {
        throw new IllegalArgumentException("Cannot serialize to string if legacy fields (signer, output stream, data source) are present.");
      }
      val headers = parameter instanceof BKUHeaderHolder holder
          ? holder.getProcessInfo().stream().map(header -> new HeaderData(header.getName(), header.getValue())).toList()
          : List.<HeaderData>of();
      return new ParameterData(parameter.getConfiguration().exportOverrides(), parameter.getSignatureProfileId(),
          parameter.getSignaturePosition(), parameter.getPlaceHolderId(), parameter.isPlaceHolderSearchEnabled(),
          parameter.getTransactionId(), parameter.getPreprocessorArguments(),
          parameter.getDynamicSignatureBlockArguments(), headers);
    }

    SignParameter restore(PdfAs pdfAs) throws PdfAsException {
      val parameter = new SignParameterImpl(Configuration.restoreFromOverrides(pdfAs, overrides), null, null);
      parameter.setSignatureProfileId(profile);
      parameter.setSignaturePosition(position);
      parameter.setPlaceHolderId(placeholderId);
      parameter.setPlaceHolderSearchEnabled(placeholderSearchEnabled);
      parameter.setTransactionId(transactionId);
      parameter.setPreprocessorArguments(preprocessorArguments);
      if (signatureBlockArguments != null) parameter.setDynamicSignatureBlockArguments(signatureBlockArguments);
      for (val header : headers) parameter.getProcessInfo().add(new BKUHeader(header.name, header.value));
      return parameter;
    }
  }
}
