import SwiftUI
import UIKit

@main
struct OpenVideoApp: App {
    @StateObject private var editor = EditorViewModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            EditorView()
                .environmentObject(editor)
                .preferredColorScheme(.dark)
                .onChange(of: scenePhase) { _, phase in
                    if phase != .active { editor.pauseForBackground() }
                }
                .onChange(of: editor.exporting) { _, exporting in
                    UIApplication.shared.isIdleTimerDisabled = exporting
                }
        }
    }
}

