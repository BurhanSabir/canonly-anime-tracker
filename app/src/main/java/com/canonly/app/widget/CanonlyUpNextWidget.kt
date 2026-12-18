package com.canonly.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.canonly.app.MainActivity
import com.canonly.app.R
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.util.CanonlyLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private object WidgetPalette {
    val background = ColorProvider(
        day = Color(0xFFF3EEE4),
        night = Color(0xFF15120F)
    )
    val surface = ColorProvider(
        day = Color(0xFFFAF7F1),
        night = Color(0xFF201C18)
    )
    val surfaceMuted = ColorProvider(
        day = Color(0xFFE7E0D3),
        night = Color(0xFF2B2621)
    )
    val text = ColorProvider(
        day = Color(0xFF15120F),
        night = Color(0xFFF1EBE0)
    )
    val mutedText = ColorProvider(
        day = Color(0xFF5A5249),
        night = Color(0xFFB9B0A4)
    )
    val red = ColorProvider(
        day = Color(0xFFD2231B),
        night = Color(0xFFFF5B4D)
    )
    val onRed = ColorProvider(
        day = Color(0xFFFFFFFF),
        night = Color(0xFF15120F)
    )
    val border = ColorProvider(
        day = Color(0xFF15120F),
        night = Color(0xFFF1EBE0)
    )
}

private object WidgetParamKeys {
    val AnilistId = ActionParameters.Key<Int>("anilist_id")
}

class CanonlyUpNextWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SMALL_SIZE, WIDE_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        CanonlyContainer.init(context.applicationContext)
        val skipFiller = CanonlyContainer.preferencesStore?.preferencesFlow?.first()?.skipFillerEnabled
            ?: CanonlyContainer.repository.preferences.value.skipFillerEnabled
        val state = UpNextWidgetStateBuilder.load(
            dao = CanonlyContainer.watchlistDao,
            skipFillerEnabled = skipFiller,
            guideProvider = { anilistId ->
                CanonlyContainer.episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
                    .ifEmpty {
                        CanonlyContainer.repository.animeCatalog.value
                            .firstOrNull { it.anilistId == anilistId && it.hasSampleFillerGuide }
                            ?.episodes
                            .orEmpty()
                    }
            }
        )

        provideContent {
            val size = LocalSize.current
            val isWide = size.width >= WIDE_THRESHOLD_DP.dp
            if (state.isEmpty || state.hero == null) {
                EmptyUpNextWidgetContent(context = context)
            } else if (isWide) {
                WideUpNextWidgetContent(
                    context = context,
                    hero = state.hero,
                    nextTwo = state.nextTwo
                )
            } else {
                SmallUpNextWidgetContent(
                    context = context,
                    hero = state.hero
                )
            }
        }
    }

    companion object {
        private val SMALL_SIZE = DpSize(120.dp, 120.dp)
        private val WIDE_SIZE = DpSize(250.dp, 120.dp)
        private const val WIDE_THRESHOLD_DP = 240
    }
}

class CanonlyUpNextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CanonlyUpNextWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        CanonlyAnalytics.init(context.applicationContext)
        CanonlyAnalytics.logWidgetAdded()
    }
}

class MarkNextEpisodeWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val anilistId = parameters[WidgetParamKeys.AnilistId] ?: return
        if (anilistId <= 0) return

        CanonlyContainer.init(context.applicationContext)
        val skipFiller = CanonlyContainer.preferencesStore?.preferencesFlow?.first()?.skipFillerEnabled
            ?: CanonlyContainer.repository.preferences.value.skipFillerEnabled

        WidgetMarkWatchedHandler.markNextWatched(
            anilistId = anilistId,
            skipFillerEnabled = skipFiller,
            dao = CanonlyContainer.watchlistDao,
            watchlistRepository = CanonlyContainer.watchlistRepository,
            episodeGuideRepository = CanonlyContainer.episodeGuideRepository,
            coreGuideProvider = { id ->
                CanonlyContainer.repository.animeCatalog.value
                    .firstOrNull { it.anilistId == id && it.hasSampleFillerGuide }
                    ?.episodes
                    .orEmpty()
            }
        )

        CanonlyUpNextWidget().updateAll(context.applicationContext)
    }
}

object CanonlyWidgetUpdater {
    private const val TAG = "CanonlyWidgetUpdater"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refreshAllAsync(context: Context?) {
        val appCtx = context?.applicationContext ?: return
        scope.launch {
            runCatching {
                CanonlyUpNextWidget().updateAll(appCtx)
            }.onFailure { error ->
                CanonlyLogger.w(TAG, "Skipped Glance widget refresh", error)
            }
        }
    }
}

@Composable
private fun EmptyUpNextWidgetContent(context: Context) {
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetPalette.background)
            .padding(10.dp)
            .clickable(actionStartActivity(openAppIntent))
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.border)
                .cornerRadius(16.dp)
                .padding(2.dp)
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPalette.surface)
                    .cornerRadius(14.dp)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(34.dp)
                        .background(WidgetPalette.red)
                        .cornerRadius(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "C",
                        style = TextStyle(
                            color = WidgetPalette.onRed,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                Spacer(modifier = GlanceModifier.height(8.dp))
                Text(
                    text = context.getString(R.string.widget_empty_add_anime),
                    style = TextStyle(
                        color = WidgetPalette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun SmallUpNextWidgetContent(
    context: Context,
    hero: WidgetWatchingItem
) {
    val openDetailIntent = buildDetailIntent(context, hero.anilistId, hero.canonicalAnimeId)
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetPalette.background)
            .padding(8.dp)
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.border)
                .cornerRadius(16.dp)
                .padding(2.dp)
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPalette.surface)
                    .cornerRadius(14.dp)
                    .padding(10.dp)
            ) {
                // Header + Episode Info (tapping opens Anime Detail)
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .clickable(actionStartActivity(openDetailIntent))
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MonogramBlock(
                            monogram = hero.monogram,
                            accentColor = Color(hero.accentColorInt),
                            inkColor = Color(hero.inkColorInt),
                            sizeDp = 34
                        )
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = hero.title,
                                style = TextStyle(
                                    color = WidgetPalette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Text(
                                text = hero.nextEpisodeNumber?.let { "Episode $it" } ?: "Up to date",
                                style = TextStyle(
                                    color = WidgetPalette.text,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(6.dp))

                    Box(
                        modifier = GlanceModifier
                            .background(WidgetPalette.surfaceMuted)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = hero.episodeBadgeLabel,
                            style = TextStyle(
                                color = WidgetPalette.text,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(6.dp))

                MarkWatchedWidgetButton(
                    context = context,
                    anilistId = hero.anilistId
                )
            }
        }
    }
}

@Composable
private fun WideUpNextWidgetContent(
    context: Context,
    hero: WidgetWatchingItem,
    nextTwo: List<WidgetWatchingItem>
) {
    val openHeroDetail = buildDetailIntent(context, hero.anilistId, hero.canonicalAnimeId)
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetPalette.background)
            .padding(8.dp)
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.border)
                .cornerRadius(16.dp)
                .padding(2.dp)
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPalette.surface)
                    .cornerRadius(14.dp)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Primary Up Next Panel
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .defaultWeight()
                            .clickable(actionStartActivity(openHeroDetail))
                    ) {
                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MonogramBlock(
                                monogram = hero.monogram,
                                accentColor = Color(hero.accentColorInt),
                                inkColor = Color(hero.inkColorInt),
                                sizeDp = 40
                            )
                            Spacer(modifier = GlanceModifier.width(8.dp))
                            Column(modifier = GlanceModifier.defaultWeight()) {
                                Text(
                                    text = hero.title,
                                    style = TextStyle(
                                        color = WidgetPalette.text,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = hero.nextEpisodeNumber?.let { "Episode $it" } ?: "Up to date",
                                    style = TextStyle(
                                        color = WidgetPalette.text,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = GlanceModifier.height(4.dp))

                        Box(
                            modifier = GlanceModifier
                                .background(WidgetPalette.surfaceMuted)
                                .cornerRadius(8.dp)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = hero.episodeBadgeLabel,
                                style = TextStyle(
                                    color = WidgetPalette.text,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(6.dp))

                    MarkWatchedWidgetButton(
                        context = context,
                        anilistId = hero.anilistId
                    )
                }

                if (nextTwo.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.width(10.dp))
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Up next",
                            style = TextStyle(
                                color = WidgetPalette.mutedText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        nextTwo.forEachIndexed { idx, item ->
                            val itemIntent = buildDetailIntent(context, item.anilistId, item.canonicalAnimeId)
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .background(WidgetPalette.surfaceMuted)
                                    .cornerRadius(10.dp)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .clickable(actionStartActivity(itemIntent)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MonogramBlock(
                                    monogram = item.monogram,
                                    accentColor = Color(item.accentColorInt),
                                    inkColor = Color(item.inkColorInt),
                                    sizeDp = 28
                                )
                                Spacer(modifier = GlanceModifier.width(6.dp))
                                Column(modifier = GlanceModifier.defaultWeight()) {
                                    Text(
                                        text = item.title,
                                        style = TextStyle(
                                            color = WidgetPalette.text,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = item.nextEpisodeNumber?.let { "Episode $it \u00B7 ${item.episodeBadgeLabel}" }
                                            ?: "Up to date",
                                        style = TextStyle(
                                            color = WidgetPalette.mutedText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                            if (idx == 0 && nextTwo.size > 1) {
                                Spacer(modifier = GlanceModifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonogramBlock(
    monogram: String,
    accentColor: Color,
    inkColor: Color,
    sizeDp: Int
) {
    val bgProvider = ColorProvider(day = accentColor, night = accentColor)
    val inkProvider = ColorProvider(day = inkColor, night = inkColor)
    Box(
        modifier = GlanceModifier
            .size(sizeDp.dp)
            .background(bgProvider)
            .cornerRadius(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = monogram,
            style = TextStyle(
                color = inkProvider,
                fontSize = if (sizeDp >= 38) 14.sp else 11.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun MarkWatchedWidgetButton(
    context: Context,
    anilistId: Int
) {
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(WidgetPalette.red)
            .cornerRadius(10.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .clickable(
                actionRunCallback<MarkNextEpisodeWidgetAction>(
                    actionParametersOf(WidgetParamKeys.AnilistId to anilistId)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = context.getString(R.string.widget_mark_watched),
            style = TextStyle(
                color = WidgetPalette.onRed,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

private fun buildDetailIntent(
    context: Context,
    anilistId: Int,
    canonicalAnimeId: String
): Intent {
    return Intent(context, MainActivity::class.java).apply {
        action = "com.canonly.app.widget.OPEN_DETAIL"
        data = Uri.parse("canonly://anime/$anilistId")
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(CanonlyNotifier.EXTRA_ANIME_ID, canonicalAnimeId)
    }
}
