//! JNI bridge exposing `minesweeper-core` to the Android overlay app.
use jni::{
    JNIEnv,
    objects::{JClass, JString},
    sys::jstring,
};

#[unsafe(no_mangle)]
pub extern "system" fn Java_kz_minesweeper_assistant_NativeSolver_solve(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
) -> jstring {
    let reply = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let input: String = env.get_string(&input).map_err(|e| e.to_string())?.into();
        minesweeper_core::protocol::solve_json(&input)
    }));
    let text = match reply {
        Ok(Ok(value)) => value,
        Ok(Err(error)) => serde_json::json!({ "error": error }).to_string(),
        Err(_) => r#"{"error":"solver panic"}"#.into(),
    };
    env.new_string(text)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
