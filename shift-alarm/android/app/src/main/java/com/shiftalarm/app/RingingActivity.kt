package com.shiftalarm.app

import android.app.*
import android.content.*
import android.os.*
import android.view.*
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * 알람이 울릴 때 잠금화면 위에 뜨는 해제 화면.
 * 배경·색·버튼 모양은 설정에서 고른 테마(AlarmTheme)를 따르고, 그림은 RingingScreen 이 그린다.
 */
class RingingActivity:Activity(){
 private fun sessionValid():Boolean { val prefs=getSharedPreferences("alarm_session",0);return prefs.getBoolean("active",false)&&prefs.getString("id",null)==intent.getStringExtra("session") }
 override fun onResume(){super.onResume();if(!sessionValid())finishAndRemoveTask()}
 override fun onNewIntent(newIntent:Intent){super.onNewIntent(newIntent);setIntent(newIntent);recreate()}
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  if(!sessionValid()){finishAndRemoveTask();return}
  setShowWhenLocked(true)
  setTurnScreenOn(true)
  window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  val theme=AlarmTheme.current(this)
  val palette=theme.palette(this)
  // 해제 화면은 테마 색을 고정으로 쓴다 — 시스템 다크 모드에 반전되지 않게.
  window.statusBarColor=palette.statusBar
  window.navigationBarColor=palette.navBar
  @Suppress("DEPRECATION")
  window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
  val mission=if(intent.getBooleanExtra("challenge",false))mission() else null
  setContentView(RingingScreen.build(this,theme,content(),mission){stop()})
 }
 /** 예정 시각과 규칙 이름, 근무 유형. 예정 시각을 모르면 지금 시각으로 대신한다. */
 private fun content():RingingScreen.Content{
  val scheduled=intent.getLongExtra("time",0L).let{if(it>0)it else System.currentTimeMillis()}
  val at=Instant.ofEpochMilli(scheduled).atZone(ZoneId.systemDefault()).toLocalTime()
  val hour12=when{at.hour==0->12;at.hour>12->at.hour-12;else->at.hour}
  return RingingScreen.Content(
   title=intent.getStringExtra("title")?.takeIf{it.isNotBlank()}?:"근무 알람",
   chip=intent.getStringExtra("shift")?.trim()?.takeIf{it.isNotEmpty()&&it!="휴무"},
   dayPart=if(at.hour<12)"오전" else "오후",
   clock="%d:%02d".format(hour12,at.minute)
  )
 }
 private fun mission():RingingScreen.Mission{
  val prefs=getSharedPreferences("alarm_options",0)
  val difficulty=intent.getIntExtra("challenge_difficulty",-1).let{if(it in 0..2)it else prefs.getInt("math_difficulty",0).coerceIn(0,2)}
  val configuredMode=intent.getIntExtra("challenge_mode",-1).let{if(it in 0..2)it else prefs.getInt("math_mode",0).coerceIn(0,2)}
  val multipleChoice=if(configuredMode==2) Random.nextBoolean() else configuredMode==0
  val limit=when(difficulty){0->10;1->25;else->60}
  val a=Random.nextInt(2,limit+1)
  val b=Random.nextInt(2,limit+1)
  val operation=when(difficulty){0->Random.nextInt(2);else->Random.nextInt(3)}
  val answer=when(operation){0->a+b;1->a*b;else->a-b}
  val symbol=when(operation){0->"+";1->"×";else->"−"}
  val options=if(multipleChoice){
   val values=mutableSetOf(answer)
   while(values.size<4){
    val delta=Random.nextInt(1,12)*(if(Random.nextBoolean())1 else -1)
    values.add(answer+delta)
   }
   values.shuffled()
  }else null
  return RingingScreen.Mission(
   lead="문제를 풀면 알람이 꺼집니다.",
   left=a.toString(),symbol=symbol,right=b.toString(),
   options=options,submitLabel="정답 확인 · 알람 종료",
   correct={input->if(input?.trim()?.toIntOrNull()==answer){stop();true}else false}
  )
 }
 private fun stop(){getSharedPreferences("alarm_session",0).edit().putBoolean("active",false).commit();startService(Intent(this,AlarmService::class.java).setAction(AlarmService.STOP));finishAndRemoveTask()}
}
