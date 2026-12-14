import SwiftUI
import TungWatchCore

/// Changing a set's weight or reps with the Digital Crown (or −/+). The weight
/// moves along the exercise's ruler, the phone's steps; Save writes it, and
/// going back leaves the set as it was. A value off the ruler (an imported
/// 61.25 kg) stays as it is until the crown or a button moves it.
struct AdjustView: View {
    enum Kind { case weight, reps }

    @EnvironmentObject private var model: WatchModel
    @Environment(\.dismiss) private var dismiss
    let kind: Kind
    let exercise: WatchExercise
    let set: WatchSet

    @State private var weight = 0.0
    @State private var reps = 0
    @State private var crown = 0.0
    @State private var loaded = false

    var body: some View {
        VStack(spacing: 6) {
            Text(kind == .weight ? "Weight" : "Reps").font(.footnote).foregroundStyle(.secondary)
            Text(kind == .weight ? formatWeight(weight) : "\(reps)")
                .font(.system(size: 44, weight: .bold, design: .rounded).monospacedDigit())
                .focusable()
                .digitalCrownRotation($crown, from: 0, through: crownMax, by: 1, sensitivity: .medium, isContinuous: false, isHapticFeedbackEnabled: true)
                .onChange(of: crown) { _, value in fromCrown(value) }
            HStack {
                Button("−") { step(-1) }
                    .accessibilityLabel(Text("Less"))
                Button("+") { step(1) }
                    .accessibilityLabel(Text("More"))
            }
            Button("Save") { save() }
                .buttonStyle(.borderedProminent)
                // Dark text on the accent, as on the phone (white on it is 1.9:1).
                .foregroundStyle(.black)
        }
        .onAppear {
            guard !loaded else { return }
            loaded = true
            weight = set.weightKg
            reps = Int(set.reps)
            crown = kind == .weight ? exercise.weightScale.positionOf(value: weight).rounded() : Double(reps)
        }
    }

    private var crownMax: Double {
        kind == .weight ? Double(exercise.weightScale.lastTick) : Double(maxReps)
    }

    /// The crown moved. Setting `crown` from code (on appear, −/+) lands on the
    /// value's own tick and changes nothing, so an off-ruler weight is kept.
    private func fromCrown(_ value: Double) {
        if kind == .weight {
            guard abs(value - exercise.weightScale.positionOf(value: weight).rounded()) >= 0.5 else { return }
            weight = exercise.weightScale.valueAt(position: value)
        } else {
            guard Int(value) != reps else { return }
            reps = Int(value)
        }
    }

    private func step(_ direction: Int) {
        if kind == .weight {
            weight = direction > 0
                ? min(maxWeightKg, exercise.weightScale.stepUp(value: weight))
                : max(0, exercise.weightScale.stepDown(value: weight))
            crown = exercise.weightScale.positionOf(value: weight).rounded()
        } else {
            reps = max(0, min(maxReps, reps + direction))
            crown = Double(reps)
        }
    }

    private func save() {
        if kind == .weight {
            model.setWeight(set.setId, weight)
        } else {
            model.setReps(set.setId, reps)
        }
        dismiss()
    }
}

/// What a command accepts (core's `validate`): weight 0–999 kg, reps 0–999.
private let maxWeightKg = 999.0
private let maxReps = 999

/// A weight as the phone writes it: whole kilos without decimals, else up to two decimals in the locale's style.
func formatWeight(_ kg: Double) -> String {
    let formatter = NumberFormatter()
    formatter.minimumFractionDigits = 0
    formatter.maximumFractionDigits = 2
    return formatter.string(from: NSNumber(value: kg)) ?? "\(kg)"
}
