package at.gv.egiz.pdfas.web.helper;

import iaik.x509.X509Certificate;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import lombok.NonNull;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;

public class VerifyResultHTMLEncoder implements VerifyResultEncoder {

	public void produce(@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response, @NonNull List<SignatureVerificationResult> results) throws IOException {
		StringBuilder sb = new StringBuilder();
		
		sb.append("<html><head><title></title></head><body>");
		sb.append("<h3>Verification Results for: " + PdfAsHelper.getPDFFileName(request) + "</h3>");
		sb.append("<table style=\"width:100%\" border='1' >");
		
		sb.append("<tr>");
		
		sb.append("<th>Signature</th>");
		sb.append("<th>Processed</th>");
		sb.append("<th>Signed By</th>");
		sb.append("<th>Cert Code</th>");
		sb.append("<th>Cert Message</th>");
		sb.append("<th>Value Code</th>");
		sb.append("<th>Value Message</th>");
		sb.append("<th>Error</th>");
		sb.append("<th>Certificate</th>");
		sb.append("<th>Signed Data</th>");
		
		sb.append("</tr>");
		
		for (int i = 0; i < results.size(); i++) {
			SignatureVerificationResult result = results.get(i);
			sb.append("<tr>");
			
			sb.append("<td>" + i + "</td>");			
			
			if (result.verificationDone()) {
				sb.append("<td>YES</td>");
				int certCode = result.certificateCheck().code();
				String certMessage = result.certificateCheck().message();

				int valueCode = result.valueCheckCode().code();
				String valueMessage = result.valueCheckCode().message();

				ErrorData error = result.verificationError();
				
				X509Certificate cert = (X509Certificate)result.signerCertificate();
				
				sb.append("<td>" + cert.getSubjectDN().getName() + "</td>");
				sb.append("<td>" + certCode + "</td>");
				sb.append("<td>" + certMessage + "</td>");
				sb.append("<td>" + valueCode + "</td>");
				sb.append("<td>" + valueMessage + "</td>");
				if(error != null) {
					sb.append("<td>" + error.message() + "</td>");
				} else {
					sb.append("<td>-</td>");
				}
				if(result.qualifiedCertificate()) {
					sb.append("<td><a href=\"signCert;pdfas_id=" + request.getSession().getId() +
						"?SIGID=" + i + "\">here</a> (QC)</td>");
				} else {
					sb.append("<td><a href=\"signCert;pdfas_id=" + request.getSession().getId() +
						"?SIGID=" + i + "\">here</a></td>");
				}
				sb.append("<td><a href=\"signData;pdfas_id=" + request.getSession().getId() +
						"?SIGID=" + i + "\">here</a></td>");
				
			} else {
				sb.append("<td>NO</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
				sb.append("<td>-</td>");
			}
			
			
			sb.append("</tr>");
		}
		sb.append("</table>");
		sb.append("</body></html>");
		
		response.setContentType("text/html");
		OutputStream os = response.getOutputStream();
		os.write(sb.toString().getBytes());
		os.close();
	}

}
