//! polyg2p for Sources/Words.swift; the Android app has the same three calls in third_party/polyg2p.

use polyg2p::{G2p, Lang};
use std::ffi::{CStr, CString, c_char};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::path::Path;
use std::ptr::null_mut;

/// `directory`: where the word lists of the languages are. Null when it cannot be opened.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn arvio_words_open(directory: *const c_char) -> *mut G2p {
    let Ok(directory) = (unsafe { CStr::from_ptr(directory) }).to_str() else { return null_mut() };
    catch_unwind(|| Box::into_raw(Box::new(G2p::new(Some(Path::new(directory)))))).unwrap_or(null_mut())
}

/// `text` in phonetic letters, to be given back to `arvio_words_free`, or null when it cannot be read.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn arvio_words_say(engine: *const G2p, text: *const c_char, language: *const c_char) -> *mut c_char {
    let Some(engine) = (unsafe { engine.as_ref() }) else { return null_mut() };
    let (Ok(text), Ok(language)) = (unsafe { CStr::from_ptr(text) }.to_str(), unsafe { CStr::from_ptr(language) }.to_str()) else {
        return null_mut();
    };
    let Some(language) = Lang::parse(language) else { return null_mut() };
    match catch_unwind(AssertUnwindSafe(|| engine.phonemize(text, language))) {
        Ok(phonemes) => CString::new(phonemes).map_or(null_mut(), CString::into_raw),
        Err(_) => null_mut(),
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn arvio_words_free(text: *mut c_char) {
    if !text.is_null() {
        drop(unsafe { CString::from_raw(text) });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn arvio_words_close(engine: *mut G2p) {
    if !engine.is_null() {
        drop(unsafe { Box::from_raw(engine) });
    }
}
