package io.github.kanylbullen.tung.ui.workout

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kanylbullen.tung.ui.resources.*
import io.github.kanylbullen.tung.core.RulerScale
import io.github.kanylbullen.tung.ui.common.PrimaryButton
import io.github.kanylbullen.tung.ui.common.SecondaryButton
import io.github.kanylbullen.tung.ui.theme.Tung
import io.github.kanylbullen.tung.ui.theme.TungCorner

/** Everything that differs between editing a weight and editing reps. */
data class NumberInputSpec(
    val title: String,
    val unit: String,
    val initialText: String,
    val keyboardType: KeyboardType,
    val fieldDescription: String,
    /** What − does, for screen readers, given the current text: the step can depend on the value. */
    val minusDescription: @Composable (text: String) -> String,
    /** What + does, for screen readers, given the current text. */
    val plusDescription: @Composable (text: String) -> String,
    val hint: String,
    val errorText: String,
    val doneText: String,
    val minusText: String,
    val plusText: String,
    /** Shown small under − for the current text, "1 kg" or "2.5 kg" (#229); null shows nothing. */
    val minusLabel: @Composable (text: String) -> String? = { null },
    /** Shown small under + for the current text. */
    val plusLabel: @Composable (text: String) -> String? = { null },
    /** Is the text a valid value? */
    val isValid: (String) -> Boolean,
    /** Text after one −/+ press (steps = -1 or 1). */
    val step: (text: String, steps: Int) -> String,
    /** Strips characters that can never be part of a value. */
    val sanitize: (String) -> String,
    /** The ruler under the number: its steps and range. */
    val ruler: RulerScale,
    /** The text as a number for the ruler, or null when it is not one. */
    val toValue: (String) -> Double?,
    /** A value on the ruler as text: what a drag writes into the field, and the tick labels. */
    val fromValue: (Double) -> String,
    val rulerDescription: String,
    /** What the ruler points at, for screen readers: "82.5 kilos". */
    val rulerState: @Composable (Double) -> String,
)

/** One tab of a [TabbedNumberInputSheet]: its label and the value it edits. */
data class InputTab(val label: String, val spec: NumberInputSpec)

/**
 * The signature of the app: one enormous number, a ruler to drag it, two
 * thumb-sized buttons and a "done". The number itself is the text field — tap
 * it to type. A single value; [TabbedNumberInputSheet] edits several.
 *
 * [showApplyToAll] adds the "Apply to all sets" switch; it starts off every
 * time the sheet opens, and its state is handed to [onConfirm]. [aboveDone]
 * is a row of the caller's above Done (the first-time flow's set count).
 */
@Composable
fun NumberInputSheet(
    spec: NumberInputSpec,
    onDismiss: () -> Unit,
    onConfirm: (text: String, applyToAll: Boolean) -> Unit,
    showApplyToAll: Boolean = false,
    aboveDone: (@Composable () -> Unit)? = null,
) = TabbedNumberInputSheet(
    tabs = listOf(InputTab(spec.title, spec)),
    onDismiss = onDismiss,
    onConfirm = { texts, _, applyToAll -> onConfirm(texts[0], applyToAll) },
    showApplyToAll = showApplyToAll,
    aboveDone = aboveDone,
)

/**
 * The input sheet over several values, one tab each (issue #281: a set's
 * weight and reps, switched without leaving the sheet). With one tab it is
 * [NumberInputSheet]: the title instead of the tab row.
 *
 * Switching writes nothing: each tab keeps its text, and [onConfirm] gets
 * every tab's text with the tabs that were shown ([initialTab] and any switched
 * to), so a caller writes only those. A tab cannot be left while its text is
 * invalid, so every other tab's text is always a valid value.
 *
 * [onLog] (issue #200): during a workout "Done" read as if it logged the set,
 * so a sheet for an un-ticked set has two buttons instead, a secondary
 * "Save" that only writes ([onConfirm]) and a primary "Log set" that writes
 * and logs ([onLog]). [logBlockedBy] names the tab whose value stops the set
 * from being logged (no reps): on that tab "Log set" is off, on another it
 * goes to that tab instead of logging.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabbedNumberInputSheet(
    tabs: List<InputTab>,
    onDismiss: () -> Unit,
    onConfirm: (texts: List<String>, shown: Set<Int>, applyToAll: Boolean) -> Unit,
    initialTab: Int = 0,
    showApplyToAll: Boolean = false,
    aboveDone: (@Composable () -> Unit)? = null,
    onLog: ((texts: List<String>, shown: Set<Int>, applyToAll: Boolean) -> Unit)? = null,
    logBlockedBy: (texts: List<String>) -> Int? = { null },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fields = remember {
        tabs.map { mutableStateOf(TextFieldValue(it.spec.initialText, TextRange(it.spec.initialText.length))) }
    }
    var selected by remember { mutableIntStateOf(initialTab) }
    var shown by remember { mutableStateOf(setOf(initialTab)) }
    var applyToAll by remember { mutableStateOf(false) }
    val spec = tabs[selected].spec
    var field by fields[selected]
    val texts = fields.map { it.value.text }
    val valid = tabs.indices.all { tabs[it].spec.isValid(texts[it]) }
    val confirm = { if (valid) onConfirm(texts, shown, applyToAll) }
    val select = { tab: Int ->
        if (tab != selected && spec.isValid(field.text)) {
            selected = tab
            shown = shown + tab
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = TungCorner,
        containerColor = Tung.colors.raised,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (tabs.size == 1) {
                Text(spec.title, style = MaterialTheme.typography.titleMedium, color = Tung.colors.muted)
            } else {
                InputTabRow(tabs, selected, canLeave = spec.isValid(field.text), onSelect = select)
            }
            // Keyed on the tab: the ruler and the tap handling start over for each value.
            key(selected) {
                // Tapping the number selects all of it, so typing replaces the value instead of
                // appending to it (#7). The text field places the caret itself after a tap, so
                // the tap is noted here and that caret move is turned into a select-all.
                var focused by remember { mutableStateOf(false) }
                var tapped by remember { mutableStateOf(false) }
                val fieldValid = spec.isValid(field.text)
                BasicTextField(
                    value = field,
                    onValueChange = { new ->
                        field = if (tapped && new.text == field.text) {
                            new.selectAll()
                        } else {
                            new.copy(text = spec.sanitize(new.text))
                        }
                        tapped = false
                    },
                    singleLine = true,
                    textStyle = Tung.numbers.huge.copy(color = Tung.colors.text, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(Tung.colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = spec.keyboardType, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .onFocusChanged { state ->
                            if (state.hasFocus && !focused) field = field.selectAll()
                            focused = state.hasFocus
                        }
                        .pointerInput(Unit) {
                            // Initial pass: seen before the text field handles the same tap.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (waitForUpOrCancellation(PointerEventPass.Initial) != null) tapped = true
                            }
                        }
                        .semantics { contentDescription = spec.fieldDescription },
                )
                Text(spec.unit, style = MaterialTheme.typography.titleLarge, color = Tung.colors.muted)
                Spacer(Modifier.height(8.dp))
                RulerPicker(
                    scale = spec.ruler,
                    value = spec.toValue(field.text),
                    onValueChange = { value ->
                        tapped = false
                        field = spec.fromValue(value).let { TextFieldValue(it, TextRange(it.length)) }
                    },
                    tickLabel = spec.fromValue,
                    description = spec.rulerDescription,
                    stateDescriptionOf = spec.rulerState,
                    modifier = Modifier.fullBleed(20.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (fieldValid) spec.hint else spec.errorText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (fieldValid) Tung.colors.muted else Tung.colors.text,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StepButton(spec.minusText, spec.minusDescription(field.text), Modifier.weight(1f), label = spec.minusLabel(field.text)) {
                        tapped = false
                        field = spec.step(field.text, -1).let { TextFieldValue(it, TextRange(it.length)) }
                    }
                    StepButton(spec.plusText, spec.plusDescription(field.text), Modifier.weight(1f), label = spec.plusLabel(field.text)) {
                        tapped = false
                        field = spec.step(field.text, 1).let { TextFieldValue(it, TextRange(it.length)) }
                    }
                }
            }
            if (showApplyToAll) {
                Spacer(Modifier.height(8.dp))
                ApplyToAllRow(checked = applyToAll, onCheckedChange = { applyToAll = it })
                Spacer(Modifier.height(8.dp))
            } else {
                Spacer(Modifier.height(16.dp))
            }
            if (aboveDone != null) {
                aboveDone()
                Spacer(Modifier.height(16.dp))
            }
            if (onLog == null) {
                PrimaryButton(text = spec.doneText, onClick = confirm, enabled = valid)
            } else {
                val blockedBy = logBlockedBy(texts)
                val canLog = valid && blockedBy != selected
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton(
                        text = stringResource(Res.string.input_save),
                        onClick = confirm,
                        enabled = valid,
                        modifier = Modifier.weight(1f),
                        containerColor = Tung.colors.background,
                    )
                    PrimaryButton(
                        text = stringResource(Res.string.input_log_set),
                        onClick = {
                            when {
                                !canLog -> Unit
                                blockedBy != null -> select(blockedBy)
                                else -> onLog(texts, shown, applyToAll)
                            }
                        },
                        enabled = canLog,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * The tabs' labels in a row, the chosen one in the text colour over a 3 dp
 * accent bar (the current set's mark), the others muted. Each is a tab to a
 * screen reader. A tab cannot be chosen while the shown value is invalid.
 */
@Composable
private fun InputTabRow(tabs: List<InputTab>, selected: Int, canLeave: Boolean, onSelect: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isSelected,
                        enabled = isSelected || canLeave,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
            ) {
                Text(
                    tab.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) Tung.colors.text else Tung.colors.muted,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(if (isSelected) Tung.colors.accent else Tung.colors.border),
                )
            }
        }
    }
}

private fun TextFieldValue.selectAll() = copy(selection = TextRange(0, text.length))

/** Widens a child of a column padded by [padding] on each side back to the full width of the sheet. */
private fun Modifier.fullBleed(padding: Dp) = layout { measurable, constraints ->
    val extra = (padding * 2).roundToPx()
    val width = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
private fun ApplyToAllRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.input_apply_all),
            style = MaterialTheme.typography.bodyLarge,
            color = Tung.colors.text,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Tung.colors.onAccent,
                checkedTrackColor = Tung.colors.accent,
                checkedBorderColor = Tung.colors.accent,
                uncheckedThumbColor = Tung.colors.muted,
                uncheckedTrackColor = Tung.colors.background,
                uncheckedBorderColor = Tung.colors.muted,
            ),
        )
    }
}

@Composable
fun StepButton(
    symbol: String,
    description: String,
    modifier: Modifier,
    fontSize: TextUnit = 56.sp,
    /** A small muted line under the symbol: how much one press changes the value. */
    label: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = TungCorner,
        color = Tung.colors.background,
        contentColor = Tung.colors.text,
        // At least 96 dp, taller when a large font scale needs room for the sign and its step line.
        modifier = modifier
            .heightIn(min = 96.dp)
            .semantics { contentDescription = description },
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp),
        ) {
            Text(symbol, fontSize = fontSize, fontWeight = FontWeight.Bold, style = Tung.numbers.set)
            if (label != null) {
                Text(label, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Tung.colors.muted)
            }
        }
    }
}
