package com.wangzan101.mika.core.memory

import com.wangzan101.mika.core.agent.FakeModel
import com.wangzan101.mika.core.agent.TokenEstimate
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.tool.FakeScreen
import com.wangzan101.mika.core.tool.execute
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalKnowledgeGraphTest {
    private val said = MemorySource("user_said", "quote", "c1", 10L)
    private val legacyJsonParser = Json { ignoreUnknownKeys = true }

    @Test
    fun normalizesSelfAliasesAndLegacyJsonDecode() {
        assertEquals("我" to EntityType.person, PersonalKnowledgeGraph.normalizeEntity("用户"))
        assertEquals("我" to EntityType.person, PersonalKnowledgeGraph.normalizeEntity("  Me "))
        assertEquals("奥迪A6" to EntityType.item, PersonalKnowledgeGraph.normalizeEntity(" 奥迪A6 ", EntityType.item))

        // 老版本 memory.bin 不带 relations 字段时能无损兼容反序列化
        val legacyJson = """
            [{"id":"m1","kind":"fact","content":"用户住在张江","keywords":["张江"],"source":{"type":"manual","atMs":1},"status":"active","createdAt":1,"updatedAt":2}]
        """.trimIndent()
        val decoded = legacyJsonParser.decodeFromString(ListSerializer(MemoryItem.serializer()), legacyJson)
        assertEquals(1, decoded.size)
        assertTrue(decoded.single().relations.isEmpty())
    }

    @Test
    fun buildsGraphWithFallbackAndDeduplicatesEdges() {
        val store = memStore()
        store.add(
            MemoryKind.fact,
            "用户驾驶奥迪",
            listOf("奥迪"),
            said,
            listOf(
                MemoryRelation("用户", "驾驶", "奥迪", EntityType.person, EntityType.item),
                MemoryRelation("我", "驾驶", "奥迪", EntityType.person, EntityType.item),
            ),
        ).getOrThrow()
        store.add(MemoryKind.preference, "用户喝美式不加糖", listOf("美式", "咖啡"), said).getOrThrow()

        val snap = PersonalKnowledgeGraph.build(store.items.value, inferFallback = true)
        assertTrue(snap.nodes.any { it.id == "我" && it.type == EntityType.person })
        assertTrue(snap.nodes.any { it.label == "奥迪" && it.type == EntityType.item })
        assertTrue(snap.nodes.any { it.label == "美式" })
        // 同记忆的重复我-驾驶->奥迪合并为一条显式边
        assertEquals(1, snap.edges.count { !it.inferred && it.toId == "奥迪" })
        assertEquals(2, snap.edges.count { it.inferred })
    }

    @Test
    fun oneHopGraphExpansionFindsLinkedNeighborsAndSkipsSelfHub() {
        val store = memStore()
        // A: 我 -> 驾驶 -> 奥迪
        val a = store.add(
            MemoryKind.fact,
            "用户日常开一辆蓝色轿车",
            listOf("代步"),
            said,
            listOf(MemoryRelation("我", "驾驶", "奥迪", EntityType.person, EntityType.item)),
        ).getOrThrow().item
        // B: 奥迪 -> 停在 -> 地下B区（注意内容与关键词不出现“奥迪”，测试通过图谱 1-hop 实体连到 B）
        val b = store.add(
            MemoryKind.fact,
            "车辆停在公司地下二层B区",
            listOf("车位"),
            said,
            listOf(MemoryRelation("奥迪", "停在", "地下B区", EntityType.item, EntityType.place)),
        ).getOrThrow().item
        // C: 只连在“我”下面，不应通过中心“我”误召回
        val c = store.add(
            MemoryKind.preference,
            "用户喜欢听古典音乐",
            listOf("音乐"),
            said,
            listOf(MemoryRelation("我", "喜欢", "古典音乐", EntityType.person, EntityType.topic)),
        ).getOrThrow().item

        // 问“奥迪在几层”直接命中奥迪并沿图谱召回 B，且排除 C
        val results = MemoryIndex(store.items.value).search("奥迪在几层", limit = 10).map { it.first.id }
        assertTrue(a.id in results)
        assertTrue(b.id in results)
        assertFalse(c.id in results)
    }

    @Test
    fun contextIncludesKnowledgeGraphAndRespectsBudget() {
        val item = mem("用户住在张江", keywords = listOf("张江")).copy(
            relations = listOf(MemoryRelation("我", "居住", "张江", EntityType.person, EntityType.place)),
        )
        val block = MemoryContext.build(listOf(item), goal = "张江天气", lastUserTurn = null, mode = MemoryContext.Mode.Auto)
        val msg = block.message!!
        assertTrue(msg.contains("Knowledge graph relations"))
        assertTrue(msg.contains("我 -[居住]-> 张江"))
        assertTrue(TokenEstimate.of(msg) <= MemoryContext.FULL_MAX_TOKENS)

        // 当记忆本身没有显式关系时，不输出图谱段落（保持旧格式兼容）
        val plain = MemoryContext.build(listOf(mem("用户喜欢绿茶", keywords = listOf("绿茶"))), goal = "绿茶", lastUserTurn = null)
        assertFalse(plain.message!!.contains("Knowledge graph relations"))
    }

    @Test
    fun storeEnforcesSensitivityAndUndoOnRelations() {
        val store = memStore()
        val sensitive = store.add(
            MemoryKind.fact,
            "用户有一张卡片",
            emptyList(),
            said,
            listOf(MemoryRelation("我", "密码是", "123456", EntityType.person, EntityType.other)),
        )
        assertEquals("sensitive", (sensitive.exceptionOrNull() as MemoryRejected).code)

        val added = store.add(
            MemoryKind.fact,
            "用户住在张江",
            emptyList(),
            said,
            listOf(MemoryRelation("我", "居住", "张江", EntityType.person, EntityType.place)),
        ).getOrThrow()
        val upd = store.update(
            added.item.id,
            "用户住在浦东张江",
            emptyList(),
            said,
            listOf(MemoryRelation("我", "居住", "浦东张江", EntityType.person, EntityType.place)),
        ).getOrThrow()
        assertEquals("浦东张江", store.items.value.single().relations.single().target)
        assertTrue(store.undo(upd.undoToken))
        assertEquals("张江", store.items.value.single().relations.single().target)
    }

    @Test
    fun extractorParsesValidRelationsBlocksHallucinationsAndMergesDuplicates() {
        val store = memStore()
        val utterances = listOf("我平时开车开奥迪去张江上班")
        val replyJson = """
            {
              "ops":[
                {
                  "op":"add",
                  "kind":"fact",
                  "content":"用户开车开奥迪去张江上班",
                  "keywords":["奥迪","张江"],
                  "relations":[
                    {"subject":"我","predicate":"驾驶","target":"奥迪","subjectType":"person","targetType":"item"},
                    {"subject":"我","predicate":"住在","target":"13800138000","subjectType":"person","targetType":"other"}
                  ],
                  "quote":"我平时开车开奥迪去张江上班"
                }
              ]
            }
        """.trimIndent()
        val model = FakeModel(ModelReply(listOf(Part.Text(replyJson)), StopReason.EndTurn, null))
        val changes1 = runBlocking {
            MemoryExtractor(model).extract(utterances, emptyList(), store) { q -> MemorySource("user_said", q, "c1", 1L) }
        }
        assertEquals(1, changes1.size)
        val saved = store.items.value.single()
        // 合法的奥迪保留；未在原话出现的手机号实体被 intercept
        assertEquals(1, saved.relations.size)
        assertEquals("奥迪", saved.relations.single().target)

        // 相同 content 的 add 自动转为 update 合并关键词与新关系，而非重复加条
        val replyDup = """
            {
              "ops":[
                {
                  "op":"add",
                  "kind":"fact",
                  "content":"用户开车开奥迪去张江上班。",
                  "keywords":["通勤"],
                  "relations":[{"subject":"我","predicate":"工作地点","target":"张江","subjectType":"person","targetType":"place"}],
                  "quote":"我平时开车开奥迪去张江上班"
                }
              ]
            }
        """.trimIndent()
        val modelDup = FakeModel(ModelReply(listOf(Part.Text(replyDup)), StopReason.EndTurn, null))
        val changes2 = runBlocking {
            MemoryExtractor(modelDup).extract(utterances, emptyList(), store) { q -> MemorySource("user_said", q, "c1", 2L) }
        }
        assertTrue(changes2.single() is Change.Updated)
        assertEquals(1, store.items.value.size)
        assertEquals(2, store.items.value.single().relations.size)
        assertTrue("通勤" in store.items.value.single().keywords)
    }

    @Test
    fun toolsSupportRelationsInSaveSearchAndEdit() = runBlocking {
        val store = memStore()
        val utterances = UserUtterances().apply {
            add("记住我开奥迪去公司，把奥迪改成白色奥迪")
        }
        val dispatcher = toolDispatcher(FakeScreen(), memory = store, utterances = utterances)

        val saveArgs = buildJsonObject {
            put("kind", "fact")
            put("content", "用户开奥迪去公司")
            put("quote", "记住我开奥迪去公司")
            put("relations", JsonArray(listOf(buildJsonObject {
                put("subject", "我"); put("predicate", "驾驶"); put("target", "奥迪")
                put("subjectType", "person"); put("targetType", "item")
            })))
        }
        val savedRes = dispatcher.execute(memCall("memory_save", saveArgs)).content
        assertEquals(true, savedRes["ok"]?.jsonPrimitive?.content?.toBoolean())
        val savedId = savedRes["id"]!!.jsonPrimitive.content

        val searchRes = dispatcher.execute(memCall("memory_search", buildJsonObject { put("query", "奥迪") })).content
        val firstMem = searchRes["memories"]!!.jsonArray.single().jsonObject
        assertEquals(savedId, firstMem["id"]!!.jsonPrimitive.content)
        assertEquals("奥迪", firstMem["relations"]!!.jsonArray.single().jsonObject["target"]!!.jsonPrimitive.content)

        val editArgs = buildJsonObject {
            put("op", "update")
            put("id", savedId)
            put("content", "用户开白色奥迪去公司")
            put("quote", "把奥迪改成白色奥迪")
            put("relations", JsonArray(listOf(buildJsonObject {
                put("subject", "我"); put("predicate", "驾驶"); put("target", "白色奥迪")
                put("subjectType", "person"); put("targetType", "item")
            })))
        }
        val editRes = dispatcher.execute(memCall("memory_edit", editArgs)).content
        assertEquals(true, editRes["ok"]?.jsonPrimitive?.content?.toBoolean())
        assertEquals("白色奥迪", store.items.value.single().relations.single().target)
    }
}
