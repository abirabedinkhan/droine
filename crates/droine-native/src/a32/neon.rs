//! Advanced SIMD (NEON) instructions in A32 form.

use super::cpu::{Cpu32, R};
use crate::cpu::Trap;

/// Executes an Advanced SIMD instruction.
pub(crate) fn exec(c: &mut Cpu32, w: u32) -> R {
    Err(Trap::Undefined(w, c.pc as u64))
}
