package com.amon.timer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val PREFS_LAST_SESSION = "amon_last_session_prefs"
private const val KEY_LAST_TIMER_MINUTES = "last_timer_minutes"
private const val KEY_LAST_POMO_FOCUS_MINUTES = "last_pomo_focus_minutes"

private const val PREFS_BLOCK_CACHE = "amon_block_sheet_cache"
private const val KEY_CACHED_BLOCK_COUNT = "cached_block_count"
private const val KEY_CACHED_BLOCK_ENABLED = "cached_block_enabled"
private const val KEY_CACHED_ICONS_B64 = "cached_icons_b64"

internal fun saveLastNonStopwatchMinutes(
    context: Context,
    mode: FocusModeType,
    durationSeconds: Int,
    pomodoroConfig: PomodoroConfig?
) {
    if (mode == FocusModeType.STOPWATCH) return
    val mins = ((durationSeconds + 29) / 60).coerceIn(5, 480)
    val prefs = context.getSharedPreferences(PREFS_LAST_SESSION, Context.MODE_PRIVATE)
    prefs.edit().apply {
        putInt(KEY_LAST_TIMER_MINUTES, mins)
        if (mode == FocusModeType.POMODORO) {
            putInt(KEY_LAST_POMO_FOCUS_MINUTES, (pomodoroConfig?.focusMinutes ?: mins).coerceIn(5, 480))
        }
        apply()
    }
}

internal fun getSavedLastTimerMinutes(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_LAST_SESSION, Context.MODE_PRIVATE)
    if (prefs.contains(KEY_LAST_TIMER_MINUTES)) {
        return prefs.getInt(KEY_LAST_TIMER_MINUTES, 25).coerceIn(5, 480)
    }
    // Fallback to last recorded non-stopwatch session from storage if available
    val lastNonStopwatch = try {
        FocusSessionManager.getAllSessions(context)
            .lastOrNull { !it.mode.equals("STOPWATCH", ignoreCase = true) && it.durationMinutes >= 5 }
    } catch (_: Exception) {
        null
    }
    val initialMins = lastNonStopwatch?.durationMinutes?.coerceIn(5, 480) ?: 25
    prefs.edit().putInt(KEY_LAST_TIMER_MINUTES, initialMins).apply()
    return initialMins
}

private fun loadCachedBlockedPreview(context: Context): Triple<List<Bitmap>, Int, Boolean> {
    val prefs = context.getSharedPreferences(PREFS_BLOCK_CACHE, Context.MODE_PRIVATE)
    val count = prefs.getInt(KEY_CACHED_BLOCK_COUNT, 0)
    val enabled = prefs.getBoolean(KEY_CACHED_BLOCK_ENABLED, true)
    val rawIcons = prefs.getString(KEY_CACHED_ICONS_B64, "") ?: ""
    val bitmaps = if (rawIcons.isNotBlank()) {
        rawIcons.split("||").mapNotNull { chunk ->
            try {
                val bytes = android.util.Base64.decode(chunk, android.util.Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        }
    } else {
        emptyList()
    }
    return Triple(bitmaps, count, enabled)
}

private fun saveCachedBlockedPreview(
    context: Context,
    bitmaps: List<Bitmap>,
    count: Int,
    enabled: Boolean
) {
    val prefs = context.getSharedPreferences(PREFS_BLOCK_CACHE, Context.MODE_PRIVATE)
    val encoded = bitmaps.take(3).mapNotNull { bmp ->
        try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }.joinToString("||")

    prefs.edit()
        .putInt(KEY_CACHED_BLOCK_COUNT, count)
        .putBoolean(KEY_CACHED_BLOCK_ENABLED, enabled)
        .putString(KEY_CACHED_ICONS_B64, encoded)
        .apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusLauncherBottomSheet(
    isDark: Boolean,
    goldColor: Color,
    cardBg: Color,
    textMain: Color,
    textMuted: Color,
    initialMode: FocusModeType = FocusModeType.TIMER,
    initialTimerMinutes: Int? = null,
    availableSubjects: List<String>,
    selectedSubject: String,
    onSubjectChange: (String) -> Unit,
    onStartFocus: (mode: FocusModeType, durationSeconds: Int, pomodoroConfig: PomodoroConfig?) -> Unit,
    onOpenBlockTab: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val savedTimerMins = remember {
        initialTimerMinutes?.coerceIn(5, 480) ?: getSavedLastTimerMinutes(context)
    }
    val savedPomoFocusMins = remember {
        val prefs = context.getSharedPreferences(PREFS_LAST_SESSION, Context.MODE_PRIVATE)
        prefs.getInt(KEY_LAST_POMO_FOCUS_MINUTES, savedTimerMins).coerceIn(5, 480)
    }

    var currentMode by remember { mutableStateOf(initialMode) }
    var timerMinutes by remember { mutableIntStateOf(savedTimerMins) }

    // Pomodoro states
    var pomoFocusMinutes by remember { mutableIntStateOf(savedPomoFocusMins) }
    var pomoShortBreak by remember { mutableIntStateOf(5) }
    var pomoLongBreak by remember { mutableIntStateOf(15) }
    var pomoRounds by remember { mutableIntStateOf(4) }
    var pomoAutoStartNext by remember { mutableStateOf(true) }

    // Drum Scroll Time Picker Dialog State
    var showDrumTimeDialog by remember { mutableStateOf(false) }
    var isEditingPomodoroFocus by remember { mutableStateOf(false) }

    // Load last cached blocked apps immediately (no initial loading flicker)
    val initialCached = remember { loadCachedBlockedPreview(context) }
    var blockedIconBitmaps by remember { mutableStateOf(initialCached.first) }
    var totalBlockedCount by remember { mutableIntStateOf(initialCached.second) }
    var isBlockerEnabled by remember { mutableStateOf(initialCached.third) }

    // Refresh blocked apps silently in background after a short delay
    LaunchedEffect(Unit) {
        delay(650L)
        val freshData = withContext(Dispatchers.IO) {
            val blockedPkgs = BlockAppManager.getBlockedPackages(context)
            val apps = BlockAppManager.getLaunchableApps(context)
            val matchedIcons = apps
                .filter { blockedPkgs.contains(it.packageName) }
                .sortedBy { it.appName.lowercase() }
                .take(3)
                .mapNotNull { it.icon?.toBitmap(width = 72, height = 72) }
            val enabled = BlockAppManager.isBlockingEnabled(context)
            saveCachedBlockedPreview(context, matchedIcons, blockedPkgs.size, enabled)
            Triple(matchedIcons, blockedPkgs.size, enabled)
        }
        blockedIconBitmaps = freshData.first
        totalBlockedCount = freshData.second
        isBlockerEnabled = freshData.third
    }

    val glassBorder = if (isDark) Color(0x2AFFFFFF) else Color(0xFFCBD5E1)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isDark) Color(0xFF14141A) else Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isDark) Color(0x44FFFFFF) else Color(0x33000000))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 30.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Launch Focus Session",
                    color = textMain,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                        .clickable { onDismiss() }
                ) {
                    Text("✕", color = textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 3-Mode Selector Tabs
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isDark) Color(0xFF1B1B24) else Color(0xFFE2E8F0))
                    .padding(3.dp)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    FocusModeType.entries.forEach { mode ->
                        val isSelected = currentMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(50))
                                .background(if (isSelected) goldColor else Color.Transparent)
                                .clickable {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    currentMode = mode
                                }
                        ) {
                            Text(
                                text = mode.title,
                                color = if (isSelected) Color.Black else textMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Body according to selected mode
            when (currentMode) {
                FocusModeType.TIMER -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    isEditingPomodoroFocus = false
                                    showDrumTimeDialog = true
                                }
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (timerMinutes >= 60) {
                                    val h = timerMinutes / 60
                                    val m = timerMinutes % 60
                                    if (m > 0) "${h}h ${m}m" else "${h}h"
                                } else "${timerMinutes}m",
                                fontSize = 46.sp,
                                fontWeight = FontWeight.Black,
                                color = goldColor
                            )
                            Text(
                                text = "Tap to set custom time",
                                fontSize = 11.sp,
                                color = textMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Text("QUICK PICK", fontSize = 11.sp, color = textMuted, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(15, 30, 45).forEach { mins ->
                                    val isSel = timerMinutes == mins
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSel) goldColor else (if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)))
                                            .border(1.dp, if (isSel) goldColor else glassBorder, RoundedCornerShape(12.dp))
                                            .clickable {
                                                FocusSoundManager.triggerHaptic(context, false)
                                                timerMinutes = mins
                                            }
                                    ) {
                                        Text(
                                            text = "${mins}m",
                                            color = if (isSel) Color.Black else textMain,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val is1h = timerMinutes == 60
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (is1h) goldColor else (if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)))
                                        .border(1.dp, if (is1h) goldColor else glassBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            timerMinutes = 60
                                        }
                                ) {
                                    Text("1h", color = if (is1h) Color.Black else textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }

                                val is90m = timerMinutes == 90
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (is90m) goldColor else (if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)))
                                        .border(1.dp, if (is90m) goldColor else glassBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            timerMinutes = 90
                                        }
                                ) {
                                    Text("1.5h", color = if (is90m) Color.Black else textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }

                                val isCustom = timerMinutes !in listOf(15, 30, 45, 60, 90)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isCustom) goldColor else (if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)))
                                        .border(1.dp, if (isCustom) goldColor else glassBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            isEditingPomodoroFocus = false
                                            showDrumTimeDialog = true
                                        }
                                ) {
                                    Text(
                                        text = "Custom",
                                        color = if (isCustom) Color.Black else goldColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                FocusModeType.STOPWATCH -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "00:00:00", fontSize = 42.sp, fontWeight = FontWeight.Black, color = textMain)
                        Text(text = "Count-up Mode", fontSize = 13.sp, color = goldColor, fontWeight = FontWeight.Bold)
                    }
                }

                FocusModeType.POMODORO -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF1C1C26) else Color(0xFFF8FAFC))
                                .border(1.2.dp, goldColor, RoundedCornerShape(16.dp))
                                .clickable {
                                    pomoFocusMinutes = 25
                                    pomoShortBreak = 5
                                    pomoLongBreak = 15
                                    pomoRounds = 4
                                    FocusSoundManager.triggerHaptic(context, false)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Classic Pomodoro",
                                fontWeight = FontWeight.Black,
                                color = textMain,
                                fontSize = 14.sp
                            )
                        }

                        PomodoroStepperRow(
                            label = "Focus",
                            valueText = "$pomoFocusMinutes min",
                            onMinus = { if (pomoFocusMinutes > 5) pomoFocusMinutes -= 5 },
                            onPlus = { if (pomoFocusMinutes < 180) pomoFocusMinutes += 5 },
                            onTextClick = {
                                isEditingPomodoroFocus = true
                                showDrumTimeDialog = true
                            },
                            goldColor = goldColor,
                            textMain = textMain,
                            cardBg = if (isDark) Color(0xFF181822) else Color(0xFFF1F5F9),
                            glassBorder = glassBorder
                        )

                        PomodoroStepperRow(
                            label = "Short break",
                            valueText = "$pomoShortBreak min",
                            onMinus = { if (pomoShortBreak > 1) pomoShortBreak -= 1 },
                            onPlus = { if (pomoShortBreak < 30) pomoShortBreak += 1 },
                            onTextClick = {},
                            goldColor = goldColor,
                            textMain = textMain,
                            cardBg = if (isDark) Color(0xFF181822) else Color(0xFFF1F5F9),
                            glassBorder = glassBorder
                        )

                        PomodoroStepperRow(
                            label = "Long break",
                            valueText = "$pomoLongBreak min",
                            onMinus = { if (pomoLongBreak > 5) pomoLongBreak -= 5 },
                            onPlus = { if (pomoLongBreak < 60) pomoLongBreak += 5 },
                            onTextClick = {},
                            goldColor = goldColor,
                            textMain = textMain,
                            cardBg = if (isDark) Color(0xFF181822) else Color(0xFFF1F5F9),
                            glassBorder = glassBorder
                        )

                        PomodoroStepperRow(
                            label = "Rounds",
                            valueText = "$pomoRounds",
                            onMinus = { if (pomoRounds > 2) pomoRounds -= 1 },
                            onPlus = { if (pomoRounds < 8) pomoRounds += 1 },
                            onTextClick = {},
                            goldColor = goldColor,
                            textMain = textMain,
                            cardBg = if (isDark) Color(0xFF181822) else Color(0xFFF1F5F9),
                            glassBorder = glassBorder
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Start next focus by itself", color = textMain, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            Switch(
                                checked = pomoAutoStartNext,
                                onCheckedChange = { pomoAutoStartNext = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = goldColor, checkedTrackColor = goldColor.copy(alpha = 0.4f))
                            )
                        }
                    }
                }
            }

            // Subject row chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("STUDY SUBJECT", fontSize = 11.sp, color = textMuted, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val allSubjectsList = listOf("All") + availableSubjects.filter { !it.equals("All", ignoreCase = true) }
                    items(allSubjectsList) { subj ->
                        val isSel = selectedSubject.equals(subj, ignoreCase = true)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isSel) goldColor else (if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)))
                                .border(1.dp, if (isSel) goldColor else glassBorder, RoundedCornerShape(50))
                                .clickable {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    onSubjectChange(subj)
                                }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = subj,
                                color = if (isSel) Color.Black else textMain,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Blocked App Icons Preview Card
            val extraCount = (totalBlockedCount - blockedIconBitmaps.size).coerceAtLeast(0)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color(0xFF1A1A22) else cardBg)
                    .border(1.dp, goldColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                    .clickable {
                        FocusSoundManager.triggerHaptic(context, false)
                        onDismiss()
                        onOpenBlockTab?.invoke()
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (blockedIconBitmaps.isNotEmpty()) {
                        blockedIconBitmaps.forEach { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                            )
                        }
                        if (extraCount > 0) {
                            Text(
                                text = "+$extraCount more",
                                color = goldColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = if (totalBlockedCount > 0) "$totalBlockedCount apps" else "No apps selected",
                            color = goldColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = when {
                        !isBlockerEnabled -> "Blocker paused"
                        totalBlockedCount > 0 -> "Blocked during\nfocus"
                        else -> "Tap to choose"
                    },
                    color = textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    lineHeight = 14.sp
                )
            }

            // Big Launch Action Button
            Button(
                onClick = {
                    FocusSoundManager.triggerHaptic(context, false)
                    when (currentMode) {
                        FocusModeType.TIMER -> {
                            val secs = timerMinutes * 60
                            saveLastNonStopwatchMinutes(context, FocusModeType.TIMER, secs, null)
                            onStartFocus(FocusModeType.TIMER, secs, null)
                        }
                        FocusModeType.STOPWATCH -> {
                            onStartFocus(FocusModeType.STOPWATCH, 0, null)
                        }
                        FocusModeType.POMODORO -> {
                            val cfg = PomodoroConfig(
                                focusMinutes = pomoFocusMinutes,
                                shortBreakMinutes = pomoShortBreak,
                                longBreakMinutes = pomoLongBreak,
                                totalRounds = pomoRounds,
                                autoStartNextFocus = pomoAutoStartNext
                            )
                            val secs = pomoFocusMinutes * 60
                            saveLastNonStopwatchMinutes(context, FocusModeType.POMODORO, secs, cfg)
                            onStartFocus(FocusModeType.POMODORO, secs, cfg)
                        }
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = "Begin Focus Session",
                    color = Color.Black,
                    fontWeight = FontWeight.Black,
                    fontSize = 14.5.sp,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }

    // DRUM SCROLL TIME PICKER DIALOG (Hours & Minutes Wheel)
    if (showDrumTimeDialog) {
        val initialMins = if (isEditingPomodoroFocus) pomoFocusMinutes else timerMinutes
        DrumScrollTimePickerDialog(
            initialMinutes = initialMins,
            isDark = isDark,
            goldColor = goldColor,
            textMain = textMain,
            textMuted = textMuted,
            onConfirm = { selectedMins ->
                if (isEditingPomodoroFocus) {
                    pomoFocusMinutes = selectedMins
                } else {
                    timerMinutes = selectedMins
                }
                showDrumTimeDialog = false
            },
            onDismiss = { showDrumTimeDialog = false }
        )
    }
}

@Composable
fun PomodoroStepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onTextClick: () -> Unit,
    goldColor: Color,
    textMain: Color,
    cardBg: Color,
    glassBorder: Color
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontWeight = FontWeight.Bold, color = textMain, fontSize = 13.sp)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0x22FFFFFF))
                    .clickable {
                        FocusSoundManager.triggerHaptic(context, false)
                        onMinus()
                    }
            ) {
                Text("-", color = textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            Text(
                text = valueText,
                fontWeight = FontWeight.Black,
                color = goldColor,
                fontSize = 13.sp,
                modifier = Modifier
                    .widthIn(min = 50.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onTextClick() },
                textAlign = TextAlign.Center
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0x22FFFFFF))
                    .clickable {
                        FocusSoundManager.triggerHaptic(context, false)
                        onPlus()
                    }
            ) {
                Text("+", color = textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun DrumScrollTimePickerDialog(
    initialMinutes: Int,
    isDark: Boolean,
    goldColor: Color,
    textMain: Color,
    textMuted: Color,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val initialH = (initialMinutes / 60).coerceIn(0, 8)
    val initialM = (initialMinutes % 60)

    var selectedHour by remember { mutableIntStateOf(initialH) }
    var selectedMin by remember { mutableIntStateOf(initialM) }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(26.dp))
                .background(if (isDark) Color(0xFF161622) else Color.White)
                .border(1.2.dp, goldColor, RoundedCornerShape(26.dp))
                .padding(20.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Set Custom Time",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = goldColor
                )

                Text(
                    text = if (selectedHour > 0) "${selectedHour}h ${selectedMin}m" else "${selectedMin}m",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    color = textMain
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DrumWheelColumn(
                        items = (0..8).map { "$it h" },
                        initialIndex = initialH,
                        onItemSelected = { selectedHour = it },
                        isDark = isDark,
                        goldColor = goldColor,
                        textMain = textMain,
                        textMuted = textMuted,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = ":",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = goldColor,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    val minuteOptions = (0..55 step 5).toList()
                    val mIndex = minuteOptions.indexOfFirst { it >= initialM }.coerceAtLeast(0)
                    DrumWheelColumn(
                        items = minuteOptions.map { "$it m" },
                        initialIndex = mIndex,
                        onItemSelected = { selectedMin = minuteOptions[it] },
                        isDark = isDark,
                        goldColor = goldColor,
                        textMain = textMain,
                        textMuted = textMuted,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Cancel", color = textMuted, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            val finalMinutes = (selectedHour * 60 + selectedMin).coerceIn(5, 480)
                            onConfirm(finalMinutes)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Set Time", color = Color.Black, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrumWheelColumn(
    items: List<String>,
    initialIndex: Int,
    onItemSelected: (Int) -> Unit,
    isDark: Boolean,
    goldColor: Color,
    textMain: Color,
    textMuted: Color,
    modifier: Modifier = Modifier
) {
    val safeInitial = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centerIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo.minByOrNull { itemInfo ->
                val itemCenter = itemInfo.offset + itemInfo.size / 2
                kotlin.math.abs(itemCenter - viewportCenter)
            }?.index ?: listState.firstVisibleItemIndex
        }
    }

    LaunchedEffect(centerIndex) {
        if (items.isNotEmpty()) {
            onItemSelected(centerIndex.coerceIn(0, items.size - 1))
        }
    }

    val selectedNumberColor = if (isDark) Color.White else Color.Black

    Box(
        modifier = modifier.height(130.dp),
        contentAlignment = Alignment.Center
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = snapBehavior,
            contentPadding = PaddingValues(vertical = 46.dp),
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(items.size) { index ->
                val isSelected = centerIndex == index
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items[index],
                        fontSize = if (isSelected) 19.sp else 14.sp,
                        fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium,
                        color = if (isSelected) selectedNumberColor else textMuted.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
