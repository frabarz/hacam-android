mod session;

use std::ffi::c_void;

use jni::objects::{JByteArray, JClass, JObject, JValue};
use jni::sys::{jboolean, jbyteArray, jint, jlong, jobject, jstring};
use jni::JNIEnv;
use session::Session;

fn session<'a>(handle: jlong) -> Option<&'a Session> {
    if handle == 0 {
        None
    } else {
        Some(unsafe { &*(handle as *const Session) })
    }
}

fn io_error(env: &mut JNIEnv, err: impl std::fmt::Display) {
    let _ = env.throw_new("java/io/IOException", err.to_string());
}

fn get_string(env: &mut JNIEnv, value: Option<&str>) -> jstring {
    match value {
        Some(s) => env
            .new_string(s)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeOpen(
    mut env: JNIEnv,
    _class: JClass,
    fd: jint,
) -> jlong {
    if fd < 0 {
        io_error(&mut env, "invalid USB file descriptor");
        return 0;
    }
    match Session::open(fd) {
        Ok(session) => Box::into_raw(session) as jlong,
        Err(e) => {
            io_error(&mut env, e);
            0
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeClose(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe { drop(Box::from_raw(handle as *mut Session)) };
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeModel(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    get_string(&mut env, session(handle).map(|s| s.model()))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeFirmware(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    get_string(&mut env, session(handle).map(|s| s.firmware()))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeProtocolVersion(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    get_string(&mut env, session(handle).map(|s| s.protocol_version()))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeThermal(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jint {
    match session(handle).map(|s| s.thermal()) {
        Some(Ok(v)) => v,
        Some(Err(e)) => { io_error(&mut env, e); -1 }
        None => { io_error(&mut env, "camera session is closed"); -1 }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeStartLive(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    resolution_code: jint,
) {
    let result = session(handle).map(|s| s.start_live(resolution_code));
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeStopLive(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.stop_live());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeNextFrame(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jobject {
    let result = match session(handle) {
        Some(s) => s.next_frame(),
        None => { io_error(&mut env, "camera session is closed"); return std::ptr::null_mut(); }
    };
    match result {
        Ok(None) => std::ptr::null_mut(),
        Ok(Some((thermal, frame))) => {
            let data: JByteArray = match env.byte_array_from_slice(&frame.data) {
                Ok(a) => a,
                Err(e) => { io_error(&mut env, e); return std::ptr::null_mut(); }
            };
            let data_obj: JObject = data.into();
            let class = match env.find_class("cl/frabarz/hacam/camera/NativeFrame") {
                Ok(c) => c,
                Err(e) => { io_error(&mut env, e); return std::ptr::null_mut(); }
            };
            let args = [
                JValue::Object(&data_obj),
                JValue::Int(thermal as i32),
                JValue::Int(frame.resolution_code as i32),
            ];
            match env.new_object(class, "([BII)V", &args) {
                Ok(obj) => obj.into_raw(),
                Err(e) => { io_error(&mut env, e); std::ptr::null_mut() }
            }
        }
        Err(e) => { io_error(&mut env, e); std::ptr::null_mut() }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeTakePhoto(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    orientation_code: jint,
    was_live: jboolean,
) -> jbyteArray {
    let result = match session(handle) {
        Some(s) => s.take_photo(orientation_code, was_live != 0),
        None => { io_error(&mut env, "camera session is closed"); return std::ptr::null_mut(); }
    };
    match result {
        Ok(bytes) => match env.byte_array_from_slice(&bytes) {
            Ok(a) => a.into_raw(),
            Err(e) => { io_error(&mut env, e); std::ptr::null_mut() }
        },
        Err(e) => { io_error(&mut env, e); std::ptr::null_mut() }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeStartRecording(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.start_recording());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeStopRecording(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.stop_recording());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativePowerOff(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.power_off());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeKeepAlive(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.keep_alive());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeReadSetting(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    setting_code: jint,
) -> jint {
    match session(handle).map(|s| s.read_setting(setting_code)) {
        Some(Ok(v)) => v,
        Some(Err(e)) => { io_error(&mut env, e); -1 }
        None => { io_error(&mut env, "camera session is closed"); -1 }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeWriteSetting(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    setting_code: jint,
    value: jint,
) {
    let result = session(handle).map(|s| s.write_setting(setting_code, value));
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_cl_frabarz_hacam_camera_RustBridge_nativeSyncDateTime(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let result = session(handle).map(|s| s.sync_datetime());
    match result {
        Some(Ok(())) => {}
        Some(Err(e)) => io_error(&mut env, e),
        None => io_error(&mut env, "camera session is closed"),
    }
}

// Keep c_void in scope for older jni sys signatures generated on some targets.
#[allow(dead_code)]
fn _unused(_: *mut c_void) {}
