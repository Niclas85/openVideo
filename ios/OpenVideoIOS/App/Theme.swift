import SwiftUI

enum AppColors {
    static let background = Color(red: 0.035, green: 0.039, blue: 0.059)
    static let panel = Color(red: 0.067, green: 0.075, blue: 0.102)
    static let timeline = Color(red: 0.047, green: 0.055, blue: 0.078)
    static let lime = Color(red: 0.706, green: 0.941, blue: 0.416)
    static let zoom = Color(red: 0.698, green: 0.420, blue: 1.0)
    static let speed = Color(red: 1.0, green: 0.541, blue: 0.239)
    static let filter = Color(red: 0.333, green: 0.831, blue: 0.478)
    static let format = Color(red: 0.247, green: 0.780, blue: 1.0)
    static let trim = Color(red: 1.0, green: 0.835, blue: 0.310)
    static let optimize = Color(red: 0.176, green: 0.886, blue: 0.773)
    static let stabilize = Color(red: 1.0, green: 0.361, blue: 0.541)
    static let sticker = Color(red: 1.0, green: 0.784, blue: 0.341)
    static let secondaryText = Color(red: 0.56, green: 0.58, blue: 0.64)
}

extension View {
    func editorCard() -> some View {
        self
            .padding(12)
            .background(AppColors.panel, in: RoundedRectangle(cornerRadius: 12))
    }
}

