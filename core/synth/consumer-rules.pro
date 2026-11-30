# Copyright (C) 2026 GeekPigeon
# JNI bridge: JNI_OnLoad (jni_bridge.cpp) registers every mp_* implementation
# on io.geekpigeon.midiplayer.core.synth.NativeEngine via RegisterNatives,
# looking the class and methods up BY NAME. R8 obfuscation breaks that lookup
# silently (user-facing crash: UnsatisfiedLinkError on first native call).
-keep,includedescriptorclasses class io.geekpigeon.midiplayer.core.synth.NativeEngine {
    *;
}
