package com.shiftalarm.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * 알람 해제 화면(RingingActivity)의 세 가지 그림.
 *
 * 화면 구조만 여기 있고, 색·모양·치수는 [AlarmTheme] 팔레트에서 온다.
 * 알람이 울린 시각이 아니라 그 알람의 예정 시각([Content.clock])과 규칙 이름,
 * 근무 유형 칩을 보여주고, 미션이 있으면 해제 버튼 대신 문제를 놓는다.
 */
object RingingScreen {

 data class Content(val title:String, val chip:String?, val dayPart:String, val clock:String)

 /** 미션 한 문제. correct 는 사용자가 고른 값(주관식이면 입력한 글자)을 받아 정답 여부를 돌려준다. */
 class Mission(
  val lead:String,
  val left:String,
  val symbol:String,
  val right:String,
  val options:List<Int>?,
  val submitLabel:String,
  val correct:(String?)->Boolean
 ){
  /** 보기 아래 한 줄. 주관식과 4지선다의 안내가 다르다. */
  val hint:String get()=if(options==null)"정답을 입력하면 알람이 꺼집니다." else MISSION_HINT
 }

 private const val STOP_HINT = "알람 종료를 누르면 소리가 멈춥니다."
 private const val MISSION_HINT = "틀리면 다시 고를 수 있어요."

 fun build(a:Activity, theme:AlarmTheme, content:Content, mission:Mission?, onDismiss:()->Unit):View {
  val p = theme.palette(a)
  val root = FrameLayout(a)
  root.background = p.background()
  for(blob in p.blobs) root.addView(blobView(a,p,blob))
  val screen = when(p.header){
   HeaderStyle.PILL -> pillScreen(a,p,content,mission,onDismiss)
   HeaderStyle.CARD_TOP -> cardScreen(a,p,content,mission,onDismiss)
   HeaderStyle.LABEL -> labelScreen(a,p,content,mission,onDismiss)
  }
  root.addView(screen,FrameLayout.LayoutParams(-1,-1))
  return root
 }

 // ---------------------------------------------------------------- 구조 3종

 /** A · 머리말 알약 + 가운데 시간 + 바닥 원형 버튼. */
 private fun pillScreen(a:Activity,p:AlarmPalette,c:Content,m:Mission?,onDismiss:()->Unit):View {
  val column = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
  val top = LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
  top.setPadding(p.dpi(22f),p.dpi(18f),p.dpi(22f),0)
  val pill = LinearLayout(a).apply{
   orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
   background=p.solid(p.brandBg ?: 0,999f,p.brandStroke,1f)
   setPadding(p.dpi(p.brandPadding[0]),p.dpi(p.brandPadding[1]),p.dpi(p.brandPadding[2]),p.dpi(p.brandPadding[3]))
  }
  p.brandIcon?.let{
   val icon=ImageView(a).apply{setImageDrawable(ClockIconDrawable(it));contentDescription=null}
   pill.addView(icon,LinearLayout.LayoutParams(p.dpi(p.brandIconSize),p.dpi(p.brandIconSize)).apply{rightMargin=p.dpi(6f)})
  }
  pill.addView(text(a,p,"교대알람",p.brandSize,p.brandText,600,p.brandSpacing))
  top.addView(pill)
  column.addView(top,LinearLayout.LayoutParams(-1,-2))

  val mid = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
  mid.setPadding(p.dpi(24f),0,p.dpi(24f),0)
  mid.addView(text(a,p,c.dayPart,p.eyeSize,p.eyeColor,600,p.eyeSpacing).apply{tag="alarm_day_part"})
  mid.addView(timeView(a,p,c,m!=null),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.timeGapTop)})
  mid.addView(metaRow(a,p,c),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(16f)})
  if(m!=null){
   mid.addView(text(a,p,m.lead,p.leadSize,p.leadColor,400,0f),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(p.leadGapTop)})
   mid.addView(problemView(a,p,m),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.problemGapTop)})
  }
  column.addView(mid,LinearLayout.LayoutParams(-1,0,1f))

  val bottom = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
  bottom.setPadding(p.dpi(24f),0,p.dpi(24f),p.dpi(if(m==null)p.bottomPadding else p.missionBottomPadding))
  if(m==null){
   val dial=dialButton(a,p,"알람 종료",onDismiss).apply{tag="alarm_dismiss"}
   bottom.addView(dial,LinearLayout.LayoutParams(-1,p.dpi((p.button.rings.maxOfOrNull{it.first} ?: p.button.height)*1f)))
   bottom.addView(text(a,p,STOP_HINT,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(18f)})
  }else{
   bottom.addView(answerOptions(a,p,m),LinearLayout.LayoutParams(-1,-2))
   bottom.addView(text(a,p,m.hint,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(12f)})
  }
  column.addView(bottom,LinearLayout.LayoutParams(-1,-2))
  return column
 }

 /** B · 유리 카드 하나에 모든 정보 + 카드 안 전폭 버튼. */
 private fun cardScreen(a:Activity,p:AlarmPalette,c:Content,m:Mission?,onDismiss:()->Unit):View {
  val spec = p.card ?: CardSpec(0, null, 24f, 22f, 24f, 22f, 12f, 22f)
  val card = LinearLayout(a).apply{
   orientation=LinearLayout.VERTICAL
   background=p.solid(spec.bg,spec.radius,spec.stroke,1f)
   elevation=p.dp(spec.elevation)
   setPadding(p.dpi(spec.padH),p.dpi(spec.padTop),p.dpi(spec.padH),p.dpi(spec.padBottom))
  }
  val row = LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  if(p.brandBoxSize>0f){
   val box = FrameLayout(a).apply{background=p.solid(p.brandBoxColor,10f)}
   p.brandIcon?.let{box.addView(ImageView(a).apply{setImageDrawable(ClockIconDrawable(it))},FrameLayout.LayoutParams(p.dpi(p.brandIconSize),p.dpi(p.brandIconSize),Gravity.CENTER))}
   row.addView(box,LinearLayout.LayoutParams(p.dpi(p.brandBoxSize),p.dpi(p.brandBoxSize)).apply{rightMargin=p.dpi(7f)})
  }
  row.addView(text(a,p,"교대알람",p.brandSize,p.brandText,700,p.brandSpacing))
  row.addView(View(a),LinearLayout.LayoutParams(0,1,1f))
  c.chip?.let{row.addView(chip(a,p,it))}
  card.addView(row,LinearLayout.LayoutParams(-1,-2))

  card.addView(text(a,p,c.dayPart,p.eyeSize,p.eyeColor,600,p.eyeSpacing).apply{tag="alarm_day_part"},LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(22f)})
  card.addView(timeView(a,p,c,m!=null),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.timeGapTop)})
  card.addView(text(a,p,c.title,p.ruleSize,p.ruleColor,p.ruleWeight),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.ruleGapTop)})
  card.addView(hairline(a,p),LinearLayout.LayoutParams(if(p.hairFullWidth)-1 else p.dpi(p.hairWidth),p.dpi(1f)).apply{
   topMargin=p.dpi(p.hairGapTop);bottomMargin=p.dpi(p.hairGapBottom)
   if(!p.hairFullWidth)gravity=Gravity.CENTER_HORIZONTAL
  })
  if(m==null){
   card.addView(pillButton(a,p,p.button,"알람 종료",onDismiss).apply{tag="alarm_dismiss"},LinearLayout.LayoutParams(-1,-2))
   card.addView(text(a,p,STOP_HINT,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.captionGapTop)})
  }else{
   card.addView(text(a,p,m.lead,p.leadSize,p.leadColor,400,0f),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.leadGapTop)})
   card.addView(problemView(a,p,m),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.problemGapTop)})
   card.addView(answerOptions(a,p,m),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.optionGap)})
   card.addView(text(a,p,m.hint,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(14f)})
  }

  val body = FrameLayout(a).apply{setPadding(p.dpi(spec.marginH),p.dpi(12f),p.dpi(spec.marginH),p.dpi(12f))}
  body.addView(card,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
  return body
 }

 /** C · 왼쪽 라벨 + 시간 중심 + 바닥 테두리 알약 버튼. */
 private fun labelScreen(a:Activity,p:AlarmPalette,c:Content,m:Mission?,onDismiss:()->Unit):View {
  val column = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
  val head = LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL}
  head.setPadding(p.dpi(p.brandPadding[0]),p.dpi(p.brandPadding[1]),p.dpi(p.brandPadding[2]),p.dpi(p.brandPadding[3]))
  head.addView(text(a,p,"교대알람",p.brandSize,p.brandText,700,p.brandSpacing,Gravity.START))
  column.addView(head,LinearLayout.LayoutParams(-1,-2))

  val mid = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
  mid.setPadding(p.dpi(26f),0,p.dpi(26f),0)
  mid.addView(text(a,p,c.dayPart,p.eyeSize,p.eyeColor,600,p.eyeSpacing).apply{tag="alarm_day_part"})
  mid.addView(timeView(a,p,c,m!=null),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.timeGapTop)})
  mid.addView(hairline(a,p),LinearLayout.LayoutParams(p.dpi(p.hairWidth),p.dpi(1f)).apply{
   topMargin=p.dpi(p.hairGapTop);bottomMargin=p.dpi(p.hairGapBottom);gravity=Gravity.CENTER_HORIZONTAL
  })
  mid.addView(text(a,p,c.title,p.ruleSize,p.ruleColor,p.ruleWeight))
  c.chip?.let{mid.addView(chip(a,p,it),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(p.chipGapTop)})}
  if(m!=null){
   mid.addView(text(a,p,m.lead,p.leadSize,p.leadColor,400,0f),LinearLayout.LayoutParams(-2,-2).apply{topMargin=p.dpi(p.leadGapTop)})
   mid.addView(problemView(a,p,m),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.problemGapTop)})
  }
  column.addView(mid,LinearLayout.LayoutParams(-1,0,1f))

  val bottom = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
  bottom.setPadding(p.dpi(26f),0,p.dpi(26f),p.dpi(if(m==null)p.bottomPadding else p.missionBottomPadding))
  if(m==null){
   bottom.addView(pillButton(a,p,p.button,"알람 종료",onDismiss).apply{tag="alarm_dismiss"},LinearLayout.LayoutParams(-1,-2))
   bottom.addView(text(a,p,STOP_HINT,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(14f)})
  }else{
   bottom.addView(answerOptions(a,p,m),LinearLayout.LayoutParams(-1,-2))
   bottom.addView(text(a,p,m.hint,p.captionSize,p.captionColor),LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(12f)})
  }
  column.addView(bottom,LinearLayout.LayoutParams(-1,-2))
  return column
 }

 // ---------------------------------------------------------------- 조각들

 private fun text(a:Context,p:AlarmPalette,s:String,size:Float,color:Int,weight:Int=400,spacing:Float=0f,gravity:Int=Gravity.CENTER):TextView =
  TextView(a).apply{
   text=s
   setTextSize(TypedValue.COMPLEX_UNIT_PX,p.sp(size))
   setTextColor(color)
   typeface=p.face(weight)
   letterSpacing=spacing
   this.gravity=gravity
   includeFontPadding=false
  }

 /** 큰 시각 표시. A 는 글자에 그라데이션을 입힌다. */
 private fun timeView(a:Activity,p:AlarmPalette,c:Content,mission:Boolean):TextView{
  val view = text(a,p,c.clock,if(mission)p.timeMissionSize else p.timeSize,p.timeColor,p.timeWeight,p.timeSpacing).apply{tag="alarm_time"}
  val shades = p.timeGradient
  if(shades!=null){
   view.setTextColor(0xFF000000.toInt())
   view.addOnLayoutChangeListener{ v,_,_,_,_,_,_,_,_->
    val w=(v as TextView).width.toFloat()
    val h=v.height.toFloat()
    if(w<=0f||h<=0f)return@addOnLayoutChangeListener
    v.paint.shader=android.graphics.LinearGradient(0f,0f,w,h,shades,floatArrayOf(0f,0.45f,1f),android.graphics.Shader.TileMode.CLAMP)
    v.invalidate()
   }
  }
  return view
 }

 private fun metaRow(a:Context,p:AlarmPalette,c:Content):LinearLayout{
  val row = LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  row.addView(text(a,p,c.title,p.ruleSize,p.ruleColor,p.ruleWeight))
  c.chip?.let{row.addView(chip(a,p,it),LinearLayout.LayoutParams(-2,-2).apply{leftMargin=p.dpi(p.chipGapStart)})}
  return row
 }

 private fun chip(a:Context,p:AlarmPalette,label:String):LinearLayout{
  val box = LinearLayout(a).apply{
   orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
   background=p.solid(p.chipBg,999f)
   setPadding(p.dpi(10f),p.dpi(5f),p.dpi(11f),p.dpi(5f))
   tag="alarm_shift_chip"
  }
  box.addView(View(a).apply{background=p.oval(p.chipDot)},LinearLayout.LayoutParams(p.dpi(5f),p.dpi(5f)).apply{rightMargin=p.dpi(5f)})
  box.addView(text(a,p,label,p.chipSize,p.chipText,700,0.02f))
  return box
 }

 private fun hairline(a:Context,p:AlarmPalette):View =
  View(a).apply{background=p.solid(p.hairColor ?: 0,0f)}

 private fun problemView(a:Context,p:AlarmPalette,m:Mission):TextView{
  val full=m.left+" "+m.symbol+" "+m.right+" = ?"
  val span=SpannableString(full)
  val at=full.indexOf(m.symbol)
  if(at>=0)span.setSpan(ForegroundColorSpan(p.symbolColor),at,at+m.symbol.length,SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
  return text(a,p,full,p.problemSize,p.problemColor,p.problemWeight,-0.01f).apply{text=span}
 }

 /** 4지선다면 보기 카드 두 줄, 주관식이면 입력칸 + 확인 버튼. */
 private fun answerOptions(a:Activity,p:AlarmPalette,m:Mission):View{
  val options=m.options
  if(options==null){
   val column = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
   val field = EditText(a).apply{
    tag="alarm_answer_field"
    hint="정답 입력"
    inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
    background=p.solid(p.input.bg,p.input.radius,p.input.stroke,1f)
    setTextSize(TypedValue.COMPLEX_UNIT_PX,p.sp(p.input.textSize))
    setTextColor(p.input.text)
    setHintTextColor(p.input.hint)
    gravity=Gravity.CENTER
    isSingleLine=true
    setPadding(0,0,0,0)
   }
   column.addView(field,LinearLayout.LayoutParams(-1,p.dpi(p.input.height)))
   val submit=pillButton(a,p,p.submit,m.submitLabel){
    if(!m.correct(field.text.toString())){field.error="정답이 아니에요";field.selectAll()}
   }.apply{tag="alarm_submit"}
   column.addView(submit,LinearLayout.LayoutParams(-1,-2).apply{topMargin=p.dpi(p.optionGap)})
   return column
  }
  val grid = LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
  val rows=(options.size+1)/2
  for(r in 0 until rows){
   val row = LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL}
   for(c in 0..1){
    val index=r*2+c
    if(index>=options.size)break
    val value=options[index]
    val cell = TextView(a).apply{
     tag="alarm_option"
     text=value.toString()
     gravity=Gravity.CENTER
     setTextSize(TypedValue.COMPLEX_UNIT_PX,p.sp(p.option.textSize))
     setTextColor(p.option.text)
     typeface=p.face(600)
     background=ripple(a,p.solid(p.option.bg,p.option.radius,p.option.stroke,1f),0x22000000)
     isClickable=true;isFocusable=true
     if(p.option.shadow>0f)elevation=p.dp(p.option.shadow)
     setOnClickListener{
      if(!m.correct(value.toString()))Toast.makeText(a,"오답이에요. 다시 선택하세요.",Toast.LENGTH_SHORT).show()
     }
    }
    row.addView(cell,LinearLayout.LayoutParams(0,p.dpi(p.option.height),1f).apply{
     if(c==0)rightMargin=p.dpi(p.optionGap/2f) else leftMargin=p.dpi(p.optionGap/2f)
    })
   }
   grid.addView(row,LinearLayout.LayoutParams(-1,-2).apply{if(r>0)topMargin=p.dpi(p.optionGap)})
  }
  return grid
 }

 /** A 의 원형 해제 버튼 + 얇은 링 장식. */
 private fun dialButton(a:Activity,p:AlarmPalette,label:String,onClick:()->Unit):View{
  val spec=p.button
  val outer=p.dp(spec.rings.maxOfOrNull{it.first} ?: spec.height)
  val dial=FrameLayout(a)
  for(ring in spec.rings){
   val size=p.dpi(ring.first)
   dial.addView(View(a).apply{background=p.oval(0,ring.second,1f)},
    FrameLayout.LayoutParams(size,size,Gravity.CENTER))
  }
  val inner=FrameLayout(a).apply{
   background=RippleDrawable(ColorStateList.valueOf(0x40FFFFFF),p.ovalGradient(spec.gradient ?: intArrayOf(spec.bg)),p.oval(0xFFFFFFFF.toInt()))
   elevation=p.dp(spec.elevation)
   isClickable=true;isFocusable=true
   contentDescription=label
   setOnClickListener{onClick()}
  }
  val content=TextView(a).apply{
   text=label
   gravity=Gravity.CENTER
   setTextSize(TypedValue.COMPLEX_UNIT_PX,p.sp(spec.textSize))
   setTextColor(spec.text)
   typeface=p.face(spec.textWeight)
   letterSpacing=0.05f
   includeFontPadding=false
   val size=p.dpi(21f).toInt()
   val icon=spec.icon?.let{BellOffIconDrawable(it).apply{setBounds(0,0,size,size)}}
   setCompoundDrawables(null,icon,null,null)
   compoundDrawablePadding=p.dpi(8f).toInt()
  }
  inner.addView(content,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
  dial.addView(inner,FrameLayout.LayoutParams(p.dpi(spec.height),p.dpi(spec.height),Gravity.CENTER))
  return dial
 }

 /** B·C 의 전폭 알약 버튼(그라데이션 또는 테두리). */
 private fun pillButton(a:Activity,p:AlarmPalette,spec:ButtonSpec,label:String,onClick:()->Unit):View{
  val bg:Drawable = if(spec.shape==ButtonShape.OUTLINE_PILL){
   p.solid(spec.bg,spec.radius,spec.stroke,1f)
  }else{
   p.gradient(spec.gradient ?: intArrayOf(spec.bg),spec.radius,spec.stroke)
  }
  return TextView(a).apply{
   text=label
   gravity=Gravity.CENTER
   setTextSize(TypedValue.COMPLEX_UNIT_PX,p.sp(spec.textSize))
   setTextColor(spec.text)
   typeface=p.face(spec.textWeight)
   letterSpacing=0.03f
   background=ripple(a,bg,if(spec.shape==ButtonShape.OUTLINE_PILL)0x22000000 else 0x40FFFFFF)
   isClickable=true;isFocusable=true
   elevation=p.dp(spec.elevation)
   setOnClickListener{onClick()}
   layoutParams=LinearLayout.LayoutParams(-1,p.dpi(spec.height))
  }
 }

 private fun ripple(a:Context,content:Drawable,color:Int)=RippleDrawable(ColorStateList.valueOf(color),content,null)

 private fun blobView(a:Context,p:AlarmPalette,b:BlobSpec):View{
  val size=p.dpi(b.size)
  val lp=FrameLayout.LayoutParams(size,size)
  val vertical=if(b.bottom==0f) Gravity.TOP else Gravity.BOTTOM
  val horizontal=if(b.left!=0f) Gravity.START else if(b.right!=0f) Gravity.END else Gravity.CENTER_HORIZONTAL
  lp.gravity=vertical or horizontal
  lp.setMargins(p.dpi(b.left),p.dpi(b.top),p.dpi(b.right),p.dpi(b.bottom))
  return View(a).apply{background=BlobDrawable(b.color);alpha=0.85f;layoutParams=lp}
 }
}
