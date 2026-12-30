use argon2::{Algorithm, Argon2, Params, Version};
use chacha20poly1305::{
    aead::{AeadInPlace, KeyInit},
    ChaCha20Poly1305, Nonce,
};
use image::{
    codecs::png::{CompressionType, FilterType, PngEncoder},
    ImageEncoder, ImageFormat, ImageReader, RgbaImage,
};
use serde::Serialize;
use sha2::{Digest, Sha256};
use std::{io::Cursor, time::Instant};
use zeroize::Zeroizing;

type Result<T> = std::result::Result<T, &'static str>;
const BAD: &str = "INVALID_IMAGE";
const AUTH: &str = "WRONG_PASSPHRASE_OR_CORRUPTED";
const NONE: &str = "NO_STEGO_HEADER";
const PREFIX: usize = 27; // 80 header bits and one untouched RGB channel
const OVERHEAD: usize = 16 + 12 + 16;

#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Inspection {
    pub width: u32,
    pub height: u32,
    pub max_payload_bytes: usize,
    pub has_stego_header: bool,
    pub header_version: u8,
    pub embedded_bytes: usize,
}
#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Secret {
    pub secret_text: String,
    pub payload_bytes: usize,
    pub bits_per_channel: u8,
    pub elapsed_ms: f64,
}
#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Fidelity {
    pub psnr_db: f64,
    pub max_channel_diff: u8,
    pub modified_channels_pct: f64,
}

fn decode(bytes: &[u8], png_only: bool) -> Result<RgbaImage> {
    let fmt = image::guess_format(bytes).map_err(|_| BAD)?;
    match fmt {
        ImageFormat::Png if bytes.ends_with(b"\0\0\0\0IEND\xaeB`\x82") => {}
        ImageFormat::Jpeg | ImageFormat::WebP if !png_only => {}
        _ => return Err(BAD),
    }
    let reader = || ImageReader::with_format(Cursor::new(bytes), fmt);
    let (w, h) = reader().into_dimensions().map_err(|_| BAD)?;
    if u64::from(w) * u64::from(h) > 32 * 1024 * 1024 {
        return Err(BAD);
    }
    let mut r = reader();
    let mut limits = image::Limits::default();
    limits.max_alloc = Some(256 * 1024 * 1024);
    r.limits(limits);
    Ok(r.decode().map_err(|_| BAD)?.into_rgba8())
}
fn png(img: &RgbaImage) -> Result<Vec<u8>> {
    let mut out = Vec::new();
    PngEncoder::new_with_quality(&mut out, CompressionType::Fast, FilterType::Sub)
        .write_image(
            img,
            img.width(),
            img.height(),
            image::ExtendedColorType::Rgba8,
        )
        .map_err(|_| BAD)?;
    Ok(out)
}
fn depth(bits: i32) -> Result<u8> {
    match bits {
        1 | 2 => Ok(bits as u8),
        _ => Err("INVALID_BITS_PER_CHANNEL"),
    }
}
fn capacity(img: &RgbaImage, b: u8) -> usize {
    (img.len() / 4).saturating_sub(PREFIX) * 3 * b as usize / 8
}

// Each byte occupies an integral number of RGB channels, MSB first.
fn channels(img: &mut RgbaImage, start: usize) -> impl Iterator<Item = &mut u8> {
    img.pixels_mut()
        .skip(start)
        .flat_map(|p| p.0[..3].iter_mut())
}
fn put(img: &mut RgbaImage, start: usize, b: u8, data: &[u8]) {
    let mask = (1u8 << b) - 1;
    let groups = 8 / b;
    for (i, c) in channels(img, start)
        .take(data.len() * groups as usize)
        .enumerate()
    {
        let shift = 8 - b * (1 + (i % groups as usize) as u8);
        *c = (*c & !mask) | ((data[i / groups as usize] >> shift) & mask);
    }
}
// Normalize only occupied payload bits. All remaining bits, including
// the header, padding, unused pixels and alpha, are authenticated as AAD.
fn read(img: &mut RgbaImage, start: usize, b: u8, out: &mut [u8]) {
    let mask = (1u8 << b) - 1;
    let mut it = channels(img, start);
    for byte in out {
        *byte = 0;
        for _ in 0..8 / b {
            if let Some(c) = it.next() {
                *byte = (*byte << b) | (*c & mask);
                if start == PREFIX {
                    *c &= !mask;
                }
            }
        }
    }
}
fn header(img: &mut RgbaImage) -> Result<(u8, usize)> {
    if img.len() / 4 < PREFIX {
        return Err(NONE);
    }
    let mut h = [0; 10];
    read(img, 0, 1, &mut h);
    if &h[..4] != b"STGV" {
        // A single changed pixel can affect up to three adjacent magic bits.
        let diff = u32::from_be_bytes([h[0], h[1], h[2], h[3]]) ^ u32::from_be_bytes(*b"STGV");
        return Err(
            if diff.leading_zeros() / 3 == (31 - diff.trailing_zeros()) / 3 {
                AUTH
            } else {
                NONE
            },
        );
    }
    let b = h[5];
    let len = u32::from_be_bytes([h[6], h[7], h[8], h[9]]) as usize;
    if h[4] != 1 || !matches!(b, 1 | 2) || len < OVERHEAD || len > capacity(img, b) {
        return Err(AUTH);
    }
    Ok((b, len))
}
fn aad(img: &RgbaImage) -> [u8; 32] {
    Sha256::new()
        .chain_update(img.width().to_be_bytes())
        .chain_update(img.height().to_be_bytes())
        .chain_update(img.as_raw())
        .finalize()
        .into()
}
fn cipher(pass: &str, salt: &[u8]) -> Result<ChaCha20Poly1305> {
    let mut key = Zeroizing::new([0u8; 32]);
    let params = Params::new(16384, 2, 1, Some(32)).map_err(|_| AUTH)?;
    Argon2::new(Algorithm::Argon2id, Version::V0x13, params)
        .hash_password_into(pass.as_bytes(), salt, &mut *key)
        .map_err(|_| AUTH)?;
    Ok(ChaCha20Poly1305::new((&*key).into()))
}
pub fn inspect_carrier(bytes: &[u8], bits: i32) -> Result<Inspection> {
    let b = depth(bits)?;
    let mut img = decode(bytes, false)?;
    let h = header(&mut img).ok();
    Ok(Inspection {
        width: img.width(),
        height: img.height(),
        max_payload_bytes: capacity(&img, b).saturating_sub(OVERHEAD),
        has_stego_header: h.is_some(),
        header_version: u8::from(h.is_some()),
        embedded_bytes: h.map_or(0, |(_, n)| n - OVERHEAD),
    })
}
pub fn embed_secret(bytes: &[u8], text: &str, pass: &str, bits: i32) -> Result<Vec<u8>> {
    if pass.is_empty() {
        return Err("EMPTY_PASSPHRASE");
    }
    let b = depth(bits)?;
    let mut img = decode(bytes, false)?;
    let len = text
        .len()
        .checked_add(OVERHEAD)
        .filter(|n| *n <= capacity(&img, b))
        .ok_or("INSUFFICIENT_CAPACITY")?;
    let mut h = *b"STGV\x01\0\0\0\0\0";
    h[5] = b;
    h[6..].copy_from_slice(&(len as u32).to_be_bytes());
    put(&mut img, 0, 1, &h);
    let mut packet = vec![0; len];
    read(&mut img, PREFIX, b, &mut packet);
    getrandom::getrandom(&mut packet[..28]).map_err(|_| "RNG_FAILURE")?;
    let (prefix, body) = packet.split_at_mut(28);
    let (data, tag) = body.split_at_mut(text.len());
    data.copy_from_slice(text.as_bytes());
    let mac = cipher(pass, &prefix[..16])?
        .encrypt_in_place_detached(Nonce::from_slice(&prefix[16..]), &aad(&img), data)
        .map_err(|_| AUTH)?;
    tag.copy_from_slice(&mac);
    put(&mut img, PREFIX, b, &packet);
    png(&img)
}
pub fn extract_secret(bytes: &[u8], pass: &str) -> Result<Secret> {
    let start = Instant::now();
    let mut img = decode(bytes, true)?;
    let (b, len) = header(&mut img)?;
    if pass.is_empty() {
        return Err(AUTH);
    }
    let mut packet = Zeroizing::new(vec![0; len]);
    read(&mut img, PREFIX, b, &mut packet);
    let (prefix, body) = packet.split_at_mut(28);
    let (data, tag) = body.split_at_mut(len - OVERHEAD);
    cipher(pass, &prefix[..16])?
        .decrypt_in_place_detached(
            Nonce::from_slice(&prefix[16..]),
            &aad(&img),
            data,
            (&*tag).into(),
        )
        .map_err(|_| AUTH)?;
    Ok(Secret {
        secret_text: std::str::from_utf8(data).map_err(|_| AUTH)?.to_owned(),
        payload_bytes: data.len(),
        bits_per_channel: b,
        elapsed_ms: start.elapsed().as_secs_f64() * 1000.,
    })
}
pub fn compare_fidelity(original: &[u8], encoded: &[u8]) -> Result<Fidelity> {
    let a = decode(original, false)?;
    let b = decode(encoded, true)?;
    if a.dimensions() != b.dimensions() {
        return Err("DIMENSION_MISMATCH");
    }
    let mut sum = 0u64;
    let mut changed = 0u64;
    let mut max = 0;
    for (p, q) in a.pixels().zip(b.pixels()) {
        for i in 0..3 {
            let d = p[i].abs_diff(q[i]);
            max = max.max(d);
            sum += u64::from(d).pow(2);
            changed += u64::from(d != 0);
        }
    }
    let n = (a.len() / 4 * 3) as f64;
    let mse = sum as f64 / n;
    Ok(Fidelity {
        psnr_db: 10. * (65025. / mse).log10(),
        max_channel_diff: max,
        modified_channels_pct: 100. * changed as f64 / n,
    })
}
