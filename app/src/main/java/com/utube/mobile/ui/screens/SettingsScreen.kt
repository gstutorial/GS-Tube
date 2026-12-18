package com.utube.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.BackgroundPlayMode
import com.utube.mobile.engine.PreferredCodec
import com.utube.mobile.ui.UTubeViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: UTubeViewModel,
    onBack: () -> Unit,
    onOpenSignIn: () -> Unit
) {
    val prefs by vm.prefs.state.collectAsState()
    val signInState by vm.signIn.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showLicenses by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var clearRemoteAccountHistory by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            title = { Text("Settings", fontWeight = FontWeight.Bold) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp)
        ) {
            item {
                SectionHeader("Account")
                ListItem(
                    headlineContent = { Text(signInState.selectedAccount?.name ?: "Not signed in") },
                    supportingContent = { Text(signInState.selectedAccount?.email ?: "Tap to sign in or manage accounts") },
                    leadingContent = {
                        val avatar = signInState.selectedAccount?.avatarUrl
                        if (!avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(40.dp).clip(CircleShape)
                            )
                        } else {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(40.dp))
                        }
                    },
                    modifier = Modifier.clickable { onOpenSignIn() }
                )
                Divider()
            }

            item {
                SectionHeader("Appearance")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        AppThemeMode.SYSTEM to "System",
                        AppThemeMode.LIGHT to "Light",
                        AppThemeMode.DARK to "Dark",
                        AppThemeMode.AMOLED to "AMOLED"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { vm.prefs.setThemeMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchSettingRow(
                        title = "Dynamic Color (Material You)",
                        subtitle = "Match system wallpaper palette",
                        checked = prefs.dynamicColor,
                        onCheckedChange = { vm.prefs.setDynamicColor(it) }
                    )
                }
                Divider()
            }

            item {
                SectionHeader("Playback & Gestures")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        BackgroundPlayMode.ALWAYS to "Background Audio",
                        BackgroundPlayMode.PIP to "PiP",
                        BackgroundPlayMode.OFF to "Off"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = prefs.backgroundPlayMode == mode,
                            onClick = { vm.prefs.setBackgroundPlayMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
                SwitchSettingRow(
                    title = "Swipe Gestures",
                    subtitle = "Vertical swipe for brightness & volume; horizontal drag to seek",
                    checked = prefs.swipeGesturesEnabled,
                    onCheckedChange = { vm.prefs.setSwipeGesturesEnabled(it) }
                )

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "Default Speed: ${String.format("%.2fx", prefs.defaultPlaybackSpeed)}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Slider(
                        value = prefs.defaultPlaybackSpeed,
                        onValueChange = {
                            val snapped = (kotlin.math.round(it * 4f) / 4f).coerceIn(0.25f, 3.0f)
                            vm.prefs.setDefaultPlaybackSpeed(snapped)
                        },
                        valueRange = 0.25f..3.0f
                    )
                }

                Text(
                    text = "Max Auto Resolution",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Auto", 2160 to "4K", 1080 to "1080p", 720 to "720p").forEach { (h, lbl) ->
                        FilterChip(
                            selected = prefs.maxResolutionHeight == h,
                            onClick = {
                                vm.prefs.setMaxResolutionHeight(h)
                                vm.playerController.applyTrackPreferences()
                            },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text(
                    text = "Preferred Video Codec",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreferredCodec.values().forEach { codec ->
                        FilterChip(
                            selected = prefs.preferredCodec == codec,
                            onClick = {
                                vm.prefs.setPreferredCodec(codec)
                                vm.playerController.applyTrackPreferences()
                            },
                            label = { Text(codec.label) }
                        )
                    }
                }
                Divider()
            }

            item {
                SectionHeader("Community Enhancements")
                SwitchSettingRow(
                    title = "SponsorBlock",
                    subtitle = "Auto-skip sponsored segments, intros, and promos",
                    checked = prefs.sponsorBlockEnabled,
                    onCheckedChange = { vm.prefs.setSponsorBlockEnabled(it) }
                )
                if (prefs.sponsorBlockEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = prefs.skipSponsors,
                            onClick = { vm.prefs.setSponsorCategory("sponsor", !prefs.skipSponsors) },
                            label = { Text("Sponsor") }
                        )
                        FilterChip(
                            selected = prefs.skipIntros,
                            onClick = { vm.prefs.setSponsorCategory("intro", !prefs.skipIntros) },
                            label = { Text("Intro") }
                        )
                        FilterChip(
                            selected = prefs.skipOutros,
                            onClick = { vm.prefs.setSponsorCategory("outro", !prefs.skipOutros) },
                            label = { Text("Outro") }
                        )
                        FilterChip(
                            selected = prefs.skipSelfPromo,
                            onClick = { vm.prefs.setSponsorCategory("selfpromo", !prefs.skipSelfPromo) },
                            label = { Text("Self-Promo") }
                        )
                    }
                }
                SwitchSettingRow(
                    title = "DeArrow",
                    subtitle = "Replace clickbait video titles with community titles",
                    checked = prefs.deArrowEnabled,
                    onCheckedChange = { vm.prefs.setDeArrowEnabled(it) }
                )
                SwitchSettingRow(
                    title = "Return YouTube Dislike",
                    subtitle = "Display community-estimated dislike counts",
                    checked = prefs.returnYouTubeDislikeEnabled,
                    onCheckedChange = { vm.prefs.setRydEnabled(it) }
                )
                Divider()
            }

            item {
                SectionHeader("Data & About")
                ListItem(
                    headlineContent = { Text("Set GS Tube as default YouTube app") },
                    supportingContent = {
                        Text("Tap to open Android's 'Open by default' settings and add youtube.com / youtu.be links.")
                    },
                    modifier = Modifier.clickable {
                        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            android.content.Intent(
                                android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                android.net.Uri.parse("package:${context.packageName}")
                            )
                        } else {
                            android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:${context.packageName}")
                            )
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )
                ListItem(
                    headlineContent = { Text("Clear watch & search history") },
                    supportingContent = { Text("Requires confirmation before clearing local or YouTube history") },
                    modifier = Modifier.clickable {
                        clearRemoteAccountHistory = false
                        showClearHistoryDialog = true
                    }
                )
                val updateState by vm.updateManager.state.collectAsState()
                ListItem(
                    headlineContent = {
                        Text(if (updateState.updateReady) "Install GS Tube update (${updateState.latestVersionName.orEmpty()})" else "Check for updates")
                    },
                    supportingContent = {
                        Text(
                            updateState.statusText
                                ?: "Version ${com.utube.mobile.BuildConfig.VERSION_NAME} • Auto-checks GitHub Releases"
                        )
                    },
                    modifier = Modifier.clickable {
                        if (updateState.updateReady) {
                            vm.updateManager.installUpdate()
                        } else {
                            vm.updateManager.checkNowManual()
                        }
                    }
                )
                ListItem(
                    headlineContent = { Text("GS Tube") },
                    supportingContent = { Text("Built By Gobind sharma") }
                )
                ListItem(
                    headlineContent = { Text("Open-Source Licenses & Engine Attribution") },
                    supportingContent = { Text("Powered by SmartTube MediaServiceCore (MIT) & ExoPlayer SABR (Apache 2.0)") },
                    modifier = Modifier.clickable { showLicenses = true }
                )
            }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear search & local history?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "By default, this only clears GS Tube's local search suggestions and device watch cache. Your Google/YouTube account watch history will stay safe.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { clearRemoteAccountHistory = !clearRemoteAccountHistory }
                    ) {
                        Checkbox(
                            checked = clearRemoteAccountHistory,
                            onCheckedChange = { clearRemoteAccountHistory = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Column {
                            Text(
                                "Also permanently clear YouTube account watch history",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (clearRemoteAccountHistory) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Warning: removes synced YouTube watch history across all devices.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val wipeRemote = clearRemoteAccountHistory
                    showClearHistoryDialog = false
                    vm.clearAllWatchHistory(clearRemoteAccount = wipeRemote, clearSearch = true)
                    android.widget.Toast.makeText(
                        context,
                        if (wipeRemote) "Cleared local and YouTube account history" else "Cleared local search & watch cache",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Text(
                        if (clearRemoteAccountHistory) "Clear Everywhere" else "Clear Local Only",
                        color = if (clearRemoteAccountHistory) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("Licenses & Credits") },
            text = {
                Text(
                    "GS Tube reuses the SmartTube engine:\n" +
                        "• SmartTube / MediaServiceCore / SharedModules — MIT License\n" +
                        "• ExoPlayer (Amazon port + SABR) — Apache License 2.0\n" +
                        "• J2V8 — Eclipse Public License 1.0\n" +
                        "• SponsorBlock, DeArrow, Return YouTube Dislike community APIs"
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        modifier = Modifier.clickable { onCheckedChange(!checked) }
    )
}

@Composable
fun SignInDialog(
    vm: UTubeViewModel,
    onDismiss: () -> Unit
) {
    val state by vm.signIn.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = {
            vm.cancelSignIn()
            onDismiss()
        },
        title = { Text("Google Accounts", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.accounts.isNotEmpty()) {
                    state.accounts.forEach { acc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.selectAccount(acc.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = acc.isSelected, onClick = { vm.selectAccount(acc.id) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.name.ifBlank { "Account" }, fontWeight = FontWeight.SemiBold)
                                if (acc.email.isNotBlank()) {
                                    Text(acc.email, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(onClick = { vm.removeAccount(acc.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove account")
                            }
                        }
                    }
                    Divider()
                }

                if (state.isSigningIn) {
                    val code = state.activationCode
                    if (code != null) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Enter this code at yt.be/activate:")
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = code,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = {
                                    clipboard.setText(AnnotatedString(code))
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/device"))
                                    )
                                }) {
                                    Icon(Icons.Default.OpenInBrowser, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy Code & Open Browser")
                                }
                            }
                        }
                    } else {
                        Text("Requesting activation code…")
                    }
                } else {
                    Button(
                        onClick = { vm.startDeviceCodeSignIn() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add Google Account (OAuth Device Code)")
                    }
                }

                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.cancelSignIn()
                onDismiss()
            }) { Text("Done") }
        }
    )
}

@Composable
fun PlaylistPickerDialog(
    vm: UTubeViewModel
) {
    val videoId by vm.playlistPickerVideoId.collectAsState()
    val choices by vm.playlistChoices.collectAsState()
    var newName by remember { mutableStateOf("") }

    if (videoId == null) return

    AlertDialog(
        onDismissRequest = { vm.closePlaylistPicker() },
        title = { Text("Save to playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (choices.isEmpty()) {
                    Text("Sign in or create a new playlist below.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(200.dp)) {
                        items(choices, key = { it.id }) { pl ->
                            ListItem(
                                headlineContent = { Text(pl.title) },
                                trailingContent = {
                                    if (pl.isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = "Selected")
                                    }
                                },
                                modifier = Modifier.clickable { vm.togglePlaylistItem(pl) }
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = {
                        vm.createPlaylistAndAdd(newName)
                        newName = ""
                    }) {
                        Text("Create")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.closePlaylistPicker() }) { Text("Done") }
        }
    )
}
