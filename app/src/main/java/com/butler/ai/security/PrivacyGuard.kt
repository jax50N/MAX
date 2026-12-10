package com.butler.ai.security

object PrivacyGuard {
    private val packages = listOf("bank", "upi", "paisa", "phonepe", "paytm", "bhim", "wallet", "paypal", "cred",
        "sbi", "hdfc", "icici", "axis", "kotak", "federal", "canara", "password", "lastpass", "bitwarden",
        "keepass", "dashlane", "authenticator", "authy", "messaging", "mms")
    private val words = Regex("(?i)\\b(otp|one[- ]time|passwords?|passcode|pin|cvv|upi|bank|account|a/c|debit|credit|" +
        "aadhaar|gpay|google pay|phonepe|paytm|verification code)\\b|ഒടിപി|പാസ്‌?വേഡ്|ബാങ്ക്|അക്കൗണ്ട്")
    private val longNumber = Regex("\\d{4,}|\\d(?:[ -]?\\d){7,}")

    fun isBlockedApp(pkg: String, label: String = "") =
        packages.any { pkg.lowercase().contains(it) } || words.containsMatchIn(label)

    fun isSensitive(text: String) = words.containsMatchIn(text) || longNumber.containsMatchIn(text)
}
