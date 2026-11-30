// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.db

import androidx.room.TypeConverter

class TrackConverters {
    @TypeConverter
    fun programNumsToString(nums: Set<Int>): String = nums.sorted().joinToString(",")

    @TypeConverter
    fun stringToProgramNums(value: String): Set<Int> =
        if (value.isEmpty()) emptySet() else value.split(',').map { it.toInt() }.toSet()
}
