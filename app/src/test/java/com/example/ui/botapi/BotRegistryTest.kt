package com.example.ui.botapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotRegistryTest {
    @Test
    fun demoBotsAreAbsentAndTheirUsernamesAreAvailable() {
        for (id in listOf("b4", "echo_bot", "EchoBot", "shop_bot", "ShopBot")) {
            assertNull(id, BotRegistry.getBot("@$id"))
            assertFalse(id, BotRegistry.isUsernameTaken(id))
        }
        assertTrue(BotRegistry.getBot("@BotFather") is BotFather)
    }
}
