/*
 * Forage - an RSS reader for Android
 * Copyright (C) 2026 Dougie Richardson
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version. It is distributed WITHOUT ANY WARRANTY;
 * see the LICENSE file for details.
 */
package me.dougals.forage.ui.login

import androidx.core.net.toUri
import me.dougals.forage.R
import androidx.compose.ui.res.stringResource
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import me.dougals.forage.domain.auth.SessionCapture
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(private val capture: SessionCapture) : ViewModel() {
    /** Stores whatever cookies the WebView now holds for [url]'s host. */
    fun capture(url: String): Boolean = capture.capture(url)
}

/** Removes every WebView cookie and web-storage entry, so a login never sees or leaves a stale session. */
private suspend fun clearWebSession() {
    suspendCancellableCoroutine { cont ->
        CookieManager.getInstance().removeAllCookies { cont.resume(Unit) }
    }
    CookieManager.getInstance().flush()
    WebStorage.getInstance().deleteAllData()
}

/**
 * In-app login. The WebView cookie jar is wiped before the page loads and again when the screen closes: the only
 * lasting copy of the session is the one [SessionCapture] writes to private storage, scoped to a single host.
 * In-app login: the user signs in normally, then taps “Save session” to keep that host's cookies. */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(startUrl: String, onDone: () -> Unit, vm: LoginViewModel = hiltViewModel()) {
    var web by remember { mutableStateOf<WebView?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val noCookies = stringResource(R.string.login_no_cookies)
    val notHttps = stringResource(R.string.login_not_https)
    // The page the WebView is on now, as it navigates; the bar shows its host so the user sees where "Save session" applies.
    var currentUrl by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(web) {
        val view = web ?: return@LaunchedEffect
        clearWebSession()
        if (startUrl.startsWith("https://")) view.loadUrl(startUrl)
    }
    DisposableEffect(Unit) {
        onDispose { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(loginHost(currentUrl) ?: stringResource(R.string.login_title), maxLines = 1) },
                navigationIcon = { IconButton(onDone) { Icon(Icons.Filled.Close, stringResource(R.string.action_cancel)) } },
                actions = {
                    TextButton({
                        val url = web?.url
                        when {
                            url != null && !isHttpsUrl(url) -> scope.launch { snackbar.showSnackbar(notHttps) }
                            url != null && vm.capture(url) -> onDone()
                            else -> scope.launch { snackbar.showSnackbar(noCookies) }
                        }
                    }) { Text(stringResource(R.string.login_save_session)) }
                },
            )
        },
    ) { inner ->
        AndroidView(
            modifier = Modifier.padding(inner).fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    // Scripts are required by most login forms, so this screen (and only this one) enables them.
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { currentUrl = url }
                    }
                    web = this
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

/** The host of [url] for display, or null when there is no page (or no host) yet. */
internal fun loginHost(url: String?): String? = url?.let { it.toUri().host }?.takeIf { it.isNotEmpty() }

internal fun isHttpsUrl(url: String): Boolean = url.toUri().scheme.equals("https", ignoreCase = true)
