package com.amon.timer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class MainAchievementNotice(
    val id: String,
    val title: String,
    val icon: String,
    val requirement: String
)

private fun findNextUncelebratedMainAchievement(context: Context): MainAchievementNotice? {
    val sessions = try {
        FocusSessionManager.getAllSessions(context)
    } catch (_: Exception) {
        emptyList()
    }
    if (sessions.isEmpty()) return null

    val prefs = context.getSharedPreferences("amon_achievement_celebrations", Context.MODE_PRIVATE)
    val celebratedIds = try {
        prefs.getStringSet("celebrated_achievement_ids", emptySet()) ?: emptySet()
    } catch (_: Exception) {
        emptySet()
    }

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

    val candidates = listOf(
        MainAchievementNotice("b_first_step", "First Step", "🎯", "Successfully complete your first 25-minute focus session.") to (maxSittingMins >= 25),
        MainAchievementNotice("b_trio", "Discipline Trio", "🔥", "Maintain an active daily focus streak for 3 consecutive days.") to (streakDays >= 3),
        MainAchievementNotice("b_titan", "Weekly Titan", "⚡", "Maintain an unbroken focus streak for 7 consecutive days.") to (streakDays >= 7),
        MainAchievementNotice("b_iron_will", "Iron Will", "🧱", "Complete 10 sessions without giving up.") to (totalSessions >= 10),
        MainAchievementNotice("b_unbreakable_14", "Unbreakable 14", "🏅", "Keep your daily focus streak alive for 14 straight days.") to (streakDays >= 14),
        MainAchievementNotice("b_zero_giveup_20", "Zero-Give-Up Run", "🚀", "Complete 20 focus sessions with steady consistency.") to (totalSessions >= 20),
        MainAchievementNotice("b_iron_habit", "Iron Habit", "🛡️", "Achieve an unbroken 30-day focus streak.") to (streakDays >= 30),

        MainAchievementNotice("b_hour", "Hour of Power", "⏱️", "Complete a continuous 60-minute focus session in a single sitting.") to (maxSittingMins >= 60),
        MainAchievementNotice("b_deep_sprint_90", "Deep Sprint", "🎯", "Stay locked in for 90 minutes in a single focus session.") to (maxSittingMins >= 90),
        MainAchievementNotice("b_monk", "Monk Mode", "🧘‍♂️", "Complete an uninterrupted 120-minute (2 hours) deep work session in a single sitting.") to (maxSittingMins >= 120),
        MainAchievementNotice("b_early", "Early Bird Titan", "🌅", "Complete a full 60-minute focus session between 4:00 AM and 7:00 AM.") to earlyBird60,
        MainAchievementNotice("b_night", "Midnight Marauder", "🌙", "Complete a focus session of 60 minutes or more after 10:00 PM.") to midnight60,
        MainAchievementNotice("b_night_owl", "Night Owl", "🦉", "Complete a 45-minute focus session between 11:00 PM and 3:00 AM.") to nightOwl45,

        MainAchievementNotice("b_10h", "Bronze Scholar", "🥉", "Accumulate 10 total hours of dedicated focus.") to (totalHours >= 10),
        MainAchievementNotice("b_50h", "Silver Master", "🥈", "Accumulate 50 total hours of dedicated focus.") to (totalHours >= 50),
        MainAchievementNotice("b_100h", "Century King", "👑", "Complete 100 total hours of deep focus.") to (totalHours >= 100),
        MainAchievementNotice("b_250h", "Elite Focus", "🎖️", "Reach 250 total hours of dedicated focus.") to (totalHours >= 250),
        MainAchievementNotice("b_350h", "Vanguard Knight", "⚔️", "Reach 350 total hours of dedicated focus.") to (totalHours >= 350),
        MainAchievementNotice("b_500h", "Platinum Master", "💎", "Achieve 500 total hours of deep work.") to (totalHours >= 500),
        MainAchievementNotice("b_750h", "Ace of Amon", "♠️", "Achieve 750 total hours of focus (Top 1% Club).") to (totalHours >= 750),
        MainAchievementNotice("b_800h", "Crown Sovereign", "⚜️", "Reach 800 total hours of focused discipline.") to (totalHours >= 800),
        MainAchievementNotice("b_1000h", "Emperor of Amon", "🏛️", "Cross 1000 total hours of focus (Supreme Sovereign).") to (totalHours >= 1000),
        MainAchievementNotice("b_1950h", "Grandmaster of Eternity", "🌌", "Complete 1950 total hours of focus (Legendary Focus Master).") to (totalHours >= 1950),

        MainAchievementNotice("b_subject_explorer", "Subject Explorer", "🧭", "Study across at least 5 different subjects.") to (allDistinctSubjects.size >= 5),
        MainAchievementNotice("b_polymath", "Polymath", "📚", "Complete focus sessions across 3 different subjects within a single day.") to (maxSubjectsInDay >= 3),
        MainAchievementNotice("b_goal_crusher", "Daily Goal Crusher", "🎯", "Hit your daily focus goal on 5 separate days.") to (goalHitDaysCount >= 5),
        MainAchievementNotice("b_davinci", "The Da Vinci Mind", "🎨", "Log 10+ focus hours each across 8 or more distinct subjects within a single month.") to (maxSubjects10hMonth >= 8)
    )

    return candidates.firstOrNull { (notice, isUnlocked) ->
        isUnlocked && notice.id !in celebratedIds
    }?.first
}

private fun markMainAchievementCelebrated(context: Context, achievementId: String) {
    if (achievementId.isBlank()) return
    val prefs = context.getSharedPreferences("amon_achievement_celebrations", Context.MODE_PRIVATE)
    val updated = try {
        (prefs.getStringSet("celebrated_achievement_ids", emptySet()) ?: emptySet()).toMutableSet()
    } catch (_: Exception) {
        mutableSetOf()
    }
    updated.add(achievementId)
    try {
        prefs.edit().putStringSet("celebrated_achievement_ids", updated).apply()
    } catch (_: Exception) {}
}

private data class StreakColors(
    val sunCore: Color,
    val sunRay: Color,
    val number: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val circleBg: Color,
    val circleBorder: Color,
    val dotDoneBg: Color,
    val dotDoneBorder: Color,
    val dotDoneCheck: Color,
    val emptyBg: Color,
    val emptyBorder: Color,
    val emptyDot: Color
)

private fun buildStreakColors(isDark: Boolean, accent: Color): StreakColors =
    if (isDark) {
        StreakColors(
            sunCore = accent,
            sunRay = Color(0xFFFBBF24),
            number = accent,
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFA0A0AA),
            cardBg = Color(0xFF1B1B1F),
            cardBorder = Color(0xFF2F2F35),
            circleBg = accent.copy(alpha = 0.12f),
            circleBorder = accent.copy(alpha = 0.5f),
            dotDoneBg = accent.copy(alpha = 0.18f),
            dotDoneBorder = accent,
            dotDoneCheck = accent,
            emptyBg = Color(0xFF26262B),
            emptyBorder = Color(0xFF3A3A40),
            emptyDot = Color(0xFF8A8A93)
        )
    } else {
        StreakColors(
            sunCore = accent,
            sunRay = Color(0xFFF59E0B),
            number = accent,
            textPrimary = Color(0xFF1A1A22),
            textSecondary = Color(0xFF64748B),
            cardBg = Color(0xFFFFFFFF),
            cardBorder = Color(0xFFCBD5E1),
            circleBg = accent.copy(alpha = 0.14f),
            circleBorder = accent,
            dotDoneBg = accent.copy(alpha = 0.18f),
            dotDoneBorder = accent,
            dotDoneCheck = accent,
            emptyBg = Color(0xFFF1F5F9),
            emptyBorder = Color(0xFFCBD5E1),
            emptyDot = Color(0xFF94A3B8)
        )
    }

private data class StreakDayItem(val label: String, val done: Boolean)

@Composable
private fun SunIcon(
    iconSize: Dp,
    colors: StreakColors,
    modifier: Modifier = Modifier,
    celebrateKey: Int = 0
) {
    val infinite = rememberInfiniteTransition(label = "sun")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "rotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            tween(1000, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val pop = remember { Animatable(1f) }
    val boost = remember { Animatable(0f) }

    LaunchedEffect(celebrateKey) {
        if (celebrateKey == 0) return@LaunchedEffect
        launch {
            pop.animateTo(1.5f, tween(250))
            pop.animateTo(1f, tween(250))
        }
        launch {
            boost.snapTo(0f)
            boost.animateTo(360f, tween(800, easing = FastOutSlowInEasing))
        }
    }

    Canvas(modifier.size(iconSize)) {
        val u = this.size.minDimension / 24f
        val c = center
        scale(pop.value, c) {
            rotate(rotation + boost.value, c) {
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val d = Offset(cos(a).toFloat(), sin(a).toFloat())
                    drawLine(
                        color = colors.sunRay,
                        start = c + d * (8f * u),
                        end = c + d * (10.5f * u),
                        strokeWidth = 2f * u,
                        cap = StrokeCap.Round
                    )
                }
            }
            drawCircle(colors.sunCore, radius = 5f * u * pulse, center = c)
        }
    }
}

@Composable
private fun SparkBurst(
    trigger: Int,
    color1: Color,
    color2: Color,
    distance: Dp,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(1f) }
    val seeds = remember(trigger) { List(14) { Random.nextFloat() } }

    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(800, easing = LinearOutSlowInEasing))
    }

    Canvas(modifier) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        val distPx = distance.toPx()
        val twoPi = (2.0 * PI).toFloat()
        seeds.forEachIndexed { i, s ->
            val angle = twoPi * i / seeds.size + s * 0.4f
            val r = distPx * (0.6f + s * 0.6f) * p
            val dx = cos(angle.toDouble()).toFloat() * r
            val dy = sin(angle.toDouble()).toFloat() * r
            val pos = center + Offset(dx, dy)
            val radPx = (1.5f + s * 1.5f).dp.toPx() * (1f - 0.6f * p)
            drawCircle(
                color = if (i % 2 == 0) color1 else color2,
                radius = radPx,
                center = pos,
                alpha = 1f - p
            )
        }
    }
}

@Composable
private fun OdometerNumber(
    value: Int,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Bold
) {
    val digits = value.coerceAtLeast(0).toString()
    val initialCount = remember { digits.length }

    Row(modifier.animateContentSize(animationSpec = tween(400))) {
        digits.forEachIndexed { index, ch ->
            val place = digits.length - 1 - index
            key(place) {
                val visibleState = remember {
                    MutableTransitionState(place < initialCount).apply { targetState = true }
                }
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = fadeIn(tween(400, delayMillis = 200)) +
                        expandHorizontally(tween(400, delayMillis = 200)) +
                        scaleIn(tween(400, delayMillis = 200), initialScale = 0.4f),
                    exit = ExitTransition.None
                ) {
                    DigitRoll(ch, color, fontSize, fontWeight, place * 70)
                }
            }
        }
    }
}

@Composable
private fun DigitRoll(
    ch: Char,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    delayMs: Int
) {
    AnimatedContent(
        targetState = ch,
        modifier = Modifier.clipToBounds(),
        transitionSpec = {
            (slideInVertically(tween(500, delayMillis = delayMs)) { it } +
                fadeIn(tween(500, delayMillis = delayMs))) togetherWith
                (slideOutVertically(tween(500, delayMillis = delayMs)) { -it } +
                    fadeOut(tween(500, delayMillis = delayMs)))
        },
        label = "digit"
    ) { c ->
        Text(text = c.toString(), color = color, fontSize = fontSize, fontWeight = fontWeight)
    }
}

@Composable
private fun StreakPill(
    streak: Int,
    colors: StreakColors,
    modifier: Modifier = Modifier,
    celebrateKey: Int = 0,
    onClick: () -> Unit
) {
    val glow = remember { Animatable(0f) }
    val shape = RoundedCornerShape(24.dp)

    LaunchedEffect(celebrateKey) {
        if (celebrateKey == 0) return@LaunchedEffect
        glow.snapTo(0f)
        glow.animateTo(1f, tween(450))
        glow.animateTo(0f, tween(550))
    }

    Row(
        modifier = modifier
            .drawBehind {
                if (glow.value > 0f) {
                    for (i in 1..3) {
                        val e = i * 4.dp.toPx()
                        drawRoundRect(
                            color = colors.sunCore.copy(alpha = 0.18f * glow.value / i),
                            topLeft = Offset(-e, -e),
                            size = Size(size.width + 2 * e, size.height + 2 * e),
                            cornerRadius = CornerRadius(size.height / 2f + e)
                        )
                    }
                }
            }
            .animateContentSize()
            .clip(shape)
            .background(colors.cardBg, shape)
            .border(1.dp, colors.cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SunIcon(iconSize = 22.dp, colors = colors, celebrateKey = celebrateKey)
        Spacer(Modifier.width(6.dp))
        OdometerNumber(value = streak, color = colors.number, fontSize = 15.sp)
        Spacer(Modifier.width(4.dp))
        Text(
            text = "D",
            color = colors.number,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun StreakSheetContent(
    streak: Int,
    days: List<StreakDayItem>,
    todayMinutes: Int,
    totalMinutes: Int,
    colors: StreakColors,
    accent: Color,
    onKeepGoing: () -> Unit,
    modifier: Modifier = Modifier,
    dailyGoalMinutes: Int = 30,
    justExtended: Boolean = false,
    addedMinutes: Int = 0
) {
    val minutesBefore = (todayMinutes - addedMinutes).coerceAtLeast(0)
    val totalBefore = (totalMinutes - addedMinutes).coerceAtLeast(0)
    val remaining =
        (dailyGoalMinutes - if (justExtended) minutesBefore else todayMinutes).coerceAtLeast(0)

    var shownStreak by remember { mutableStateOf(if (justExtended) (streak - 1).coerceAtLeast(0) else streak) }
    val shownToday = remember { Animatable((if (justExtended) minutesBefore else todayMinutes).toFloat()) }
    val shownTotal = remember { Animatable((if (justExtended) totalBefore else totalMinutes).toFloat()) }
    var saved by remember { mutableStateOf(!justExtended && todayMinutes >= dailyGoalMinutes) }
    var todayDone by remember { mutableStateOf(!justExtended && days.lastOrNull()?.done == true) }
    var sunKey by remember { mutableStateOf(0) }
    var dotKey by remember { mutableStateOf(0) }

    LaunchedEffect(justExtended) {
        if (!justExtended) return@LaunchedEffect
        delay(500)
        sunKey++
        launch { shownToday.animateTo(todayMinutes.toFloat(), tween(900, easing = FastOutSlowInEasing)) }
        launch { shownTotal.animateTo(totalMinutes.toFloat(), tween(900, easing = FastOutSlowInEasing)) }
        delay(300)
        saved = true
        delay(200)
        shownStreak = streak
        delay(500)
        todayDone = true
        dotKey++
    }

    val cardShape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(108.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .background(colors.circleBg)
                    .border(2.dp, colors.circleBorder, CircleShape)
            )
            SunIcon(iconSize = 64.dp, colors = colors, celebrateKey = sunKey)
            SparkBurst(
                trigger = sunKey,
                color1 = colors.sunCore,
                color2 = colors.sunRay,
                distance = 70.dp,
                modifier = Modifier.matchParentSize()
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OdometerNumber(value = shownStreak, color = colors.number, fontSize = 30.sp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (shownStreak == 1) "Day Streak" else "Days Streak",
                color = colors.number,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(6.dp))

        Crossfade(targetState = saved, animationSpec = tween(300), label = "sub") { isSaved ->
            Text(
                text = if (isSaved) "Streak saved! See you tomorrow."
                else "Focus $remaining more mins today to extend your streak!",
                color = colors.textSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(14.dp))

        Column(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.cardBg)
                .border(1.5.dp, colors.cardBorder, cardShape)
                .padding(14.dp)
        ) {
            Text(
                text = "LAST 7 DAYS (${dailyGoalMinutes}m+ / day)",
                color = colors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                days.forEachIndexed { i, d ->
                    val isToday = i == days.lastIndex
                    DayDot(
                        label = d.label,
                        done = if (isToday) todayDone else d.done,
                        colors = colors,
                        burstKey = if (isToday) dotKey else 0
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                label = "Today's Focus",
                value = formatStreakMinutes(shownToday.value.roundToInt()),
                valueColor = accent,
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Total Focused",
                value = formatStreakMinutes(shownTotal.value.roundToInt()),
                valueColor = colors.textPrimary,
                colors = colors,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))

        Button(
            onClick = onKeepGoing,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color(0xFF131316)
            )
        ) {
            Text("Keep Going!", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RowScope.StatCard(
    label: String,
    value: String,
    valueColor: Color,
    colors: StreakColors,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(colors.cardBg)
            .border(1.5.dp, colors.cardBorder, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, color = colors.textSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DayDot(label: String, done: Boolean, colors: StreakColors, burstKey: Int) {
    val pop = remember { Animatable(1f) }

    LaunchedEffect(burstKey) {
        if (burstKey == 0) return@LaunchedEffect
        pop.animateTo(1.4f, tween(200))
        pop.animateTo(1f, tween(300))
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                    }
                    .clip(CircleShape)
                    .background(if (done) colors.dotDoneBg else colors.emptyBg)
                    .border(2.dp, if (done) colors.dotDoneBorder else colors.emptyBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    CheckMark(colors.dotDoneCheck)
                } else {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(colors.emptyDot))
                }
            }
            SparkBurst(
                trigger = burstKey,
                color1 = colors.sunCore,
                color2 = colors.sunRay,
                distance = 34.dp,
                modifier = Modifier.matchParentSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (done) colors.textPrimary else colors.emptyDot,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CheckMark(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        val path = Path().apply {
            moveTo(5f * u, 12.5f * u)
            lineTo(9.5f * u, 17f * u)
            lineTo(19f * u, 7.5f * u)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 3f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun formatStreakMinutes(m: Int): String {
    val h = m / 60
    val r = m % 60
    return if (h > 0) "${h}h ${r}m" else "${r}m"
}

@Composable
private fun TodayFocusAnimatedBar(
    doneMinutes: Int,
    goalMinutes: Int,
    accent: Color,
    textColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    justAddedMinutes: Int? = null,
    onAnimationEnd: () -> Unit = {}
) {
    val goal = goalMinutes.coerceAtLeast(1)
    val density = LocalDensity.current

    val shown = remember { Animatable(doneMinutes.toFloat()) }
    val chipProgress = remember { Animatable(0f) }
    val ringProgress = remember { Animatable(0f) }
    val shimmer = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val pctScale = remember { Animatable(1f) }

    var chipVisible by remember { mutableStateOf(false) }
    var ringVisible by remember { mutableStateOf(false) }
    var shimmerOn by remember { mutableStateOf(false) }
    var chipLabel by remember { mutableStateOf("") }
    var targetFraction by remember { mutableStateOf(0f) }
    var trackWidth by remember { mutableStateOf(0) }

    LaunchedEffect(justAddedMinutes) {
        val added = justAddedMinutes
        if (added == null || added <= 0) {
            shown.snapTo(doneMinutes.toFloat())
            return@LaunchedEffect
        }

        val from = (doneMinutes - added).coerceAtLeast(0)
        val to = doneMinutes.toFloat()
        shown.snapTo(from.toFloat())
        while (trackWidth == 0) delay(16)

        targetFraction = (to / goal).coerceIn(0f, 1f)
        chipLabel = "+${added}m"

        chipProgress.snapTo(0f)
        chipVisible = true
        chipProgress.animateTo(
            1f,
            tween(900, easing = CubicBezierEasing(0.5f, 0f, 0.8f, 0.4f))
        )
        chipVisible = false

        ringProgress.snapTo(0f)
        ringVisible = true
        launch {
            ringProgress.animateTo(1f, tween(500))
            ringVisible = false
        }
        delay(180)

        coroutineScope {
            launch {
                shown.animateTo(
                    to,
                    tween(1000, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
            launch {
                shimmerOn = true
                shimmer.snapTo(0f)
                shimmer.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
                shimmerOn = false
            }
            launch {
                glow.snapTo(0f)
                glow.animateTo(1f, tween(600))
                glow.animateTo(0f, tween(600))
            }
            launch {
                flash.snapTo(0f)
                flash.animateTo(1f, tween(500))
                flash.animateTo(0f, tween(500))
            }
            launch {
                delay(900)
                pctScale.animateTo(1.4f, tween(200))
                pctScale.animateTo(1f, tween(250))
            }
        }
        onAnimationEnd()
    }

    LaunchedEffect(doneMinutes, justAddedMinutes) {
        if (justAddedMinutes == null || justAddedMinutes <= 0) {
            shown.snapTo(doneMinutes.toFloat())
        }
    }

    val currentMins = shown.value.roundToInt()
    val fraction = (shown.value / goal).coerceIn(0f, 1f)
    val percent = ((shown.value / goal) * 100f).roundToInt().coerceIn(0, 100)

    val goalFormatted = if (goal >= 60) {
        val h = goal / 60
        val m = goal % 60
        if (m == 0) "${h}h" else "${h}h ${m}m"
    } else {
        "${goal}m"
    }

    val studiedFormatted = if (currentMins >= 60) {
        val h = currentMins / 60
        val m = currentMins % 60
        if (m == 0) "${h}h" else "${h}h ${m}m"
    } else {
        "${currentMins}m"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Today's Focus: $studiedFormatted / $goalFormatted",
                color = textColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "$percent%",
                color = accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.graphicsLayer {
                    scaleX = pctScale.value
                    scaleY = pctScale.value
                    transformOrigin = TransformOrigin.Center
                }
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .onSizeChanged { trackWidth = it.width }
        ) {
            val barHeightPx = density.run { 6.dp.toPx() }
            val boxHeightPx = density.run { 10.dp.toPx() }
            val topOffsetPx = (boxHeightPx - barHeightPx) / 2f
            val maxRingRadiusPx = density.run { 14.dp.toPx() }
            val ringStrokePx = density.run { 2.dp.toPx() }

            Canvas(modifier = Modifier.matchParentSize()) {
                val radiusPx = barHeightPx / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, topOffsetPx),
                    size = Size(size.width, barHeightPx),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )

                val fillRight = (size.width * fraction).coerceIn(0f, size.width)
                if (fillRight > 0f) {
                    val fillPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = topOffsetPx,
                                right = fillRight,
                                bottom = topOffsetPx + barHeightPx,
                                cornerRadius = CornerRadius(radiusPx, radiusPx)
                            )
                        )
                    }
                    clipPath(fillPath) {
                        val baseFill = lerpColor(accent, Color.White, flash.value * 0.45f)
                        drawRect(
                            color = baseFill,
                            topLeft = Offset(0f, topOffsetPx),
                            size = Size(fillRight, barHeightPx)
                        )

                        if (glow.value > 0f) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        accent.copy(alpha = 0.55f * glow.value)
                                    ),
                                    startX = (fillRight - size.width * 0.25f).coerceAtLeast(0f),
                                    endX = fillRight
                                ),
                                topLeft = Offset(0f, topOffsetPx),
                                size = Size(fillRight, barHeightPx)
                            )
                        }

                        if (shimmerOn) {
                            val bandW = size.width * 0.35f
                            val centerX = lerp(-bandW, fillRight + bandW, shimmer.value)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.55f),
                                        Color.Transparent
                                    ),
                                    startX = centerX - bandW / 2f,
                                    endX = centerX + bandW / 2f
                                ),
                                topLeft = Offset(0f, topOffsetPx),
                                size = Size(fillRight, barHeightPx)
                            )
                        }
                    }
                }

                if (ringVisible) {
                    val ringCenter = Offset(
                        x = (size.width * targetFraction).coerceIn(0f, size.width),
                        y = topOffsetPx + barHeightPx / 2f
                    )
                    val r = lerp(2f, maxRingRadiusPx, ringProgress.value)
                    drawCircle(
                        color = accent.copy(alpha = (1f - ringProgress.value).coerceIn(0f, 1f)),
                        radius = r,
                        center = ringCenter,
                        style = Stroke(width = ringStrokePx)
                    )
                }
            }

            if (chipVisible && trackWidth > 0) {
                val p = chipProgress.value
                val startX = trackWidth * 0.5f
                val endX = trackWidth * targetFraction
                val startY = density.run { (-28).dp.toPx() }
                val endY = density.run { (-6).dp.toPx() }
                val chipHalfWidthPx = density.run { 18.dp.toPx() }

                val x = lerp(startX, endX, p)
                val y = lerp(startY, endY, p)
                val scale = lerp(1f, 0.72f, p)
                val alpha = if (p < 0.7f) 1f else (1f - ((p - 0.7f) / 0.3f)).coerceIn(0f, 1f)

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .zIndex(2f)
                        .offset {
                            IntOffset(
                                x = (x - chipHalfWidthPx).roundToInt(),
                                y = y.roundToInt()
                            )
                        }
                        .requiredSize(width = 36.dp, height = 20.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .background(accent, RoundedCornerShape(50))
                ) {
                    Text(
                        text = chipLabel,
                        color = Color.Black,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun VectorGoldTrophy(
    tint: Color,
    modifier: Modifier = Modifier.size(54.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val cupPath = Path().apply {
            moveTo(w * 0.28f, h * 0.20f)
            lineTo(w * 0.72f, h * 0.20f)
            lineTo(w * 0.68f, h * 0.50f)
            cubicTo(w * 0.65f, h * 0.66f, w * 0.35f, h * 0.66f, w * 0.32f, h * 0.50f)
            close()
        }
        drawPath(cupPath, color = tint.copy(alpha = 0.22f))
        drawPath(cupPath, color = tint, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

        val leftHandle = Path().apply {
            moveTo(w * 0.29f, h * 0.26f)
            cubicTo(w * 0.12f, h * 0.26f, w * 0.12f, h * 0.46f, w * 0.31f, h * 0.46f)
        }
        drawPath(leftHandle, color = tint, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))

        val rightHandle = Path().apply {
            moveTo(w * 0.71f, h * 0.26f)
            cubicTo(w * 0.88f, h * 0.26f, w * 0.88f, h * 0.46f, w * 0.69f, h * 0.46f)
        }
        drawPath(rightHandle, color = tint, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))

        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.64f),
            end = Offset(w * 0.50f, h * 0.76f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.30f, h * 0.76f),
            size = Size(w * 0.40f, h * 0.08f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
    }
}

@Composable
fun VectorBrokenArcAlert(
    tint: Color,
    modifier: Modifier = Modifier.size(54.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        drawLine(
            color = tint,
            start = Offset(w * 0.44f, h * 0.10f),
            end = Offset(w * 0.56f, h * 0.10f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.10f),
            end = Offset(w * 0.50f, h * 0.18f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            color = tint,
            start = Offset(w * 0.74f, h * 0.20f),
            end = Offset(w * 0.82f, h * 0.28f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawCircle(
            color = tint.copy(alpha = 0.15f),
            radius = w * 0.34f,
            center = Offset(w * 0.50f, h * 0.56f)
        )
        drawCircle(
            color = tint,
            radius = w * 0.34f,
            center = Offset(w * 0.50f, h * 0.56f),
            style = Stroke(width = 2.2.dp.toPx())
        )

        val arcRect = androidx.compose.ui.geometry.Rect(
            Offset(w * 0.08f, h * 0.14f),
            Size(w * 0.84f, h * 0.84f)
        )
        drawArc(
            color = tint,
            startAngle = 140f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = arcRect.topLeft,
            size = arcRect.size,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )

        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.44f),
            end = Offset(w * 0.50f, h * 0.58f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = tint,
            radius = 1.8.dp.toPx(),
            center = Offset(w * 0.50f, h * 0.67f)
        )
    }
}

@Composable
fun AndroidAutoRotateLineIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val strokeWidth = 1.4.dp.toPx()

        val phoneW = w * 0.32f
        val phoneH = h * 0.50f
        drawRoundRect(
            color = tint,
            topLeft = Offset(center.x - phoneW / 2f, center.y - phoneH / 2f),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
            style = Stroke(width = strokeWidth)
        )

        val arcRadius = w * 0.38f
        drawArc(
            color = tint,
            startAngle = 205f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        val arrowPath1 = Path().apply {
            moveTo(center.x + arcRadius * 0.10f, center.y - arcRadius * 1.02f)
            lineTo(center.x + arcRadius * 0.40f, center.y - arcRadius * 0.90f)
            lineTo(center.x + arcRadius * 0.25f, center.y - arcRadius * 0.62f)
            close()
        }
        drawPath(path = arrowPath1, color = tint)

        drawArc(
            color = tint,
            startAngle = 25f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        val arrowPath2 = Path().apply {
            moveTo(center.x - arcRadius * 0.10f, center.y + arcRadius * 1.02f)
            lineTo(center.x - arcRadius * 0.40f, center.y + arcRadius * 0.90f)
            lineTo(center.x - arcRadius * 0.25f, center.y + arcRadius * 0.62f)
            close()
        }
        drawPath(path = arrowPath2, color = tint)
    }
}

@Composable
private fun AmonSlimPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    goldColor: Color
) {
    val trackColor = if (checked) goldColor else Color(0xFF3F3F46)
    val thumbColor = if (checked) Color.Black else Color(0xFFD1D5DB)

    Box(
        modifier = Modifier
            .width(38.dp)
            .height(20.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .clickable { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    var currentNavIndex by remember { mutableIntStateOf(0) }

    var showStreakBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showBlockSettingsSheet by rememberSaveable { mutableStateOf(false) }

    val isDark = ThemeManager.isDarkTheme.value
    val isRunning = TimerService.isTimerRunning.value
    val isPaused = TimerService.isTimerPaused.value

    var activeMode by rememberSaveable { mutableStateOf(FocusModeType.TIMER) }
    var pomodoroConfig by remember { mutableStateOf(PomodoroConfig()) }

    var selectedSubjectName by rememberSaveable { mutableStateOf("All") }
    var initialTotalSeconds by rememberSaveable { mutableIntStateOf(25 * 60) }

    val isBreakActive = TimerService.isPomoBreakActive.value
    val currentSessionIndex = TimerService.currentPomoRound.intValue

    var isFocusMinimized by rememberSaveable { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }

    var areControlsVisible by remember { mutableStateOf(true) }

    LaunchedEffect(isRunning, areControlsVisible) {
        if (isRunning && areControlsVisible) {
            delay(4000L)
            areControlsVisible = false
        }
    }

    LaunchedEffect(isPaused) {
        if (isPaused) {
            areControlsVisible = true
        }
    }

    LaunchedEffect(isRunning) {
        if (isRunning) {
            isFocusMinimized = false
            areControlsVisible = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                TimerService.syncRemainingTime(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ThemeManager.loadTheme(context)
            TimerService.syncRemainingTime(context)
        } catch (_: Exception) {}
    }

    val isFocusActive = isRunning || isPaused
    val isFullScreenFocus = isFocusActive && !isFocusMinimized
    val activeModeTypeStr = TimerService.activeModeType.value
    val isStopwatchMode = (activeModeTypeStr == "STOPWATCH")
    val stopwatchElapsedMillis = TimerService.stopwatchElapsedMillis.value

    val showCompletionDialog = TimerService.showCompletionDialogTrigger.value
    val showTooShortDialog = TimerService.showSessionTooShortDialogTrigger.value
    var activeAchievementNotice by remember { mutableStateOf<MainAchievementNotice?>(null) }

    LaunchedEffect(isFocusActive, showCompletionDialog, showTooShortDialog, activeAchievementNotice) {
        if (!isFocusActive && !showCompletionDialog && !showTooShortDialog && activeAchievementNotice == null) {
            activeAchievementNotice = findNextUncelebratedMainAchievement(context)
        }
    }

    val updateManager = remember { UpdateManager(context) }
    var hasNewUpdate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val updateInfo = updateManager.checkLatestUpdate()
            if (updateInfo.hasUpdate) {
                hasNewUpdate = true
            }
        } catch (_: Exception) {}
    }

    val onDirectEndSession: () -> Unit = {
        FocusSoundManager.triggerHaptic(context, isCompletion = true)
        FocusSoundManager.playCompletionSound(context)
        val intent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP
        }
        context.startService(intent)
        isFocusMinimized = false
        isLandscape = false
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    DisposableEffect(isFullScreenFocus) {
        val window = activity?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            val bgHex = if (isDark) "#121216" else "#F8FAFC"
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.parseColor(bgHex)))

            if (isFullScreenFocus) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val params = window.attributes
                    params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = params
                }
                window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                window.statusBarColor = AndroidColor.TRANSPARENT
                window.navigationBarColor = AndroidColor.TRANSPARENT

                insetsController.hide(WindowInsetsCompat.Type.systemBars())
                insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                window.statusBarColor = AndroidColor.TRANSPARENT
                window.navigationBarColor = AndroidColor.TRANSPARENT
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                isLandscape = false
            }
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            isLandscape = false
        }
    }

    val bgColor = ThemeManager.getBackgroundColor()
    val cardBg = ThemeManager.getCardColor()
    val textMain = ThemeManager.getTextColor()
    val textMuted = ThemeManager.getTextMutedColor()
    val goldColor = ThemeManager.getAccentColor()
    val amberWarningColor = Color(0xFFF59E0B)
    val glassBorder = if (isDark) Color(0x33FFFFFF) else Color(0xFFCBD5E1)
    val glowBorder = goldColor.copy(alpha = 0.6f)

    BackHandler(enabled = isFullScreenFocus) {
        isFocusMinimized = true
        isLandscape = false
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    BackHandler(enabled = currentNavIndex != 0 && !isFullScreenFocus) {
        currentNavIndex = 0
    }

    val totalSeconds = TimerService.remainingSeconds.intValue
    val hours = totalSeconds / 3600
    val displayMinutes = (totalSeconds % 3600) / 60
    val displaySeconds = totalSeconds % 60
    val timeFormatted = if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, displayMinutes, displaySeconds)
    } else {
        String.format("%02d:%02d", displayMinutes, displaySeconds)
    }

    val swH = (stopwatchElapsedMillis / 3600000).toInt()
    val swM = ((stopwatchElapsedMillis % 3600000) / 60000).toInt()
    val swS = ((stopwatchElapsedMillis % 60000) / 1000).toInt()
    val swMainTime = String.format("%02d:%02d:%02d", swH, swM, swS)

    val liveBarTime = if (isStopwatchMode) swMainTime else "$timeFormatted left"

    val focusScreenContent = @Composable {
        HomeTimerTab(
            context = context,
            goldColor = goldColor,
            glowYellow = glowBorder,
            cardBg = cardBg,
            glassBorder = glassBorder,
            textMuted = textMuted,
            textMain = textMain,
            isDark = isDark,
            isRunning = isRunning,
            isPaused = isPaused,
            isFocusActive = true,
            isSessionActive = true,
            isLandscape = isLandscape,
            activeMode = activeMode,
            onActiveModeChange = { activeMode = it },
            pomodoroConfig = pomodoroConfig,
            onPomodoroConfigChange = { pomodoroConfig = it },
            isBreakActive = isBreakActive,
            currentSessionIndex = currentSessionIndex,
            isStopwatchRunning = isRunning && isStopwatchMode,
            isStopwatchFocusActive = isFocusActive && isStopwatchMode,
            stopwatchElapsedMillis = stopwatchElapsedMillis,
            selectedSubjectName = selectedSubjectName,
            onSelectedSubjectChange = { selectedSubjectName = it },
            initialTotalSeconds = initialTotalSeconds,
            onInitialTotalSecondsChange = { initialTotalSeconds = it },
            areControlsVisible = areControlsVisible || isPaused,
            onNavigateToStats = { showStreakBottomSheet = true },
            onOpenBlockTab = { currentNavIndex = 2 },
            onStartStopwatch = {
                FocusSoundManager.playCompletionSound(context)
                context.startService(Intent(context, TimerService::class.java).apply {
                    action = TimerService.ACTION_START
                    putExtra(TimerService.EXTRA_SECONDS, 0)
                    putExtra(TimerService.EXTRA_SUBJECT, selectedSubjectName)
                    putExtra(TimerService.EXTRA_MODE, "STOPWATCH")
                })
                isFocusMinimized = false
            },
            onPauseStopwatch = {
                context.startService(Intent(context, TimerService::class.java).apply {
                    action = TimerService.ACTION_PAUSE
                })
            },
            onResumeStopwatch = {
                context.startService(Intent(context, TimerService::class.java).apply {
                    action = TimerService.ACTION_RESUME
                })
            },
            onDirectEndSession = onDirectEndSession
        )
    }

    if (isFullScreenFocus) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    areControlsVisible = !areControlsVisible
                }
        ) {
            focusScreenContent()

            val showRotate = isRunning && (areControlsVisible || isPaused)
            AnimatedVisibility(
                visible = showRotate,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 20.dp, end = 16.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF1E1E26) else Color.White)
                        .border(
                            1.dp,
                            if (isLandscape) goldColor else glassBorder,
                            CircleShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (activity != null) {
                                if (isLandscape) {
                                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    isLandscape = false
                                } else {
                                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    isLandscape = true
                                }
                            }
                        }
                ) {
                    AndroidAutoRotateLineIcon(
                        tint = if (isLandscape) goldColor else textMain,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    } else {
        Scaffold(
            containerColor = bgColor,
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth().background(Color.Transparent)) {
                    if (isFocusActive && isFocusMinimized) {
                        MiniFocusBar(
                            subjectName = if (isBreakActive) "Break Time" else selectedSubjectName,
                            timeText = liveBarTime,
                            isRunning = isRunning,
                            isPaused = isPaused,
                            goldColor = if (isBreakActive) Color(0xFF10B981) else goldColor,
                            isDark = isDark,
                            onTogglePlayPause = {
                                FocusSoundManager.triggerHaptic(context, false)
                                val act = if (isPaused) TimerService.ACTION_RESUME else TimerService.ACTION_PAUSE
                                context.startService(Intent(context, TimerService::class.java).apply { action = act })
                            },
                            onExpand = {
                                isFocusMinimized = false
                            }
                        )
                    }

                    AmonCurvedBottomBar(
                        selectedIndex = currentNavIndex,
                        onTabSelected = { newIndex -> currentNavIndex = newIndex },
                        isDark = isDark,
                        goldColor = goldColor,
                        cardBg = bgColor,
                        borderCol = Color.Transparent,
                        hasNewUpdate = hasNewUpdate
                    )
                }
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(paddingValues)
            ) {
                when (currentNavIndex) {
                    0 -> HomeTimerTab(
                        context = context,
                        goldColor = goldColor,
                        glowYellow = glowBorder,
                        cardBg = cardBg,
                        glassBorder = glassBorder,
                        textMuted = textMuted,
                        textMain = textMain,
                        isDark = isDark,
                        isRunning = isRunning,
                        isPaused = isPaused,
                        isFocusActive = false,
                        isSessionActive = isFocusActive,
                        isLandscape = false,
                        activeMode = activeMode,
                        onActiveModeChange = { activeMode = it },
                        pomodoroConfig = pomodoroConfig,
                        onPomodoroConfigChange = { pomodoroConfig = it },
                        isBreakActive = isBreakActive,
                        currentSessionIndex = currentSessionIndex,
                        isStopwatchRunning = isRunning && isStopwatchMode,
                        isStopwatchFocusActive = isFocusActive && isStopwatchMode,
                        stopwatchElapsedMillis = stopwatchElapsedMillis,
                        selectedSubjectName = selectedSubjectName,
                        onSelectedSubjectChange = { selectedSubjectName = it },
                        initialTotalSeconds = initialTotalSeconds,
                        onInitialTotalSecondsChange = { initialTotalSeconds = it },
                        areControlsVisible = true,
                        onNavigateToStats = { showStreakBottomSheet = true },
                        onOpenBlockTab = { currentNavIndex = 2 },
                        onStartStopwatch = {
                            FocusSoundManager.playCompletionSound(context)
                            context.startService(Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_START
                                putExtra(TimerService.EXTRA_SECONDS, 0)
                                putExtra(TimerService.EXTRA_SUBJECT, selectedSubjectName)
                                putExtra(TimerService.EXTRA_MODE, "STOPWATCH")
                            })
                            isFocusMinimized = false
                        },
                        onPauseStopwatch = {
                            context.startService(Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_PAUSE
                            })
                        },
                        onResumeStopwatch = {
                            context.startService(Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_RESUME
                            })
                        },
                        onDirectEndSession = onDirectEndSession
                    )
                    1 -> StatsScreen()
                    2 -> AmonBlockTabSection(
                        isDark = isDark,
                        cardBg = cardBg,
                        glassBorder = glassBorder,
                        textMain = textMain,
                        textMuted = textMuted,
                        goldColor = goldColor,
                        onOpenBlockSettings = { showBlockSettingsSheet = true }
                    )
                    else -> ProfileScreen()
                }
            }
        }
    }

    if (showBlockSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var blockConfig by remember { mutableStateOf(BlockSettingsManager.loadConfig(context)) }

        ModalBottomSheet(
            onDismissRequest = { showBlockSettingsSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF16151F) else Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = textMuted.copy(alpha = 0.4f))
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Block Settings",
                    color = goldColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Block Notifications",
                            color = textMain,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Silence distracting alerts during focus",
                            color = textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    AmonSlimPillSwitch(
                        checked = blockConfig.blockNotificationsDuringFocus,
                        onCheckedChange = { checked ->
                            blockConfig = blockConfig.copy(blockNotificationsDuringFocus = checked)
                            BlockSettingsManager.saveConfig(context, blockConfig)
                        },
                        goldColor = goldColor
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Block Apps During Break",
                            color = textMain,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Keep blocked apps locked during break time",
                            color = textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    AmonSlimPillSwitch(
                        checked = blockConfig.blockAppsDuringBreak,
                        onCheckedChange = { checked ->
                            blockConfig = blockConfig.copy(blockAppsDuringBreak = checked)
                            BlockSettingsManager.saveConfig(context, blockConfig)
                        },
                        goldColor = goldColor
                    )
                }
            }
        }
    }

    if (showStreakBottomSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStreakBottomSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF16151F) else Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = textMuted.copy(alpha = 0.4f))
            }
        ) {
            StreakBottomSheetContent(
                context = context,
                isDark = isDark,
                goldColor = goldColor,
                onDismiss = { showStreakBottomSheet = false }
            )
        }
    }

    // 1. पहले Session Complete Popup (नीचे Today's Focus गेनिंग एनिमेशन के साथ)
    if (showCompletionDialog) {
        LaunchedEffect(Unit) {
            delay(15000L)
            TimerService.showCompletionDialogTrigger.value = false
        }

        val sessionsNow = remember {
            try { FocusSessionManager.getAllSessions(context) } catch (_: Exception) { emptyList() }
        }
        val dialogGoalMins = remember {
            try {
                val savedHours = context.getSharedPreferences("amon_stats_goals", Context.MODE_PRIVATE)
                    .getFloat("daily_goal_hours", 0f)
                if (savedHours > 0f) (savedHours * 60).toInt() else 30
            } catch (_: Exception) {
                30
            }
        }
        val dialogDoneMins = remember(sessionsNow) {
            calculateTodayMinutesFromSessions(sessionsNow)
        }
        val mins = TimerService.lastCompletedMinutes.intValue
        val mode = TimerService.lastCompletedMode.value
        val rounds = TimerService.lastCompletedRounds.intValue

        Dialog(onDismissRequest = { TimerService.showCompletionDialogTrigger.value = false }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isDark) Color(0xFF161622) else Color.White)
                    .border(1.5.dp, goldColor, RoundedCornerShape(26.dp))
                    .padding(22.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = { TimerService.showCompletionDialogTrigger.value = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                        ) {
                            Text("✕", color = textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            VectorGoldTrophy(tint = goldColor)
                        }
                    }

                    Text(
                        text = "Congratulations!",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        color = goldColor
                    )

                    val detailMsg = when (mode) {
                        "POMODORO" -> "You completed $rounds rounds of Pomodoro!\nTotal: $mins minutes focused."
                        "STOPWATCH" -> "You focused for $mins minutes with Stopwatch!"
                        else -> "You completed a $mins minute focus session!"
                    }

                    Text(
                        text = detailMsg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = textMain,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    if (mins > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0x18FFFFFF) else Color(0xFFF8FAFC))
                                .border(1.dp, glassBorder.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            TodayFocusAnimatedBar(
                                doneMinutes = dialogDoneMins,
                                goalMinutes = dialogGoalMins,
                                accent = goldColor,
                                textColor = textMuted,
                                trackColor = if (isDark) Color(0x26FFFFFF) else Color(0xFFE2E8F0),
                                justAddedMinutes = mins
                            )
                        }
                    }

                    Button(
                        onClick = { TimerService.showCompletionDialogTrigger.value = false },
                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Text("Awesome!", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    // 2. या 5 मिनट से कम होने पर Session Too Short Popup
    if (!showCompletionDialog && showTooShortDialog) {
        LaunchedEffect(Unit) {
            delay(15000L)
            TimerService.showSessionTooShortDialogTrigger.value = false
        }

        Dialog(onDismissRequest = { TimerService.showSessionTooShortDialogTrigger.value = false }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isDark) Color(0xFF161622) else Color.White)
                    .border(1.5.dp, amberWarningColor, RoundedCornerShape(26.dp))
                    .padding(22.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = { TimerService.showSessionTooShortDialogTrigger.value = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                        ) {
                            Text("✕", color = textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            VectorBrokenArcAlert(tint = amberWarningColor)
                        }
                    }

                    Text(
                        text = "Session Too Short",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        color = amberWarningColor
                    )

                    Text(
                        text = "Sessions must be at least 5 minutes to be recorded. Keep going next time!",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = textMain,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Button(
                        onClick = { TimerService.showSessionTooShortDialogTrigger.value = false },
                        colors = ButtonDefaults.buttonColors(containerColor = amberWarningColor),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Text("Got it", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    // 3. उसके बाद Achievement Unlocked Celebration Popup
    val notice = activeAchievementNotice
    if (!isFocusActive && !showCompletionDialog && !showTooShortDialog && notice != null) {
        val dismissCelebration: () -> Unit = {
            markMainAchievementCelebrated(context, notice.id)
            activeAchievementNotice = null
        }

        Dialog(onDismissRequest = dismissCelebration) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isDark) Color(0xFF161622) else Color.White)
                    .border(1.5.dp, goldColor, RoundedCornerShape(26.dp))
                    .padding(22.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = dismissCelebration,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                        ) {
                            Text("✕", color = textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = notice.icon, fontSize = 44.sp)
                        }
                    }

                    Text(
                        text = "Achievement Unlocked!",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = goldColor
                    )

                    Text(
                        text = notice.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = textMain,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = notice.requirement,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = textMuted,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )

                    Button(
                        onClick = dismissCelebration,
                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Text("Awesome!", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AmonBlockTabSection(
    isDark: Boolean,
    cardBg: Color,
    glassBorder: Color,
    textMain: Color,
    textMuted: Color,
    goldColor: Color,
    onOpenBlockSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isUsageReady by remember {
        mutableStateOf(BlockAppManager.hasUsageStatsPermission(context))
    }
    var isOverlayReady by remember {
        mutableStateOf(BlockAppManager.hasOverlayPermission(context))
    }
    var isBlockingEnabled by remember {
        mutableStateOf(BlockAppManager.isBlockingEnabled(context))
    }
    var blockedPackages by remember {
        mutableStateOf(BlockAppManager.getBlockedPackages(context))
    }
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledBlockableApp>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        isLoadingApps = true
        val apps = withContext(Dispatchers.IO) {
            BlockAppManager.getLaunchableApps(context)
        }
        installedApps = apps
        blockedPackages = BlockAppManager.getBlockedPackages(context)
        isLoadingApps = false
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isUsageReady = BlockAppManager.hasUsageStatsPermission(context)
                isOverlayReady = BlockAppManager.hasOverlayPermission(context)
                isBlockingEnabled = BlockAppManager.isBlockingEnabled(context)
                blockedPackages = BlockAppManager.getBlockedPackages(context)
                if (isUsageReady && isOverlayReady && isBlockingEnabled &&
                    (TimerService.isTimerRunning.value || TimerService.isTimerPaused.value)
                ) {
                    BlockAppManager.startBlockerService(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionsGranted = isUsageReady && isOverlayReady

    if (!permissionsGranted) {
        AmonBlockPreviewFlow(
            isDark = isDark,
            cardBg = cardBg,
            glassBorder = glassBorder,
            textMain = textMain,
            textMuted = textMuted,
            goldColor = goldColor,
            isUsageReady = isUsageReady,
            isOverlayReady = isOverlayReady,
            onEnableClick = {
                if (!isUsageReady) {
                    BlockAppManager.openUsageAccessSettings(context)
                } else if (!isOverlayReady) {
                    BlockAppManager.openOverlayPermissionSettings(context)
                }
            }
        )
        return
    }

    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    val selectedBlockedApps = remember(filteredApps, blockedPackages) {
        filteredApps
            .filter { blockedPackages.contains(it.packageName) }
            .sortedBy { it.appName.lowercase() }
    }

    val unselectedApps = remember(filteredApps, blockedPackages) {
        filteredApps
            .filter { !blockedPackages.contains(it.packageName) }
            .sortedBy { it.appName.lowercase() }
    }

    val onToggleApp: (String) -> Unit = { pkgName ->
        blockedPackages = BlockAppManager.toggleAppBlocked(context, pkgName)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Block",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) Color.White else Color(0xFF1C1917)
                )
                Text(
                    text = "${blockedPackages.size} apps selected for focus",
                    color = textMuted,
                    fontSize = 11.5.sp
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(cardBg)
                    .border(1.dp, goldColor.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .clickable { onOpenBlockSettings() }
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = goldColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Block Settings",
                        color = goldColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isBlockingEnabled) goldColor.copy(alpha = 0.14f) else cardBg)
                .border(
                    0.8.dp,
                    if (isBlockingEnabled) goldColor.copy(alpha = 0.7f) else glassBorder,
                    RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = goldColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isBlockingEnabled) "App Blocker On • Active" else "App Blocker Off • Paused",
                    color = textMain,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AmonSlimPillSwitch(
                checked = isBlockingEnabled,
                onCheckedChange = { checked ->
                    BlockAppManager.setBlockingEnabled(context, checked)
                    isBlockingEnabled = checked
                    if (checked) {
                        BlockAppManager.startBlockerService(context)
                    } else {
                        BlockAppManager.stopBlockerService(context)
                    }
                },
                goldColor = goldColor
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = {
                Text(
                    text = "Search apps...",
                    color = textMuted,
                    fontSize = 13.sp
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = goldColor,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { searchQuery = "" }
                            .padding(8.dp)
                    )
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = textMain,
                unfocusedTextColor = textMain,
                cursorColor = goldColor,
                focusedContainerColor = cardBg,
                unfocusedContainerColor = cardBg,
                focusedBorderColor = goldColor,
                unfocusedBorderColor = glassBorder.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        )

        if (isLoadingApps && installedApps.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = goldColor,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                item(key = "header_selected_apps") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Selected Apps",
                            color = goldColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp
                        )
                        Text(
                            text = "${selectedBlockedApps.size}",
                            color = textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (selectedBlockedApps.isEmpty()) {
                    item(key = "empty_selected_apps") {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "No apps selected yet. Toggle any app below to block during focus."
                            } else {
                                "No blocked apps match \"$searchQuery\"."
                            },
                            color = textMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(selectedBlockedApps, key = { "blocked_${it.packageName}" }) { app ->
                        BlockAppRowItem(
                            app = app,
                            isBlocked = true,
                            glassBorder = glassBorder,
                            textMain = textMain,
                            goldColor = goldColor,
                            onToggle = { onToggleApp(app.packageName) }
                        )
                    }
                }

                item(key = "header_all_apps") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All Apps",
                            color = textMain,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp
                        )
                        Text(
                            text = "${unselectedApps.size}",
                            color = textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                items(unselectedApps, key = { "available_${it.packageName}" }) { app ->
                    BlockAppRowItem(
                        app = app,
                        isBlocked = false,
                        glassBorder = glassBorder,
                        textMain = textMain,
                        goldColor = goldColor,
                        onToggle = { onToggleApp(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockAppRowItem(
    app: InstalledBlockableApp,
    isBlocked: Boolean,
    glassBorder: Color,
    textMain: Color,
    goldColor: Color,
    onToggle: () -> Unit
) {
    val iconBitmap = remember(app.packageName) {
        app.icon?.toBitmap(width = 72, height = 72)?.asImageBitmap()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle() }
                .padding(vertical = 8.dp, horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.appName,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(goldColor.copy(alpha = 0.14f))
                    ) {
                        Text(
                            text = app.appName.take(1).uppercase(),
                            color = goldColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = app.appName,
                    color = textMain,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AmonSlimPillSwitch(
                checked = isBlocked,
                onCheckedChange = { onToggle() },
                goldColor = goldColor
            )
        }

        HorizontalDivider(
            thickness = 0.6.dp,
            color = glassBorder.copy(alpha = 0.35f)
        )
    }
}

@Composable
private fun AmonBlockPreviewFlow(
    isDark: Boolean,
    cardBg: Color,
    glassBorder: Color,
    textMain: Color,
    textMuted: Color,
    goldColor: Color,
    isUsageReady: Boolean,
    isOverlayReady: Boolean,
    onEnableClick: () -> Unit
) {
    var currentStep by remember { mutableIntStateOf(0) }

    val stepLabel = when (currentStep) {
        0 -> "1. How We Use It"
        1 -> "2. What You Get"
        else -> "3. During Focus"
    }

    val buttonLabel = when {
        !isUsageReady -> "Allow Usage Permission"
        !isOverlayReady -> "Allow Display Over Apps"
        else -> "Continue"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "App Blocker",
                color = textMain,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Used only during focus sessions to block\ndistracting apps while keeping your data private",
                color = textMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(goldColor.copy(alpha = 0.14f))
                    .border(1.dp, goldColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Text(
                    text = stepLabel,
                    color = goldColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .width(248.dp)
                    .height(330.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(cardBg)
                    .border(1.5.dp, glassBorder, RoundedCornerShape(28.dp))
                    .padding(14.dp)
            ) {
                when (currentStep) {
                    0 -> BlockPreviewStepOne(goldColor, textMain, textMuted, isDark)
                    1 -> BlockPreviewStepTwo(goldColor, textMain, textMuted, isDark)
                    else -> BlockPreviewStepThree(goldColor, textMain, textMuted)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { idx ->
                    val selected = currentStep == idx
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (selected) 22.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (selected) goldColor else textMuted.copy(alpha = 0.35f))
                            .clickable { currentStep = idx }
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onEnableClick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = goldColor,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = buttonLabel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Trusted by students",
                    color = textMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(5.dp))
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun BlockPreviewStepOne(
    goldColor: Color,
    textMain: Color,
    textMuted: Color,
    isDark: Boolean
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("How We Use It", color = textMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("ONLY DURING FOCUS", color = goldColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Color(0xFF26231C) else goldColor.copy(alpha = 0.14f))
                .border(1.2.dp, goldColor.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = "Focus App Guard",
                        color = textMain,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Detects only selected distracting apps during active sessions and pauses during breaks",
                        color = textMuted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(20.dp)
                        .clip(CircleShape)
                        .background(goldColor)
                        .padding(2.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockPreviewStepTwo(
    goldColor: Color,
    textMain: Color,
    textMuted: Color,
    isDark: Boolean
) {
    val benefitsList = listOf(
        Triple("Distraction-Free Study", Color(0xFF10B981), true),
        Triple("Full App Control", goldColor, true),
        Triple("Private Data & Payments", Color(0xFF3B82F6), true)
    )
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text("What You Get", color = textMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        benefitsList.forEach { (label, color, checked) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isDark) Color(0xFF26231C) else goldColor.copy(alpha = 0.14f)
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(label, color = textMain, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(18.dp)
                        .clip(CircleShape)
                        .background(if (checked) goldColor else Color(0xFF3A3A46))
                        .padding(2.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockPreviewStepThree(
    goldColor: Color,
    textMain: Color,
    textMuted: Color
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(122.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = goldColor.copy(alpha = 0.22f),
                    radius = size.minDimension * 0.45f,
                    center = c,
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
                            )
                        )
                ) {
                    Text("APP", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = 4.dp, y = 4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(goldColor)
                        .border(2.dp, Color(0xFF1A1A20), CircleShape)
                ) {
                    Canvas(modifier = Modifier.size(11.dp)) {
                        val w = size.width
                        val h = size.height
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(w * 0.22f, h * 0.46f),
                            size = Size(w * 0.56f, h * 0.42f),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                        val shackle = Path().apply {
                            moveTo(w * 0.32f, h * 0.46f)
                            lineTo(w * 0.32f, h * 0.32f)
                            cubicTo(
                                w * 0.32f, h * 0.16f,
                                w * 0.68f, h * 0.16f,
                                w * 0.68f, h * 0.32f
                            )
                            lineTo(w * 0.68f, h * 0.46f)
                        }
                        drawPath(
                            path = shackle,
                            color = Color.Black,
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Focus Session Active",
                color = textMain,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "This app is blocked during focus",
                color = textMuted,
                fontSize = 10.sp
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(50))
                .background(goldColor)
        ) {
            Text(
                text = "Return to AMON",
                color = Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MiniFocusBar(
    subjectName: String,
    timeText: String,
    isRunning: Boolean,
    isPaused: Boolean,
    goldColor: Color,
    isDark: Boolean,
    onTogglePlayPause: () -> Unit,
    onExpand: () -> Unit
) {
    val barBg = if (isDark) Color(0xFF16161F) else Color(0xFFFFFFFF)
    val textMain = if (isDark) Color.White else Color(0xFF1E293B)
    val textMuted = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(50))
                .background(barBg)
                .border(1.2.dp, goldColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                .clickable { onExpand() }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(goldColor)
                    .clickable { onTogglePlayPause() }
            ) {
                if (isPaused) {
                    Canvas(modifier = Modifier.size(13.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * 0.22f, size.height * 0.15f)
                            lineTo(size.width * 0.88f, size.height * 0.5f)
                            lineTo(size.width * 0.22f, size.height * 0.85f)
                            close()
                        }
                        drawPath(path, color = Color.Black)
                    }
                } else {
                    Canvas(modifier = Modifier.size(13.dp)) {
                        val barW = size.width * 0.28f
                        val barH = size.height * 0.85f
                        val cr = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(size.width * 0.14f, size.height * 0.075f),
                            size = Size(barW, barH),
                            cornerRadius = cr
                        )
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(size.width * 0.58f, size.height * 0.075f),
                            size = Size(barW, barH),
                            cornerRadius = cr
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = subjectName,
                    color = textMain,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "•",
                    color = textMuted,
                    fontSize = 12.sp
                )
                Text(
                    text = timeText,
                    color = goldColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                    .clickable { onExpand() }
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    val p = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.65f)
                        lineTo(size.width * 0.5f, size.height * 0.32f)
                        lineTo(size.width * 0.82f, size.height * 0.65f)
                    }
                    drawPath(
                        path = p,
                        color = textMain,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun HomeTimerTab(
    context: Context,
    goldColor: Color,
    glowYellow: Color,
    cardBg: Color,
    glassBorder: Color,
    textMuted: Color,
    textMain: Color,
    isDark: Boolean,
    isRunning: Boolean,
    isPaused: Boolean,
    isFocusActive: Boolean,
    isSessionActive: Boolean = false,
    isLandscape: Boolean = false,
    activeMode: FocusModeType,
    onActiveModeChange: (FocusModeType) -> Unit,
    pomodoroConfig: PomodoroConfig,
    onPomodoroConfigChange: (PomodoroConfig) -> Unit,
    isBreakActive: Boolean,
    currentSessionIndex: Int,
    isStopwatchRunning: Boolean,
    isStopwatchFocusActive: Boolean,
    stopwatchElapsedMillis: Long,
    selectedSubjectName: String,
    onSelectedSubjectChange: (String) -> Unit,
    initialTotalSeconds: Int,
    onInitialTotalSecondsChange: (Int) -> Unit,
    areControlsVisible: Boolean = true,
    onNavigateToStats: () -> Unit = {},
    onOpenBlockTab: () -> Unit = {},
    onStartStopwatch: () -> Unit,
    onPauseStopwatch: () -> Unit,
    onResumeStopwatch: () -> Unit,
    onDirectEndSession: () -> Unit
) {
    var userSubjects by remember { mutableStateOf(listOf<String>()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newSubjectInput by remember { mutableStateOf("") }

    var suggestionPool by remember {
        mutableStateOf(
            listOf(
                "Physics", "Chemistry", "Biology", "Maths", "History", "Polity",
                "Geography", "Economics", "English", "Coding", "Current Affairs", "Reasoning"
            )
        )
    }

    var showFocusLauncherSheet by remember { mutableStateOf(false) }
    var dialMinutes by rememberSaveable { mutableFloatStateOf(25f) }

    val subjectPrefs = remember { context.getSharedPreferences("amon_subject_prefs", Context.MODE_PRIVATE) }
    var hiddenSubjects by remember {
        val saved = try { subjectPrefs.getStringSet("hidden_subjects", null) } catch (_: Exception) { null }
        if (saved == null) {
            val initial = try { SubjectManager.getUserSubjects(context).toSet() } catch (_: Exception) { emptySet() }
            try { subjectPrefs.edit().putStringSet("hidden_subjects", initial).apply() } catch (_: Exception) {}
            mutableStateOf(initial)
        } else {
            mutableStateOf(saved)
        }
    }

    LaunchedEffect(Unit) {
        userSubjects = try { SubjectManager.getUserSubjects(context) } catch (_: Exception) { emptyList() }
    }

    val totalSeconds = TimerService.remainingSeconds.intValue

    var streakDays by remember { mutableIntStateOf(0) }
    var streakCelebrateKey by remember { mutableIntStateOf(0) }
    var todayStudiedMinutes by remember { mutableIntStateOf(0) }

    var dailyGoalMinutes by remember {
        val savedHours = try {
            context.getSharedPreferences("amon_stats_goals", Context.MODE_PRIVATE)
                .getFloat("daily_goal_hours", 0f)
        } catch (_: Exception) {
            0f
        }
        mutableIntStateOf(if (savedHours > 0f) (savedHours * 60).toInt() else 30)
    }

    val allSessionsForSubjects = remember(isFocusActive, TimerService.showCompletionDialogTrigger.value) {
        try { FocusSessionManager.getAllSessions(context) } catch (_: Exception) { emptyList() }
    }

    LaunchedEffect(isFocusActive, TimerService.showCompletionDialogTrigger.value) {
        val updatedHours = try {
            context.getSharedPreferences("amon_stats_goals", Context.MODE_PRIVATE)
                .getFloat("daily_goal_hours", 0f)
        } catch (_: Exception) {
            0f
        }
        dailyGoalMinutes = if (updatedHours > 0f) (updatedHours * 60).toInt() else 30

        if (!isFocusActive) {
            val newStreak = calculateStreakDays(allSessionsForSubjects)
            if (newStreak > streakDays && streakDays > 0) {
                streakCelebrateKey++
            }
            streakDays = newStreak
            todayStudiedMinutes = calculateTodayMinutesFromSessions(allSessionsForSubjects)
        }
    }

    val hours = totalSeconds / 3600
    val displayMinutes = (totalSeconds % 3600) / 60
    val displaySeconds = totalSeconds % 60
    val timeFormatted = if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, displayMinutes, displaySeconds)
    } else {
        String.format("%02d:%02d", displayMinutes, displaySeconds)
    }

    val swH = (stopwatchElapsedMillis / 3600000).toInt()
    val swM = ((stopwatchElapsedMillis % 3600000) / 60000).toInt()
    val swS = ((stopwatchElapsedMillis % 60000) / 1000).toInt()
    val swMs = ((stopwatchElapsedMillis % 1000) / 10).toInt()
    val swMainTime = String.format("%02d:%02d:%02d", swH, swM, swS)
    val swMilliText = String.format(".%02d", swMs)

    val subjectUsageMinutes = remember(allSessionsForSubjects) {
        val usageMap = mutableMapOf<String, Int>()
        allSessionsForSubjects.forEach { session ->
            val key = session.subject.trim().lowercase(Locale.getDefault())
            if (key.isNotEmpty() && key != "all") {
                usageMap[key] = (usageMap[key] ?: 0) + session.durationMinutes
            }
        }
        usageMap
    }

    val activeSortedSubjects = remember(userSubjects, hiddenSubjects, subjectUsageMinutes) {
        userSubjects
            .filter { it !in hiddenSubjects && !it.equals("All", ignoreCase = true) }
            .sortedWith(
                compareByDescending<String> { subj ->
                    subjectUsageMinutes[subj.trim().lowercase(Locale.getDefault())] ?: 0
                }.thenBy { it.lowercase(Locale.getDefault()) }
            )
    }

    val availableSuggestions = remember(suggestionPool, userSubjects) {
        val existingLower = userSubjects.map { it.lowercase(Locale.getDefault()) }.toSet()
        suggestionPool.filterNot { it.lowercase(Locale.getDefault()) in existingLower }
    }

    val selectAndAddSubject: (String) -> Unit = { rawName ->
        val clean = rawName.trim().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
        if (clean.isNotBlank()) {
            SubjectManager.addSubject(context, clean)
            userSubjects = SubjectManager.getUserSubjects(context)

            val updatedPool = suggestionPool.filterNot {
                it.equals(clean, ignoreCase = true)
            }.toMutableList()
            if (clean !in userSubjects && updatedPool.none { it.equals(clean, ignoreCase = true) }) {
                updatedPool.add(clean)
            }
            suggestionPool = updatedPool

            if (clean in hiddenSubjects) {
                val newHidden = hiddenSubjects - clean
                hiddenSubjects = newHidden
                subjectPrefs.edit().putStringSet("hidden_subjects", newHidden).apply()
            }
            onSelectedSubjectChange(clean)
        }
    }

    val onAddSubjectAction: () -> Unit = {
        if (newSubjectInput.isNotBlank()) {
            val typed = newSubjectInput.trim()
            selectAndAddSubject(typed)
            newSubjectInput = ""
        }
    }

    val cancelColor = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)

    Box(modifier = Modifier.fillMaxSize()) {
        if (!isFocusActive) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "AMON",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isDark) Color.White else Color(0xFF1C1917),
                        letterSpacing = 2.5.sp
                    )

                    StreakPill(
                        streak = streakDays,
                        colors = buildStreakColors(isDark, goldColor),
                        celebrateKey = streakCelebrateKey,
                        onClick = onNavigateToStats
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(modifier = Modifier.fillMaxWidth().height(38.dp)) {
                    LazyRow(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "chip_add_subject") {
                            AssistChip(
                                onClick = {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    showAddDialog = true
                                },
                                label = {
                                    Text(
                                        text = "+ Subject",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = cardBg,
                                    labelColor = goldColor
                                ),
                                border = BorderStroke(1.2.dp, goldColor)
                            )
                        }

                        item(key = "chip_all") {
                            val isSelected = selectedSubjectName.equals("All", ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    onSelectedSubjectChange("All")
                                },
                                label = {
                                    Text(
                                        text = "All",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = cardBg,
                                    labelColor = textMuted,
                                    selectedContainerColor = goldColor,
                                    selectedLabelColor = if (isDark) Color.Black else Color.White
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = glassBorder,
                                    selectedBorderColor = goldColor
                                )
                            )
                        }

                        items(activeSortedSubjects, key = { it }) { subj ->
                            val isSelected = selectedSubjectName.equals(subj, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    FocusSoundManager.triggerHaptic(context, false)
                                    onSelectedSubjectChange(subj)
                                },
                                label = {
                                    Text(
                                        text = subj,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = cardBg,
                                    labelColor = textMuted,
                                    selectedContainerColor = goldColor,
                                    selectedLabelColor = if (isDark) Color.Black else Color.White
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = glassBorder,
                                    selectedBorderColor = goldColor
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimerWatchesContainer(
                        dialMinutes = dialMinutes,
                        onDialMinutesChange = { nextMins ->
                            if (!isSessionActive) {
                                dialMinutes = nextMins
                                val secs = nextMins.toInt() * 60
                                TimerService.remainingSeconds.intValue = secs
                                onInitialTotalSecondsChange(secs)
                            }
                        },
                        totalSeconds = totalSeconds,
                        initialTotalSeconds = initialTotalSeconds,
                        isRunning = isRunning || isStopwatchRunning,
                        isCustomMode = false,
                        onCustomModeToggle = { if (!isSessionActive) showFocusLauncherSheet = true },
                        goldColor = goldColor,
                        glowYellow = glowYellow,
                        cardBg = cardBg,
                        glassBorder = glassBorder,
                        textMain = textMain,
                        textMuted = textMuted,
                        isDark = isDark,
                        timeFormatted = timeFormatted,
                        hours = hours,
                        selectedSubjectName = selectedSubjectName
                    )
                }

                if (!isSessionActive) {
                    TodayFocusAnimatedBar(
                        doneMinutes = todayStudiedMinutes,
                        goalMinutes = dailyGoalMinutes,
                        accent = goldColor,
                        textColor = textMuted,
                        trackColor = if (isDark) Color(0x22FFFFFF) else Color(0xFFE2E8F0),
                        justAddedMinutes = null,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .padding(bottom = 10.dp)
                    )

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(48.dp)
                            .shadow(12.dp, RoundedCornerShape(50), spotColor = goldColor, ambientColor = goldColor)
                            .clip(RoundedCornerShape(50))
                            .background(goldColor)
                            .border(1.dp, glowYellow, RoundedCornerShape(50))
                            .clickable { showFocusLauncherSheet = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(text = "▶", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Black)
                            Text(
                                text = "START FOCUS",
                                color = Color.Black,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }
            }
        } else {
            if (activeMode == FocusModeType.STOPWATCH) {
                if (isLandscape) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.TopStart)
                        ) {
                            Text(
                                text = "$selectedSubjectName • Stopwatch",
                                color = textMain,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isDark) Color(0xFF16161B) else Color(0xFFF1F5F9))
                                    .border(1.dp, glassBorder, RoundedCornerShape(50))
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(text = swMainTime, color = textMain, fontSize = 48.sp, fontWeight = FontWeight.Black)
                            Text(text = swMilliText, color = goldColor, fontSize = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 5.dp))
                        }

                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isStopwatchRunning) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            onPauseStopwatch()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.width(120.dp).height(38.dp)
                                    ) {
                                        Text("Pause", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            onResumeStopwatch()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.width(120.dp).height(38.dp)
                                    ) {
                                        Text("Resume", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, cancelColor),
                                        modifier = Modifier.width(120.dp).height(38.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp)
                            .padding(top = 14.dp, bottom = 44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            Text(
                                text = "$selectedSubjectName • Stopwatch",
                                color = textMain,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isDark) Color(0xFF16161B) else Color(0xFFF1F5F9))
                                    .border(1.dp, glassBorder, RoundedCornerShape(50))
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(text = swMainTime, color = textMain, fontSize = 52.sp, fontWeight = FontWeight.Black)
                            Text(text = swMilliText, color = goldColor, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 6.dp))
                        }

                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.BottomCenter)
                        ) {
                            if (isStopwatchRunning) {
                                Button(
                                    onClick = {
                                        FocusSoundManager.triggerHaptic(context, false)
                                        onPauseStopwatch()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(0.75f).height(48.dp)
                                ) {
                                    Text("Pause", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            onResumeStopwatch()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("Resume", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                                    }

                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.2.dp, cancelColor),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (isLandscape) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.TopStart)
                        ) {
                            AnimatedVisibility(
                                visible = areControlsVisible,
                                enter = fadeIn(tween(200)),
                                exit = fadeOut(tween(200))
                            ) {
                                Text(
                                    text = if (isBreakActive) "Break Time" else selectedSubjectName,
                                    color = if (isBreakActive) Color(0xFF10B981) else textMain,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isDark) Color(0xFF16161B) else Color(0xFFF1F5F9))
                                        .border(1.dp, glassBorder, RoundedCornerShape(50))
                                        .padding(horizontal = 14.dp, vertical = 5.dp)
                                )
                            }

                            if (activeMode == FocusModeType.POMODORO) {
                                AnimatedVisibility(
                                    visible = areControlsVisible,
                                    enter = fadeIn(tween(200)),
                                    exit = fadeOut(tween(200))
                                ) {
                                    PomodoroSessionTracker(
                                        totalSessions = pomodoroConfig.totalRounds,
                                        currentSessionIndex = currentSessionIndex,
                                        isBreakActive = isBreakActive,
                                        isRunning = isRunning,
                                        goldColor = goldColor,
                                        glowYellow = glowYellow,
                                        isDark = isDark
                                    )
                                }
                            }
                        }

                        Box(contentAlignment = Alignment.Center) {
                            TimerWatchesContainer(
                                dialMinutes = dialMinutes,
                                onDialMinutesChange = {},
                                totalSeconds = totalSeconds,
                                initialTotalSeconds = initialTotalSeconds,
                                isRunning = true,
                                isCustomMode = false,
                                onCustomModeToggle = {},
                                goldColor = if (isBreakActive) Color(0xFF10B981) else goldColor,
                                glowYellow = if (isBreakActive) Color.Transparent else glowYellow,
                                cardBg = cardBg,
                                glassBorder = glassBorder,
                                textMain = textMain,
                                textMuted = textMuted,
                                isDark = isDark,
                                timeFormatted = timeFormatted,
                                hours = hours,
                                selectedSubjectName = selectedSubjectName
                            )
                        }

                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isBreakActive) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            context.startService(Intent(context, TimerService::class.java).apply {
                                                action = TimerService.ACTION_SKIP_BREAK
                                            })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.width(124.dp).height(38.dp)
                                    ) {
                                        Text("Skip Break", color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, cancelColor),
                                        modifier = Modifier.width(124.dp).height(38.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                } else if (!isPaused) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            context.startService(Intent(context, TimerService::class.java).apply {
                                                action = TimerService.ACTION_PAUSE
                                            })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.width(124.dp).height(38.dp)
                                    ) {
                                        Text("Pause", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            context.startService(Intent(context, TimerService::class.java).apply {
                                                action = TimerService.ACTION_RESUME
                                            })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.width(124.dp).height(38.dp)
                                    ) {
                                        Text("Resume", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, cancelColor),
                                        modifier = Modifier.width(124.dp).height(38.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp)
                            .padding(top = 14.dp, bottom = 44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isBreakActive) "Break Time" else selectedSubjectName,
                                    color = if (isBreakActive) Color(0xFF10B981) else textMain,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isDark) Color(0xFF16161B) else Color(0xFFF1F5F9))
                                        .border(1.dp, glassBorder, RoundedCornerShape(50))
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (activeMode == FocusModeType.POMODORO) {
                            AnimatedVisibility(
                                visible = areControlsVisible,
                                enter = fadeIn(tween(200)),
                                exit = fadeOut(tween(200)),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 50.dp)
                            ) {
                                PomodoroSessionTracker(
                                    totalSessions = pomodoroConfig.totalRounds,
                                    currentSessionIndex = currentSessionIndex,
                                    isBreakActive = isBreakActive,
                                    isRunning = isRunning,
                                    goldColor = goldColor,
                                    glowYellow = glowYellow,
                                    isDark = isDark
                                )
                            }
                        }

                        Box(contentAlignment = Alignment.Center) {
                            TimerWatchesContainer(
                                dialMinutes = dialMinutes,
                                onDialMinutesChange = {},
                                totalSeconds = totalSeconds,
                                initialTotalSeconds = initialTotalSeconds,
                                isRunning = true,
                                isCustomMode = false,
                                onCustomModeToggle = {},
                                goldColor = if (isBreakActive) Color(0xFF10B981) else goldColor,
                                glowYellow = if (isBreakActive) Color.Transparent else glowYellow,
                                cardBg = cardBg,
                                glassBorder = glassBorder,
                                textMain = textMain,
                                textMuted = textMuted,
                                isDark = isDark,
                                timeFormatted = timeFormatted,
                                hours = hours,
                                selectedSubjectName = selectedSubjectName
                            )
                        }

                        AnimatedVisibility(
                            visible = areControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(200)),
                            modifier = Modifier.align(Alignment.BottomCenter)
                        ) {
                            if (isBreakActive) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            context.startService(Intent(context, TimerService::class.java).apply {
                                                action = TimerService.ACTION_SKIP_BREAK
                                            })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1.2f).height(48.dp)
                                    ) {
                                        Text("Skip Break", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                                    }

                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.2.dp, cancelColor),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else if (!isPaused) {
                                Button(
                                    onClick = {
                                        FocusSoundManager.triggerHaptic(context, false)
                                        context.startService(Intent(context, TimerService::class.java).apply {
                                            action = TimerService.ACTION_PAUSE
                                        })
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth(0.75f).height(48.dp)
                                ) {
                                    Text("Pause", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                                }
                            } else {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Button(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            context.startService(Intent(context, TimerService::class.java).apply {
                                                action = TimerService.ACTION_RESUME
                                            })
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("Resume", color = Color.Black, fontWeight = FontWeight.Black)
                                    }

                                    OutlinedButton(
                                        onClick = onDirectEndSession,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.2.dp, cancelColor),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("End", color = cancelColor, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFocusLauncherSheet) {
            FocusLauncherBottomSheet(
                isDark = isDark,
                goldColor = goldColor,
                cardBg = cardBg,
                textMain = textMain,
                textMuted = textMuted,
                initialMode = activeMode,
                availableSubjects = userSubjects,
                selectedSubject = selectedSubjectName,
                onSubjectChange = { onSelectedSubjectChange(it) },
                onOpenBlockTab = { onOpenBlockTab() },
                onStartFocus = { chosenMode, durationSeconds, pConfig ->
                    FocusSoundManager.playCompletionSound(context)
                    onActiveModeChange(chosenMode)
                    if (pConfig != null) {
                        onPomodoroConfigChange(pConfig)
                    }

                    when (chosenMode) {
                        FocusModeType.STOPWATCH -> {
                            onStartStopwatch()
                        }
                        FocusModeType.TIMER -> {
                            onInitialTotalSecondsChange(durationSeconds)
                            TimerService.remainingSeconds.intValue = durationSeconds
                            context.startService(Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_START
                                putExtra(TimerService.EXTRA_SECONDS, durationSeconds)
                                putExtra(TimerService.EXTRA_SUBJECT, selectedSubjectName)
                                putExtra(TimerService.EXTRA_MODE, "TIMER")
                            })
                        }
                        FocusModeType.POMODORO -> {
                            onInitialTotalSecondsChange(durationSeconds)
                            TimerService.remainingSeconds.intValue = durationSeconds
                            context.startService(Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_START
                                putExtra(TimerService.EXTRA_SECONDS, durationSeconds)
                                putExtra(TimerService.EXTRA_SUBJECT, selectedSubjectName)
                                putExtra(TimerService.EXTRA_MODE, "POMODORO")
                                if (pConfig != null) {
                                    putExtra(TimerService.EXTRA_POMO_SHORT_BREAK, pConfig.shortBreakMinutes)
                                    putExtra(TimerService.EXTRA_POMO_LONG_BREAK, pConfig.longBreakMinutes)
                                    putExtra(TimerService.EXTRA_POMO_TOTAL_ROUNDS, pConfig.totalRounds)
                                    putExtra(TimerService.EXTRA_POMO_AUTO_START, pConfig.autoStartNextFocus)
                                }
                            })
                        }
                    }
                },
                onDismiss = { showFocusLauncherSheet = false }
            )
        }

        if (showAddDialog) {
            Dialog(onDismissRequest = {
                showAddDialog = false
                newSubjectInput = ""
            }) {
                val frostedDialogBg = if (isDark) Color(0xEB161620) else Color(0xF2FFFFFF)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(frostedDialogBg)
                        .border(1.5.dp, if (isDark) Color(0x44FFFFFF) else Color(0x33000000), RoundedCornerShape(26.dp))
                        .padding(20.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Manage Subjects",
                                color = goldColor,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0x22FFFFFF) else Color(0x11000000))
                                    .clickable {
                                        showAddDialog = false
                                        newSubjectInput = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "✕",
                                    color = textMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Tap suggestion to move to Selected, or toggle visibility",
                            color = textMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        if (availableSuggestions.isNotEmpty()) {
                            Text(
                                text = "Suggestions",
                                color = goldColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(availableSuggestions, key = { it }) { suggestion ->
                                    SuggestionChip(
                                        onClick = {
                                            FocusSoundManager.triggerHaptic(context, false)
                                            selectAndAddSubject(suggestion)
                                        },
                                        label = {
                                            Text(
                                                text = "+ $suggestion",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        },
                                        shape = RoundedCornerShape(50),
                                        colors = SuggestionChipDefaults.suggestionChipColors(
                                            containerColor = goldColor.copy(alpha = 0.12f),
                                            labelColor = goldColor
                                        ),
                                        border = BorderStroke(1.dp, goldColor.copy(alpha = 0.4f))
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        Text(
                            text = "Selected Subjects",
                            color = textMain,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            userSubjects.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowItems.forEach { subj ->
                                        val isHidden = subj in hiddenSubjects
                                        val isShown = !isHidden
                                        val chipBg = if (isShown) {
                                            goldColor.copy(alpha = 0.22f)
                                        } else {
                                            if (isDark) Color(0xFF1E1E28) else Color(0xFFF1F5F9)
                                        }

                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(32.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(chipBg)
                                                .border(
                                                    1.dp,
                                                    if (isShown) goldColor else glassBorder,
                                                    RoundedCornerShape(50)
                                                )
                                                .clickable {
                                                    FocusSoundManager.triggerHaptic(context, false)
                                                    val newHidden = if (isHidden) {
                                                        hiddenSubjects - subj
                                                    } else {
                                                        hiddenSubjects + subj
                                                    }
                                                    hiddenSubjects = newHidden
                                                    subjectPrefs.edit()
                                                        .putStringSet("hidden_subjects", newHidden)
                                                        .apply()

                                                    if (isHidden) {
                                                        onSelectedSubjectChange(subj)
                                                    } else if (selectedSubjectName.equals(subj, ignoreCase = true)) {
                                                        onSelectedSubjectChange("All")
                                                    }
                                                }
                                                .padding(horizontal = 8.dp)
                                        ) {
                                            Text(
                                                text = if (isShown) "✓ $subj" else "○ $subj",
                                                color = if (isShown) goldColor else (if (isDark) textMuted else Color(0xFF475569)),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(if (isDark) Color(0x33FFFFFF) else Color(0xFFF8FAFC))
                                .border(1.dp, glassBorder, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newSubjectInput,
                                onValueChange = { input ->
                                    newSubjectInput = input.replaceFirstChar {
                                        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
                                    }
                                },
                                placeholder = {
                                    Text("Type custom subject...", color = textMuted, fontSize = 13.sp)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { onAddSubjectAction() }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedTextColor = textMain,
                                    unfocusedTextColor = textMain,
                                    cursorColor = goldColor
                                ),
                                modifier = Modifier.weight(1f)
                            )

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(goldColor)
                                    .clickable { onAddSubjectAction() }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Add",
                                    color = Color.Black,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StreakBottomSheetContent(
    context: Context,
    isDark: Boolean,
    goldColor: Color,
    onDismiss: () -> Unit
) {
    val sessions = remember { FocusSessionManager.getAllSessions(context) }
    val streakDays = remember(sessions) { calculateStreakDays(sessions) }
    val todayMinutes = remember(sessions) { calculateTodayMinutesFromSessions(sessions) }
    val totalMinutes = remember(sessions) { sessions.sumOf { it.durationMinutes } }
    val last7Days = remember(sessions) {
        getLast7DaysStreakStatus(sessions).map { (label, done) ->
            StreakDayItem(label = label, done = done)
        }
    }
    val justExtended = TimerService.showCompletionDialogTrigger.value && todayMinutes >= 30 && streakDays > 0
    val addedMins = if (justExtended) TimerService.lastCompletedMinutes.intValue else 0

    StreakSheetContent(
        streak = streakDays,
        days = last7Days,
        todayMinutes = todayMinutes,
        totalMinutes = totalMinutes,
        colors = buildStreakColors(isDark, goldColor),
        accent = goldColor,
        onKeepGoing = onDismiss,
        dailyGoalMinutes = 30,
        justExtended = justExtended,
        addedMinutes = addedMins,
        modifier = Modifier.padding(bottom = 18.dp)
    )
}

fun calculateTodayMinutesFromSessions(sessions: List<FocusSession>): Int {
    if (sessions.isEmpty()) return 0
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val todayKey = sdf.format(Date())
    val formats = listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    )
    var total = 0
    sessions.forEach { s ->
        for (fmt in formats) {
            try {
                val d = fmt.parse(s.date)
                if (d != null) {
                    if (sdf.format(d) == todayKey) {
                        total += s.durationMinutes
                    }
                    break
                }
            } catch (_: Exception) {}
        }
    }
    return total
}

fun getLast7DaysStreakStatus(sessions: List<FocusSession>): List<Pair<String, Boolean>> {
    val dayMinutesMap = mutableMapOf<String, Int>()
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val dayLabelFormat = SimpleDateFormat("EEE", Locale.getDefault())
    val formats = listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    )

    sessions.forEach { s ->
        for (fmt in formats) {
            try {
                val d = fmt.parse(s.date)
                if (d != null) {
                    val key = sdf.format(d)
                    dayMinutesMap[key] = (dayMinutesMap[key] ?: 0) + s.durationMinutes
                    break
                }
            } catch (_: Exception) {}
        }
    }

    val result = mutableListOf<Pair<String, Boolean>>()
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, -6)
    for (i in 0..6) {
        val key = sdf.format(cal.time)
        val label = dayLabelFormat.format(cal.time).take(2)
        val mins = dayMinutesMap[key] ?: 0
        result.add(Pair(label, mins >= 30))
        cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return result
}

fun calculateStreakDays(sessions: List<FocusSession>): Int {
    if (sessions.isEmpty()) return 0
    val dayMinutesMap = mutableMapOf<String, Int>()
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val formats = listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    )

    sessions.forEach { s ->
        var date: Date? = null
        for (fmt in formats) {
            try {
                val d = fmt.parse(s.date)
                if (d != null) { date = d; break }
            } catch (_: Exception) {}
        }
        if (date != null) {
            val key = sdf.format(date)
            dayMinutesMap[key] = (dayMinutesMap[key] ?: 0) + s.durationMinutes
        }
    }

    val cal = Calendar.getInstance()
    var streak = 0
    val todayKey = sdf.format(cal.time)
    val todayMins = dayMinutesMap[todayKey] ?: 0
    if (todayMins >= 30) {
        streak++
    }

    while (true) {
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val dateKey = sdf.format(cal.time)
        val mins = dayMinutesMap[dateKey] ?: 0
        if (mins >= 30) {
            streak++
        } else {
            break
        }
    }
    return streak
}
