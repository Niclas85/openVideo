import CoreGraphics
import Foundation

struct NormalizedPoint: Codable, Equatable, Sendable {
    var x: Double
    var y: Double

    init(x: Double, y: Double) {
        self.x = x.clamped(to: 0...1)
        self.y = y.clamped(to: 0...1)
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let x = try container.decode(Double.self, forKey: .x)
        let y = try container.decode(Double.self, forKey: .y)
        guard x.isFinite, y.isFinite, (0...1).contains(x), (0...1).contains(y) else {
            throw DecodingError.dataCorruptedError(forKey: .x, in: container, debugDescription: "Focus coordinates must be normalized")
        }
        self.x = x; self.y = y
    }
}

struct ValueKeyframe: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var timeMicros: Int64
    var value: Double
}

struct PointKeyframe: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var timeMicros: Int64
    var point: NormalizedPoint
}

struct FollowKeyframe: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var timeMicros: Int64
    var box: DetectedBox
    var zoomFactor: Double
}

struct StabilizationKeyframe: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var timeMicros: Int64
    var focusPoint: NormalizedPoint
    var zoomFactor: Double
    var intensity: Double
}

struct DetectedBox: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var left: Double
    var top: Double
    var right: Double
    var bottom: Double
    var label: String
    var score: Double

    var center: NormalizedPoint {
        NormalizedPoint(x: (left + right) / 2, y: (top + bottom) / 2)
    }

    var area: Double { max(0, right - left) * max(0, bottom - top) }

    var recommendedFollowZoom: Double {
        let longest = max((right - left).clamped(to: 0.05...1), (bottom - top).clamped(to: 0.05...1))
        let dx = abs(center.x * 2 - 1).clamped(to: 0...0.92)
        let dy = abs(center.y * 2 - 1).clamped(to: 0...0.92)
        let cap = longest >= 0.72 ? 1.08 : longest >= 0.58 ? 1.18 : longest >= 0.46 ? 1.35 : longest >= 0.36 ? 1.75 : 5
        return max(0.46 / longest, 1 / (1 - dx), 1 / (1 - dy)).clamped(to: 1...cap)
    }
}

struct ColorAdjustments: Codable, Equatable, Sendable {
    var exposure = 0.0
    var contrast = 0.0
    var saturation = 0.0
    var temperature = 0.0
    var tint = 0.0
    var fade = 0.0

    var isNeutral: Bool {
        exposure == 0 && contrast == 0 && saturation == 0 &&
        temperature == 0 && tint == 0 && fade == 0
    }
}

enum FilterPreset: String, Codable, CaseIterable, Identifiable, Sendable {
    case none, natural, warm, cool, vivid, portrait, landscape, night
    case mono, vintage, retro, fade, cinema, gold, teal, rose

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .none: "Kein"
        case .natural: "Natürlich"
        case .warm: "Warm"
        case .cool: "Kühl"
        case .vivid: "Vivid"
        case .portrait: "Porträt"
        case .landscape: "Landschaft"
        case .night: "Nacht"
        case .mono: "Mono"
        case .vintage: "Vintage"
        case .retro: "Retro"
        case .fade: "Fade"
        case .cinema: "Cinema"
        case .gold: "Gold"
        case .teal: "Teal"
        case .rose: "Rose"
        }
    }
}

enum AspectRatio: String, Codable, CaseIterable, Identifiable, Sendable {
    case original, ratio16x9, ratio9x16, ratio1x1, ratio4x3, ratio3x4, ratio21x9
    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .original: "Original"
        case .ratio16x9: "16:9"
        case .ratio9x16: "9:16"
        case .ratio1x1: "1:1"
        case .ratio4x3: "4:3"
        case .ratio3x4: "3:4"
        case .ratio21x9: "21:9"
        }
    }

    var value: Double? {
        switch self {
        case .original: nil
        case .ratio16x9: 16 / 9
        case .ratio9x16: 9 / 16
        case .ratio1x1: 1
        case .ratio4x3: 4 / 3
        case .ratio3x4: 3 / 4
        case .ratio21x9: 21 / 9
        }
    }
}

enum OverlayPosition: String, Codable, CaseIterable, Identifiable, Sendable {
    case top, center, bottom, topLeft, topRight
    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .top: "Oben"
        case .center: "Mitte"
        case .bottom: "Unten"
        case .topLeft: "Oben links"
        case .topRight: "Oben rechts"
        }
    }
}

enum TextFont: String, Codable, CaseIterable, Identifiable, Sendable {
    case bold, serif, mono
    var id: String { rawValue }
    var displayName: String { rawValue.capitalized }
}

enum EditorPreset: String, CaseIterable, Identifiable, Sendable {
    case reels, youtube, cinematic, smoothFollow, fastCut
    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .reels: "Reels 9:16"
        case .youtube: "YouTube 16:9"
        case .cinematic: "Cinematic"
        case .smoothFollow: "Smooth Follow"
        case .fastCut: "Fast Cut"
        }
    }
}

enum TrackingQuality: String, Codable, Sendable {
    case good, medium, uncertain

    var displayName: String {
        switch self {
        case .good: "Tracking gut"
        case .medium: "Tracking mittel"
        case .uncertain: "Tracking unsicher"
        }
    }
}

struct TextOverlayState: Codable, Equatable, Sendable {
    var text = "openVideo"
    var size = 42.0
    var position = OverlayPosition.bottom
    var font = TextFont.bold
    var startMicros: Int64 = 0
    var endMicros: Int64 = .max
}

struct StickerOverlayState: Codable, Equatable, Sendable {
    var sticker = "⭐"
    var size = 72.0
    var position = OverlayPosition.topRight
    var startMicros: Int64 = 0
    var endMicros: Int64 = .max
}

struct OpenVideoProject: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var name: String
    var mediaFileName: String
    var createdAt = Date.projectTimestamp
    var modifiedAt = Date.projectTimestamp
    var canvasWidth = 1920
    var canvasHeight = 1080
    var frameRate = 30
    var edit = EditState()
}

struct EditState: Codable, Equatable, Sendable {
    var audioMuted = false
    var zoomFactor = 1.0
    var zoomKeyframes: [ValueKeyframe] = []
    var zoomStartMicros: Int64 = 0
    var focusPoint = NormalizedPoint(x: 0.5, y: 0.5)
    var followKeyframes: [FollowKeyframe] = []
    // Optional to preserve decoding of projects saved before this field existed.
    var followZoomMultiplier: Double?
    var activeFilter = FilterPreset.none
    var filterIntensity = 1.0
    var colorAdjustments = ColorAdjustments()
    var playbackSpeed = 1.0
    var speedKeyframes: [ValueKeyframe] = []
    var aspectCrop = AspectRatio.original
    var autoOptimizeEnabled = false
    var stabilizationEnabled = false
    var stabilizationKeyframes: [StabilizationKeyframe] = []
    var trimInMicros: Int64 = 0
    var trimOutMicros: Int64 = 0
    var textOverlay: TextOverlayState?
    var stickerOverlay: StickerOverlayState?
}

struct StoredProjectSummary: Identifiable, Sendable {
    var id: UUID
    var name: String
    var modifiedAt: Date
}

struct ExportDimensions: Equatable, Sendable {
    var width: Int
    var height: Int
}

extension CGSize {
    func exportDimensions(for target: AspectRatio) -> ExportDimensions {
        let sourceWidth = max(2, Int(abs(width)).even)
        let sourceHeight = max(2, Int(abs(height)).even)
        guard let ratio = target.value else {
            return ExportDimensions(width: sourceWidth, height: sourceHeight)
        }
        let longSide = max(sourceWidth, sourceHeight)
        let shortSide = min(sourceWidth, sourceHeight)
        if ratio >= 1 {
            let widthAtHeight = Int((Double(shortSide) * ratio).rounded()).even
            return widthAtHeight <= longSide
                ? ExportDimensions(width: widthAtHeight, height: shortSide)
                : ExportDimensions(width: longSide, height: Int((Double(longSide) / ratio).rounded()).even)
        }
        let heightAtWidth = Int((Double(shortSide) / ratio).rounded()).even
        return heightAtWidth <= longSide
            ? ExportDimensions(width: shortSide, height: heightAtWidth)
            : ExportDimensions(width: Int((Double(longSide) * ratio).rounded()).even, height: longSide)
    }
}

extension ValueKeyframe {
    static func playbackValue(at micros: Int64, in values: [ValueKeyframe], fallback: Double) -> Double {
        let sorted = values.sorted { $0.timeMicros < $1.timeMicros }
        guard let first = sorted.first else { return fallback }
        if micros <= first.timeMicros { return first.value }
        for index in 1..<sorted.count where micros <= sorted[index].timeMicros {
            let previous = sorted[index - 1], next = sorted[index]
            let raw = (Double(micros - previous.timeMicros) / Double(max(1, next.timeMicros - previous.timeMicros))).clamped(to: 0...1)
            return previous.value + (next.value - previous.value) * raw * raw * (3 - 2 * raw)
        }
        return sorted.last?.value ?? fallback
    }

    static func value(at micros: Int64, in values: [ValueKeyframe], fallback: Double) -> Double {
        let sorted = values.sorted { $0.timeMicros < $1.timeMicros }
        guard let first = sorted.first else { return fallback }
        if micros <= first.timeMicros { return first.value }
        for index in 1..<sorted.count where micros <= sorted[index].timeMicros {
            let previous = sorted[index - 1]
            let next = sorted[index]
            let duration = max(1, next.timeMicros - previous.timeMicros)
            let raw = Double(micros - previous.timeMicros) / Double(duration)
            let eased = raw < 0.5 ? 2 * raw * raw : 1 - pow(-2 * raw + 2, 2) / 2
            return previous.value + (next.value - previous.value) * eased
        }
        return sorted.last?.value ?? fallback
    }
}

extension Double {
    func clamped(to range: ClosedRange<Double>) -> Double {
        min(max(self, range.lowerBound), range.upperBound)
    }
}

extension Date {
    static var projectTimestamp: Date {
        Date(timeIntervalSince1970: Double(Int64(Date().timeIntervalSince1970 * 1000)) / 1000)
    }
}

private extension Int {
    var even: Int { Swift.max(2, Int((Double(self) / 2).rounded()) * 2) }
}

/// Match Kotlin String.take/trim budgets used by the Android editor.
/// Swift String.prefix counts grapheme clusters, while Kotlin counts UTF-16
/// units. Swift repairs a cut surrogate to U+FFFD because String must contain
/// valid Unicode; the same unit budget is retained.
enum AndroidTextRules {
    static func prefix(_ value: String, utf16Limit: Int) -> String {
        String(decoding: value.utf16.prefix(max(0, utf16Limit)), as: UTF16.self)
    }

    static func trimmed(_ value: String) -> String {
        let units = Array(value.utf16)
        var lower = 0
        var upper = units.count
        while lower < upper, isWhitespace(units[lower]) { lower += 1 }
        while upper > lower, isWhitespace(units[upper - 1]) { upper -= 1 }
        return String(decoding: units[lower..<upper], as: UTF16.self)
    }

    static func projectName(_ value: String) -> String {
        prefix(trimmed(value), utf16Limit: 100)
    }

    private static func isWhitespace(_ unit: UInt16) -> Bool {
        // Character.isWhitespace || Character.isSpaceChar in Kotlin/JVM.
        switch unit {
        case 0x0009...0x000D, 0x001C...0x0020, 0x00A0, 0x1680,
             0x2000...0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000:
            true
        default:
            false
        }
    }
}
