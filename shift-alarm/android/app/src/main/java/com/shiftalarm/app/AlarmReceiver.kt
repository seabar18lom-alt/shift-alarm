package com.shiftalarm.app

import android.app.*
import android.content.*
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

class AlarmReceiver:android.content.BroadcastReceiver(){
 override fun onReceive(c:Context,i:Intent){
  val quickPrefs=c.getSharedPreferences("quick_alarm",0)
  // A quick alarm keeps its due time in preferences; read it before clearing it so the
  // ringing screen can show when the alarm was scheduled for.
  val quickAt=quickPrefs.getLong("time",0L)
  if(i.action=="com.shiftalarm.app.QUICK_ALARM") quickPrefs.edit().remove("time").apply()
  val service=Intent(c,AlarmService::class.java).putExtra("title",i.getStringExtra("title")?:"근무 알람")
  service.putExtra("time",if(i.hasExtra("time"))i.getLongExtra("time",0L) else quickAt)
  service.putExtra("alarm_key",if(i.action=="com.shiftalarm.app.QUICK_ALARM")"quick" else (i.getStringExtra("alarm_key")?:""))
  service.putExtra("alarm_config",i.getStringExtra("alarm_config"))
  // Wake a locked screen briefly so the full-screen alarm notification can appear.
  try {
   @Suppress("DEPRECATION")
   val pm=c.getSystemService(PowerManager::class.java)
   @Suppress("DEPRECATION")
   val wake=pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,"shiftalarm:screen")
   wake.acquire(5000L)
  }catch(_:Exception){}
  if(Build.VERSION.SDK_INT>=26)c.startForegroundService(service) else c.startService(service)
 }
}
class BootReceiver:android.content.BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){Engine.schedule(c)}}
