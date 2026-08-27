import AppKit
import Foundation

private let lime = NSColor(calibratedRed: 0.72, green: 1.00, blue: 0.22, alpha: 1)
private let turquoise = NSColor(calibratedRed: 0.05, green: 0.84, blue: 0.78, alpha: 1)
private let charcoal = NSColor(calibratedRed: 0.035, green: 0.043, blue: 0.063, alpha: 1)
private let muted = NSColor(calibratedRed: 0.72, green: 0.75, blue: 0.80, alpha: 1)

private func roundedRect(_ rect: NSRect, radius: CGFloat, color: NSColor) {
    color.setFill()
    NSBezierPath(roundedRect: rect, xRadius: radius, yRadius: radius).fill()
}

private func drawText(
    _ text: String,
    rect: NSRect,
    size: CGFloat,
    weight: NSFont.Weight,
    color: NSColor,
    lineSpacing: CGFloat = 0
) {
    let paragraph = NSMutableParagraphStyle()
    paragraph.lineBreakMode = .byWordWrapping
    paragraph.lineSpacing = lineSpacing
    let attributes: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: size, weight: weight),
        .foregroundColor: color,
        .paragraphStyle: paragraph,
    ]
    (text as NSString).draw(in: rect, withAttributes: attributes)
}

private func savePNG(_ image: NSImage, to path: String) throws {
    guard let data = image.tiffRepresentation,
          let rep = NSBitmapImageRep(data: data),
          let png = rep.representation(using: .png, properties: [:]) else {
        throw NSError(domain: "openVideoAssets", code: 1)
    }
    try png.write(to: URL(fileURLWithPath: path))
}

private func renderFeature(sourcePath: String, outputPath: String) throws {
    guard let source = NSImage(contentsOfFile: sourcePath) else {
        throw NSError(domain: "openVideoAssets", code: 2)
    }
    let canvas = NSImage(size: NSSize(width: 1024, height: 500))
    canvas.lockFocusFlipped(true)
    source.draw(in: NSRect(x: 0, y: 0, width: 1024, height: 500))
    drawText("Dein Motiv.", rect: NSRect(x: 62, y: 150, width: 390, height: 66), size: 56, weight: .bold, color: .white)
    drawText("Immer im Fokus.", rect: NSRect(x: 62, y: 212, width: 430, height: 70), size: 56, weight: .bold, color: lime)
    drawText("Lokal. Privat. Open Source.", rect: NSRect(x: 65, y: 302, width: 370, height: 42), size: 24, weight: .medium, color: muted)
    canvas.unlockFocus()
    try savePNG(canvas, to: outputPath)
}

private func renderBrandedFeature(sourcePath: String, iconPath: String, outputPath: String) throws {
    guard let source = NSImage(contentsOfFile: sourcePath),
          let icon = NSImage(contentsOfFile: iconPath) else {
        throw NSError(domain: "openVideoAssets", code: 4)
    }
    let canvas = NSImage(size: NSSize(width: 1024, height: 500))
    canvas.lockFocusFlipped(true)
    source.draw(in: NSRect(x: 0, y: 0, width: 1024, height: 500))

    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.7)
    shadow.shadowBlurRadius = 24
    shadow.shadowOffset = NSSize(width: 0, height: 8)
    NSGraphicsContext.saveGraphicsState()
    shadow.set()
    icon.draw(in: NSRect(x: 56, y: 46, width: 116, height: 116))
    NSGraphicsContext.restoreGraphicsState()

    drawText("openVideo", rect: NSRect(x: 190, y: 72, width: 265, height: 58), size: 42, weight: .bold, color: .white)
    drawText("Dein Motiv.", rect: NSRect(x: 60, y: 190, width: 420, height: 64), size: 52, weight: .bold, color: .white)
    drawText("Immer im Fokus.", rect: NSRect(x: 60, y: 248, width: 455, height: 68), size: 52, weight: .bold, color: lime)
    drawText("Lokal. Privat. Open Source.", rect: NSRect(x: 63, y: 340, width: 410, height: 42), size: 23, weight: .medium, color: muted)

    canvas.unlockFocus()
    try savePNG(canvas, to: outputPath)
}

private func renderUniversalFeature(sourcePath: String, iconPath: String, outputPath: String) throws {
    guard let source = NSImage(contentsOfFile: sourcePath),
          let icon = NSImage(contentsOfFile: iconPath) else {
        throw NSError(domain: "openVideoAssets", code: 5)
    }
    let canvas = NSImage(size: NSSize(width: 1024, height: 500))
    canvas.lockFocusFlipped(true)
    source.draw(in: NSRect(x: 0, y: 0, width: 1024, height: 500))

    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.72)
    shadow.shadowBlurRadius = 34
    shadow.shadowOffset = NSSize(width: 0, height: 10)
    NSGraphicsContext.saveGraphicsState()
    shadow.set()
    icon.draw(in: NSRect(x: 70, y: 112, width: 180, height: 180))
    NSGraphicsContext.restoreGraphicsState()

    drawText("openVideo", rect: NSRect(x: 278, y: 160, width: 345, height: 74), size: 58, weight: .bold, color: .white)
    drawText("LOCAL  •  PRIVATE  •  OPEN SOURCE", rect: NSRect(x: 282, y: 244, width: 430, height: 34), size: 18, weight: .semibold, color: lime)

    canvas.unlockFocus()
    try savePNG(canvas, to: outputPath)
}

private func renderPhone(
    sourcePath: String,
    outputPath: String,
    eyebrow: String,
    headline: String,
    subhead: String,
    proof: String,
    index: Int
) throws {
    guard let source = NSImage(contentsOfFile: sourcePath) else {
        throw NSError(domain: "openVideoAssets", code: 3)
    }
    let canvas = NSImage(size: NSSize(width: 1080, height: 1920))
    canvas.lockFocusFlipped(true)

    charcoal.setFill()
    NSBezierPath(rect: NSRect(x: 0, y: 0, width: 1080, height: 1920)).fill()

    // Quiet brand motion lines make the set recognizable without competing with the UI.
    NSColor(calibratedRed: 0.18, green: 0.25, blue: 0.12, alpha: 0.55).setStroke()
    for y in stride(from: CGFloat(90), through: CGFloat(330), by: CGFloat(78)) {
        let line = NSBezierPath()
        line.lineWidth = 5
        line.move(to: NSPoint(x: -40, y: y))
        line.curve(to: NSPoint(x: 1120, y: y + 36), controlPoint1: NSPoint(x: 300, y: y - 55), controlPoint2: NSPoint(x: 700, y: y + 90))
        line.stroke()
    }

    roundedRect(NSRect(x: 72, y: 58, width: 240, height: 48), radius: 24, color: NSColor(calibratedWhite: 0.12, alpha: 1))
    drawText("openVideo", rect: NSRect(x: 102, y: 66, width: 180, height: 34), size: 25, weight: .semibold, color: lime)
    drawText(eyebrow.uppercased(), rect: NSRect(x: 74, y: 132, width: 900, height: 36), size: 24, weight: .bold, color: turquoise)
    drawText(headline, rect: NSRect(x: 72, y: 174, width: 936, height: 138), size: 58, weight: .bold, color: .white, lineSpacing: -3)
    drawText(subhead, rect: NSRect(x: 74, y: 304, width: 900, height: 82), size: 28, weight: .regular, color: muted, lineSpacing: 4)

    let deviceRect = NSRect(x: 114, y: 420, width: 852, height: 1380)
    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.75)
    shadow.shadowBlurRadius = 32
    shadow.shadowOffset = NSSize(width: 0, height: 16)
    NSGraphicsContext.saveGraphicsState()
    shadow.set()
    roundedRect(deviceRect, radius: 54, color: NSColor(calibratedWhite: 0.015, alpha: 1))
    NSGraphicsContext.restoreGraphicsState()

    let screenRect = NSRect(x: 132, y: 438, width: 816, height: 1344)
    NSGraphicsContext.saveGraphicsState()
    NSBezierPath(roundedRect: screenRect, xRadius: 40, yRadius: 40).addClip()
    source.draw(in: screenRect, from: NSRect(origin: .zero, size: source.size), operation: .sourceOver, fraction: 1)
    NSGraphicsContext.restoreGraphicsState()

    roundedRect(NSRect(x: 72, y: 1832, width: 338, height: 52), radius: 26, color: NSColor(calibratedRed: 0.09, green: 0.16, blue: 0.14, alpha: 1))
    drawText(proof.uppercased(), rect: NSRect(x: 98, y: 1841, width: 285, height: 34), size: 21, weight: .bold, color: turquoise)
    drawText(String(format: "%02d / 04", index), rect: NSRect(x: 854, y: 1842, width: 150, height: 34), size: 21, weight: .semibold, color: muted)

    canvas.unlockFocus()
    try savePNG(canvas, to: outputPath)
}

let arguments = CommandLine.arguments
guard arguments.count >= 2 else {
    fputs("Usage: render_marketing_assets.swift feature <source> <output> | feature-branded <source> <icon> <output> | feature-universal <source> <icon> <output> | phone <source> <output> <eyebrow> <headline> <subhead> <proof> <index>\n", stderr)
    exit(2)
}

switch arguments[1] {
case "feature" where arguments.count == 4:
    try renderFeature(sourcePath: arguments[2], outputPath: arguments[3])
case "feature-branded" where arguments.count == 5:
    try renderBrandedFeature(sourcePath: arguments[2], iconPath: arguments[3], outputPath: arguments[4])
case "feature-universal" where arguments.count == 5:
    try renderUniversalFeature(sourcePath: arguments[2], iconPath: arguments[3], outputPath: arguments[4])
case "phone" where arguments.count == 9:
    try renderPhone(
        sourcePath: arguments[2],
        outputPath: arguments[3],
        eyebrow: arguments[4],
        headline: arguments[5],
        subhead: arguments[6],
        proof: arguments[7],
        index: Int(arguments[8]) ?? 1
    )
default:
    fputs("Invalid arguments\n", stderr)
    exit(2)
}
