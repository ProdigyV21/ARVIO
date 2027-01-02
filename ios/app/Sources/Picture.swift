import Foundation
import ObjectiveC

/// The page is drawn in three pictures that take turns. When the graphics chip never reports one back,
/// Compose waits for it for ever: the app works on, but the screen stands still. Starting over with
/// fresh pictures after a second without one gets it going again.
enum Picture {
    static func keepMoving() {
        let next = NSSelectorFromString("nextDrawable"), drain = NSSelectorFromString("drainDrawables")
        guard let c = NSClassFromString("CMPMetalLayer"), let m = class_getInstanceMethod(c, next), let d = class_getInstanceMethod(c, drain) else {
            NSLog("picture: no layer to watch")
            return
        }
        typealias Next = @convention(c) (AnyObject, Selector) -> Unmanaged<AnyObject>?
        typealias Drain = @convention(c) (AnyObject, Selector) -> Void
        let ask = unsafeBitCast(method_getImplementation(m), to: Next.self)
        let clear = unsafeBitCast(method_getImplementation(d), to: Drain.self)
        let watched: @convention(block) (AnyObject) -> Unmanaged<AnyObject>? = { layer in
            if let p = ask(layer, next) { return p }
            NSLog("picture: none came back, starting over")
            clear(layer, drain)
            return ask(layer, next)
        }
        method_setImplementation(m, imp_implementationWithBlock(watched))
    }
}
