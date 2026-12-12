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
package at.gv.egiz.pdfas.web.servlets;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import at.gv.egiz.pdfas.common.exceptions.ErrorConstants;
import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper;

public class PDFSignatureData extends HttpServlet {

	private static final Logger logger = LoggerFactory
			.getLogger(PDFSignatureData.class);

	public static final String SIGN_ID = "SIGID";

	/**
	 * @see HttpServlet#HttpServlet()
	 */
	public PDFSignatureData() {
		super();
	}

	/**
	 * @see HttpServlet#doGet(HttpServletRequest request, HttpServletResponse
	 *      response)
	 */
	protected void doGet(HttpServletRequest request,
			HttpServletResponse response) throws ServletException, IOException {
		this.process(request, response);
	}

	/**
	 * @see HttpServlet#doPost(HttpServletRequest request, HttpServletResponse
	 *      response)
	 */
	protected void doPost(HttpServletRequest request,
			HttpServletResponse response) throws ServletException, IOException {
		this.process(request, response);
	}

	protected void process(HttpServletRequest request,
			HttpServletResponse response) throws ServletException, IOException {
		try {
			if(request.getParameter(SIGN_ID) == null) {
				throw new PDFASError(ErrorConstants.ERROR_SET_INVALID_SETTINGS_OBJ, "Missing Parameter");
			}
			
			String sigID = request.getParameter(SIGN_ID);

			int id = Integer.parseInt(sigID);

			VerificationResult vResult = PdfAsHelper
					.getVerificationResult(request);

			if (id >= 0 && id < vResult.results().size()) {
				int[] byteRanges = vResult.results().get(id).signedByteRanges();
				if (byteRanges.length < 2 || byteRanges.length % 2 != 0) {
					logger.warn("Refusing to return verification result data for illegal signature byte range length {}", byteRanges.length);
					response.sendError(HttpServletResponse.SC_NOT_FOUND);
					return;
				}
				int revisionLength = 0;
				for (int i = 0; i < byteRanges.length; i += 2) {
					long end = (long) byteRanges[i] + byteRanges[i + 1];
					if (byteRanges[i] < revisionLength || byteRanges[i + 1] < 0
							|| end > vResult.inputData().length) {
						logger.warn("Refusing to return verification result data for illegal range ({} at {})", Arrays.toString(byteRanges), i);
						response.sendError(HttpServletResponse.SC_NOT_FOUND);
						return;
					}
					revisionLength = (int) end;
				}
				
				response.setHeader(
						"Content-Disposition",
						"inline;filename=signed_data_" + id + ".pdf");
				response.setContentType("application/pdf");
				response.setHeader("X-Content-Type-Options", "nosniff");
				OutputStream os = response.getOutputStream();
				// Keep the signature contents gap, but exclude later PDF revisions.
				os.write(vResult.inputData(), 0, revisionLength);
				os.close();
			} else {
				logger.warn("Verification DATA not found! for id {} in session {}", request.getParameter(SIGN_ID), request.getSession().getId());
				response.sendError(HttpServletResponse.SC_NOT_FOUND);
			}
		} catch (NumberFormatException e) {
			logger.warn("Verification DATA not found! for id {} in session {}", request.getParameter(SIGN_ID), request.getSession().getId());
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
		} catch (PdfAsException e) {
			logger.warn("Verification DATA not found:", e);
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
		} 
	}

}
