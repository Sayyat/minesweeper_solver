//! Pure Rust Minesweeper board model, Tank/CSP exact probability solver, and JSON protocol.
pub mod protocol;
pub mod solver;

use serde::{Deserialize, Serialize};

/// Cell states used across the Rust core and Android reader.
/// - `FLAG` (`-2`): known flagged mine
/// - `COVERED` (`-1`): unopened unknown cell
/// - `0..=8`: opened safe cell showing adjacent mine count
pub const FLAG: i8 = -2;
pub const COVERED: i8 = -1;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Board {
    pub rows: usize,
    pub cols: usize,
    #[serde(default)]
    pub total_mines: Option<usize>,
    /// Row-major `rows * cols` cell states (`-2` = flag, `-1` = covered, `0..=8` = number).
    pub cells: Vec<i8>,
}

impl Board {
    pub fn validate(&self) -> Result<(), String> {
        if self.rows == 0 || self.cols == 0 {
            return Err("board dimensions must be > 0".into());
        }
        let expected = self.rows * self.cols;
        if self.cells.len() != expected {
            return Err(format!("expected {expected} cells, got {}", self.cells.len()));
        }
        for (idx, &v) in self.cells.iter().enumerate() {
            if !(-2..=8).contains(&v) {
                return Err(format!("invalid cell value {v} at index {idx}"));
            }
        }
        Ok(())
    }

    #[inline]
    pub fn idx(&self, r: usize, c: usize) -> usize {
        r * self.cols + c
    }

    pub fn neighbors(&self, idx: usize) -> Vec<usize> {
        let r = idx / self.cols;
        let c = idx % self.cols;
        let r0 = r.saturating_sub(1);
        let r1 = (r + 1).min(self.rows - 1);
        let c0 = c.saturating_sub(1);
        let c1 = (c + 1).min(self.cols - 1);
        let mut out = Vec::with_capacity(8);
        for nr in r0..=r1 {
            for nc in c0..=c1 {
                if nr != r || nc != c {
                    out.push(nr * self.cols + nc);
                }
            }
        }
        out
    }

    pub fn remaining_mines(&self) -> Option<usize> {
        let total = self.total_mines?;
        let flags = self.cells.iter().filter(|&&v| v == FLAG).count();
        Some(total.saturating_sub(flags))
    }

    /// Generate a deterministic solvable board for desktop visualization/tests.
    pub fn generate_grid(rows: usize, cols: usize, mines: usize, seed: u64, safe_idx: usize) -> Vec<bool> {
        let n = rows * cols;
        let safe_r = safe_idx / cols;
        let safe_c = safe_idx % cols;
        let mut pool: Vec<usize> = (0..n)
            .filter(|&i| {
                let r = i / cols;
                let c = i % cols;
                r.abs_diff(safe_r) > 1 || c.abs_diff(safe_c) > 1
            })
            .collect();
        let mut state = seed.wrapping_add(0x9E37_79B9_7F4A_7C15);
        for i in (1..pool.len()).rev() {
            state ^= state << 13;
            state ^= state >> 7;
            state ^= state << 17;
            let j = (state as usize) % (i + 1);
            pool.swap(i, j);
        }
        let mut is_mine = vec![false; n];
        for &idx in pool.iter().take(mines.min(pool.len())) {
            is_mine[idx] = true;
        }
        is_mine
    }
}
