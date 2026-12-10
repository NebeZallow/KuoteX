package com.example.ui.botapi

internal data class BotCommandInvocation(val name: String, val username: String?) {
    companion object {
        private val pattern = Regex("^/([a-z0-9_]{1,32})(?:@([a-z0-9_]{1,32}))?(?=\\s|$)", RegexOption.IGNORE_CASE)

        fun parse(message: String): BotCommandInvocation? {
            val match = pattern.find(message.trimStart()) ?: return null
            return BotCommandInvocation(match.groupValues[1].lowercase(), match.groups[2]?.value)
        }
    }
}
