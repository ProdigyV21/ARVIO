//! polyg2p for `com.arflix.tv.ui.screens.player.dubbing.local.Polyg2p`.

use jni::JNIEnv;
use jni::objects::{JObject, JString};
use jni::sys::{jlong, jstring};
use polyg2p::{G2p, Lang};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::path::Path;
use std::ptr::null_mut;

/// `directory`: where the word lists of the languages are. 0 when it cannot be opened.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_arflix_tv_ui_screens_player_dubbing_local_Polyg2p_open(
    mut env: JNIEnv,
    _this: JObject,
    directory: JString,
) -> jlong {
    let Ok(directory) = env.get_string(&directory) else { return 0 };
    let directory: String = directory.into();
    catch_unwind(|| Box::into_raw(Box::new(G2p::new(Some(Path::new(&directory))))) as jlong).unwrap_or(0)
}

/// `text` in phonetic letters, or null when it cannot be read. The first call for a language loads its word lists.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_arflix_tv_ui_screens_player_dubbing_local_Polyg2p_pronounce(
    mut env: JNIEnv,
    _this: JObject,
    handle: jlong,
    text: JString,
    language: JString,
) -> jstring {
    // SAFETY: Kotlin passes what `open` returned, and not after `close`.
    let Some(engine) = (unsafe { (handle as *const G2p).as_ref() }) else { return null_mut() };
    let (Ok(text), Ok(language)) = (env.get_string(&text).map(String::from), env.get_string(&language).map(String::from)) else {
        return null_mut();
    };
    let Some(language) = Lang::parse(&language) else { return null_mut() };
    match catch_unwind(AssertUnwindSafe(|| engine.phonemize(&text, language))) {
        Ok(phonemes) => env.new_string(phonemes).map_or(null_mut(), |it| it.into_raw()),
        Err(_) => null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_arflix_tv_ui_screens_player_dubbing_local_Polyg2p_close(_env: JNIEnv, _this: JObject, handle: jlong) {
    if handle != 0 {
        // SAFETY: as above, and only once.
        drop(unsafe { Box::from_raw(handle as *mut G2p) });
    }
}
