package com.embel.android.data

import kotlinx.serialization.Serializable

/**
 * An AI model that can answer in the brand conversation, as the server lists it
 * (`GET /api/models`). The words come from the server, so an app older than a model still shows it.
 */
@Serializable
data class AiModelOption(
    val id: String,
    val name: String,
    val provider: String,
    val description: String,
    /** How many times a step's usual credits the model uses. */
    val creditMultiplier: Int,
) {
    /**
     * What the model is, and what it costs when that is more than a step's usual credits. The cost's
     * own spaces don't break, so large text moves all of it to the next line.
     */
    val detail: String
        get() = if (creditMultiplier > 1) "$description · $creditMultiplier×\u00A0the\u00A0credits" else description

    companion object {
        /** Embel's own choice of model. It is never sent with a request. */
        const val DEFAULT_ID = "default"
    }
}

/** What the server offers, with the model the person saved on this device (null for Embel's default). */
data class AiModelSelection(val options: List<AiModelOption> = emptyList(), val saved: String? = null) {
    /**
     * The model in use, once the list is known. A saved model the server no longer lists counts as
     * Embel's default.
     */
    val chosen: AiModelOption?
        get() = options.firstOrNull { it.id == saved } ?: options.firstOrNull { it.id == AiModelOption.DEFAULT_ID }

    /** Whether there is anything to choose between. */
    val hasChoice: Boolean get() = options.size > 1 && chosen != null

    /**
     * The model to name in a request; null for Embel's default. Before the list is known the saved
     * choice is sent as it is, and the server checks it.
     */
    val requested: String?
        get() = (if (options.isEmpty()) saved else chosen?.id).takeIf { it != AiModelOption.DEFAULT_ID }
}
