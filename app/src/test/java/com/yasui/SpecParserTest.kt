package com.yasui

import com.yasui.domain.Specs
import com.yasui.domain.SpecParser
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

// Títulos reales de eBay (búsquedas de mini PC, oct 2026).
class SpecParserTest {
    private fun p(t: String) = SpecParser.parse(t)

    @Test fun keywordedTitles() {
        assertEquals(
            Specs(16, 256, "i5-9500T", "Tiny"),
            p("Lenovo ThinkCentre M720Q Tiny Desktop i5-9500T 16GB 256gb SSD Win 11 Pro PC WIFI"),
        )
        assertEquals(
            Specs(16, null, "i7-8700T", "Tiny"),
            p("Lenovo M720q Tiny i7-8700T 1x16GB WiFi Bluetooth Quiet Homelab Proxmox Mini PC").copy(storageGb = null),
        )
        assertEquals(16, p("Lenovo ThinkCentre Micro M720q i5-8500T 16GB DDR4 RAM 256GB").ramGb)
        assertEquals(256, p("Lenovo ThinkCentre Micro M720q i5-8500T 16GB DDR4 RAM 256GB").storageGb)
    }

    @Test fun bareSizesSmallerIsRam() {
        val s = p("LENOVO ThinkCentre M920q i7-8700T CPU @ 2.40GHz 16 GB 512 GB Mini PC Win11")
        assertEquals(16, s.ramGb)
        assertEquals(512, s.storageGb)
        assertEquals("Mini PC", s.formFactor)
    }

    @Test fun parenthesisAndTerabytes() {
        val s = p("Lenovo ThinkCentre M720q (16GB, 1TB NVMe SSD, i3-8100T) Win11P, Black")
        assertEquals(16, s.ramGb)
        assertEquals(1024, s.storageGb)
        assertEquals("i3-8100T", s.cpu)
    }

    // El caso que engaña al filtro de eBay: 16 GB es almacenamiento, no RAM.
    @Test fun storageIsNotRam() {
        val s = p("ASUS CHROMEBIT CS10 Mini PC Stick 2GB RAM 16GB  mdm locked")
        assertEquals(2, s.ramGb)
        // 16 GB sin palabra clave y < 32: no se adivina como disco.
        assertNull(s.storageGb)
        val hp = p("HP Chromebox J5N50UT Mini Intel CPU 4GB RAM 16GB")
        assertEquals(4, hp.ramGb)
    }

    @Test fun modules() {
        assertEquals(16, p("Dell OptiPlex 7060 Micro i5-8500T 2x8GB 256GB SSD").ramGb)
    }

    @Test fun partsHaveNoComputerSpecs() {
        val s = p("16GB DDR4-2666 Lenovo ThinkCentre M910z M710q Tiny")
        assertEquals(16, s.ramGb)
        assertNull(s.cpu)
    }

    @Test fun aspectsWinOverTitle() {
        val s = SpecParser.parse(
            "Mini PC great deal 8GB",
            mapOf("RAM Size" to "16 GB", "SSD Capacity" to "512 GB", "Processor" to "Intel Core i5-8500T", "Form Factor" to "Mini PC"),
        )
        assertEquals(Specs(16, 512, "Intel Core i5-8500T", "Mini PC"), s)
    }

    @Test fun implausibleRamAspectFallsBackToTitle() {
        val s = SpecParser.parse(
            "HP EliteDesk 705 G2 Mini AMD Pro A8-8600B 1.6GHz 16GB RAM 256GB SSD",
            mapOf("Memory" to "256 GB", "SSD Capacity" to "256 GB"),
        )
        assertEquals(16, s.ramGb)
        assertEquals(256, s.storageGb)
    }

    @Test fun amdAndCeleron() {
        assertEquals("Ryzen 5 5600H", p("Beelink SER5 Mini PC Ryzen 5 5600H 16GB RAM 500GB SSD").cpu)
        assertEquals(500, p("Beelink SER5 Mini PC Ryzen 5 5600H 16GB RAM 500GB SSD").storageGb)
        assertEquals("Celeron 2955U", p("ASUS Chromebox CN60 Intel Celeron 2955U 1.40 GHz 2 GB 16 GB").cpu)
    }
}
