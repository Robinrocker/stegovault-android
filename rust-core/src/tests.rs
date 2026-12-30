use super::stego::*;
use image::{DynamicImage, ImageFormat, Rgba, RgbaImage};
use std::io::Cursor;

const TEXT: &str = "隐写 Vault 🔐\0🎉";
const PASS: &str = "🧪测试用例";
const AUTH: &str = "WRONG_PASSPHRASE_OR_CORRUPTED";

fn image(w: u32, h: u32) -> RgbaImage {
    RgbaImage::from_fn(w, h, |x, y| {
        Rgba([x as u8, y as u8, (x * y) as u8, (x + y) as u8])
    })
}
fn encode(img: RgbaImage, format: ImageFormat) -> Vec<u8> {
    let mut out = Cursor::new(Vec::new());
    let mut d = DynamicImage::ImageRgba8(img);
    if format == ImageFormat::Jpeg {
        d = DynamicImage::ImageRgb8(d.into_rgb8());
    }
    d.write_to(&mut out, format).unwrap();
    out.into_inner()
}
fn png(img: RgbaImage) -> Vec<u8> {
    encode(img, ImageFormat::Png)
}
fn decode(data: &[u8]) -> RgbaImage {
    image::load_from_memory(data).unwrap().into_rgba8()
}

#[test]
fn both_depths_layout_roundtrip_and_fidelity() {
    let img = image(96, 64);
    let src = png(img.clone());
    for bits in [1, 2] {
        let data = embed_secret(&src, TEXT, PASS, bits).unwrap();
        assert_ne!(data, embed_secret(&src, TEXT, PASS, bits).unwrap());
        let info = inspect_carrier(&data, 3 - bits).unwrap();
        assert!(info.has_stego_header);
        assert_eq!(
            (
                info.width,
                info.height,
                info.header_version,
                info.embedded_bytes
            ),
            (96, 64, 1, TEXT.len())
        );
        let coded = decode(&data);
        let mut raw = [0u8; 10];
        for (i, v) in coded
            .pixels()
            .flat_map(|p| p.0[..3].iter())
            .take(80)
            .enumerate()
        {
            raw[i / 8] |= (v & 1) << (7 - i % 8);
        }
        assert_eq!(&raw[..5], b"STGV\x01");
        assert_eq!(raw[5], bits as u8);
        assert_eq!(&raw[6..], &((TEXT.len() + 44) as u32).to_be_bytes());
        assert_eq!(coded.get_pixel(26, 0)[2], img.get_pixel(26, 0)[2]);
        assert!(img.pixels().zip(coded.pixels()).all(|(a, b)| a[3] == b[3]));
        let result = extract_secret(&data, PASS).unwrap();
        assert_eq!(result.secret_text, TEXT);
        assert_eq!(result.payload_bytes, TEXT.len());
        assert_eq!(result.bits_per_channel, bits as u8);
        assert_eq!(extract_secret(&data, "❌").unwrap_err(), AUTH);
        let f = compare_fidelity(&src, &data).unwrap();
        assert!(f.psnr_db > 50. && f.max_channel_diff < 1 << bits && f.modified_channels_pct > 0.);
    }
}

#[test]
fn authenticated_pixels() {
    for b in [1, 2] {
        let data = embed_secret(&png(image(512, 1)), TEXT, PASS, b).unwrap();
        // Magic, version, flag, length, padding, salt, nonce, ciphertext, tag, high bit, alpha, unused tail.
        for (x, c, mask) in [
            (0, 0, 1),
            (12, 1, 1),
            (15, 2, 1),
            (17, 0, 1),
            (26, 2, 1),
            (27, 0, 1),
            (27 + 128 / (3 * b), 2, 1),
            (27 + 224 / (3 * b), 2, 1),
            (27 + ((28 + TEXT.len() as i32) * 8) / (3 * b), 2, 1),
            (28, 1, 128),
            (0, 3, 1),
            (511, 0, 1),
        ] {
            let mut changed = decode(&data);
            changed.get_pixel_mut(x as u32, 0)[c] ^= mask;
            assert_eq!(extract_secret(&png(changed), PASS).unwrap_err(), AUTH);
        }
    }
}

#[test]
fn exact_capacity_and_overflow() {
    let src = png(image(20, 10));
    for b in [1, 2] {
        let n = inspect_carrier(&src, b).unwrap().max_payload_bytes;
        assert_eq!(n, 173 * 3 * b as usize / 8 - 44);
        let text = "a".repeat(n);
        let data = embed_secret(&src, &text, PASS, b).unwrap();
        assert_eq!(extract_secret(&data, PASS).unwrap().secret_text, text);
        assert_eq!(
            embed_secret(&src, &(text + "a"), PASS, b).unwrap_err(),
            "INSUFFICIENT_CAPACITY"
        );
    }
    assert!(embed_secret(&png(image(1, 1)), "", PASS, 1).is_err());
}
#[test]
fn malformed_and_invalid_inputs() {
    let src = png(image(40, 40));
    assert_eq!(extract_secret(&src, PASS).unwrap_err(), "NO_STEGO_HEADER");
    assert!(embed_secret(&src, TEXT, "", 1).is_err());
    for b in [-1, 0, 3, 257] {
        assert!(inspect_carrier(&src, b).is_err());
        assert!(embed_secret(&src, TEXT, PASS, b).is_err());
    }
    for bad in [&[][..], b"invalid", &src[..8], &src[..src.len() - 1]] {
        assert!(inspect_carrier(bad, 1).is_err());
        assert!(embed_secret(bad, TEXT, PASS, 1).is_err());
        assert_eq!(extract_secret(bad, PASS).unwrap_err(), "INVALID_IMAGE");
        assert!(compare_fidelity(&src, bad).is_err());
    }
    assert!(compare_fidelity(&src, &png(image(2, 2))).is_err());
}
#[test]
fn jpeg_and_webp_carriers_only() {
    for fmt in [ImageFormat::Jpeg, ImageFormat::WebP] {
        let src = encode(image(40, 40), fmt);
        assert_eq!(extract_secret(&src, PASS).unwrap_err(), "INVALID_IMAGE");
        let out = embed_secret(&src, TEXT, PASS, 1).unwrap();
        assert_eq!(extract_secret(&out, PASS).unwrap().secret_text, TEXT);
        assert!(compare_fidelity(&src, &out).unwrap().psnr_db > 50.);
    }
}
#[test]
fn exact_rgb_metrics_ignore_alpha() {
    let src = png(image(2, 1));
    let mut altered = image(2, 1);
    altered.get_pixel_mut(0, 0).0 = [3, 4, 0, 255];
    let f = compare_fidelity(&src, &png(altered)).unwrap();
    assert_eq!(f.max_channel_diff, 4);
    assert!((f.modified_channels_pct - 100. / 3.).abs() < 1e-10);
    assert!((f.psnr_db - 10. * (65025f64 * 6. / 25.).log10()).abs() < 1e-10);
    assert!(compare_fidelity(&src, &src).unwrap().psnr_db.is_infinite());
}
