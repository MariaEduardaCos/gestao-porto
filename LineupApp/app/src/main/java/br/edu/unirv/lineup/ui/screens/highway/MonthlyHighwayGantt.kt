package br.edu.unirv.lineup.ui.screens.highway

import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import br.edu.unirv.lineup.data.model.*
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Uma grade mensal com eixo compartilhado, cabeçalho fixo e linhas virtualizadas. */
@Composable
internal fun MonthlyHighwayGantt(vm: MainViewModel, onNew: (String,Int,Int)->Unit, onEdit: (TruckSchedule)->Unit) {
    val scroll=rememberScrollState()
    val scope=rememberCoroutineScope()
    val density=LocalDensity.current
    val visibleSlots=LocalConfiguration.current.screenWidthDp / 6 + 4
    val slotDp=6.dp
    val slotPx=with(density){slotDp.toPx()}
    val rowPx=with(density){56.dp.toPx()}
    val paint=remember { Paint().apply { isAntiAlias=true; textSize=26f; color=android.graphics.Color.DKGRAY } }
    val lines=vm.highwayLines
    Column(Modifier.fillMaxSize()) {
        LazyRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            items((1..30).toList()){day->FilterChip(vm.selectedHighwayDay==day,{
                vm.selectHighwayDay(day);scope.launch {scroll.animateScrollTo(((day-1)*96*slotPx).roundToInt())}
            },{Text("Dia %02d".format(day))})}
        }
        // O cabeçalho permanece fora da lista vertical e compartilha o mesmo deslocamento horizontal.
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
            Text("Doca / dia",Modifier.width(100.dp).padding(8.dp),style=MaterialTheme.typography.labelMedium)
            Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                Canvas(Modifier.width(slotDp*2880).height(38.dp)) {
                    val first=(scroll.value/slotPx).toInt().coerceAtLeast(0)
                    val last=(first+visibleSlots).coerceAtMost(2880)
                    for(slot in first..last) if(slot%4==0){
                        val day=slot/96+1;val time=(slot%96)/4
                        drawLine(Color.Gray,Offset(slot*slotPx,0f),Offset(slot*slotPx,size.height),1f)
                        if(slot%16==0 && day<=30) drawContext.canvas.nativeCanvas.drawText("D%02d %02dh".format(day,time),slot*slotPx+3f,25f,paint)
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(lines,key={it.code}) {line->
                val index=lines.indexOf(line)
                var dragging by remember(line.code){mutableStateOf<TruckSchedule?>(null)}
                var delta by remember(line.code){mutableStateOf(Offset.Zero)}
                Row(Modifier.fillMaxWidth().height(56.dp)) {
                    Text("Doca %03d".format(line.number),Modifier.width(100.dp).padding(8.dp),style=MaterialTheme.typography.labelMedium)
                    Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                        Canvas(Modifier.width(slotDp*2880).fillMaxHeight()
                            .pointerInput(line.trucks) { detectTapGestures {p->
                                val slot=(p.x/slotPx).toInt().coerceIn(0,2879)
                                val hit=line.trucks.firstOrNull {slot in it.absoluteStartSlot until it.absoluteEndSlot}
                                if(hit!=null) onEdit(hit) else onNew(line.code,slot/96+1,slot%96)
                            } }
                            .pointerInput(line.trucks,lines) { detectDragGesturesAfterLongPress(
                                onDragStart={p->val slot=(p.x/slotPx).toInt();dragging=line.trucks.firstOrNull {slot in it.absoluteStartSlot until it.absoluteEndSlot};delta=Offset.Zero},
                                onDrag={change,amount->if(dragging!=null){change.consume();delta+=amount}},
                                onDragCancel={dragging=null;delta=Offset.Zero},
                                onDragEnd={dragging?.let { old->
                                    val target=(index+(delta.y/rowPx).roundToInt()).coerceIn(0,lines.lastIndex)
                                    val start=old.absoluteStartSlot+(delta.x/slotPx).roundToInt()
                                    if(start<0 || start+old.durationSlots>2880) vm.errorMessage="Janela precisa ficar dentro dos 30 dias."
                                    else vm.addOrUpdateTruck(old.copy(lineCode=lines[target].code,dayNumber=start/96+1,startSlot=start%96,endSlot=start%96+old.durationSlots))
                                };dragging=null;delta=Offset.Zero}
                            ) }) {
                            val first=(scroll.value/slotPx).toInt().coerceAtLeast(0)
                            val last=(first+visibleSlots).coerceAtMost(2880)
                            for(slot in first..last)drawLine(if(slot%96==0) Color.DarkGray else Color.LightGray,Offset(slot*slotPx,0f),Offset(slot*slotPx,size.height),if(slot%4==0)1.2f else 0.5f)
                            for(t in line.trucks) if(t.absoluteEndSlot>=first && t.absoluteStartSlot<=last){
                                val active=dragging?.id==t.id
                                val shift=if(active) (delta.x/slotPx).roundToInt()*slotPx else 0f
                                drawRect(if(active)Color(0xFFEA580C) else Color(0xFF15803D),Offset(t.absoluteStartSlot*slotPx+shift,8f),Size(t.durationSlots*slotPx-2f,size.height-16f))
                                paint.color=android.graphics.Color.WHITE
                                drawContext.canvas.nativeCanvas.drawText(t.plate,t.absoluteStartSlot*slotPx+shift+4f,size.height/2+8f,paint)
                                paint.color=android.graphics.Color.DKGRAY
                            }
                            drawLine(Color.LightGray,Offset(0f,size.height),Offset(size.width,size.height),1f)
                        }
                    }
                }
            }
        }
    }
}
