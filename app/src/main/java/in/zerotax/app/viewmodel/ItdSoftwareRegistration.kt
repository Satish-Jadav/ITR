package `in`.zerotax.app.viewmodel

/**
 * The software ID the Income Tax Department gives a registered e-return intermediary (ERI).
 * Every return file names it in CreationInfo, and the e-Filing portal rejects a file whose ID
 * isn't registered. Until ZeroTax completes ERI registration this stays empty, and the app
 * says so instead of building a file the portal would refuse.
 */
object ItdSoftwareRegistration {
    /** "SW" followed by 8 digits, from the ERI registration. */
    const val SOFTWARE_ID: String = ""
    const val SOFTWARE_VERSION: String = "1.0.0"
    /** City of the registered intermediary, set together with [SOFTWARE_ID]. */
    const val INTERMEDIARY_CITY: String = ""
}
