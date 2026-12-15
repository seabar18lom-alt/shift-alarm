package com.shiftalarm.app

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.*
import org.json.JSONObject

class AlarmService:Service(){
 private var player:MediaPlayer?=null
 private var vibrator:Vibrator?=null
 private var wakeLock:PowerManager.WakeLock?=null
 private var started=false
 override fun onBind(intent:Intent?)=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action==STOP){getSharedPreferences("alarm_session",0).edit().putBoolean("active",false).apply();stopSelf();return START_NOT_STICKY}
  if(intent==null){stopSelf();return START_NOT_STICKY}
  Engine.channel(this)
  val session=System.currentTimeMillis().toString()+"-"+startId
  getSharedPreferences("alarm_session",0).edit().putString("id",session).putBoolean("active",true).commit()
  // Per-alarm settings travel with the alarm intent (rule JSON). Alarms scheduled by an
  // older version have no config, so fall back to the legacy global mission settings.
  val config=try{intent.getStringExtra("alarm_config")?.let{JSONObject(it)}}catch(_:Exception){null}
  val legacy=getSharedPreferences("alarm_options",0)
  val alarmKey=intent.getStringExtra("alarm_key")?:""
  val challenge=if(config!=null&&config.has("challenge")) config.optBoolean("challenge",false)
   else legacy.getBoolean("math_to_dismiss",false)&&(legacy.getStringSet("math_alarm_keys",null)?.contains(alarmKey)?:true)
  val mode=config?.optInt("challengeMode",legacy.getInt("math_mode",0))?.coerceIn(0,2)?:legacy.getInt("math_mode",0).coerceIn(0,2)
  val difficulty=config?.optInt("challengeDifficulty",legacy.getInt("math_difficulty",0))?.coerceIn(0,2)?:legacy.getInt("math_difficulty",0).coerceIn(0,2)
  val screen=Intent(this,RingingActivity::class.java).putExtra("title",intent.getStringExtra("title")?:"근무 알람")
   .putExtra("challenge",challenge).putExtra("challenge_mode",mode).putExtra("challenge_difficulty",difficulty)
   // The ringing screen shows the alarm's scheduled time and shift, not the moment it rang.
   .putExtra("time",intent.getLongExtra("time",0L)).putExtra("shift",config?.optString("shift","").orEmpty())
   .putExtra("session",session).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
  val open=PendingIntent.getActivity(this,0,screen,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val stop=PendingIntent.getService(this,1,Intent(this,AlarmService::class.java).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val notification=Notification.Builder(this,Engine.CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
   .setContentTitle("교대알람 · ${intent.getStringExtra("title")?:"근무 알람"}")
   .setContentText("알람 종료를 누르면 소리가 멈춥니다.").setCategory(Notification.CATEGORY_ALARM)
   .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setContentIntent(open).setFullScreenIntent(open,true)
   .apply { if (!challenge) addAction(Notification.Action.Builder(null,"알람 종료",stop).build()) }.build()
  if(Build.VERSION.SDK_INT>=29)startForeground(100,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)else startForeground(100,notification)
  if(!started){
   started=true
   val sound=AlarmAudio.spec(this,config)
   wakeLock=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"shiftalarm:ring").apply{acquire(10*60*1000L)}
   player=AlarmAudio.play(this,sound)
   if(sound.vibrate)try{
    vibrator=getSystemService(Vibrator::class.java)
    vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0,500,350),0))
   }catch(_:Exception){}
  }
  return START_NOT_STICKY
 }
 override fun onDestroy(){
  getSharedPreferences("alarm_session",0).edit().putBoolean("active",false).apply()
  player?.release();player=null;vibrator?.cancel();started=false
  wakeLock?.let{if(it.isHeld)it.release()};wakeLock=null
  stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy()
 }
 companion object{const val STOP="com.shiftalarm.app.STOP_ALARM"}
}
