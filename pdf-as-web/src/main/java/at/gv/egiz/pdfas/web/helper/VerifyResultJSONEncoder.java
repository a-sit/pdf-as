package at.gv.egiz.pdfas.web.helper;

import iaik.x509.X509Certificate;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import lombok.NonNull;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;

public class VerifyResultJSONEncoder implements VerifyResultEncoder {

	private static final Logger logger = LoggerFactory
			.getLogger(VerifyResultJSONEncoder.class);

	public void produce(@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response, @NonNull List<SignatureVerificationResult> results)
			throws IOException {
		StringBuilder sb = new StringBuilder();

		sb.append("{\"signatures\":[");
		for (int i = 0; i < results.size(); i++) {
			SignatureVerificationResult result = results.get(i);

			X509Certificate cert = (X509Certificate) result
					.signerCertificate();

			int certCode = result.certificateCheck().code();
			String certMessage = result.certificateCheck().message();

			int valueCode = result.valueCheckCode().code();
			String valueMessage = result.valueCheckCode().message();

			ErrorData error = result.verificationError();

			sb.append("{");
			if (result.verificationDone()) {
				sb.append("\"processed\":\"" + result.verificationDone()
						+ "\", ");
				sb.append("\"signedBy\":\"" + cert.getSubjectDN().getName()
						+ "\", ");
				sb.append("\"certCode\":\"" + certCode + "\", ");
				sb.append("\"certMessage\":\"" + certMessage + "\", ");
				sb.append("\"valueCode\":\"" + valueCode + "\", ");
				sb.append("\"valueMessage\":\"" + valueMessage + "\"");
				if (error != null) {
					sb.append(", ");
					sb.append("\"error\":\"" + error.message()
							+ "\"");
				}
				sb.append(", ");
				sb.append("\"certificate\":\"signCert;pdfas_id=" + request.getSession().getId() +
						"?SIGID=" + i + "\", ");
				sb.append("\"signedData\":\"signData;pdfas_id=" + request.getSession().getId() +
						"?SIGID=" + i + "\"");
			} else {
				sb.append("\"processed\":\"" + result.verificationDone()
						+ "\"");
			}

			sb.append("}");
			
			if(i < results.size() - 1) {
				sb.append(",");
			}
		}
		sb.append("]}");

		response.setContentType("application/json");
		OutputStream os = response.getOutputStream();
		os.write(sb.toString().getBytes());
		os.close();
	}

}
