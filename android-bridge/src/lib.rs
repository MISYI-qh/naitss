//! Lapisan JNI. Seluruh logika ada di `naitss-core`; di sini hanya memanggil balik
//! objek Kotlin `com.misyi.naitss.NativeBridge` dan mengubah string.
//!
//! Konvensi galat: metode Kotlin yang mengembalikan String boleh mengembalikan
//! teks berawalan `!ERR:` untuk menandakan kegagalan.
use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::jstring;
use jni::{JNIEnv, JavaVM};
use naitss_core::bridge::{run_json, Bridge};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicBool, Ordering};

static CANCEL: AtomicBool = AtomicBool::new(false);
const ERR: &str = "!ERR:";

struct JniBridge {
    vm: JavaVM,
    obj: GlobalRef,
}

impl JniBridge {
    fn call(&self, name: &str, sig: &str, args: &[JValue]) -> Result<Option<String>, String> {
        let mut env = self.vm.attach_current_thread().map_err(|e| e.to_string())?;
        let ret = env.call_method(&self.obj, name, sig, args);
        let v = match ret {
            Ok(v) => v,
            Err(e) => {
                let _ = env.exception_clear();
                return Err(format!("{name}: {e}"));
            }
        };
        let o = v.l().map_err(|e| e.to_string())?;
        if o.is_null() {
            return Ok(None);
        }
        let s: String = env
            .get_string(&JString::from(o))
            .map_err(|e| e.to_string())?
            .into();
        Ok(Some(s))
    }

    fn call_bool(&self, name: &str, sig: &str, args: &[JValue]) -> bool {
        let Ok(mut env) = self.vm.attach_current_thread() else { return false };
        match env.call_method(&self.obj, name, sig, args) {
            Ok(v) => v.z().unwrap_or(false),
            Err(_) => {
                let _ = env.exception_clear();
                false
            }
        }
    }

    fn jstr<'a>(&self, s: &str) -> Result<JObject<'a>, String> {
        let env = self.vm.attach_current_thread().map_err(|e| e.to_string())?;
        // JObject dibuat dari JString lokal milik thread terlampir; aman dipakai di panggilan berikutnya
        // selama thread yang sama (semua panggilan terjadi di thread agen).
        let js = env.new_string(s).map_err(|e| e.to_string())?;
        Ok(unsafe { JObject::from_raw(js.into_raw()) })
    }
}

fn unwrap_str(r: Result<Option<String>, String>) -> Result<String, String> {
    match r? {
        Some(s) if s.starts_with(ERR) => Err(s[ERR.len()..].to_string()),
        Some(s) => Ok(s),
        None => Err("jawaban kosong dari platform".to_string()),
    }
}

impl Bridge for JniBridge {
    fn observe(&self) -> Result<String, String> {
        unwrap_str(self.call("observe", "()Ljava/lang/String;", &[]))
    }

    fn perform(&self, action_json: &str) -> Result<(), String> {
        let a = self.jstr(action_json)?;
        let r = unwrap_str(self.call(
            "perform",
            "(Ljava/lang/String;)Ljava/lang/String;",
            &[JValue::Object(&a)],
        ));
        match r {
            Ok(s) if s.is_empty() => Ok(()),
            Ok(s) => Err(s),
            Err(e) => Err(e),
        }
    }

    fn confirm(&self, reason: &str, action_json: &str) -> bool {
        let (Ok(r), Ok(a)) = (self.jstr(reason), self.jstr(action_json)) else { return false };
        self.call_bool(
            "confirm",
            "(Ljava/lang/String;Ljava/lang/String;)Z",
            &[JValue::Object(&r), JValue::Object(&a)],
        )
    }

    fn ask(&self, question: &str) -> Option<String> {
        let q = self.jstr(question).ok()?;
        self.call(
            "ask",
            "(Ljava/lang/String;)Ljava/lang/String;",
            &[JValue::Object(&q)],
        )
        .ok()
        .flatten()
    }

    fn notify(&self, event_json: &str) {
        if let Ok(e) = self.jstr(event_json) {
            let _ = self.call("notify", "(Ljava/lang/String;)V", &[JValue::Object(&e)]);
        }
    }

    fn http(&self, request_json: &str) -> Result<String, String> {
        let r = self.jstr(request_json)?;
        unwrap_str(self.call(
            "http",
            "(Ljava/lang/String;)Ljava/lang/String;",
            &[JValue::Object(&r)],
        ))
    }
}

fn read(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|s| s.into()).unwrap_or_default()
}

/// `external fun nativeRun(config: String, task: String, bridge: NativeBridge): String`
#[no_mangle]
pub extern "system" fn Java_com_misyi_naitss_NativeCore_nativeRun<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    config: JString<'a>,
    task: JString<'a>,
    bridge: JObject<'a>,
) -> jstring {
    CANCEL.store(false, Ordering::Relaxed);
    let config = read(&mut env, &config);
    let task = read(&mut env, &task);
    let result = (|| -> Result<String, String> {
        let vm = env.get_java_vm().map_err(|e| e.to_string())?;
        let obj = env.new_global_ref(&bridge).map_err(|e| e.to_string())?;
        let b = JniBridge { vm, obj };
        catch_unwind(AssertUnwindSafe(|| run_json(&config, &task, &b, &CANCEL)))
            .map_err(|_| "kesalahan internal pada inti agen".to_string())
    })();
    let out = result.unwrap_or_else(|m| format!(r#"{{"outcome":"error","message":{:?}}}"#, m));
    env.new_string(out).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// `external fun nativeCancel()`
#[no_mangle]
pub extern "system" fn Java_com_misyi_naitss_NativeCore_nativeCancel<'a>(
    _env: JNIEnv<'a>,
    _class: JClass<'a>,
) {
    CANCEL.store(true, Ordering::Relaxed);
}
