package com.playora.mausmap

/** JNI bridge to evdev.c. Only used inside the Shizuku (shell) process. */
object Native {
    external fun scan(): String
    external fun read(buf: IntArray, timeoutMs: Int): Int
    external fun grab(on: Boolean): Int
}
