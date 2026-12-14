package io.github.kanylbullen.tung.wear.ui

import io.github.kanylbullen.tung.core.WeightUnit
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import io.github.kanylbullen.tung.core.RulerScale
import io.github.kanylbullen.tung.core.WEIGHT_RULER
import io.github.kanylbullen.tung.wear.AdjustField
import io.github.kanylbullen.tung.wear.R
import io.github.kanylbullen.tung.wear.RotaryStepper
import kotlin.math.roundToInt

/**
 * Weight or reps for one set. The bezel or crown steps the value (the local
 * step of [weightScale], the exercise's weight ruler, or one rep) with a tick
 * of haptics per step; −/+ do the same. Done sends it to the phone; a swipe back leaves it unchanged.
 * A weight is in [unit] throughout ([initial], the steps, what [onDone] gets); the caller converts.
 */
@Composable
fun AdjustScreen(
    field: AdjustField,
    initial: Double,
    weightScale: RulerScale = WEIGHT_RULER,
    unit: WeightUnit = WeightUnit.KG,
    onDone: (Double) -> Unit,
) {
    // Keyed on the unit: if the phone switches it while the screen is open, the value starts again
    // in the new unit rather than being read in it.
    var value by rememberSaveable(unit) { mutableDoubleStateOf(initial) }
    val stepper = remember { RotaryStepper() }
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    // Sized by the screen, not the font scale: the row of −, the number and + must fit across the circle.
    val diameter = screenDiameter()
    val button = diameter * 0.21f
    val valueSize = with(LocalDensity.current) { (diameter * 0.15f).toSp() }

    fun step(steps: Int) {
        val next = field.step(value, steps, weightScale, unit)
        if (next != value) {
            value = next
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                val steps = stepper.feed(event.verticalScrollPixels)
                if (steps != 0) step(steps)
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(if (field == AdjustField.Weight) R.string.input_weight_title else R.string.input_reps_title),
                color = TungColors.muted,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(diameter * 0.02f)) {
                val minusDescription = when (field) {
                    AdjustField.Weight -> stepDescription(if (unit == WeightUnit.LB) R.plurals.input_minus_weight_lb else R.plurals.input_minus_weight, field.stepBelow(value, weightScale))
                    AdjustField.Reps -> stringResource(R.string.input_minus_reps)
                }
                val plusDescription = when (field) {
                    AdjustField.Weight -> stepDescription(if (unit == WeightUnit.LB) R.plurals.input_plus_weight_lb else R.plurals.input_plus_weight, field.stepAbove(value, weightScale))
                    AdjustField.Reps -> stringResource(R.string.input_plus_reps)
                }
                Button(
                    onClick = { step(-1) },
                    enabled = field.canStepDown(value),
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.size(button).semantics { contentDescription = minusDescription },
                ) { Text(stringResource(R.string.input_minus), style = numberStyle(24.sp)) }
                Text(
                    text = if (field == AdjustField.Weight) localNumber(value) else value.roundToInt().toString(),
                    style = numberStyle(valueSize),
                    maxLines = 1,
                )
                Button(
                    onClick = { step(1) },
                    enabled = field.canStepUp(value, unit),
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.size(button).semantics { contentDescription = plusDescription },
                ) { Text(stringResource(R.string.input_plus), style = numberStyle(24.sp)) }
            }
            Text(
                text = stringResource(
                    when {
                        field == AdjustField.Reps -> R.string.unit_reps
                        unit == WeightUnit.LB -> R.string.unit_lb
                        else -> R.string.unit_kg
                    },
                ),
                color = TungColors.muted,
                style = MaterialTheme.typography.caption1,
            )
            // Not full width: low on a round screen, a full-width chip's ends would leave the circle.
            Chip(
                label = { Text(stringResource(R.string.input_done), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                onClick = { onDone(value) },
                colors = accentChipColors(),
                modifier = Modifier.width(diameter * 0.55f).padding(top = 6.dp),
            )
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

/** "Increase by 2.5 kilos", "Increase by 5 pounds": the step at the current value, as on the phone. */
@Composable
private fun stepDescription(plurals: Int, step: Double): String {
    val text = localNumber(step)
    return pluralStringResource(plurals, if (step == 1.0) 1 else 2, text)
}
