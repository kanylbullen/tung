import SwiftUI
import TungWatchCore

/// Linking without a password on the wrist: the six-digit code the phone's
/// Settings → Devices shows ("Link a watch"), claimed at the server. The
/// default server is the field's placeholder and is used when it is left
/// empty; another can be typed.
struct LinkView: View {
    @EnvironmentObject private var model: WatchModel
    @Environment(\.dismiss) private var dismiss
    @State private var server = ""
    @State private var code = ""
    @State private var working = false
    @State private var error: LinkError?

    var body: some View {
        ScrollView {
            VStack(spacing: 6) {
                Text("Link to your account").font(.headline)
                Text("Get a code on your phone: Settings → Devices → Link a watch.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                TextField(model.core.defaultServerUrl, text: $server)
                    .textContentType(.URL)
                    .font(.footnote)
                Text(code.isEmpty ? "––––––" : code)
                    .font(.system(size: 28, weight: .bold, design: .rounded).monospacedDigit())
                    .accessibilityLabel(Text("Code \(code)"))
                if let error {
                    Text(message(error)).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center)
                }
                NumberPad(code: $code, disabled: working) { complete in
                    working = true
                    error = nil
                    model.link(server: server, code: complete) { result in
                        working = false
                        error = result
                        if result != nil { code = "" } else { dismiss() }
                    }
                }
                if working { ProgressView() }
            }
        }
    }

    private func message(_ error: LinkError) -> LocalizedStringKey {
        switch error {
        case .invalidCode: return "That code did not work. Get a new one on your phone."
        case .network: return "No connection to the server."
        case .rateLimited: return "Too many tries. Wait a minute."
        case .badServer: return "That is not a server address."
        case .unsyncedOtherAccount: return "This watch has workouts that were never synced. Link it to the account it used before, or sync first."
        default: return "The server did not answer as expected."
        }
    }
}

/// Digits 0–9 and delete; the sixth digit claims the code.
private struct NumberPad: View {
    @Binding var code: String
    let disabled: Bool
    let onComplete: (String) -> Void

    private let rows = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["", "0", "⌫"]]

    var body: some View {
        VStack(spacing: 4) {
            ForEach(rows, id: \.self) { row in
                HStack(spacing: 4) {
                    ForEach(row, id: \.self) { key in
                        if key.isEmpty {
                            Color.clear.frame(height: 32)
                        } else {
                            Button(key) { tap(key) }
                                .buttonStyle(.bordered)
                                .frame(height: 32)
                                .accessibilityLabel(key == "⌫" ? Text("Delete") : Text(key))
                        }
                    }
                }
            }
        }
        .disabled(disabled)
    }

    private func tap(_ key: String) {
        if key == "⌫" {
            if !code.isEmpty { code.removeLast() }
            return
        }
        guard code.count < 6 else { return }
        code += key
        if code.count == 6 { onComplete(code) }
    }
}
