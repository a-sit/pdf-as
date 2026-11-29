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

import java.awt.Image;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

import at.gv.egiz.pdfas.lib.api.sign.IAsyncSigner;
import at.gv.egiz.pdfas.lib.api.sign.IPlainSigner;
import at.gv.egiz.pdfas.common.utils.ByteRange;
import jakarta.activation.DataSource;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import at.gv.egiz.pdfas.common.exceptions.ErrorConstants;
import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.pdfas.common.settings.ISettings;
import at.gv.egiz.pdfas.common.utils.PDFUtils;
import at.gv.egiz.pdfas.common.utils.StreamUtils;
import at.gv.egiz.pdfas.lib.api.Configuration;
import at.gv.egiz.pdfas.lib.api.IConfigurationConstants;
import at.gv.egiz.pdfas.lib.api.PdfAs;
import at.gv.egiz.pdfas.lib.api.preprocessor.PreProcessor;
import at.gv.egiz.pdfas.lib.api.sign.SignParameter;
import at.gv.egiz.pdfas.lib.api.sign.SignResult;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter;
import at.gv.egiz.pdfas.lib.api.verify.VerifyResult;
import at.gv.egiz.pdfas.lib.backend.PDFASBackend;
import at.gv.egiz.pdfas.lib.impl.backend.BackendLoader;
import at.gv.egiz.pdfas.lib.impl.configuration.ConfigurationImpl;
import at.gv.egiz.pdfas.lib.impl.preprocessor.PreProcessorLoader;
import at.gv.egiz.pdfas.lib.impl.signing.IPdfSigner;
import at.gv.egiz.pdfas.lib.impl.signing.PDFASSignatureExtractor;
import at.gv.egiz.pdfas.lib.impl.status.OperationStatus;
import at.gv.egiz.pdfas.lib.impl.status.RequestedSignature;
import at.gv.egiz.pdfas.lib.settings.Settings;
import at.gv.egiz.pdfas.lib.util.SignatureUtils;
import at.gv.egiz.sl.util.BKUHeader;

@Slf4j
public class PdfAsImpl implements PdfAs, IConfigurationConstants,
    ErrorConstants {

  private final @NonNull ISettings settings;

  public PdfAsImpl(@NonNull File cfgFile) {
    log.debug("Initializing PDF-AS with config: {}", cfgFile.getPath());
    this.settings = new Settings(cfgFile);
  }

  public PdfAsImpl(@NonNull ISettings cfgObject) {
    log.info("Initializing PDF-AS with config: "
        + cfgObject.getClass().getName());
    this.settings = cfgObject;
  }

  private static void verifySignParameter(@NonNull SignParameter parameter) throws PDFASError {
    // Status initialization

    final String signatureProfile = parameter.getSignatureProfileId();
    if (signatureProfile != null) {
      if (!parameter.getConfiguration().hasPrefix("sig_obj." + signatureProfile)) {
        throw new PDFASError(ERROR_SIG_INVALID_PROFILE,
            PDFASError.buildInfoString(ERROR_SIG_INVALID_PROFILE,
                signatureProfile));
      }
    }

  }

  private static void verifyVerifyParameter(@NonNull VerifyParameter parameter)
      throws PDFASError {
    // Status initialization
    if (parameter.getConfiguration() == null) {
      throw new PDFASError(ERROR_SET_INVALID_SETTINGS_OBJ);
    }
  }

  @Override
  public @NonNull SignResult sign(@NonNull SignParameter parameter, @NonNull DataSource document, @NonNull IPlainSigner signer, @NonNull OutputStream output) throws PDFASError {
    val state1 = startSign(parameter, document);
    final X509Certificate certificate;
    final String pdfFilter;
    final String pdfSubFilter;
    try {
      certificate = signer.getCertificate(state1.getSignParameter());
      pdfFilter = signer.getPDFFilter();
      pdfSubFilter = signer.getPDFSubFilter();
    } catch (final Throwable e) {
      throw ErrorExtractor.searchPdfAsError(e, state1.getStatus());
    }
    val state2 = state1.setCertificate(certificate, pdfFilter, pdfSubFilter);
    final byte[] signature;
    try {
      signature = signer.sign(
          state2.getSignatureData(), state2.getSignatureDataByteRange(),
          state2.getSignParameter(), state2.getRequestedSignature());
    } catch (final Throwable e) {
      throw ErrorExtractor.searchPdfAsError(e, state2.getStatus());
    }
    return state2.setSignature(signature).finishSign(output);
  }

  @Override
  public @NonNull CompletionStage<@NonNull SignResult> signAsync(@NonNull SignParameter parameter, @NonNull DataSource document, @NonNull IAsyncSigner signer, @NonNull OutputStream output) {
    try {
      val state1 = startSign(parameter, document);
      return CompletableFuture.completedStage(state1)
          .thenCompose(state -> {
            try {
              return signer.getCertificateData(state.getSignParameter())
                  .exceptionallyCompose(e -> CompletableFuture.failedStage(ErrorExtractor.searchPdfAsError(e, state.getStatus())))
                  .thenApply(cert -> {
                    try {
                      return state.setCertificate(cert.cert(), cert.pdfFilter(), cert.pdfSubFilter());
                    } catch (final PDFASError e) {
                      throw new CompletionException(e);
                    }
                  });
            } catch (final Throwable e) {
              return CompletableFuture.failedStage(ErrorExtractor.searchPdfAsError(e, state.getStatus()));
            }
          })
          .thenCompose(state -> {
            try {
              return signer.sign(state.getSignatureData(), state.getSignatureDataByteRange(), state.getSignParameter(), state.getRequestedSignature())
                  .exceptionallyCompose(e -> CompletableFuture.failedStage(ErrorExtractor.searchPdfAsError(e, state.getStatus())))
                  .thenApply(signature -> {
                    try {
                      return state.setSignature(signature).finishSign(output);
                    } catch (final PDFASError e) {
                      throw new CompletionException(e);
                    }
                  });
            } catch (final Throwable e) {
              return CompletableFuture.failedStage(ErrorExtractor.searchPdfAsError(e, state.getStatus()));
            }
          });
    } catch (final PDFASError e) {
      return CompletableFuture.failedStage(e);
    }
  }

  private @NonNull iaik.x509.X509Certificate getValidCertificate(iaik.x509.X509Certificate certificate) throws PDFASError {
    Date notAfter = certificate.getNotAfter();
    Date notBefore = certificate.getNotBefore();
    Date now = new Date();
    
    if (now.after(notAfter) || now.before(notBefore)) {
      log.warn("Signer certificate is not valid. notBefore: {} | notAfter: {} | now: {}",
          notBefore, notAfter, now);
      throw new PDFASError(ErrorConstants.ERROR_SIGNER_CERT_TIMEFRAME_INVALID);
      
    } else {
      return certificate;
      
    }
  }

  @Override
  public @NonNull List<@NonNull VerifyResult> verify(@NonNull VerifyParameter parameter, @NonNull DataSource document)
      throws PDFASError {

    verifyVerifyParameter(parameter);

    // execute pre Processors
    verifyPreProcessing(parameter);

    // allocated Backend
    final PDFASBackend backend = BackendLoader.getPDFASBackend(parameter.getConfiguration());

    try {
        return backend.getVerifier().verify(parameter, document);
    } catch (final Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, null);
    }
  }

  @Override
  public @NonNull Configuration getConfiguration() {
    return new ConfigurationImpl(this.settings);
  }

  @Override
  public @NonNull StatusRequestImpl.Stage1 startSign(
      @NonNull SignParameter parameter, @NonNull DataSource document) throws PDFASError
  {

    OperationStatus status = null;
    try {
      verifySignParameter(parameter);
      // execute pre Processors
      signPreProcessing(parameter);

      status = new OperationStatus(parameter);
      val request = StatusRequestImpl.create(this, status, document);

      final IPdfSigner signer = status.getBackend().getPdfSigner();

      try (val pdfObject = signer.buildPDFObject(status, request.originalDocument)) {
        signer.checkPDFPermissions(pdfObject);
      }

      return request;
    } catch (final Throwable e) {
      log.warn("startSign", e);
      throw ErrorExtractor.searchPdfAsError(e, status);
    }
  }

  @NonNull StatusRequestImpl.Stage2 processCertificate(
      @NonNull StatusRequestImpl.Stage1 request, @NonNull iaik.x509.X509Certificate certificate,
      @NonNull String pdfFilter, @NonNull String pdfSubFilter) throws PdfAsException
  {
    final OperationStatus status = request.getStatus();
    final RequestedSignature requestedSignature = new RequestedSignature(status, certificate, pdfFilter, pdfSubFilter);
    if (request.getSignParameter() instanceof BKUHeaderHolder holder) {

        for (BKUHeader header : holder.getProcessInfo()) {
            if ("Server".equalsIgnoreCase(header.getName())) {
                status.getMetaInformations()
                        .put(ErrorConstants.STATUS_INFO_SIGDEVICEVERSION,
                                header.getValue());
            } else if (ErrorConstants.STATUS_INFO_SIGDEVICE.equalsIgnoreCase(header.getName())) {
                status.getMetaInformations()
                        .put(ErrorConstants.STATUS_INFO_SIGDEVICE,
                                header.getValue());
            }
        }
    }

    final IPdfSigner signer = status.getBackend().getPdfSigner();

    final PDFASSignatureExtractor signatureDataExtractor = signer
        .buildBlindSignaturInterface(certificate, pdfFilter, pdfSubFilter);

    try (val pdfObject = signer.buildPDFObject(status, request.originalDocument)) {
      signer.checkPDFPermissions(pdfObject);
      signer.signPDF(pdfObject, requestedSignature, signatureDataExtractor);
    } catch (final IOException e) {
      throw new PDFASError(ERROR_SIG_CREATION_FAILED, e);
    }

    final byte[] signatureData = signatureDataExtractor.getSignatureData();
    final int[] byteRangeArray = PDFUtils.extractSignatureByteRange(signatureData);
    if ((byteRangeArray == null) || (byteRangeArray.length != 4)) {
      throw new PDFASError(ERROR_PDF_PROCESSING_FAILED, "Invalid or no byte range in PDF (expected exactly 4 elements)");
    }
    final ByteRange byteRange = new ByteRange(byteRangeArray[0], byteRangeArray[1], byteRangeArray[2], byteRangeArray[3]);
    if (byteRange.firstOffset() != 0 || byteRange.firstLength() < 0 || byteRange.secondLength() < 0
        || (long) byteRange.secondOffset() - byteRange.firstLength() < 2
        || (long) byteRange.firstLength() + byteRange.secondLength() != signatureData.length
        || (long) byteRange.secondOffset() + byteRange.secondLength() > Integer.MAX_VALUE) {
      throw new PDFASError(ERROR_PDF_PROCESSING_FAILED, "Invalid signature byte range in PDF");
    }

    if (log.isDebugEnabled()) {
      log.debug("ByteRange: {}", byteRange);
    }

    return new StatusRequestImpl.Stage2(this, status, signatureData, byteRange, requestedSignature);
  }

  @NonNull StatusRequestImpl.Stage3 processSignature(
      @NonNull StatusRequestImpl.Stage2 request, byte @NonNull[] signatureValue) throws PDFASError
  {
    final OperationStatus status = request.getStatus();
    // Inject signature byte[] into signedDocument
    final ByteRange byteRange = request.getSignatureDataByteRange();
    final int offset = byteRange.firstLength() + 1;

    final byte[] pdfSignature = status.getBackend().getPdfSigner()
        .rewritePlainSignature(signatureValue);
    final VerifyResult verifyResult = SignatureUtils.verifySignature(
        signatureValue, request.getSignatureData());
    final RequestedSignature requestedSignature = request.getRequestedSignature();

    if (!StreamUtils.dataCompare(
        requestedSignature.getCertificate().getFingerprintSHA(),
        ((iaik.x509.X509Certificate) verifyResult.getSignerCertificate()).getFingerprintSHA()
    )) {
      throw new PDFASError(ERROR_SIG_CERTIFICATE_MISSMATCH);
    }

    final int signatureEnd = byteRange.secondOffset() - 1;
    if (pdfSignature.length > signatureEnd - offset) {
      log.error("Signature returned from signer encodes to {} bytes (hex string), but we only allocated {} bytes.",
          pdfSignature.length, signatureEnd - offset);
      throw new PDFASError(ERROR_PDF_PROCESSING_FAILED, "Signer returned a signature that is too large");
    }

    final byte[] signedDocument = PDFUtils.restoreUnsignedDocument(request.getSignatureData(), byteRange);
    signedDocument[byteRange.firstLength()] = '<';
    Arrays.fill(signedDocument, offset, signatureEnd, (byte) '0');
    System.arraycopy(pdfSignature, 0, signedDocument, offset, pdfSignature.length);
    signedDocument[signatureEnd] = '>';

    // ================================================================
    // Create SignResult
    val signResult = new SignResultImpl(
        requestedSignature.getCertificate(),
        requestedSignature.getSignaturePosition(),
        status.getMetaInformations()
    );
    return new StatusRequestImpl.Stage3(status, signedDocument, signResult);
  }

  private void listPreProcessors(List<PreProcessor> preProcessors) {
    if (!log.isDebugEnabled()) return;
    log.debug("--------------");
    log.debug("Listing PreProcessors:");

    final Iterator<PreProcessor> preProcessorsIterator = preProcessors.iterator();
    int idx = 0;
    while (preProcessorsIterator.hasNext()) {
      final PreProcessor preProcessor = preProcessorsIterator.next();
      log.debug("{}: {} [{}]", idx, preProcessor.getName(),
          preProcessor.getClass().getName());
      idx++;
    }
    log.debug("--------------");
  }

  private void verifyPreProcessing(VerifyParameter parameter)
      throws PDFASError {
    final List<PreProcessor> preProcessors = PreProcessorLoader.getPreProcessors();

    listPreProcessors(preProcessors);

    log.debug("executing PreProcessors for verifing:");

    for (PreProcessor preProcessor : preProcessors) {
      log.debug("executing: {} [{}]", preProcessor.getName(),
          preProcessor.getClass().getName());
      preProcessor.verify(parameter);
      log.debug("done executing: {} [{}]", preProcessor.getName(),
          preProcessor.getClass().getName());
    }

    log.debug("executing PreProcessors for verifing done");
  }

  private void signPreProcessing(SignParameter parameter) throws PDFASError {
    final List<PreProcessor> preProcessors = PreProcessorLoader.getPreProcessors();

    listPreProcessors(preProcessors);

    log.debug("executing PreProcessors for signing:");

    for (PreProcessor preProcessor : preProcessors) {
      log.debug("executing: {} [{}]", preProcessor.getName(),
          preProcessor.getClass().getName());
      preProcessor.sign(parameter);
      log.debug("done executing: {} [{}]", preProcessor.getName(),
          preProcessor.getClass().getName());
    }

    log.debug("executing PreProcessors for signing done");
  }

  @Override
  public Image generateVisibleSignaturePreview(
      @NonNull SignParameter parameter,
      @NonNull X509Certificate cert, int resolution)
      throws PDFASError {

    OperationStatus status = null;
    try {
      iaik.x509.X509Certificate iaikCert;
      if (!(cert instanceof iaik.x509.X509Certificate)) {
        iaikCert = new iaik.x509.X509Certificate(cert.getEncoded());
      } else {
        iaikCert = (iaik.x509.X509Certificate) cert;
      }

      status = new OperationStatus(parameter);

      final IPdfSigner<?, ?> signer = status.getBackend().getPdfSigner();

      final RequestedSignature requestedSignature = new RequestedSignature(
          status, iaikCert, "", "");

      if (!requestedSignature.isVisual()) {
        log.warn("Profile is invisible so not block image is generated");
        return null;
      }

      return signer.generateVisibleSignaturePreview(parameter, iaikCert,
          resolution, status, requestedSignature);
    } catch (final PdfAsException e) {
      log.warn("PDF-AS  Exception", e);
      throw ErrorExtractor.searchPdfAsError(e, status);
    } catch (final Throwable e) {
      log.warn("Throwable  Exception", e);
      throw ErrorExtractor.searchPdfAsError(e, status);
    }

  }
}
