/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser.ui

import kotlinx.serialization.Serializable

@Serializable
data object BrowserRoute

@Serializable
data object SettingsRoute

@Serializable
data object ProfileRoute

@Serializable
data object PasswordsRoute

@Serializable
data object ExtensionsRoute

@Serializable
data object AdBlockRoute

@Serializable
data class WatchRoute(val focusMonitorId: String? = null)

@Serializable
data object SiteNotificationsRoute

@Serializable
data object ProxyVpnRoute

@Serializable
data object KnowledgeVaultRoute

@Serializable
data object FormFillRoute

@Serializable
data object WebAppsRoute
