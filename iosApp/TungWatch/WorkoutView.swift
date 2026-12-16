import SwiftUI
import TungWatchCore

/// The workout in progress: one page per exercise, swiped vertically, and a
/// last page to finish. A running rest covers it with its countdown.
struct WorkoutView: View {
    @EnvironmentObject private var model: WatchModel
    let state: WatchWorkoutState
    @State private var page: String?

    var body: some View {
        ZStack {
            TabView(selection: $page) {
                ForEach(state.exercises, id: \.workoutExerciseId) { exercise in
                    ExercisePage(exercise: exercise, state: state).tag(Optional(exercise.workoutExerciseId))
                }
                FinishPage(state: state).tag(Optional("finish"))
            }
            .tabViewStyle(.verticalPage)
            if let rest = state.rest {
                RestView(rest: rest)
            }
        }
        .onAppear { followCurrentSet() }
        .onChange(of: state.currentSetId) { _, _ in followCurrentSet() }
        .onChange(of: state.addSetWorkoutExerciseId) { _, _ in followCurrentSet() }
    }

    /// The page of the current set (after a Log set the next exercise's), or of Add set's exercise.
    private func followCurrentSet() {
        if let id = state.currentSetId, let exercise = state.exerciseOf(setId: id) {
            page = exercise.workoutExerciseId
        } else if let id = state.addSetWorkoutExerciseId {
            page = id
        } else if page == nil {
            page = state.exercises.first?.workoutExerciseId ?? "finish"
        }
    }
}

/// One exercise: its name, which set, the numbers (tap to change), Log set or Add set, and last time.
struct ExercisePage: View {
    @EnvironmentObject private var model: WatchModel
    let exercise: WatchExercise
    let state: WatchWorkoutState

    var body: some View {
        let sets = exercise.sets
        let set = shownSet
        let total = exercise.targetSets?.intValue ?? sets.count
        ScrollView {
            VStack(spacing: 6) {
                Text(exercise.name)
                    .font(.headline)
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
                if let set {
                    Text("Set \(Int(set.position) + 1) of \(max(total, sets.count))")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    HStack(spacing: 4) {
                        NavigationLink {
                            AdjustView(kind: .weight, exercise: exercise, set: set)
                        } label: {
                            Text(formatWeight(set.weightKg))
                                .font(.system(size: 30, weight: .bold, design: .rounded).monospacedDigit())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(Text("Weight \(formatWeight(set.weightKg)) kilograms"))
                        Text("×").foregroundStyle(.secondary)
                        NavigationLink {
                            AdjustView(kind: .reps, exercise: exercise, set: set)
                        } label: {
                            Text("\(set.reps)")
                                .font(.system(size: 30, weight: .bold, design: .rounded).monospacedDigit())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(Text("\(set.reps) reps"))
                    }
                }
                if let set, !set.completed {
                    Button("Log set") { model.logSet(set.setId) }
                        .buttonStyle(.borderedProminent)
                        .foregroundStyle(.black)
                        .disabled(set.reps <= 0)
                } else {
                    Text("All sets logged").font(.footnote).foregroundStyle(.secondary)
                    Button("Add set") { model.addSet(exercise.workoutExerciseId) }
                        .buttonStyle(.borderedProminent)
                        .foregroundStyle(.black)
                }
                if !exercise.lastTime.isEmpty {
                    Text("Last: \(exercise.lastTime.map { "\(formatWeight($0.weightKg)) × \($0.reps)" }.joined(separator: ", "))")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(.horizontal, 4)
        }
    }

    /// The workout's current set when it is this exercise's, else this exercise's first open set, else its last.
    private var shownSet: WatchSet? {
        if let id = state.currentSetId, let set = exercise.sets.first(where: { $0.setId == id }) { return set }
        return exercise.sets.first(where: { !$0.completed }) ?? exercise.sets.last
    }
}

/// The last page: add an exercise from recent workouts, and finish.
struct FinishPage: View {
    @EnvironmentObject private var model: WatchModel
    let state: WatchWorkoutState
    @State private var confirming = false

    var body: some View {
        List {
            if !state.addable.isEmpty {
                NavigationLink("Add exercise") { AddExerciseList(choices: state.addable) }
            }
            Button("Finish workout") { confirming = true }
                .listItemTint(Color.accentColor)
        }
        .confirmationDialog("Finish workout?", isPresented: $confirming) {
            Button("Finish") { model.finishWorkout() }
            Button("Keep training", role: .cancel) {}
        } message: {
            Text("Sets that are not ticked are removed.")
        }
    }
}

/// Exercises from recent workouts; a tap adds one and goes back to the workout, on its page.
private struct AddExerciseList: View {
    @EnvironmentObject private var model: WatchModel
    @Environment(\.dismiss) private var dismiss
    let choices: [WatchChoice]

    var body: some View {
        List(choices, id: \.exerciseId) { choice in
            Button(choice.name) {
                model.addExercise(choice.exerciseId)
                dismiss()
            }
        }
        .navigationTitle("Add exercise")
    }
}

/// A running rest: the time left, Skip and +30 s.
struct RestView: View {
    @EnvironmentObject private var model: WatchModel
    let rest: WatchRest

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let left = max(0, Int((Double(rest.endsAtMillis) / 1000 - context.date.timeIntervalSince1970).rounded(.up)))
            if left == 0 {
                // Over: the exercise shows again (the state keeps the rest until its next change).
                Color.clear.allowsHitTesting(false).onAppear { model.restEnded(at: rest.endsAtMillis) }
            } else {
                VStack(spacing: 8) {
                    Text("Rest").font(.footnote).foregroundStyle(.secondary)
                    Text(String(format: "%d:%02d", left / 60, left % 60))
                        .font(.system(size: 40, weight: .bold, design: .rounded).monospacedDigit())
                    HStack {
                        Button("Skip") { model.skipRest() }
                        Button("+30 s") { model.addRest30() }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(.background)
            }
        }
    }
}
