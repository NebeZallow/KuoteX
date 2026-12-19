pub mod curve;

use jni::{
    objects::{JFloatArray, JObject},
    sys::jintArray,
    JNIEnv,
};

// Only export this JNI symbol. The numerical kernel uses no JNI or raw pointers.
#[no_mangle]
pub extern "system" fn Java_com_example_ui_editor_EditorCurves_nativeTable(
    env: JNIEnv,
    _this: JObject,
    anchors: JFloatArray,
) -> jintArray {
    let build = || -> jni::errors::Result<jintArray> {
        let mut input = [0f32; 20];
        env.get_float_array_region(&anchors, 0, &mut input)?;
        let table = env.new_int_array(256)?;
        env.set_int_array_region(&table, 0, &curve::lookup(&input))?;
        Ok(table.into_raw())
    };
    build().unwrap_or(std::ptr::null_mut())
}
