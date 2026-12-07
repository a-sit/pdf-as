package at.gv.egiz.pdfas.web.stats;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import java.util.Arrays;
import java.util.List;
import lombok.NonNull;

public record ErrorData(String message, List<String> stackTrace, String exceptionType, Long errorCode) {
    public static @NonNull ErrorData from(@NonNull Throwable error, boolean includeStackTrace) {
        return new ErrorData(error.getMessage(),
                includeStackTrace ? Arrays.stream(error.getStackTrace()).map(StackTraceElement::toString).toList() : List.of(),
                error.getClass().getSimpleName(), error instanceof PDFASError pdfAsError ? pdfAsError.getCode() : null);
    }
}
