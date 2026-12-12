package at.gv.egiz.pdfas.lib.api.verify;

import java.util.List;
import lombok.NonNull;

/** The verified document and the results for its signatures, in verification order. */
public record VerificationResult(byte @NonNull[] inputData, List<SignatureVerificationResult> results) { }
