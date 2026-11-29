package at.gv.egiz.pdfas.lib.api

import at.gv.egiz.pdfas.common.utils.ByteRange
import at.gv.egiz.pdfas.common.exceptions.PdfAsException
import at.gv.egiz.pdfas.lib.api.sign.IAsyncSigner
import at.gv.egiz.pdfas.lib.api.sign.SignParameter
import at.gv.egiz.pdfas.lib.api.sign.SignResult
import at.gv.egiz.pdfas.lib.impl.ErrorExtractor
import at.gv.egiz.pdfas.lib.impl.PdfAsImpl
import at.gv.egiz.pdfas.lib.impl.status.RequestedSignature
import jakarta.activation.DataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import java.io.OutputStream

/** Wrapper to avoid bridging through [PdfAs.signAsync]'s Future wrappers for Kotlin signers. */
suspend fun PdfAs.signSuspend(param: SignParameter, document: DataSource, signer: IAsyncSigner, output: OutputStream): SignResult {
    if (signer !is ISuspendingSigner) return signAsync(param, document, signer, output).await()
    this as PdfAsImpl
    val state1 = startSign(param, document)
    val data = try {
        signer.getCertificateDataSuspend(state1.signParameter)
    } catch (x: Throwable) {
        throw ErrorExtractor.searchPdfAsError(x, state1.status)
    }
    val state2 = state1.setCertificate(data.cert, data.pdfFilter, data.pdfSubFilter)
    val signature = try {
        signer.signSuspend(state2.signatureData, state2.signatureDataByteRange, state2.signParameter, state2.requestedSignature)
    } catch (x: Throwable) {
        throw ErrorExtractor.searchPdfAsError(x, state2.status)
    }
    return state2.setSignature(signature).finishSign(output)
}

/** Helper interface for Kotlin consumers. Bridges Kotlin suspend function implementations to Java's [IAsyncSigner]. */
interface ISuspendingSigner : IAsyncSigner {
    val coroutineScope: CoroutineScope

    @Throws(PdfAsException::class) suspend fun getCertificateDataSuspend(
        parameter: SignParameter): IAsyncSigner.CertificateData
    @Throws(PdfAsException::class) suspend fun signSuspend(
        input: ByteArray, byteRange: ByteRange, parameter: SignParameter, requestedSignature: RequestedSignature): ByteArray

    override fun getCertificateData(parameter: SignParameter) =
        coroutineScope.future { getCertificateDataSuspend(parameter) }.minimalCompletionStage()
    override fun sign(input: ByteArray, byteRange: ByteRange, parameter: SignParameter, requestedSignature: RequestedSignature) =
        coroutineScope.future { signSuspend(input, byteRange, parameter, requestedSignature) }.minimalCompletionStage()
}
