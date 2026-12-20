package com.example.modiriatmaliman

import android.app.AlertDialog
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object AppSecurity {
    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    /**
     * Authenticate with a strong biometric when available, or fall back to
     * the phone's screen-lock PIN/password/pattern. Phones without a
     * fingerprint sensor can therefore still enter the app securely.
     */
    fun requireFingerprint(activity: FragmentActivity, onSuccess: () -> Unit) {
        val manager = BiometricManager.from(activity)
        val state = manager.canAuthenticate(AUTHENTICATORS)

        if (state != BiometricManager.BIOMETRIC_SUCCESS) {
            val message = when (state) {
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "برای ورود، ابتدا قفل صفحه گوشی (رمز عبور، پین یا الگو) را در تنظیمات فعال کنید."
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "حسگر اثر انگشت در دسترس نیست؛ برای ورود باید قفل صفحه گوشی را فعال کنید."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "احراز هویت فعلاً در دسترس نیست. قفل صفحه گوشی را بررسی کنید."
                else ->
                    "برای ورود امن، قفل صفحه گوشی را فعال کنید و دوباره تلاش کنید."
            }
            AlertDialog.Builder(activity)
                .setTitle("ورود امن به مدیریت مالی من")
                .setMessage(message)
                .setPositiveButton("متوجه شدم") { _, _ -> activity.finish() }
                .setCancelable(false)
                .show()
            return
        }

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    Toast.makeText(
                        activity,
                        "ورود انجام نشد: $errString",
                        Toast.LENGTH_LONG
                    ).show()
                    activity.finish()
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ورود امن به مدیریت مالی من")
            .setSubtitle("با اثر انگشت یا رمز عبور / پین قفل صفحه گوشی وارد شوید")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()

        prompt.authenticate(info)
    }
}
