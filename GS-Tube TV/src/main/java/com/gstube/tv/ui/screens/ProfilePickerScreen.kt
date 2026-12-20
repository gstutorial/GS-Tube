package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gstube.tv.R
import com.gstube.tv.engine.AccountUi
import com.gstube.tv.engine.KidsProfileUi
import com.gstube.tv.engine.ProfileSplashState
import com.gstube.tv.engine.QrCodeHelper
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors

private val KidsAvatarColors = listOf(
    Color(0xFFFF9800), // Giraffe Orange
    Color(0xFF00ACC1), // Dino Teal
    Color(0xFF7E57C2), // Rocket Purple
    Color(0xFF43A047), // Forest Green
    Color(0xFFEC407A)  // Star Pink
)

private val KidsAvatarIcons: List<ImageVector> = listOf(
    Icons.Default.Pets,
    Icons.Default.Face,
    Icons.Default.RocketLaunch,
    Icons.Default.AutoAwesome,
    Icons.Default.Star
)

@Composable
fun KidsProfileBadgeAvatar(
    avatarIndex: Int,
    size: Dp,
    iconSize: Dp
) {
    val mascotRes = when ((avatarIndex.coerceAtLeast(0)) % 3) {
        0 -> R.drawable.ic_kid_mascot_1
        1 -> R.drawable.ic_kid_mascot_2
        else -> R.drawable.ic_kid_mascot_3
    }
    Image(
        painter = painterResource(id = mascotRes),
        contentDescription = "Kids mascot",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
    )
}

@Composable
fun ProfilePickerScreen(
    accounts: List<AccountUi>,
    kidsProfiles: List<KidsProfileUi>,
    defaultKidsParentAccountId: Int? = null,
    pairingCode: String?,
    onSelectAccount: (Int) -> Unit,
    onSelectKidsProfile: (KidsProfileUi) -> Unit,
    onWatchAsGuest: () -> Unit,
    onStartAddAccount: () -> Unit,
    onCancelPairing: () -> Unit,
    onCreateKidsProfile: (parentAccountId: Int, name: String, avatarIndex: Int, ageTier: String) -> Unit,
    onUpdateKidsProfile: (profileId: String, name: String, avatarIndex: Int, ageTier: String, parentAccountId: Int?) -> Unit = { _, _, _, _, _ -> },
    onRemoveKidsProfile: (String) -> Unit,
    onRemoveAccount: (Int) -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val modalCancelFocus = remember { FocusRequester() }
    var manageTarget by remember { mutableStateOf<AccountUi?>(null) }
    var manageKidsTarget by remember { mutableStateOf<KidsProfileUi?>(null) }
    var addKidsParent by remember { mutableStateOf<AccountUi?>(null) }
    var editKidsTarget by remember { mutableStateOf<KidsProfileUi?>(null) }
    var focusedIsKids by remember { mutableStateOf(false) }

    LaunchedEffect(accounts.size, kidsProfiles.size, pairingCode, manageTarget, manageKidsTarget, addKidsParent, editKidsTarget) {
        if (pairingCode != null) {
            runCatching { modalCancelFocus.requestFocus() }
        } else if (manageTarget == null && manageKidsTarget == null && addKidsParent == null && editKidsTarget == null) {
            runCatching { firstFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E)),
        contentAlignment = Alignment.Center
    ) {
        // Dynamic TV-aspect-ratio cropped background crossfading between Standard (crimson wave) and Kids (playful dark teal)
        Crossfade(
            targetState = focusedIsKids,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            label = "pickerBackground"
        ) { isKidsBg ->
            Image(
                painter = painterResource(
                    id = if (isKidsBg) R.drawable.bg_profile_kids else R.drawable.bg_profile_standard
                ),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Soft studio vignette so foreground avatars & pills pop cleanly on every TV aspect ratio
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0x3308090D),
                            Color(0x7A08090D),
                            Color(0xB8050609)
                        ),
                        radius = 1200f
                    )
                )
        )
        if (pairingCode == null && manageTarget == null && manageKidsTarget == null && addKidsParent == null && editKidsTarget == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                        contentDescription = "GS Tube TV",
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Crossfade(
                            targetState = focusedIsKids,
                            animationSpec = tween(260),
                            label = "pickerBrandTitle"
                        ) { kidsTitle ->
                            Text(
                                text = if (kidsTitle) "GS Kids" else "GS Tube",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Built by Gobind Sharma",
                            color = Color(0xB3FFFFFF),
                            fontSize = 10.sp
                        )
                    }
                }

                Spacer(Modifier.height(44.dp))

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    itemsIndexed(accounts, key = { idx, acc -> "acc_${idx}_${acc.id}_${acc.email}" }) { idx, acc ->
                        val isFirst = idx == 0
                        ProfileAvatarTile(
                            account = acc,
                            modifier = if (isFirst) Modifier.focusRequester(firstFocus) else Modifier,
                            onFocusChanged = { if (it) focusedIsKids = false },
                            onSelect = { onSelectAccount(acc.id) },
                            onManage = { manageTarget = acc }
                        )
                    }

                    itemsIndexed(kidsProfiles.take(1), key = { idx, kid -> "kid_${idx}_${kid.id}" }) { _, kid ->
                        KidsAvatarTile(
                            profile = kid,
                            parentName = accounts.firstOrNull { it.id == kid.parentAccountId }?.name,
                            onFocusChanged = { if (it) focusedIsKids = true },
                            onSelect = { onSelectKidsProfile(kid) },
                            onManage = { manageKidsTarget = kid }
                        )
                    }

                    if (accounts.isNotEmpty() && kidsProfiles.isEmpty()) {
                        item("add_kids_profile") {
                            val defaultParent = accounts.firstOrNull { it.id == defaultKidsParentAccountId } ?: accounts.first()
                            AddCircleTile(
                                label = "Add Kids",
                                icon = Icons.Default.ChildCare,
                                accentBg = Color(0xFF1A3442),
                                onFocusChanged = { if (it) focusedIsKids = true },
                                onClick = { addKidsParent = defaultParent }
                            )
                        }
                    }

                    item("add_account") {
                        AddCircleTile(
                            label = "Add account",
                            icon = Icons.Default.Add,
                            accentBg = Color(0x6640424A),
                            modifier = if (accounts.isEmpty() && kidsProfiles.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                            onFocusChanged = { if (it) focusedIsKids = false },
                            onClick = onStartAddAccount
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                var guestFocused by remember { mutableStateOf(false) }
                val guestScale by animateFloatAsState(
                    targetValue = if (guestFocused) 1.07f else 1.0f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
                    label = "guestScale"
                )
                Box(
                    modifier = Modifier
                        .scale(guestScale)
                        .requiredHeightIn(min = 44.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (guestFocused) TvColors.FocusFill else Color(0x992A2B31))
                        .border(
                            width = if (guestFocused) 2.dp else 1.dp,
                            color = if (guestFocused) Color.White else Color(0x33FFFFFF),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .tvClickable(onFocusChange = {
                            guestFocused = it
                            if (it) focusedIsKids = false
                        }) { onWatchAsGuest() }
                        .padding(horizontal = 28.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Watch as guest",
                        color = if (guestFocused) Color(0xFF0F0F12) else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Device Code + QR Pairing Overlay
        if (pairingCode != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD808080A))
                    .onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                            onCancelPairing()
                            true
                        } else false
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .width(720.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF19191D))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))
                        .padding(32.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val qrBmp = remember(pairingCode) {
                        QrCodeHelper.generateQrBitmap("https://www.google.com/device", 280)
                    }
                    if (qrBmp != null) {
                        Box(
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(10.dp)
                        ) {
                            Image(
                                bitmap = qrBmp,
                                contentDescription = "Scan QR to sign in",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.width(28.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Sign in to add account",
                            color = TvColors.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Scan the QR code or visit google.com/device (or yt.be/activate) on your phone and enter:",
                            color = TvColors.TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(18.dp))
                        if (pairingCode == "...") {
                            CircularProgressIndicator(color = TvColors.Red, modifier = Modifier.size(32.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF28282E))
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = pairingCode,
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 4.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                        var cancelFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .focusRequester(modalCancelFocus)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (cancelFocused) TvColors.FocusFill else Color(0xFF2A2A30))
                                .tvClickable(onFocusChange = { cancelFocused = it }) { onCancelPairing() }
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text(
                                "Cancel",
                                color = if (cancelFocused) TvColors.FocusText else TvColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        manageTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { manageTarget = null },
                containerColor = Color(0xFF1F1F24),
                titleContentColor = TvColors.TextPrimary,
                textContentColor = TvColors.TextSecondary,
                title = { Text(target.name.ifBlank { "Account" }) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (kidsProfiles.isEmpty()) "Create a dedicated GS Kids profile linked to this account, or remove this account from GS Tube TV."
                            else "Manage or remove this account from GS Tube TV. (GS Kids allows 1 Kids profile per device; edit it from the Kids gear button.)"
                        )
                        if (kidsProfiles.isEmpty()) {
                            var addKidFoc by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (addKidFoc) TvColors.FocusFill else Color(0xFF1A3442))
                                    .tvClickable(onFocusChange = { addKidFoc = it }) {
                                        val parent = target
                                        manageTarget = null
                                        addKidsParent = parent
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.ChildCare,
                                    contentDescription = null,
                                    tint = if (addKidFoc) TvColors.FocusText else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Add Kids profile under ${target.name.ifBlank { "Account" }}",
                                    color = if (addKidFoc) TvColors.FocusText else Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    var rmFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (rmFocused) TvColors.Red else Color(0xFF332024))
                            .tvClickable(onFocusChange = { rmFocused = it }) {
                                onRemoveAccount(target.id)
                                manageTarget = null
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Remove account", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    var backFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (backFocused) TvColors.FocusFill else Color(0xFF2D2D32))
                            .tvClickable(onFocusChange = { backFocused = it }) { manageTarget = null }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text("Cancel", color = if (backFocused) TvColors.FocusText else TvColors.TextPrimary)
                    }
                }
            )
        }

        manageKidsTarget?.let { kid ->
            AlertDialog(
                onDismissRequest = { manageKidsTarget = null },
                containerColor = Color(0xFF1F1F24),
                titleContentColor = TvColors.TextPrimary,
                textContentColor = TvColors.TextSecondary,
                title = { Text("${kid.name} • Kids Profile") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Age preset: ${kid.ageTier}")
                        var editFoc by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (editFoc) TvColors.FocusFill else Color(0xFF1A3442))
                                .tvClickable(onFocusChange = { editFoc = it }) {
                                    manageKidsTarget = null
                                    editKidsTarget = kid
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = if (editFoc) TvColors.FocusText else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Edit Kids name, avatar & age",
                                color = if (editFoc) TvColors.FocusText else Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                },
                confirmButton = {
                    var rmFoc by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (rmFoc) TvColors.Red else Color(0xFF332024))
                            .tvClickable(onFocusChange = { rmFoc = it }) {
                                onRemoveKidsProfile(kid.id)
                                manageKidsTarget = null
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Kids profile", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    var cFoc by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (cFoc) TvColors.FocusFill else Color(0xFF2D2D32))
                            .tvClickable(onFocusChange = { cFoc = it }) { manageKidsTarget = null }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text("Cancel", color = if (cFoc) TvColors.FocusText else TvColors.TextPrimary)
                    }
                }
            )
        }

        val dialogModeParent = addKidsParent
        val dialogModeKid = editKidsTarget
        if (dialogModeParent != null || dialogModeKid != null) {
            val ageTiers = listOf("Preschool (4 & under)", "Younger (5-8)", "Older (9-12)")
            var selectedAvatarIdx by remember(dialogModeKid?.id, dialogModeParent?.id) {
                mutableIntStateOf(dialogModeKid?.avatarIndex ?: 0)
            }
            val initialParentId = dialogModeKid?.parentAccountId
                ?: defaultKidsParentAccountId?.takeIf { id -> accounts.any { it.id == id } }
                ?: dialogModeParent?.id
                ?: accounts.firstOrNull()?.id
                ?: 0
            var selectedParentId by remember(dialogModeKid?.id, dialogModeParent?.id) {
                mutableIntStateOf(initialParentId)
            }
            val namePresets = listOf("Kids", "Kavya", "Aarav", "Junior")
            var customName by remember(dialogModeKid?.id, dialogModeParent?.id) {
                mutableStateOf(dialogModeKid?.name ?: "Kids")
            }
            var showMiniKeyboard by remember { mutableStateOf(true) }
            var useSystemIme by remember(dialogModeKid?.id, dialogModeParent?.id) { mutableStateOf(false) }
            var selectedAgeIdx by remember(dialogModeKid?.id, dialogModeParent?.id) {
                mutableIntStateOf(
                    ageTiers.indexOfFirst { it.equals(dialogModeKid?.ageTier, ignoreCase = true) }.let { if (it >= 0) it else 1 }
                )
            }

            val avatarFirstFocus = remember { FocusRequester() }
            val kbdToggleFocus = remember { FocusRequester() }
            val nameFieldFocus = remember { FocusRequester() }
            val miniKeyFirstFocus = remember { FocusRequester() }
            val presetFirstFocus = remember { FocusRequester() }
            val saveBtnFocus = remember { FocusRequester() }

            LaunchedEffect(dialogModeKid?.id, dialogModeParent?.id) {
                kotlinx.coroutines.delay(70L)
                runCatching { avatarFirstFocus.requestFocus() }
            }

            AlertDialog(
                onDismissRequest = {
                    addKidsParent = null
                    editKidsTarget = null
                },
                containerColor = Color(0xFF191A20),
                titleContentColor = Color.White,
                textContentColor = TvColors.TextSecondary,
                title = {
                    val boundAccName = accounts.firstOrNull { it.id == selectedParentId }?.name?.ifBlank { "Account" } ?: "Account"
                    Text(
                        if (dialogModeKid != null) "Edit Kids Profile (${dialogModeKid.name})"
                        else "Add Kids Profile ($boundAccName)"
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("Choose Kids avatar:", color = TvColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KidsAvatarColors.indices.forEach { idx ->
                                var avFoc by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .then(if (idx == 0) Modifier.focusRequester(avatarFirstFocus) else Modifier)
                                        .clip(CircleShape)
                                        .border(
                                            width = if (avFoc) 3.dp else if (selectedAvatarIdx == idx) 2.dp else 0.dp,
                                            color = if (avFoc) Color.White else if (selectedAvatarIdx == idx) Color(0xFF38BDF8) else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .tvClickable(onFocusChange = { avFoc = it }) { selectedAvatarIdx = idx }
                                ) {
                                    KidsProfileBadgeAvatar(avatarIndex = idx, size = 38.dp, iconSize = 20.dp)
                                }
                            }
                        }

                        if (accounts.size > 1) {
                            Text("Allotted parent account (locked for Kids):", color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(accounts, key = { "kid_par_${it.id}" }) { acc ->
                                    var pFoc by remember { mutableStateOf(false) }
                                    val isChosen = selectedParentId == acc.id
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (pFoc) TvColors.FocusFill else if (isChosen) Color(0xFF0284C7) else Color(0xFF282830))
                                            .border(if (pFoc) 2.dp else 0.dp, Color.White, RoundedCornerShape(14.dp))
                                            .tvClickable(onFocusChange = { pFoc = it }) { selectedParentId = acc.id }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = acc.name.ifBlank { acc.email.ifBlank { "Account" } },
                                            color = if (pFoc) TvColors.FocusText else Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Child's name:", color = TvColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            var kbdToggleFoc by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .focusRequester(kbdToggleFocus)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (kbdToggleFoc) TvColors.FocusFill else Color(0xFF282830))
                                    .tvClickable(onFocusChange = { kbdToggleFoc = it }) { showMiniKeyboard = !showMiniKeyboard }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    if (showMiniKeyboard) "Hide Remote Keys" else "Type with Remote",
                                    color = if (kbdToggleFoc) TvColors.FocusText else Color(0xFF7DD3FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (!useSystemIme) {
                            var nameBoxFoc by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(nameFieldFocus)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF121318))
                                    .border(
                                        width = if (nameBoxFoc) 2.dp else 1.dp,
                                        color = if (nameBoxFoc) Color(0xFF38BDF8) else Color(0xFF3F3F46),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    runCatching { (if (showMiniKeyboard) miniKeyFirstFocus else presetFirstFocus).requestFocus() }
                                                    return@onPreviewKeyEvent true
                                                }
                                                KeyEvent.KEYCODE_DPAD_UP -> {
                                                    runCatching { kbdToggleFocus.requestFocus() }
                                                    return@onPreviewKeyEvent true
                                                }
                                            }
                                        }
                                        false
                                    }
                                    .tvClickable(onFocusChange = { nameBoxFoc = it }) {
                                        useSystemIme = true
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = customName.ifBlank { "Enter child's name" },
                                    color = if (customName.isBlank()) Color(0xFF71717A) else Color.White,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (nameBoxFoc) "OK: System Keyboard" else "",
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 11.sp
                                )
                            }
                        } else {
                            LaunchedEffect(useSystemIme) {
                                kotlinx.coroutines.delay(40L)
                                runCatching { nameFieldFocus.requestFocus() }
                            }
                            OutlinedTextField(
                                value = customName,
                                onValueChange = { if (it.length <= 24) customName = it },
                                singleLine = true,
                                placeholder = { Text("Enter child's name", color = Color(0xFF71717A), fontSize = 13.sp) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        useSystemIme = false
                                        runCatching { (if (showMiniKeyboard) miniKeyFirstFocus else presetFirstFocus).requestFocus() }
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFF38BDF8),
                                    unfocusedBorderColor = Color(0xFF3F3F46),
                                    focusedContainerColor = Color(0xFF121318),
                                    unfocusedContainerColor = Color(0xFF121318)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(nameFieldFocus)
                                    .onFocusChanged { if (!it.isFocused) useSystemIme = false }
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    useSystemIme = false
                                                    runCatching { (if (showMiniKeyboard) miniKeyFirstFocus else presetFirstFocus).requestFocus() }
                                                    return@onPreviewKeyEvent true
                                                }
                                                KeyEvent.KEYCODE_DPAD_UP -> {
                                                    useSystemIme = false
                                                    runCatching { kbdToggleFocus.requestFocus() }
                                                    return@onPreviewKeyEvent true
                                                }
                                            }
                                        }
                                        false
                                    }
                            )
                        }

                        if (showMiniKeyboard) {
                            val miniRows = listOf(
                                listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"),
                                listOf("K", "L", "M", "N", "O", "P", "Q", "R", "S", "T"),
                                listOf("U", "V", "W", "X", "Y", "Z", "SPACE", "DEL", "CLR")
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                miniRows.forEachIndexed { rIdx, row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        row.forEachIndexed { cIdx, key ->
                                            var kFoc by remember { mutableStateOf(false) }
                                            Box(
                                                modifier = Modifier
                                                    .then(if (rIdx == 0 && cIdx == 0) Modifier.focusRequester(miniKeyFirstFocus) else Modifier)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (kFoc) TvColors.FocusFill else Color(0xFF25262E))
                                                    .tvClickable(onFocusChange = { kFoc = it }) {
                                                        when (key) {
                                                            "DEL" -> if (customName.isNotEmpty()) customName = customName.dropLast(1)
                                                            "CLR" -> customName = ""
                                                            "SPACE" -> if (customName.isNotEmpty() && customName.length < 24) customName += " "
                                                            else -> if (customName.length < 24) {
                                                                val ch = if (customName.isEmpty() || customName.endsWith(" ")) key else key.lowercase()
                                                                customName += ch
                                                            }
                                                        }
                                                    }
                                                    .padding(horizontal = if (key.length > 1) 7.dp else 8.dp, vertical = 5.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    key,
                                                    color = if (kFoc) TvColors.FocusText else Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            namePresets.forEachIndexed { idx, label ->
                                var nFoc by remember { mutableStateOf(false) }
                                val sel = customName.equals(label, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .then(if (idx == 0) Modifier.focusRequester(presetFirstFocus) else Modifier)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (nFoc) TvColors.FocusFill else if (sel) TvColors.Red else Color(0xFF282830))
                                        .tvClickable(onFocusChange = { nFoc = it }) { customName = label }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(label, color = if (nFoc) TvColors.FocusText else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Text("Content age range:", color = TvColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ageTiers.forEachIndexed { idx, tier ->
                                var aFoc by remember { mutableStateOf(false) }
                                val sel = selectedAgeIdx == idx
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (aFoc) TvColors.FocusFill else if (sel) Color(0xFF0284C7) else Color(0xFF282830))
                                        .tvClickable(onFocusChange = { aFoc = it }) { selectedAgeIdx = idx }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(tier, color = if (aFoc) TvColors.FocusText else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    var saveFoc by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .focusRequester(saveBtnFocus)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (saveFoc) TvColors.FocusFill else TvColors.Red)
                            .tvClickable(onFocusChange = { saveFoc = it }) {
                                val finalName = customName.trim().ifBlank { "Kids" }
                                val age = ageTiers[selectedAgeIdx]
                                if (dialogModeKid != null) {
                                    onUpdateKidsProfile(dialogModeKid.id, finalName, selectedAvatarIdx, age, selectedParentId)
                                } else if (dialogModeParent != null) {
                                    onCreateKidsProfile(selectedParentId, finalName, selectedAvatarIdx, age)
                                }
                                addKidsParent = null
                                editKidsTarget = null
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            if (dialogModeKid != null) "Save changes" else "Create profile",
                            color = if (saveFoc) TvColors.FocusText else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    var canFoc by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (canFoc) TvColors.FocusFill else Color(0xFF2D2D32))
                            .tvClickable(onFocusChange = { canFoc = it }) {
                                addKidsParent = null
                                editKidsTarget = null
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text("Cancel", color = if (canFoc) TvColors.FocusText else TvColors.TextPrimary)
                    }
                }
            )
        }
    }
}

@Composable
fun ProfileSplashOverlay(splash: ProfileSplashState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0C))
    ) {
        // Matching official TV profile loading background (crimson wave for standard, playful teal for Kids)
        Image(
            painter = painterResource(
                id = if (splash.isKids) R.drawable.bg_profile_kids else R.drawable.bg_profile_standard
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xD80A0A0C),
                            Color(0xB80A0A0C),
                            Color(0x4D0A0A0C)
                        )
                    )
                )
        )

        // Top-right GS Tube / GS Kids brand watermark matching official YouTube TV loading screen
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 30.dp, end = 42.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                contentDescription = null,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (splash.isKids) "GS Kids" else "GS Tube",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Center-left avatar + rotating thin white arc + "Welcome <Name> / Getting your profile ready..."
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 176.dp, end = 64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    trackColor = Color(0x28FFFFFF),
                    strokeWidth = 3.5.dp,
                    modifier = Modifier.size(126.dp)
                )
                Box(
                    modifier = Modifier
                        .size(106.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF202026)),
                    contentAlignment = Alignment.Center
                ) {
                    if (splash.isKids) {
                        KidsProfileBadgeAvatar(avatarIndex = splash.kidsAvatarIndex, size = 106.dp, iconSize = 54.dp)
                    } else if (!splash.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = splash.avatarUrl,
                            contentDescription = splash.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val initial = splash.name.trim().firstOrNull()?.uppercaseChar()?.toString()
                        if (initial != null && splash.name != "Guest") {
                            Text(initial, color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Medium)
                        } else {
                            Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(48.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.width(28.dp))

            Column {
                Text(
                    text = if (splash.isKids) "Welcome to GS Kids, ${splash.name}" else "Welcome ${splash.name}",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (splash.isKids) "Getting GS Kids ready..." else "Getting your profile ready...",
                    color = Color(0xFFD4D4D8),
                    fontSize = 16.sp
                )
            }
        }
    }
}

@Composable
private fun ProfileAvatarTile(
    account: AccountUi,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onSelect: () -> Unit,
    onManage: () -> Unit
) {
    var avatarFocused by remember { mutableStateOf(false) }
    var gearFocused by remember { mutableStateOf(false) }
    val activeHighlight = avatarFocused || gearFocused
    val scale by animateFloatAsState(
        targetValue = if (avatarFocused) 1.13f else if (gearFocused) 1.04f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "avatarScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(168.dp)
    ) {
        Box(
            modifier = modifier
                .size(136.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(Color(0xFF1F7A8C))
                .then(
                    if (avatarFocused) Modifier.border(4.dp, Color.White, CircleShape) else Modifier
                )
                .tvClickable(onFocusChange = {
                    avatarFocused = it
                    onFocusChanged(it)
                }) { onSelect() },
            contentAlignment = Alignment.Center
        ) {
            if (!account.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = account.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val initial = account.name.trim().firstOrNull()?.uppercaseChar()?.toString()
                if (initial != null) {
                    Text(initial, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Medium)
                } else {
                    Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(56.dp))
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = account.name.ifBlank { "YouTube User" },
            color = if (activeHighlight) Color.White else Color.White.copy(alpha = 0.85f),
            fontSize = 18.sp,
            fontWeight = if (activeHighlight) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(2.dp))
        Text(
            text = account.email.ifBlank { "@account" },
            color = Color(0xCCFFFFFF),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.alpha(if (activeHighlight && account.email.isNotBlank()) 1f else 0f)
        )

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .size(34.dp)
                .alpha(if (activeHighlight) 1f else 0f)
                .clip(CircleShape)
                .background(if (gearFocused) TvColors.FocusFill else Color(0x66232327))
                .tvClickable(onFocusChange = {
                    gearFocused = it
                    onFocusChanged(it)
                }) { onManage() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = "Manage account",
                tint = if (gearFocused) TvColors.FocusText else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun KidsAvatarTile(
    profile: KidsProfileUi,
    parentName: String?,
    onFocusChanged: (Boolean) -> Unit = {},
    onSelect: () -> Unit,
    onManage: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var gearFocused by remember { mutableStateOf(false) }
    val active = focused || gearFocused
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.13f else if (gearFocused) 1.04f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "kidScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(168.dp)
    ) {
        Box(
            modifier = Modifier
                .size(136.dp)
                .scale(scale)
                .clip(CircleShape)
                .then(if (focused) Modifier.border(4.dp, Color.White, CircleShape) else Modifier)
                .tvClickable(onFocusChange = {
                    focused = it
                    onFocusChanged(it)
                }) { onSelect() },
            contentAlignment = Alignment.Center
        ) {
            KidsProfileBadgeAvatar(avatarIndex = profile.avatarIndex, size = 136.dp, iconSize = 66.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = profile.name,
            color = if (active) Color.White else Color.White.copy(alpha = 0.85f),
            fontSize = 18.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (!parentName.isNullOrBlank()) "GS Kids • $parentName" else "GS Kids",
            color = Color(0xFF7DD3FC),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.alpha(if (active) 1f else 0.7f)
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .alpha(if (active) 1f else 0f)
                .clip(CircleShape)
                .background(if (gearFocused) TvColors.FocusFill else Color(0x66232327))
                .tvClickable(onFocusChange = {
                    gearFocused = it
                    onFocusChanged(it)
                }) { onManage() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = "Manage Kids profile",
                tint = if (gearFocused) TvColors.FocusText else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AddCircleTile(
    label: String,
    icon: ImageVector,
    accentBg: Color,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.13f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "addScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(168.dp)
    ) {
        Box(
            modifier = modifier
                .size(136.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(if (focused) Color.White else accentBg)
                .tvClickable(onFocusChange = {
                    focused = it
                    onFocusChanged(it)
                }) { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (focused) Color(0xFF0F0F12) else Color.White,
                modifier = Modifier.size(54.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = label,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.85f),
            fontSize = 18.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium
        )
    }
}
