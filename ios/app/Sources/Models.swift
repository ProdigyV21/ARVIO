import ArvioApp
import Foundation

/// Models that run on the device itself.
final class Onnx: CompatOnnxHost {
    func open(path: String, threads: Int32) -> CompatOnnxModelHandle? {
        var e: UnsafeMutablePointer<CChar>?
        defer { free(e) }
        guard let m = arvio_onnx_open(path, threads, &e) else {
            NSLog("onnx: %@", e.map { String(cString: $0) } ?? "?")
            return nil
        }
        return OnnxModel(m)
    }
}

private final class OnnxModel: CompatOnnxModelHandle {
    private var m: OpaquePointer?
    private(set) var metadata: [String: String] = [:]
    private(set) var error: String?

    init(_ m: OpaquePointer) {
        self.m = m
        final class Box { var d: [String: String] = [:] }
        let b = Box()
        arvio_onnx_notes(m, Unmanaged.passUnretained(b).toOpaque()) { c, k, v in Unmanaged<Box>.fromOpaque(c!).takeUnretainedValue().d[String(cString: k!)] = String(cString: v!) }
        metadata = b.d
    }

    func run(inputs: [CompatOnnxValue], outputs: [String]) -> [CompatOnnxValue]? {
        guard let m else { return nil }
        // Everything that C looks at has to stay where it is until the run is over.
        let names = inputs.map { strdup($0.name) }, wanted = outputs.map { strdup($0) }
        let shapes = inputs.map { v -> UnsafeMutablePointer<Int64> in
            let p = UnsafeMutablePointer<Int64>.allocate(capacity: max(v.shape.count, 1))
            for (i, x) in v.shape.enumerated() { p[i] = x.int64Value }
            return p
        }
        let data = inputs.map { $0.data as NSData }
        defer { names.forEach { free($0) }; wanted.forEach { free($0) }; shapes.forEach { $0.deallocate() } }
        let ins = inputs.indices.map { i in
            arvio_onnx_in(name: names[i], shape: shapes[i], dims: inputs[i].shape.count, whole: inputs[i].whole ? 1 : 0, data: data[i].bytes, bytes: data[i].length)
        }
        let outs = wanted.map { UnsafePointer($0) }
        var e: UnsafeMutablePointer<CChar>?
        defer { free(e) }
        guard let r = arvio_onnx_go(m, ins, ins.count, outs, outs.count, &e) else { error = e.map { String(cString: $0) }; return nil }
        defer { arvio_onnx_done(r) }
        var all: [CompatOnnxValue] = []
        for (i, n) in outputs.enumerated() {
            var shape: UnsafePointer<Int64>?, d = 0, whole: Int32 = 0, p: UnsafeRawPointer?, b = 0
            guard arvio_onnx_result(r, i, &shape, &d, &whole, &p, &b) != 0 else { error = "No numbers in \(n)"; return nil }
            all.append(CompatOnnxValue(name: n, shape: (0..<d).map { KotlinLong(value: shape![$0]) }, whole: whole != 0, data: b == 0 ? Data() : Data(bytes: p!, count: b)))
        }
        withExtendedLifetime(data) {}
        return all
    }

    func close() { arvio_onnx_close(m); m = nil }
}

/// Hears what is said, who speaks and what kind of sound it is (sherpa-onnx).
final class Speech: CompatSpeechHost {
    func text(encoder: String, decoder: String, joiner: String, tokens: String, threads: Int32) -> CompatTextHandle? {
        var c = SherpaOnnxOfflineRecognizerConfig()
        let t = Texts()
        c.feat_config.sample_rate = 16000
        c.feat_config.feature_dim = 80
        c.model_config.transducer.encoder = t.of(encoder)
        c.model_config.transducer.decoder = t.of(decoder)
        c.model_config.transducer.joiner = t.of(joiner)
        c.model_config.tokens = t.of(tokens)
        c.model_config.num_threads = threads
        c.model_config.provider = t.of("cpu")
        c.model_config.model_type = t.of("transducer")
        c.decoding_method = t.of("greedy_search")
        return SherpaOnnxCreateOfflineRecognizer(&c).map { SpokenText($0) }
    }

    func voice(model: String) -> CompatVoiceHandle? {
        var c = SherpaOnnxSpeakerEmbeddingExtractorConfig()
        let t = Texts()
        c.model = t.of(model)
        c.num_threads = 1
        c.provider = t.of("cpu")
        return SherpaOnnxCreateSpeakerEmbeddingExtractor(&c).map { Voice($0) }
    }

    func sounds(model: String, labels: String, count: Int32) -> CompatSoundHandle? {
        var c = SherpaOnnxAudioTaggingConfig()
        let t = Texts()
        c.model.ced = t.of(model)
        c.model.num_threads = 1
        c.model.provider = t.of("cpu")
        c.labels = t.of(labels)
        c.top_k = count
        return SherpaOnnxCreateAudioTagging(&c).map { Sounds($0) }
    }
}

/// C texts that live as long as this does.
private final class Texts {
    private var all: [UnsafeMutablePointer<CChar>] = []
    func of(_ s: String) -> UnsafePointer<CChar> { let p = strdup(s)!; all.append(p); return UnsafePointer(p) }
    deinit { all.forEach { free($0) } }
}

private func floats(_ d: Data, _ f: (UnsafePointer<Float>?, Int32) -> Void) {
    d.withUnsafeBytes { f($0.bindMemory(to: Float.self).baseAddress, Int32(d.count / 4)) }
}

private final class SpokenText: CompatTextHandle {
    private var h: OpaquePointer?
    init(_ h: OpaquePointer) { self.h = h }
    func hear(samples: Data, rate: Int32) -> CompatHeardText {
        let empty = CompatHeardText(tokens: [], times: Data())
        guard let h, let s = SherpaOnnxCreateOfflineStream(h) else { return empty }
        defer { SherpaOnnxDestroyOfflineStream(s) }
        floats(samples) { SherpaOnnxAcceptWaveformOffline(s, rate, $0, $1) }
        SherpaOnnxDecodeOfflineStream(h, s)
        guard let r = SherpaOnnxGetOfflineStreamResult(s) else { return empty }
        defer { SherpaOnnxDestroyOfflineRecognizerResult(r) }
        let n = Int(r.pointee.count)
        guard n > 0, let a = r.pointee.tokens_arr else { return empty }
        let words = (0..<n).map { a[$0].map { String(cString: $0) } ?? "" }
        return CompatHeardText(tokens: words, times: r.pointee.timestamps.map { Data(bytes: $0, count: n * 4) } ?? Data())
    }
    func close() { SherpaOnnxDestroyOfflineRecognizer(h); h = nil }
}

private final class Voice: CompatVoiceHandle {
    private var h: OpaquePointer?
    init(_ h: OpaquePointer) { self.h = h }
    func print(samples: Data, rate: Int32) -> Data? {
        guard let h, let s = SherpaOnnxSpeakerEmbeddingExtractorCreateStream(h) else { return nil }
        defer { SherpaOnnxDestroyOnlineStream(s) }
        floats(samples) { SherpaOnnxOnlineStreamAcceptWaveform(s, rate, $0, $1) }
        SherpaOnnxOnlineStreamInputFinished(s)
        guard SherpaOnnxSpeakerEmbeddingExtractorIsReady(h, s) != 0, let v = SherpaOnnxSpeakerEmbeddingExtractorComputeEmbedding(h, s) else { return nil }
        defer { SherpaOnnxSpeakerEmbeddingExtractorDestroyEmbedding(v) }
        return Data(bytes: v, count: Int(SherpaOnnxSpeakerEmbeddingExtractorDim(h)) * 4)
    }
    func close() { SherpaOnnxDestroySpeakerEmbeddingExtractor(h); h = nil }
}

private final class Sounds: CompatSoundHandle {
    private var h: OpaquePointer?
    init(_ h: OpaquePointer) { self.h = h }
    func hear(samples: Data, rate: Int32, count: Int32) -> [CompatHeardSound] {
        guard let h, let s = SherpaOnnxAudioTaggingCreateOfflineStream(h) else { return [] }
        defer { SherpaOnnxDestroyOfflineStream(s) }
        floats(samples) { SherpaOnnxAcceptWaveformOffline(s, rate, $0, $1) }
        guard let r = SherpaOnnxAudioTaggingCompute(h, s, count) else { return [] }
        defer { SherpaOnnxAudioTaggingFreeResults(r) }
        var out: [CompatHeardSound] = []
        var i = 0
        while let e = r[i] { out.append(CompatHeardSound(name: String(cString: e.pointee.name), index: e.pointee.index, probability: e.pointee.prob)); i += 1 }
        return out
    }
    func close() { SherpaOnnxDestroyAudioTagging(h); h = nil }
}
