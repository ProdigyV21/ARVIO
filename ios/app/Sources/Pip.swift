import AVKit
import Accelerate
import ArvioApp
import Libmpv
import UIKit

/// Picture in picture. iOS only takes pictures of its own kind for that window, so mpv paints them in memory while it is open.
final class Pip: NSObject, CompatPipHost, AVPictureInPictureControllerDelegate, AVPictureInPictureSampleBufferPlaybackDelegate {
    static let shared = Pip()
    private let layer = AVSampleBufferDisplayLayer()
    private var stage: UIView?
    private var controller: AVPictureInPictureController?
    private var player: MpvPlayer?
    private var paint: OpaquePointer?
    private var pool: CVPixelBufferPool?
    private var size = (w: 0, h: 0)
    private let queue = DispatchQueue(label: "arvio.pip", qos: .userInteractive)
    private var waiting: Timer?
    private var before = "videotoolbox"

    private func say(_ t: String) { NSLog("%@", "small picture: " + t) }

    func start(player p: CompatMpvHandle) -> Bool {
        guard AVPictureInPictureController.isPictureInPictureSupported() else { say("this device has none"); return false }
        guard self.player == nil, let p = p as? MpvPlayer, let h = p.core, let window = p.view.window else { say("no film to show"); return false }
        let w = Double(p.get(name: "dwidth") ?? "") ?? 1280, t = Double(p.get(name: "dheight") ?? "") ?? 720
        let k = min(1, 960 / max(w, 1))
        size = (max(16, Int(w * k) & ~15), max(16, Int(t * k) & ~1))
        guard makePool() else { return false }
        before = p.get(name: "hwdec") ?? before
        var painter: OpaquePointer?
        let ok = MPV_RENDER_API_TYPE_SW.withCString { api -> Bool in
            var list = [mpv_render_param(type: MPV_RENDER_PARAM_API_TYPE, data: UnsafeMutableRawPointer(mutating: api)), mpv_render_param(type: MPV_RENDER_PARAM_INVALID, data: nil)]
            return mpv_render_context_create(&painter, h, &list) >= 0
        }
        guard ok, let painter else { say("mpv can't paint it"); return false }
        player = p
        text = ""
        sent = 0
        paint = painter
        // A paused film may have given the sound back, and without that iOS opens no small picture.
        do { try AVAudioSession.sharedInstance().setActive(true) } catch { say("no sound session: \(error)") }
        // It has to be on the screen to start from; it lies under the page, where the film was.
        let v = UIView(frame: p.view.convert(p.view.bounds, to: window))
        v.isUserInteractionEnabled = false
        layer.frame = v.bounds
        layer.videoGravity = .resizeAspect
        v.layer.addSublayer(layer)
        window.insertSubview(v, at: 0)
        stage = v
        mpv_render_context_set_update_callback(painter, { c in Unmanaged<Pip>.fromOpaque(c!).takeUnretainedValue().due() }, Unmanaged.passUnretained(self).toOpaque())
        if before != "no" { _ = p.set(name: "hwdec", value: "videotoolbox-copy") }
        _ = p.set(name: "vo", value: "libmpv")
        let c = AVPictureInPictureController(contentSource: .init(sampleBufferDisplayLayer: layer, playbackDelegate: self))
        c.delegate = self
        c.canStartPictureInPictureAutomaticallyFromInline = false
        controller = c
        // It can only start once it has seen a picture.
        var tries = 0
        waiting = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { [weak self] t in
            guard let self, let c = self.controller else { t.invalidate(); return }
            tries += 1
            if c.isPictureInPicturePossible { t.invalidate(); c.startPictureInPicture() } else if tries > 40 { t.invalidate(); self.say("not possible, \(self.sent) pictures, layer \(self.layer.status.rawValue) \(String(describing: self.layer.error))"); self.end() }
        }
        return true
    }

    /// The app went to the background with the film in the small picture, so opening the app brings the film back.
    private var aside = false
    func toBack() { aside = controller?.isPictureInPictureActive == true }
    /// iOS ignores the question while the app is still on its way to the front, so this asks again until it did it.
    func toFront(_ times: Int = 10) {
        guard aside else { return }
        guard let c = controller, times > 0 else { aside = false; return }
        say("back to the page, \(c.isPictureInPictureActive)")
        c.stopPictureInPicture()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in self?.toFront(times - 1) }
    }

    func stop() { controller?.stopPictureInPicture() }

    private var sent = 0
    private var text = ""
    func line(player p: CompatMpvHandle, text t: String) {
        guard let player, p === player else { return }
        queue.async { self.text = t }
    }

    /// The subtitle at the bottom of the picture.
    private func write(_ base: UnsafeMutableRawPointer, _ step: Int) {
        guard !text.isEmpty, let c = CGContext(data: base, width: size.w, height: size.h, bitsPerComponent: 8, bytesPerRow: step, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue) else { return }
        c.translateBy(x: 0, y: CGFloat(size.h))
        c.scaleBy(x: 1, y: -1)
        UIGraphicsPushContext(c)
        let p = NSMutableParagraphStyle()
        p.alignment = .center
        let w = CGFloat(size.w) * 0.9
        let s = NSAttributedString(string: text, attributes: [.font: UIFont.systemFont(ofSize: CGFloat(size.h) * 0.075, weight: .semibold), .foregroundColor: UIColor.white, .strokeColor: UIColor.black, .strokeWidth: -4, .paragraphStyle: p])
        let b = s.boundingRect(with: CGSize(width: w, height: CGFloat(size.h)), options: [.usesLineFragmentOrigin], context: nil)
        s.draw(with: CGRect(x: (CGFloat(size.w) - w) / 2, y: CGFloat(size.h) * 0.94 - b.height, width: w, height: b.height), options: [.usesLineFragmentOrigin], context: nil)
        UIGraphicsPopContext()
    }

    // MARK: pictures

    private func makePool() -> Bool {
        let a: [CFString: Any] = [kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey: size.w, kCVPixelBufferHeightKey: size.h, kCVPixelBufferIOSurfacePropertiesKey: [:] as CFDictionary]
        return CVPixelBufferPoolCreate(nil, nil, a as CFDictionary, &pool) == kCVReturnSuccess
    }

    private func due() { queue.async { [weak self] in self?.draw() } }

    private func draw() {
        guard let paint, mpv_render_context_update(paint) & UInt64(MPV_RENDER_UPDATE_FRAME.rawValue) != 0, let pool else { return }
        var b: CVPixelBuffer?
        guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &b) == kCVReturnSuccess, let b else { return }
        CVPixelBufferLockBaseAddress(b, [])
        let base = CVPixelBufferGetBaseAddress(b)!
        var dim: [Int32] = [Int32(size.w), Int32(size.h)]
        var step = CVPixelBufferGetBytesPerRow(b)
        let r = "bgr0".withCString { f in
            dim.withUnsafeMutableBufferPointer { d in
                withUnsafeMutablePointer(to: &step) { s -> Int32 in
                    var list = [
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_SIZE, data: UnsafeMutableRawPointer(d.baseAddress!)),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_FORMAT, data: UnsafeMutableRawPointer(mutating: f)),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_STRIDE, data: UnsafeMutableRawPointer(s)),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_POINTER, data: base),
                        mpv_render_param(type: MPV_RENDER_PARAM_INVALID, data: nil),
                    ]
                    return mpv_render_context_render(paint, &list)
                }
            }
        }
        var v = vImage_Buffer(data: base, height: vImagePixelCount(size.h), width: vImagePixelCount(size.w), rowBytes: step)
        vImageOverwriteChannelsWithScalar_ARGB8888(255, &v, &v, 0x1, vImage_Flags(kvImageNoFlags))
        if r >= 0 { write(base, step) }
        CVPixelBufferUnlockBaseAddress(b, [])
        guard r >= 0 else { return }
        var f: CMVideoFormatDescription?
        CMVideoFormatDescriptionCreateForImageBuffer(allocator: nil, imageBuffer: b, formatDescriptionOut: &f)
        var t = CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: CMClockGetTime(CMClockGetHostTimeClock()), decodeTimeStamp: .invalid)
        var s: CMSampleBuffer?
        guard let f, CMSampleBufferCreateReadyWithImageBuffer(allocator: nil, imageBuffer: b, formatDescription: f, sampleTiming: &t, sampleBufferOut: &s) == noErr, let s else { return }
        if let a = CMSampleBufferGetSampleAttachmentsArray(s, createIfNecessary: true), CFArrayGetCount(a) > 0 {
            let d = unsafeBitCast(CFArrayGetValueAtIndex(a, 0), to: CFMutableDictionary.self)
            CFDictionarySetValue(d, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(), Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
        }
        let dot = b.middle
        DispatchQueue.main.async {
            if self.layer.status == .failed || self.layer.requiresFlushToResumeDecoding { self.layer.flush() }
            self.layer.enqueue(s)
            self.sent += 1
            if self.sent % 120 == 1 { self.say("picture \(self.sent), middle \(dot), layer \(self.layer.status.rawValue) \(self.layer.isReadyForMoreMediaData) \(self.layer.bounds)") }
        }
    }

    /** The film is closed while it is in the small picture: what is given back lets go of it, and has to run before mpv ends. */
    func leave(_ p: MpvPlayer) -> () -> Void {
        guard p === player, let c = paint else { return { self.queue.sync {} } }
        player = nil
        waiting?.invalidate()
        mpv_render_context_set_update_callback(c, nil, nil)
        controller?.stopPictureInPicture()
        clean()
        DispatchQueue.main.async { Shell.shared.pip(on: false) }
        return { self.queue.sync { self.paint = nil; mpv_render_context_free(c); self.pool = nil } }
    }

    private func clean() {
        controller = nil
        layer.flushAndRemoveImage()
        stage?.removeFromSuperview()
        stage = nil
    }

    private func end() {
        waiting?.invalidate()
        guard let p = player, let c = paint else { return }
        player = nil
        say("closed after \(sent) pictures")
        mpv_render_context_set_update_callback(c, nil, nil)
        if p.core != nil {
            _ = p.set(name: "vo", value: "gpu-next")
            _ = p.set(name: "hwdec", value: before)
        }
        queue.async {
            self.paint = nil
            mpv_render_context_free(c)
            self.pool = nil
        }
        clean()
        Shell.shared.pip(on: false)
    }

    // MARK: what iOS tells

    func pictureInPictureControllerWillStartPictureInPicture(_ c: AVPictureInPictureController) { Shell.shared.pip(on: true) }
    /** As on Android, the app itself steps aside for the small picture. */
    func pictureInPictureControllerDidStartPictureInPicture(_ c: AVPictureInPictureController) {
        say("open")
        if UIApplication.shared.applicationState == .active { UIApplication.shared.perform(NSSelectorFromString("suspend")) }
    }
    func pictureInPictureControllerDidStopPictureInPicture(_ c: AVPictureInPictureController) { end() }
    func pictureInPictureController(_ c: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) { say("\(error)"); end() }
    func pictureInPictureController(_ c: AVPictureInPictureController, restoreUserInterfaceForPictureInPictureStopWithCompletionHandler done: @escaping (Bool) -> Void) { done(true) }
    func pictureInPictureController(_ c: AVPictureInPictureController, setPlaying playing: Bool) {
        if playing == paused { Shell.shared.pipButton(n: 1) }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { c.invalidatePlaybackState() }
    }
    private var paused: Bool { player?.get(name: "pause") == "yes" }
    func pictureInPictureControllerTimeRangeForPlayback(_ c: AVPictureInPictureController) -> CMTimeRange {
        let long = Double(player?.get(name: "duration") ?? "") ?? 0, at = Double(player?.get(name: "time-pos") ?? "") ?? 0
        guard long > 0 else { return CMTimeRange(start: .negativeInfinity, duration: .positiveInfinity) }
        let now = CMClockGetTime(CMClockGetHostTimeClock())
        return CMTimeRange(start: now - CMTime(seconds: at, preferredTimescale: 600), duration: CMTime(seconds: long, preferredTimescale: 600))
    }
    func pictureInPictureControllerIsPlaybackPaused(_ c: AVPictureInPictureController) -> Bool { paused }
    func pictureInPictureController(_ c: AVPictureInPictureController, didTransitionToRenderSize s: CMVideoDimensions) {}
    func pictureInPictureController(_ c: AVPictureInPictureController, skipByInterval t: CMTime, completion done: @escaping () -> Void) {
        Shell.shared.pipButton(n: t.seconds < 0 ? 0 : 2)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { c.invalidatePlaybackState(); done() }
    }
}

private extension CVPixelBuffer {
    /** The colour in the middle, for the log: whether there is a picture at all. */
    var middle: String {
        CVPixelBufferLockBaseAddress(self, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(self, .readOnly) }
        guard let d = CVPixelBufferGetBaseAddress(self) else { return "-" }
        return String(format: "%08x", d.load(fromByteOffset: CVPixelBufferGetHeight(self) / 2 * CVPixelBufferGetBytesPerRow(self) + CVPixelBufferGetWidth(self) / 2 * 4, as: UInt32.self))
    }
}
