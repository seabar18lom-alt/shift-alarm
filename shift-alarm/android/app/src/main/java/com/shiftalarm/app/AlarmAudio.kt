package com.shiftalarm.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject

/**
 * Alarm sound settings.
 *
 * Each alarm (rule) can carry its own tone, volume and vibrate choice inside its JSON:
 *   "audioUri":  "<uri>" | "silent"  (missing key = use the app default)
 *   "audioTitle": display name of the picked tone
 *   "volume":    0..100              (missing key = use the app default)
 *   "vibrate":   true|false          (missing key = use the app default)
 *
 * The global "alarm_audio" preferences are the defaults used by alarms that do not
 * override a value, and by the app's default sound picker screen.
 */
object AlarmAudio {
 const val SILENT="silent"

 fun prefs(c:Context)=c.getSharedPreferences("alarm_audio",0)

 fun defaultUri(c:Context):Uri {
  val saved=prefs(c).getString("uri",null)
  return if(saved.isNullOrBlank()) Settings.System.DEFAULT_ALARM_ALERT_URI else Uri.parse(saved)
 }
 fun defaultTitle(c:Context):String =
  prefs(c).getString("title",null)?.takeIf{it.isNotBlank()}?:"휴대폰 기본 알람음"
 fun defaultVolume(c:Context):Int = prefs(c).getInt("volume",80).coerceIn(0,100)
 fun defaultVibrate(c:Context):Boolean = prefs(c).getBoolean("vibrate",true)

 /** Resolved sound configuration for one alarm. alarm == null means the app default. */
 data class Spec(val uri:Uri?,val title:String,val volume:Int,val vibrate:Boolean)

 fun spec(c:Context,alarm:JSONObject?):Spec {
  val override=if(alarm!=null&&alarm.has("audioUri"))alarm.optString("audioUri","") else null
  val title=when {
   override==null -> defaultTitle(c)
   override==SILENT -> "무음"
   else -> alarm?.optString("audioTitle","")?.takeIf{it.isNotBlank()}?:"선택한 알람음"
  }
  val uri=when {
   override==null -> defaultUri(c)
   override==SILENT -> null
   else -> Uri.parse(override)
  }
  val volume=if(alarm!=null&&alarm.has("volume"))alarm.optInt("volume",defaultVolume(c)).coerceIn(0,100) else defaultVolume(c)
  val vibrate=if(alarm!=null&&alarm.has("vibrate"))alarm.optBoolean("vibrate",defaultVibrate(c)) else defaultVibrate(c)
  return Spec(uri,title,volume,vibrate)
 }

 /** Compatibility helper: play with the app default sound. */
 fun play(c:Context):MediaPlayer? = play(c,spec(c,null))

 fun play(c:Context,spec:Spec):MediaPlayer? {
  val uri=spec.uri?:return null // silent alarms intentionally play nothing
  val volume=spec.volume.coerceIn(0,100)/100f
  fun open(target:Uri):MediaPlayer? {
   val player=MediaPlayer()
   return try {
    player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
    player.setDataSource(c,target);player.isLooping=true;player.setVolume(volume,volume);player.prepare();player.start();player
   }catch(_:Exception){player.release();null}
  }
  // A missing or unreadable custom tone must never silence the alarm: fall back to the
  // system alarm sound unless the user explicitly chose silence.
  return open(uri)?:open(Settings.System.DEFAULT_ALARM_ALERT_URI)
 }
}
