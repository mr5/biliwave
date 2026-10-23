package dev.frost819.newbv.danmaku.config

/** Availability of the current video's downloaded server mask, not local AI inference. */
enum class DanmakuMaskStatus {
    Idle,
    Loading,
    Ready,
    Unavailable,
    Error,
}
