package com.wangzan101.mika.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.memory.EntityType
import com.wangzan101.mika.core.memory.GraphEdge
import com.wangzan101.mika.core.memory.GraphNode
import com.wangzan101.mika.core.memory.KnowledgeGraphSnapshot
import com.wangzan101.mika.core.memory.MemoryRelation
import com.wangzan101.mika.core.memory.PersonalKnowledgeGraph
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.SelectChip
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** 归一化画布坐标 `[-1f, 1f]`，纯函数可直接 JVM 单测。 */
data class GraphPos(val x: Float, val y: Float)

/**
 * 确定性混合星环 + 轻量弹簧斥力布局：
 * - 中心节点「我」锚定原点 (0, 0)；
 * - 一跳邻居按实体类别分布在内环，外围节点分布在外环；
 * - 固定步数斥力迭代消解拥挤并钳位至 [-0.86f, 0.86f]。
 */
internal fun computeGraphLayout(snapshot: KnowledgeGraphSnapshot): Map<String, GraphPos> {
    if (snapshot.nodes.isEmpty()) return emptyMap()
    val selfNode = snapshot.nodes.firstOrNull { PersonalKnowledgeGraph.isSelfEntity(it.id) }
    val others = snapshot.nodes.filter { it.id != selfNode?.id }
    val pos = LinkedHashMap<String, GraphPos>(snapshot.nodes.size)
    selfNode?.let { pos[it.id] = GraphPos(0f, 0f) }
    if (others.isEmpty()) return pos

    val directToSelf = selfNode?.let { snapshot.adjacency[it.id].orEmpty() }.orEmpty()
    val sorted = others.sortedWith(compareBy<GraphNode> { it.type.ordinal }.thenByDescending { it.degree }.thenBy { it.id })
    val inner = sorted.filter { it.id in directToSelf || selfNode == null }
    val outer = sorted.filter { it.id !in inner.map { n -> n.id }.toSet() }

    fun placeRing(list: List<GraphNode>, radius: Float, angleOffset: Float) {
        val count = list.size.coerceAtLeast(1)
        list.forEachIndexed { idx, node ->
            val angle = angleOffset + (2.0 * PI * idx / count).toFloat()
            pos[node.id] = GraphPos(radius * cos(angle), radius * sin(angle))
        }
    }
    placeRing(inner, if (outer.isEmpty()) 0.62f else 0.46f, -PI.toFloat() / 2f)
    placeRing(outer, 0.80f, -PI.toFloat() / 3f)

    val ids = others.map { it.id }
    val uniqueEdges = snapshot.edges.map { it.fromId to it.toId }.distinct()
    val minSpacing = if (others.size > 16) 0.24f else 0.32f
    repeat(36) {
        val dx = HashMap<String, Float>(ids.size)
        val dy = HashMap<String, Float>(ids.size)
        for (i in ids.indices) {
            val a = ids[i]
            val pa = pos.getValue(a)
            for (j in i + 1 until ids.size) {
                val b = ids[j]
                val pb = pos.getValue(b)
                var vx = pa.x - pb.x
                var vy = pa.y - pb.y
                var dist = hypot(vx, vy)
                if (dist < 0.001f) {
                    vx = 0.01f * ((i % 3) - 1).coerceAtLeast(1)
                    vy = 0.01f
                    dist = hypot(vx, vy)
                }
                if (dist < minSpacing) {
                    val push = (minSpacing - dist) * 0.28f / dist
                    val fx = vx * push
                    val fy = vy * push
                    dx[a] = (dx[a] ?: 0f) + fx
                    dy[a] = (dy[a] ?: 0f) + fy
                    dx[b] = (dx[b] ?: 0f) - fx
                    dy[b] = (dy[b] ?: 0f) - fy
                }
            }
            if (selfNode != null) {
                val distCenter = hypot(pa.x, pa.y)
                if (distCenter in 0.0001f..0.28f) {
                    val push = (0.28f - distCenter) * 0.35f / distCenter
                    dx[a] = (dx[a] ?: 0f) + pa.x * push
                    dy[a] = (dy[a] ?: 0f) + pa.y * push
                }
            }
        }
        for ((fromId, toId) in uniqueEdges) {
            if (fromId == toId) continue
            val pf = pos[fromId] ?: continue
            val pt = pos[toId] ?: continue
            val vx = pt.x - pf.x
            val vy = pt.y - pf.y
            val dist = hypot(vx, vy).coerceAtLeast(0.001f)
            val ideal = if (fromId == selfNode?.id || toId == selfNode?.id) 0.52f else 0.42f
            if (dist > ideal) {
                val pull = (dist - ideal) * 0.06f / dist
                if (fromId != selfNode?.id) {
                    dx[fromId] = (dx[fromId] ?: 0f) + vx * pull
                    dy[fromId] = (dy[fromId] ?: 0f) + vy * pull
                }
                if (toId != selfNode?.id) {
                    dx[toId] = (dx[toId] ?: 0f) - vx * pull
                    dy[toId] = (dy[toId] ?: 0f) - vy * pull
                }
            }
        }
        for (id in ids) {
            val cur = pos.getValue(id)
            val nx = (cur.x + (dx[id] ?: 0f)).coerceIn(-0.86f, 0.86f)
            val ny = (cur.y + (dy[id] ?: 0f)).coerceIn(-0.86f, 0.86f)
            pos[id] = GraphPos(nx, ny)
        }
    }
    return pos
}

internal fun entityTypeLabel(type: EntityType): String = tr(
    when (type) {
        EntityType.person -> R.string.memory_entity_person
        EntityType.place -> R.string.memory_entity_place
        EntityType.item -> R.string.memory_entity_item
        EntityType.topic -> R.string.memory_entity_topic
        EntityType.org -> R.string.memory_entity_org
        EntityType.other -> R.string.memory_entity_other
    },
)

internal fun entityColor(type: EntityType, isSelf: Boolean, dark: Boolean, accent: Color): Color {
    if (isSelf) return accent
    return when (type) {
        EntityType.person -> if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        EntityType.place -> if (dark) Color(0xFF34D399) else Color(0xFF059669)
        EntityType.item -> if (dark) Color(0xFFFBBF24) else Color(0xFFD97706)
        EntityType.topic -> if (dark) Color(0xFFC084FC) else Color(0xFF7C3AED)
        EntityType.org -> if (dark) Color(0xFFF472B6) else Color(0xFFDB2777)
        EntityType.other -> if (dark) Color(0xFF94A3B8) else Color(0xFF475569)
    }
}

/** 设置页里的交互式「个人知识图谱」板块（含筛选、可缩放画布、节点详情和快捷加边）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemoryGraphSection(
    vm: MemoryViewModel,
    ui: MemoryUi,
    onEditRow: (Row) -> Unit,
    onActRow: (Row) -> Unit,
) {
    val c = MikaTheme.colors
    val snapshot = ui.graph
    if (snapshot.nodes.isEmpty()) {
        GroupLabel("")
        EmptyNote(if (ui.query.isBlank() && ui.entityFilter == null) tr(R.string.memory_empty) else tr(R.string.not_found))
        return
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val layout = remember(snapshot) { computeGraphLayout(snapshot) }
    val selectedId = ui.selectedNodeId
    val selectedNode = selectedId?.let { id -> snapshot.nodes.firstOrNull { it.id == id } }
    val relatedSet = remember(snapshot, selectedId) {
        if (selectedId == null) emptySet()
        else snapshot.adjacency[selectedId].orEmpty() + selectedId
    }

    // 实体类型筛选栏
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectChip(tr(R.string.memory_graph_all), ui.entityFilter == null, { vm.setEntityFilter(null) })
        EntityType.entries.forEach { t ->
            SelectChip(entityTypeLabel(t), ui.entityFilter == t, {
                vm.setEntityFilter(if (ui.entityFilter == t) null else t)
            })
        }
    }

    // 统计信息与重置按钮
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            tr(R.string.memory_graph_stats, snapshot.nodes.size, snapshot.edges.size),
            style = MikaType.Hint, color = c.ink2,
        )
        if (scale != 1f || pan != Offset.Zero || selectedId != null) {
            Text(
                tr(R.string.memory_graph_reset),
                Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable {
                        scale = 1f
                        pan = Offset.Zero
                        vm.selectNode(null)
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = MikaType.Hint, fontWeight = FontWeight.Medium, color = c.accent,
            )
        }
    }

    val measurer = rememberTextMeasurer()
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    // 交互式知识图谱画布
    Box(
        Modifier.fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(1.dp, c.hair, RoundedCornerShape(18.dp))
            .onSizeChanged { canvasSize = it }
            .pointerInput(layout, scale, pan, canvasSize) {
                detectTapGestures { tap ->
                    if (canvasSize.width <= 0 || canvasSize.height <= 0) return@detectTapGestures
                    val cx = canvasSize.width / 2f + pan.x
                    val cy = canvasSize.height / 2f + pan.y
                    val half = minOf(canvasSize.width, canvasSize.height) * 0.44f * scale
                    val hitRadiusPx = 30.dp.toPx()
                    var hit: String? = null
                    var bestDist = hitRadiusPx
                    for (node in snapshot.nodes) {
                        val p = layout[node.id] ?: continue
                        val sx = cx + p.x * half
                        val sy = cy + p.y * half
                        val d = hypot(tap.x - sx, tap.y - sy)
                        if (d <= bestDist) {
                            bestDist = d
                            hit = node.id
                        }
                    }
                    vm.selectNode(hit)
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    scale = (scale * zoomChange).coerceIn(0.55f, 2.2f)
                    pan += panChange
                }
            }
            .testTag("memory-graph-canvas"),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f + pan.x
            val cy = size.height / 2f + pan.y
            val half = minOf(size.width, size.height) * 0.44f * scale
            fun toScreen(id: String): Offset? = layout[id]?.let { Offset(cx + it.x * half, cy + it.y * half) }

            val nodeById = snapshot.nodes.associateBy { it.id }

            // 1. 绘制边（去重同一对节点同标签多来源边，避免文字重叠）
            val seenPairs = HashSet<String>()
            for (edge in snapshot.edges) {
                val p1 = toScreen(edge.fromId) ?: continue
                val p2 = toScreen(edge.toId) ?: continue
                val pairKey = "${edge.fromId}|${edge.predicate}|${edge.toId}"
                if (!seenPairs.add(pairKey)) continue
                val active = selectedId == null || edge.fromId == selectedId || edge.toId == selectedId
                val edgeAlpha = when {
                    !active -> 0.14f
                    edge.inferred -> 0.42f
                    else -> 0.72f
                }
                val lineColor = if (selectedId != null && active) c.accent.copy(alpha = 0.8f) else c.ink3.copy(alpha = edgeAlpha)
                drawLine(
                    color = lineColor,
                    start = p1,
                    end = p2,
                    strokeWidth = if (selectedId != null && active) 2.dp.toPx() else 1.25.dp.toPx(),
                    pathEffect = if (edge.inferred) dash else null,
                )
                if ((selectedId != null && active) || (!edge.inferred && snapshot.edges.size <= 16)) {
                    val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                    val measured = measurer.measure(
                        edge.predicate,
                        style = TextStyle(fontSize = 10.sp, color = if (active) c.ink else c.ink3),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = 90.dp.toPx().toInt()),
                    )
                    val padX = 4.dp.toPx()
                    val padY = 1.5.dp.toPx()
                    val boxW = measured.size.width + padX * 2
                    val boxH = measured.size.height + padY * 2
                    drawRoundRect(
                        color = c.surface.copy(alpha = 0.90f),
                        topLeft = Offset(mid.x - boxW / 2f, mid.y - boxH / 2f),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                    drawText(measured, topLeft = Offset(mid.x - measured.size.width / 2f, mid.y - measured.size.height / 2f))
                }
            }

            // 2. 绘制节点与标签
            for (node in snapshot.nodes) {
                val center = toScreen(node.id) ?: continue
                val isSelf = PersonalKnowledgeGraph.isSelfEntity(node.id)
                val isSelected = node.id == selectedId
                val highlighted = selectedId == null || node.id in relatedSet
                val alpha = if (highlighted) 1f else 0.24f
                val baseColor = entityColor(node.type, isSelf, c.isDark, c.accent).copy(alpha = alpha)
                val radius = when {
                    isSelf -> 18.dp.toPx()
                    else -> (10.dp.toPx() + sqrt(node.degree.toFloat()) * 2.2.dp.toPx()).coerceAtMost(18.dp.toPx())
                }

                if (isSelected || isSelf) {
                    drawCircle(
                        color = baseColor.copy(alpha = 0.18f * alpha),
                        radius = radius + 6.dp.toPx(),
                        center = center,
                    )
                }
                drawCircle(color = baseColor, radius = radius, center = center)
                if (isSelected || node.pinned) {
                    drawCircle(
                        color = if (isSelected) c.ink else c.warnSolid.copy(alpha = alpha),
                        radius = radius + 2.dp.toPx(),
                        center = center,
                        style = Stroke(width = if (isSelected) 2.dp.toPx() else 1.5.dp.toPx()),
                    )
                }

                val labelLayout = measurer.measure(
                    node.label,
                    style = TextStyle(
                        fontSize = if (isSelf) 12.sp else 11.sp,
                        fontWeight = if (isSelf || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = c.ink.copy(alpha = alpha),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = 104.dp.toPx().toInt()),
                )
                val labelPos = Offset(center.x - labelLayout.size.width / 2f, center.y + radius + 3.dp.toPx())
                drawRoundRect(
                    color = c.surface.copy(alpha = 0.85f * alpha),
                    topLeft = Offset(labelPos.x - 3.dp.toPx(), labelPos.y - 1.dp.toPx()),
                    size = Size(labelLayout.size.width + 6.dp.toPx(), labelLayout.size.height + 2.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
                drawText(labelLayout, topLeft = labelPos)
            }
        }
    }

    // 快捷实体切换胶囊（未选中或切换热点实体）
    val quickNodes = snapshot.nodes.filter { !PersonalKnowledgeGraph.isSelfEntity(it.id) }.take(8)
    if (quickNodes.isNotEmpty()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            quickNodes.forEach { n ->
                SelectChip(n.label, n.id == selectedId, { vm.selectNode(n.id) })
            }
        }
    }

    // 选中节点详情卡
    var addingRelationFor by remember { mutableStateOf<Row?>(null) }
    if (selectedNode != null) {
        val nodeById = remember(snapshot) { snapshot.nodes.associateBy { it.id } }
        val connectedEdges = remember(snapshot, selectedNode) {
            snapshot.edges.filter { it.fromId == selectedNode.id || it.toId == selectedNode.id }
                .distinctBy { "${it.fromId}|${it.predicate}|${it.toId}" }
        }
        val linkedRows = remember(ui.rows, selectedNode) {
            ui.rows.filter { it.id in selectedNode.memoryIds }
        }
        val typeColor = entityColor(selectedNode.type, PersonalKnowledgeGraph.isSelfEntity(selectedNode.id), c.isDark, c.accent)

        GroupLabel("${selectedNode.label} · ${entityTypeLabel(selectedNode.type)}")
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(typeColor))
                    Text(
                        tr(R.string.memory_graph_node_summary, connectedEdges.size, linkedRows.size),
                        style = MikaType.Hint, color = c.ink2,
                    )
                }
                connectedEdges.forEach { e ->
                    val fromName = nodeById[e.fromId]?.label ?: e.fromId
                    val toName = nodeById[e.toId]?.label ?: e.toId
                    val matchingRow = linkedRows.firstOrNull { it.id == e.memoryId }
                    val exactRel = matchingRow?.relations?.firstOrNull {
                        PersonalKnowledgeGraph.nodeKey(it.subject) == e.fromId &&
                            it.predicate == e.predicate &&
                            PersonalKnowledgeGraph.nodeKey(it.target) == e.toId
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.fill.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "$fromName · ${e.predicate} → $toName",
                            Modifier.weight(1f),
                            style = MikaType.Caption, color = c.ink,
                        )
                        if (exactRel != null) {
                            Text(
                                "×",
                                Modifier.clip(CircleShape)
                                    .clickable { vm.removeRelation(matchingRow.id, exactRel) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MikaType.Body, color = c.ink2,
                            )
                        }
                    }
                }
            }
        }

        if (linkedRows.isNotEmpty()) {
            GroupLabel(tr(R.string.memory_graph_linked_memories))
            GroupCard {
                linkedRows.forEachIndexed { idx, r ->
                    Column {
                        ListRow(
                            null, r.content, r.source, first = idx == 0,
                            onClick = { onActRow(r) },
                            trailing = {
                                Text(
                                    tr(R.string.memory_graph_add_relation),
                                    Modifier.clip(RoundedCornerShape(8.dp))
                                        .clickable { addingRelationFor = r }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MikaType.Hint, color = c.accent, fontWeight = FontWeight.Medium,
                                )
                            },
                        )
                    }
                }
            }
        }
    } else {
        Text(
            tr(R.string.memory_graph_hint),
            Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
            style = MikaType.Hint, color = c.ink3,
        )
    }

    addingRelationFor?.let { targetRow ->
        QuickRelationDialog(
            defaultSubject = selectedNode?.label ?: "我",
            defaultSubjectType = selectedNode?.type ?: EntityType.person,
            onDismiss = { addingRelationFor = null },
            onAdd = { rel ->
                vm.addRelation(targetRow.id, rel)
                addingRelationFor = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickRelationDialog(
    defaultSubject: String,
    defaultSubjectType: EntityType,
    onDismiss: () -> Unit,
    onAdd: (MemoryRelation) -> Unit,
) {
    var subject by remember { mutableStateOf(defaultSubject) }
    var predicate by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf(EntityType.other) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.memory_graph_add_relation)) },
        text = {
            KeyboardDismissArea {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(tr(R.string.memory_rel_subject)) })
                    OutlinedTextField(predicate, { predicate = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(tr(R.string.memory_rel_predicate)) })
                    OutlinedTextField(target, { target = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(tr(R.string.memory_rel_target)) })
                    Text(tr(R.string.memory_rel_target_type), style = MikaType.Hint, color = MikaTheme.colors.ink2)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EntityType.entries.forEach { t ->
                            SelectChip(entityTypeLabel(t), targetType == t, { targetType = t })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val s = subject.trim()
                    val p = predicate.trim()
                    val t = target.trim()
                    if (s.isNotEmpty() && p.isNotEmpty() && t.isNotEmpty()) {
                        val subType = if (PersonalKnowledgeGraph.isSelfEntity(s)) EntityType.person else defaultSubjectType
                        onAdd(MemoryRelation(s, p, t, subType, targetType))
                    }
                },
                enabled = subject.isNotBlank() && predicate.isNotBlank() && target.isNotBlank(),
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
