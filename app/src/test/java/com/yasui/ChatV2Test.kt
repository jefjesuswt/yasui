package com.yasui

import com.yasui.data.agent.followUpsFrom
import com.yasui.data.chat.RecentListings
import com.yasui.domain.BuyingOption
import com.yasui.domain.ChatBlock
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.ToolActivity
import com.yasui.ui.chat.ActivityState
import com.yasui.ui.chat.AgentPart
import com.yasui.ui.chat.PartGroup
import com.yasui.ui.chat.groupParts
import com.yasui.ui.chat.ChatMessage
import java.math.BigDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

private fun item(id: String) = Listing(
    itemId = id, title = "Mini PC $id", price = Money(BigDecimal("100"), "USD"), shipping = Money(BigDecimal.ZERO, "USD"),
    calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.0, 100),
    locationCountry = "US", imageUrl = null, url = "https://www.ebay.com/itm/$id",
    buyingOptions = setOf(BuyingOption.FIXED_PRICE), categories = emptyList(), specs = Specs(16, 256, null),
)

class ChatV2Test {
    @Test fun followUpsAreShortAndCapped() {
        val args = Json.parseToJsonElement(
            """{"follow_ups":["With 32GB?", "", "${"x".repeat(80)}", "Only with Windows", "Under ${'$'}60", "Fourth"]}""",
        ).jsonObject
        assertEquals(listOf("With 32GB?", "Only with Windows", "Under \$60"), followUpsFrom(args))
        assertEquals(emptyList<String>(), followUpsFrom(Json.parseToJsonElement("""{"follow_ups":"nope"}""").jsonObject))
    }

    @Test fun followUpsComeFromLastProductsBlock() {
        val m = ChatMessage.Agent(
            id = 1,
            parts = listOf(
                AgentPart.Block(ChatBlock.Products(null, emptyList(), listOf("old"))),
                AgentPart.Text("text"),
                AgentPart.Block(ChatBlock.Products(null, emptyList(), listOf("new"))),
            ),
        )
        assertEquals(listOf("new"), m.followUps)
    }

    @Test fun recentListingsKeepNewestFirstWithoutRepeats() {
        val r = RecentListings()
        r.seen(listOf(item("a"), item("b")))
        r.seen(listOf(item("c"), item("a")))
        assertEquals(listOf("c", "a", "b"), r.items.value.map { it.itemId })
        r.seen((1..20).map { item("n$it") })
        assertEquals(12, r.items.value.size)
    }

    @Test fun thinkingAndToolsShareOneStepsLine() {
        val parts = listOf(
            AgentPart.Thinking("plan", 0, 3_200),
            AgentPart.Activity(ToolActivity.Searching("rx 6800"), ActivityState.OK),
            AgentPart.Thinking("compare", 4_000),
            AgentPart.Text("Answer"),
            AgentPart.Activity(ToolActivity.Comparing, ActivityState.OK),
        )
        val groups = groupParts(parts)
        assertEquals(3, groups.size)
        assertEquals(3, (groups[0] as PartGroup.Steps).items.size)
        assertEquals(4L, (parts[0] as AgentPart.Thinking).seconds)
    }
}
