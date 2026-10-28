package com.yasui

import com.yasui.domain.ebayLinkIn
import com.yasui.domain.legacyIdIn
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class ShareLinkTest {
    @Test fun findsTheEbayLinkInSharedText() {
        assertEquals("https://ebay.us/m/AbC123", ebayLinkIn("Check out this item on eBay! https://ebay.us/m/AbC123."))
        assertEquals("https://www.ebay.com/itm/123456789012", ebayLinkIn("mira https://example.com/x y https://www.ebay.com/itm/123456789012"))
        assertEquals("https://m.ebay.co.uk/itm/223344556677", ebayLinkIn("https://m.ebay.co.uk/itm/223344556677"))
        assertNull(ebayLinkIn("https://notebay.com/itm/123456789012"), "otro dominio")
        assertNull(ebayLinkIn("sin enlaces"))
    }

    @Test fun legacyIdFromLongLinks() {
        assertEquals("123456789012", legacyIdIn("https://www.ebay.com/itm/123456789012?mkcid=16&_trksid=p"))
        assertEquals("123456789012", legacyIdIn("https://www.ebay.com/itm/Fujifilm-X100V-Silver/123456789012"))
        assertEquals("123456789012", legacyIdIn("https://www.ebay.com/ulk/viewitem?item=123456789012"))
        assertNull(legacyIdIn("https://ebay.us/m/AbC123"), "corto: hay que seguir la redirección")
    }
}
