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
package at.gv.egiz.pdfas.lib.impl.verify;

import iaik.x509.X509Certificate;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.pdfas.lib.api.verify.SignatureCheck;
import at.gv.egiz.pdfas.lib.api.verify.VerifyResult;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

public class VerifyResultImpl implements VerifyResult {

	@Setter @Getter
	private boolean verificationDone;
	@Setter @Getter
    private boolean qualifiedCertificate;
	@Getter
	private ErrorData verificationError;
	@Setter @Getter
    private SignatureCheck certificateCheck;
	@Setter @Getter
    private SignatureCheck valueCheckCode;
	@Setter @Getter
    private SignatureCheck manifestCheckCode;
    @Setter @Getter
	private SignatureInputData signatureData;
	// Jackson session-storage port: add a property-specific codec through a session-mapper mix-in.
	// Serialize only getEncoded() as Base64 DER; reconstruct with new iaik.x509.X509Certificate(bytes).
	// Preserve nulls and keep Jackson configuration out of this library.
	@Setter @Getter
    private X509Certificate signerCertificate;

	public void setVerificationException(@NonNull PdfAsException e) {
		verificationError = ErrorData.from(e, false);
	}

}
