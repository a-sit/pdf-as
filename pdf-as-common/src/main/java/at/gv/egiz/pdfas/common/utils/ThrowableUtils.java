package at.gv.egiz.pdfas.common.utils;

import java.util.concurrent.CancellationException;

import lombok.NonNull;
import lombok.SneakyThrows;

public final class ThrowableUtils {
    private ThrowableUtils() { }

    /** Internal helper: returns the same throwable, or rethrows it using Arrow's JVM fatal-error policy. */
    @SneakyThrows
    public static @NonNull Throwable nonFatalOrThrow(@NonNull Throwable error) {
        if (error instanceof VirtualMachineError
                || error instanceof ThreadDeath
                || error instanceof InterruptedException
                || error instanceof LinkageError
                || error instanceof CancellationException) {
            throw error;
        }
        return error;
    }
}
