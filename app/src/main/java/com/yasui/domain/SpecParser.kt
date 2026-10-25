package com.yasui.domain

// Specs de PC a partir del título y, si hay, de los aspects de getItem.
// Los aspects mandan; el título rellena lo que falte. Es heurístico: lo que
// importa (¿de verdad 16 GB?) lo confirma Jev después.
object SpecParser {
    private val ramKeyword = Regex(
        """(\d{1,3})\s?GB\s*(?:of\s+)?(?:DDR\d\w*\s*)?(?:RAM|Memory|DDR\d)""",
        RegexOption.IGNORE_CASE,
    )
    // "2x8GB" / "1x16GB": módulos → total.
    private val ramModules = Regex("""\b(\d)\s?x\s?(\d{1,2})\s?GB""", RegexOption.IGNORE_CASE)
    private val ramSlash = Regex("""(\d{1,3})\s?GB\s*/\s*\d""", RegexOption.IGNORE_CASE)
    private val storageKeyword = Regex(
        """(\d{1,4}(?:\.\d)?)\s?(GB|TB)\s*(?:M\.2\s*|NVMe\s*|PCIe\s*)*(?:SSD|NVMe|HDD|eMMC|M\.2|Hard)""",
        RegexOption.IGNORE_CASE,
    )
    private val anySize = Regex("""(\d{1,4}(?:\.\d)?)\s?(GB|TB)\b""", RegexOption.IGNORE_CASE)
    private val cpu = Regex(
        """\b(i[3579][- ]\d{4,5}[A-Z]{0,2}|Ryzen\s?[3579]\s?(?:Pro\s)?\d{4}[A-Z]{0,2}|""" +
            """Celeron\s?[A-Z]?\d{3,5}[A-Z]?|Pentium\s?(?:Gold\s|Silver\s)?[A-Z]?\d{3,5}[A-Z]?|N\d{3}\b|""" +
            """Core\s?Ultra\s?[579]\s?\d{3}[A-Z]?)""",
        RegexOption.IGNORE_CASE,
    )
    private val formFactors = listOf(
        "tiny" to "Tiny", "micro" to "Micro", "mini pc" to "Mini PC", "mini" to "Mini PC",
        "usff" to "USFF", "sff" to "SFF", "tower" to "Tower",
    )

    fun parse(title: String, aspects: Map<String, String> = emptyMap()): Specs {
        val fromTitle = fromTitle(title)
        return Specs(
            // Los aspects los rellena el vendedor: una RAM imposible (p. ej. el
            // disco en "Memory") se descarta y manda el título.
            ramGb = aspectGb(aspects, "RAM Size", "Memory")?.takeIf { it in RAM_SIZES } ?: fromTitle.ramGb,
            storageGb = aspectGb(aspects, "SSD Capacity", "Hard Drive Capacity") ?: fromTitle.storageGb,
            cpu = aspects["Processor"]?.takeIf { it.isNotBlank() } ?: fromTitle.cpu,
            formFactor = aspects["Form Factor"]?.takeIf { it.isNotBlank() } ?: fromTitle.formFactor,
        )
    }

    private fun fromTitle(title: String): Specs {
        var ram = ramKeyword.find(title)?.groupValues?.get(1)?.toIntOrNull()
            ?: ramModules.find(title)?.let { it.groupValues[1].toInt() * it.groupValues[2].toInt() }
            ?: ramSlash.find(title)?.groupValues?.get(1)?.toIntOrNull()
        var storage = storageKeyword.find(title)?.let { toGb(it.groupValues[1], it.groupValues[2]) }
        // "16 GB 512 GB" sin palabras clave: el menor es RAM, el mayor disco.
        if (ram == null || storage == null) {
            val sizes = anySize.findAll(title).mapNotNull { toGb(it.groupValues[1], it.groupValues[2]) }
                .distinct().toList()
            if (sizes.size >= 2) {
                if (ram == null) ram = sizes.filter { it in RAM_SIZES && it != storage }.minOrNull()
                if (storage == null) storage = sizes.filter { it != ram }.maxOrNull()?.takeIf { it >= 32 }
            }
        }
        val lower = title.lowercase()
        return Specs(
            ramGb = ram?.takeIf { it in RAM_SIZES },
            storageGb = storage,
            cpu = cpu.find(title)?.value?.replace(Regex("""\s+"""), " "),
            formFactor = formFactors.firstOrNull { (k, _) -> Regex("""\b${Regex.escape(k)}\b""").containsMatchIn(lower) }?.second,
        )
    }

    private fun aspectGb(aspects: Map<String, String>, vararg names: String): Int? =
        names.firstNotNullOfOrNull { n ->
            aspects[n]?.let { v -> anySize.find(v)?.let { toGb(it.groupValues[1], it.groupValues[2]) } }
        }

    private fun toGb(n: String, unit: String): Int? {
        val v = n.toDoubleOrNull() ?: return null
        return (if (unit.equals("TB", ignoreCase = true)) v * 1024 else v).toInt()
    }

    private val RAM_SIZES = setOf(2, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128)
}
