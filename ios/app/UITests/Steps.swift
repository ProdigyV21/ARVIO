import XCTest

/// Walks through the app by a small script (ci/steps/*.txt) and keeps a picture at every `shot`.
/// Lines: restart (the app starts again, on Home) | wait <s> | until <text> [| <tap this as long as it isn't there>] (without it: the picture, which brings the player's buttons back) | field (the first text field) | tap <text> | tap? <text> | at <x> <y> (parts of the screen) | swipe up|down|left|right | type <text> | key return | link <url> | hold <text> | turn left|portrait | tree | shot <name>
final class Steps: XCTestCase {
    func testSteps() throws {
        continueAfterFailure = true
        executionTimeAllowance = 1800
        let env = ProcessInfo.processInfo.environment
        let out = URL(fileURLWithPath: env["ARVIO_OUT"] ?? NSTemporaryDirectory())
        let script = try String(contentsOfFile: env["ARVIO_STEPS"] ?? "", encoding: .utf8)
        try? FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
        let app = XCUIApplication()
        app.launchArguments = (env["ARVIO_ARGS"] ?? "-log.Dubbing YES").split(separator: " ").map(String.init)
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
            let away = app.state == .runningBackground || app.state == .runningBackgroundSuspended
            if away && !["shot", "wait", "front", "home"].contains(p[0]) { app.activate(); Thread.sleep(forTimeInterval: 2) }
            if !away && app.state != .runningForeground && p[0] != "shot" && p[0] != "wait" {
                print("STEP NOT RUNNING, starts again"); app.launch(); Thread.sleep(forTimeInterval: 8)
                if let e = find(app, "Tester") { _ = press(app, e); Thread.sleep(forTimeInterval: 8) }
            }
            print("STEP \(line) [\(app.state == .runningForeground ? "runs" : away ? "away" : "NOT RUNNING")]")
            switch p[0] {
            case "wait": Thread.sleep(forTimeInterval: Double(arg) ?? 1)
            case "tap", "tap?":
                let e = find(app, arg)
                if let e, press(app, e) {} else { print("STEP not found: \(arg)"); if p[0] == "tap" { shot(out, &n, "missing") } }
            case "restart":
                app.terminate(); app.launch(); Thread.sleep(forTimeInterval: 6)
                if let e = find(app, "Tester") { _ = press(app, e) }; Thread.sleep(forTimeInterval: 8)
                if let e = find(app, "Later", 2) { _ = press(app, e) }
            case "until":
                let w = arg.components(separatedBy: " | ")
                for _ in 0..<6 {
                    if find(app, w[0], 2) != nil { break }
                    if w.count > 1, let e = find(app, w[1], 2) { _ = press(app, e) } else if w.count == 1 { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.3)).tap() }
                    Thread.sleep(forTimeInterval: 1)
                }
            case "field":
                let e = app.descendants(matching: .any).matching(NSPredicate(format: "elementType IN %@", [XCUIElement.ElementType.textField, .textView, .searchField, .secureTextField].map { $0.rawValue })).firstMatch
                if e.waitForExistence(timeout: 5) { e.tap() } else { print("STEP not found: a text field"); shot(out, &n, "missing") }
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
            case "home": XCUIDevice.shared.press(.home)
            case "front": app.activate()
            case "tree":
                // Only what has a name or a value: the whole tree is mostly empty boxes.
                for l in app.debugDescription.split(separator: "\n") where l.contains("label:") || l.contains("value:") || l.contains("identifier:") {
                    print("TREE " + l.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ", 0x[0-9a-f]+", with: "", options: .regularExpression))
                }
            case "shot": shot(out, &n, arg)
            default: print("STEP unknown: \(line)")
            }
        }
        if app.state != .runningForeground { print("STEP NOT RUNNING at the end") }
    }

    /// A step that can't be done is a line in the log, not the end of the walk.
    override func record(_ issue: XCTIssue) { if !issue.compactDescription.contains("priority inversions") { print("STEP failed: \(issue.compactDescription)") } }

    private func find(_ app: XCUIApplication, _ text: String, _ wait: TimeInterval = 5) -> XCUIElement? {
        let same = app.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@ OR identifier == %@", text, text))
        let starts = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH[c] %@ OR identifier == %@", text, text))
        guard starts.firstMatch.waitForExistence(timeout: wait) else { return nil }
        // A button with exactly this name first: a title can start with the same word.
        for q in [same, starts] {
            let l = q.allElementsBoundByIndex.filter { $0.isHittable }
            if let e = l.first(where: { $0.elementType == .button }) ?? l.first { return e }
        }
        return starts.firstMatch
    }

    /// Taps the middle of something; false when it has just gone, as the player's buttons do by themselves.
    private func press(_ app: XCUIApplication, _ e: XCUIElement) -> Bool {
        guard e.exists else { return false }
        let f = e.frame, w = app.frame
        guard f.midX.isFinite, f.midY.isFinite, f.width > 0, w.width > 0 else { return false }
        app.coordinate(withNormalizedOffset: CGVector(dx: (f.midX - w.minX) / w.width, dy: (f.midY - w.minY) / w.height)).tap()
        return true
    }

    private func shot(_ out: URL, _ n: inout Int, _ name: String) {
        n += 1
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: out.appendingPathComponent(String(format: "%02d-%@.png", n, name)))
    }
}
