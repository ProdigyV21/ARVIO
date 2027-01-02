import ArvioApp
import Foundation
import Libmpv
import QuartzCore
import UIKit

/// Makes the players. Each film, channel or song is one mpv of its own.
final class MpvPlayers: CompatMpvHost {
    func create(events: CompatMpvEvents, audioOnly: Bool) -> CompatMpvHandle { MpvPlayer(events: events, audioOnly: audioOnly) }
}

/// mpv draws on this through Vulkan.
final class VideoLayer: CAMetalLayer {
    // Vulkan asks for a size of one dot while it starts, which iOS then keeps.
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set { if Int(newValue.width) > 1, Int(newValue.height) > 1 { super.drawableSize = newValue } }
    }
    override var wantsExtendedDynamicRangeContent: Bool {
        get { super.wantsExtendedDynamicRangeContent }
        set {
            if Thread.isMainThread { super.wantsExtendedDynamicRangeContent = newValue } else { DispatchQueue.main.sync { super.wantsExtendedDynamicRangeContent = newValue } }
        }
    }
}

final class VideoView: UIView {
    let metal = VideoLayer()
    /// The picture got another size.
    var resized: (() -> Void)?
    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        isUserInteractionEnabled = false
        metal.contentsScale = UIScreen.main.nativeScale
        metal.framebufferOnly = true
        metal.backgroundColor = UIColor.black.cgColor
        metal.frame = CGRect(x: 0, y: 0, width: 64, height: 36)
        layer.addSublayer(metal)
    }
    required init?(coder: NSCoder) { nil }
    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.width > 1, bounds.height > 1 else { return }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        let size = CGSize(width: bounds.width * metal.contentsScale, height: bounds.height * metal.contentsScale)
        let other = size != metal.drawableSize
        metal.frame = bounds
        metal.drawableSize = size
        CATransaction.commit()
        if other { resized?() }
    }
}

final class MpvPlayer: CompatMpvHandle {
    private let video = VideoView(frame: CGRect(x: 0, y: 0, width: 64, height: 36))
    private var h: OpaquePointer?
    private var events: CompatMpvEvents?
    private let queue = DispatchQueue(label: "arvio.mpv", qos: .userInitiated)
    private var gone = false
    private static let simulator: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        return false
        #endif
    }()

    var view: UIView { video }
    /// For the small window, which draws by itself.
    var core: OpaquePointer? { h }

    /// The same list of trusted certificates as browsers have; FFmpeg can't ask iOS.
    private static func trust(_ option: (String, String) -> Void) {
        guard let ca = Bundle.main.path(forResource: "cacert", ofType: "pem") else { option("tls-verify", "no"); return }
        option("tls-ca-file", ca)
        option("tls-verify", "yes")
    }

    init(events: CompatMpvEvents, audioOnly: Bool) {
        self.events = events
        h = mpv_create()
        guard let h else { return }
        mpv_request_log_messages(h, "warn")
        func option(_ n: String, _ v: String) { mpv_set_option_string(h, n, v) }
        if audioOnly {
            option("vid", "no"); option("vo", "null"); option("force-window", "no")
        } else {
            var l = Int64(Int(bitPattern: Unmanaged.passUnretained(video.metal).toOpaque()))
            mpv_set_option(h, "wid", MPV_FORMAT_INT64, &l)
            option("vo", "gpu-next"); option("gpu-api", "vulkan"); option("gpu-context", "moltenvk")
            option("hwdec", Self.simulator ? "no" : "videotoolbox")
            option("target-colorspace-hint", "yes")
            option("video-rotate", "no")
        }
        option("config", "no"); option("terminal", "no"); option("idle", "yes"); option("keep-open", "yes"); option("input-default-bindings", "no")
        option("input-vo-keyboard", "no"); option("osc", "no"); option("ytdl", "no"); option("osd-level", "0")
        option("audio-channels", "auto-safe"); option("volume-max", "300"); option("pause", "yes")
        option("sub-auto", "no"); option("audio-file-auto", "no"); option("sub-visibility", "no"); option("sub-font-provider", "none")
        option("cache", "yes"); option("cache-secs", "60"); option("network-timeout", "30"); Self.trust(option)
        option("hls-bitrate", "max"); option("demuxer-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=4"); option("save-position-on-quit", "no")
        mpv_initialize(h)
        // mpv sees the new size by itself while it plays; a film on pause has to be woken for it.
        video.resized = { [weak self] in self?.nudge() }
        mpv_set_wakeup_callback(h, { p in Unmanaged<MpvPlayer>.fromOpaque(p!).takeUnretainedValue().wake() }, Unmanaged.passUnretained(self).toOpaque())
    }

    private func nudge() {
        guard let h else { return }
        for v in [0.00001, 0.0] { var x = v; mpv_set_property_async(h, 0, "video-pan-x", MPV_FORMAT_DOUBLE, &x) }
    }

    func command(args: [String]) -> Int32 {
        guard let h else { return -1 }
        var c: [UnsafePointer<CChar>?] = args.map { UnsafePointer(strdup($0)) }
        c.append(nil)
        defer { c.forEach { free(UnsafeMutablePointer(mutating: $0)) } }
        return mpv_command_async(h, 0, &c)
    }

    func set(name: String, value: String) -> Int32 {
        guard let h else { return -1 }
        return mpv_set_property_string(h, name, value)
    }

    func get(name: String) -> String? {
        guard let h, let c = mpv_get_property_string(h, name) else { return nil }
        defer { mpv_free(c) }
        return String(cString: c)
    }

    func observe(name: String) {
        guard let h else { return }
        mpv_observe_property(h, 0, name, MPV_FORMAT_STRING)
    }

    func destroy() {
        guard let h else { return }
        gone = true
        events = nil
        mpv_set_wakeup_callback(h, nil, nil)
        self.h = nil
        let letGo = Pip.shared.leave(self)
        // What is being drawn is finished first; that can take a moment and may need the main thread.
        let keep = self
        queue.async { letGo(); mpv_terminate_destroy(h); DispatchQueue.main.async { _ = keep.video } }
    }

    private func wake() { queue.async { [weak self] in self?.read() } }

    private func read() {
        while !gone, let h, let e = mpv_wait_event(h, 0)?.pointee, e.event_id != MPV_EVENT_NONE {
            switch e.event_id {
            case MPV_EVENT_PROPERTY_CHANGE:
                let p = e.data.assumingMemoryBound(to: mpv_event_property.self).pointee
                let n = String(cString: p.name)
                var v: String?
                if p.format == MPV_FORMAT_STRING, let d = p.data, let c = d.assumingMemoryBound(to: UnsafeMutablePointer<CChar>?.self).pointee { v = String(cString: c) }
                tell { $0.property(name: n, value: v) }
            case MPV_EVENT_LOG_MESSAGE:
                let m = e.data.assumingMemoryBound(to: mpv_event_log_message.self).pointee
                let a = String(cString: m.prefix), b = String(cString: m.level), c = String(cString: m.text)
                #if DEBUG
                NSLog("mpv %@ %@: %@", b, a, c)
                #endif
                tell { $0.log(prefix: a, level: b, text: c) }
            case MPV_EVENT_END_FILE:
                let f = e.data.assumingMemoryBound(to: mpv_event_end_file.self).pointee
                let r: String
                switch f.reason {
                case MPV_END_FILE_REASON_EOF: r = "eof"
                case MPV_END_FILE_REASON_ERROR: r = "error"
                case MPV_END_FILE_REASON_REDIRECT: r = "redirect"
                case MPV_END_FILE_REASON_QUIT: r = "quit"
                default: r = "stop"
                }
                let x = f.error
                tell { $0.event(name: "end-file", reason: r, error: x) }
            default:
                let n = String(cString: mpv_event_name(e.event_id))
                let x = e.error
                tell { $0.event(name: n, reason: nil, error: x) }
            }
        }
    }

    private func tell(_ f: @escaping (CompatMpvEvents) -> Void) { DispatchQueue.main.async { [weak self] in if let e = self?.events { f(e) } } }
}
