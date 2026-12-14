import SwiftUI
import TungWatchCore
import UserNotifications
import WatchKit

/// The Apple Watch app: SwiftUI screens over Kotlin's `TungWatch` (data's
/// watchosMain), which holds the watch's own database, its sync and the rules
/// a standalone Wear watch runs. Linked to an account with a code from the
/// phone, it meets the phone through the server.
@main
struct TungWatchApp: App {
    @StateObject private var model = WatchModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView().environmentObject(model)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { model.onForeground() }
        }
    }
}

/// The screens' view of `TungWatch`: its state and account as published values,
/// and its commands. Kotlin calls back on the main thread.
@MainActor
final class WatchModel: ObservableObject {
    let core = TungWatch(
        restOverTitle: String(localized: "Rest over"),
        restOverText: String(localized: "Time for the next set")
    )

    @Published private(set) var state: WatchWorkoutState?
    @Published private(set) var account: WatchAccount?

    private var subscriptions: [Cancellable] = []

    init() {
        subscriptions.append(core.observe { [weak self] state in self?.state = state })
        subscriptions.append(core.observeAccount { [weak self] account in self?.account = account })
        #if DEBUG
        // `-demo workout` or `-demo rest`: a started demo routine, for the simulator and screenshots.
        if let demo = UserDefaults.standard.string(forKey: "demo") {
            core.seedDemo(logOne: demo == "rest") {}
        }
        #endif
    }

    deinit {
        subscriptions.forEach { $0.cancel() }
    }

    func onForeground() { core.onForeground() }

    func logSet(_ setId: String) { core.logSet(setId: setId) { _ in } }
    func addSet(_ workoutExerciseId: String) { core.addSet(workoutExerciseId: workoutExerciseId) { _ in } }
    func addExercise(_ exerciseId: String) { core.addExercise(exerciseId: exerciseId) { _ in } }
    func setWeight(_ setId: String, _ kg: Double) { core.setWeight(setId: setId, kg: kg) { _ in } }
    func setReps(_ setId: String, _ reps: Int) { core.setReps(setId: setId, reps: Int32(reps)) { _ in } }
    func selectSet(_ setId: String) { core.selectSet(setId: setId) { _ in } }
    func startWorkout() {
        askForNotifications()
        core.startWorkout { _ in }
    }

    func startRoutine(_ id: String) {
        askForNotifications()
        core.startRoutine(routineId: id) { _ in }
    }

    /// "Rest over" is a local notification when the app is not in front; watchOS asks once.
    private func askForNotifications() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    /// The rest ended with the app in front: the wrist taps, once per rest. A rest
    /// that ended while the app was away had its notification; no tap then.
    private var buzzedFor: Int64 = 0
    func restEnded(at endsAtMillis: Int64) {
        guard buzzedFor != endsAtMillis else { return }
        buzzedFor = endsAtMillis
        guard Date().timeIntervalSince1970 * 1000 - Double(endsAtMillis) < 3000 else { return }
        WKInterfaceDevice.current().play(.notification)
    }
    func finishWorkout() { core.finishWorkout { _ in } }
    func skipRest() { core.skipRest { _ in } }
    func addRest30() { core.addRest30 { _ in } }
    func syncNow() { core.syncNow() }
    func signOut() { core.signOut() }

    /// Links the watch; `done` gets nil on success or what went wrong.
    func link(server: String, code: String, done: @escaping (LinkError?) -> Void) {
        core.link(server: server, code: code, done: done)
    }
}
