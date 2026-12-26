package dev.fish.fugu.llm.models

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeCatalogTest {
    private fun parse(text: String) = Json.parseToJsonElement(text)

    private val publicList = """
        {"object":"list","data":[
          {"id":"big-pickle","name":"Big Pickle","type":"chat","limit":{"context":200000,"output":32000},
           "modalities":{"input":["text"],"output":["text"]},
           "capabilities":{"tools":{"supported":true},"reasoning":{"supported":true,"effort":["low","high"]}},
           "cost":{"text":{"input":{"price":0},"output":{"price":0}}},
           "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
          {"id":"mimo-v2.6-flash-free","name":"MiMo Free","type":"chat","limit":{"context":200000},
           "modalities":{"input":["text","image/png"],"output":["text"]},
           "capabilities":{"tools":{"supported":true}},
           "cost":{"text":{"input":{"price":0},"output":{"price":0}}},
           "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
          {"id":"jev-1.13-free","name":"Jev Free","type":"decision","cost":{"text":{"input":{"price":0},"output":{"price":0}}},
           "api":{"systemone":{"base_url":"https://opencode.ai/inference/systemone/v1"}}},
          {"id":"muse-ember-1.1-free","name":"Muse Ember","type":"chat","cost":{"text":{"input":{"price":0},"output":{"price":0}}},
           "api":{"responses":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
          {"id":"kimi-k3","name":"Kimi K3","type":"chat","limit":{"context":1000000},
           "cost":{"text":{"input":{"price":3},"output":{"price":15}}},
           "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
          {"id":"claude-sonnet-5-5","name":"Claude Sonnet 5.5","type":"chat",
           "cost":{"text":{"input":{"price":2},"output":{"price":10}}},
           "api":{"messages":{"base_url":"https://opencode.ai/inference/anthropic/v1"}}},
          {"id":"text-embedding-3-small","name":"Embedding","type":"embedding",
           "cost":{"text":{"input":{"price":0.02},"output":{"price":0}}},
           "api":{"embeddings":{"base_url":"https://opencode.ai/inference/openai/v1"}}}
        ]}
    """.trimIndent()

    private val consoleList = """
        {"opencode":{"id":"opencode","name":"Acme / OpenCode","models":{
            "glm-5.3":{"id":"glm-5.3","name":"GLM-5.3","type":"chat","limit":{"context":1000000,"output":131072},"modalities":{"input":["text"],"output":["text"]},
              "capabilities":{"tools":{"supported":true},"reasoning":{"supported":true,"effort":["low","high","max"]}},
              "cost":{"text":{"input":{"price":0.56},"output":{"price":1.76}}},
              "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
            "kimi-k3":{"id":"kimi-k3","name":"Kimi K3","type":"chat","limit":{"context":256000},
              "cost":{"text":{"input":{"price":3},"output":{"price":15}}},
              "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}},
            "big-pickle":{"id":"big-pickle","name":"Big Pickle","type":"chat",
              "cost":{"text":{"input":{"price":0},"output":{"price":0}}},
              "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/openai/v1"}}}
          }},
         "opencode-go":{"id":"opencode-go","name":"Acme / Go","models":{
            "glm-5.3-fast":{"id":"glm-5.3-fast","name":"GLM-5.3 Fast","type":"chat",
              "cost":{"text":{"input":{"price":2.8},"output":{"price":8.8}}},
              "api":{"chat-completions":{"base_url":"https://opencode.ai/inference/go/openai/v1"}}}
          }},
         "console-anthropic":{"id":"console-anthropic","name":"Acme / Anthropic","models":{
            "claude-sonnet-5-5":{"id":"claude-sonnet-5-5","name":"Claude Sonnet 5.5","type":"chat",
              "cost":{"text":{"input":{"price":2},"output":{"price":10}}},
              "api":{"messages":{"base_url":"https://opencode.ai/inference/anthropic/v1"}}}
          }}}
    """.trimIndent()

    @Test
    fun `anonymous catalog keeps only free chat completions models`() {
        val models = OpenCodeCatalog.freeModels(parse(publicList))

        assertEquals(listOf("big-pickle", "mimo-v2.6-flash-free"), models.map { it.id })
        val big = models.first { it.id == "big-pickle" }
        assertEquals(200000, big.contextLength)
        assertEquals(true, big.reasoning)
        assertEquals(true, big.toolUse)
        assertEquals(listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH), big.reasoningEfforts)
        assertEquals("Big Pickle", big.displayName)
        assertEquals(true, models.first { it.id == "mimo-v2.6-flash-free" }.vision)
    }

    @Test
    fun `account catalog unfolds providers and leaves out free and non chat models`() {
        val models = OpenCodeCatalog.accountModels(parse(consoleList))

        assertEquals(listOf("glm-5.3", "kimi-k3"), models.map { it.id })
        assertFalse(models.any { it.id.endsWith("-free") || it.id == "big-pickle" || it.id == "glm-5.3-fast" })
        assertEquals(1000000, models.first { it.id == "glm-5.3" }.contextLength)
    }

    @Test
    fun `an inference list requested with a key is read the same way`() {
        val models = OpenCodeCatalog.accountModels(parse(publicList))

        assertEquals(listOf("kimi-k3"), models.map { it.id })
        assertTrue(models.none { it.id.endsWith("-free") })
    }
}
