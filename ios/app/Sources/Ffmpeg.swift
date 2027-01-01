import ArvioApp
import Foundation
import Libavcodec
import Libavformat
import Libavutil
import Libswresample
import Libswscale

private let noTime = Int64.min
private let again = -Int32(EAGAIN)
private let micro = AVRational(num: 1, den: 1_000_000)

/// A film or channel opened for reading beside the player: one of its streams, decoded.
private class MediaReader {
    fileprivate var format: UnsafeMutablePointer<AVFormatContext>?
    fileprivate var codec: UnsafeMutablePointer<AVCodecContext>?
    fileprivate var index: Int32 = -1
    fileprivate let packet = av_packet_alloc()
    fileprivate let frame = av_frame_alloc()
    /// Not zero: whatever is being read ends at once.
    private let halt = UnsafeMutablePointer<Int32>.allocate(capacity: 1)

    init() { halt.pointee = 0 }

    func open(_ url: String, type: AVMediaType, headers: [String: String] = [:], agent: String? = nil, skipToKeys: Bool = false, pick: (UnsafeMutablePointer<AVFormatContext>) -> Int32? = { _ in nil }) -> Bool {
        guard let f = avformat_alloc_context() else { return false }
        f.pointee.interrupt_callback = AVIOInterruptCB(callback: { p in p!.assumingMemoryBound(to: Int32.self).pointee }, opaque: halt)
        var o: OpaquePointer?
        av_dict_set(&o, "rw_timeout", "15000000", 0)
        av_dict_set(&o, "reconnect", "1", 0)
        if let agent { av_dict_set(&o, "user_agent", agent, 0) }
        if !headers.isEmpty { av_dict_set(&o, "headers", headers.map { "\($0.key): \($0.value)\r\n" }.joined(), 0) }
        var p: UnsafeMutablePointer<AVFormatContext>? = f
        let r = avformat_open_input(&p, url, nil, &o)
        av_dict_free(&o)
        guard r >= 0, let p else { return false }
        format = p
        guard avformat_find_stream_info(p, nil) >= 0 else { return false }
        index = pick(p) ?? av_find_best_stream(p, type, -1, -1, nil, 0)
        guard index >= 0, let s = p.pointee.streams[Int(index)], let d = avcodec_find_decoder(s.pointee.codecpar.pointee.codec_id), let c = avcodec_alloc_context3(d) else { return false }
        codec = c
        avcodec_parameters_to_context(c, s.pointee.codecpar)
        c.pointee.pkt_timebase = s.pointee.time_base
        c.pointee.thread_count = 2
        for i in 0..<Int(p.pointee.nb_streams) where Int32(i) != index { p.pointee.streams[i]!.pointee.discard = AVDISCARD_ALL }
        if skipToKeys { c.pointee.skip_frame = AVDISCARD_NONKEY; s.pointee.discard = AVDISCARD_NONKEY }
        return avcodec_open2(c, d, nil) >= 0
    }

    private var base: AVRational { format!.pointee.streams[Int(index)]!.pointee.time_base }
    private var start: Int64 { let s = format!.pointee.start_time; return s == noTime ? 0 : s }

    func jump(toUs us: Int64) -> Bool {
        guard let format, let codec else { return false }
        let t = av_rescale_q(us + start, micro, base)
        let ok = av_seek_frame(format, index, t, AVSEEK_FLAG_BACKWARD) >= 0
        avcodec_flush_buffers(codec)
        return ok
    }

    /// The next decoded piece is in `frame`. False at the end, or when reading fails.
    func next() -> Bool {
        guard let format, let codec, let packet, let frame else { return false }
        while halt.pointee == 0 {
            let r = avcodec_receive_frame(codec, frame)
            if r >= 0 { return true }
            if r != again { return false }
            while true {
                let k = av_read_frame(format, packet)
                if k < 0 { avcodec_send_packet(codec, nil); break }
                let mine = packet.pointee.stream_index == index
                if mine { avcodec_send_packet(codec, packet) }
                av_packet_unref(packet)
                if mine { break }
            }
        }
        return false
    }

    var timeUs: Int64 {
        let t = frame!.pointee.best_effort_timestamp
        return t == noTime ? -1 : av_rescale_q(t, base, micro) - start
    }

    func halt(_ on: Bool) { halt.pointee = on ? 1 : 0 }

    deinit {
        avcodec_free_context(&codec)
        avformat_close_input(&format)
        var p = packet, f = frame
        av_packet_free(&p)
        av_frame_free(&f)
        halt.deallocate()
    }
}

/// Pictures out of a film, for the seek bar.
final class Frames: CompatFrameHost {
    func open(url: String) -> CompatFrameReader? {
        let r = MediaReader()
        return r.open(url, type: AVMEDIA_TYPE_VIDEO, skipToKeys: true) ? FilmPictures(r) : nil
    }
}

private final class FilmPictures: CompatFrameReader {
    private var r: MediaReader?
    init(_ r: MediaReader) { self.r = r }

    func picture(positionMs: Int64, maxWidth: Int32, maxHeight: Int32) -> CompatFilmPicture? {
        guard let r, let f = r.frame else { return nil }
        r.halt(false)
        guard r.jump(toUs: positionMs * 1000), r.next() else { return nil }
        let at = max(r.timeUs, 0) / 1000
        let w = f.pointee.width, h = f.pointee.height
        guard w > 0, h > 0 else { return nil }
        let a = f.pointee.sample_aspect_ratio
        let shape = Double(w) / Double(h) * (a.num > 0 && a.den > 0 ? Double(a.num) / Double(a.den) : 1)
        var ow = Double(maxWidth), oh = ow / shape
        if oh > Double(maxHeight) { oh = Double(maxHeight); ow = oh * shape }
        let pw = max(2, Int32(ow) & ~1), ph = max(2, Int32(oh) & ~1)
        guard let s = sws_getContext(w, h, AVPixelFormat(rawValue: f.pointee.format), pw, ph, AV_PIX_FMT_RGBA, Int32(SWS_BILINEAR.rawValue), nil, nil, nil) else { return nil }
        defer { sws_freeContext(s) }
        let d = NSMutableData(length: Int(pw * ph * 4))!
        var out: [UnsafeMutablePointer<UInt8>?] = [d.mutableBytes.assumingMemoryBound(to: UInt8.self), nil, nil, nil]
        var step: [Int32] = [pw * 4, 0, 0, 0]
        let done = withUnsafePointer(to: &f.pointee.data) { p in
            p.withMemoryRebound(to: UnsafePointer<UInt8>?.self, capacity: 8) { src in
                withUnsafePointer(to: &f.pointee.linesize) { q in q.withMemoryRebound(to: Int32.self, capacity: 8) { sws_scale(s, src, $0, 0, h, &out, &step) } }
            }
        }
        return done > 0 ? CompatFilmPicture(rgba: d as Data, width: pw, height: ph, positionMs: at) : nil
    }

    func stop() { r?.halt(true) }
    func close() { r = nil }
}

/// The sound of a film or channel, read ahead of the player: one channel at 16,000 a second.
final class SoundTaps: CompatSoundTapHost {
    func open(url: String, headers: [String: String], agent: String?, language: String?, track: Int32) -> CompatSoundReader? {
        let r = MediaReader()
        let ok = r.open(url, type: AVMEDIA_TYPE_AUDIO, headers: headers, agent: agent) { f in
            let all = (0..<Int(f.pointee.nb_streams)).filter { f.pointee.streams[$0]!.pointee.codecpar.pointee.codec_type == AVMEDIA_TYPE_AUDIO }
            if track >= 0, Int(track) < all.count { return Int32(all[Int(track)]) }
            guard let language else { return nil }
            return all.first { i in av_dict_get(f.pointee.streams[i]!.pointee.metadata, "language", nil, 0).map { String(cString: $0.pointee.value) == language } ?? false }.map { Int32($0) }
        }
        return ok ? Sound(r) : nil
    }
}

private final class Sound: CompatSoundReader {
    private var r: MediaReader?
    private var swr: OpaquePointer?
    private(set) var failure: String?
    private var shape = (Int32(0), Int32(0), Int32(0))
    init(_ r: MediaReader) { self.r = r }

    func seek(positionMs: Int64) {
        r?.halt(false)
        _ = r?.jump(toUs: positionMs * 1000)
        swr_free(&swr)
    }

    func read() -> CompatSoundPiece? {
        guard let r, let f = r.frame else { return nil }
        let out = NSMutableData()
        var at: Int64 = -1
        // Half a second at a time keeps the number of calls low.
        while out.length < 8000 * 4 {
            guard r.next() else { break }
            let now = (f.pointee.sample_rate, f.pointee.ch_layout.nb_channels, f.pointee.format)
            if swr == nil || now != shape {
                swr_free(&swr)
                shape = now
                var mono = AVChannelLayout()
                av_channel_layout_default(&mono, 1)
                guard swr_alloc_set_opts2(&swr, &mono, AV_SAMPLE_FMT_FLT, 16000, &f.pointee.ch_layout, AVSampleFormat(rawValue: f.pointee.format), f.pointee.sample_rate, 0, nil) >= 0, swr_init(swr) >= 0 else {
                    failure = "This sound can't be read"
                    return nil
                }
            }
            if at < 0 { at = r.timeUs }
            let room = swr_get_out_samples(swr, f.pointee.nb_samples)
            guard room > 0 else { continue }
            var piece = [Float](repeating: 0, count: Int(room))
            let n = piece.withUnsafeMutableBytes { b -> Int32 in
                var o: UnsafeMutablePointer<UInt8>? = b.baseAddress!.assumingMemoryBound(to: UInt8.self)
                let src = UnsafeMutableRawPointer(f.pointee.extended_data)!.assumingMemoryBound(to: UnsafePointer<UInt8>?.self)
                return swr_convert(swr, &o, room, src, f.pointee.nb_samples)
            }
            if n > 0 { piece.withUnsafeBytes { out.append($0.baseAddress!, length: Int(n) * 4) } }
        }
        return out.length == 0 ? nil : CompatSoundPiece(samples: out as Data, positionUs: max(at, 0))
    }

    func stop() { r?.halt(true) }
    func close() { swr_free(&swr); r = nil }
}
