package com.amon.timer

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.airbnb.lottie.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class ProfileBadgePill(
    val title: String,
    val emoji: String,
    val groupKey: String,
    val rank: Int,
    val isUnlocked: Boolean
)

/**
 * Hierarchy के आधार पर Profile की पट्टी में दिखने वाले असली Badges निकालता है:
 * एक ही hierarchy group में यदि कई badges unlocked हैं, तो सिर्फ़ सबसे ऊँचा rank वाला badge दिखेगा।
 */
private fun computeHierarchyProfileBadges(
    context: Context,
    sessions: List<FocusSession>
): List<ProfileBadgePill> {
    val totalMinutes = sessions.sumOf { it.durationMinutes }
    val totalHours = totalMinutes / 60
    val totalSessions = sessions.size
    val streakDays = calculateStreakDays(sessions)
    val maxSittingMins = sessions.maxOfOrNull { it.durationMinutes } ?: 0

    val dateTimeFormats = listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
    )
    val dayOnlyFormats = listOf(
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    )
    val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val monthKeyFormat = SimpleDateFormat("yyyy-MM", Locale.getDefault())

    var earlyBird60 = false
    var midnight60 = false
    var nightOwl45 = false

    val subjectsByDay = mutableMapOf<String, MutableSet<String>>()
    val minutesByDay = mutableMapOf<String, Int>()
    val subjectMinutesByMonth = mutableMapOf<String, MutableMap<String, Int>>()
    val allDistinctSubjects = mutableSetOf<String>()

    sessions.forEach { session ->
        val cleanSubj = session.subject.trim()
        if (cleanSubj.isNotEmpty() && !cleanSubj.equals("All", ignoreCase = true)) {
            allDistinctSubjects.add(cleanSubj.lowercase(Locale.getDefault()))
        }

        var parsedDt: Date? = null
        for (fmt in dateTimeFormats) {
            try {
                val d = fmt.parse(session.date)
                if (d != null) {
                    parsedDt = d
                    break
                }
            } catch (_: Exception) {}
        }

        if (parsedDt != null) {
            val cal = Calendar.getInstance().apply { time = parsedDt }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour in 4..6 && session.durationMinutes >= 60) earlyBird60 = true
            if (hour >= 22 && session.durationMinutes >= 60) midnight60 = true
            if ((hour >= 23 || hour in 0..2) && session.durationMinutes >= 45) nightOwl45 = true
        }

        var parsedDay: Date? = parsedDt
        if (parsedDay == null) {
            for (fmt in dayOnlyFormats) {
                try {
                    val d = fmt.parse(session.date)
                    if (d != null) {
                        parsedDay = d
                        break
                    }
                } catch (_: Exception) {}
            }
        }

        if (parsedDay != null) {
            val dKey = dayKeyFormat.format(parsedDay)
            val mKey = monthKeyFormat.format(parsedDay)
            minutesByDay[dKey] = (minutesByDay[dKey] ?: 0) + session.durationMinutes

            if (cleanSubj.isNotEmpty() && !cleanSubj.equals("All", ignoreCase = true)) {
                val subjKey = cleanSubj.lowercase(Locale.getDefault())
                subjectsByDay.getOrPut(dKey) { mutableSetOf() }.add(subjKey)
                val monthMap = subjectMinutesByMonth.getOrPut(mKey) { mutableMapOf() }
                monthMap[subjKey] = (monthMap[subjKey] ?: 0) + session.durationMinutes
            }
        }
    }

    val dailyGoalMins = try {
        val savedHours = context.getSharedPreferences("amon_stats_goals", Context.MODE_PRIVATE)
            .getFloat("daily_goal_hours", 0f)
        if (savedHours > 0f) (savedHours * 60).toInt() else 30
    } catch (_: Exception) {
        30
    }

    val goalHitDaysCount = minutesByDay.values.count { it >= dailyGoalMins }
    val maxSubjectsInDay = subjectsByDay.values.maxOfOrNull { it.size } ?: 0
    val maxSubjects10hMonth = subjectMinutesByMonth.values.maxOfOrNull { monthMap ->
        monthMap.values.count { it >= 600 }
    } ?: 0

    val allCandidates = listOf(
        // Streak days hierarchy
        ProfileBadgePill("3-Day Streak", "🔥", "streak_days", 1, streakDays >= 3),
        ProfileBadgePill("7-Day Streak", "⚡", "streak_days", 2, streakDays >= 7),
        ProfileBadgePill("14-Day Streak", "🏅", "streak_days", 3, streakDays >= 14),
        ProfileBadgePill("30-Day Streak", "🛡️", "streak_days", 4, streakDays >= 30),

        // Session count hierarchy
        ProfileBadgePill("First Focus", "🎯", "session_count", 1, maxSittingMins >= 25),
        ProfileBadgePill("Iron Will", "🧱", "session_count", 2, totalSessions >= 10),
        ProfileBadgePill("20-Session Run", "🚀", "session_count", 3, totalSessions >= 20),

        // Single sitting hierarchy
        ProfileBadgePill("60m Sitting", "⏱️", "sitting", 1, maxSittingMins >= 60),
        ProfileBadgePill("90m Sprint", "🎯", "sitting", 2, maxSittingMins >= 90),
        ProfileBadgePill("Monk Mode", "🧘‍♂️", "sitting", 3, maxSittingMins >= 120),

        // Total hours hierarchy
        ProfileBadgePill("Bronze Scholar", "🥉", "hours", 1, totalHours >= 10),
        ProfileBadgePill("Silver Master", "🥈", "hours", 2, totalHours >= 50),
        ProfileBadgePill("Century King", "👑", "hours", 3, totalHours >= 100),
        ProfileBadgePill("Elite Focus", "🎖️", "hours", 4, totalHours >= 250),
        ProfileBadgePill("Vanguard Knight", "⚔️", "hours", 5, totalHours >= 350),
        ProfileBadgePill("Platinum Master", "💎", "hours", 6, totalHours >= 500),
        ProfileBadgePill("Ace of Amon", "♠️", "hours", 7, totalHours >= 750),
        ProfileBadgePill("Crown Sovereign", "⚜️", "hours", 8, totalHours >= 800),
        ProfileBadgePill("Emperor of Amon", "🏛️", "hours", 9, totalHours >= 1000),
        ProfileBadgePill("Grandmaster", "🌌", "hours", 10, totalHours >= 1950),

        // Special / timing / mastery badges
        ProfileBadgePill("Early Bird Titan", "🌅", "early_bird", 1, earlyBird60),
        ProfileBadgePill("Midnight Marauder", "🌙", "midnight", 1, midnight60),
        ProfileBadgePill("Night Owl", "🦉", "night_owl", 1, nightOwl45),
        ProfileBadgePill("Subject Explorer", "🧭", "subjects_count", 1, allDistinctSubjects.size >= 5),
        ProfileBadgePill("Polymath", "📚", "polymath", 1, maxSubjectsInDay >= 3),
        ProfileBadgePill("Goal Crusher", "🎯", "goal_crusher", 1, goalHitDaysCount >= 5),
        ProfileBadgePill("The Da Vinci Mind", "🎨", "davinci", 1, maxSubjects10hMonth >= 8)
    )

    val unlockedTopByGroup = allCandidates
        .filter { it.isUnlocked }
        .groupBy { it.groupKey }
        .mapNotNull { (_, groupItems) -> groupItems.maxByOrNull { it.rank } }
        .sortedByDescending { it.rank }

    return if (unlockedTopByGroup.isNotEmpty()) {
        unlockedTopByGroup
    } else {
        listOf(
            ProfileBadgePill("Bronze Scholar", "🥉", "hours", 1, false),
            ProfileBadgePill("3-Day Streak", "🔥", "streak_days", 1, false),
            ProfileBadgePill("Monk Mode", "🧘‍♂️", "sitting", 3, false)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen() {
    var showAchievementsScreen by remember { mutableStateOf(false) }
    var showPreferencesScreen by remember { mutableStateOf(false) }

    BackHandler(enabled = showAchievementsScreen) {
        showAchievementsScreen = false
    }
    BackHandler(enabled = showPreferencesScreen) {
        showPreferencesScreen = false
    }

    if (showAchievementsScreen) {
        AchievementScreen(onBack = { showAchievementsScreen = false })
        return
    }

    if (showPreferencesScreen) {
        PreferencesScreen(onBack = { showPreferencesScreen = false })
        return
    }

    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val userManager = remember { UserManager(context) }
    val updateManager = remember { UpdateManager(context) }
    val currentAppVersion = remember { updateManager.currentVersion }

    var currentUserName by remember { mutableStateOf(userManager.getUserName().trim()) }
    val hasCustomName = currentUserName.isNotEmpty()

    var showEditProfileSheet by remember { mutableStateOf(false) }

    val backupFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val (_, message) = BackupManager.importBackup(context, uri)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val allSessions = remember {
        try { FocusSessionManager.getAllSessions(context) } catch (_: Exception) { emptyList() }
    }
    val badgePills = remember(allSessions) {
        computeHierarchyProfileBadges(context, allSessions)
    }

    val isDark = ThemeManager.isDarkTheme.value
    val currentAccent = ThemeManager.currentTheme.value
    val currentMode = ThemeManager.appMode.value

    val bgColor = ThemeManager.getBackgroundColor()
    val cardBg = ThemeManager.getCardColor()
    val textMain = ThemeManager.getTextColor()
    val textMuted = ThemeManager.getTextMutedColor()
    val goldColor = ThemeManager.getAccentColor()

    val slimBorderStroke = 0.8.dp
    val cardBorder = if (isDark) Color(0x22FFFFFF) else Color(0xFFCBD5E1)

    var isSyncing by remember { mutableStateOf(false) }
    var showSyncPopup by remember { mutableStateOf(false) }
    var syncPopupTitle by remember { mutableStateOf("Sync Successful!") }
    var syncPopupMessage by remember { mutableStateOf("") }
    var isSyncSuccess by remember { mutableStateOf(true) }

    var activeExpandedCard by remember { mutableStateOf<String?>(null) }

    var hasNewUpdate by remember { mutableStateOf(false) }
    var latestReleaseVersion by remember { mutableStateOf(currentAppVersion) }
    var apkDownloadUrl by remember { mutableStateOf("") }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        try {
            val updateInfo = updateManager.checkLatestUpdate()
            if (updateInfo.hasUpdate) {
                hasNewUpdate = true
                latestReleaseVersion = updateInfo.latestVersion
                apkDownloadUrl = updateInfo.downloadUrl
            }
        } catch (_: Exception) {}
    }

    var isPreparingApkShare by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 2.dp, start = 4.dp, end = 4.dp)
                .clickable { showEditProfileSheet = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val initialLetter = if (hasCustomName) {
                currentUserName.take(2).uppercase()
            } else "AM"

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0x1FFFFFFF) else Color(0x10000000))
                    .border(slimBorderStroke, cardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initialLetter,
                    color = textMain,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (hasCustomName) currentUserName else "Set your name",
                    color = textMain,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedPencilIcon(
                    tint = textMuted.copy(alpha = 0.8f),
                    modifier = Modifier
                        .size(15.dp)
                        .clickable { showEditProfileSheet = true }
                )
            }
        }

        // ================= HIERARCHY ACHIEVEMENTS STRIP =================
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(badgePills, key = { it.title }) { badge ->
                val pillBg = if (badge.isUnlocked) {
                    goldColor.copy(alpha = if (isDark) 0.16f else 0.14f)
                } else {
                    cardBg
                }
                val pillBorder = if (badge.isUnlocked) {
                    goldColor.copy(alpha = 0.75f)
                } else {
                    cardBorder
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(pillBg)
                        .border(slimBorderStroke, pillBorder, RoundedCornerShape(50))
                        .clickable { showAchievementsScreen = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = badge.emoji,
                        fontSize = 13.sp
                    )
                    Text(
                        text = badge.title,
                        color = if (badge.isUnlocked) textMain else textMuted,
                        fontSize = 12.sp,
                        fontWeight = if (badge.isUnlocked) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }

            item(key = "view_all_badges") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(cardBg)
                        .border(slimBorderStroke, goldColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable { showAchievementsScreen = true }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "View All",
                        color = goldColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // ================= SECTION 1: PREFERENCES & CONTROLS =================
        SectionHeader(title = "APPEARANCE & PREFERENCES", color = textMuted)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(slimBorderStroke, cardBorder, RoundedCornerShape(16.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPreferencesScreen = true }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                OutlinedControlsIcon(tint = goldColor)
                Column {
                    Text(
                        text = "Preferences & Controls",
                        color = textMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$currentMode • $currentAccent",
                        color = textMuted,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        // ================= SECTION 2: SUPPORT & ABOUT =================
        SectionHeader(title = "SUPPORT & ABOUT", color = textMuted)

        val isUpdateExpanded = activeExpandedCard == "update"
        val isSupportExpanded = activeExpandedCard == "support"

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(
                    width = slimBorderStroke,
                    color = if (hasNewUpdate) Color(0xFF10B981).copy(alpha = 0.8f) else cardBorder,
                    shape = RoundedCornerShape(16.dp)
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activeExpandedCard = if (isUpdateExpanded) null else "update"
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            OutlinedRocketIcon(tint = if (hasNewUpdate) Color(0xFF10B981) else goldColor)
                            Text(
                                text = "App Updates",
                                color = textMain,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (hasNewUpdate) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                            }
                        }

                        Text(
                            text = if (hasNewUpdate) "Update Available" else "v$currentAppVersion",
                            color = if (hasNewUpdate) Color(0xFF10B981) else textMuted,
                            fontSize = 11.5.sp,
                            fontWeight = if (hasNewUpdate) FontWeight.ExtraBold else FontWeight.Medium
                        )
                    }

                    if (isUpdateExpanded) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(cardBorder.copy(alpha = 0.5f)))
                        Spacer(modifier = Modifier.height(10.dp))

                        if (hasNewUpdate) {
                            Text(
                                text = "New Version $latestReleaseVersion is Ready!",
                                color = Color(0xFF10B981),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Performance polish, clean UI layouts, and system improvements.",
                                color = textMuted,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))

                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isDownloading) Color(0x2210B981) else Color(0xFF10B981))
                                    .border(
                                        width = slimBorderStroke,
                                        color = if (isDownloading) goldColor.copy(alpha = 0.5f) else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable(enabled = !isDownloading) {
                                        coroutineScope.launch {
                                            isDownloading = true
                                            downloadProgress = 0
                                            val downloadedFile = updateManager.downloadUpdateApk(apkDownloadUrl) { progress ->
                                                downloadProgress = progress
                                            }
                                            isDownloading = false
                                            if (downloadedFile != null && downloadedFile.exists()) {
                                                updateManager.installApk(downloadedFile)
                                            } else {
                                                Toast.makeText(context, "Download failed. Please check network.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                            ) {
                                if (isDownloading) {
                                    val progressFraction = (downloadProgress / 100f).coerceIn(0.02f, 1f)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressFraction)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(
                                                        Color(0xFFF59E0B),
                                                        Color(0xFFFDE047),
                                                        Color(0x88FEF08A)
                                                    )
                                                )
                                            )
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Downloading Update... $downloadProgress%",
                                            color = if (downloadProgress > 50) Color.Black else textMain,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Download & Install Update",
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Amon is up to date",
                                        color = Color(0xFF10B981),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Installed Version: v$currentAppVersion • Auto-sync active",
                                        color = textMuted,
                                        fontSize = 10.5.sp
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFF10B981).copy(alpha = 0.15f))
                                        .border(slimBorderStroke, Color(0xFF10B981).copy(alpha = 0.4f), RoundedCornerShape(50))
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "Latest",
                                        color = Color(0xFF10B981),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(0.6.dp)
                        .background(cardBorder.copy(alpha = 0.45f))
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activeExpandedCard = if (isSupportExpanded) null else "support"
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        OutlinedHelpSupportIcon(tint = goldColor)
                        Column {
                            Text(
                                text = "Help & Support",
                                color = textMain,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Report issues, share feedback & ideas",
                                color = textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    if (isSupportExpanded) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(cardBorder.copy(alpha = 0.5f)))
                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF27272F) else Color(0xFFF1F5F9))
                                .border(slimBorderStroke, cardBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    sendSupportEmail(
                                        context = context,
                                        subject = "[Amon Bug Report] v$currentAppVersion",
                                        appVersion = currentAppVersion,
                                        isBug = true
                                    )
                                }
                                .padding(vertical = 10.dp, horizontal = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedBugReportIcon(tint = goldColor)
                                Column {
                                    Text(
                                        text = "Report a Bug",
                                        color = textMain,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Found an issue? Send diagnostics to developer",
                                        color = textMuted,
                                        fontSize = 10.5.sp,
                                        fontStyle = FontStyle.Italic
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF27272F) else Color(0xFFF1F5F9))
                                .border(slimBorderStroke, cardBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    sendSupportEmail(
                                        context = context,
                                        subject = "[Amon Feedback] Suggestion",
                                        appVersion = currentAppVersion,
                                        isBug = false
                                    )
                                }
                                .padding(vertical = 10.dp, horizontal = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedLightbulbIdeaIcon(tint = goldColor)
                                Column {
                                    Text(
                                        text = "Send Feedback & Ideas",
                                        color = textMain,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Have a feature suggestion? We'd love to hear",
                                        color = textMuted,
                                        fontSize = 10.5.sp,
                                        fontStyle = FontStyle.Italic
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(0.6.dp)
                        .background(cardBorder.copy(alpha = 0.45f))
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isPreparingApkShare) {
                            coroutineScope.launch {
                                isPreparingApkShare = true
                                shareApkSafely(context)
                                isPreparingApkShare = false
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        OutlinedPaperAirplaneIcon(tint = goldColor)

                        Column {
                            Text(
                                text = "Share with Friends",
                                color = textMain,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isPreparingApkShare) "Preparing APK..." else "Share the app with your friends",
                                color = textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    if (isPreparingApkShare) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = goldColor, strokeWidth = 2.dp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        val lottieComposition by rememberLottieComposition(
            LottieCompositionSpec.RawRes(R.raw.profile_anim)
        )
        val lottieProgress by animateLottieCompositionAsState(
            composition = lottieComposition,
            iterations = LottieConstants.IterateForever
        )

        Box(
            modifier = Modifier
                .size(130.dp)
                .padding(vertical = 0.dp),
            contentAlignment = Alignment.Center
        ) {
            LottieAnimation(
                composition = lottieComposition,
                progress = { lottieProgress },
                modifier = Modifier
                    .fillMaxSize()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 0.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Made for students, by a student. ",
                color = textMuted.copy(alpha = 0.8f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = "Love",
                tint = goldColor,
                modifier = Modifier.size(13.dp)
            )
        }
    }

    if (showEditProfileSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var tempName by remember { mutableStateOf(currentUserName) }

        ModalBottomSheet(
            onDismissRequest = { showEditProfileSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF16151F) else Color.White,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = textMuted.copy(alpha = 0.4f))
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Edit Study Profile",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = textMain
                    )
                    IconButton(onClick = { showEditProfileSheet = false }) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = textMuted)
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Name",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textMain,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        placeholder = { Text("Enter your name", color = textMuted.copy(alpha = 0.5f), fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (isDark) Color(0xFF1E1E28) else Color(0xFFF8FAFC),
                            unfocusedContainerColor = if (isDark) Color(0xFF1E1E28) else Color(0xFFF8FAFC),
                            focusedBorderColor = if (isDark) Color(0x66FFFFFF) else Color(0xFF64748B),
                            unfocusedBorderColor = cardBorder,
                            focusedTextColor = textMain,
                            unfocusedTextColor = textMain,
                            cursorColor = textMain
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        val trimmedName = tempName.trim()
                        if (trimmedName.isNotBlank()) {
                            userManager.setUserName(trimmedName)
                            userManager.setNickName(trimmedName)
                            currentUserName = trimmedName

                            coroutineScope.launch(Dispatchers.IO) {
                                CloudSyncManager.registerUserOnCloud(
                                    context = context,
                                    userId = userManager.getUserId(),
                                    nickname = trimmedName
                                )
                            }
                            showEditProfileSheet = false
                            Toast.makeText(context, "Profile updated successfully!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Name cannot be empty!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = goldColor, contentColor = Color.Black)
                ) {
                    Text("Save Changes", fontWeight = FontWeight.Black, fontSize = 14.sp)
                }
            }
        }
    }

    if (showSyncPopup) {
        Dialog(onDismissRequest = { showSyncPopup = false }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 26.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (isDark) Color(0xFF1C1C24) else Color.White)
                        .border(slimBorderStroke, cardBorder, RoundedCornerShape(24.dp))
                        .padding(top = 38.dp, bottom = 22.dp, start = 24.dp, end = 24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = syncPopupTitle,
                            color = if (isDark) Color.White else Color(0xFF1E293B),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = syncPopupMessage,
                            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSyncSuccess) Color(0xFF10B981) else Color(0xFFEF4444))
                                .clickable { showSyncPopup = false }
                        ) {
                            Text(
                                text = "Done",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(if (isSyncSuccess) Color(0xFF10B981) else Color(0xFFEF4444))
                        .border(3.dp, if (isDark) Color(0xFF1C1C24) else Color.White, CircleShape)
                ) {
                    Text(
                        text = if (isSyncSuccess) "OK" else "!",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, color: Color) {
    Text(
        text = title,
        color = color.copy(alpha = 0.7f),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

private fun sendSupportEmail(context: Context, subject: String, appVersion: String, isBug: Boolean) {
    try {
        val body = """
Hey Team Amon is here!
App Version: v$appVersion

""".trimIndent()

        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:bksm2025great@gmail.com")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(emailIntent, "Send feedback via..."))
    } catch (_: Exception) {
        Toast.makeText(context, "No email app found on your phone.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun OutlinedControlsIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        drawLine(color = tint, start = Offset(w * 0.15f, h * 0.32f), end = Offset(w * 0.85f, h * 0.32f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.38f, h * 0.32f), style = Stroke(width = stroke))
        drawLine(color = tint, start = Offset(w * 0.15f, h * 0.68f), end = Offset(w * 0.85f, h * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.62f, h * 0.68f), style = Stroke(width = stroke))
    }
}

@Composable
private fun OutlinedBugReportIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        drawRoundRect(color = tint, topLeft = Offset(w * 0.30f, h * 0.28f), size = Size(w * 0.40f, h * 0.52f), cornerRadius = CornerRadius(w * 0.20f, w * 0.20f), style = Stroke(width = stroke))
        drawArc(color = tint, startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = Offset(w * 0.34f, h * 0.12f), size = Size(w * 0.32f, h * 0.24f), style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawLine(color = tint, start = Offset(w * 0.40f, h * 0.14f), end = Offset(w * 0.26f, h * 0.04f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.60f, h * 0.14f), end = Offset(w * 0.74f, h * 0.04f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.30f, h * 0.40f), end = Offset(w * 0.12f, h * 0.34f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.30f, h * 0.54f), end = Offset(w * 0.10f, h * 0.54f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.30f, h * 0.68f), end = Offset(w * 0.14f, h * 0.74f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.70f, h * 0.40f), end = Offset(w * 0.88f, h * 0.34f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.70f, h * 0.54f), end = Offset(w * 0.90f, h * 0.54f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.70f, h * 0.68f), end = Offset(w * 0.86f, h * 0.74f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun OutlinedLightbulbIdeaIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val bulb = Path().apply {
            moveTo(w * 0.32f, h * 0.64f)
            cubicTo(w * 0.12f, h * 0.50f, w * 0.16f, h * 0.16f, w * 0.50f, h * 0.14f)
            cubicTo(w * 0.84f, h * 0.16f, w * 0.88f, h * 0.50f, w * 0.68f, h * 0.64f)
            lineTo(w * 0.62f, h * 0.74f)
            lineTo(w * 0.38f, h * 0.74f)
            close()
        }
        drawPath(bulb, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color = tint, start = Offset(w * 0.38f, h * 0.82f), end = Offset(w * 0.62f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.42f, h * 0.89f), end = Offset(w * 0.58f, h * 0.89f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun OutlinedHelpSupportIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val bubble = Path().apply {
            moveTo(w * 0.20f, h * 0.22f)
            lineTo(w * 0.80f, h * 0.22f)
            cubicTo(w * 0.90f, h * 0.22f, w * 0.90f, h * 0.65f, w * 0.80f, h * 0.65f)
            lineTo(w * 0.45f, h * 0.65f)
            lineTo(w * 0.26f, h * 0.82f)
            lineTo(w * 0.26f, h * 0.65f)
            lineTo(w * 0.20f, h * 0.65f)
            cubicTo(w * 0.10f, h * 0.65f, w * 0.10f, h * 0.22f, w * 0.20f, h * 0.22f)
            close()
        }
        drawPath(bubble, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val dotRadius = w * 0.038f
        drawCircle(color = tint, radius = dotRadius, center = Offset(w * 0.36f, h * 0.435f))
        drawCircle(color = tint, radius = dotRadius, center = Offset(w * 0.50f, h * 0.435f))
        drawCircle(color = tint, radius = dotRadius, center = Offset(w * 0.64f, h * 0.435f))
    }
}

@Composable
private fun OutlinedRocketIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(25.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val flameBrush = Brush.linearGradient(colors = listOf(Color(0xFFFFEB3B), Color(0xFFFF9800), Color(0xFFE53935)), start = Offset(w * 0.40f, h * 0.60f), end = Offset(w * 0.05f, h * 0.95f))
        val flamePath = Path().apply {
            moveTo(w * 0.35f, h * 0.57f)
            cubicTo(w * 0.28f, h * 0.64f, w * 0.20f, h * 0.74f, w * 0.15f, h * 0.84f)
            lineTo(w * 0.24f, h * 0.72f)
            cubicTo(w * 0.18f, h * 0.82f, w * 0.10f, h * 0.92f, w * 0.04f, h * 0.98f)
            lineTo(w * 0.27f, h * 0.78f)
            cubicTo(w * 0.24f, h * 0.88f, w * 0.22f, h * 0.92f, w * 0.20f, h * 0.96f)
            cubicTo(w * 0.30f, h * 0.82f, w * 0.36f, h * 0.74f, w * 0.44f, h * 0.66f)
            close()
        }
        drawPath(path = flamePath, brush = flameBrush)
        val bodyPath = Path().apply {
            moveTo(w * 0.92f, h * 0.08f)
            cubicTo(w * 0.88f, h * 0.28f, w * 0.74f, h * 0.50f, w * 0.52f, h * 0.64f)
            lineTo(w * 0.36f, h * 0.48f)
            cubicTo(w * 0.50f, h * 0.26f, w * 0.72f, h * 0.12f, w * 0.92f, h * 0.08f)
            close()
        }
        drawPath(path = bodyPath, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val leftFin = Path().apply {
            moveTo(w * 0.48f, h * 0.32f)
            cubicTo(w * 0.30f, h * 0.32f, w * 0.18f, h * 0.42f, w * 0.14f, h * 0.56f)
            cubicTo(w * 0.26f, h * 0.54f, w * 0.34f, h * 0.50f, w * 0.38f, h * 0.48f)
        }
        drawPath(path = leftFin, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val rightFin = Path().apply {
            moveTo(w * 0.68f, h * 0.52f)
            cubicTo(w * 0.68f, h * 0.70f, w * 0.58f, h * 0.82f, w * 0.44f, h * 0.86f)
            cubicTo(w * 0.46f, h * 0.74f, w * 0.50f, h * 0.66f, w * 0.52f, h * 0.64f)
        }
        drawPath(path = rightFin, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.66f, h * 0.34f), style = Stroke(width = stroke * 0.9f))
        drawLine(color = tint, start = Offset(w * 0.41f, h * 0.53f), end = Offset(w * 0.47f, h * 0.59f), strokeWidth = stroke * 0.9f, cap = StrokeCap.Round)
    }
}

@Composable
private fun OutlinedPencilIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val body = Path().apply {
            moveTo(w * 0.22f, h * 0.78f)
            lineTo(w * 0.72f, h * 0.28f)
            lineTo(w * 0.86f, h * 0.42f)
            lineTo(w * 0.36f, h * 0.92f)
            lineTo(w * 0.12f, h * 0.98f)
            close()
        }
        drawPath(body, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color = tint, start = Offset(w * 0.26f, h * 0.74f), end = Offset(w * 0.40f, h * 0.88f), strokeWidth = stroke * 0.85f, cap = StrokeCap.Round)
    }
}

@Composable
private fun OutlinedPaperAirplaneIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val planeOutline = Path().apply {
            moveTo(w * 0.15f, h * 0.86f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.15f, h * 0.14f)
            lineTo(w * 0.32f, h * 0.48f)
            close()
        }
        drawPath(path = planeOutline, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color = tint, start = Offset(w * 0.32f, h * 0.48f), end = Offset(w * 0.88f, h * 0.50f), strokeWidth = stroke * 0.85f, cap = StrokeCap.Round)
    }
}

private fun checkInternetConnectionSafely(context: Context): Boolean {
    return try {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }
}

private fun shareApkSafely(context: Context) {
    try {
        val appInfo = context.applicationInfo
        val originalApk = File(appInfo.sourceDir)
        val shareFolder = File(context.cacheDir, "shared_apk").apply { mkdirs() }
        val destApk = File(shareFolder, "Amon_Focus_Timer.apk")
        originalApk.copyTo(destApk, overwrite = true)

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            destApk
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Amon Focus Timer APK")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val chooser = Intent.createChooser(shareIntent, "Share Amon APK via...").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        Toast.makeText(context, "Error preparing APK: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
    }
}
