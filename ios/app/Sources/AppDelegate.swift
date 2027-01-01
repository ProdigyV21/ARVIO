import AVFoundation
import ArvioApp
import UIKit

/// Starts the app, whose screens all come from the Kotlin sources, and tells it what iOS does with it.
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    private let root = RootController()

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.overrideUserInterfaceStyle = .dark
        w.backgroundColor = .black
        Shell.shared.start(host: root, player: MpvPlayers(), telegram: Telegram(), onnx: Onnx(), speech: Speech(), frames: Frames(), sound: SoundTaps())
        root.show(Shell.shared.controller())
        w.rootViewController = root
        w.makeKeyAndVisible()
        window = w
        return true
    }

    func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        Shell.shared.link(url: url.absoluteString)
        return true
    }

    func applicationWillEnterForeground(_ application: UIApplication) { Shell.shared.toFront() }
    func applicationDidBecomeActive(_ application: UIApplication) { Shell.shared.active() }
    func applicationWillResignActive(_ application: UIApplication) { Shell.shared.inactive() }
    func applicationDidEnterBackground(_ application: UIApplication) { Shell.shared.toBack() }
    func applicationDidReceiveMemoryWarning(_ application: UIApplication) { Shell.shared.lowMemory() }
}

/// Holds the app's page: how it may turn and whether the bars of iOS show is up to the app.
final class RootController: UIViewController, ShellHost {
    private var page: UIViewController?
    private var wanted: UIInterfaceOrientationMask = .all
    private var hidden = false
    private var cover: UIView?

    func show(_ c: UIViewController) {
        page = c
        addChild(c)
        c.view.frame = view.bounds
        c.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(c.view)
        c.didMove(toParent: self)
        // The launch screen stays until the app has its first picture.
        let v = UIView(frame: view.bounds)
        v.backgroundColor = UIColor(named: "LaunchColor") ?? .black
        v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        v.isUserInteractionEnabled = false
        if let i = UIImage(named: "LaunchLogo") {
            let p = UIImageView(image: i)
            p.contentMode = .scaleAspectFit
            p.frame = CGRect(x: v.bounds.midX - 72, y: v.bounds.midY - 72, width: 144, height: 144)
            p.autoresizingMask = [.flexibleLeftMargin, .flexibleRightMargin, .flexibleTopMargin, .flexibleBottomMargin]
            v.addSubview(p)
        }
        view.addSubview(v)
        cover = v
    }

    func ready() {
        guard let v = cover else { return }
        cover = nil
        UIView.animate(withDuration: 0.2, animations: { v.alpha = 0 }, completion: { _ in v.removeFromSuperview() })
    }

    func orientation(wanted w: Int32) {
        let pad = UIDevice.current.userInterfaceIdiom == .pad
        switch w {
        case 0: wanted = .landscapeRight
        case 1, 9, 12: wanted = .portrait
        case 7: wanted = pad ? [.portrait, .portraitUpsideDown] : .portrait
        case 6, 11: wanted = .landscape
        case 8: wanted = .landscapeLeft
        case 14: wanted = mask(of: view.window?.windowScene?.interfaceOrientation ?? .portrait)
        default: wanted = pad ? .all : .allButUpsideDown
        }
        setNeedsUpdateOfSupportedInterfaceOrientations()
        guard let s = view.window?.windowScene else { return }
        if !wanted.contains(mask(of: s.interfaceOrientation)) { s.requestGeometryUpdate(.iOS(interfaceOrientations: wanted)) { _ in } }
    }

    private func mask(of o: UIInterfaceOrientation) -> UIInterfaceOrientationMask {
        switch o {
        case .landscapeLeft: return .landscapeLeft
        case .landscapeRight: return .landscapeRight
        case .portraitUpsideDown: return .portraitUpsideDown
        default: return .portrait
        }
    }

    func bars(hidden h: Bool) {
        hidden = h
        setNeedsStatusBarAppearanceUpdate()
        setNeedsUpdateOfHomeIndicatorAutoHidden()
        setNeedsUpdateOfScreenEdgesDeferringSystemGestures()
    }

    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { wanted }
    override var prefersStatusBarHidden: Bool { hidden }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    override var prefersHomeIndicatorAutoHidden: Bool { hidden }
    override var preferredScreenEdgesDeferringSystemGestures: UIRectEdge { hidden ? [.bottom] : [] }
}
