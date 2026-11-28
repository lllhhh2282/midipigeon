package io.geekpigeon.midiplayer.core.data.db

import io.geekpigeon.midiplayer.core.model.ChannelMixerState
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.PlayQueueEntry
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SoundFontInfo
import io.geekpigeon.midiplayer.core.model.SoundFontKind
import io.geekpigeon.midiplayer.core.model.TrackInfo

/** Maps Room rows onto the orchestrator-owned domain models of :core:model. */

fun SongEntity.toDomain(): Song = Song(
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    format = MidiFileFormat.entries.firstOrNull { it.smfType == format } ?: MidiFileFormat.FORMAT_1,
    trackCount = trackCount,
    timeDiv = timeDiv,
    folderUri = folderUri,
    sizeBytes = sizeBytes,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    rating = rating,
    isFavorite = isFavorite,
)

fun TrackEntity.toDomain(): TrackInfo = TrackInfo(
    songUri = songUri,
    index = index,
    name = name,
    channelMask = channelMask,
    programNums = programNums,
)

fun SoundFontFileEntity.toDomain(): SoundFontInfo = SoundFontInfo(
    id = id,
    fileName = fileName,
    path = path,
    sizeBytes = sizeBytes,
    kind = SoundFontKind.entries.firstOrNull { it.name == kind } ?: SoundFontKind.SF2,
    isActive = isActive,
)

fun PlayQueueEntity.toDomain(): PlayQueueEntry = PlayQueueEntry(
    orderIndex = orderIndex,
    songUri = songUri,
)

fun MixerPresetEntity.toDomain(): ChannelMixerState = ChannelMixerState(
    channel = channel,
    mute = mute,
    solo = solo,
    volume = volume,
    pan = pan,
    programOverride = programOverride,
)
