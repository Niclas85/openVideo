// Compare production iOS rules with outputs emitted by Kotlin 2.1.0 itself.
import Foundation

@main
struct IOSUnicodeParity {
    struct Sample: Decodable {
        let sample: Int
        let input: String
        let limit: Int
        let trim: Bool
        let expectedUTF16: [UInt16]
    }

    static func main() throws {
        let input = URL(fileURLWithPath: CommandLine.arguments[1])
        let samples = try JSONDecoder().decode([Sample].self, from: Data(contentsOf: input))
        var nativeUnicodeRepairs = 0
        for sample in samples {
            let value = sample.trim ? AndroidTextRules.trimmed(sample.input) : sample.input
            let actual = AndroidTextRules.prefix(value, utf16Limit: sample.limit)
            let expected = String(decoding: sample.expectedUTF16, as: UTF16.self)
            if Array(expected.utf16) != sample.expectedUTF16 { nativeUnicodeRepairs += 1 }
            precondition(Array(actual.utf16) == Array(expected.utf16),
                         "Kotlin mismatch sample \(sample.sample), limit \(sample.limit), trim \(sample.trim)")
            precondition(actual.utf16.count <= sample.limit)
        }
        print("PASS \(samples.count) Kotlin/iOS text-budget and whitespace cases; \(nativeUnicodeRepairs) cut-surrogate cases explicitly repaired to valid native Unicode")
    }
}
