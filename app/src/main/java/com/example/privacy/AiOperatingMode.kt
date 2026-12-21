package com.example.privacy

/**
 * README operating modes for AI features:
 * - AUTO: use a configured cloud provider when it is usable, otherwise the on-device fallback.
 * - CLOUD: cloud only. Never silently swaps in on-device results when the cloud cannot run.
 * - LOCAL_ONLY: never sends AI-task content to a cloud provider.
 */
enum class AiOperatingMode(
    val labelEn: String,
    val labelMy: String,
    val descriptionEn: String,
    val descriptionMy: String
) {
    AUTO(
        labelEn = "Auto",
        labelMy = "အလိုအလျောက်",
        descriptionEn = "Cloud AI when configured and online, otherwise on-device.",
        descriptionMy = "Cloud AI အဆင်သင့်ဖြစ်ပါက တိုက်ရိုက်သုံးမည်၊ မဖြစ်ပါက ဖုန်းတွင်း။"
    ),
    CLOUD(
        labelEn = "Cloud AI",
        labelMy = "Cloud AI",
        descriptionEn = "Cloud provider only. Requires network and provider configuration.",
        descriptionMy = "Cloud သာသုံးမည်။ အင်တာနက်နှင့် provider ပြင်ဆင်မှု လိုအပ်သည်။"
    ),
    LOCAL_ONLY(
        labelEn = "Local Only",
        labelMy = "ဖုန်းတွင်းသာ",
        descriptionEn = "Never upload AI-task content to a cloud provider.",
        descriptionMy = "AI အလုပ်အတွက် အချက်အလက်များ Cloud သို့ လုံးဝမပို့ပါ။"
    )
}

/** Outcome of applying [AiOperatingMode] to one AI task. */
sealed interface AiRouteDecision {
    /** Run the on-device implementation; no cloud consent needed. */
    data object OnDevice : AiRouteDecision

    /** Cloud is allowed and usable; the UI must still obtain explicit consent first. */
    data object CloudWithConsent : AiRouteDecision

    /** Cloud mode was requested but cannot run; report it instead of faking a result. */
    data object CloudUnavailable : AiRouteDecision
}

object AiModeRouter {

    fun resolve(
        mode: AiOperatingMode,
        cloudConfigured: Boolean,
        networkAvailable: Boolean
    ): AiRouteDecision {
        val cloudUsable = cloudConfigured && networkAvailable
        return when (mode) {
            AiOperatingMode.LOCAL_ONLY -> AiRouteDecision.OnDevice
            AiOperatingMode.AUTO -> if (cloudUsable) AiRouteDecision.CloudWithConsent else AiRouteDecision.OnDevice
            AiOperatingMode.CLOUD -> if (cloudUsable) AiRouteDecision.CloudWithConsent else AiRouteDecision.CloudUnavailable
        }
    }

    fun cloudUnavailableMessage(isBurmeseUi: Boolean): String = if (isBurmeseUi) {
        "Cloud AI မရနိုင်ပါ — အင်တာနက်နှင့် provider ပြင်ဆင်မှုကို စစ်ဆေးပါ သို့မဟုတ် Auto / ဖုန်းတွင်းသာ မုဒ်သို့ ပြောင်းပါ။"
    } else {
        "Cloud AI is unavailable — check network access and provider configuration, or switch to Auto / Local Only."
    }
}
