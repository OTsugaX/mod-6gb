//! JNI entry points for the RustBoost native layer.
//!
//! Java class: `com.rustboost.nativebridge.NativeLib`
//! Every entry point is defensive: bad arguments return a negative value
//! instead of throwing, so a native failure can never crash the game.

mod kernels;

use jni::objects::{JClass, JDoubleArray, JFloatArray, JLongArray, JIntArray};
use jni::sys::{jdouble, jint, jstring};
use jni::JNIEnv;

use kernels as k;

const ERR: jint = -1;

/// Copies an array into a `Vec`. A null array becomes an empty `Vec`.
fn doubles(env: &mut JNIEnv, array: &JDoubleArray) -> Option<Vec<f64>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0.0f64; len];
    if len > 0 {
        env.get_double_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn floats(env: &mut JNIEnv, array: &JFloatArray) -> Option<Vec<f32>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0.0f32; len];
    if len > 0 {
        env.get_float_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn longs(env: &mut JNIEnv, array: &JLongArray) -> Option<Vec<i64>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0i64; len];
    if len > 0 {
        env.get_long_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn write_mask(env: &mut JNIEnv, array: &JLongArray, mask: &[i64]) {
    if array.is_null() || mask.is_empty() {
        return;
    }
    let _ = env.set_long_array_region(array, 0, mask);
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_distMask(
    mut env: JNIEnv,
    _class: JClass,
    cx: jdouble,
    cy: jdouble,
    cz: jdouble,
    max_sq: jdouble,
    xs: JDoubleArray,
    ys: JDoubleArray,
    zs: JDoubleArray,
    count: jint,
    mask: JLongArray,
) -> jint {
    let (Some(mut xs), Some(mut ys), Some(mut zs)) = (
        doubles(&mut env, &xs),
        doubles(&mut env, &ys),
        doubles(&mut env, &zs),
    ) else {
        return ERR;
    };
    let Some(mut words) = longs(&mut env, &mask) else {
        return ERR;
    };
    let n = count.max(0) as usize;
    if n < xs.len() {
        xs.truncate(n);
        ys.truncate(n);
        zs.truncate(n);
    }
    let kept = k::dist_mask(cx, cy, cz, max_sq, &xs, &ys, &zs, &mut words);
    write_mask(&mut env, &mask, &words);
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_nearestK(
    mut env: JNIEnv,
    _class: JClass,
    cx: jdouble,
    cy: jdouble,
    cz: jdouble,
    max_sq: jdouble,
    xs: JDoubleArray,
    ys: JDoubleArray,
    zs: JDoubleArray,
    count: jint,
    k: jint,
    out: JIntArray,
) -> jint {
    let (Some(mut xs), Some(mut ys), Some(mut zs)) = (
        doubles(&mut env, &xs),
        doubles(&mut env, &ys),
        doubles(&mut env, &zs),
    ) else {
        return ERR;
    };
    let n = count.max(0) as usize;
    if n < xs.len() {
        xs.truncate(n);
        ys.truncate(n);
        zs.truncate(n);
    }
    let out_len = match env.get_array_length(&out) {
        Ok(len) => len as usize,
        Err(_) => return ERR,
    };
    let mut buf = vec![0i32; out_len];
    let kept = k::nearest_k(cx, cy, cz, max_sq, &xs, &ys, &zs, k.max(0) as usize, &mut buf);
    if out_len > 0 {
        let _ = env.set_int_array_region(&out, 0, &buf);
    }
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_frustumMask(
    mut env: JNIEnv,
    _class: JClass,
    boxes: JFloatArray,
    planes: JFloatArray,
    mask: JLongArray,
) -> jint {
    let (Some(boxes), Some(planes)) = (floats(&mut env, &boxes), floats(&mut env, &planes)) else {
        return ERR;
    };
    let Some(mut words) = longs(&mut env, &mask) else {
        return ERR;
    };
    let kept = k::frustum_mask(&boxes, &planes, &mut words);
    write_mask(&mut env, &mask, &words);
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_governor(
    _env: JNIEnv,
    _class: JClass,
    current: jdouble,
    observed_ms: jdouble,
    target_ms: jdouble,
    lo: jdouble,
    hi: jdouble,
    max_step: jdouble,
) -> jdouble {
    k::governor(current, observed_ms, target_ms, lo, hi, max_step)
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    match env.new_string(concat!("rustboost-native ", env!("CARGO_PKG_VERSION"))) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
