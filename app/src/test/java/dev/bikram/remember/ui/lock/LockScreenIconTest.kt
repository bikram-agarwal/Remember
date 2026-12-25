package dev.bikram.remember.ui.lock

import dev.bikram.remember.R
import org.junit.Assert.assertEquals
import org.junit.Test

class LockScreenIconTest {
    @Test
    fun biometric_active_with_face_only_uses_face_icon_and_subtitle() {
        assertEquals(
            "face",
            resolveDeviceUnlockIcon(
                biometricActive = true,
                hasFace = true,
                hasFingerprint = false,
            ),
        )
        assertEquals(
            R.string.lock_unlock_with_face,
            resolveDeviceUnlockSubtitleRes(
                biometricActive = true,
                hasFace = true,
                hasFingerprint = false,
            ),
        )
    }

    @Test
    fun biometric_active_with_fingerprint_only_uses_fingerprint_icon_and_subtitle() {
        assertEquals(
            "fingerprint",
            resolveDeviceUnlockIcon(
                biometricActive = true,
                hasFace = false,
                hasFingerprint = true,
            ),
        )
        assertEquals(
            R.string.lock_unlock_with_fingerprint,
            resolveDeviceUnlockSubtitleRes(
                biometricActive = true,
                hasFace = false,
                hasFingerprint = true,
            ),
        )
    }

    @Test
    fun biometric_active_with_both_sensors_uses_fingerprint_icon_and_biometrics_subtitle() {
        assertEquals(
            "fingerprint",
            resolveDeviceUnlockIcon(
                biometricActive = true,
                hasFace = true,
                hasFingerprint = true,
            ),
        )
        assertEquals(
            R.string.lock_unlock_with_biometrics,
            resolveDeviceUnlockSubtitleRes(
                biometricActive = true,
                hasFace = true,
                hasFingerprint = true,
            ),
        )
    }

    @Test
    fun screen_lock_only_uses_password_icon_and_device_unlock_subtitle() {
        assertEquals(
            "password",
            resolveDeviceUnlockIcon(
                biometricActive = false,
                hasFace = true,
                hasFingerprint = true,
            ),
        )
        assertEquals(
            R.string.lock_use_device_unlock,
            resolveDeviceUnlockSubtitleRes(
                biometricActive = false,
                hasFace = true,
                hasFingerprint = true,
            ),
        )
    }
}
