package at.gv.egiz.pdfas.lib.api.verify;

import java.util.List;

/** The verified document and the results for its signatures, in verification order. */
public record VerificationResult(byte[] inputData, List<SignatureVerificationResult> results) { }
