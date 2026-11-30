// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midi

/**
 * Channel-voice event kinds of a parsed SMF (contract A).
 *
 * Ordinals are frozen: the engine packing format (contract A2) encodes the
 * type as `EventType.ordinal()`, so the declaration order must never change.
 */
enum class EventType {
    /** p1=note(0..127) p2=velocity(0..127) */
    NOTE_OFF,

    /** p1=note p2=velocity（velocity=0 视为 NOTE_OFF，解析层已归一） */
    NOTE_ON,

    /** p1=note p2=pressure */
    POLY_AFTERTOUCH,

    /** p1=controller(0..127) p2=value(0..127) */
    CC,

    /** p1=program(0..127) p2=unused(=0) */
    PROGRAM_CHANGE,

    /** p1=pressure p2=unused(=0) */
    CHANNEL_AFTERTOUCH,

    /** p1=lsb p2=msb → value = (msb<<7)|lsb (0..16383, 8192=center) */
    PITCH_BEND,

    /** v1 引擎不消费；p1/p2 保留为 0，数据仅存于解析产物（SysexBlock） */
    SYSEX,
}
