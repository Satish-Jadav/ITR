package `in`.zerotax.app.ui.ca

import `in`.zerotax.app.viewmodel.ZeroTaxUiState
import `in`.zerotax.core.model.CaProfile

/**
 * The CA details the user entered for their plan, and nothing else. ZeroTax has no ICAI
 * check, so the profile is never marked verified, and a blank name stays blank rather
 * than showing a sample CA.
 */
internal fun caProfileFromUser(uiState: ZeroTaxUiState): CaProfile = CaProfile(
    membershipNumber = uiState.planSpecificCaMembership.ifBlank { "Not added" },
    caName = uiState.planSpecificCaName.ifBlank { "No CA added yet" },
    firmRegistrationNumber = null,
    email = "",
    phone = "",
    isIcaiVerified = false,
    activeClientsCount = 0
)
