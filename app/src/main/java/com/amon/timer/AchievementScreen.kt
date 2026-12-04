package com.amon.timer

import android.content.Context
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class AchievementCategory(val label: String) {
    ALL("All"),
    STREAKS("Streaks"),
    FOCUS_TIME("Focus time"),
    MILESTONES("Milestones"),
    MASTERY("Mastery")
}

private data class BadgeData(
    val id: String,
    val title: String,
    val milestone: String,
    val requirement: String,
    val icon: String,
    val category: AchievementCategory,
    val hierarchyGroup: String,
    val hierarchyRank: Int,
    val isUnlocked: Boolean,
    val progressText: String,
    val progressFraction: Float = 0f
)

@Composable
fun AchievementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val isDark = ThemeManager.isDarkTheme.value
    val bgColor = ThemeManager.getBackgroundColor()
    val cardBg = ThemeManager.getCardColor()
    val textMain = ThemeManager.getTextColor()
    val textMuted = ThemeManager.getTextMutedColor()
    val goldColor = ThemeManager.getAccentColor()
    val cardBorder = if (isDark) Color(0x33FFFFFF) else Color(0xFFCBD5E1)

    var selectedCategory by remember { mutableStateOf(AchievementCategory.ALL) }
    var inspectedBadge by remember { mutableStateOf<BadgeData?>(null) }

    val allSessions = remember {
        try { FocusSessionManager.getAllSessions(context) } catch (_: Exception) { emptyList() }
    }

    val totalFocusMinutes = remember(allSessions) { allSessions.sumOf { it.durationMinutes } }
    val totalFocusHours = totalFocusMinutes / 60
    val totalCompletedSessions = allSessions.size
    val streakDays = remember(allSessions) { calculateStreakDays(allSessions) }

    val maxSingleSessionMinutes = remember(allSessions) {
        allSessions.maxOfOrNull { it.durationMinutes } ?: 0
    }

    val timeAndSubjectMetrics = remember(allSessions) {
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

        allSessions.forEach { session ->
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
                if (hour in 4..6 && session.durationMinutes >= 60) {
                    earlyBird60 = true
                }
                if (hour >= 22 && session.durationMinutes >= 60) {
                    midnight60 = true
                }
                if ((hour >= 23 || hour in 0..2) && session.durationMinutes >= 45) {
                    nightOwl45 = true
                }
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
        val maxSubjectsInSingleDay = subjectsByDay.values.maxOfOrNull { it.size } ?: 0
        val maxSubjects10hInMonth = subjectMinutesByMonth.values.maxOfOrNull { monthMap ->
            monthMap.values.count { it >= 600 }
        } ?: 0

        object {
            val earlyBird = earlyBird60
            val midnight = midnight60
            val nightOwl = nightOwl45
            val distinctSubjectsCount = allDistinctSubjects.size
            val polymathDays = maxSubjectsInSingleDay
            val daVinciSubjects = maxSubjects10hInMonth
            val goalCrushDays = goalHitDaysCount
        }
    }

    val badgesList = remember(
        allSessions,
        totalFocusHours,
        totalCompletedSessions,
        streakDays,
        maxSingleSessionMinutes,
        timeAndSubjectMetrics
    ) {
        listOf(
            // ================= STREAKS =================
            BadgeData(
                id = "b_first_step",
                title = "First Step",
                milestone = "First Focus Session",
                requirement = "Successfully complete your first 25-minute focus session.",
                icon = "🎯",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_sessions",
                hierarchyRank = 1,
                isUnlocked = allSessions.any { it.durationMinutes >= 25 },
                progressText = "${maxSingleSessionMinutes.coerceAtMost(25)} / 25 min",
                progressFraction = (maxSingleSessionMinutes.toFloat() / 25f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_trio",
                title = "Discipline Trio",
                milestone = "3-Day Focus Streak",
                requirement = "Maintain an active daily focus streak for 3 consecutive days.",
                icon = "🔥",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_days",
                hierarchyRank = 1,
                isUnlocked = streakDays >= 3,
                progressText = "${streakDays.coerceAtMost(3)} / 3 Days",
                progressFraction = (streakDays.toFloat() / 3f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_titan",
                title = "Weekly Titan",
                milestone = "7-Day Focus Streak",
                requirement = "Maintain an unbroken focus streak for 7 consecutive days.",
                icon = "⚡",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_days",
                hierarchyRank = 2,
                isUnlocked = streakDays >= 7,
                progressText = "${streakDays.coerceAtMost(7)} / 7 Days",
                progressFraction = (streakDays.toFloat() / 7f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_iron_will",
                title = "Iron Will",
                milestone = "10 Flawless Sessions",
                requirement = "Complete 10 sessions without giving up.",
                icon = "🧱",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_sessions",
                hierarchyRank = 2,
                isUnlocked = totalCompletedSessions >= 10,
                progressText = "${totalCompletedSessions.coerceAtMost(10)} / 10 Sessions",
                progressFraction = (totalCompletedSessions.toFloat() / 10f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_unbreakable_14",
                title = "Unbreakable 14",
                milestone = "14-Day Focus Streak",
                requirement = "Keep your daily focus streak alive for 14 straight days.",
                icon = "🏅",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_days",
                hierarchyRank = 3,
                isUnlocked = streakDays >= 14,
                progressText = "${streakDays.coerceAtMost(14)} / 14 Days",
                progressFraction = (streakDays.toFloat() / 14f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_zero_giveup_20",
                title = "Zero-Give-Up Run",
                milestone = "20 Completed Sessions",
                requirement = "Complete 20 focus sessions with steady consistency.",
                icon = "🚀",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_sessions",
                hierarchyRank = 3,
                isUnlocked = totalCompletedSessions >= 20,
                progressText = "${totalCompletedSessions.coerceAtMost(20)} / 20 Sessions",
                progressFraction = (totalCompletedSessions.toFloat() / 20f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_iron_habit",
                title = "Iron Habit",
                milestone = "30-Day Focus Streak",
                requirement = "Achieve an unbroken 30-day focus streak.",
                icon = "🛡️",
                category = AchievementCategory.STREAKS,
                hierarchyGroup = "streak_days",
                hierarchyRank = 4,
                isUnlocked = streakDays >= 30,
                progressText = "${streakDays.coerceAtMost(30)} / 30 Days",
                progressFraction = (streakDays.toFloat() / 30f).coerceIn(0f, 1f)
            ),

            // ================= FOCUS TIME =================
            BadgeData(
                id = "b_hour",
                title = "Hour of Power",
                milestone = "60-Min Continuous Focus",
                requirement = "Complete a continuous 60-minute focus session in a single sitting.",
                icon = "⏱️",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "sitting_duration",
                hierarchyRank = 1,
                isUnlocked = maxSingleSessionMinutes >= 60,
                progressText = "${maxSingleSessionMinutes.coerceAtMost(60)} / 60 min",
                progressFraction = (maxSingleSessionMinutes.toFloat() / 60f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_deep_sprint_90",
                title = "Deep Sprint",
                milestone = "90-Min Deep Sitting",
                requirement = "Stay locked in for 90 minutes in a single focus session.",
                icon = "🎯",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "sitting_duration",
                hierarchyRank = 2,
                isUnlocked = maxSingleSessionMinutes >= 90,
                progressText = "${maxSingleSessionMinutes.coerceAtMost(90)} / 90 min",
                progressFraction = (maxSingleSessionMinutes.toFloat() / 90f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_monk",
                title = "Monk Mode",
                milestone = "120-Min Deep Work",
                requirement = "Complete an uninterrupted 120-minute (2 hours) deep work session in a single sitting.",
                icon = "🧘‍♂️",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "sitting_duration",
                hierarchyRank = 3,
                isUnlocked = maxSingleSessionMinutes >= 120,
                progressText = "${maxSingleSessionMinutes.coerceAtMost(120)} / 120 min",
                progressFraction = (maxSingleSessionMinutes.toFloat() / 120f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_early",
                title = "Early Bird Titan",
                milestone = "Dawn Focus Mastery",
                requirement = "Complete a full 60-minute focus session between 4:00 AM and 7:00 AM.",
                icon = "🌅",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "early_bird",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.earlyBird,
                progressText = if (timeAndSubjectMetrics.earlyBird) "Unlocked" else "4 AM - 7 AM (60m)",
                progressFraction = if (timeAndSubjectMetrics.earlyBird) 1f else 0f
            ),
            BadgeData(
                id = "b_night",
                title = "Midnight Marauder",
                milestone = "Night Focus Mastery",
                requirement = "Complete a focus session of 60 minutes or more after 10:00 PM.",
                icon = "🌙",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "midnight_marauder",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.midnight,
                progressText = if (timeAndSubjectMetrics.midnight) "Unlocked" else "After 10 PM (60m)",
                progressFraction = if (timeAndSubjectMetrics.midnight) 1f else 0f
            ),
            BadgeData(
                id = "b_night_owl",
                title = "Night Owl",
                milestone = "Late Night 45m Session",
                requirement = "Complete a 45-minute focus session between 11:00 PM and 3:00 AM.",
                icon = "🦉",
                category = AchievementCategory.FOCUS_TIME,
                hierarchyGroup = "night_owl",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.nightOwl,
                progressText = if (timeAndSubjectMetrics.nightOwl) "Unlocked" else "11 PM - 3 AM (45m)",
                progressFraction = if (timeAndSubjectMetrics.nightOwl) 1f else 0f
            ),

            // ================= MILESTONES =================
            BadgeData("b_10h", "Bronze Scholar", "10 Total Focus Hours", "Accumulate 10 total hours of dedicated focus.", "🥉", AchievementCategory.MILESTONES, "total_hours", 1, totalFocusHours >= 10, "$totalFocusHours / 10h", (totalFocusHours.toFloat() / 10f).coerceIn(0f, 1f)),
            BadgeData("b_50h", "Silver Master", "50 Total Focus Hours", "Accumulate 50 total hours of dedicated focus.", "🥈", AchievementCategory.MILESTONES, "total_hours", 2, totalFocusHours >= 50, "$totalFocusHours / 50h", (totalFocusHours.toFloat() / 50f).coerceIn(0f, 1f)),
            BadgeData("b_100h", "Century King", "100 Total Focus Hours", "Complete 100 total hours of deep focus.", "👑", AchievementCategory.MILESTONES, "total_hours", 3, totalFocusHours >= 100, "$totalFocusHours / 100h", (totalFocusHours.toFloat() / 100f).coerceIn(0f, 1f)),
            BadgeData("b_250h", "Elite Focus", "250 Total Focus Hours", "Reach 250 total hours of dedicated focus.", "🎖️", AchievementCategory.MILESTONES, "total_hours", 4, totalFocusHours >= 250, "$totalFocusHours / 250h", (totalFocusHours.toFloat() / 250f).coerceIn(0f, 1f)),
            BadgeData("b_350h", "Vanguard Knight", "350 Total Focus Hours", "Reach 350 total hours of dedicated focus.", "⚔️", AchievementCategory.MILESTONES, "total_hours", 5, totalFocusHours >= 350, "$totalFocusHours / 350h", (totalFocusHours.toFloat() / 350f).coerceIn(0f, 1f)),
            BadgeData("b_500h", "Platinum Master", "500 Total Focus Hours", "Achieve 500 total hours of deep work.", "💎", AchievementCategory.MILESTONES, "total_hours", 6, totalFocusHours >= 500, "$totalFocusHours / 500h", (totalFocusHours.toFloat() / 500f).coerceIn(0f, 1f)),
            BadgeData("b_750h", "Ace of Amon", "750 Total Focus Hours", "Achieve 750 total hours of focus (Top 1% Club).", "♠️", AchievementCategory.MILESTONES, "total_hours", 7, totalFocusHours >= 750, "$totalFocusHours / 750h", (totalFocusHours.toFloat() / 750f).coerceIn(0f, 1f)),
            BadgeData("b_800h", "Crown Sovereign", "800 Total Focus Hours", "Reach 800 total hours of focused discipline.", "⚜️", AchievementCategory.MILESTONES, "total_hours", 8, totalFocusHours >= 800, "$totalFocusHours / 800h", (totalFocusHours.toFloat() / 800f).coerceIn(0f, 1f)),
            BadgeData("b_1000h", "Emperor of Amon", "1,000 Total Focus Hours", "Cross 1000 total hours of focus (Supreme Sovereign).", "🏛️", AchievementCategory.MILESTONES, "total_hours", 9, totalFocusHours >= 1000, "$totalFocusHours / 1000h", (totalFocusHours.toFloat() / 1000f).coerceIn(0f, 1f)),
            BadgeData("b_1950h", "Grandmaster of Eternity", "1,950 Total Focus Hours", "Complete 1950 total hours of focus (Legendary Focus Master).", "🌌", AchievementCategory.MILESTONES, "total_hours", 10, totalFocusHours >= 1950, "$totalFocusHours / 1950h", (totalFocusHours.toFloat() / 1950f).coerceIn(0f, 1f)),

            // ================= MASTERY =================
            BadgeData(
                id = "b_subject_explorer",
                title = "Subject Explorer",
                milestone = "5 Distinct Subjects",
                requirement = "Study across at least 5 different subjects.",
                icon = "🧭",
                category = AchievementCategory.MASTERY,
                hierarchyGroup = "subject_breadth",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.distinctSubjectsCount >= 5,
                progressText = "${timeAndSubjectMetrics.distinctSubjectsCount.coerceAtMost(5)} / 5 Subjects",
                progressFraction = (timeAndSubjectMetrics.distinctSubjectsCount.toFloat() / 5f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_polymath",
                title = "Polymath",
                milestone = "3 Subjects in One Day",
                requirement = "Complete focus sessions across 3 different subjects within a single day.",
                icon = "📚",
                category = AchievementCategory.MASTERY,
                hierarchyGroup = "polymath_day",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.polymathDays >= 3,
                progressText = "${timeAndSubjectMetrics.polymathDays.coerceAtMost(3)} / 3 Subjects",
                progressFraction = (timeAndSubjectMetrics.polymathDays.toFloat() / 3f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_goal_crusher",
                title = "Daily Goal Crusher",
                milestone = "5 Days Daily Goal",
                requirement = "Hit your daily focus goal on 5 separate days.",
                icon = "🎯",
                category = AchievementCategory.MASTERY,
                hierarchyGroup = "goal_crusher",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.goalCrushDays >= 5,
                progressText = "${timeAndSubjectMetrics.goalCrushDays.coerceAtMost(5)} / 5 Days",
                progressFraction = (timeAndSubjectMetrics.goalCrushDays.toFloat() / 5f).coerceIn(0f, 1f)
            ),
            BadgeData(
                id = "b_davinci",
                title = "The Da Vinci Mind",
                milestone = "Renaissance Genius",
                requirement = "Log 10+ focus hours each across 8 or more distinct subjects within a single month.",
                icon = "🎨",
                category = AchievementCategory.MASTERY,
                hierarchyGroup = "da_vinci_mind",
                hierarchyRank = 1,
                isUnlocked = timeAndSubjectMetrics.daVinciSubjects >= 8,
                progressText = "${timeAndSubjectMetrics.daVinciSubjects.coerceAtMost(8)} / 8 Subjects",
                progressFraction = (timeAndSubjectMetrics.daVinciSubjects.toFloat() / 8f).coerceIn(0f, 1f)
            )
        )
    }

    val totalBadgesCount = badgesList.size
    val unlockedBadgesCount = badgesList.count { it.isUnlocked }

    val filteredBadges = remember(badgesList, selectedCategory) {
        if (selectedCategory == AchievementCategory.ALL) {
            badgesList
        } else {
            badgesList.filter { it.category == selectedCategory }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ----------------- 1. TOP BAR -----------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF1E1E24) else Color(0xFFF1F5F9))
                    .border(1.2.dp, goldColor.copy(alpha = 0.75f), CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                BackArrowIcon(tint = goldColor)
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column {
                Text(
                    text = "ACHIEVEMENTS",
                    color = textMain,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Focus Milestones & Sovereign Badges",
                    color = textMuted,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // ----------------- 2. HALL OF FAME BANNER -----------------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HALL OF FAME 🏆",
                        color = goldColor,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Complete deep focus milestones to unlock exclusive sovereign badges.",
                        color = textMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(goldColor.copy(alpha = 0.15f))
                        .border(1.2.dp, goldColor, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$unlockedBadgesCount / $totalBadgesCount",
                        color = goldColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ----------------- 3. CATEGORY FILTER TABS -----------------
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(AchievementCategory.entries, key = { it.name }) { cat ->
                val isSelected = selectedCategory == cat
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isSelected) goldColor
                            else if (isDark) Color(0xFF1E1E26) else Color(0xFFF1F5F9)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isSelected) goldColor else cardBorder,
                            shape = RoundedCornerShape(50)
                        )
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = cat.label,
                        color = if (isSelected) Color.Black else textMain,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ----------------- 4. BADGES LIST -----------------
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            filteredBadges.forEach { badge ->
                if (badge.isUnlocked) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.5.dp, goldColor.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                            .clickable { inspectedBadge = badge }
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(goldColor.copy(alpha = 0.15f))
                                        .border(1.2.dp, goldColor, CircleShape)
                                ) {
                                    Text(
                                        text = badge.icon,
                                        fontSize = 20.sp
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column {
                                    Text(
                                        text = badge.title,
                                        color = textMain,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = badge.requirement,
                                        color = textMuted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(goldColor.copy(alpha = 0.18f))
                                    .border(1.dp, goldColor, RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "UNLOCKED 🏆",
                                    color = goldColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isDark) Color(0x14FFFFFF) else Color(0x06000000))
                            .border(1.dp, cardBorder.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .clickable { inspectedBadge = badge }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = badge.title,
                                    color = textMuted,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Text(
                                    text = badge.progressText,
                                    color = textMuted.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            Text(
                                text = badge.requirement,
                                color = textMuted.copy(alpha = 0.7f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            LinearProgressIndicator(
                                progress = { badge.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = goldColor.copy(alpha = 0.75f),
                                trackColor = if (isDark) Color(0x22FFFFFF) else Color(0x18000000)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    inspectedBadge?.let { active ->
        Dialog(onDismissRequest = { inspectedBadge = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (isDark) Color(0xFF171722) else Color.White)
                    .border(1.4.dp, goldColor, RoundedCornerShape(24.dp))
                    .padding(20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = active.icon, fontSize = 32.sp)
                    Text(
                        text = active.title,
                        color = textMain,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "${active.category.label} • ${active.milestone}",
                        color = goldColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = active.requirement,
                        color = textMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = if (active.isUnlocked) "Status: Unlocked" else "Progress: ${active.progressText}",
                        color = textMain,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { inspectedBadge = null },
                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Text("Close", color = Color.Black, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun BackArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.4.dp.toPx()

        drawLine(
            color = tint,
            start = Offset(w * 0.18f, h * 0.5f),
            end = Offset(w * 0.85f, h * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.18f, h * 0.5f),
            end = Offset(w * 0.52f, h * 0.18f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.18f, h * 0.5f),
            end = Offset(w * 0.52f, h * 0.82f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}
