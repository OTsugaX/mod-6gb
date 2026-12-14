//! Pure computation kernels. No JNI here, so they are easy to test.

/// Fill `mask` with one bit per candidate: set when the candidate is inside
/// `max_sq` of the center point. Returns the number of kept candidates.
pub fn dist_mask(
    cx: f64,
    cy: f64,
    cz: f64,
    max_sq: f64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    mask: &mut [i64],
) -> usize {
    let n = build_mask(mask);
    let n = n.min(xs.len()).min(ys.len()).min(zs.len());
    let mut kept = 0usize;
    for i in 0..n {
        let dx = xs[i] - cx;
        let dy = ys[i] - cy;
        let dz = zs[i] - cz;
        if dx * dx + dy * dy + dz * dz <= max_sq {
            mask[i >> 6] |= 1i64 << (i & 63);
            kept += 1;
        }
    }
    kept
}

/// Same as [`dist_mask`] but keeps only the `k` nearest candidates.
/// Writes candidate indices into `out` (sorted by distance) and returns the count.
pub fn nearest_k(
    cx: f64,
    cy: f64,
    cz: f64,
    max_sq: f64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    k: usize,
    out: &mut [i32],
) -> usize {
    let n = xs.len().min(ys.len()).min(zs.len());
    let limit = k.min(out.len());
    if limit == 0 || n == 0 {
        return 0;
    }

    // Small sorted buffer, worst distance first.
    let mut best: Vec<(f64, i32)> = Vec::with_capacity(limit + 1);
    for i in 0..n {
        let dx = xs[i] - cx;
        let dy = ys[i] - cy;
        let dz = zs[i] - cz;
        let d = dx * dx + dy * dy + dz * dz;
        if d > max_sq {
            continue;
        }
        if best.len() == limit && d >= best[best.len() - 1].0 {
            continue;
        }
        let pos = best.iter().position(|(bd, _)| *bd > d).unwrap_or(best.len());
        best.insert(pos, (d, i as i32));
        if best.len() > limit {
            best.pop();
        }
    }

    for (slot, (_, idx)) in best.iter().enumerate() {
        out[slot] = *idx;
    }
    best.len()
}

/// Frustum cull for axis aligned boxes.
/// `boxes` holds 6 floats per box: min_x, min_y, min_z, max_x, max_y, max_z.
/// `planes` holds 4 floats per plane: a, b, c, d. Inside when `a*x+b*y+c*z+d >= 0`.
pub fn frustum_mask(boxes: &[f32], planes: &[f32], mask: &mut [i64]) -> usize {
    let box_count = boxes.len() / 6;
    let threshold = build_mask(mask).min(box_count);
    let plane_count = planes.len() / 4;
    let mut kept = 0usize;

    'outer: for i in 0..threshold {
        let b = &boxes[i * 6..i * 6 + 6];
        for p in 0..plane_count {
            let pl = &planes[p * 4..p * 4 + 4];
            // Pick the box corner that is most likely inside this plane.
            let x = if pl[0] >= 0.0 { b[3] } else { b[0] };
            let y = if pl[1] >= 0.0 { b[4] } else { b[1] };
            let z = if pl[2] >= 0.0 { b[5] } else { b[2] };
            if pl[0] * x + pl[1] * y + pl[2] * z + pl[3] < 0.0 {
                continue 'outer;
            }
        }
        mask[i >> 6] |= 1i64 << (i & 63);
        kept += 1;
    }
    kept
}

/// Live governor. Moves `current` toward `target_ms` from one sample.
/// The step is limited and damped so the value does not oscillate.
pub fn governor(
    current: f64,
    observed_ms: f64,
    target_ms: f64,
    lo: f64,
    hi: f64,
    max_step: f64,
) -> f64 {
    if !observed_ms.is_finite() || !target_ms.is_finite() || target_ms <= 0.0 {
        return current.clamp(lo, hi);
    }
    let error = 1.0 - (observed_ms / target_ms);
    let factor = (error * 0.18).clamp(-0.05, 0.09);
    let proposed = current * (1.0 + factor);
    let step = (proposed - current).clamp(-max_step, max_step);
    (current + step).clamp(lo, hi)
}

/// Clears the mask and returns how many candidate slots it can hold.
pub fn build_mask(mask: &mut [i64]) -> usize {
    for word in mask.iter_mut() {
        *word = 0;
    }
    mask.len() * 64
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dist_mask_keeps_only_near_points() {
        let xs = [0.0, 3.0, 10.0, 1.0];
        let ys = [0.0, 4.0, 0.0, 1.0];
        let zs = [0.0, 0.0, 0.0, 1.0];
        let mut mask = [0i64; 1];
        let kept = dist_mask(0.0, 0.0, 0.0, 25.0, &xs, &ys, &zs, &mut mask);
        assert_eq!(kept, 3);
        assert_eq!(mask[0] & 0b1111, 0b1011);
    }

    #[test]
    fn dist_mask_clears_old_bits() {
        let xs = [100.0];
        let ys = [100.0];
        let zs = [100.0];
        let mut mask = [!0i64; 2];
        let kept = dist_mask(0.0, 0.0, 0.0, 1.0, &xs, &ys, &zs, &mut mask);
        assert_eq!(kept, 0);
        assert_eq!(mask, [0, 0]);
    }

    #[test]
    fn nearest_k_sorts_by_distance() {
        let xs = [5.0, 1.0, 9.0, 2.0];
        let ys = [0.0; 4];
        let zs = [0.0; 4];
        let mut out = [-1i32; 2];
        let count = nearest_k(0.0, 0.0, 0.0, 1e9, &xs, &ys, &zs, 2, &mut out);
        assert_eq!(count, 2);
        assert_eq!(out, [1, 3]);
    }

    #[test]
    fn nearest_k_respects_radius() {
        let xs = [5.0, 1.0];
        let ys = [0.0; 2];
        let zs = [0.0; 2];
        let mut out = [-1i32; 4];
        let count = nearest_k(0.0, 0.0, 0.0, 4.0, &xs, &ys, &zs, 4, &mut out);
        assert_eq!(count, 1);
        assert_eq!(out[0], 1);
    }

    #[test]
    fn frustum_mask_keeps_boxes_before_camera() {
        // Plane facing +Z: points with z >= -1 are inside.
        let planes = [0.0, 0.0, 1.0, 1.0];
        let boxes = [
            -1.0, -1.0, 0.0, 1.0, 1.0, 1.0, // inside
            -1.0, -1.0, -10.0, 1.0, 1.0, -5.0, // behind
        ];
        let mut mask = [0i64; 1];
        let kept = frustum_mask(&boxes, &planes, &mut mask);
        assert_eq!(kept, 1);
        assert_eq!(mask[0] & 0b11, 0b01);
    }

    #[test]
    fn governor_shrinks_on_overrun() {
        let next = governor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        assert!(next < 100.0);
        assert!(next >= 92.0);
    }

    #[test]
    fn governor_grows_when_idle() {
        let next = governor(100.0, 8.0, 16.0, 10.0, 200.0, 8.0);
        assert!(next > 100.0);
        assert!(next <= 108.0);
    }

    #[test]
    fn governor_clamps_to_bounds() {
        assert_eq!(governor(10.0, 500.0, 16.0, 10.0, 200.0, 8.0), 10.0);
        assert_eq!(governor(200.0, 1.0, 16.0, 10.0, 200.0, 8.0), 200.0);
    }
}
