//
// ArchiveTune (2026)
// © Rukamori — github.com/rukamori
// GPL-3.0 License | Contributors: see git history
// Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
//


import Foundation

enum LyricsRomanizer {
    static func romanize(_ text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let base = containsJapanese(trimmed) ? japaneseReading(trimmed) : trimmed
        guard let latin = base.applyingTransform(.toLatin, reverse: false) else { return nil }
        let collapsed = latin
            .components(separatedBy: .whitespaces)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return collapsed.isEmpty || collapsed == trimmed ? nil : collapsed
    }

    private static func containsJapanese(_ text: String) -> Bool {
        text.unicodeScalars.contains { (0x3040...0x30FF).contains($0.value) }
    }

    private static func japaneseReading(_ text: String) -> String {
        let cfText = text as CFString
        let length = CFStringGetLength(cfText)
        guard let tokenizer = CFStringTokenizerCreate(
            kCFAllocatorDefault,
            cfText,
            CFRangeMake(0, length),
            kCFStringTokenizerUnitWordBoundary,
            Locale(identifier: "ja") as CFLocale
        ) else { return text }
        let source = text as NSString
        var result = ""
        var cursor = 0
        var tokenType = CFStringTokenizerAdvanceToNextToken(tokenizer)
        while !tokenType.isEmpty {
            let range = CFStringTokenizerGetCurrentTokenRange(tokenizer)
            if range.location > cursor {
                result += source.substring(with: NSRange(location: cursor, length: range.location - cursor))
            }
            let token = source.substring(with: NSRange(location: range.location, length: range.length))
            if let latin = CFStringTokenizerCopyCurrentTokenAttribute(tokenizer, kCFStringTokenizerAttributeLatinTranscription) as? String, !latin.isEmpty {
                if !result.isEmpty, !result.hasSuffix(" ") { result += " " }
                result += latin
            } else {
                result += token
            }
            cursor = range.location + range.length
            tokenType = CFStringTokenizerAdvanceToNextToken(tokenizer)
        }
        if cursor < length {
            result += source.substring(from: cursor)
        }
        return result
    }
}
