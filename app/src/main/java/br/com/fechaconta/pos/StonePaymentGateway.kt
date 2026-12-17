package br.com.fechaconta.pos

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Dados fechados pelo backend antes de iniciar uma cobrança. */
data class PaymentAttempt(
    val paymentAttemptId: String,
    val amountCents: Long,
    val transactionType: TransactionType,
    val installmentType: InstallmentType = InstallmentType.NONE,
    val installmentCount: Int? = null,
    val orderId: String,
    val stoneOrderReference: String? = null
) {
    init {
        require(paymentAttemptId.isNotBlank()) { "paymentAttemptId obrigatório" }
        require(amountCents in 0..999_999_999) { "amountCents fora do limite do Deeplink Stone" }
        require(orderId.matches(Regex("\\d+"))) {
            "orderId deve ser numérico conforme o contrato do Deeplink Stone"
        }
        if (installmentType != InstallmentType.NONE) {
            require(installmentCount != null && installmentCount in 2..99) {
                "Quantidade de parcelas inválida"
            }
        }
    }
}

enum class TransactionType(val wireValue: String) {
    DEBIT("DEBIT"),
    CREDIT("CREDIT"),
    VOUCHER("VOUCHER"),
    INSTANT_PAYMENT("INSTANT_PAYMENT"),
    PIX("PIX")
}

enum class InstallmentType(val wireValue: String) {
    MERCHANT("MERCHANT"),
    ISSUER("ISSUER"),
    NONE("NONE")
}

data class StonePaymentResult(
    val paymentAttemptId: String,
    val code: String?,
    val success: Boolean,
    val atk: String?,
    val itk: String?,
    val authorizationCode: String?,
    val brand: String?,
    val transactionType: String?,
    val amount: String?,
    val orderId: String?,
    val message: String?,
    val maskedPan: String?
)

class StonePaymentGateway(
    private val context: Context,
    private val returnScheme: String = "fechaconta"
) {
    fun startPayment(attempt: PaymentAttempt) {
        val uri = Uri.Builder()
            .scheme("payment-app")
            .authority("pay")
            .appendQueryParameter("return_scheme", returnScheme)
            .appendQueryParameter("amount", attempt.amountCents.toString())
            .appendQueryParameter("editable_amount", "0")
            .appendQueryParameter("transaction_type", attempt.transactionType.wireValue)
            .apply {
                if (attempt.transactionType == TransactionType.CREDIT) {
                    appendQueryParameter("installment_type", attempt.installmentType.wireValue)
                    if (attempt.installmentType != InstallmentType.NONE) {
                        attempt.installmentCount?.let { appendQueryParameter("installment_count", it.toString()) }
                    }
                }
            }
            .appendQueryParameter("order_id", attempt.orderId)
            .build()

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            throw StonePaymentUnavailableException(
                "Aplicativo de pagamento Stone não encontrado no terminal",
                error
            )
        }
    }

    companion object {
        fun parseResult(intent: Intent, paymentAttemptId: String): StonePaymentResult? {
            val data = intent.data ?: return null
            if (data.host != "pay-response") return null

            val code = data.getQueryParameter("code")
            val success = code == "0"
            return StonePaymentResult(
                paymentAttemptId = paymentAttemptId,
                code = code,
                success = success,
                atk = data.getQueryParameter("atk"),
                itk = data.getQueryParameter("itk"),
                authorizationCode = data.getQueryParameter("authorization_code"),
                brand = data.getQueryParameter("brand"),
                transactionType = data.getQueryParameter("type"),
                amount = data.getQueryParameter("amount"),
                orderId = data.getQueryParameter("order_id"),
                message = data.getQueryParameter("message")
                    ?: data.getQueryParameter("reason"),
                // O PAN completo nunca deve ser persistido ou enviado ao backend.
                maskedPan = data.getQueryParameter("pan")?.let(::maskPan)
            )
        }

        private fun maskPan(value: String): String? {
            if (value.isBlank()) return null
            return if (value.length <= 10) "[masked]" else value.take(6) + "****" + value.takeLast(4)
        }
    }
}

class StonePaymentUnavailableException(message: String, cause: Throwable) : Exception(message, cause)
