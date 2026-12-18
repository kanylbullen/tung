package io.github.kanylbullen.tung.core.wear

import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.core.Equipment
import io.github.kanylbullen.tung.core.LoggedSet
import io.github.kanylbullen.tung.core.RestTimer
import io.github.kanylbullen.tung.core.RulerScale
import io.github.kanylbullen.tung.core.weightRulerFor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the phone and the watch say to each other over the Wearable Data Layer.
 * Both sides use these classes, so the JSON cannot drift apart.
 *
 * - Phone → watch: one DataItem at [WatchProtocol.STATE_PATH] holding a
 *   [WatchWorkoutState]. The Data Layer syncs and persists it, so the watch
 *   reads the latest state after reconnecting or restarting.
 * - Watch → phone: a message at [WatchProtocol.COMMAND_PATH] holding one
 *   [WatchCommand]. Messages are not queued; a send fails when the phone is
 *   out of reach.
 * - Watch → phone: an empty message at [WatchProtocol.SYNC_PATH] from a
 *   standalone (signed-in) watch whose sync has just carried changes up, so
 *   the phone syncs now instead of at its next periodic sync (issue #249).
 */
object WatchProtocol {
    /** DataItem path of the phone's state. */
    const val STATE_PATH = "/tung/active_workout"

    /** DataMap key under which [STATE_PATH] carries the JSON. */
    const val STATE_KEY = "json"

    /** Message path of the watch's commands. */
    const val COMMAND_PATH = "/tung/cmd"

    /**
     * Message path of a standalone watch's "sync now": no body. A phone that is
     * signed in syncs; one that is not, or an older one, ignores it. It never
     * carries data: what changed travels through the server, as always.
     */
    const val SYNC_PATH = "/tung/sync"

    /** Bumped when a change would make an older watch misread the state. */
    const val VERSION = 1

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encodeState(state: WatchWorkoutState): String = json.encodeToString(WatchWorkoutState.serializer(), state)

    fun decodeState(text: String): WatchWorkoutState = json.decodeFromString(WatchWorkoutState.serializer(), text)

    fun encodeCommand(command: WatchCommand): String = json.encodeToString(WatchCommand.serializer(), command)

    fun decodeCommand(text: String): WatchCommand = json.decodeFromString(WatchCommand.serializer(), text)
}

/**
 * The phone's picture of the workout in progress, as the watch shows it.
 * [workoutId] null means no workout is in progress; [routines] are what the
 * watch can start one from.
 */
@Serializable
data class WatchWorkoutState(
    val workoutId: String? = null,
    val startedAt: Long? = null,
    val exercises: List<WatchExercise> = emptyList(),
    /** The set "Log set" acts on, by the phone's rule (`core.currentSet`). */
    val currentSetId: String? = null,
    /** A running rest, or null. */
    val rest: WatchRest? = null,
    val routines: List<WatchRoutine> = emptyList(),
    /**
     * The tung-server the phone is signed in to, or null. A standalone watch
     * offers it as the server to link to, so the user never types a URL on
     * the wrist. Not a secret: the token is never in the Data Layer.
     */
    val serverUrl: String? = null,
    /**
     * The phone's default rest in seconds (Settings → Training), or null. A
     * standalone watch stores it as its own, since the setting is not synced
     * and the watch has no screen for it (#228). Additive: an older watch
     * ignores it, an older phone leaves it out.
     */
    val defaultRestSeconds: Int? = null,
    /**
     * The key of the unit the phone shows weights in (`WeightUnit.key`,
     * Settings → Training), or null for kilograms. The watch shows and steps
     * weights in it ([unit]) and a standalone watch stores it as its own, like
     * [defaultRestSeconds]; every weight on the wire stays in kilograms.
     * Additive: an older watch shows kilograms, an older phone leaves it out.
     */
    val weightUnit: String? = null,
    /** Epoch millis on the phone when this state was built. */
    val updatedAt: Long,
    val version: Int = WatchProtocol.VERSION,
    /** Who started the workout in progress (`core.StartedBy`), or null. Additive, like [WatchExercise.targetSets]. */
    val startedBy: String? = null,
    /**
     * With no [currentSetId] (every set ticked): the workout exercise the log
     * button's "Add set" adds to (`core.stickyAction`), else null. Additive:
     * an older watch ignores it, an older phone leaves it out.
     */
    val addSetWorkoutExerciseId: String? = null,
    /**
     * Exercises the watch may add to the workout, most recently trained
     * first, none already in it. Additive: an older watch ignores it, an
     * older phone leaves it out (the watch then offers no "Add exercise").
     */
    val addable: List<WatchChoice> = emptyList(),
    /**
     * The workout's last input (epoch millis, the latest `updatedAt` of its
     * rows), or null: with none for an hour it is paused (`core.pausedSince`,
     * issue #261) and the Ongoing Activity stops counting. Additive: an older
     * watch ignores it, an older phone leaves it out (never paused).
     */
    val lastInputAt: Long? = null,
) {
    val isActive: Boolean get() = workoutId != null

    /** The unit to show weights in ([weightUnit]); kilograms when the phone sent none. */
    val unit: WeightUnit get() = WeightUnit.fromKey(weightUnit)

    fun exerciseOf(setId: String): WatchExercise? = exercises.firstOrNull { e -> e.sets.any { it.setId == setId } }

    fun set(setId: String): WatchSet? = exercises.firstNotNullOfOrNull { e -> e.sets.firstOrNull { it.setId == setId } }
}

@Serializable
data class WatchExercise(
    val workoutExerciseId: String,
    /** Display name, already in the phone's language. */
    val name: String,
    /** In position order. */
    val sets: List<WatchSet>,
    /** The sets of the latest finished session with this exercise, in order. */
    val lastTime: List<WatchLastSet> = emptyList(),
    /**
     * The routine's target sets for this exercise, or null outside a routine;
     * the Ongoing Activity's "set n of m". Additive: an older peer leaves it out.
     */
    val targetSets: Int? = null,
    /**
     * The exercise's [io.github.kanylbullen.tung.core.Equipment] key, which
     * picks the adjust screen's weight steps ([io.github.kanylbullen.tung.core.weightRulerFor]):
     * half kilos for a dumbbell. Additive: an older phone leaves it out and
     * the watch steps as before.
     */
    val equipment: String? = null,
) {
    /** The weight ruler of this exercise's equipment, in kilograms. */
    val weightScale: RulerScale get() = weightScaleIn(WeightUnit.KG)

    /** The weight ruler of this exercise's equipment in [unit]. */
    fun weightScaleIn(unit: WeightUnit): RulerScale = weightRulerFor(equipment?.let(Equipment::fromKey), unit)
}

/** An exercise the watch can add: its row id and its name in the phone's language. */
@Serializable
data class WatchChoice(val exerciseId: String, val name: String)

@Serializable
data class WatchSet(
    val setId: String,
    val position: Int,
    val weightKg: Double,
    val reps: Int,
    val completed: Boolean,
)

@Serializable
data class WatchLastSet(val weightKg: Double, val reps: Int) {
    fun toLogged(): LoggedSet = LoggedSet(weightKg, reps)
}

fun LoggedSet.toWatch(): WatchLastSet = WatchLastSet(weightKg, reps)

@Serializable
data class WatchRest(val endsAtMillis: Long, val durationMillis: Long) {
    fun toRestTimer(): RestTimer = RestTimer(endsAtMillis, durationMillis)
}

fun RestTimer.toWatch(): WatchRest = WatchRest(endsAtMillis, durationMillis)

@Serializable
data class WatchRoutine(val id: String, val name: String, val exerciseCount: Int)

/**
 * One thing the user did on the watch. Every command carries a [commandId]
 * the watch made up (a UUID), so the phone can ignore a duplicate, and
 * [sentAt], the watch's clock when it was sent.
 */
@Serializable
sealed interface WatchCommand {
    val commandId: String
    val sentAt: Long

    /** "Log set": tick [setId], nothing more (issue #64: no set is added). Starts the rest. */
    @Serializable
    @SerialName("log_set")
    data class LogSet(val setId: String, override val commandId: String, override val sentAt: Long) : WatchCommand

    @Serializable
    @SerialName("set_weight")
    data class SetWeight(
        val setId: String,
        val kg: Double,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand

    @Serializable
    @SerialName("set_reps")
    data class SetReps(
        val setId: String,
        val reps: Int,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand

    /**
     * "Add set": one set on [workoutExerciseId], a copy of its last, which
     * becomes the current set. Sent only when the state offers it
     * ([WatchWorkoutState.addSetWorkoutExerciseId]); an older phone does not
     * know the type and drops the message.
     */
    @Serializable
    @SerialName("add_set")
    data class AddSet(
        val workoutExerciseId: String,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand

    /**
     * "Add exercise": [exerciseId] (one of [WatchWorkoutState.addable]) at the
     * end of the workout in progress, with as many sets as it had last time,
     * and its first set becomes the current one. An older phone does not know
     * the type and drops the message.
     */
    @Serializable
    @SerialName("add_exercise")
    data class AddExercise(
        val exerciseId: String,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand

    /** Make [setId] the current set, like tapping a set's number on the phone. */
    @Serializable
    @SerialName("select_set")
    data class SelectSet(val setId: String, override val commandId: String, override val sentAt: Long) : WatchCommand

    /** An empty workout; the exercises are added on the phone in v0. */
    @Serializable
    @SerialName("start_workout")
    data class StartWorkout(override val commandId: String, override val sentAt: Long) : WatchCommand

    @Serializable
    @SerialName("start_routine")
    data class StartRoutine(
        val routineId: String,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand

    @Serializable
    @SerialName("finish_workout")
    data class FinishWorkout(override val commandId: String, override val sentAt: Long) : WatchCommand

    @Serializable
    @SerialName("skip_rest")
    data class SkipRest(override val commandId: String, override val sentAt: Long) : WatchCommand

    @Serializable
    @SerialName("add_rest_30")
    data class AddRest30(override val commandId: String, override val sentAt: Long) : WatchCommand

    /**
     * A standalone watch tells the phone its rest (issue #215): the rest of
     * [workoutId] is now [rest], or cleared for null. The phone keeps it only
     * when [workoutId] is its workout in progress, then alerts for it as for
     * its own. An older phone does not know the type and drops the message.
     */
    @Serializable
    @SerialName("set_rest")
    data class SetRest(
        val workoutId: String,
        val rest: WatchRest?,
        override val commandId: String,
        override val sentAt: Long,
    ) : WatchCommand
}
