// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/**
 * Raw SysEx payload retained by the parser (contract A 补充).
 *
 * F0 events include the leading 0xF0 in [data]; F7 escape events store the
 * payload verbatim. v1 does not feed SysEx to the engine — these blocks are
 * a parse artifact only.
 */
data class SysexBlock(
    val absMs: Long,
    val data: ByteArray,
)
