package im.kaiye.vocalab.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.audio.*
import im.kaiye.vocalab.ui.VocaLabViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal fun VocaLabViewModel.listeningBlocked() =
    dailyShadowRecordingActive.value || dailyRetellRecordingActive.value ||
        accentRecordingActive.value || dialogueRecordingActive.value ||
        drillRecordingActive.value || showLiveDialogue.value || playingAudioKey.value != null

private fun VocaLabViewModel.targetNow(route: ListeningSource?, last: ListeningSource?): ListeningTarget? {
    val ear = earTrainingState.value
    val daily = dailyPassageState.value
    return listeningTarget(
        route, last, ear.isPlaying, ear.status == EarTrainingPlaybackStatus.PAUSED,
        daily.isPlaying, daily.isPaused, daily.totalSentences > 0, listeningBlocked()
    )
}

// Keep word and progress updates out of the activity scaffold.
@Composable
internal fun rememberListeningTarget(vm: VocaLabViewModel, route: ListeningSource?): ListeningTarget? {
    var last by rememberSaveable { mutableStateOf<ListeningSource?>(null) }
    val ear by remember(vm) {
        vm.earTrainingState.map { it.status }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(vm.earTrainingState.value.status)
    val daily by remember(vm) {
        vm.dailyPassageState.map { Triple(it.isPlaying, it.isPaused, it.totalSentences > 0) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(Triple(false, false, false))
    val shadow by vm.dailyShadowRecordingActive.collectAsStateWithLifecycle()
    val retell by vm.dailyRetellRecordingActive.collectAsStateWithLifecycle()
    val accent by vm.accentRecordingActive.collectAsStateWithLifecycle()
    val dialogue by vm.dialogueRecordingActive.collectAsStateWithLifecycle()
    val drill by vm.drillRecordingActive.collectAsStateWithLifecycle()
    val live by vm.showLiveDialogue.collectAsStateWithLifecycle()
    val other by vm.playingAudioKey.collectAsStateWithLifecycle()
    val target = listeningTarget(
        route, last, ear == EarTrainingPlaybackStatus.PLAYING, ear == EarTrainingPlaybackStatus.PAUSED,
        daily.first, daily.second, daily.third, shadow || retell || accent || dialogue || drill || live || other != null
    )
    LaunchedEffect(target) { if (target?.playing == true) last = target.source }
    return target
}

@Composable
internal fun ListeningShortcut(
    vm: VocaLabViewModel, target: ListeningTarget, onExpand: () -> Unit, modifier: Modifier
) {
    val daily = target.source == ListeningSource.DAILY
    ListeningPill(target, modifier) {
        if (vm.targetNow(target.source, null) == target) {
            when {
                target.playing -> onExpand()
                daily -> vm.toggleDailyPassagePlayPause()
                else -> vm.resumeEarTraining()
            }
        }
    }
}

@Composable
internal fun ListeningPill(target: ListeningTarget, modifier: Modifier, onClick: () -> Unit) {
    val action = if (target.playing) "展开" else "播放"
    FilledTonalButton(
        modifier = modifier.heightIn(min = 48.dp).testTag("listening_shortcut"),
        contentPadding = PaddingValues(horizontal = 14.dp),
        elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 4.dp),
        onClick = onClick
    ) {
        Icon(if (target.playing) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, null)
        Text(action + target.source.title, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ListeningPlayer(vm: VocaLabViewModel, target: ListeningTarget, collapse: () -> Unit) {
    val daily = target.source == ListeningSource.DAILY
    val ear by vm.earTrainingState.collectAsStateWithLifecycle()
    val passage by vm.dailyPassageState.collectAsStateWithLifecycle()
    fun guarded(action: () -> Unit) {
        if (target.playing && vm.targetNow(null, null) == target &&
            (!daily || passage.passage?.id == vm.dailyPassageState.value.passage?.id)) action()
    }
    val status = if (daily) {
        val loading = if (passage.status == DailyPassagePlaybackStatus.LOADING) "准备中 · " else ""
        "${loading}第 ${passage.currentSentenceIndex + 1}/${passage.totalSentences} 句 · 已听 ${passage.completedPasses} 遍"
    } else "${ear.displayIndex}/${ear.totalCount} · ${earTrainingPlayerBarStatusText(ear)}"
    ListeningControls(
        target.source, status,
        if (daily) passage.hasPreviousSentence else ear.hasPrevious,
        if (daily) passage.hasNextSentence else ear.hasNext,
        if (daily) passage.passageProgress else earTrainingPlaylistProgress(ear),
        onPrevious = { guarded { if (daily) vm.previousDailyPassageSentence() else vm.previousEarTrainingPhrase() } },
        onNext = { guarded { if (daily) vm.nextDailyPassageSentence() else vm.nextEarTrainingPhrase() } },
        onPause = { guarded { if (daily) vm.pauseDailyPassagePlayback() else vm.pauseEarTraining() } },
        onCollapse = collapse,
        dailyOptions = if (daily) DailyOptions(
            passage.speed, passage.loopMode,
            { speed -> guarded { vm.setDailyPassageSpeed(speed) } },
            { loop -> guarded { vm.setDailyPassageLoopMode(loop) } },
            { guarded { vm.restartDailyPassage() } }
        ) else null
    )
}

internal data class DailyOptions(
    val speed: DailyPassageSpeed, val loop: DailyPassageLoopMode,
    val selectSpeed: (DailyPassageSpeed) -> Unit, val selectLoop: (DailyPassageLoopMode) -> Unit,
    val restart: () -> Unit
)

@Composable
internal fun ListeningControls(
    source: ListeningSource, status: String, previous: Boolean, next: Boolean, progress: Float,
    onPrevious: () -> Unit, onNext: () -> Unit, onPause: () -> Unit, onCollapse: () -> Unit,
    dailyOptions: DailyOptions?
) {
    val daily = source == ListeningSource.DAILY
    Column(Modifier.fillMaxWidth().testTag(if (daily) "daily_passage_player_card" else "ear_training_player_bar")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dailyOptions != null) {
                IconButton(dailyOptions.restart, Modifier.size(48.dp).testTag("daily_player_restart")) {
                    Icon(Icons.Rounded.Replay, "从头重听")
                }
            }
            Text(
                "${source.title} · $status", maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
                    .testTag(if (daily) "daily_player_sentence_counter" else "ear_training_player_bar_status")
            )
            IconButton(onCollapse, Modifier.size(48.dp).testTag("listening_collapse")) {
                Icon(Icons.Rounded.KeyboardArrowDown, "收起播放器，继续播放")
            }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
        ) {
            if (dailyOptions != null) SpeedMenu(dailyOptions, Modifier.weight(1f))
            IconButton(onPrevious, Modifier.size(48.dp).testTag(if (daily) "daily_player_prev" else "ear_training_prev_button"), enabled = previous) {
                Icon(Icons.Rounded.SkipPrevious, "上一句")
            }
            FilledIconButton(onPause, Modifier.size(48.dp).testTag(if (daily) "daily_player_play_pause" else "ear_training_play_pause_button"), shape = CircleShape) {
                Icon(Icons.Rounded.Pause, "暂停${source.title}")
            }
            IconButton(onNext, Modifier.size(48.dp).testTag(if (daily) "daily_player_next" else "ear_training_next_button"), enabled = next) {
                Icon(Icons.Rounded.SkipNext, "下一句")
            }
            if (dailyOptions != null) LoopMenu(dailyOptions, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SpeedMenu(options: DailyOptions, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        TextButton({ open = true }, Modifier.heightIn(min = 48.dp).testTag("daily_speed_selector")
            .semantics { contentDescription = "语速 ${options.speed.label}" }, contentPadding = PaddingValues(0.dp)) {
            Text(options.speed.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, { open = false }) {
            DailyPassageSpeed.entries.forEach { speed ->
                DropdownMenuItem(
                    text = { Text(speed.label) },
                    onClick = { open = false; options.selectSpeed(speed) },
                    modifier = Modifier.testTag("daily_speed_${speed.label.replace('.', '_')}"),
                    trailingIcon = { if (speed == options.speed) Icon(Icons.Rounded.CheckCircle, "已选") }
                )
            }
        }
    }
}

@Composable
private fun LoopMenu(options: DailyOptions, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        IconButton({ open = true }, Modifier.size(48.dp).testTag("daily_loop_selector")) {
            Icon(
                if (options.loop == DailyPassageLoopMode.SENTENCE_LOOP) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "播放方式，当前${options.loop.labelZh}",
                tint = if (options.loop == DailyPassageLoopMode.PASSAGE_ONCE) MaterialTheme.colorScheme.onSurfaceVariant
                       else MaterialTheme.colorScheme.primary
            )
        }
        DropdownMenu(open, { open = false }) {
            DailyPassageLoopMode.entries.forEach { loop ->
                DropdownMenuItem(
                    text = { Text(loop.labelZh) },
                    onClick = { open = false; options.selectLoop(loop) },
                    modifier = Modifier.testTag("daily_loop_${loop.name.lowercase()}"),
                    trailingIcon = { if (loop == options.loop) Icon(Icons.Rounded.CheckCircle, "已选") }
                )
            }
        }
    }
}
