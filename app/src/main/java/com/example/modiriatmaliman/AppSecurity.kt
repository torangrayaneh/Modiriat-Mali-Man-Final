package com.example.modiriatmaliman

import android.app.AlertDialog
import android.app.KeyguardManager
import android.os.Build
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
     * Uses fingerprint when available and the device PIN/password/pattern as
     * the alternative. A fingerprint sensor is never required.
     */
    fun requireFingerprint(activity: FragmentActivity, onSuccess: () -> Unit) {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isDeviceSecure) {
            AlertDialog.Builder(activity)
                .setTitle("ورود امن به مدیریت مالی من")
                .setMessage("برای ورود، ابتدا از تنظیمات گوشی یک قفل صفحه شامل رمز عبور، پین یا الگو فعال کنید. وجود حسگر اثر انگشت لازم نیست.")
                .setPositiveButton("متوجه شدم") { _, _ -> activity.finish() }
                .setCancelable(false)
                .show()
            return
        }

        val manager = BiometricManager.from(activity)
        val state = manager.canAuthenticate(AUTHENTICATORS)

        // On devices without a biometric sensor, Android's device credential
        // is still a valid authentication method. Do not reject these devices
        // merely because biometric hardware/enrollment is unavailable.
        val credentialOnlyDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS

        if (state != BiometricManager.BIOMETRIC_SUCCESS && !credentialOnlyDevice) {
            val message = when (state) {
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "احراز هویت فعلاً در دسترس نیست. لطفاً دوباره تلاش کنید."
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                    "برای ورود امن، به‌روزرسانی امنیتی گوشی را نصب کنید."
                else ->
                    "ورود با قفل صفحه در این نسخه اندروید پشتیبانی نمی‌شود. لطفاً اندروید گوشی را به‌روزرسانی کنید."
            }
            AlertDialog.Builder(activity)
                .setTitle("ورود امن به مدیریت مالی من")
                .setMessage(message)
                .setPositiveButton("بستن") { _, _ -> activity.finish() }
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
                    if (activity.isFinishing || activity.isDestroyed) return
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
            .setSubtitle("با اثر انگشت یا رمز عبور، پین یا الگوی قفل گوشی وارد شوید")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()

        prompt.authenticate(info)
    }
}
