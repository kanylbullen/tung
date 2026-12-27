## Design: the numbers are the content

The app is used with one hand, between sets, in poor light, with tired eyes.
Weight and reps are the only things that matter; everything else is scenery.

- Set rows: numbers ~28sp, bold, tabular (`tnum`). Input sheet: 96sp.
- One bold move: the input sheet (huge number, thumb-sized −/+, "Done").
  The rest is calm — no cards in cards, no icons that do nothing, no
  dividers where space is enough, no all-caps labels, no illustrations.
- One corner radius: 12dp (`TungCorner`) on buttons, sheets and dialogs. 0 on list rows.
- Motion only in response to an action (the check fills, the sheet slides up).
- The screen is kept on during the active workout (`KeepScreenOn()`: `view.keepScreenOn` on Android, `idleTimerDisabled` on iOS).
- Dark/light follows the system. Dynamic colours are **off**.
- Typeface: Archivo (variable, OFL) — one family.

The ruler under the big number (`RulerPicker`, scale in `core/Ruler.kt`) is
the same gesture as a slider with usable precision. Its scale is piecewise
(`RulerScale` = a list of `RulerSegment(from, step, labelEvery)`): weight has
a tick every 1 kg from 0 to 30 kg (labelled every 5), then every 2.5 kg up to
500 kg (labelled every 10); reps a tick every rep from 0 to 100 (labelled
every 5). **A dumbbell exercise has half kilos** (issue #250): its scale,
`DUMBBELL_WEIGHT_RULER`, has a tick every 0.5 kg up to
`DUMBBELL_HALF_KILOS_UP_TO` (20 kg), then goes on as the weight ruler (1 kg
to 30, 2.5 kg to 500), with the same labels and the same 10 kg tap. Core's
`weightRulerFor(equipment, unit)` picks the scale from `Exercise.equipment`
(in pounds `LB_WEIGHT_RULER` or `LB_DUMBBELL_WEIGHT_RULER`, see "Weight unit"), and
the phone's sheet (`ActiveExerciseUi.equipment`), the watch's adjust screen
(`WatchExercise.equipment`, additive: an older phone leaves it out and the
watch steps as before) and the web's sheet (`ExerciseView.equipment`) all
pass it to the ruler and to `stepWeight(value, steps, scale)`. Kettlebells
(2 or 4 kg apart) and cable stacks keep the ordinary scale. Every tick has the same width on screen, so the ruler's position is
in ticks and maps linearly to the value within a segment. A fixed accent line
sits in the centre; horizontal drag only, so vertical swipes still reach the
sheet. Dragging moves the big number live, one `CLOCK_TICK` haptic per step;
release snaps to the nearest tick and a fling decelerates onto one (the decay
runs in tick space). A **tap** (press and lift within the touch slop) jumps to
`RulerScale.jumpTarget` for the value under the finger: the nearest 10 kg, or
the nearest 5 reps, and exactly between two, the one nearer the current value.
**−/+ follow the local step** (`stepUp`/`stepDown`, via `core.stepWeight`):
1 kg below 30, 2.5 kg from 30 up, so 29 → 30 → 32.5 and back (a dumbbell's
0.5 kg below 20, 19.5 → 20 → 21); an off-grid
value goes to the next point on the grid, and past 500 the 2.5 kg step carries
on to 999. Each shows that step in a small muted line under its sign
("0.5 kg", "1 kg", "2.5 kg", `input_step_weight`, issue #229; the reps sheet has
none, its step is always one), and its screen-reader description names it
too. **Typing wins:** typing or −/+ moves the ruler to the
value (between ticks if off the grid, pinned at the end if past it), and the
ruler never writes back what was typed; only a drag or a tap writes, always on
the grid. "Apply to all sets" is a switch in the sheet, off every time it opens,
shown only when another un-ticked set of the exercise exists. With it on,
Done writes the value to the edited set and to every un-ticked set of that
exercise (`WorkoutRepository.update…ForOpenSets`); ticked sets stay as
logged. Weight and reps are applied independently.

| Token | Dark | Light | Used for |
|---|---|---|---|
| background | `#1A1D21` | `#F6F6F4` | Background, list rows |
| raised | `#23272D` | `#FFFFFF` | Sheets, dialogs, bottom bar, secondary button |
| border | `#2F343B` | `#E2E1DC` | Borders, swipe background |
| text | `#ECE7DD` (chalk) | `#1A1D21` | Primary text |
| muted | `#9AA0A6` | `#5F6368` | Muted text, "Last:" |
| accent | `#F2C230` | `#B98900` | Fill: primary button, ticked set |
| accentText | `#F2C230` | `#8A6500` | Accent as text: "New record", "Finish workout" |
| danger | `#C9413A` | `#B3261E` | Fill only, white on it: the Delete a swipe reveals behind a set row |

Contrast (WCAG): chalk/graphite 13.8:1, yellow/graphite 10.1:1, muted/graphite
6.4:1, muted/raised 5.7:1. In light mode `#B98900` only reaches 3.2:1 against
white, so it is used only as a fill (dark text on it: 5.4:1); as text,
`#8A6500` is used (4.9:1 against `#F6F6F4`).

Copy (English, and the same in each translation): active voice, only the first
letter capitalised. Buttons say what happens ("Start workout", "Add exercise",
"Save"). Errors say what happened and what to do, without "oops".

