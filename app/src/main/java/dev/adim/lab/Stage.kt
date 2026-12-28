package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.Spot
import dev.adim.core.Thing
import dev.adim.lab.route.Attribution
import java.util.Locale

private val walkway=Color(0xff0ce1af)
private val road=Color(0xffff635d)

/** The metres are only shown when ARCore measured them. A guess from the size stays inside. */
internal fun tag(s:Spot)=s.thing.title+(s.measured?.let { " · "+String.format(Locale.forLanguageTag("tr"),"%.1f m",it) } ?: "")

/**
 * The same walk with the camera picture, for people who watch. Sounds, warnings and the stop button are those of
 * [WalkScreen]; only the picture is added.
 */
@Composable internal fun StageScreen(ui:Ui,stop:()->Unit) {
    val face=face(ui)
    val alarm=face==Face.STOP
    val back=when(face) { Face.STOP -> tactile; else -> ink }
    val front=if(alarm) ink else Color.White
    Column(Modifier.fillMaxSize().background(ink)) {
        val image=ui.liveFrame ?: ui.image
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black).border(if(alarm || face==Face.NEAR) 8.dp else 0.dp,if(alarm || face==Face.NEAR) tactile else Color.Black),
            contentAlignment=Alignment.Center) {
            if(image==null) Body(stringResource(R.string.camera_opening)) else {
                val measure=rememberTextMeasurer()
                val style=TextStyle(color=ink,fontSize=20.sp,fontWeight=Bold)
                Box(Modifier.aspectRatio(image.width.toFloat()/image.height).drawWithContent { drawContent(); for(s in ui.spots.sortedByDescending { it.range ?: 99f }) box(s,shift(ui,s),measure,style) }) {
                    Image(image.asImageBitmap(),stringResource(R.string.camera_picture),Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                    ui.overlay?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds) }
                }
            }
            Row(Modifier.align(Alignment.TopStart).padding(12.dp).background(ink.copy(alpha=.8f)).padding(horizontal=12.dp,vertical=6.dp),
                horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Key(walkway,stringResource(R.string.key_walkway)); Key(road,stringResource(R.string.key_road))
            }
        }
        Column(Modifier.fillMaxWidth().background(back).padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(stringResource(face.word),color=if(face==Face.NEAR) tactile else front,fontSize=40.sp,lineHeight=46.sp,fontWeight=Bold)
            // Two lines are kept free, so the picture does not jump with every sentence.
            Text((note(ui,face)?.let { it.res?.let { id -> stringResource(id) } ?: it.text }).orEmpty(),color=front,fontSize=22.sp,lineHeight=28.sp,
                fontWeight=Bold,minLines=2,maxLines=3)
            if(ui.routed) Attribution(ui.google)
        }
        Line()
        EndZone(88.dp,stop)
    }
}

@Composable private fun Key(color:Color,label:String)=Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(16.dp).background(color)); Text(label,color=Color.White,fontSize=18.sp)
}

/** The boxes belong to an older picture. The camera's own movement since then is known, so they follow it. */
internal fun shift(ui:Ui,s:Spot):Offset {
    val from=ui.spotsLens ?: return Offset.Zero
    val to=ui.liveLens ?: return Offset.Zero
    val f=s.box
    return from.moved((f.left+f.right)/2,(f.top+f.bottom)/2,s.range ?: 3f,to)?.let { Offset(it.first,it.second) } ?: Offset.Zero
}

private fun DrawScope.box(s:Spot,by:Offset,measure:TextMeasurer,style:TextStyle) {
    val f=s.box
    val color=if(s.thing==Thing.PERSON) tactile else Color.White
    val at=Offset((f.left+by.x)*size.width,(f.top+by.y)*size.height)
    drawRect(color,at,Size((f.right-f.left)*size.width,(f.bottom-f.top)*size.height),style=Stroke(4.dp.toPx()))
    val text=measure.measure(tag(s),style)
    val pad=6.dp.toPx()
    val plate=Size(text.size.width+2*pad,text.size.height.toFloat())
    val corner=Offset(at.x.coerceIn(0f,(size.width-plate.width).coerceAtLeast(0f)),(at.y-plate.height).coerceAtLeast(0f))
    drawRect(color,corner,plate)
    drawText(text,topLeft=corner+Offset(pad,0f))
}
