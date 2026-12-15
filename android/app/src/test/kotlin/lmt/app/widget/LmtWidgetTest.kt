package lmt.app.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import org.junit.Test

class LmtWidgetTest {
    @Test fun smallWidgetShowsReadyAndStartButton() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(LmtWidget.SMALL)
        val snap = WidgetSnapshot(paired = true, computerName = "sayyaku-cachy", connected = true, recording = false)
        provideComposable { LmtWidgetContent(snap, LmtWidget.SMALL) }

        onNode(hasText("Ready")).assertExists()
        onNode(hasText("Start")).assertExists()
        onNode(hasContentDescription("Start live captions")).assertExists()
    }

    @Test fun smallWidgetShowsLiveAndStopButtonWhenRecording() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(LmtWidget.SMALL)
        val snap = WidgetSnapshot(paired = true, computerName = "sayyaku-cachy", connected = true, recording = true)
        provideComposable { LmtWidgetContent(snap, LmtWidget.SMALL) }

        onNode(hasText("Live")).assertExists()
        onNode(hasText("Stop")).assertExists()
        onNode(hasContentDescription("Stop live captions")).assertExists()
    }

    @Test fun mediumWidgetShowsLastMeetingWhenIdle() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(LmtWidget.MEDIUM)
        val snap = WidgetSnapshot(
            paired = true, computerName = "sayyaku-cachy", connected = true, recording = false,
            lastTitle = "Japanese N5 Class", lastMeta = "Today · 45 min",
        )
        provideComposable { LmtWidgetContent(snap, LmtWidget.MEDIUM) }

        onNode(hasText("sayyaku-cachy")).assertExists()
        onNode(hasText("READY")).assertExists()
        onNode(hasText("Start")).assertExists()
        onNode(hasText("LAST MEETING")).assertExists()
        onNode(hasText("Japanese N5 Class")).assertExists()
        onNode(hasText("Today · 45 min")).assertExists()
    }

    @Test fun mediumWidgetShowsNotPairedGuidance() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(LmtWidget.MEDIUM)
        val snap = WidgetSnapshot(paired = false)
        provideComposable { LmtWidgetContent(snap, LmtWidget.MEDIUM) }

        onNode(hasText("Live Transcriber")).assertExists()
        onNode(hasText("NOT PAIRED")).assertExists()
        onNode(hasContentDescription("Pair live captions")).assertExists()
        onNode(hasText("Pair with your computer to start live captions from here.")).assertExists()
    }

    @Test fun largeWidgetShowsMultipleLiveCaptionLines() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(300.dp, 220.dp))
        val snap = WidgetSnapshot(
            paired = true, computerName = "sayyaku-cachy", connected = true, recording = true,
            lines = listOf(
                "Minggu depan kita ulangi bab empat.",
                "電子処方箋トラブルで使えない",
                "Let's check the pull request after lunch.",
            ),
        )
        provideComposable { LmtWidgetContent(snap, DpSize(300.dp, 220.dp)) }

        onNode(hasText("LIVE")).assertExists()
        onNode(hasText("Stop")).assertExists()
        onNode(hasText("Minggu depan kita ulangi bab empat.")).assertExists()
        onNode(hasText("電子処方箋トラブルで使えない")).assertExists()
        onNode(hasText("Let's check the pull request after lunch.")).assertExists()
    }
}
