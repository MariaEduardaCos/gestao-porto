package br.edu.unirv.lineup.ui.screens.rail

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.unirv.lineup.data.model.RailTerminalBranch
import br.edu.unirv.lineup.data.model.TrainArrivalRecord
import br.edu.unirv.lineup.ui.theme.DangerZoneRed
import br.edu.unirv.lineup.ui.theme.HighTideGreen
import br.edu.unirv.lineup.ui.theme.OceanPrimary
import br.edu.unirv.lineup.ui.theme.ScheduledOrange
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RailPeraScreen(vm: MainViewModel) {
    val selectedDate = vm.selectedPeraDate
    val selectedHour = vm.selectedPeraHour
    val arrivals = vm.railArrivals
    val branches = vm.railBranches

    // Sincronização reativa com a hora do Slider (RF010 / RN011)
    val activeTrain = remember(vm.peraActiveTrains, arrivals, selectedHour) {
        vm.peraActiveTrains.firstOrNull { it.isOccupyingAt(selectedHour) }
            ?: arrivals.firstOrNull { it.isOccupyingAt(selectedHour) }
    }
    val approachingTrain = remember(arrivals, selectedHour) {
        arrivals.firstOrNull { it.isApproachingAt(selectedHour) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        // Cabeçalho
        item {
            Column {
                Text(
                    text = "Gestão de Terminais Ferroviários & Pera Ferroviária — Malha FIPS",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Inspeção hora a hora da ocupação da Pera Ferroviária (Loop de Outeirinhos)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }

        // Card de Consulta Hora a Hora (Slider + -1h / +1h)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CONSULTA HORA A HORA",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OceanPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = OceanPrimary.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.DateRange, null, tint = OceanPrimary, modifier = Modifier.size(14.dp))
                                Text(selectedDate, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OceanPrimary)
                            }
                        }
                    }

                    // Controles -1h | HH:00 | +1h
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { vm.selectPeraHour(selectedHour - 1) },
                            enabled = selectedHour > 0
                        ) {
                            Text("◄ -1h", fontWeight = FontWeight.Bold)
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = OceanPrimary
                        ) {
                            Text(
                                text = "%02d:00".format(selectedHour),
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        OutlinedButton(
                            onClick = { vm.selectPeraHour(selectedHour + 1) },
                            enabled = selectedHour < 23
                        ) {
                            Text("+1h ►", fontWeight = FontWeight.Bold)
                        }
                    }

                    // Slider de 00h às 23h
                    Column {
                        Slider(
                            value = selectedHour.toFloat(),
                            onValueChange = { vm.selectPeraHour(it.roundToInt()) },
                            valueRange = 0f..23f,
                            steps = 22
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("0h", "3h", "6h", "9h", "12h", "15h", "18h", "21h", "23h").forEach { label ->
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }

                    // Banner Dinâmico do Trem Ocupando a Pera na Hora Selecionada
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (activeTrain != null) OceanPrimary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            if (activeTrain != null) {
                                Text(
                                    text = "🚂 ${activeTrain.prefix} (${activeTrain.cargoProduct}) • ${activeTrain.formattedWindow()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = OceanPrimary
                                )
                                Text(
                                    text = "Descarregando nas Moegas em Movimento Contínuo • ${activeTrain.wagonCount} vagões (${activeTrain.lengthKm} km / ${activeTrain.totalTonnage} t)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Text(
                                    text = "Anel da Pera livre às %02d:00 — aguardando próxima janela operacional.".format(selectedHour),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // KPIs da Malha FIPS
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ElevatedCard(modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Malha Interna FIPS", style = MaterialTheme.typography.labelSmall)
                        Text("+100 km de trilhos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = OceanPrimary)
                    }
                }
                ElevatedCard(modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        val activeAmvs = branches.count { it.amvActive }
                        Text("Mudança de Via (AMVs)", style = MaterialTheme.typography.labelSmall)
                        Text("126 AMVs ($activeAmvs/${branches.size} ramais)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = HighTideGreen)
                    }
                }
            }
        }

        // Diagrama Topológico da Pera em Canvas (Atualiza reativamente com selectedHour e branches)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PERA FERROVIÁRIA",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = OceanPrimary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Cenário: $selectedDate às %02d:00".format(selectedHour),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OceanPrimary
                            )
                        }
                    }

                    // Legenda
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LegendDot(HighTideGreen, "Trem Cheio")
                        LegendDot(OceanPrimary, "Retorno Vazio")
                        LegendDot(ScheduledOrange, "AMV Ativo")
                        LegendDot(DangerZoneRed, "AMV Bloq.")
                    }

                    PeraTopologyCanvas(
                        selectedHour = selectedHour,
                        activeTrain = activeTrain,
                        approachingTrain = approachingTrain,
                        branches = branches
                    )
                }
            }
        }

        // Cronograma Horário de Trens (Sincronizado com selectedHour)
        item {
            Text(
                text = "CRONOGRAMA HORÁRIO DE TRENS (CHEGADA & OCUPAÇÃO)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = OceanPrimary
            )
        }

        items(arrivals, key = { it.id }) { train ->
            val isOccupying = train.isOccupyingAt(selectedHour)
            // RF010: texto específico do cronograma da Pera
            val statusText = when {
                selectedHour >= train.endHour -> "Ciclo Concluído • Retornou Vazio ao Interior"
                isOccupying -> "OCUPANDO AGORA"
                train.isApproachingAt(selectedHour) -> "Em Aproximação"
                else -> "Programada"
            }
            val statusColor = when {
                isOccupying -> OceanPrimary
                selectedHour >= train.endHour -> HighTideGreen
                train.isApproachingAt(selectedHour) -> ScheduledOrange
                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            }

            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${train.prefix} • ${train.cargoProduct}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = if (isOccupying) "OCUPANDO AGORA" else train.formattedWindow(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }

                    Text(
                        text = "${train.date} • ${train.formattedWindow()} • ${train.wagonCount} vagões (${train.totalTonnage} t)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "${train.trunkAxis} → ${train.destinationHopper}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                    Text(
                        text = "Às %02d:00: $statusText".format(selectedHour),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
            }
        }

        // Lista Rápida de Ramais, Moegas & Chaves AMV (Interativa com PATCH/Toggle)
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "RAMAIS, MOEGAS SUBTERRÂNEAS & CHAVES AMV (FIPS)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = OceanPrimary
            )
        }

        items(branches, key = { it.code }) { branch ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${branch.code} (${branch.amvCode}) — ${branch.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${branch.location} • Carga: ${branch.cargoType} • ${branch.dailyCapacityWagons} vagões/dia",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Switch(
                            checked = branch.amvActive,
                            onCheckedChange = { vm.toggleRailBranchAmv(branch.code, it) }
                        )
                        Text(
                            text = if (branch.amvActive) "AMV Ativo" else "AMV Inativo",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (branch.amvActive) HighTideGreen else DangerZoneRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Text(label, fontSize = 10.sp)
    }
}

@Composable
private fun PeraTopologyCanvas(
    selectedHour: Int,
    activeTrain: TrainArrivalRecord?,
    approachingTrain: TrainArrivalRecord?,
    branches: List<RailTerminalBranch>
) {
    val density = LocalDensity.current
    val textColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface

    val labelPaint = remember(textColor, density) {
        Paint().apply {
            color = textColor.toArgb()
            textSize = with(density) { 10.sp.toPx() }
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }
    val subPaint = remember(textColor, density) {
        Paint().apply {
            color = textColor.copy(alpha = 0.78f).toArgb()
            textSize = with(density) { 9.sp.toPx() }
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(310.dp)
    ) {
        val dp1 = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val centerX = w / 2f

        // 1. Eixos superiores de descida da Serra do Mar
        val mrsTop = Offset(w * 0.16f, 26 * dp1)
        val rumoTop = Offset(w * 0.84f, 26 * dp1)
        val triagemNode = Offset(centerX, 92 * dp1)

        // Linha Eixo 1: MRS (Cremalheira Paranapiacaba)
        drawLine(
            color = ScheduledOrange,
            start = mrsTop,
            end = triagemNode,
            strokeWidth = 3f * dp1
        )
        // Linha Eixo 2: Rumo (Mairinque-Santos)
        drawLine(
            color = OceanPrimary,
            start = rumoTop,
            end = triagemNode,
            strokeWidth = 3f * dp1
        )

        labelPaint.color = ScheduledOrange.toArgb()
        drawContext.canvas.nativeCanvas.drawText("Eixo 1: MRS", mrsTop.x + 12 * dp1, 14 * dp1, labelPaint)
        subPaint.color = textColor.copy(alpha = 0.75f).toArgb()
        drawContext.canvas.nativeCanvas.drawText("Cremalheira", mrsTop.x + 12 * dp1, 24 * dp1, subPaint)

        labelPaint.color = OceanPrimary.toArgb()
        drawContext.canvas.nativeCanvas.drawText("Eixo 2: Rumo", rumoTop.x - 12 * dp1, 14 * dp1, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("Mairinque", rumoTop.x - 12 * dp1, 24 * dp1, subPaint)

        // 2. Anel da Pera Ferroviária de Outeirinhos (Sentido Anti-Horário Obrigatório - RN009)
        val loopCenter = Offset(centerX, 205 * dp1)
        val radiusX = minOf(w * 0.36f, 130 * dp1)
        val radiusY = 76 * dp1

        // Pescoço de entrada (esquerda) e saída (direita) ligando Triagem ao Anel
        val entryPoint = Offset(loopCenter.x - radiusX * 0.52f, loopCenter.y - radiusY * 0.85f)
        val exitPoint = Offset(loopCenter.x + radiusX * 0.52f, loopCenter.y - radiusY * 0.85f)

        drawLine(HighTideGreen, triagemNode, entryPoint, strokeWidth = 3f * dp1)
        drawLine(OceanPrimary, exitPoint, triagemNode, strokeWidth = 2.5f * dp1, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * dp1, 4 * dp1)))

        // Anel elíptico contínuo
        drawOval(
            color = HighTideGreen.copy(alpha = 0.85f),
            topLeft = Offset(loopCenter.x - radiusX, loopCenter.y - radiusY),
            size = Size(radiusX * 2f, radiusY * 2f),
            style = Stroke(width = 3.5f * dp1)
        )

        // Setas de sentido anti-horário no anel (RN009)
        val arrowAngles = listOf(140.0, 220.0, 310.0, 45.0)
        arrowAngles.forEach { deg ->
            val rad = deg * PI / 180.0
            val ax = loopCenter.x + (radiusX * cos(rad)).toFloat()
            val ay = loopCenter.y + (radiusY * sin(rad)).toFloat()
            // Tangente anti-horária (em coordenadas de tela Y para baixo, anti-horário corresponde a ângulo decrescente)
            val tx = sin(rad).toFloat()
            val ty = -cos(rad).toFloat()
            val arrowPath = Path().apply {
                moveTo(ax + tx * 6 * dp1, ay + ty * 6 * dp1)
                lineTo(ax - tx * 4 * dp1 - ty * 4 * dp1, ay - ty * 4 * dp1 + tx * 4 * dp1)
                lineTo(ax - tx * 4 * dp1 + ty * 4 * dp1, ay - ty * 4 * dp1 - tx * 4 * dp1)
                close()
            }
            drawPath(arrowPath, color = HighTideGreen)
        }

        // Nó FIPS TRIAGEM
        drawRoundRect(
            color = surfaceColor,
            topLeft = Offset(triagemNode.x - 46 * dp1, triagemNode.y - 11 * dp1),
            size = Size(92 * dp1, 22 * dp1)
        )
        drawRoundRect(
            color = OceanPrimary,
            topLeft = Offset(triagemNode.x - 46 * dp1, triagemNode.y - 11 * dp1),
            size = Size(92 * dp1, 22 * dp1),
            style = Stroke(width = 1.5f * dp1)
        )
        labelPaint.color = textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText("FIPS TRIAGEM", triagemNode.x, triagemNode.y + 4 * dp1, labelPaint)

        // Textos centrais da Pera
        labelPaint.color = textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText("PERA FERROVIÁRIA", loopCenter.x, loopCenter.y - 4 * dp1, labelPaint)
        subPaint.color = textColor.copy(alpha = 0.7f).toArgb()
        drawContext.canvas.nativeCanvas.drawText("Sentido Anti-Horário (RN009)", loopCenter.x, loopCenter.y + 10 * dp1, subPaint)

        // 3. Plotagem dos Ramais / Chaves AMV ao redor do anel (sincronizado com branches)
        val ramalBranches = branches.filter { it.code.startsWith("RAMAL") }.take(5)
        val ramalAngles = listOf(165.0, 125.0, 90.0, 55.0, 15.0)
        ramalBranches.forEachIndexed { idx, branch ->
            val angleDeg = ramalAngles.getOrElse(idx) { 90.0 }
            val rad = angleDeg * PI / 180.0
            val nodeX = loopCenter.x + (radiusX * cos(rad)).toFloat()
            val nodeY = loopCenter.y + (radiusY * sin(rad)).toFloat()
            val outX = loopCenter.x + ((radiusX + 20 * dp1) * cos(rad)).toFloat()
            val outY = loopCenter.y + ((radiusY + 18 * dp1) * sin(rad)).toFloat()

            val amvColor = if (branch.amvActive) ScheduledOrange else DangerZoneRed
            drawLine(amvColor, Offset(nodeX, nodeY), Offset(outX, outY), strokeWidth = 2f * dp1)
            drawCircle(amvColor, radius = 4.5f * dp1, center = Offset(nodeX, nodeY))

            subPaint.color = amvColor.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                branch.code,
                outX,
                outY + (if (sin(rad) >= 0) 11 * dp1 else -4 * dp1),
                subPaint
            )
        }

        // 4. Plotagem dinâmica da composição ativa no horário do Slider (RF010)
        if (activeTrain != null) {
            val span = (activeTrain.endHour - activeTrain.startHour).coerceAtLeast(1)
            val progress = ((selectedHour - activeTrain.startHour).toFloat() / span.toFloat()).coerceIn(0.05f, 0.95f)
            // Posição anti-horária ao longo do anel (começando no topo-esquerdo ~225° descendo para 180° -> 90° -> 0° -> 315°)
            val angleDeg = 225.0 - (progress * 270.0)
            val rad = angleDeg * PI / 180.0
            val trainX = loopCenter.x + (radiusX * cos(rad)).toFloat()
            val trainY = loopCenter.y + (radiusY * sin(rad)).toFloat()

            // Arco destacado do trem (cheio na primeira metade, vazio na segunda metade)
            val isLoadedHalf = progress < 0.55f
            val trainColor = if (isLoadedHalf) HighTideGreen else OceanPrimary

            drawCircle(color = trainColor.copy(alpha = 0.28f), radius = 14 * dp1, center = Offset(trainX, trainY))
            drawCircle(color = trainColor, radius = 7 * dp1, center = Offset(trainX, trainY))

            val badgeText = "${activeTrain.prefix} (${if (isLoadedHalf) "CHEIO" else "VAZIO"})"
            val badgeW = 148 * dp1
            val badgeTop = (trainY - 26 * dp1).coerceAtLeast(4 * dp1)
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset((trainX - badgeW / 2f).coerceIn(4 * dp1, w - badgeW - 4 * dp1), badgeTop),
                size = Size(badgeW, 16 * dp1)
            )
            labelPaint.color = Color.White.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                badgeText,
                trainX.coerceIn(badgeW / 2f + 4 * dp1, w - badgeW / 2f - 4 * dp1),
                badgeTop + 11.5f * dp1,
                labelPaint
            )
        } else if (approachingTrain != null) {
            // Trem descendo a serra em aproximação
            val isMrs = approachingTrain.trunkAxis.contains("MRS", ignoreCase = true)
            val startPt = if (isMrs) mrsTop else rumoTop
            val midPt = Offset((startPt.x + triagemNode.x) / 2f, (startPt.y + triagemNode.y) / 2f)
            drawCircle(color = ScheduledOrange, radius = 7 * dp1, center = midPt)
            labelPaint.color = ScheduledOrange.toArgb()
            drawContext.canvas.nativeCanvas.drawText("${approachingTrain.prefix} (Descendo)", midPt.x, midPt.y - 10 * dp1, labelPaint)
        }
    }
}
