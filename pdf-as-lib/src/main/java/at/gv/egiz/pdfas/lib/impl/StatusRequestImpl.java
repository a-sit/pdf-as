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

import java.io.IOException;
import java.io.OutputStream;
import java.security.cert.X509Certificate;

import at.gv.egiz.pdfas.lib.api.StatusRequest;
import at.gv.egiz.pdfas.lib.api.sign.SignParameter;
import at.gv.egiz.pdfas.lib.impl.status.OperationStatus;
import jakarta.activation.DataSource;
import lombok.*;

public class StatusRequestImpl {

  private StatusRequestImpl() { }

  static @NonNull Stage1 create(@NonNull PdfAsImpl pdfAs, @NonNull OperationStatus status,
                              @NonNull DataSource document) throws IOException {
    try (val input = document.getInputStream()) {
      return new Stage1(pdfAs, status, input.readAllBytes());
    }
  }

  @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
  public static class Stage1 implements StatusRequest.Stage1 {
    private final @NonNull PdfAsImpl pdfAs;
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
        return pdfAs.processCertificate(this, c, pdfFilter, pdfSubFilter);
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
        return pdfAs.processCertificate(this, new iaik.x509.X509Certificate(encodedCertificate), pdfFilter, pdfSubFilter);
      } catch (Throwable e) {
        throw ErrorExtractor.searchPdfAsError(e, status);
      }
    }
  }

  @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
  public static class Stage2 implements StatusRequest.Stage2 {
    private final @NonNull PdfAsImpl pdfAs;
    @Getter private final @NonNull OperationStatus status;
    @Getter private final byte @NonNull[] signatureData;
    @Getter private final @NonNull ByteRange signatureDataByteRange;
    @Getter private final @NonNull RequestedSignature requestedSignature;

    @Override public @NonNull SignParameter getSignParameter() { return status.getSignParameter(); }

    @Override
    public @NonNull StatusRequestImpl.Stage3 setSignature(byte @NonNull[] signatureValue) throws PDFASError {
      try {
        return pdfAs.processSignature(this, signatureValue);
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
}
