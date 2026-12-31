package com.example.shield

/**
 * Shared safety whitelist ensuring payment, UPI, banking, dialer, and critical
 * system packages are NEVER shown in the block picker or interrupted by Usage Guard.
 */
object PaymentSafety {

    val PROTECTED_PAYMENT_PACKAGES = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay (GPay)
        "com.google.android.apps.walletnfcrel",   // Google Wallet
        "com.phonepe.app",                        // PhonePe
        "com.phonepe.app.business",               // PhonePe Business
        "net.one97.paytm",                        // Paytm
        "com.paytm.business",                     // Paytm Business
        "in.org.npci.upiapp",                     // BHIM UPI
        "com.dreamplug.androidapp",               // CRED
        "com.mobikwik_new",                       // MobiKwik
        "com.freecharge.android",                 // Freecharge
        "com.naviapp",                            // Navi UPI
        "com.slice.pay",                          // slice
        "com.csam.icici.bank.imobile",            // iMobile ICICI
        "com.sbi.lotusintouch",                   // YONO SBI
        "com.sbi.upi",                            // BHIM SBI Pay
        "com.snapwork.hdfc",                      // HDFC Bank
        "com.msf.kbank.mobile",                   // Kotak 811
        "com.axis.mobile",                        // Axis Mobile
        "com.samsung.android.spay",               // Samsung Pay
        "com.bankofbaroda.mconnect"               // bob World
    )

    private val IGNORED_SYSTEM_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.phone",
        "com.android.emergency"
    )

    fun isProtectedPaymentPackage(pkg: String): Boolean {
        if (pkg in PROTECTED_PAYMENT_PACKAGES) return true
        val lower = pkg.lowercase()
        return lower.contains(".upi") ||
            lower.contains("npci") ||
            lower.contains("paisa") ||
            lower.contains("paytm") ||
            lower.contains("phonepe") ||
            lower.contains(".bank.") ||
            lower.contains("banking") ||
            lower.endsWith(".bank")
    }

    fun isProtectedPaymentOrSystemApp(pkg: String): Boolean {
        return pkg in IGNORED_SYSTEM_PACKAGES ||
            pkg.contains("launcher", ignoreCase = true) ||
            isProtectedPaymentPackage(pkg)
    }
}
