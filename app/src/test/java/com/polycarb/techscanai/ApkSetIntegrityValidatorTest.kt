package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ApkSetIntegrityValidatorTest {
    private fun base(path: String = "base.apk", signer: Set<String> = setOf("cert-a")) =
        ApkSetPart(path, "game.example", 42L, null, true, signer)

    private fun split(name: String, path: String = "$name.apk", signer: Set<String> = setOf("cert-a")) =
        ApkSetPart(path, "game.example", 42L, name, false, signer)

    @Test fun acceptsOneBaseAndUniqueMatchingSplits() {
        val result = ApkSetIntegrityValidator.validate(listOf(base(), split("config.arm64"), split("config.en")))
        assertTrue(result.valid)
        assertEquals("base.apk", result.baseFilePath)
        assertEquals(listOf("config.arm64.apk", "config.en.apk"), result.splitFilePaths)
        assertEquals("MATCHED", result.signerStatus)
    }

    @Test fun rejectsDifferentPackageOrVersion() {
        val result = ApkSetIntegrityValidator.validate(listOf(base(), split("config.en").copy(versionCode = 43L)))
        assertFalse(result.valid)
        assertTrue(result.error.contains("same package and version"))
    }

    @Test fun rejectsMissingOrMultipleBaseApks() {
        assertFalse(ApkSetIntegrityValidator.validate(listOf(split("config.en"))).valid)
        assertFalse(ApkSetIntegrityValidator.validate(listOf(base(), base("base-copy.apk"))).valid)
    }

    @Test fun rejectsDuplicateSplitNames() {
        val result = ApkSetIntegrityValidator.validate(listOf(base(), split("config.en", "one.apk"), split("config.en", "two.apk")))
        assertFalse(result.valid)
        assertTrue(result.error.contains("Duplicate split"))
    }

    @Test fun rejectsSignerMismatchWhenEvidenceAvailable() {
        val result = ApkSetIntegrityValidator.validate(listOf(base(), split("config.en", signer = setOf("cert-b"))))
        assertFalse(result.valid)
        assertTrue(result.error.contains("signer certificates do not match"))
    }

    @Test fun labelsUnavailableSignerEvidenceWithoutPretendingVerified() {
        val result = ApkSetIntegrityValidator.validate(listOf(base(signer = emptySet()), split("config.en", signer = emptySet())))
        assertTrue(result.valid)
        assertEquals("UNAVAILABLE", result.signerStatus)
    }

    @Test fun rejectsRepeatedFilePath() {
        assertFalse(ApkSetIntegrityValidator.validate(listOf(base(), split("config.en", "base.apk"))).valid)
    }
}
