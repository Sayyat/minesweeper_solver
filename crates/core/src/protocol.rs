//! JSON protocol for the Android JNI bridge and CLI tools.
use crate::{Board, solver};

pub fn solve_json(input: &str) -> Result<String, String> {
    let board: Board = serde_json::from_str(input).map_err(|e| e.to_string())?;
    board.validate()?;
    let result = solver::solve(&board);
    serde_json::to_string(&result).map_err(|e| e.to_string())
}
