package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The look of the app is tactile paving: bars lead, dots warn. Two colours, and white text on black (ADR 0021). */
internal val tactile=Color(0xffffc400)
internal val ink=Color(0xff111111)
private val dim=Color(0xff242424)

@Composable internal fun AdimTheme(content:@Composable ()->Unit)=MaterialTheme(colorScheme=darkColorScheme(
    primary=tactile,onPrimary=ink,secondary=tactile,onSecondary=ink,secondaryContainer=tactile,onSecondaryContainer=ink,
    background=ink,onBackground=Color.White,surface=dim,onSurface=Color.White,onSurfaceVariant=Color(0xffe0e0e0),
    surfaceContainer=dim,surfaceContainerHigh=dim,surfaceContainerHighest=Color(0xff383838),
    outline=Color(0xffb0b0b0),outlineVariant=Color(0xff5a5a5a),error=Color(0xffffb4a8),onError=ink,tertiary=Color(0xffffdd70),onTertiary=ink)) {
    Surface(color=ink,contentColor=Color.White) { CompositionLocalProvider(LocalTextStyle provides TextStyle(fontSize=18.sp,lineHeight=25.sp),content=content) }
}

/** A tablet is read from farther away than a phone, so everything grows there. The font size of the system still counts. */
@Composable internal fun Roomy(content:@Composable ()->Unit) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
    val d=LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if(maxWidth>=600.dp) Density(d.density*1.35f,d.fontScale) else d,content=content)
}

internal enum class Pattern { BARS, OUTLINE, BROKEN, DOTS, FULL }

/** [level] is 0..1 and only matters for DOTS: more and larger dots as the beeps get faster. */
@Composable internal fun Tile(pattern:Pattern,color:Color,modifier:Modifier=Modifier,level:Float=0f) =
    Canvas(modifier.clearAndSetSemantics {}) {
        when(pattern) {
            Pattern.DOTS -> dots(color,cells=(3+3*level.coerceIn(0f,1f)).toInt(),fill=.26f+.14f*level.coerceIn(0f,1f))
            Pattern.FULL -> dots(color,cells=6,fill=.47f)
            else -> bars(color,pattern)
        }
    }

private fun DrawScope.bars(color:Color,pattern:Pattern) {
    val pitch=(size.width/5).coerceAtMost(120.dp.toPx())
    val n=(size.width/pitch).toInt().coerceAtLeast(1)
    val step=size.width/n
    val w=step*.46f
    val r=CornerRadius(w/2,w/2)
    for(i in 0 until n) {
        val x=step*i+(step-w)/2
        when(pattern) {
            Pattern.OUTLINE -> { val s=5.dp.toPx(); drawRoundRect(color,Offset(x+s/2,s/2),Size(w-s,size.height-s),r,Stroke(s)) }
            Pattern.BROKEN -> {
                // Short pieces that do not line up from one bar to the next.
                val piece=size.height*.22f
                val shift=if(i%2==0) 0f else size.height*.17f
                for(k in 0..2) {
                    val y=shift+k*size.height*.39f
                    val h=minOf(piece,size.height-y)
                    if(h>=piece*.9f) drawRoundRect(color,Offset(x,y),Size(w,h),CornerRadius(minOf(w,h)/2))
                }
            }
            else -> drawRoundRect(color,Offset(x,0f),Size(w,size.height),r)
        }
    }
}
private fun DrawScope.dots(color:Color,cells:Int,fill:Float) {
    val step=size.width/cells
    val rows=(size.height/step).toInt().coerceAtLeast(1)
    val y=size.height/rows
    val r=minOf(step,y)*fill
    for(row in 0 until rows) for(i in 0 until cells) drawCircle(color,r,Offset(step*(i+.5f),y*(row+.5f)))
}

/** One word as large as the line allows. It shrinks instead of breaking, also with the largest system font. */
@Composable internal fun Word(text:String,color:Color,modifier:Modifier=Modifier,max:Int=120)=
    BasicText(text,modifier.fillMaxWidth(),style=TextStyle(color=color,fontWeight=FontWeight.Black,letterSpacing=(-.02f*max/10).sp),
        maxLines=1,softWrap=false,autoSize=TextAutoSize.StepBased(minFontSize=20.sp,maxFontSize=max.sp,stepSize=2.sp))

/** A full-width area that is one single button. */
@Composable internal fun Zone(title:String,modifier:Modifier=Modifier,note:String?=null,filled:Boolean=false,enabled:Boolean=true,
                              min:Dp=120.dp,live:Boolean=false,mark:(@Composable BoxScope.()->Unit)?=null,go:()->Unit) {
    val fg=if(filled) ink else tactile
    Sayable(title,enabled,run=go)
    Row(modifier.fillMaxWidth().background(if(filled) tactile else ink)
        .clickable(enabled=enabled,role=Role.Button,onClick=go)
        .semantics(mergeDescendants=true) { if(live) liveRegion=LiveRegionMode.Polite }
        .heightIn(min=min).padding(horizontal=24.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(title,color=if(enabled || filled) fg else Color.White,fontSize=36.sp,lineHeight=41.sp,fontWeight=FontWeight.Black)
            if(note!=null) Text(note,color=if(filled) ink else Color.White,fontSize=20.sp,lineHeight=26.sp)
        }
        if(mark!=null) Box(Modifier.padding(start=16.dp).size(76.dp),content=mark)
    }
}
@Composable internal fun Line()=Box(Modifier.fillMaxWidth().height(3.dp).background(tactile))
@Composable internal fun Body(text:String,modifier:Modifier=Modifier,color:Color=Color.White)=
    Text(text,modifier,color=color,fontSize=22.sp,lineHeight=30.sp)
