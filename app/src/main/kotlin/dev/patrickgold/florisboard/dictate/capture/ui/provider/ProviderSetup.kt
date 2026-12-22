/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.provider

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.dictateProxyConfig
import dev.patrickgold.florisboard.dictate.provider.OpenAiCompatibleClient
import dev.patrickgold.florisboard.dictate.provider.ProviderPreset
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A provider's live model list, split as upstream's keyring caches it. */
class ModelList(val ids: List<String>, val audioIds: List<String>, val transcriptionIds: List<String>)

/**
 * Saves a provider key and loads the provider's model list ahead of the model picker. OpenRouter's list
 * takes seconds, so it is fetched when the key is known, not when the picker opens.
 */
object ProviderSetup {

    private const val TAG = "ShepitProvider"

    /** Outlives the screen that asked: leaving the step must not lose the key. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Saves [key] for [providerId] and makes that provider the active one. Returns at once. */
    fun saveInBackground(providerId: String, key: String) {
        scope.launch {
            try {
                save(providerId, key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Saving the provider failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Saves [key] for [providerId], makes the provider the active one for transcription and, where it can, for
     * rewording, as upstream's setup does, and starts loading its model list.
     */
    suspend fun save(providerId: String, key: String) {
        val prefs by FlorisPreferenceStore
        prefs.dictate.providerAccounts.set(prefs.dictate.providerAccounts.get().edit(providerId) { it.copy(apiKey = key) })
        prefs.dictate.transcriptionProviderId.set(providerId)
        val preset = ProviderRegistry.byId(providerId) ?: return
        if (preset.capabilities.chat) prefs.dictate.rewordingProviderId.set(providerId)
        scope.launch { cacheModels(preset, key) }
    }

    private suspend fun cacheModels(preset: ProviderPreset, key: String) {
        val models = fetch(preset, key) ?: return
        val prefs by FlorisPreferenceStore
        val accounts = prefs.dictate.providerAccounts.get()
        // Another key was saved meanwhile: this list is not its list.
        if (accounts.getOrEmpty(preset.id).apiKey != key) return
        prefs.dictate.providerAccounts.set(
            accounts.edit(preset.id) {
                it.copy(
                    cachedModels = models.ids,
                    cachedAudioModels = models.audioIds,
                    cachedTranscriptionModels = models.transcriptionIds,
                    cachedModelsAt = System.currentTimeMillis(),
                )
            },
        )
    }

    /** The live list, or null when there is none or it cannot be loaded; the picker reports errors itself. */
    internal suspend fun fetch(
        preset: ProviderPreset,
        key: String,
        trustUserCerts: Boolean = false,
        clientCertAlias: String = "",
    ): ModelList? {
        if (!preset.supportsDynamicModels || key.isBlank()) return null
        val prefs by FlorisPreferenceStore
        return try {
            val models = OpenAiCompatibleClient.from(
                preset,
                key.trim(),
                baseUrlOverride = preset.baseUrl,
                trustUserCerts = trustUserCerts,
                clientCertAlias = clientCertAlias,
                proxy = prefs.dictate.dictateProxyConfig(),
                timeoutSeconds = prefs.dictate.requestTimeout.get().toLong(),
            ).listModels()
            ModelList(
                ids = models.map { it.id },
                audioIds = models.filter { it.acceptsAudioInput }.map { it.id },
                transcriptionIds = models.filter { it.isTranscriptionModel }.map { it.id },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "The model list was not loaded ahead: ${e.javaClass.simpleName}")
            null
        }
    }
}

/**
 * Loads the model list while the provider editor is open, once its key has stopped changing, so the picker
 * opens filled. Does nothing while [cached] holds a list.
 */
@Composable
fun PrefetchModels(
    preset: ProviderPreset,
    apiKey: String,
    trustUserCerts: Boolean,
    clientCertAlias: String,
    cached: Boolean,
    onLoaded: (ModelList) -> Unit,
) {
    val loaded by rememberUpdatedState(onLoaded)
    LaunchedEffect(preset.id, preset.baseUrl, apiKey, trustUserCerts, clientCertAlias) {
        if (cached) return@LaunchedEffect
        delay(SETTLE_MS)
        ProviderSetup.fetch(preset, apiKey, trustUserCerts, clientCertAlias)?.let { loaded(it) }
    }
}

private const val SETTLE_MS = 600L
