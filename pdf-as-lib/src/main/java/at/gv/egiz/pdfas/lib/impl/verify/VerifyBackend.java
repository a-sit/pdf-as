package at.gv.egiz.pdfas.lib.impl.verify;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import jakarta.activation.DataSource;
import lombok.NonNull;

public interface VerifyBackend {
	public @NonNull VerificationResult verify(@NonNull VerifyParameter parameter, @NonNull DataSource document) throws PDFASError;
}
