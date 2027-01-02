import XCTest

/// Walks through the app by a small script (ci/steps/*.txt) and keeps a picture at every `shot`.
/// Lines: wait <s> | tap <text> | tap? <text> | at <x> <y> (parts of the screen) | swipe up|down|left|right | type <text> | key return | link <url> | hold <text> | turn left|portrait | tree | shot <name>
final class Steps: XCTestCase {
    func testSteps() throws {
        continueAfterFailure = true
        executionTimeAllowance = 1800
        let env = ProcessInfo.processInfo.environment
        let out = URL(fileURLWithPath: env["ARVIO_OUT"] ?? NSTemporaryDirectory())
        let script = try String(contentsOfFile: env["ARVIO_STEPS"] ?? "", encoding: .utf8)
        try? FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
        let app = XCUIApplication()
        app.launchArguments = (env["ARVIO_ARGS"] ?? "").split(separator: " ").map(String.init)
        // The system's own questions (local network, notifications).
        addUIInterruptionMonitor(withDescription: "system") { a in
            for n in ["Allow", "OK", "Allow While Using App"] where a.buttons[n].exists { a.buttons[n].tap(); return true }
            return false
        }
        app.launch()
        var n = 0
        for raw in script.split(separator: "\n") {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.isEmpty || line.hasPrefix("#") { continue }
            let p = line.split(separator: " ", maxSplits: 1).map(String.init)
            let arg = p.count > 1 ? p[1] : ""
            // After a crash the walk goes on in the started app, so that one fault doesn't hide the next.
            if app.state != .runningForeground && p[0] != "shot" && p[0] != "wait" {
                print("STEP NOT RUNNING, starts again"); app.launch(); Thread.sleep(forTimeInterval: 8)
                if let e = find(app, "Tester") { e.tap(); Thread.sleep(forTimeInterval: 8) }
            }
            print("STEP \(line) [\(app.state == .runningForeground ? "runs" : "NOT RUNNING")]")
            switch p[0] {
            case "wait": Thread.sleep(forTimeInterval: Double(arg) ?? 1)
            case "tap", "tap?":
                let e = find(app, arg)
                if let e { e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() } else { print("STEP not found: \(arg)"); if p[0] == "tap" { shot(out, &n, "missing") } }
            case "at":
                let c = arg.split(separator: " ").compactMap { Double($0) }
                app.coordinate(withNormalizedOffset: CGVector(dx: c[0], dy: c[1])).tap()
            case "swipe":
                let (a, b): (CGVector, CGVector)
                switch arg {
                case "up": (a, b) = (CGVector(dx: 0.5, dy: 0.75), CGVector(dx: 0.5, dy: 0.25))
                case "down": (a, b) = (CGVector(dx: 0.5, dy: 0.3), CGVector(dx: 0.5, dy: 0.8))
                case "left": (a, b) = (CGVector(dx: 0.85, dy: 0.5), CGVector(dx: 0.15, dy: 0.5))
                default: (a, b) = (CGVector(dx: 0.15, dy: 0.5), CGVector(dx: 0.85, dy: 0.5))
                }
                app.coordinate(withNormalizedOffset: a).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: b))
            case "type": app.typeText(arg)
            case "key": app.typeText("\n")
            case "link":
                XCUIDevice.shared.system.open(URL(string: arg)!)
                let b = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Open"]
                if b.waitForExistence(timeout: 3) { b.tap() }
            case "hold": if let e = find(app, arg) { e.press(forDuration: 1.2) } else { print("STEP not found: \(arg)") }
            case "turn": XCUIDevice.shared.orientation = arg == "left" ? .landscapeLeft : .portrait
            case "tree": print(app.debugDescription)
            case "shot": shot(out, &n, arg)
            default: print("STEP unknown: \(line)")
            }
        }
        XCTAssertEqual(app.state, .runningForeground)
    }

    private func find(_ app: XCUIApplication, _ text: String) -> XCUIElement? {
        let q = app.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@ OR label BEGINSWITH[c] %@", text, text))
        return q.firstMatch.waitForExistence(timeout: 5) ? q.allElementsBoundByIndex.first { $0.isHittable } ?? q.firstMatch : nil
    }

    private func shot(_ out: URL, _ n: inout Int, _ name: String) {
        n += 1
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: out.appendingPathComponent(String(format: "%02d-%@.png", n, name)))
    }
}
