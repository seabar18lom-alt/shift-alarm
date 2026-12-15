package com.shiftalarm.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * 알람 해제 화면 테마 3종.
 *
 * 설정 화면(설정 › 알람 해제 화면 테마)에서 앱 전체에 하나만 고르고, 고른 값은
 * "alarm_theme" 에 저장된다. 해제 화면은 알람이 울릴 때 이 값을 읽어 그린다.
 * 해제 화면이 쓰는 색·모양·크기는 모두 이 파일에서만 정한다. 화면 코드에는
 * 색 상수가 없고, 테마별 분기는 색이 아니라 구조(머리말 모양·카드·버튼 모양)로만 한다.
 */
enum class AlarmTheme(val key:String,val label:String,val summary:String){
 DAWN("A","새벽 물빛","파스텔 그라데이션 배경 · 원형 해제 버튼"),
 CARD("B","떠 있는 카드","파스텔 블러 위 유리 카드 · 전폭 알약 버튼"),
 PASTEL("C","고요한 파스텔","크림 바탕 · 얇은 테두리 알약 버튼");

 fun palette(c:Context):AlarmPalette = when(this){
  DAWN -> DawnPalette(c)
  CARD -> CardPalette(c)
  PASTEL -> PastelPalette(c)
 }

 companion object {
  private const val PREFS = "alarm_theme"
  private const val KEY = "theme"

  /** 기본값은 A · 새벽 물빛. */
  val fallback = DAWN

  /** 저장값이 없거나 알 수 없는 값이면 A 로 돌아간다. */
  fun of(key:String?):AlarmTheme = entries.firstOrNull{it.key==key} ?: fallback
  fun current(c:Context):AlarmTheme = of(c.getSharedPreferences(PREFS,0).getString(KEY,null))
  fun save(c:Context,theme:AlarmTheme){c.getSharedPreferences(PREFS,0).edit().putString(KEY,theme.key).apply()}
 }
}

/** 머리말 모양: A 는 가운데 알약, B 는 카드 안 한 줄, C 는 왼쪽 작은 라벨. */
enum class HeaderStyle { PILL, CARD_TOP, LABEL }

/** 해제 버튼 모양. */
enum class ButtonShape { CIRCLE, PILL, OUTLINE_PILL }

class BlobSpec(val size:Float,val color:Int,val top:Float=0f,val bottom:Float=0f,val left:Float=0f,val right:Float=0f)

class CardSpec(val bg:Int,val stroke:Int?,val radius:Float,val padH:Float,val padTop:Float,val padBottom:Float,val elevation:Float,val marginH:Float)

class ButtonSpec(
 val shape:ButtonShape,
 val height:Float,
 val radius:Float = 0f,
 val bg:Int = Color.TRANSPARENT,
 val gradient:IntArray? = null,
 val stroke:Int? = null,
 val text:Int = Color.WHITE,
 val textSize:Float = 18f,
 val textWeight:Int = 700,
 val elevation:Float = 0f,
 val rings:List<Pair<Float,Int>> = emptyList(),
 val icon:Int? = null
)

class BoxSpec(val bg:Int,val stroke:Int?,val radius:Float,val height:Float,val text:Int,val textSize:Float,val hint:Int,val shadow:Float=0f)

/**
 * 한 테마의 색·모양·치수. 값은 screenshots/alarm-ui 의 시안(HTML/CSS) 값 그대로다.
 */
abstract class AlarmPalette(val c:Context){
 private val metrics get() = c.resources.displayMetrics
 fun dp(v:Float) = v*metrics.density
 fun dpi(v:Float) = dp(v).toInt()
 /** 시스템 글꼴 크기는 125%까지만 따라간다 — 알람 화면이 넘치지 않게. */
 fun sp(v:Float) = v*minOf(metrics.scaledDensity,metrics.density*1.25f)

 fun face(weight:Int):Typeface = when(weight){
  300 -> Typeface.create("sans-serif-light",Typeface.NORMAL)
  500, 600 -> Typeface.create("sans-serif-medium",Typeface.NORMAL)
  700 -> Typeface.create("sans-serif",Typeface.BOLD)
  else -> Typeface.create("sans-serif",Typeface.NORMAL)
 }
 fun solid(color:Int,radius:Float,stroke:Int?=null,strokeWidth:Float=1f)=GradientDrawable().apply{
  setColor(color);cornerRadius=dp(radius)
  if(stroke!=null)setStroke(dpi(strokeWidth).coerceAtLeast(1),stroke)
 }
 fun oval(color:Int,stroke:Int?=null,strokeWidth:Float=1f)=GradientDrawable().apply{
  shape=GradientDrawable.OVAL;setColor(color)
  if(stroke!=null)setStroke(dpi(strokeWidth).coerceAtLeast(1),stroke)
 }
 fun gradient(colors:IntArray,radius:Float,stroke:Int?=null)=GradientDrawable(GradientDrawable.Orientation.TL_BR,colors).apply{
  cornerRadius=dp(radius)
  if(stroke!=null)setStroke(dpi(1f),stroke)
 }
 fun ovalGradient(colors:IntArray)=GradientDrawable(GradientDrawable.Orientation.TL_BR,colors).apply{shape=GradientDrawable.OVAL}

 open val blobs:List<BlobSpec> = emptyList()
 open val card:CardSpec? = null
 open val header:HeaderStyle = HeaderStyle.PILL

 open val brandText:Int = 0xFF6E639A.toInt()
 open val brandSize:Float = 12f
 open val brandSpacing:Float = 0.03f
 open val brandBg:Int? = null
 open val brandStroke:Int? = null
 open val brandIcon:Int? = null
 open val brandIconSize:Float = 13f
 open val brandBoxSize:Float = 0f
 open val brandBoxColor:Int = Color.TRANSPARENT
 open val brandPadding:FloatArray = floatArrayOf(0f,0f,0f,0f)

 open val eyeColor:Int = 0xFFA79CC2.toInt()
 open val eyeSize:Float = 12.5f
 open val eyeSpacing:Float = 0.14f

 open val timeSize:Float = 76f
 open val timeMissionSize:Float = 52f
 open val timeColor:Int = 0xFF453D6B.toInt()
 open val timeGradient:IntArray? = null
 open val timeWeight:Int = 300
 open val timeSpacing:Float = -0.033f
 open val timeGapTop:Float = 12f

 open val ruleColor:Int = 0xFF6B6390.toInt()
 open val ruleSize:Float = 15.5f
 open val ruleWeight:Int = 600
 open val ruleGapTop:Float = 4f

 open val chipBg:Int = 0xFFEAE3FD.toInt()
 open val chipText:Int = 0xFF6A5AA8.toInt()
 open val chipDot:Int = 0xFF9C88D8.toInt()
 open val chipSize:Float = 11f
 open val chipGapStart:Float = 9f
 open val chipGapTop:Float = 0f

 /** 시간과 규칙 이름 사이 구분선. null 이면 그리지 않는다. */
 open val hairColor:Int? = null
 open val hairWidth:Float = 34f
 open val hairFullWidth:Boolean = false
 open val hairGapTop:Float = 22f
 open val hairGapBottom:Float = 18f

 open val leadColor:Int = 0xFF8C83A9.toInt()
 open val leadSize:Float = 12.5f
 open val leadGapTop:Float = 34f

 open val problemColor:Int = 0xFF453D6B.toInt()
 open val problemSize:Float = 42f
 open val problemWeight:Int = 500
 open val problemGapTop:Float = 2f
 open val symbolColor:Int = 0xFF8B77CF.toInt()

 open val captionColor:Int = 0xFF877DA3.toInt()
 open val captionSize:Float = 11.5f
 open val captionGapTop:Float = 0f

 open val optionGap:Float = 11f
 open val bottomPadding:Float = 24f
 open val missionBottomPadding:Float = 24f

 abstract val button:ButtonSpec
 abstract val option:BoxSpec
 abstract val input:BoxSpec
 abstract val submit:ButtonSpec

 open val statusBar:Int = Color.WHITE
 open val navBar:Int = Color.WHITE
 open fun background():Drawable = solid(statusBar,0f)
}

/** A · 새벽 물빛 — 파스텔 그라데이션 배경 + 원형 해제 버튼. */
class DawnPalette(c:Context):AlarmPalette(c){
 override val header = HeaderStyle.PILL
 override val brandBg = 0xBDFFFFFF.toInt()
 override val brandStroke = 0xF2FFFFFF.toInt()
 override val brandIcon = 0xFF6E639A.toInt()
 override val brandPadding = floatArrayOf(13f,7f,15f,7f)

 override val timeGradient = intArrayOf(0xFF6E5FAB.toInt(),0xFF8A78C9.toInt(),0xFF7FA6C9.toInt())
 override val timeColor = 0xFF453D6B.toInt()
 override val captionColor = 0xFF877DA3.toInt()
 override val hairColor:Int? = null
 override val leadGapTop = 34f
 override val problemGapTop = 2f
 override val captionGapTop = 0f

 override val button = ButtonSpec(
  shape=ButtonShape.CIRCLE,height=174f,
  gradient=intArrayOf(0xFFBBA9EF.toInt(),0xFFA6BDF0.toInt(),0xFF9FD3E4.toInt()),
  textSize=16.5f,elevation=16f,icon=Color.WHITE,
  rings=listOf(174f to 0x42A398DE, 202f to 0x29A398DE, 232f to 0x17A398DE)
 )
 override val option = BoxSpec(bg=0xCCFFFFFF.toInt(),stroke=0x8CBEB4E8.toInt(),radius=20f,height=62f,text=0xFF4C4477.toInt(),textSize=21f,hint=0xFFA79CC2.toInt(),shadow=5f)
 override val input = option
 override val submit = ButtonSpec(
  shape=ButtonShape.PILL,height=60f,radius=30f,
  gradient=intArrayOf(0xFFBBA9EF.toInt(),0xFFA6BDF0.toInt(),0xFF9FD3E4.toInt()),
  textSize=18f,elevation=12f
 )
 override val statusBar = 0xFFFCF7FE.toInt()
 override val navBar = 0xFFF1F7FA.toInt()

 override fun background():Drawable = GlowDrawable(
  intArrayOf(0xFFFCF7FE.toInt(),0xFFF6F2FE.toInt(),0xFFF1F7FA.toInt()),
  floatArrayOf(0f,0.48f,1f),
  listOf(
   Glow(0.10f,-0.08f,1.20f,0.52f,0xFFFFF0F7.toInt()),
   Glow(1.04f,0.06f,0.95f,0.42f,0xFFEDE6FE.toInt()),
   Glow(0.50f,1.16f,1.30f,0.46f,0xFFDBF1F4.toInt())
  )
 )
}

/** B · 떠 있는 카드 — 파스텔 블러 위 유리 카드 + 전폭 알약 버튼. */
class CardPalette(c:Context):AlarmPalette(c){
 override val header = HeaderStyle.CARD_TOP
 override val card = CardSpec(bg=0xE0FFFFFF.toInt(),stroke=0xF2FFFFFF.toInt(),radius=32f,padH=22f,padTop=24f,padBottom=22f,elevation=16f,marginH=22f)
 override val blobs = listOf(
  BlobSpec(250f,0xFFD6EFE8.toInt(),top=-70f,left=-80f),
  BlobSpec(210f,0xFFFBE2D6.toInt(),top=120f,right=-90f),
  BlobSpec(280f,0xFFE3DEFB.toInt(),bottom=-110f,left=-40f)
 )

 override val brandText = 0xFF9089AC.toInt()
 override val brandSize = 11.5f
 override val brandSpacing = 0.096f
 override val brandIcon = 0xFF7E73B8.toInt()
 override val brandIconSize = 14f
 override val brandBoxSize = 26f
 override val brandBoxColor = 0xFFEFEBFB.toInt()

 override val eyeColor = 0xFF9A93B6.toInt()
 override val timeColor = 0xFF37325A.toInt()
 override val timeSize = 58f
 override val timeMissionSize = 48f
 override val timeWeight = 500
 override val timeSpacing = -0.034f
 override val timeGapTop = 7f
 override val ruleColor = 0xFF6A6485.toInt()
 override val ruleSize = 16.5f
 override val ruleGapTop = 14f
 override val hairColor = 0xFFEFECF7.toInt()
 override val hairFullWidth = true
 override val hairGapTop = 20f
 override val hairGapBottom = 18f

 override val leadColor = 0xFF9A93B6.toInt()
 override val leadGapTop = 0f
 override val problemColor = 0xFF37325A.toInt()
 override val problemSize = 38f
 override val problemGapTop = 6f
 override val captionColor = 0xFF948DAF.toInt()
 override val captionGapTop = 13f
 override val optionGap = 10f
 override val bottomPadding = 0f
 override val missionBottomPadding = 0f

 override val button = ButtonSpec(
  shape=ButtonShape.PILL,height=60f,radius=30f,
  gradient=intArrayOf(0xFFAA9EEE.toInt(),0xFF97B6EB.toInt(),0xFF9CCFDD.toInt()),
  textSize=18f,elevation=12f
 )
 override val option = BoxSpec(bg=0xFFF6F3FE.toInt(),stroke=0xFFEDE7FB.toInt(),radius=18f,height=56f,text=0xFF4C4477.toInt(),textSize=19f,hint=0xFF9A93B6.toInt())
 override val input = option
 override val submit = button
 override val statusBar = 0xFFF2F0FA.toInt()
 override val navBar = 0xFFF2F0FA.toInt()

 override fun background():Drawable = solid(0xFFF2F0FA.toInt(),0f)
}

/** C · 고요한 파스텔 — 크림 바탕 + 얇은 테두리 알약 버튼. */
class PastelPalette(c:Context):AlarmPalette(c){
 override val header = HeaderStyle.LABEL
 override val brandText = 0xFF9A9080.toInt()
 override val brandSize = 11f
 override val brandSpacing = 0.218f
 override val brandPadding = floatArrayOf(26f,20f,0f,0f)

 override val eyeColor = 0xFFAA9F8C.toInt()
 override val eyeSize = 12f
 override val eyeSpacing = 0.2f
 override val timeColor = 0xFF31343A.toInt()
 override val timeSize = 94f
 override val timeMissionSize = 68f
 override val timeSpacing = -0.048f
 override val timeGapTop = 8f
 override val ruleColor = 0xFF6C6A60.toInt()
 override val ruleSize = 15f
 override val ruleWeight = 500
 override val ruleGapTop = 0f
 override val chipBg = 0xFFEDF1E7.toInt()
 override val chipText = 0xFF5D6B55.toInt()
 override val chipDot = 0xFF8FA383.toInt()
 override val chipSize = 10.5f
 override val chipGapTop = 9f
 override val hairColor = 0xFFE2D9C9.toInt()
 override val hairWidth = 34f
 override val hairGapTop = 22f
 override val hairGapBottom = 18f

 override val leadColor = 0xFF9C9282.toInt()
 override val leadSize = 12f
 override val leadGapTop = 32f
 override val problemColor = 0xFF31343A.toInt()
 override val problemSize = 44f
 override val problemWeight = 300
 override val problemGapTop = 8f
 override val symbolColor = 0xFF7E8C7B.toInt()
 override val captionColor = 0xFF968B76.toInt()
 override val captionSize = 11f
 override val optionGap = 10f
 override val bottomPadding = 34f
 override val missionBottomPadding = 30f

 override val button = ButtonSpec(
  shape=ButtonShape.OUTLINE_PILL,height=56f,radius=28f,
  bg=0xFFE9EFE4.toInt(),stroke=0xFFCBD9C3.toInt(),
  text=0xFF46543F.toInt(),textSize=16.5f,textWeight=600
 )
 override val option = BoxSpec(bg=0xFFFFFFFF.toInt(),stroke=0xFFE3DACA.toInt(),radius=29f,height=58f,text=0xFF4B4B43.toInt(),textSize=20f,hint=0xFF9C9282.toInt())
 override val input = option
 override val submit = button
 override val statusBar = 0xFFFBF8F2.toInt()
 override val navBar = 0xFFFBF8F2.toInt()

 override fun background():Drawable = solid(0xFFFBF8F2.toInt(),0f)
}

/** A 의 배경: 세로 그라데이션 + 세 개의 부드러운 빛무리. */
class Glow(val cx:Float,val cy:Float,val rx:Float,val ry:Float,val color:Int)

private class GlowDrawable(private val base:IntArray,private val stops:FloatArray,private val glows:List<Glow>):Drawable(){
 private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
 override fun draw(canvas:Canvas){
  val b = bounds
  if(b.isEmpty)return
  paint.shader = LinearGradient(b.left.toFloat(),b.top.toFloat(),b.left.toFloat(),b.bottom.toFloat(),base,stops,Shader.TileMode.CLAMP)
  canvas.drawRect(b,paint)
  for(g in glows){
   val cx = b.left+g.cx*b.width()
   val cy = b.top+g.cy*b.height()
   val rx = g.rx*b.width()
   val ry = g.ry*b.height()
   if(rx<=0f||ry<=0f)continue
   canvas.save()
   canvas.scale(1f,ry/rx,cx,cy)
   paint.shader = RadialGradient(cx,cy,rx,g.color,Color.TRANSPARENT,Shader.TileMode.CLAMP)
   canvas.drawCircle(cx,cy,rx,paint)
   canvas.restore()
  }
  paint.shader = null
 }
 override fun setAlpha(alpha:Int){}
 override fun setColorFilter(colorFilter:ColorFilter?){}
 @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}

/** B 의 배경 장식: 부드럽게 퍼지는 색 원(블러 대신 방사형 그라데이션). */
class BlobDrawable(private val color:Int):Drawable(){
 private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
 override fun draw(canvas:Canvas){
  val b = bounds
  if(b.isEmpty)return
  val r = minOf(b.width(),b.height())/2f
  paint.shader = RadialGradient(b.exactCenterX(),b.exactCenterY(),r,color,Color.TRANSPARENT,Shader.TileMode.CLAMP)
  canvas.drawCircle(b.exactCenterX(),b.exactCenterY(),r,paint)
  paint.shader = null
 }
 override fun setAlpha(alpha:Int){}
 override fun setColorFilter(colorFilter:ColorFilter?){}
 @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** 해제 화면의 시계 아이콘(선). */
class ClockIconDrawable(private val color:Int):Drawable(){
 private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
 override fun draw(canvas:Canvas){
  val b = bounds
  val w = b.width().toFloat()
  val h = b.height().toFloat()
  val stroke = w*0.11f
  paint.color = color; paint.strokeWidth = stroke
  val r = minOf(w,h)/2f-stroke/2f
  val cx = b.exactCenterX(); val cy = b.exactCenterY()
  canvas.drawCircle(cx,cy,r,paint)
  canvas.drawLine(cx,cy,cx,cy-r*0.45f,paint)
  canvas.drawLine(cx,cy,cx+r*0.38f,cy+r*0.12f,paint)
 }
 override fun setAlpha(alpha:Int){paint.alpha=alpha}
 override fun setColorFilter(colorFilter:ColorFilter?){paint.colorFilter=colorFilter}
 @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** 해제 버튼의 종 모양 아이콘(사선 그은 종). */
class BellOffIconDrawable(private val color:Int):Drawable(){
 private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
 private val path = Path()
 override fun draw(canvas:Canvas){
  val b = bounds
  val w = b.width().toFloat()
  val h = b.height().toFloat()
  val stroke = w*0.085f
  paint.color = color; paint.strokeWidth = stroke
  val cx = b.left+w/2f
  val l = b.left+w*0.22f
  val r = b.right-w*0.22f
  val base = b.top+h*0.66f
  val top = b.top+h*0.16f
  // Bell body: straight flare at the waist, rounded dome on top.
  path.reset()
  path.moveTo(l,base)
  path.lineTo(l+w*0.06f,base-h*0.10f)
  path.cubicTo(l+w*0.10f,top+h*0.24f,cx-w*0.22f,top,cx,top)
  path.cubicTo(cx+w*0.22f,top,r-w*0.10f,top+h*0.24f,r-w*0.06f,base-h*0.10f)
  path.lineTo(r,base)
  path.close()
  canvas.drawPath(path,paint)
  canvas.drawLine(b.left+w*0.16f,b.top+h*0.74f,b.right-w*0.16f,b.top+h*0.74f,paint)
  val clapper = RectF(cx-w*0.10f,b.top+h*0.77f,cx+w*0.10f,b.top+h*0.93f)
  canvas.drawArc(clapper,0f,180f,false,paint)
  canvas.drawLine(b.left+w*0.14f,b.top+h*0.92f,b.right-w*0.14f,b.top+h*0.08f,paint)
 }
 override fun setAlpha(alpha:Int){paint.alpha=alpha}
 override fun setColorFilter(colorFilter:ColorFilter?){paint.colorFilter=colorFilter}
 @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
