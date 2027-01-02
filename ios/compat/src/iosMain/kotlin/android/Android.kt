@file:Suppress("ClassName", "unused")
package android
object Manifest { object permission { const val RECORD_AUDIO = "android.permission.RECORD_AUDIO"; const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"; const val CAMERA = "android.permission.CAMERA"; const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES" } }
/** Android's own ids. The ones with a text are answered by Resources. */
object R {
    object string { const val cancel = 0x01040000; const val ok = 0x0104000a; const val yes = 0x01040013; const val no = 0x01040009 }
    object color { const val transparent = 0x0106000d; const val black = 0x0106000c; const val white = 0x0106000b }
    object drawable { const val stat_sys_download = 0x01080081; const val stat_sys_download_done = 0x01080082; const val ic_media_play = 0x01080024; const val ic_media_pause = 0x01080023 }
    object id { const val content = 0x01020002 }
    object attr { const val state_focused = 0x0101009c; const val state_pressed = 0x010100a7 }
    object style { const val Theme_Black_NoTitleBar_Fullscreen = 0x0103000a; const val Theme_Translucent_NoTitleBar = 0x01030010 }
}
