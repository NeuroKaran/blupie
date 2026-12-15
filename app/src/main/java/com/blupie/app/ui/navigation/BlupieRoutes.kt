package com.blupie.app.ui.navigation

object BlupieRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val PAY = "pay"
    const val PAY_APPS = "pay/apps?retryId={retryId}"
    const val INTENT_NEW = "intent/new?manual={manual}&scanAfter={scanAfter}"
    const val AMOUNT_PAYEE = "intent/{expenseId}/amount?manual={manual}"
    const val HANDOFF = "intent/{expenseId}/handoff"
    const val CONFIRM = "intent/{expenseId}/confirm"
    const val INSIGHTS = "insights"
    const val AI_CHAT = "ai/chat"
    const val SETTINGS = "settings"

    fun payApps(retryId: String = ""): String =
        if (retryId.isBlank()) "pay/apps" else "pay/apps?retryId=$retryId"

    fun intentNew(manual: Boolean = true, scanAfter: Boolean = false): String =
        "intent/new?manual=$manual&scanAfter=$scanAfter"

    fun amountPayee(expenseId: String, manual: Boolean = true): String =
        "intent/$expenseId/amount?manual=$manual"

    fun handoff(expenseId: String): String = "intent/$expenseId/handoff"

    fun confirm(expenseId: String): String = "intent/$expenseId/confirm"
}

