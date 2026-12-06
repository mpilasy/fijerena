package org.njarasoa.fijerena.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.njarasoa.fijerena.BuildConfig
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.deviceinfo.DeviceInfoAction
import org.njarasoa.fijerena.core.ui.deviceinfo.DeviceInfoSection
import org.njarasoa.fijerena.core.ui.speedtest.rememberSpeedTestController
import org.njarasoa.fijerena.core.ui.speedtest.speedTestDialogSpec
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.viewmodels.DeviceInfoViewModel
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.TvIcon
import org.njarasoa.fijerena.ui.components.TvScreenHeader
import org.njarasoa.fijerena.ui.components.buttons.TvIconAction
import org.njarasoa.fijerena.ui.components.cards.TvCard
import org.njarasoa.fijerena.ui.components.cards.TvCardLooks
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.components.rail.leftToRail
import org.njarasoa.fijerena.ui.theme.LocalUiScale
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.scaled

/**
 * Settings → About → Device info on TV. Each section is one focus stop so the D-pad scrolls
 * through them, as on Diagnostics. A row with an action (the connection's speed test) has its
 * icon in the slot at the right of its section, on the row's line: Right reaches it. Clear Image
 * Cache is in Admin → This Device → Danger Zone. See the device info screen plan.
 */
@Composable
fun DeviceInfoScreen() {
    val context = LocalContext.current
    val viewModel: DeviceInfoViewModel =
        viewModel { DeviceInfoViewModel(context.applicationContext, BuildConfig.GIT_HASH, BuildConfig.BUILD_TIME) }
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    val actionFocus = remember { DeviceInfoAction.entries.associateWith { FocusRequester() } }
    var speedTesting by remember { mutableStateOf(false) }
    var backToAction by remember { mutableStateOf<DeviceInfoAction?>(null) }

    // Once the speed test closes, focus goes back to the action that opened it.
    LaunchedEffect(speedTesting) {
        val back = backToAction
        if (!speedTesting && back != null) {
            actionFocus.getValue(back).requestFocusWithRetry()
            backToAction = null
        }
    }

    DeviceInfoContent(
        sections = sections,
        failed = failed,
        onRefresh = viewModel::reload,
        onAction = { action ->
            when (action) {
                DeviceInfoAction.SPEED_TEST -> speedTesting = true
            }
        },
        actionFocus = actionFocus,
    )

    if (speedTesting) {
        TvSpeedTestDialog(
            onDismiss = {
                backToAction = DeviceInfoAction.SPEED_TEST
                speedTesting = false
            },
        )
    }
}

/**
 * The page without its view model, for the focus test. A section's action sits at the end of its
 * row, inside the card, and takes the section's focus stop; its focused label grows to the left over
 * the row's empty end, so it stays inside the card.
 */
@Composable
internal fun DeviceInfoContent(
    sections: List<DeviceInfoSection>?,
    failed: Boolean,
    onRefresh: () -> Unit,
    onAction: (DeviceInfoAction) -> Unit,
    actionFocus: Map<DeviceInfoAction, FocusRequester>,
) {
    val scale = LocalUiScale.current

    // Entry focus on the first section, or Refresh when none loaded; else the screen opened with nothing
    // focused. Once, when the sections first load (or fail).
    val firstSectionFocus = remember { FocusRequester() }
    val refreshFocus = remember { FocusRequester() }
    val loadedOnce = sections != null || failed
    LaunchedEffect(loadedOnce) {
        if (loadedOnce) {
            if (sections.isNullOrEmpty()) {
                refreshFocus.requestFocusWithRetry()
            } else {
                firstSectionFocus.requestFocusWithRetry(
                    fallback = refreshFocus,
                )
            }
        }
    }

    // The header stays above the list: what scrolls up goes under the header, not under the clock.
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.tvSafeMarginHorizontal, vertical = Spacing.tvSafeMarginVertical),
    ) {
        TvScreenHeader(title = stringResource(R.string.device_info_title)) {
            TvIconAction(
                onClick = onRefresh,
                icon = CinemaIcons.Refresh,
                label = stringResource(R.string.common_refresh),
                modifier = Modifier.focusRequester(refreshFocus),
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            // Room for the focus scale of the first and last item.
            contentPadding = PaddingValues(vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md.scaled(scale)),
        ) {
            item {
                CinemaText(
                    stringResource(R.string.device_info_desc),
                    role = TextRole.Body,
                    tone = TextTone.Secondary,
                )
            }
            if (failed) {
                item {
                    CinemaText(
                        stringResource(R.string.device_info_load_failed),
                        role = TextRole.Body,
                        tone = TextTone.Danger,
                    )
                }
            }
            itemsIndexed(sections.orEmpty()) { index, section ->
                val action = section.rows.firstNotNullOfOrNull { it.action }
                val cardFocus = if (index == 0) firstSectionFocus else remember { FocusRequester() }
                val actionRequester = action?.let { actionFocus.getValue(it) }
                // Closed at first; the state is saved, so a recreate keeps what was opened.
                var expanded by rememberSaveable(section.title) { mutableStateOf(false) }
                // A card that opens and closes its rows, so each section takes D-pad focus (and the list scrolls to
                // it). An open section's action is a second stop, under the card's title.
                TvCard(
                    onClick = { expanded = !expanded },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(cardFocus)
                            // An open section's action is below its title: Down goes to it, Up comes back.
                            .then(
                                if (expanded && actionRequester != null) {
                                    Modifier.focusProperties { down = actionRequester }
                                } else {
                                    Modifier
                                },
                            ).leftToRail(),
                    look = TvCardLooks.infoBlock(),
                ) {
                    Column(
                        Modifier.padding(Spacing.md.scaled(scale)),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs.scaled(scale)),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CinemaText(
                                stringResource(section.title),
                                role = TextRole.Heading,
                                tone = TextTone.Primary,
                                modifier = Modifier.weight(1f),
                            )
                            TvIcon(
                                imageVector = if (expanded) CinemaIcons.ExpandLess else CinemaIcons.ExpandMore,
                                contentDescription =
                                    stringResource(if (expanded) R.string.settings_section_hide else R.string.settings_section_show),
                                tone = TextTone.Primary,
                            )
                        }
                        if (expanded) {
                            section.rows.forEach { row ->
                                Box {
                                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md.scaled(scale))) {
                                        CinemaText(
                                            row.label.asString(),
                                            modifier = Modifier.weight(LABEL_WEIGHT),
                                            role = TextRole.Body,
                                            tone = TextTone.Secondary,
                                        )
                                        CinemaText(
                                            row.value.asString(),
                                            modifier = Modifier.weight(VALUE_WEIGHT),
                                            role = TextRole.Body,
                                            tone = TextTone.Primary,
                                        )
                                    }
                                    row.action?.let { rowAction ->
                                        // Over the row's end, centred on its line, so the row keeps the size and
                                        // columns of the others. The focused label grows to the left, inside the card.
                                        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                                            TvIconAction(
                                                onClick = { onAction(rowAction) },
                                                icon = actionIcon(rowAction),
                                                label = stringResource(actionLabel(rowAction)),
                                                modifier =
                                                    Modifier
                                                        .wrapContentSize(Alignment.CenterEnd, unbounded = true)
                                                        .focusRequester(actionFocus.getValue(rowAction))
                                                        .focusProperties { up = cardFocus }
                                                        .leftToRail(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun actionLabel(action: DeviceInfoAction): Int =
    when (action) {
        DeviceInfoAction.SPEED_TEST -> R.string.device_info_speed_test
    }

@Composable
private fun actionIcon(action: DeviceInfoAction) =
    when (action) {
        DeviceInfoAction.SPEED_TEST -> CinemaIcons.Speed
    }

/** The internet speed test (Device Info's connection row): it starts at once, or after a confirmation on mobile data; closing it stops it. */
@Composable
private fun TvSpeedTestDialog(onDismiss: () -> Unit) {
    val controller = rememberSpeedTestController()
    val spec = speedTestDialogSpec(controller, onDismiss)
    CinemaAlertDialog(
        onDismissRequest = {
            controller.stop()
            onDismiss()
        },
        title = spec.title,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                spec.lines.forEach { CinemaText(it, role = TextRole.Body, tone = TextTone.Primary) }
                spec.details.forEach { CinemaText(it, role = TextRole.Caption, tone = TextTone.Secondary) }
            }
        },
        main = spec.main,
        cancel = spec.button,
    )
}

private const val LABEL_WEIGHT = 0.4f
private const val VALUE_WEIGHT = 0.6f
