import ArvioApp
import Foundation
import TDLibFramework

/// Telegram's own library, spoken to in JSON.
final class Telegram: CompatTelegramHost {
    private static let quiet: Void = { _ = td_execute("{\"@type\":\"setLogVerbosityLevel\",\"new_verbosity_level\":1}") }()
    func create() -> Int32 { _ = Self.quiet; return td_create_client_id() }
    func send(client: Int32, request: String) { td_send(client, request) }
    func receive(seconds: Double) -> String? { td_receive(seconds).map { String(cString: $0) } }
    func execute(request: String) -> String? { td_execute(request).map { String(cString: $0) } }
}
