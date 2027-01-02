import AVFoundation
import ArvioApp
import UIKit

/// Starts the app, whose screens all come from the Kotlin sources.
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    fileprivate static let root = RootController()

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        Picture.keepMoving()
        Shell.shared.start(host: Self.root, player: MpvPlayers(), telegram: Telegram(), onnx: Onnx(), speech: Speech(), frames: Frames(), sound: SoundTaps(), words: Words(), pip: Pip.shared)
        return true
    }

    func application(_ application: UIApplication, configurationForConnecting session: UISceneSession, options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let c = UISceneConfiguration(name: nil, sessionRole: session.role)
        c.delegateClass = SceneDelegate.self
        return c
    }

    func applicationDidReceiveMemoryWarning(_ application: UIApplication) { Shell.shared.lowMemory() }
}

/// Shows the app in its window and tells it what iOS does with it.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let w = UIWindow(windowScene: scene)
        w.overrideUserInterfaceStyle = .dark
        w.backgroundColor = .black
        if !AppDelegate.root.shown { AppDelegate.root.show(Shell.shared.controller()) }
        w.rootViewController = AppDelegate.root
        w.makeKeyAndVisible()
        window = w
        open(options.urlContexts)
    }

    func scene(_ scene: UIScene, openURLContexts contexts: Set<UIOpenURLContext>) { open(contexts) }
    private func open(_ c: Set<UIOpenURLContext>) { c.forEach { Shell.shared.link(url: $0.url.absoluteString) } }

    func sceneWillEnterForeground(_ scene: UIScene) { Shell.shared.toFront() }
    /// Opening the app brings the film back from the small picture, as on Android.
    func sceneDidBecomeActive(_ scene: UIScene) { Shell.shared.active(); Pip.shared.toFront() }
    func sceneWillResignActive(_ scene: UIScene) { Shell.shared.inactive() }
    func sceneDidEnterBackground(_ scene: UIScene) { Pip.shared.toBack(); Shell.shared.toBack() }
}

/// Holds the app's page: how it may turn and whether the bars of iOS show is up to the app.
final class RootController: UIViewController, ShellHost {
    private var page: UIViewController?
    var shown: Bool { page != nil }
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
