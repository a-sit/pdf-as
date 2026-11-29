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
package at.gv.egiz.pdfas.moa;

import at.gv.egiz.pdfas.common.utils.ByteRange;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.security.cert.CertificateException;

import at.gv.egiz.pdfas.common.exceptions.*;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPBinding;

import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import at.gv.e_government.reference.namespace.moa._20020822_.CMSContentBaseType;
import at.gv.e_government.reference.namespace.moa._20020822_.CMSDataObjectInfoType.DataObject;
import at.gv.e_government.reference.namespace.moa._20020822_.CreateCMSSignatureRequest;
import at.gv.e_government.reference.namespace.moa._20020822_.CreateCMSSignatureRequestType.SingleSignatureInfo;
import at.gv.e_government.reference.namespace.moa._20020822_.CreateCMSSignatureRequestType.SingleSignatureInfo.DataObjectInfo;
import at.gv.e_government.reference.namespace.moa._20020822_.CreateCMSSignatureResponseType;
import at.gv.e_government.reference.namespace.moa._20020822_.ErrorResponseType;
import at.gv.e_government.reference.namespace.moa._20020822_.MOAFault;
import at.gv.e_government.reference.namespace.moa._20020822_.MetaInfoType;
import at.gv.e_government.reference.namespace.moa._20020822_.SignatureCreationPortType;
import at.gv.e_government.reference.namespace.moa._20020822_.SignatureCreationService;
import at.gv.egiz.pdfas.common.settings.ISettings;
import at.gv.egiz.pdfas.common.utils.SettingsUtils;
import at.gv.egiz.pdfas.common.utils.StreamUtils;
import at.gv.egiz.pdfas.lib.api.IConfigurationConstants;
import at.gv.egiz.pdfas.lib.api.sign.SignParameter;
import at.gv.egiz.pdfas.lib.api.verify.VerifyResult;
import at.gv.egiz.pdfas.lib.impl.status.RequestedSignature;
import at.gv.egiz.pdfas.lib.util.SignatureUtils;
import at.gv.egiz.sl.util.ISignatureConnector;
import iaik.x509.X509Certificate;

@Slf4j
public class MOAConnector implements ISignatureConnector, IConfigurationConstants {

    public static final String SIGNATURE_DEVICE = "MOA";
    
    private final X509Certificate certificate;
    private final String moaEndpoint;
    private final Long moaTimeout;
    private final String keyIdentifier;
    private final boolean mtomEnabled;


    public MOAConnector(ISettings config,
            java.security.cert.Certificate certificate)
            throws CertificateException, IOException {

      if (certificate != null) {
            if (certificate instanceof X509Certificate) {
                this.certificate = (X509Certificate)certificate;
            } else {
                this.certificate = new X509Certificate(certificate.getEncoded());
            }
        } else {
            // Load certificate if not set otherwise
            if (config.getValue(MOA_SIGN_CERTIFICATE) == null) {
                log.error(MOA_SIGN_CERTIFICATE
                        + " not configured for MOA connector");
                throw new PdfAsWrappedIOException(new PDFASError(ErrorConstants.ERROR_SET_INVALID_SETTINGS_OBJ,
                        "Please configure: " + MOA_SIGN_CERTIFICATE
                                + " to use MOA connector"));
            }

          String certificateValue = config.getValue(MOA_SIGN_CERTIFICATE);

            if (certificateValue.startsWith("http")) {
                log.debug("Loading certificate from url: " + certificateValue);

                try (val is = new URL(certificateValue).openStream()) {
                    this.certificate = new X509Certificate(is);

                } catch (MalformedURLException e) {
                    log.error("{} is not a valid url but starts with http!", certificateValue);
                    throw new PdfAsWrappedIOException(new PDFASError(ErrorConstants.ERROR_SET_INVALID_SETTINGS_OBJ, certificateValue + " is not a valid url but starts with http!", e));

                }
            } else if (certificateValue.startsWith("base64:")) {
                log.debug("Loading base64 certificate: {}", certificateValue);

                val cert = java.util.Base64.getDecoder().decode(certificateValue.substring(7));
                this.certificate = new X509Certificate(cert);
            } else {

                File certFile = new File(certificateValue);
                if (!certFile.isAbsolute()) {
                    certificateValue = config.getWorkingDirectory() + "/"
                            + config.getValue(MOA_SIGN_CERTIFICATE);
                    certFile = new File(certificateValue);
                }

                log.debug("Loading certificate from file: {}", certificateValue);

                try (val is = new FileInputStream(certFile)) {
                    this.certificate = new X509Certificate(is);
                }
            }
        }

        this.moaEndpoint = config.getValue(MOA_SIGN_URL);
        val timeout = config.getValue(MOA_SIGN_TIMEOUT);
        Long moaTimeout = null;
        if (timeout != null) {
            try {
                moaTimeout = Long.valueOf(timeout);
            } catch (NumberFormatException e) {
                log.warn("Failed to convert MOA signing timeout '{}' to a number", timeout, e);
            }
        }
      this.moaTimeout = moaTimeout;
      this.keyIdentifier = config.getValue(MOA_SIGN_KEY_ID);
        this.mtomEnabled = parseConfigToBoolean(config.getValue(MOA_MTOM_ENABLED), false);
        log.info("MOA client {} SOAP with MTOM", this.mtomEnabled ? "enabled" : "disabled");
    }

    public MOAConnector(ISettings config) throws CertificateException, IOException {
        this(config, null);
    }

  public X509Certificate getCertificate(SignParameter parameter)
            throws PdfAsException {
        return this.certificate;
    }


    public byte[] sign(byte[] input, ByteRange byteRange, SignParameter parameter,
            RequestedSignature requestedSignature) throws PdfAsException {

        log.info("signing with MOA @ " + this.moaEndpoint);
        /*
         * URL moaUrl; try { moaUrl = new URL(this.moaEndpoint+"?wsdl"); } catch
         * (MalformedURLException e1) { throw new
         * PdfAsException("Invalid MOA endpoint!", e1); }
         */
        SignatureCreationService service = new SignatureCreationService();

        SignatureCreationPortType creationPort = service.getSignatureCreationPort();
        BindingProvider provider = (BindingProvider) creationPort;
        provider.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, this.moaEndpoint);
        if (this.moaTimeout != null) {
            provider.getRequestContext().put("jakarta.xml.ws.client.connectionTimeout", this.moaTimeout);
            provider.getRequestContext().put("jakarta.xml.ws.client.receiveTimeout", this.moaTimeout);
        }

        if (this.mtomEnabled) {
            if (provider.getBinding() instanceof SOAPBinding) {
              ((SOAPBinding) provider.getBinding()).setMTOMEnabled(true);

            }
        }
                        
        CreateCMSSignatureRequest request = new CreateCMSSignatureRequest();
        request.setKeyIdentifier(this.keyIdentifier.trim());
        SingleSignatureInfo sigInfo = new SingleSignatureInfo();
        sigInfo.setSecurityLayerConformity(Boolean.TRUE);
        DataObjectInfo dataObjectInfo = new DataObjectInfo();
        dataObjectInfo.setStructure("detached");
        DataObject dataObject = new DataObject();
        MetaInfoType metaInfoType = new MetaInfoType();
        
        if (parameter.getConfiguration().hasValue(IConfigurationConstants.SIG_PADES_FORCE_FLAG))
        {
            if (IConfigurationConstants.TRUE.equalsIgnoreCase(parameter.getConfiguration().getValue(IConfigurationConstants.SIG_PADES_FORCE_FLAG)))
            {
                metaInfoType.setMimeType("application/pdf");
                sigInfo.setPAdESConformity(true);
            }
            else
            {
                metaInfoType.setMimeType("application/pdf");
            }
        }
        else
        {
            metaInfoType.setMimeType("application/pdf");
        }
        dataObject.setMetaInfo(metaInfoType);

        CMSContentBaseType content = new CMSContentBaseType();
        content.setBase64Content(input);

        dataObject.setContent(content);

        dataObjectInfo.setDataObject(dataObject);
        sigInfo.setDataObjectInfo(dataObjectInfo);
        request.getSingleSignatureInfo().add(sigInfo);

        requestedSignature.getStatus().getMetaInformations()
            .put(ErrorConstants.STATUS_INFO_SIGDEVICE, SIGNATURE_DEVICE);

        // TODO: Find a way to get MOA-SPSS Version
        requestedSignature.getStatus().getMetaInformations()
            .put(ErrorConstants.STATUS_INFO_SIGDEVICEVERSION, "UNKNOWN");
        
        CreateCMSSignatureResponseType response;
        try {
            response = creationPort.createCMSSignature(request);
            
            
            
        } catch (MOAFault e) {
            log.warn("MOA signing failed!", e);
            if (e.getFaultInfo() != null) {
                throw new PdfAsMOAException(e.getFaultInfo().getErrorCode().toString(), e.getFaultInfo().getInfo(), "", "");
                
            } else {
                throw new PdfAsMOAException("", e.getMessage(), "", "");
                
            }
        } catch (WebServiceException e) {
            val cause = (e.getCause() != null) ? e.getCause() : e;
            throw new SLPdfAsException(ErrorConstants.ERROR_SIG_CONNECT_ERROR, cause.getMessage());
        }

        if (response.getCMSSignatureOrErrorResponse().size() != 1) {
            throw new PDFASError(ErrorConstants.ERROR_PDF_PROCESSING_FAILED, "Invalid Response Count ["
                    + response.getCMSSignatureOrErrorResponse().size()
                    + "] from MOA!");
        }

        Object resp = response.getCMSSignatureOrErrorResponse().get(0);
        if (resp instanceof byte[] cmsSignatureData) {
            // done the signature!

            VerifyResult verifyResult = SignatureUtils.verifySignature(cmsSignatureData,
                    input);
            if(SettingsUtils.getBooleanValue(requestedSignature.getStatus().getSettings(),
                    IConfigurationConstants.KEEP_INVALID_SIGNATURE, false)) {
                Base64 b64 = new Base64();
                requestedSignature
                .getStatus()
                .getMetaInformations()
                .put(ErrorConstants.STATUS_INFO_INVALIDSIG,
                        b64.encodeToString(cmsSignatureData));
            }

            if (!StreamUtils.dataCompare(requestedSignature.getCertificate()
                    .getFingerprintSHA(), ((X509Certificate) verifyResult
                    .getSignerCertificate()).getFingerprintSHA())) {
                throw new PDFASError(ErrorConstants.ERROR_SIG_CERTIFICATE_MISSMATCH, "Certificates missmatch!");
            }

            return cmsSignatureData;
        } else if (resp instanceof ErrorResponseType err) {

          throw new PdfAsMOAException("", "", err.getInfo(), err
                    .getErrorCode().toString());

        } else {
            throw new PDFASError(ErrorConstants.ERROR_PDF_PROCESSING_FAILED,
                    "MOA response is not byte[] nor error but: "
                            + resp.getClass().getName());
        }
    }

    
     private boolean parseConfigToBoolean(String value, boolean defaultValue) {
       if (StringUtils.isNotEmpty(value)) {
         return Boolean.parseBoolean(value);
         
       } else {
         return defaultValue;
         
       }               
      }
     
    
}
