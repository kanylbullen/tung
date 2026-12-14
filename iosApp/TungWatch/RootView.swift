import SwiftUI
import TungWatchCore

/// The workout in progress, else the start screen. The watch logs without an
/// account (local first); linking it, in Settings, syncs it with the phone.
struct RootView: View {
    @EnvironmentObject private var model: WatchModel

    var body: some View {
        NavigationStack {
            if let state = model.state, state.isActive {
                WorkoutView(state: state)
            } else if model.state != nil {
                StartView(routines: model.state?.routines ?? [])
            } else {
                ProgressView()
            }
        }
    }
}

/// No workout in progress: start an empty one or a routine; settings below.
struct StartView: View {
    @EnvironmentObject private var model: WatchModel
    let routines: [WatchRoutine]

    var body: some View {
        List {
            Button("Start workout") { model.startWorkout() }
                .listItemTint(Color.accentColor)
            if !routines.isEmpty {
                Section("Routines") {
                    ForEach(routines, id: \.id) { routine in
                        Button {
                            model.startRoutine(routine.id)
                        } label: {
                            VStack(alignment: .leading) {
                                Text(routine.name).lineLimit(2)
                                Text("\(routine.exerciseCount) exercises")
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            NavigationLink("Settings") { SettingsView() }
        }
        .navigationTitle("Tung")
    }
}

/// The account, Sync now and Sign out.
struct SettingsView: View {
    @EnvironmentObject private var model: WatchModel

    var body: some View {
        List {
            if let account = model.account, !account.signedIn {
                Text("Workouts stay on this watch until you link it to your account.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                NavigationLink("Link to your account") { LinkView() }
            } else if let account = model.account {
                if let email = account.email {
                    Text(email).font(.footnote)
                }
                if let server = account.serverUrl {
                    Text(server).font(.footnote).foregroundStyle(.secondary)
                }
                Button(account.syncing ? "Syncing…" : "Sync now") { model.syncNow() }
                    .disabled(account.syncing)
                Button("Sign out", role: .destructive) { model.signOut() }
            }
        }
        .navigationTitle("Settings")
    }
}
