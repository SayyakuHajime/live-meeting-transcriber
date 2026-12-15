package lmt.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import lmt.app.CaptionService
import lmt.app.LmtApp
import lmt.app.MainActivity
import lmt.app.ui.Tokens

class LmtWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LmtWidget()
}

class ToggleRecordingAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? LmtApp ?: return
        val repo = app.repo
        val pairing = repo.pairing.value
        if (pairing == null) {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            return
        }
        val isRecording = repo.state.value.recording
        if (isRecording) {
            repo.control(false)
        } else {
            CaptionService.start(context)
            repo.control(true)
        }
        val next = LmtWidgetStore.build(pairing, repo.state.value.copy(recording = !isRecording), repo.last.value)
        LmtWidgetStore.saveAndRefresh(context, next)
    }
}

class LmtWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = LmtWidgetStore.load(context)
        provideContent {
            LmtWidgetContent(snap, LocalSize.current, context)
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 56.dp)
        val MEDIUM = DpSize(240.dp, 110.dp)
        val LARGE = DpSize(240.dp, 190.dp)
    }
}

@Composable
internal fun LmtWidgetContent(snap: WidgetSnapshot, size: DpSize, context: Context? = null) {
    val openIntent = context?.let {
        Intent(it, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (snap.recording) putExtra(MainActivity.EXTRA_OPEN_LIVE, true)
        }
    }
    val openModifier = if (openIntent != null) GlanceModifier.clickable(actionStartActivity(openIntent)) else GlanceModifier

    val surface = ColorProvider(Tokens.sumiRaised)
    val paper = ColorProvider(Tokens.paper)
    val paperDim = ColorProvider(Tokens.paperDim)
    val vermilion = ColorProvider(Tokens.vermilion)
    val rose = ColorProvider(Tokens.rose)
    val inkOnLight = ColorProvider(Tokens.inkOnLight)

    val dotColor = when {
        snap.recording -> vermilion
        !snap.paired -> rose
        snap.connected -> paper
        else -> paperDim
    }
    val statusBadge = when {
        snap.recording -> "LIVE"
        !snap.paired -> "NOT PAIRED"
        snap.connected -> "READY"
        else -> "OFFLINE"
    }
    val actionLabel = when {
        !snap.paired -> "Pair"
        snap.recording -> "Stop"
        else -> "Start"
    }
    val actionBg = if (snap.recording) vermilion else paper
    val actionFg = if (snap.recording) ColorProvider(Color.White) else inkOnLight
    val actionClick = if (snap.paired) {
        GlanceModifier.clickable(actionRunCallback<ToggleRecordingAction>())
    } else {
        openModifier
    }

    val isSmall = size.width < 200.dp || size.height < 96.dp
    val isLarge = size.height >= 175.dp

    if (isSmall) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(surface)
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .then(openModifier)
                .semantics { contentDescription = "Live Transcriber, $statusBadge" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(dotColor)) {}
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = if (snap.recording) "Live" else if (snap.paired) "Ready" else "Pair",
                style = TextStyle(color = paper, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .height(40.dp)
                    .background(actionBg)
                    .cornerRadius(20.dp)
                    .padding(horizontal = 14.dp)
                    .then(actionClick)
                    .semantics { contentDescription = "$actionLabel live captions" },
                contentAlignment = Alignment.Center,
            ) {
                Text(actionLabel, style = TextStyle(color = actionFg, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
        return
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(surface)
            .cornerRadius(24.dp)
            .padding(16.dp)
            .then(openModifier)
            .semantics { contentDescription = "Live Transcriber widget, $statusBadge" },
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.size(9.dp).cornerRadius(5.dp).background(dotColor)) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = snap.computerName.ifEmpty { "Live Transcriber" },
                    style = TextStyle(color = paper, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    text = statusBadge,
                    style = TextStyle(color = if (snap.recording) vermilion else paperDim, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .height(44.dp)
                    .background(actionBg)
                    .cornerRadius(22.dp)
                    .padding(horizontal = 18.dp)
                    .then(actionClick)
                    .semantics { contentDescription = "$actionLabel live captions" },
                contentAlignment = Alignment.Center,
            ) {
                Text(actionLabel, style = TextStyle(color = actionFg, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }

        Spacer(GlanceModifier.height(10.dp))
        Box(GlanceModifier.fillMaxWidth().height(1.dp).background(ColorProvider(Color(0x26FFFFFF)))) {}
        Spacer(GlanceModifier.height(10.dp))

        if (!snap.paired) {
            Text(
                text = "Pair with your computer to start live captions from here.",
                style = TextStyle(color = paperDim, fontSize = 13.sp),
                maxLines = if (isLarge) 3 else 2,
            )
        } else if (snap.recording) {
            val shown = if (isLarge) snap.lines.takeLast(3) else snap.lines.takeLast(1)
            if (shown.isEmpty()) {
                Text("Listening…", style = TextStyle(color = paperDim, fontSize = 14.sp), maxLines = 1)
            } else {
                for (line in shown) {
                    Text(
                        text = line,
                        style = TextStyle(color = paper, fontSize = if (isLarge) 15.sp else 14.sp),
                        maxLines = if (isLarge) 2 else 2,
                    )
                    if (isLarge) Spacer(GlanceModifier.height(6.dp))
                }
            }
        } else {
            if (snap.lastTitle.isEmpty()) {
                Text("Ready when you are", style = TextStyle(color = paper, fontSize = 15.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.height(2.dp))
                Text("Tap Start to capture live captions.", style = TextStyle(color = paperDim, fontSize = 12.sp), maxLines = 1)
            } else {
                Text("LAST MEETING", style = TextStyle(color = paperDim, fontSize = 10.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.height(2.dp))
                Text(snap.lastTitle, style = TextStyle(color = paper, fontSize = 15.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                if (snap.lastMeta.isNotEmpty()) {
                    Text(snap.lastMeta, style = TextStyle(color = paperDim, fontSize = 12.sp), maxLines = 1)
                }
                if (isLarge && snap.lines.isNotEmpty()) {
                    Spacer(GlanceModifier.height(8.dp))
                    for (line in snap.lines.takeLast(2)) {
                        Text(line, style = TextStyle(color = paperDim, fontSize = 13.sp), maxLines = 2)
                        Spacer(GlanceModifier.height(4.dp))
                    }
                }
            }
        }
    }
}
