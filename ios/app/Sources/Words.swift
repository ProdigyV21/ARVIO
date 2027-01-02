import ArvioApp
import Foundation

/// Words in phonetic letters, for the dub made on the device itself (polyg2p).
final class Words: CompatWordsHost {
    func open(directory: String) -> CompatWordsHandle? { arvio_words_open(directory).map(Language.init) }
}

private final class Language: CompatWordsHandle {
    private var engine: UnsafeMutableRawPointer?
    init(_ engine: UnsafeMutableRawPointer) { self.engine = engine }
    func say(text: String, language: String) -> String? {
        guard let engine, let p = arvio_words_say(engine, text, language) else { return nil }
        defer { arvio_words_free(p) }
        return String(cString: p)
    }
    func close() { arvio_words_close(engine); engine = nil }
    deinit { close() }
}
