#![forbid(unsafe_code)]

fn evaluate(p: &[f32], x: f32) -> f32 {
    let scaled = x * 4.;
    let i = (scaled as usize).min(3);
    let t = scaled - i as f32;
    let b = p[i];
    let c = p[i + 1];
    let a = if i == 0 { 2. * b - c } else { p[i - 1] };
    let d = if i == 3 { 2. * c - b } else { p[i + 2] };
    let tt = t * t;
    (0.5 * (2. * b
        + (-a + c) * t
        + (2. * a - 5. * b + 4. * c - d) * tt
        + (-a + 3. * b - 3. * c + d) * (tt * t)))
        .clamp(0., 1.)
}

// Five master anchors followed by the red, green and blue anchors.
pub fn lookup(points: &[f32; 20]) -> [i32; 256] {
    std::array::from_fn(|i| {
        let v = evaluate(points, i as f32 / 255.);
        let channel = |offset| (evaluate(&points[offset..], v) * 255.).round() as i32;
        (255_i32 << 24) | (channel(5) << 16) | (channel(10) << 8) | channel(15)
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    const LINE: [f32; 5] = [0., 0.25, 0.5, 0.75, 1.];

    #[test]
    fn identity_all_codes() {
        let p = std::array::from_fn(|i| LINE[i % 5]);
        for (i, color) in lookup(&p).iter().enumerate() {
            assert_eq!(*color & 0xffffff, i as i32 * 0x10101);
        }
    }

    #[test]
    fn anchors_and_clipping() {
        for mask in 0..32 {
            let p: [f32; 5] = std::array::from_fn(|i| ((mask >> i) & 1) as f32);
            for (i, y) in p.iter().enumerate() {
                assert_eq!(evaluate(&p, i as f32 / 4.), *y);
            }
            for i in 0..=1024 {
                assert!((0.0..=1.0).contains(&evaluate(&p, i as f32 / 1024.)));
            }
        }
    }

    #[test]
    fn master_precedes_single_channel() {
        let mut p = std::array::from_fn(|i| LINE[i % 5]);
        p[..5].fill(0.25);
        p[6] = 1.;
        assert!(lookup(&p).iter().all(|v| *v as u32 == 0xffff4040));
    }
}
