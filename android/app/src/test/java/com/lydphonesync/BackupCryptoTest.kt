package com.lydphonesync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCryptoTest {
    @Test fun encryptedPayloadRoundTrips() {
        val key = BackupCrypto.generateDataKey()
        val original = "local test fixture, not personal data".toByteArray()
        val encrypted = BackupCrypto.encrypt(original, key, "contacts", 1)
        assertNotEquals(String(original), String(encrypted))
        assertArrayEquals(original, BackupCrypto.decrypt(encrypted, key, "contacts", 1))
    }

    @Test fun payloadCannotBeOpenedUnderDifferentCategoryOrVersion() {
        val key = BackupCrypto.generateDataKey()
        val original = byteArrayOf(1, 2, 3)
        val encrypted = BackupCrypto.encrypt(original, key, "contacts", 2)
        assertArrayEquals(original, BackupCrypto.decrypt(encrypted, key, "contacts", 2))
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(encrypted, key, "app-inventory", 2) }
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(encrypted, key, "contacts", 3) }
    }

    @Test fun recoveryBundleRestoresTheSameKey() {
        val key = BackupCrypto.generateDataKey()
        val code = BackupCrypto.generateRecoveryCode()
        val bundle = BackupCrypto.createRecoveryBundle(key, code)
        val restored = BackupCrypto.restoreDataKey(bundle, code)
        val originalPayload = "backup fixture".toByteArray()
        val encrypted = BackupCrypto.encrypt(originalPayload, key, "contacts")
        assertArrayEquals(originalPayload, BackupCrypto.decrypt(encrypted, restored, "contacts"))
    }

    @Test fun wrongRecoveryCodeCannotRestoreKey() {
        val key = BackupCrypto.generateDataKey()
        val bundle = BackupCrypto.createRecoveryBundle(key, BackupCrypto.generateRecoveryCode())
        assertThrows(Exception::class.java) {
            BackupCrypto.restoreDataKey(bundle, BackupCrypto.generateRecoveryCode())
        }
    }

    @Test fun tamperingIsDetected() {
        val key = BackupCrypto.generateDataKey()
        val encrypted = BackupCrypto.encrypt(byteArrayOf(7, 8, 9), key, "contacts")
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { BackupCrypto.decrypt(encrypted, key, "contacts") }
    }
}
