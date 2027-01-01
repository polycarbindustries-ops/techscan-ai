package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublicOnlineEvidenceFetcherTest {
    @Test fun acceptsPublicHttpsDocumentationUrl() {
        assertNull(PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://developer.android.com/guide"))
    }
    @Test fun rejectsPlainHttp() {
        assertEquals("Only HTTPS public pages are allowed.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("http://example.com/docs"))
    }
    @Test fun rejectsLocalAndIncompleteHosts() {
        assertEquals("Local or incomplete hostnames are not allowed.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://localhost/docs"))
        assertEquals("Local or incomplete hostnames are not allowed.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://printer.local/docs"))
    }
    @Test fun rejectsCredentialsNonstandardPortsAndIpLiterals() {
        assertEquals("URLs containing usernames or passwords are not allowed.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://user:pass@example.com/docs"))
        assertEquals("Only the standard HTTPS port is allowed.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://example.com:8443/docs"))
        assertEquals("IP-address URLs are not allowed; use a public domain name.", PublicOnlineEvidenceFetcher.validatePublicHttpsUrl("https://192.0.2.1/docs"))
    }
    @Test fun rejectsPrivateAndSpecialUseDnsAddresses() {
        assertEquals(false, PublicOnlineEvidenceFetcher.isPublicUnicast(java.net.InetAddress.getByName("127.0.0.1")))
        assertEquals(false, PublicOnlineEvidenceFetcher.isPublicUnicast(java.net.InetAddress.getByName("10.0.0.5")))
        assertEquals(false, PublicOnlineEvidenceFetcher.isPublicUnicast(java.net.InetAddress.getByName("192.0.2.1")))
        assertEquals(true, PublicOnlineEvidenceFetcher.isPublicUnicast(java.net.InetAddress.getByName("8.8.8.8")))
    }

    @Test fun requiresExplicitConfirmationBeforeFetching() {
        val result = PublicOnlineEvidenceFetcher.fetch("https://developer.android.com/guide", false)
        assertEquals(false, result.success)
        assertEquals("User confirmation is required before online access.", result.status)
    }
}
