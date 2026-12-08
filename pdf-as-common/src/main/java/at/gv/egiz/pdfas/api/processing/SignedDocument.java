package at.gv.egiz.pdfas.api.processing;

import java.io.Serializable;

import at.gv.egiz.pdfas.api.ws.PDFASVerificationResponse;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor(access = AccessLevel.PACKAGE)
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public class SignedDocument implements Serializable {

	private static final long serialVersionUID = 5409915106152807937L;

	  Long signingTimestamp;
	
	  byte[] outputData;

	  String fileName;
	  
	  String signerCertificate;
	 
	  PDFASVerificationResponse verificationResponse;
	
}
