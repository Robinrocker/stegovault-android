use crate::stego::*;
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::{jbyteArray, jint, jstring},
    JNIEnv,
};
use serde::Serialize;
use serde_json::{json, Value};
use std::{
    panic::{catch_unwind, AssertUnwindSafe},
    ptr,
};
use zeroize::Zeroizing;

type Result<T> = std::result::Result<T, &'static str>;
fn bytes(env: &JNIEnv, input: JByteArray) -> Result<Vec<u8>> {
    if input.is_null() {
        return Err("INVALID_IMAGE");
    }
    env.convert_byte_array(input).map_err(|_| "INVALID_IMAGE")
}
fn string(env: &mut JNIEnv, input: JString) -> Result<Zeroizing<String>> {
    if input.is_null() {
        return Err("INVALID_ARGUMENT");
    }
    let value = env.get_string(&input).map_err(|_| "INVALID_ARGUMENT")?;
    Ok(Zeroizing::new(value.into()))
}
fn response<T: Serialize>(result: Result<T>, mut defaults: Value) -> Value {
    match result {
        Ok(v) => {
            let mut obj = json!(v);
            obj["ok"] = json!(true);
            if defaults.get("error").is_some() {
                obj["error"] = json!("");
            }
            obj
        }
        Err(e) => {
            defaults["ok"] = json!(false);
            defaults["error"] = json!(e);
            defaults
        }
    }
}
fn reply<'a, T: Serialize>(
    mut env: JNIEnv<'a>,
    defaults: Value,
    f: impl FnOnce(&mut JNIEnv<'a>) -> Result<T>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| f(&mut env))).unwrap_or(Err("INTERNAL_ERROR"));
    let _ = env.exception_clear();
    let encoded = Zeroizing::new(response(result, defaults).to_string());
    env.new_string(encoded.as_str())
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_local_stegovault_nativebridge_StegoVaultNative_inspectCarrier(
    env: JNIEnv,
    _this: JObject,
    input: JByteArray,
    bits: jint,
) -> jstring {
    reply(
        env,
        json!({"width":0,"height":0,"maxPayloadBytes":0,"hasStegoHeader":false,"headerVersion":0,"embeddedBytes":0,"error":""}),
        |e| inspect_carrier(&bytes(e, input)?, bits),
    )
}
#[no_mangle]
pub extern "system" fn Java_local_stegovault_nativebridge_StegoVaultNative_embedSecret(
    mut env: JNIEnv,
    _this: JObject,
    input: JByteArray,
    text: JString,
    pass: JString,
    bits: jint,
) -> jbyteArray {
    let result = catch_unwind(AssertUnwindSafe(|| {
        embed_secret(
            &bytes(&env, input)?,
            &string(&mut env, text)?,
            &string(&mut env, pass)?,
            bits,
        )
    }));
    let _ = env.exception_clear();
    let data = result.ok().and_then(|r| r.ok()).unwrap_or_default();
    env.byte_array_from_slice(&data)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}
#[no_mangle]
pub extern "system" fn Java_local_stegovault_nativebridge_StegoVaultNative_extractSecret(
    env: JNIEnv,
    _this: JObject,
    input: JByteArray,
    pass: JString,
) -> jstring {
    reply(
        env,
        json!({"secretText":"","payloadBytes":0,"bitsPerChannel":0,"elapsedMs":0.0,"error":""}),
        |e| extract_secret(&bytes(e, input)?, &string(e, pass)?),
    )
}
#[no_mangle]
pub extern "system" fn Java_local_stegovault_nativebridge_StegoVaultNative_compareFidelity(
    env: JNIEnv,
    _this: JObject,
    original: JByteArray,
    encoded: JByteArray,
) -> jstring {
    reply(env, json!({}), |e| {
        compare_fidelity(&bytes(e, original)?, &bytes(e, encoded)?)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn contract_json() {
        let info = Inspection {
            width: 30,
            height: 40,
            max_payload_bytes: 395,
            has_stego_header: true,
            header_version: 1,
            embedded_bytes: 4,
        };
        assert_eq!(
            response(Ok(info), json!({"error":""})),
            json!({"ok":true,"width":30,"height":40,"maxPayloadBytes":395,"hasStegoHeader":true,"headerVersion":1,"embeddedBytes":4,"error":""})
        );
        let result = Secret {
            secret_text: "🔐".into(),
            payload_bytes: 4,
            bits_per_channel: 2,
            elapsed_ms: 1.25,
        };
        assert_eq!(
            response(Ok(result), json!({"error":""})),
            json!({"ok":true,"secretText":"🔐","payloadBytes":4,"bitsPerChannel":2,"elapsedMs":1.25,"error":""})
        );
        let f = Fidelity {
            psnr_db: 55.2,
            max_channel_diff: 1,
            modified_channels_pct: 1.5,
        };
        assert_eq!(
            response(Ok(f), json!({})),
            json!({"ok":true,"psnrDb":55.2,"maxChannelDiff":1,"modifiedChannelsPct":1.5})
        );
        assert_eq!(
            response::<Secret>(Err("INVALID_IMAGE"), json!({"secretText":""})),
            json!({"ok":false,"secretText":"","error":"INVALID_IMAGE"})
        );
    }
}
