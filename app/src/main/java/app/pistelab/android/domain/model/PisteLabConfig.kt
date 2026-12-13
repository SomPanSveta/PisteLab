package app.pistelab.android.domain.model

object PisteLabConfig {
    const val APP_NAME = "PisteLab"
    const val DEEP_LINK_SCHEME = "pistelab"
    const val APP_DOMAIN = "pistelab.app"
    const val HTTP_USER_AGENT = "PisteLab-Android/1.0"

    /**
     * Enables voluntary external donation links in direct GitHub APK distributions.
     * Set to `false` if ever publishing a Google Play Store flavor.
     */
    const val ENABLE_EXTERNAL_TIPS = true
    const val KOFI_SUPPORT_URL = "https://ko-fi.com/sompansveta"
    const val REVOLUT_SUPPORT_URL = "https://revolut.me/markomico"
    const val PAYPAL_SUPPORT_URL = ""
}
