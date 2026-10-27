package com.yasui.domain

import java.math.BigDecimal
import kotlinx.serialization.Serializable

// Presupuestos (ADR 0004): partes con anuncios candidatos, uno elegido por
// parte, y packs = selecciones alternativas con su total. Pura.

@Serializable enum class BuildKind { PROJECT, SAVED }

// Lo mínimo para mostrar y volver a consultar un anuncio (licencia de eBay):
// nada del vendedor. `pricedAt` = cuándo se consultó el precio.
@Serializable data class BuildItem(
    val itemId: String,
    val title: String,
    val imageUrl: String?,
    val url: String,
    val condition: String?,
    val total: Money,
    val pricedAt: Long,
    val note: String? = null,
    // Puntaje de Jev (1..10) si el anuncio pasó por el chat; null desde el catálogo.
    val score: Double? = null,
) {
    companion object {
        fun of(l: Listing, now: Long, note: String? = null, score: Double? = null) =
            BuildItem(l.itemId, l.title, l.imageUrl, l.url, l.condition, l.total ?: l.price, now, note, score)
    }
}

// Sin elegido explícito cuenta el primero.
@Serializable data class Slot(val name: String, val items: List<BuildItem> = emptyList(), val chosen: String? = null) {
    val pick: BuildItem? get() = items.firstOrNull { it.itemId == chosen } ?: items.firstOrNull()
}

// `picks`: parte → itemId; una parte que falta usa el elegido de la parte.
@Serializable data class Pack(val name: String, val picks: Map<String, String> = emptyMap())

@Serializable data class Build(
    val id: String,
    val name: String,
    val kind: BuildKind = BuildKind.PROJECT,
    val budget: Money? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val slots: List<Slot> = emptyList(),
    val packs: List<Pack> = emptyList(),
) {
    val total: Money? get() = sum(slots.mapNotNull { it.pick })
    fun total(p: Pack): Money? = sum(slots.mapNotNull { s -> s.items.firstOrNull { it.itemId == p.picks[s.name] } ?: s.pick })
    val items: List<BuildItem> get() = slots.flatMap { it.items }
}

private fun sum(items: List<BuildItem>): Money? =
    items.map { it.total }.takeIf { it.isNotEmpty() }?.reduce { a, b -> a + b }

sealed interface BuildOp {
    data class Create(val name: String, val budget: BigDecimal? = null) : BuildOp
    data class Rename(val name: String) : BuildOp
    data class SetBudget(val budget: BigDecimal?) : BuildOp
    // El anuncio ya resuelto por quien llama (los vistos en el chat).
    data class AddItem(val slot: String, val listing: Listing, val note: String? = null, val score: Double? = null) : BuildOp
    data class RemoveItem(val slot: String, val itemId: String) : BuildOp
    data class Choose(val slot: String, val itemId: String) : BuildOp
    data class SetPack(val name: String, val picks: Map<String, String>) : BuildOp
    data class RemovePack(val name: String) : BuildOp
}

sealed interface BuildEdit {
    data class Ok(val builds: List<Build>, val build: Build) : BuildEdit
    data class Rejected(val reason: String) : BuildEdit
}

const val MAX_BUILDS = 30
const val MAX_SLOTS = 12
const val MAX_SLOT_ITEMS = 6
const val MAX_PACKS = 4
const val MAX_NAME = 40
const val SAVED_SLOT = "Saved"

// Un lote sobre un presupuesto (o uno nuevo si empieza con Create): entero o
// nada. Guardados solo admite agregar y quitar.
fun List<Build>.edit(buildId: String?, ops: List<BuildOp>, now: Long, newId: () -> String): BuildEdit {
    if (ops.isEmpty()) return BuildEdit.Rejected("operations is empty")
    var b: Build = when {
        ops.first() is BuildOp.Create -> {
            if (count { it.kind == BuildKind.PROJECT } >= MAX_BUILDS) return BuildEdit.Rejected("at most $MAX_BUILDS builds; ask the person to delete one")
            val c = ops.first() as BuildOp.Create
            val name = cleanName(c.name) ?: return BuildEdit.Rejected("name is empty")
            Build(newId(), name, budget = c.budget?.let { Money(it, "USD") }, createdAt = now, updatedAt = now)
        }
        buildId == null -> return BuildEdit.Rejected("build_id is required unless the first operation is create")
        else -> firstOrNull { it.id == buildId } ?: return BuildEdit.Rejected("no build with id $buildId")
    }
    val saved = b.kind == BuildKind.SAVED
    for (op in ops.drop(if (ops.first() is BuildOp.Create) 1 else 0)) {
        if (saved && op !is BuildOp.AddItem && op !is BuildOp.RemoveItem) return BuildEdit.Rejected("the Saved list only supports add_item and remove_item")
        b = when (op) {
            is BuildOp.Create -> return BuildEdit.Rejected("create must be the first operation")
            is BuildOp.Rename -> b.copy(name = cleanName(op.name) ?: return BuildEdit.Rejected("name is empty"))
            is BuildOp.SetBudget -> b.copy(budget = op.budget?.let { Money(it, "USD") })
            is BuildOp.AddItem -> {
                val slot = (if (saved) SAVED_SLOT else cleanName(op.slot)) ?: return BuildEdit.Rejected("slot is empty")
                val item = BuildItem.of(op.listing, now, op.note?.trim()?.ifEmpty { null }, op.score)
                val i = b.slots.indexOfFirst { it.name.equals(slot, ignoreCase = true) }
                if (i < 0) {
                    if (b.slots.size >= MAX_SLOTS) return BuildEdit.Rejected("at most $MAX_SLOTS slots")
                    b.copy(slots = b.slots + Slot(slot, listOf(item)))
                } else {
                    val s = b.slots[i]
                    val items = if (s.items.any { it.itemId == item.itemId }) s.items.map { if (it.itemId == item.itemId) item else it }
                    else if (s.items.size >= MAX_SLOT_ITEMS) return BuildEdit.Rejected("slot ${s.name} already has $MAX_SLOT_ITEMS items; remove one first")
                    else s.items + item
                    b.copy(slots = b.slots.toMutableList().also { it[i] = s.copy(items = items) })
                }
            }
            is BuildOp.RemoveItem -> {
                val i = b.slotIndex(if (saved) SAVED_SLOT else op.slot) ?: return BuildEdit.Rejected("no slot ${op.slot}")
                val s = b.slots[i]
                if (s.items.none { it.itemId == op.itemId }) return BuildEdit.Rejected("${op.itemId} is not in ${s.name}")
                b.withSlot(i, s.copy(items = s.items.filterNot { it.itemId == op.itemId }, chosen = s.chosen.takeIf { it != op.itemId }))
            }
            is BuildOp.Choose -> {
                val i = b.slotIndex(op.slot) ?: return BuildEdit.Rejected("no slot ${op.slot}")
                if (b.slots[i].items.none { it.itemId == op.itemId }) return BuildEdit.Rejected("${op.itemId} is not in ${b.slots[i].name}")
                b.withSlot(i, b.slots[i].copy(chosen = op.itemId))
            }
            is BuildOp.SetPack -> {
                val name = cleanName(op.name) ?: return BuildEdit.Rejected("pack name is empty")
                val picks = op.picks.mapNotNull { (slot, id) ->
                    val s = b.slots.firstOrNull { it.name.equals(slot, ignoreCase = true) } ?: return BuildEdit.Rejected("no slot $slot")
                    if (s.items.none { it.itemId == id }) return BuildEdit.Rejected("$id is not in ${s.name}")
                    s.name to id
                }.toMap()
                val others = b.packs.filterNot { it.name.equals(name, ignoreCase = true) }
                if (others.size >= MAX_PACKS) return BuildEdit.Rejected("at most $MAX_PACKS packs")
                b.copy(packs = others + Pack(name, picks))
            }
            is BuildOp.RemovePack -> {
                if (b.packs.none { it.name.equals(op.name, ignoreCase = true) }) return BuildEdit.Rejected("no pack ${op.name}")
                b.copy(packs = b.packs.filterNot { it.name.equals(op.name, ignoreCase = true) })
            }
        }
    }
    val done = b.pruned().copy(updatedAt = now)
    val list = (filterNot { it.id == done.id } + done).sortedByDescending { it.updatedAt }
    return BuildEdit.Ok(list, done)
}

private fun Build.slotIndex(name: String): Int? = slots.indexOfFirst { it.name.equals(name.trim(), ignoreCase = true) }.takeIf { it >= 0 }
private fun Build.withSlot(i: Int, s: Slot) = copy(slots = slots.toMutableList().also { it[i] = s })
private fun cleanName(s: String): String? = s.trim().take(MAX_NAME).ifEmpty { null }

// Fuera partes vacías y elecciones de packs que ya no existen. Guardados
// conserva su parte aunque quede vacía.
private fun Build.pruned(): Build {
    val slots = if (kind == BuildKind.SAVED) slots else slots.filter { it.items.isNotEmpty() }
    val packs = packs.map { p -> p.copy(picks = p.picks.filter { (slot, id) -> slots.any { s -> s.name == slot && s.items.any { it.itemId == id } } }) }
    return copy(slots = slots, packs = packs)
}

// La lista Guardados (una por instalación).
fun savedBuild(id: String, now: Long) = Build(id, SAVED_SLOT, BuildKind.SAVED, createdAt = now, updatedAt = now, slots = listOf(Slot(SAVED_SLOT)))

fun Build.isStale(now: Long): Boolean = items.any { now - it.pricedAt > STALE_AFTER_MS }

// Precios nuevos y fuera los terminados (404/410); la fecha solo cambia en los refrescados.
fun Build.refreshed(fresh: Map<String, Listing>, ended: Set<String>, now: Long): Build = copy(
    slots = slots.map { s ->
        s.copy(
            items = s.items.filterNot { it.itemId in ended }.map { i -> fresh[i.itemId]?.let { BuildItem.of(it, now, i.note, i.score) } ?: i },
            chosen = s.chosen.takeIf { it !in ended },
        )
    },
).pruned()

// Total frente al monto: sin monto, holgado, cerca (90 % o más) o pasado.
enum class BudgetStatus { NONE, OK, NEAR, OVER }

fun budgetStatus(total: Money?, budget: Money?): BudgetStatus {
    if (budget == null) return BudgetStatus.NONE
    val t = total?.amount ?: BigDecimal.ZERO
    return when {
        t > budget.amount -> BudgetStatus.OVER
        t >= budget.amount.multiply(BigDecimal("0.9")) -> BudgetStatus.NEAR
        else -> BudgetStatus.OK
    }
}

// Lo que cambia un pack frente a la selección actual: parte, anuncio del pack y diferencia.
data class PackChange(val slot: String, val item: BuildItem, val delta: BigDecimal)

fun Build.changes(p: Pack): List<PackChange> = slots.mapNotNull { s ->
    val current = s.pick ?: return@mapNotNull null
    val other = s.items.firstOrNull { it.itemId == p.picks[s.name] }?.takeIf { it.itemId != current.itemId } ?: return@mapNotNull null
    PackChange(s.name, other, other.total.amount - current.total.amount)
}

fun Build.inUse(p: Pack): Boolean = changes(p).isEmpty()

// Lo elegido hoy en cada parte, para deshacer un cambio.
fun Build.choices(): Map<String, String> = slots.mapNotNull { s -> s.pick?.let { s.name to it.itemId } }.toMap()
