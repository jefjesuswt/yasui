package com.yasui.data.opencode

// Plan de OpenCode. Misma API key; cambian las rutas y el catálogo.
// - ZEN: pago por uso, sin restricción de tipo de tráfico.
// - GO: suscripción pensada para agentes de programación; exige
//   `x-opencode-session` por conversación y un User-Agent propio.
// Jev (systemone) solo existe en Zen: siempre va por esa ruta y su saldo.
enum class OpenCodePlan(val pathPrefix: String, val modelsDevKey: String) {
    ZEN("", "opencode"),
    GO("go/", "opencode-go"),
}
