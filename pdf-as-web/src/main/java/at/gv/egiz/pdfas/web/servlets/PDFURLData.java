package at.gv.egiz.pdfas.web.servlets;

import at.gv.egiz.pdfas.common.utils.PDFUtils;
import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.lib.api.StatusRequest;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.OutputStream;

public class PDFURLData extends HttpServlet {


    private static final Logger logger = LoggerFactory.getLogger(PDFURLData.class);

    /**
     * @see HttpServlet#HttpServlet()
     */
    public PDFURLData() {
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

        HttpSession session = request.getSession(false);
        StatusRequest status;
        try {
            status = PdfAsHelper.getStatusRequest(session);
        } catch (PDFASError e) {
            throw new ServletException(e);
        }
        if (!(status instanceof StatusRequest.Stage2 statusRequest)) {
            logger.info("No document awaiting signature in session");
            response.sendError(500, "no signed data found");
            return;
        }

        byte[] nonSignedData = statusRequest.getSignatureData();
        byte[] blackoutnonSignedData = PDFUtils.restoreUnsignedDocument(nonSignedData, statusRequest.getSignatureDataByteRange());

        response.setContentType("application/pdf");
        OutputStream os = response.getOutputStream();
        os.write(blackoutnonSignedData);
        os.close();
        logger.debug("pdf file transfer finished");
    }
}
