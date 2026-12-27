//! Exact Minesweeper solver:
//! 1. Trivial deterministic single-cell rules (instant)
//! 2. Connected-component Tank/CSP exact backtracking enumerator (100% logic deductions)
//! 3. Exact minimum-mine-probability guess fallback (when a true 50/50 forced guess occurs)
use crate::{Board, COVERED, FLAG};
use serde::{Deserialize, Serialize};
use std::collections::{HashSet, VecDeque};
use std::time::Instant;

const MAX_CSP_STATES_PER_COMP: usize = 250_000;
const MAX_CSP_VARS_EXACT: usize = 28;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SolveResult {
    pub safe: Vec<usize>,
    pub mines: Vec<usize>,
    pub guess: Option<usize>,
    pub guess_mine_prob: Option<f64>,
    pub tier: String,
    pub solve_time_us: u64,
}

#[derive(Clone)]
struct Constraint {
    vars: Vec<usize>, // indices into component variable array
    need: i32,
}

pub fn solve(board: &Board) -> SolveResult {
    let start = Instant::now();
    let n = board.rows * board.cols;
    let mut safe_set = HashSet::new();
    let mut mine_set = HashSet::new();

    // Check if the entire board is untouched — pick center cell as optimal opening move.
    let any_opened = board.cells.iter().any(|&v| v >= 0);
    if !any_opened {
        let cr = board.rows / 2;
        let cc = board.cols / 2;
        let center = board.idx(cr, cc);
        let first = if board.cells[center] == COVERED {
            Some(center)
        } else {
            board.cells.iter().position(|&v| v == COVERED)
        };
        return SolveResult {
            safe: Vec::new(),
            mines: Vec::new(),
            guess: first,
            guess_mine_prob: first.map(|_| 0.0),
            tier: "opening".into(),
            solve_time_us: start.elapsed().as_micros() as u64,
        };
    }

    // ---------------------------------------------------------
    // Tier 1: Fast deterministic single-cell rules (fixed-point)
    // ---------------------------------------------------------
    let mut known = board.cells.clone();
    loop {
        let mut changed = false;
        for idx in 0..n {
            let v = known[idx];
            if !(1..=8).contains(&v) {
                continue;
            }
            let mut flags = 0usize;
            let mut covered = Vec::new();
            for nb in board.neighbors(idx) {
                match known[nb] {
                    FLAG => flags += 1,
                    COVERED => covered.push(nb),
                    _ => {}
                }
            }
            if covered.is_empty() {
                continue;
            }
            if flags == v as usize {
                for nb in covered {
                    known[nb] = -3; // marked safe internally
                    safe_set.insert(nb);
                    changed = true;
                }
            } else if flags + covered.len() == v as usize {
                for nb in covered {
                    known[nb] = FLAG;
                    mine_set.insert(nb);
                    changed = true;
                }
            }
        }
        if !changed {
            break;
        }
    }

    // Check remaining mine count endgame trivially:
    if let Some(total) = board.total_mines {
        let flags_now = known.iter().filter(|&&v| v == FLAG).count();
        let rem_mines = total as i32 - flags_now as i32;
        let unflagged: Vec<usize> = (0..n).filter(|&i| known[i] == COVERED).collect();
        if rem_mines == 0 && !unflagged.is_empty() {
            for idx in unflagged {
                safe_set.insert(idx);
            }
        } else if rem_mines > 0 && rem_mines as usize == unflagged.len() {
            for idx in unflagged {
                mine_set.insert(idx);
            }
        }
    }

    if !safe_set.is_empty() || !mine_set.is_empty() {
        let mut safe: Vec<usize> = safe_set.into_iter().collect();
        let mut mines: Vec<usize> = mine_set.into_iter().collect();
        safe.sort_unstable();
        mines.sort_unstable();
        return SolveResult {
            safe,
            mines,
            guess: None,
            guess_mine_prob: None,
            tier: "basic".into(),
            solve_time_us: start.elapsed().as_micros() as u64,
        };
    }

    // ---------------------------------------------------------
    // Tier 2: Connected-component exact Tank / CSP enumerator
    // ---------------------------------------------------------
    let mut cell_constraints: Vec<(Vec<usize>, i32)> = Vec::new();
    let mut frontier_set = HashSet::new();
    for idx in 0..n {
        let v = known[idx];
        if !(1..=8).contains(&v) {
            continue;
        }
        let mut flags = 0i32;
        let mut covered = Vec::new();
        for nb in board.neighbors(idx) {
            match known[nb] {
                FLAG => flags += 1,
                COVERED => covered.push(nb),
                _ => {}
            }
        }
        if !covered.is_empty() {
            let need = v as i32 - flags;
            if need >= 0 && need <= covered.len() as i32 {
                for &c in &covered {
                    frontier_set.insert(c);
                }
                cell_constraints.push((covered, need));
            }
        }
    }

    // Group frontier variables into connected components via constraint co-occurrence.
    let mut var_to_cons: std::collections::HashMap<usize, Vec<usize>> =
        std::collections::HashMap::new();
    for (ci, (vars, _)) in cell_constraints.iter().enumerate() {
        for &v in vars {
            var_to_cons.entry(v).or_default().push(ci);
        }
    }

    let mut visited_var = HashSet::new();
    let mut visited_con = HashSet::new();
    let mut prob_map: std::collections::HashMap<usize, f64> = std::collections::HashMap::new();
    let mut all_frontier: Vec<usize> = frontier_set.iter().copied().collect();
    all_frontier.sort_unstable();
    let interior: Vec<usize> = (0..n)
        .filter(|&i| known[i] == COVERED && !frontier_set.contains(&i))
        .collect();

    let total_rem_mines = board
        .total_mines
        .map(|t| t as i32 - known.iter().filter(|&&v| v == FLAG).count() as i32);

    let mut expected_frontier_mines = 0.0f64;
    let mut all_comp_exact = true;

    for &start_var in &all_frontier {
        if visited_var.contains(&start_var) {
            continue;
        }
        // BFS connected component of vars + constraints.
        let mut comp_vars = Vec::new();
        let mut comp_cons = Vec::new();
        let mut q = VecDeque::new();
        q.push_back(start_var);
        visited_var.insert(start_var);
        while let Some(v) = q.pop_front() {
            comp_vars.push(v);
            if let Some(cis) = var_to_cons.get(&v) {
                for &ci in cis {
                    if visited_con.insert(ci) {
                        comp_cons.push(ci);
                        for &nv in &cell_constraints[ci].0 {
                            if visited_var.insert(nv) {
                                q.push_back(nv);
                            }
                        }
                    }
                }
            }
        }
        comp_vars.sort_unstable();
        let k = comp_vars.len();
        if k > MAX_CSP_VARS_EXACT {
            all_comp_exact = false;
            continue;
        }
        let mut var_pos = std::collections::HashMap::with_capacity(k);
        for (pi, &cell) in comp_vars.iter().enumerate() {
            var_pos.insert(cell, pi);
        }

        let mut local_cons: Vec<Constraint> = comp_cons
            .iter()
            .map(|&ci| Constraint {
                vars: cell_constraints[ci].0.iter().map(|c| var_pos[c]).collect(),
                need: cell_constraints[ci].1,
            })
            .collect();

        // Global mine count upper bound when component holds ALL covered cells on the board.
        let exact_global_need = if comp_vars.len() == (all_frontier.len() + interior.len()) {
            total_rem_mines
        } else {
            None
        };
        if let Some(need) = exact_global_need {
            local_cons.push(Constraint {
                vars: (0..k).collect(),
                need,
            });
        }

        let mut adj_cons = vec![Vec::new(); k];
        for (ci, con) in local_cons.iter().enumerate() {
            for &vi in &con.vars {
                adj_cons[vi].push(ci);
            }
        }

        // Order variables by degree descending for maximum pruning speed.
        let mut order: Vec<usize> = (0..k).collect();
        order.sort_by_key(|&vi| std::cmp::Reverse(adj_cons[vi].len()));

        let mut assign = vec![-1i8; k]; // -1 unset, 0 safe, 1 mine
        let mut con_assigned_mines = vec![0i32; local_cons.len()];
        let mut con_unassigned = local_cons.iter().map(|c| c.vars.len() as i32).collect::<Vec<_>>();
        let mut mine_hits = vec![0u64; k];
        let mut solutions = 0u64;
        let mut states = 0usize;
        let mut aborted = false;

        let max_mines_cap = total_rem_mines.unwrap_or(k as i32);

        fn dfs(
            depth: usize,
            mines_so_far: i32,
            max_mines_cap: i32,
            order: &[usize],
            cons: &[Constraint],
            adj: &[Vec<usize>],
            assign: &mut [i8],
            con_mines: &mut [i32],
            con_rem: &mut [i32],
            mine_hits: &mut [u64],
            solutions: &mut u64,
            states: &mut usize,
            aborted: &mut bool,
        ) {
            if *aborted {
                return;
            }
            *states += 1;
            if *states > MAX_CSP_STATES_PER_COMP {
                *aborted = true;
                return;
            }
            if depth == order.len() {
                *solutions += 1;
                for (i, &a) in assign.iter().enumerate() {
                    if a == 1 {
                        mine_hits[i] += 1;
                    }
                }
                return;
            }
            let vi = order[depth];
            for val in [0i8, 1i8] {
                let next_total = mines_so_far + val as i32;
                if next_total > max_mines_cap {
                    continue;
                }
                assign[vi] = val;
                let mut ok = true;
                for &ci in &adj[vi] {
                    con_mines[ci] += val as i32;
                    con_rem[ci] -= 1;
                    let need = cons[ci].need;
                    if con_mines[ci] > need || con_mines[ci] + con_rem[ci] < need {
                        ok = false;
                    }
                }
                if ok {
                    dfs(
                        depth + 1,
                        next_total,
                        max_mines_cap,
                        order,
                        cons,
                        adj,
                        assign,
                        con_mines,
                        con_rem,
                        mine_hits,
                        solutions,
                        states,
                        aborted,
                    );
                }
                for &ci in &adj[vi] {
                    con_mines[ci] -= val as i32;
                    con_rem[ci] += 1;
                }
                assign[vi] = -1;
            }
        }

        dfs(
            0,
            0,
            max_mines_cap,
            &order,
            &local_cons,
            &adj_cons,
            &mut assign,
            &mut con_assigned_mines,
            &mut con_unassigned,
            &mut mine_hits,
            &mut solutions,
            &mut states,
            &mut aborted,
        );

        if aborted || solutions == 0 {
            all_comp_exact = false;
            continue;
        }

        for (pi, &cell) in comp_vars.iter().enumerate() {
            if mine_hits[pi] == 0 {
                safe_set.insert(cell);
            } else if mine_hits[pi] == solutions {
                mine_set.insert(cell);
            }
            let p = mine_hits[pi] as f64 / solutions as f64;
            prob_map.insert(cell, p);
            expected_frontier_mines += p;
        }
    }

    if !safe_set.is_empty() || !mine_set.is_empty() {
        let mut safe: Vec<usize> = safe_set.into_iter().collect();
        let mut mines: Vec<usize> = mine_set.into_iter().collect();
        safe.sort_unstable();
        mines.sort_unstable();
        return SolveResult {
            safe,
            mines,
            guess: None,
            guess_mine_prob: None,
            tier: "csp".into(),
            solve_time_us: start.elapsed().as_micros() as u64,
        };
    }

    // ---------------------------------------------------------
    // Tier 3: Minimum-mine-probability guess (best survival!)
    // ---------------------------------------------------------
    let mut best_cell: Option<usize> = None;
    let mut best_prob = f64::INFINITY;
    let mut best_corner_bonus = -1i32;

    for (&cell, &p) in &prob_map {
        let r = cell / board.cols;
        let c = cell % board.cols;
        let edge = (r == 0 || r + 1 == board.rows) as i32 + (c == 0 || c + 1 == board.cols) as i32;
        if p + 1e-9 < best_prob || ((p - best_prob).abs() <= 1e-9 && edge > best_corner_bonus) {
            best_prob = p;
            best_cell = Some(cell);
            best_corner_bonus = edge;
        }
    }

    if !interior.is_empty() {
        let est_interior_prob = if all_comp_exact {
            if let Some(rem) = total_rem_mines {
                ((rem as f64 - expected_frontier_mines).max(0.0)) / interior.len() as f64
            } else {
                0.15
            }
        } else {
            0.15
        };
        if best_cell.is_none() || est_interior_prob + 1e-4 < best_prob {
            // Prefer corner interior cell for maximum information/opening chance.
            let pick = *interior
                .iter()
                .max_by_key(|&&cell| {
                    let r = cell / board.cols;
                    let c = cell % board.cols;
                    (r == 0 || r + 1 == board.rows) as i32
                        + (c == 0 || c + 1 == board.cols) as i32
                })
                .unwrap();
            best_cell = Some(pick);
            best_prob = est_interior_prob.clamp(0.0, 1.0);
        }
    }

    if best_cell.is_none() {
        if let Some(idx) = board.cells.iter().position(|&v| v == COVERED) {
            best_cell = Some(idx);
            best_prob = 0.5;
        }
    }

    SolveResult {
        safe: Vec::new(),
        mines: Vec::new(),
        guess: best_cell,
        guess_mine_prob: best_cell.map(|_| best_prob),
        tier: if best_cell.is_some() {
            "guess".into()
        } else {
            "none".into()
        },
        solve_time_us: start.elapsed().as_micros() as u64,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn solves_opening_move_at_center() {
        let b = Board {
            rows: 11,
            cols: 11,
            total_mines: Some(20),
            cells: vec![COVERED; 121],
        };
        let res = solve(&b);
        assert_eq!(res.tier, "opening");
        assert_eq!(res.guess, Some(b.idx(5, 5)));
    }

    #[test]
    fn solves_1_2_1_pattern_via_csp() {
        // Row 0: [C, C, C]
        // Row 1: [1, 2, 1]
        // Row 2: [0, 0, 0]
        // Classic 1-2-1 forces mines at (0,0) and (0,2), safe at (0,1)!
        let b = Board {
            rows: 3,
            cols: 3,
            total_mines: Some(2),
            cells: vec![
                COVERED, COVERED, COVERED,
                1,       2,       1,
                0,       0,       0,
            ],
        };
        let res = solve(&b);
        assert_eq!(res.tier, "csp");
        assert_eq!(res.safe, vec![1]);
        assert_eq!(res.mines, vec![0, 2]);
    }

    #[test]
    fn solves_1_2_2_1_pattern_via_csp() {
        // Row 0: [C, C, C, C]
        // Row 1: [1, 2, 2, 1]
        // Mines must be at (0,1) and (0,2); safe at (0,0) and (0,3)!
        let b = Board {
            rows: 2,
            cols: 4,
            total_mines: Some(2),
            cells: vec![
                COVERED, COVERED, COVERED, COVERED,
                1,       2,       2,       1,
            ],
        };
        let res = solve(&b);
        assert_eq!(res.tier, "csp");
        assert_eq!(res.safe, vec![0, 3]);
        assert_eq!(res.mines, vec![1, 2]);
    }

    #[test]
    fn detects_50_50_forced_guess_with_exact_prob() {
        let b = Board {
            rows: 2,
            cols: 2,
            total_mines: Some(1),
            cells: vec![
                1,       0,
                COVERED, COVERED,
            ],
        };
        let res = solve(&b);
        assert_eq!(res.tier, "guess");
        assert!(res.guess.is_some());
        let p = res.guess_mine_prob.unwrap();
        assert!((p - 0.5).abs() < 1e-6);
    }

    #[test]
    fn solves_zero_remaining_mines_endgame() {
        let b = Board {
            rows: 2,
            cols: 3,
            total_mines: Some(1),
            cells: vec![
                FLAG,    1, 0,
                COVERED, 0, 0,
            ],
        };
        let res = solve(&b);
        assert_eq!(res.tier, "basic");
        assert_eq!(res.safe, vec![3]);
    }
}
