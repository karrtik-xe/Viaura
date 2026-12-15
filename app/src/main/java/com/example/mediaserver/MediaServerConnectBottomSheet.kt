package com.example.mediaserver

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import com.example.ui.i18n.Text
import com.example.ui.screens.ChannelTabsRow
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.StyledIcon
import com.example.ui.components.ViauraGlassBottomSheet
import com.example.ui.components.ViauraOutlinedTextField
import com.example.ui.components.ViauraServerBrandIcon
import com.example.ui.components.ViauraSheetHeader
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaServerConnectBottomSheet(
    serverType: MediaServerType,
    isDark: Boolean,
    savedAccounts: List<MediaServerAccount>,
    activeAccountId: String?,
    onConnected: (MediaServerAccount) -> Unit,
    onSwitchAccount: (MediaServerAccount) -> Unit,
    onRemoveAccount: (MediaServerAccount) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val cardBg = if (isDark) DarkGlassSurface else LightGlassSurface
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val authMethods = remember(serverType) {
        when (serverType) {
            MediaServerType.JELLYFIN -> listOf("Password", "Quick Connect", "API Key")
            MediaServerType.PLEX -> listOf("Plex PIN", "URL + Token")
            MediaServerType.EMBY -> listOf("Password", "API Key")
        }
    }
    var selectedAuthIdx by remember(serverType) { mutableIntStateOf(0) }

    var serverUrl by remember(serverType) {
        mutableStateOf(
            savedAccounts.firstOrNull { it.id == activeAccountId }?.serverUrl ?: ""
        )
    }
    var displayName by remember(serverType) { mutableStateOf("") }
    var username by remember(serverType) { mutableStateOf("") }
    var password by remember(serverType) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var apiToken by remember(serverType) { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Restore persisted PIN/token if Android recreated the activity while switching to the browser
    LaunchedEffect(serverType) {
        if (serverType == MediaServerType.PLEX) {
            if (MediaServerAuthSession.plexPin == null && MediaServerAuthSession.plexAuthToken == null) {
                MediaServerStore.loadPendingPlexPin(context)?.let { MediaServerAuthSession.plexPin = it }
            }
            if (MediaServerAuthSession.plexAuthToken == null) {
                MediaServerStore.loadPendingPlexToken(context)?.let { MediaServerAuthSession.plexAuthToken = it }
            }
        }
    }

    // Persistent across browser switches & recompositions via MediaServerAuthSession
    val qcKey = serverUrl.trim().lowercase()
    val qcChallenge = MediaServerAuthSession.quickConnectByUrl[qcKey]
    val plexPin = MediaServerAuthSession.plexPin
    val plexAuthToken = MediaServerAuthSession.plexAuthToken
    val plexServers = MediaServerAuthSession.plexServers
    var isCheckingPlexPin by remember { mutableStateOf(false) }

    LaunchedEffect(qcChallenge?.secret, qcKey) {
        val ch = qcChallenge ?: return@LaunchedEffect
        while (MediaServerAuthSession.quickConnectByUrl[qcKey]?.secret == ch.secret) {
            delay(2000L)
            val res = MediaServerApiClient.pollJellyfinQuickConnect(context, serverUrl, ch.secret, displayName)
            if (res != null) {
                if (res.success && res.account != null) {
                    MediaServerAuthSession.quickConnectByUrl.remove(qcKey)
                    Toast.makeText(context, "Connected to ${res.account.name}", Toast.LENGTH_SHORT).show()
                    onConnected(res.account)
                    onDismiss()
                } else if (res.error != null) {
                    errorMsg = res.error
                    MediaServerAuthSession.quickConnectByUrl.remove(qcKey)
                }
                break
            }
        }
    }

    suspend fun handlePlexAuthorized(
        authToken: String,
        servers: List<PlexDiscoveredServer>,
        discoveryError: String? = null
    ) {
        MediaServerAuthSession.plexPin = null
        MediaServerStore.savePendingPlexPin(context, null)
        MediaServerAuthSession.plexAuthToken = authToken
        MediaServerStore.savePendingPlexToken(context, authToken)
        apiToken = authToken

        if (servers.isEmpty()) {
            MediaServerAuthSession.plexServers = emptyList()
            errorMsg = discoveryError
                ?: "Plex account linked, but no Plex Media Server was found on this account. You can retry discovery or enter your Plex server URL directly."
        } else if (servers.size == 1) {
            val s = servers.first()
            val res = MediaServerApiClient.connectDiscoveredPlexServer(context, s)
            if (res.success && res.account != null) {
                MediaServerAuthSession.plexServers = emptyList()
                MediaServerAuthSession.plexAuthToken = null
                MediaServerStore.savePendingPlexToken(context, null)
                Toast.makeText(context, "Connected to ${res.account.name}", Toast.LENGTH_SHORT).show()
                onConnected(res.account)
                onDismiss()
            } else {
                errorMsg = res.error ?: "Could not reach ${s.name}"
                MediaServerAuthSession.plexServers = servers
            }
        } else {
            MediaServerAuthSession.plexServers = servers
        }
    }

    suspend fun checkPlexPinOnce(pin: PlexPinChallenge): PlexPinPollResult {
        if (isCheckingPlexPin) return PlexPinPollResult.Waiting
        isCheckingPlexPin = true
        return try {
            val result = MediaServerApiClient.pollPlexPinAndDiscoverServers(context, pin.pinId, pin.code)
            when (result) {
                is PlexPinPollResult.Authorized -> {
                    handlePlexAuthorized(result.authToken, result.servers, result.discoveryError)
                }
                is PlexPinPollResult.ExpiredOrInvalid -> {
                    MediaServerAuthSession.plexPin = null
                    MediaServerStore.savePendingPlexPin(context, null)
                    errorMsg = result.message
                }
                PlexPinPollResult.Waiting -> Unit
            }
            result
        } finally {
            isCheckingPlexPin = false
        }
    }

    LaunchedEffect(plexPin?.pinId) {
        val pin = plexPin ?: return@LaunchedEffect
        while (MediaServerAuthSession.plexPin?.pinId == pin.pinId) {
            val res = checkPlexPinOnce(pin)
            if (res !is PlexPinPollResult.Waiting) break
            delay(2000L)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, plexPin?.pinId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val pin = MediaServerAuthSession.plexPin ?: return@LifecycleEventObserver
                scope.launch { checkPlexPinOnce(pin) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ViauraGlassBottomSheet(
        isDark = isDark,
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ViauraSheetHeader(
                title = "Connect ${serverType.displayName}",
                subtitle = "Stream movies, shows & sync watch progress",
                isDark = isDark,
                leadingBadge = {
                    ViauraServerBrandIcon(
                        serverTypeId = serverType.id,
                        iconSize = 38.dp
                    )
                }
            )

            // Saved Servers
            if (savedAccounts.isNotEmpty()) {
                Text(
                    text = "SAVED SERVERS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = secondaryText
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedAccounts.forEach { acc ->
                        val isActive = acc.id == activeAccountId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isActive) AccentSkyBlue.copy(alpha = 0.14f) else cardBg)
                                .border(
                                    1.dp,
                                    if (isActive) AccentSkyBlueStrong else borderColor,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    onSwitchAccount(acc)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StyledIcon(
                                drawableRes = if (isActive) R.drawable.viaura_check_circle else R.drawable.viaura_server,
                                contentDescription = null,
                                tint = if (isActive) AccentSkyBlueStrong else secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(acc.serverUrl)
                                        if (acc.username.isNotBlank()) append(" · ").append(acc.username)
                                    },
                                    fontSize = 11.5.sp,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveAccount(acc) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_trash_bin_2,
                                    contentDescription = "Remove",
                                    tint = secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Auth Method Tabs (Underline section UI)
            val authTabPairs = remember(authMethods) {
                authMethods.mapIndexed { idx, label -> idx.toString() to label }
            }
            ChannelTabsRow(
                tabs = authTabPairs,
                selectedId = selectedAuthIdx.toString(),
                onSelect = { id ->
                    selectedAuthIdx = id.toIntOrNull() ?: 0
                    errorMsg = null
                },
                isDark = isDark,
                centerSelected = true
            )

            val currentMethod = authMethods.getOrElse(selectedAuthIdx) { authMethods.first() }

            if (currentMethod == "Plex PIN") {
                // Plex PIN Auth UI
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardBg)
                        .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (plexPin != null) {
                        Text("Enter this 4-character code at plex.tv/link", fontSize = 13.sp, color = secondaryText)
                        Text(
                            text = plexPin.code.uppercase(),
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 8.sp,
                            maxLines = 1,
                            color = AccentSkyBlueStrong
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentSkyBlueStrong)
                            Text("Waiting for authorization…", fontSize = 12.sp, color = secondaryText)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentGradient)
                                    .clickable {
                                        runCatching {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Plex Link Code", plexPin.code))
                                            Toast.makeText(context, "Code ${plexPin.code} copied — paste at plex.tv/link", Toast.LENGTH_SHORT).show()
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://plex.tv/link")))
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StyledIcon(drawableRes = R.drawable.viaura_open_external, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text("Open plex.tv/link", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                    .clickable {
                                        scope.launch {
                                            val res = checkPlexPinOnce(plexPin)
                                            if (res is PlexPinPollResult.Waiting) {
                                                Toast.makeText(context, "Not linked yet — authorize the code at plex.tv/link first", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("Check", color = primaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                    .clickable {
                                        MediaServerAuthSession.plexPin = null
                                        MediaServerStore.savePendingPlexPin(context, null)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("Reset", color = secondaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    } else if (plexServers.isNotEmpty()) {
                        Text("Select a Plex Server", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        plexServers.forEach { s ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isDark) Color(0x18FFFFFF) else Color(0x0D000000))
                                    .clickable {
                                        scope.launch {
                                            isLoading = true
                                            errorMsg = null
                                            val res = MediaServerApiClient.connectDiscoveredPlexServer(context, s)
                                            isLoading = false
                                            if (res.success && res.account != null) {
                                                MediaServerAuthSession.plexServers = emptyList()
                                                MediaServerAuthSession.plexAuthToken = null
                                                MediaServerStore.savePendingPlexToken(context, null)
                                                onConnected(res.account)
                                                onDismiss()
                                            } else {
                                                errorMsg = res.error ?: "Could not connect to ${s.name}"
                                            }
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StyledIcon(drawableRes = R.drawable.viaura_server, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.name, fontWeight = FontWeight.SemiBold, color = primaryText, fontSize = 14.sp)
                                    Text(s.url, color = secondaryText, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (!plexAuthToken.isNullOrBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                        .clickable {
                                            apiToken = plexAuthToken
                                            selectedAuthIdx = authMethods.indexOf("URL + Token").coerceAtLeast(0)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Enter URL Manually", color = primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                        .clickable {
                                            MediaServerAuthSession.plexServers = emptyList()
                                            MediaServerAuthSession.plexAuthToken = null
                                            MediaServerStore.savePendingPlexToken(context, null)
                                            errorMsg = null
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("New Code", color = secondaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    } else if (!plexAuthToken.isNullOrBlank()) {
                        StyledIcon(drawableRes = R.drawable.viaura_check_circle, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(36.dp))
                        Text("Plex account linked", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        Text(
                            text = "Your Plex token is saved. Tap Retry Discovery or enter your local server URL directly.",
                            fontSize = 12.5.sp,
                            color = secondaryText
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentGradient)
                                    .clickable(enabled = !isLoading) {
                                        scope.launch {
                                            isLoading = true
                                            errorMsg = null
                                            val (servers, err) = MediaServerApiClient.discoverPlexServersWithToken(context, plexAuthToken)
                                            isLoading = false
                                            handlePlexAuthorized(plexAuthToken, servers, err)
                                        }
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                } else {
                                    Text("Retry Discovery", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cardBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                    .clickable {
                                        apiToken = plexAuthToken
                                        selectedAuthIdx = authMethods.indexOf("URL + Token").coerceAtLeast(0)
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Use Server URL", color = primaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    MediaServerAuthSession.plexAuthToken = null
                                    MediaServerStore.savePendingPlexToken(context, null)
                                    errorMsg = null
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Clear & Get New Code", color = secondaryText, fontSize = 12.sp)
                        }
                    } else {
                        StyledIcon(drawableRes = R.drawable.viaura_qr_code, contentDescription = null, tint = AccentSkyBlueStrong, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Sign in with your Plex account to automatically discover all your Plex servers.",
                            fontSize = 13.sp,
                            color = secondaryText
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AccentGradient)
                                .clickable(enabled = !isLoading) {
                                    scope.launch {
                                        isLoading = true
                                        errorMsg = null
                                        val res = MediaServerApiClient.requestPlexPin(context)
                                        isLoading = false
                                        res.onSuccess {
                                            MediaServerAuthSession.plexPin = it
                                            MediaServerStore.savePendingPlexPin(context, it)
                                        }.onFailure { errorMsg = it.message }
                                    }
                                }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Text("Get Plex Link Code", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            } else {
                // Server URL + quick port helpers
                ViauraOutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it; errorMsg = null },
                    label = "Server URL",
                    placeholder = "http://192.168.1.10:${serverType.defaultPort}",
                    isDark = isDark,
                    leadingIcon = {
                        StyledIcon(
                            drawableRes = R.drawable.viaura_server,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("http://", "https://", ":${serverType.defaultPort}").forEach { snippet ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                .clickable {
                                    serverUrl = if (snippet.startsWith(":")) {
                                        val clean = serverUrl.trimEnd('/')
                                        if (clean.contains(Regex(":\\d+$"))) clean else "$clean$snippet"
                                    } else {
                                        val stripped = serverUrl.removePrefix("http://").removePrefix("https://")
                                        "$snippet$stripped"
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(snippet, fontSize = 11.5.sp, color = secondaryText, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                ViauraOutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = "Server Name (optional)",
                    placeholder = "Home ${serverType.displayName}",
                    isDark = isDark,
                    modifier = Modifier.fillMaxWidth()
                )

                when (currentMethod) {
                    "Password" -> {
                        ViauraOutlinedTextField(
                            value = username,
                            onValueChange = { username = it; errorMsg = null },
                            label = "Username",
                            isDark = isDark,
                            leadingIcon = {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_user,
                                    contentDescription = null,
                                    tint = secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        ViauraOutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null },
                            label = "Password",
                            isDark = isDark,
                            leadingIcon = {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_lock,
                                    contentDescription = null,
                                    tint = secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    StyledIcon(
                                        drawableRes = if (showPassword) R.drawable.viaura_eye_closed else R.drawable.viaura_eye,
                                        contentDescription = null,
                                        tint = secondaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Quick Connect" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (qcChallenge != null) {
                                Text("Approve this code in Jellyfin → Quick Connect", fontSize = 12.5.sp, color = secondaryText)
                                Text(
                                    text = qcChallenge.code,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 5.sp,
                                    color = AccentSkyBlueStrong
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentSkyBlueStrong)
                                    Text("Waiting for approval…", fontSize = 12.sp, color = secondaryText)
                                }
                            } else {
                                Text(
                                    text = "Enter your Jellyfin URL above, then tap Generate Code to pair without typing your password.",
                                    fontSize = 12.5.sp,
                                    color = secondaryText
                                )
                            }
                        }
                    }
                    else -> {
                        ViauraOutlinedTextField(
                            value = apiToken,
                            onValueChange = { apiToken = it; errorMsg = null },
                            label = if (serverType == MediaServerType.PLEX) "X-Plex-Token" else "API Key / Access Token",
                            isDark = isDark,
                            leadingIcon = {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_key,
                                    contentDescription = null,
                                    tint = secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

            }

            AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x26EF4444))
                        .border(1.dp, Color(0x66EF4444), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(errorMsg.orEmpty(), fontSize = 12.5.sp, color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C))
                }
            }

            if (currentMethod != "Plex PIN") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AccentGradient)
                        .clickable(enabled = !isLoading) {
                            scope.launch {
                                errorMsg = null
                                isLoading = true
                                when (currentMethod) {
                                    "Password" -> {
                                        val res = MediaServerApiClient.authenticateByPassword(
                                            context, serverType, serverUrl, username, password, displayName
                                        )
                                        isLoading = false
                                        if (res.success && res.account != null) {
                                            Toast.makeText(context, "Connected to ${res.account.name}", Toast.LENGTH_SHORT).show()
                                            onConnected(res.account)
                                            onDismiss()
                                        } else {
                                            errorMsg = res.error ?: "Connection failed"
                                        }
                                    }
                                    "Quick Connect" -> {
                                        val res = MediaServerApiClient.initiateJellyfinQuickConnect(context, serverUrl)
                                        isLoading = false
                                        res.onSuccess { MediaServerAuthSession.quickConnectByUrl[qcKey] = it }
                                            .onFailure { errorMsg = it.message }
                                    }
                                    else -> {
                                        val res = MediaServerApiClient.authenticateWithToken(
                                            context, serverType, serverUrl, apiToken, displayName
                                        )
                                        isLoading = false
                                        if (res.success && res.account != null) {
                                            MediaServerAuthSession.plexAuthToken = null
                                            MediaServerStore.savePendingPlexToken(context, null)
                                            Toast.makeText(context, "Connected to ${res.account.name}", Toast.LENGTH_SHORT).show()
                                            onConnected(res.account)
                                            onDismiss()
                                        } else {
                                            errorMsg = res.error ?: "Connection failed"
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.4.dp, color = Color.White)
                    } else {
                        Text(
                            text = if (currentMethod == "Quick Connect") "Generate Quick Connect Code" else "Connect to ${serverType.displayName}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}
