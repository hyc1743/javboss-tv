package com.javboss.tv.ui.player

import android.view.KeyEvent

/**
 * 播放页的遥控器兜底入口。
 * AndroidView（ExoPlayer/libVLC）在部分电视设备上会绕过 Compose 焦点链，
 * 因此由 Activity 在系统按键分发层先询问当前播放页是否处理。
 */
object PlayerRemoteControls {
    @Volatile
    var handler: ((KeyEvent) -> Boolean)? = null
}
