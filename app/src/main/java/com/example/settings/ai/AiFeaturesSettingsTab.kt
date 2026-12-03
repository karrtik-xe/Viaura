package com.example.ui.components

import com.example.ui.theme.Neutral

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import com.example.ui.i18n.Text
import androidx.compose.runtime.*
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
import com.example.ai.*
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

/**
 * Settings > Advanced > AI Features.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiFeaturesSettingsPanel(
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    var settings by remember { mutableStateOf(AiFeaturesSettingsStore.load(context)) }
    fun update(block: (AiFeaturesSettings) -> AiFeaturesSettings) {
        settings = block(settings)
        AiFeaturesSettingsStore.save(context, settings)
    }

    var apiKeyText by remember(settings.providerId) {
        mutableStateOf(if (settings.hasApiKey) AiFeaturesSettingsStore.readApiKey(context) else "")
    }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var apiConfigExpanded by remember { mutableStateOf(false) }
    var verifyState by remember { mutableStateOf<ApiKeyVerificationState>(ApiKeyVerificationState.Idle) }

    var balanceInfo by remember { mutableStateOf<AiProviderService.AccountBalance?>(null) }
    var isBalanceLoading by remember { mutableStateOf(false) }
    var balanceErrorMessage by remember { mutableStateOf<String?>(null) }

    fun checkBalance(provider: AiProvider, key: String) {
        if (key.isBlank()) {
            balanceInfo = null
            balanceErrorMessage = null
            return
        }
        isBalanceLoading = true
        balanceErrorMessage = null
        scope.launch {
            val result = AiProviderService.fetchAccountBalance(provider, key)
            isBalanceLoading = false
            result.fold(
                onSuccess = { b ->
                    balanceInfo = b
                    balanceErrorMessage = null
                },
                onFailure = {
                    balanceInfo = null
                    balanceErrorMessage = "Balance check nahi ho paya"
                }
            )
        }
    }

    var isLanguageSearchOpen by remember { mutableStateOf(false) }
    var languageSearchQuery by remember { mutableStateOf("") }

    var customPromptText by remember { mutableStateOf(settings.customPrompt) }
    var showPromptFilePicker by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {

        // ================= SECTION: AI FEATURES =================
        val expressive = com.example.ui.components.LocalMaterial3Expressive.current
        SectionHeader("AI FEATURES", secondaryText)
        GroupedGlassColumn(
            isDark = isDark,
            originalCorner = 20.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            // 1. Enable AI Features Toggle
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                    ToggleRow(
                        icon = Icons.Outlined.Memory,
                        title = "Enable AI Features",
                        subtitle = if (settings.aiFeaturesEnabled) "AI features are active" else "Turn on to configure a provider",
                        checked = settings.aiFeaturesEnabled,
                        isDark = isDark,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onCheckedChange = { checked -> update { it.copy(aiFeaturesEnabled = checked) } }
                    )
                }
            }

            if (settings.aiFeaturesEnabled) {
                // 2. Provider Row
                segment { pos ->
                    GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                        PlayerChoiceRow(
                            title = "Provider",
                            description = "AI provider used for verification and translation",
                            value = settings.providerId,
                            options = AiProvider.entries.map { it.id to it.displayName },
                            isDark = isDark,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            borderColor = borderColor,
                            onChange = { key ->
                                update { it.copy(providerId = key, selectedModelId = "", discoveredModelIds = emptyList()) }
                                verifyState = ApiKeyVerificationState.Idle
                                balanceInfo = null
                                balanceErrorMessage = null
                            }
                        )
                    }
                }

                // 4. API Configuration (expandable with smooth animation)
                segment { pos ->
                    GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { apiConfigExpanded = !apiConfigExpanded }
                                .padding(horizontal = if (expressive) 4.dp else 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (expressive) {
                                ExpressiveIconBadge(
                                    icon = Icons.Outlined.Key,
                                    isDark = isDark,
                                    size = 38.dp,
                                    iconSize = 19.dp,
                                    selected = verifyState is ApiKeyVerificationState.Verified,
                                    tint = if (verifyState is ApiKeyVerificationState.Verified) Color.White else AccentSkyBlue
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("API Configuration", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    when (verifyState) {
                                        is ApiKeyVerificationState.Verified -> "Verified"
                                        else -> "Tap to configure"
                                    },
                                    fontSize = 12.sp,
                                    color = if (verifyState is ApiKeyVerificationState.Verified) Color(0xFF10B981) else secondaryText
                                )
                            }
                            StyledIcon(
                                imageVector = if (apiConfigExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = apiConfigExpanded,
                            enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                    expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                            exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                    shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isDark) Color(0x14FFFFFF) else Color(0x0A000000))
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                    .padding(16.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {

                                    if (settings.provider == AiProvider.DEFAULT) {
                                        OutlinedFieldLike(
                                            label = "Base URL (OpenAI-compatible)",
                                            value = settings.customBaseUrl,
                                            onValueChange = { update { s -> s.copy(customBaseUrl = it) } },
                                            isDark = isDark,
                                            borderColor = borderColor,
                                            primaryText = primaryText,
                                            secondaryText = secondaryText
                                        )
                                    }

                                    // API Key field (whole box is the touch area; the caret scrolls the long key into view)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.40f) else Neutral.F1F5F9.copy(alpha = 0.70f))
                                            .border(1.dp, AccentSkyBlue.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            FollowCursorTextField(
                                                value = apiKeyText,
                                                onValueChange = { apiKeyText = it },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(start = 14.dp, end = 6.dp),
                                                minHeight = 50.dp,
                                                placeholder = "API Key",
                                                placeholderColor = secondaryText,
                                                visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = com.example.ui.theme.LocalAppFontFamily.current, color = primaryText, fontSize = 14.sp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .clickable { apiKeyVisible = !apiKeyVisible },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                StyledIcon(
                                                    imageVector = if (apiKeyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                    contentDescription = "Toggle API key visibility",
                                                    tint = secondaryText,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Verify Key button
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (apiKeyText.isBlank()) AccentSkyBlue.copy(alpha = 0.4f) else AccentSkyBlue)
                                            .clickable(enabled = apiKeyText.isNotBlank() && verifyState !is ApiKeyVerificationState.Verifying) {
                                                AiFeaturesSettingsStore.saveApiKey(context, apiKeyText)
                                                update { it.copy(hasApiKey = apiKeyText.isNotBlank()) }
                                                verifyState = ApiKeyVerificationState.Verifying
                                                balanceInfo = null
                                                balanceErrorMessage = null
                                                scope.launch {
                                                    val result = AiProviderService.verifyKeyAndListModels(
                                                        provider = settings.provider,
                                                        apiKey = apiKeyText,
                                                        customBaseUrl = settings.customBaseUrl
                                                    )
                                                    result.fold(
                                                        onSuccess = { models ->
                                                            verifyState = ApiKeyVerificationState.Verified(models)
                                                            // Auto-pick a model that is likely to actually work (free/cheap tier
                                                            // first) so the user isn't stuck manually hunting for one that
                                                            // doesn't 402. Manual selection below can still override it.
                                                            val autoPicked = if (settings.autoSelectBestModel) {
                                                                BestModelSelector.pickBest(models)?.id
                                                            } else null
                                                            update {
                                                                it.copy(
                                                                    discoveredModelIds = models.map { m -> m.id },
                                                                    selectedModelId = autoPicked
                                                                        ?: it.selectedModelId.ifBlank { models.firstOrNull()?.id ?: "" }
                                                                )
                                                            }
                                                            checkBalance(settings.provider, apiKeyText)
                                                        },
                                                        onFailure = { err ->
                                                            verifyState = ApiKeyVerificationState.Failed(err.localizedMessage ?: "Verification failed")
                                                            balanceInfo = null
                                                            balanceErrorMessage = null
                                                            Toast.makeText(context, "Verify failed: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
                                                        }
                                                    )
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (verifyState is ApiKeyVerificationState.Verifying) {
                                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                        } else {
                                            Text("Verify Key", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }
                                    }

                                    when (val s = verifyState) {
                                        is ApiKeyVerificationState.Verified -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                StyledIcon(Icons.Outlined.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "Verified (${s.models.size} models discovered)",
                                                    color = Color(0xFF10B981), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold
                                                )
                                            }

                                            Spacer(Modifier.height(8.dp))

                                            // Balance / Credit information block
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (isDark) Color(0x14FFFFFF) else Color(0x08000000))
                                                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                if (isBalanceLoading) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = AccentSkyBlue,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("Checking balance...", fontSize = 11.5.sp, color = secondaryText)
                                                    }
                                                } else if (balanceErrorMessage != null) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(balanceErrorMessage!!, fontSize = 11.5.sp, color = secondaryText)
                                                        if (settings.provider == AiProvider.DEEPSEEK || settings.provider == AiProvider.OPENROUTER) {
                                                            IconButton(
                                                                onClick = { checkBalance(settings.provider, apiKeyText) },
                                                                modifier = Modifier.size(22.dp)
                                                            ) {
                                                                StyledIcon(
                                                                    imageVector = Icons.Outlined.Refresh,
                                                                    contentDescription = "Refresh balance",
                                                                    tint = secondaryText,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    when (val b = balanceInfo) {
                                                        is AiProviderService.AccountBalance.DeepSeek -> {
                                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Text(
                                                                        text = "Balance: ${b.totalBalance} ${b.currency}".trim(),
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = primaryText
                                                                    )
                                                                    IconButton(
                                                                        onClick = { checkBalance(settings.provider, apiKeyText) },
                                                                        modifier = Modifier.size(22.dp)
                                                                    ) {
                                                                        StyledIcon(
                                                                            imageVector = Icons.Outlined.Refresh,
                                                                            contentDescription = "Refresh balance",
                                                                            tint = secondaryText,
                                                                            modifier = Modifier.size(15.dp)
                                                                        )
                                                                    }
                                                                }
                                                                Spacer(Modifier.height(6.dp))
                                                                LinearProgressIndicator(
                                                                    progress = { b.progress },
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .height(5.dp)
                                                                        .clip(RoundedCornerShape(3.dp)),
                                                                    color = AccentSkyBlue,
                                                                    trackColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
                                                                )
                                                            }
                                                        }
                                                        is AiProviderService.AccountBalance.OpenRouter -> {
                                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Text(
                                                                        text = "Remaining: $${b.remaining}",
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = primaryText
                                                                    )
                                                                    IconButton(
                                                                        onClick = { checkBalance(settings.provider, apiKeyText) },
                                                                        modifier = Modifier.size(22.dp)
                                                                    ) {
                                                                        StyledIcon(
                                                                            imageVector = Icons.Outlined.Refresh,
                                                                            contentDescription = "Refresh balance",
                                                                            tint = secondaryText,
                                                                            modifier = Modifier.size(15.dp)
                                                                        )
                                                                    }
                                                                }
                                                                Spacer(Modifier.height(6.dp))
                                                                LinearProgressIndicator(
                                                                    progress = { b.progress },
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .height(5.dp)
                                                                        .clip(RoundedCornerShape(3.dp)),
                                                                    color = AccentSkyBlue,
                                                                    trackColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
                                                                )
                                                            }
                                                        }
                                                        is AiProviderService.AccountBalance.Unsupported -> {
                                                            Text(
                                                                text = "Yeh provider balance API se nahi dikhata — apna account ${b.website} par check karein",
                                                                fontSize = 11.5.sp,
                                                                color = secondaryText,
                                                                lineHeight = 16.sp
                                                            )
                                                        }
                                                        null -> {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Text("Check account balance", fontSize = 11.5.sp, color = secondaryText)
                                                                IconButton(
                                                                    onClick = { checkBalance(settings.provider, apiKeyText) },
                                                                    modifier = Modifier.size(22.dp)
                                                                ) {
                                                                    StyledIcon(
                                                                        imageVector = Icons.Outlined.Refresh,
                                                                        contentDescription = "Check balance",
                                                                        tint = secondaryText,
                                                                        modifier = Modifier.size(15.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        is ApiKeyVerificationState.Failed -> {
                                            Text(s.message, color = Color(0xFFEF4444), fontSize = 12.sp)
                                        }
                                        else -> {}
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))

                            ToggleRow(
                                icon = Icons.Outlined.AutoAwesome,
                                title = "Auto-select Best Model",
                                subtitle = "Pick a working model automatically after Verify Key (prefers free/cheap models to avoid payment errors)",
                                checked = settings.autoSelectBestModel,
                                isDark = isDark,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onCheckedChange = { checked ->
                                    update {
                                        val autoPicked = if (checked) {
                                            BestModelSelector.pickBest(it.discoveredModelIds.map { id -> AiModelInfo(id) })?.id
                                        } else null
                                        it.copy(
                                            autoSelectBestModel = checked,
                                            selectedModelId = autoPicked ?: it.selectedModelId
                                        )
                                    }
                                }
                            )

                            Spacer(Modifier.height(8.dp))

                            // Select Model (using Orientation-style PopupMenu instead of bottom sheet)
                            val modelOptions = settings.discoveredModelIds.ifEmpty {
                                if (settings.selectedModelId.isNotBlank()) listOf(settings.selectedModelId) else emptyList()
                            }.map { it to it }

                            PlayerChoiceRow(
                                title = "Select Model",
                                description = if (modelOptions.isEmpty()) "Verify your key to discover models" else "Model discovered from verified ${settings.provider.displayName}",
                                value = settings.selectedModelId,
                                options = modelOptions,
                                isDark = isDark,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                borderColor = borderColor,
                                emptyMessage = "No models discovered. Please verify API key first.",
                                onChange = { key ->
                                    // Manually picking a model is always an explicit override, even
                                    // when auto-select is on.
                                    update { it.copy(selectedModelId = key) }
                                }
                            )

                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    }
                }

                // 5. AI Features sub-toggle
                segment { pos ->
                    GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                        ToggleRow(
                            icon = Icons.Outlined.Tune,
                            title = "AI Features",
                            subtitle = "Enable individual AI features",
                            checked = settings.subFeaturesEnabled,
                            isDark = isDark,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onCheckedChange = { checked -> update { it.copy(subFeaturesEnabled = checked) } }
                        )
                    }
                }

                if (settings.subFeaturesEnabled) {
                    segment { pos ->
                        GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                            ToggleRow(
                                drawableRes = R.drawable.viaura_aitranslate,
                                title = "AI Subtitle Translate",
                                subtitle = if (settings.hasUsableModel) "Translate the currently selected subtitle track"
                                           else "Select and verify a provider model first",
                                checked = settings.subtitleTranslateEnabled,
                                enabled = settings.hasUsableModel,
                                isDark = isDark,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onCheckedChange = { checked -> update { it.copy(subtitleTranslateEnabled = checked) } }
                            )

                            AnimatedVisibility(
                                visible = settings.subtitleTranslateEnabled && settings.hasUsableModel,
                                enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                        expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)),
                                exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                        shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Spacer(Modifier.height(8.dp))

                                    // 6. Source language
                                    PlayerChoiceRow(
                                        title = "Source Language",
                                        description = "Subtitle language or Auto Detect",
                                        value = settings.sourceLanguageCode,
                                        options = listOf("auto" to "Auto Detect") + TranslateLanguages.ALL.map { it.code to it.label },
                                        isDark = isDark,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        borderColor = borderColor,
                                        onChange = { key -> update { it.copy(sourceLanguageCode = key) } }
                                    )
                                    Spacer(Modifier.height(10.dp))

                                    // 7. Target language
                                    Text("Target Language", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
                                    Spacer(Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isDark) Color(0x14FFFFFF) else Color(0x08000000))
                                            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                            .padding(14.dp)
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            // Top Header Row with Title, Current Selection, and Search Icon Button
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(36.dp)
                                                            .clip(com.example.ui.components.expressiveIconShape(CircleShape))
                                                            .background(AccentSkyBlue.copy(alpha = 0.18f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text("\uD83C\uDF10", fontSize = 16.sp) // Globe icon
                                                    }
                                                    Spacer(Modifier.width(10.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "Target Language",
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = primaryText
                                                        )
                                                        Spacer(Modifier.height(2.dp))
                                                        val selectedLang = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }
                                                        Text(
                                                            text = selectedLang?.label ?: "English",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = AccentSkyBlue,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }

                                                Spacer(Modifier.width(8.dp))

                                                // Search button at the top
                                                Surface(
                                                    shape = CircleShape,
                                                    color = if (isLanguageSearchOpen) AccentSkyBlue.copy(alpha = 0.22f)
                                                            else if (isDark) Color.White.copy(alpha = 0.08f)
                                                            else Color.Black.copy(alpha = 0.06f),
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isLanguageSearchOpen) AccentSkyBlue else borderColor.copy(alpha = 0.6f)
                                                    ),
                                                    onClick = {
                                                        isLanguageSearchOpen = !isLanguageSearchOpen
                                                        if (!isLanguageSearchOpen) languageSearchQuery = ""
                                                    }
                                                ) {
                                                    Box(
                                                        modifier = Modifier.size(34.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        StyledIcon(
                                                            imageVector = if (isLanguageSearchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                                                            contentDescription = if (isLanguageSearchOpen) "Close search" else "Search languages",
                                                            tint = if (isLanguageSearchOpen) AccentSkyBlue else secondaryText,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            // Animated Search Bar
                                            AnimatedVisibility(
                                                visible = isLanguageSearchOpen,
                                                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                                exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.40f) else Neutral.F1F5F9.copy(alpha = 0.70f))
                                                            .border(1.dp, AccentSkyBlue.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                                            .padding(horizontal = 10.dp)
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            StyledIcon(
                                                                imageVector = Icons.Outlined.Search,
                                                                contentDescription = null,
                                                                tint = AccentSkyBlue,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(Modifier.width(8.dp))
                                                            FollowCursorTextField(
                                                                value = languageSearchQuery,
                                                                onValueChange = { languageSearchQuery = it },
                                                                minHeight = 40.dp,
                                                                placeholder = "Search all world languages...",
                                                                placeholderColor = secondaryText.copy(alpha = 0.6f),
                                                                textStyle = androidx.compose.ui.text.TextStyle(
                                                                    fontFamily = com.example.ui.theme.LocalAppFontFamily.current,
                                                                    color = primaryText,
                                                                    fontSize = 13.sp
                                                                ),
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (languageSearchQuery.isNotEmpty()) {
                                                                StyledIcon(
                                                                    imageVector = Icons.Outlined.Close,
                                                                    contentDescription = "Clear",
                                                                    tint = secondaryText,
                                                                    modifier = Modifier
                                                                        .size(16.dp)
                                                                        .clickable { languageSearchQuery = "" }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(Modifier.height(10.dp))

                                            // Language Chips: Search Results or Left/Right Slide Presets
                                            if (languageSearchQuery.isNotBlank()) {
                                                val query = languageSearchQuery.trim()
                                                val filteredLanguages = remember(query) {
                                                    TranslateLanguages.ALL.filter {
                                                        it.label.contains(query, ignoreCase = true) ||
                                                        it.code.contains(query, ignoreCase = true)
                                                    }
                                                }

                                                Text(
                                                    text = "${filteredLanguages.size} matching languages:",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = secondaryText
                                                )
                                                Spacer(Modifier.height(6.dp))

                                                if (filteredLanguages.isEmpty()) {
                                                    Text(
                                                        text = "No languages match \"$query\"",
                                                        fontSize = 12.sp,
                                                        color = secondaryText,
                                                        modifier = Modifier.padding(vertical = 8.dp)
                                                    )
                                                } else {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        filteredLanguages.forEach { item ->
                                                            val isSelected = item.code == settings.translateLanguageCode
                                                            val chipBg = if (isSelected) {
                                                                if (isDark) AccentSkyBlueStrong.copy(alpha = 0.40f) else AccentContainerLight
                                                            } else {
                                                                if (isDark) Color(0x1AFFFFFF) else Neutral.F1F5F9
                                                            }
                                                            val chipBorder = if (isSelected) AccentSkyBlue else borderColor

                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(12.dp))
                                                                    .background(chipBg)
                                                                    .border(1.dp, chipBorder, RoundedCornerShape(12.dp))
                                                                    .clickable {
                                                                        update { it.copy(translateLanguageCode = item.code) }
                                                                    }
                                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                                            ) {
                                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                                    if (isSelected) {
                                                                        StyledIcon(
                                                                            imageVector = Icons.Outlined.Check,
                                                                            contentDescription = null,
                                                                            tint = AccentSkyBlue,
                                                                            modifier = Modifier.size(13.dp)
                                                                        )
                                                                        Spacer(Modifier.width(4.dp))
                                                                    }
                                                                    Text(
                                                                        text = item.label,
                                                                        fontSize = 11.5.sp,
                                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                                        color = if (isSelected) AccentSkyBlue else primaryText
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                // Horizontal scrollable row for quick slide / presets (left-right slide)
                                                Text(
                                                    text = "Quick Presets:",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = secondaryText
                                                )
                                                Spacer(Modifier.height(6.dp))

                                                val presetCodes = listOf(
                                                    "hi", "en", "es", "fr", "de", "ja", "ko", "zh", "ru", "ar",
                                                    "pt", "it", "bn", "ur", "mr", "te", "ta", "gu", "pa", "tr", "id", "vi", "th"
                                                )
                                                val orderedLanguages = remember(settings.translateLanguageCode) {
                                                    val selectedEntry = TranslateLanguages.ALL.firstOrNull { it.code == settings.translateLanguageCode }
                                                    val presets = presetCodes.mapNotNull { code -> TranslateLanguages.ALL.firstOrNull { it.code == code } }
                                                    if (selectedEntry != null && !presets.contains(selectedEntry)) {
                                                        listOf(selectedEntry) + presets
                                                    } else if (selectedEntry != null) {
                                                        listOf(selectedEntry) + (presets - selectedEntry)
                                                    } else {
                                                        presets
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    orderedLanguages.forEach { item ->
                                                        val isSelected = item.code == settings.translateLanguageCode
                                                        val chipBg = if (isSelected) {
                                                            if (isDark) AccentSkyBlueStrong.copy(alpha = 0.40f) else AccentContainerLight
                                                        } else {
                                                            if (isDark) Color(0x1AFFFFFF) else Neutral.F1F5F9
                                                        }
                                                        val chipBorder = if (isSelected) AccentSkyBlue else borderColor

                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(chipBg)
                                                                .border(1.dp, chipBorder, RoundedCornerShape(12.dp))
                                                                .clickable {
                                                                    update { it.copy(translateLanguageCode = item.code) }
                                                                }
                                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                        ) {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                if (isSelected) {
                                                                    StyledIcon(
                                                                        imageVector = Icons.Outlined.Check,
                                                                        contentDescription = null,
                                                                        tint = AccentSkyBlue,
                                                                        modifier = Modifier.size(13.dp)
                                                                    )
                                                                    Spacer(Modifier.width(4.dp))
                                                                }
                                                                Text(
                                                                    text = item.label,
                                                                    fontSize = 11.5.sp,
                                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                                    color = if (isSelected) AccentSkyBlue else primaryText
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    Text("Custom Prompt & Translation Rules", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
                                    Text("Leave blank for automatic default translation", fontSize = 11.5.sp, color = secondaryText)
                                    Spacer(Modifier.height(8.dp))

                                    val promptFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                                    val promptKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isDark) Color(0x14FFFFFF) else Color(0x08000000))
                                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                                            .verticalScroll(rememberScrollState())
                                            .pointerInput(Unit) {
                                                detectTapGestures {
                                                    try { promptFocus.requestFocus() } catch (_: Throwable) {}
                                                    promptKeyboard?.show()
                                                }
                                            }
                                            .padding(14.dp)
                                    ) {
                                        if (customPromptText.isEmpty()) {
                                            Text("Custom Prompt (Optional)", color = secondaryText, fontSize = 13.sp)
                                        }
                                        BasicTextField(
                                            value = customPromptText,
                                            onValueChange = { customPromptText = it },
                                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = com.example.ui.theme.LocalAppFontFamily.current, color = primaryText, fontSize = 13.sp, lineHeight = 18.sp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 92.dp)
                                                .focusRequester(promptFocus)
                                        )
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedActionButton(
                                            label = "Upload .txt",
                                            icon = Icons.Outlined.UploadFile,
                                            isDark = isDark,
                                            borderColor = borderColor,
                                            primaryText = primaryText,
                                            modifier = Modifier.weight(1f),
                                            onClick = { showPromptFilePicker = true }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(AccentSkyBlue)
                                                .clickable {
                                                    update { it.copy(customPrompt = customPromptText) }
                                                    Toast.makeText(context, "Prompt saved", Toast.LENGTH_SHORT).show()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                StyledIcon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Save Prompt", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    segment { pos ->
                        GlassSegment(position = pos, isDark = isDark, offFill = cardBg, offBorderColor = borderColor) {
                            ToggleRow(
                                icon = Icons.Outlined.DriveFileRenameOutline,
                                title = "Bulk Rename",
                                subtitle = "AI-assisted bulk rename (future feature)",
                                checked = settings.bulkRenameEnabled,
                                enabled = false,
                                isDark = isDark,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onCheckedChange = { checked -> update { it.copy(bulkRenameEnabled = checked) } }
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------------- Pickers & Modals ----------------

    if (showPromptFilePicker) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.IMPORT_SETTINGS,
            itemCount = 1,
            itemDescription = "Prompt text file",
            isDark = isDark,
            customTitle = "Select Prompt .txt File",
            customActionLabel = "Select",
            allowedFileExtensions = setOf("txt"),
            onFileSelected = { file ->
                showPromptFilePicker = false
                try {
                    customPromptText = file.readText()
                    update { it.copy(customPrompt = customPromptText) }
                    Toast.makeText(context, "Prompt loaded from ${file.name}", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Could not read file: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showPromptFilePicker = false }
        )
    }
}
