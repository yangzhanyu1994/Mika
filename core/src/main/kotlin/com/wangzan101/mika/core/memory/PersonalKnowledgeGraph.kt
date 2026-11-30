package com.wangzan101.mika.core.memory

import kotlin.math.ln
import kotlin.math.min

/** 个人知识图谱里的实体节点。 */
data class GraphNode(
    val id: String,
    val label: String,
    val type: EntityType,
    val memoryIds: Set<String>,
    val degree: Int,
    val pinned: Boolean,
)

/** 个人知识图谱里的有向关系边。 */
data class GraphEdge(
    val fromId: String,
    val predicate: String,
    val toId: String,
    val memoryId: String,
    val inferred: Boolean = false,
)

/** 某一批记忆对应的完整知识图谱快照，供检索跳查与可视化画布共用。 */
data class KnowledgeGraphSnapshot(
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>,
    val adjacency: Map<String, Set<String>>,
    val memoryToNodes: Map<String, Set<String>>,
) {
    companion object {
        val EMPTY = KnowledgeGraphSnapshot(emptyList(), emptyList(), emptyMap(), emptyMap())
    }
}

/**
 * 原创个人知识图谱引擎：
 * - 将显式三元组（及界面展示时缺失三元组的老记忆关键词）构建为统一实体关系图；
 * - 在检索阶段执行实体命中 + 1-hop 邻域跳查与频次加权（无显式关系时保持原有 BM25 行为不变）；
 * - 渲染紧凑的三元组文本，供模型在问答/任务上下文中直接利用。
 */
object PersonalKnowledgeGraph {
    private val WHITESPACE = Regex("\\s+")
    private val SELF_ALIASES = setOf("用户", "本人", "我自己", "我", "me", "user", "myself", "i")
    private const val SELF_LABEL = "我"
    private const val SELF_ID = "我"
    private const val MAX_ENTITY_CHARS = 30
    private const val DIRECT_ENTITY_BOOST = 1.2
    private const val ONE_HOP_NEIGHBOR_BOOST = 0.65

    fun isSelfEntity(labelOrId: String): Boolean =
        WHITESPACE.replace(labelOrId.trim(), " ").lowercase() in SELF_ALIASES

    fun normalizeEntity(raw: String, typeHint: EntityType = EntityType.other): Pair<String, EntityType> {
        val cleaned = WHITESPACE.replace(raw.trim(), " ").take(MAX_ENTITY_CHARS).trim()
        if (cleaned.isEmpty()) return "" to EntityType.other
        if (cleaned.lowercase() in SELF_ALIASES) return SELF_LABEL to EntityType.person
        return cleaned to typeHint
    }

    fun nodeKey(label: String): String {
        val normalized = normalizeEntity(label).first
        return normalized.lowercase().replace(" ", "")
    }

    fun build(
        items: List<MemoryItem>,
        includePending: Boolean = false,
        inferFallback: Boolean = false,
    ): KnowledgeGraphSnapshot {
        val filtered = items.filter { includePending || it.status == MemoryStatus.active }
        if (filtered.isEmpty()) return KnowledgeGraphSnapshot.EMPTY
        if (!inferFallback && filtered.all { it.relations.isEmpty() }) return KnowledgeGraphSnapshot.EMPTY

        val itemById = filtered.associateBy { it.id }
        val nodeLabel = LinkedHashMap<String, String>()
        val nodeType = LinkedHashMap<String, EntityType>()
        val nodeMemories = LinkedHashMap<String, LinkedHashSet<String>>()
        val memoryToNodes = LinkedHashMap<String, LinkedHashSet<String>>()
        val edges = ArrayList<GraphEdge>()
        val edgeSeen = HashSet<String>()
        val adjacency = LinkedHashMap<String, LinkedHashSet<String>>()
        val nodeEdgeKeys = LinkedHashMap<String, HashSet<String>>()

        fun ensureNode(raw: String, hint: EntityType, memoryId: String): String? {
            val (label, resolvedType) = normalizeEntity(raw, hint)
            if (label.isEmpty()) return null
            val id = label.lowercase().replace(" ", "")
            nodeLabel.putIfAbsent(id, label)
            val prevType = nodeType[id]
            if (prevType == null || (prevType == EntityType.other && resolvedType != EntityType.other)) {
                nodeType[id] = resolvedType
            }
            nodeMemories.getOrPut(id) { LinkedHashSet() }.add(memoryId)
            memoryToNodes.getOrPut(memoryId) { LinkedHashSet() }.add(id)
            return id
        }

        fun addEdge(sub: String, subType: EntityType, pred: String, tgt: String, tgtType: EntityType, memoryId: String, inferred: Boolean) {
            val p = WHITESPACE.replace(pred.trim(), " ").take(MAX_ENTITY_CHARS).trim()
            if (p.isEmpty()) return
            val fromId = ensureNode(sub, subType, memoryId) ?: return
            val toId = ensureNode(tgt, tgtType, memoryId) ?: return
            val key = "$fromId|$p|$toId|$memoryId"
            if (!edgeSeen.add(key)) return
            edges += GraphEdge(fromId, p, toId, memoryId, inferred)
            if (fromId != toId) {
                adjacency.getOrPut(fromId) { LinkedHashSet() }.add(toId)
                adjacency.getOrPut(toId) { LinkedHashSet() }.add(fromId)
            }
            val structural = "$fromId|$p|$toId"
            nodeEdgeKeys.getOrPut(fromId) { HashSet() }.add(structural)
            nodeEdgeKeys.getOrPut(toId) { HashSet() }.add(structural)
        }

        for (item in filtered) {
            if (item.relations.isNotEmpty()) {
                for (r in item.relations) {
                    addEdge(r.subject, r.subjectType, r.predicate, r.target, r.targetType, item.id, inferred = false)
                }
            } else if (inferFallback) {
                val targets = item.keywords.map { WHITESPACE.replace(it.trim(), " ") }.filter { it.isNotEmpty() }.distinct().take(2)
                    .ifEmpty { listOfNotNull(inferTargetFromContent(item.content)) }
                val (pred, type) = when (item.kind) {
                    MemoryKind.fact -> "信息" to EntityType.other
                    MemoryKind.preference -> "偏好" to EntityType.topic
                    MemoryKind.procedure -> "做法" to EntityType.item
                }
                for (t in targets) {
                    addEdge(SELF_LABEL, EntityType.person, pred, t, type, item.id, inferred = true)
                }
            }
        }

        if (nodeLabel.isEmpty()) return KnowledgeGraphSnapshot.EMPTY

        val nodes = nodeLabel.keys.map { id ->
            val memIds = nodeMemories[id]?.toSet().orEmpty()
            GraphNode(
                id = id,
                label = nodeLabel.getValue(id),
                type = nodeType[id] ?: EntityType.other,
                memoryIds = memIds,
                degree = nodeEdgeKeys[id]?.size ?: 0,
                pinned = memIds.any { itemById[it]?.pinned == true },
            )
        }.sortedWith(
            compareByDescending<GraphNode> { it.id == SELF_ID }
                .thenByDescending { it.pinned }
                .thenByDescending { it.degree }
                .thenBy { it.label },
        )

        return KnowledgeGraphSnapshot(
            nodes = nodes,
            edges = edges,
            adjacency = adjacency.mapValues { it.value.toSet() },
            memoryToNodes = memoryToNodes.mapValues { it.value.toSet() },
        )
    }

    /**
     * 基于显式知识图谱对已有 BM25 分数做实体直连 + 1-hop 邻域加分。
     * 若当前记忆集合没有任何显式三元组，直接原样返回 [baseScores]。
     */
    fun expandScores(
        query: String,
        items: List<MemoryItem>,
        baseScores: Map<String, Double>,
        includePending: Boolean = false,
    ): Map<String, Double> {
        val snapshot = build(items, includePending = includePending, inferFallback = false)
        if (snapshot.edges.isEmpty()) return baseScores

        val q = query.trim().lowercase()
        if (q.isEmpty()) return baseScores
        val qTerms = Tokenize.terms(q, withUnigrams = false).toSet()

        val hitNodes = snapshot.nodes.filter { node ->
            if (node.id == SELF_ID) return@filter false
            val lbl = node.label.lowercase()
            if (q.contains(lbl)) return@filter true
            val nTerms = Tokenize.terms(lbl, withUnigrams = false)
            nTerms.isNotEmpty() && nTerms.all { it in qTerms }
        }

        val scores = LinkedHashMap(baseScores)
        val directMemoryIds = HashSet<String>()
        for (node in hitNodes) {
            for (memId in node.memoryIds) {
                directMemoryIds += memId
                scores[memId] = (scores[memId] ?: 0.0) + DIRECT_ENTITY_BOOST
            }
        }

        val neighborMemoryIds = HashSet<String>()
        val nodeById = snapshot.nodes.associateBy { it.id }
        for (node in hitNodes) {
            val neighbors = snapshot.adjacency[node.id].orEmpty()
            for (nId in neighbors) {
                if (nId == SELF_ID) continue
                val nNode = nodeById[nId] ?: continue
                for (memId in nNode.memoryIds) {
                    if (memId !in directMemoryIds) neighborMemoryIds += memId
                }
            }
        }
        for (memId in neighborMemoryIds) {
            scores[memId] = (scores[memId] ?: 0.0) + ONE_HOP_NEIGHBOR_BOOST
        }

        val itemById = items.associateBy { it.id }
        for (id in scores.keys.toList()) {
            val count = itemById[id]?.useCount ?: 0
            if (count > 0) {
                scores[id] = scores.getValue(id) + min(0.25, ln(1.0 + count) * 0.08)
            }
        }
        return scores
    }

    /** 将选中记忆中的显式三元组去重渲染为紧凑的多行摘要。无显式三元组时返回 null。 */
    fun formatTriples(items: List<MemoryItem>, maxEdges: Int = 24): String? {
        if (maxEdges <= 0) return null
        val ordered = items.sortedWith(compareByDescending<MemoryItem> { it.pinned }.thenByDescending { it.updatedAt })
        val seen = LinkedHashSet<String>()
        val lines = ArrayList<String>()
        for (m in ordered) {
            for (r in m.relations) {
                val s = normalizeEntity(r.subject, r.subjectType).first
                val p = WHITESPACE.replace(r.predicate.trim(), " ").take(MAX_ENTITY_CHARS).trim()
                val t = normalizeEntity(r.target, r.targetType).first
                if (s.isEmpty() || p.isEmpty() || t.isEmpty()) continue
                val line = "$s -[$p]-> $t"
                if (seen.add(line)) {
                    lines += line
                    if (lines.size >= maxEdges) return lines.joinToString("\n")
                }
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun inferTargetFromContent(content: String): String? {
        val stripped = WHITESPACE.replace(content.trim(), " ")
            .removePrefix("用户的")
            .removePrefix("用户")
            .removePrefix("我")
            .trim()
            .trimEnd('。', '.', '！', '!', '，', ',')
        return stripped.take(12).takeIf { it.isNotEmpty() }
    }
}
