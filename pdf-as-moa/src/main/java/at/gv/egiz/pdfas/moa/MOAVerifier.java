package at.gv.egiz.pdfas.moa;

import static at.gv.egiz.pdfas.common.utils.ThrowableUtils.nonFatalOrThrow;
import lombok.NonNull;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import at.gv.egiz.pdfas.common.settings.ISettings;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureInputData;
import jakarta.xml.bind.JAXBElement;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.ws.BindingProvider;

import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.w3._2000._09.xmldsig_.KeyInfoType;
import org.w3._2000._09.xmldsig_.X509DataType;

import at.gv.e_government.reference.namespace.moa._20020822_.CMSContentBaseType;
import at.gv.e_government.reference.namespace.moa._20020822_.CMSDataObjectOptionalMetaType;
import at.gv.e_government.reference.namespace.moa._20020822_.CheckResultType;
import at.gv.e_government.reference.namespace.moa._20020822_.MetaInfoType;
import at.gv.e_government.reference.namespace.moa._20020822_.SignatureVerificationPortType;
import at.gv.e_government.reference.namespace.moa._20020822_.SignatureVerificationService;
import at.gv.e_government.reference.namespace.moa._20020822_.VerifyCMSSignatureRequest;
import at.gv.e_government.reference.namespace.moa._20020822_.VerifyCMSSignatureResponseType;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter.SignatureVerificationLevel;
import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.lib.impl.verify.IVerifier;
import at.gv.egiz.pdfas.lib.api.verify.SignatureCheck;
import iaik.x509.X509Certificate;

@Slf4j
public class MOAVerifier implements IVerifier {

	private static final String MOA_VERIFY_URL = "moa.verify.url";
	private static final String MOA_VERIFY_TIMEOUT = "moa.verify.timeout";
	private static final String MOA_VERIFY_TRUSTPROFILE = "moa.verify.TrustProfileID";

	private String moaEndpoint;
	private Long moaTimeout;
	private String moaTrustProfile;

	
	public @NonNull List<SignatureVerificationResult> verify(byte[] signature, SignatureInputData signatureContent,
                                                             Date verificationTime) throws PdfAsException {
		List<SignatureVerificationResult> resultList = new ArrayList<SignatureVerificationResult>();
		try {
			log.info("verification with MOA @ " + this.moaEndpoint);

			//URL moaUrl = new URL(this.moaEndpoint + "?wsdl");
			
			SignatureVerificationService service = new SignatureVerificationService();
			
			SignatureVerificationPortType verificationPort = service.getSignatureVerificationPort();
			BindingProvider provider = (BindingProvider) verificationPort;
			provider.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, this.moaEndpoint);
			if (this.moaTimeout != null) {
				provider.getRequestContext().put("jakarta.xml.ws.client.connectionTimeout", this.moaTimeout);
				provider.getRequestContext().put("jakarta.xml.ws.client.receiveTimeout", this.moaTimeout);
			}

			VerifyCMSSignatureRequest verifyCMSSignatureRequest = new VerifyCMSSignatureRequest();
			verifyCMSSignatureRequest.setTrustProfileID(this.moaTrustProfile);
			verifyCMSSignatureRequest.setCMSSignature(signature);
			CMSDataObjectOptionalMetaType metaDataType = new CMSDataObjectOptionalMetaType();
			
			MetaInfoType metaInfoType = new MetaInfoType();
			metaInfoType.setDescription("PDF Document");
			metaInfoType.setMimeType("application/pdf");
			metaDataType.setMetaInfo(metaInfoType);
			
			CMSContentBaseType contentBase = new CMSContentBaseType();
			contentBase.setBase64Content(signatureContent.getSignatureInputBytes());
			metaDataType.setContent(contentBase);
			
			verifyCMSSignatureRequest.setDataObject(metaDataType);
			
			if (verificationTime != null) {
				GregorianCalendar c = new GregorianCalendar();
				c.setTime(verificationTime);
				XMLGregorianCalendar date2 = DatatypeFactory.newInstance().newXMLGregorianCalendar(c);
				verifyCMSSignatureRequest.setDateTime(date2);
			}
			
			VerifyCMSSignatureResponseType response = verificationPort
					.verifyCMSSignature(verifyCMSSignatureRequest);
			
			log.debug("Got Verify Response from MOA");
			
			List<JAXBElement<?>> verifySequence = response.getSignerInfoAndSignatureAlgorithmAndSignatureCheck();
			
			SignatureCheck certificateCheck = new SignatureCheck(1, "");
			SignatureCheck valueCheckCode = new SignatureCheck(1, "");
			X509Certificate signerCertificate = null;

			for (int i = 0; i < verifySequence.size(); i++) {
				//

				JAXBElement<?> element = verifySequence.get(i);

				log.debug(" ---------------------- ");
				log.debug("Name: " + element.getName().getLocalPart());
				log.debug("Class: " + element.getValue().getClass().getName());

				if (element.getName().getLocalPart().equals("SignerInfo")) {
					if (!(element.getValue() instanceof KeyInfoType)) {
						// TODO throw Exception
					}
					KeyInfoType keyInfo = (KeyInfoType)element.getValue();

					for(Object obj : keyInfo.getContent()) {
						log.debug("KeyInfo: " + obj.getClass().toString());
						if(obj instanceof JAXBElement<?>) {
							JAXBElement<?> ele = (JAXBElement<?>)obj;
							log.debug("KeyInfo: " + ele.getName().getLocalPart());
							log.debug("KeyInfo: " + ele.getValue().getClass().getName());
							if(ele.getName().getLocalPart().equals("X509Data") &&
									ele.getValue() instanceof X509DataType) {
								X509DataType x509Data = (X509DataType)ele.getValue();
								for(Object o : x509Data.getX509IssuerSerialOrX509SKIOrX509SubjectName()) {
									log.debug("X509 class: " + o.getClass().getName());
									if(o instanceof JAXBElement<?>) {
										JAXBElement<?> e = (JAXBElement<?>)o;
										log.debug("X509 class CHILD: " + e.getName().getLocalPart());
										log.debug("X509 class CHILD: " + e.getValue().getClass().getName());
										if(e.getName().getLocalPart().equals("X509Certificate")) {
											if(e.getValue() instanceof byte[]) {
												signerCertificate = new X509Certificate((byte[])e.getValue());
											}
										}
									} /*else if(o instanceof ElementNSImpl) {
										logger.debug("ElementNSImpl name: " + ((ElementNSImpl) o).getNodeValue());
										for(int j = 0; j < ((ElementNSImpl) o).getAttributes().getLength(); j++) {
											
											//logger.debug("ElementNSImpl name: " + ((ElementNSImpl) o).getAttributes().item(j)..getTextContent());
										}
									}*/
								}
							}
						}
					}

				} else if(element.getName().getLocalPart().equals("SignatureCheck")) {

					if(!(element.getValue() instanceof CheckResultType)) {
						// TODO throw Exception
					}

					CheckResultType checkResult = (CheckResultType)element.getValue();

					valueCheckCode = new SignatureCheck(
							checkResult.getCode().intValue(),
							(checkResult.getInfo() != null) ?
									checkResult.getInfo().toString() : ""
								);

				} else if(element.getName().getLocalPart().equals("CertificateCheck")) {

					if(!(element.getValue() instanceof CheckResultType)) {
						// TODO throw Exception
					}

					CheckResultType checkResult = (CheckResultType)element.getValue();

					certificateCheck = new SignatureCheck(
							checkResult.getCode().intValue(),
							(checkResult.getInfo() != null) ?
									checkResult.getInfo().toString() : ""
								);
				}

				log.debug(" ---------------------- ");
			}
			resultList.add(new SignatureVerificationResult(true, null, certificateCheck, valueCheckCode, null, false,
					signerCertificate, signatureContent.getSignedByteRanges()));
		} catch (Throwable e) {
			log.warn("Verification failed", nonFatalOrThrow(e));
			throw new PdfAsException("error.pdf.verify.02", e);
		}
		return resultList;
	}
	
	public void setConfiguration(ISettings config) {
		this.moaEndpoint = config.getValue(MOA_VERIFY_URL);
		this.moaTrustProfile = config.getValue(MOA_VERIFY_TRUSTPROFILE);
		val timeout = config.getValue(MOA_VERIFY_TIMEOUT);
		if (timeout != null) {
			try {
				this.moaTimeout = Long.valueOf(timeout);
			} catch (NumberFormatException e) {
				log.warn("Failed to convert MOA verification timeout '{}' to a number", timeout, e);
			}
		}
	}

	@Override
	public @NonNull SignatureVerificationLevel getLevel() {
		return SignatureVerificationLevel.FULL_VERIFICATION;
	}

}
