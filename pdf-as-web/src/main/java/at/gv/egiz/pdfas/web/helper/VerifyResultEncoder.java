package at.gv.egiz.pdfas.web.helper;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;

public interface VerifyResultEncoder {
	public void produce(HttpServletRequest request,
			HttpServletResponse response, 
			List<SignatureVerificationResult> results) throws IOException;
}
