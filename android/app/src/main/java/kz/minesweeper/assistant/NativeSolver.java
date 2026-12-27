package kz.minesweeper.assistant;

/** JNI wrapper for the offline Rust Minesweeper Tank/CSP solver. */
final class NativeSolver {
  static {
    System.loadLibrary("minesweeper_android");
  }

  private NativeSolver() {}

  static native String solve(String requestJson);
}
