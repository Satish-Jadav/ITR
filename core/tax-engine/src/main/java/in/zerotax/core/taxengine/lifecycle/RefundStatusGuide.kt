package `in`.zerotax.core.taxengine.lifecycle

/**
 * Plain-language meaning of the return and refund statuses the e-Filing portal shows, and what
 * to do next. The user reads the status on the portal (e-File > Income Tax Returns > View Filed
 * Returns) and picks it here; ZeroTax doesn't fetch it.
 */
enum class PortalRefundStatus(val portalLabel: String) {
    NOT_VERIFIED("Submitted and pending for e-Verification"),
    UNDER_PROCESSING("Successfully e-Verified / Under processing"),
    PROCESSED_REFUND_DUE("Processed with refund due"),
    REFUND_ISSUED("Refund issued"),
    REFUND_FAILED("Refund failed"),
    PROCESSED_NO_DEMAND_NO_REFUND("Processed with no demand and no refund"),
    PROCESSED_DEMAND_DUE("Processed with demand due"),
    DEFECTIVE("Defective return notice u/s 139(9)")
}

data class RefundStatusAdvice(val meaning: String, val nextStep: String, val urgent: Boolean = false)

object RefundStatusGuide {

    fun advise(status: PortalRefundStatus): RefundStatusAdvice = when (status) {
        PortalRefundStatus.NOT_VERIFIED -> RefundStatusAdvice(
            meaning = "The return was uploaded but isn't verified yet, so it won't be processed.",
            nextStep = "Verify it within 30 days of uploading, with Aadhaar OTP or net banking. After 30 days it's treated as filed on the day you verify, and late-filing rules can apply.",
            urgent = true
        )
        PortalRefundStatus.UNDER_PROCESSING -> RefundStatusAdvice(
            meaning = "CPC has your verified return and is processing it.",
            nextStep = "Nothing to do. When it's processed you'll get an intimation under section 143(1) by email; compare it with your return using the check above."
        )
        PortalRefundStatus.PROCESSED_REFUND_DUE -> RefundStatusAdvice(
            meaning = "The return is processed and a refund is due. The Income Tax Department's refund banker sends it to your bank.",
            nextStep = "Make sure your refund bank account is pre-validated and EVC-enabled on the portal (Profile > My Bank Account). Refunds usually follow within a few weeks."
        )
        PortalRefundStatus.REFUND_ISSUED -> RefundStatusAdvice(
            meaning = "The refund has been sent to your bank account.",
            nextStep = "Check your bank statement. If interest under section 244A was due, it's included in the refund amount."
        )
        PortalRefundStatus.REFUND_FAILED -> RefundStatusAdvice(
            meaning = "The refund couldn't be paid, usually because the bank account isn't validated, is closed, or the name or PAN doesn't match.",
            nextStep = "Fix or re-validate the bank account on the portal, then raise a Refund Reissue request (Services > Refund Reissue).",
            urgent = true
        )
        PortalRefundStatus.PROCESSED_NO_DEMAND_NO_REFUND -> RefundStatusAdvice(
            meaning = "The return is processed, and you neither owe tax nor get a refund.",
            nextStep = "If you expected a refund, compare the 143(1) intimation with your return using the check above."
        )
        PortalRefundStatus.PROCESSED_DEMAND_DUE -> RefundStatusAdvice(
            meaning = "CPC worked out more tax than your return showed.",
            nextStep = "Compare the 143(1) intimation with your return above. Pay within 30 days if it's right, or respond to the demand on the portal if it isn't.",
            urgent = true
        )
        PortalRefundStatus.DEFECTIVE -> RefundStatusAdvice(
            meaning = "The return has a defect, such as missing income or a TDS claim without the matching income.",
            nextStep = "Respond within 15 days of the notice under e-Proceedings, usually by filing a corrected return. If you don't, the return can be treated as invalid.",
            urgent = true
        )
    }
}
