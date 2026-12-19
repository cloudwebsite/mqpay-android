package com.mqpay.monitor.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatchRulesTest {

    @Test
    fun resolveApiBase_prefersBaseUrlLikePayapi() {
        val base = MatchRulesSync.resolveApiBase(
            baseUrl = "https://payapi.18178.site",
            heartbeatUrl = "https://payapi.18178.site/app/heartbeat",
            pushUrl = "https://payapi.18178.site/app/push/cb01",
        )
        assertEquals("https://payapi.18178.site", base)
    }

    @Test
    fun resolveApiBase_fromHeartbeatWhenBaseEmpty() {
        val base = MatchRulesSync.resolveApiBase(
            baseUrl = "",
            heartbeatUrl = "https://payapi.18178.site/app/heartbeat",
            pushUrl = "",
        )
        assertEquals("https://payapi.18178.site", base)
    }


    @Test
    fun needsV4Reset_whenVersionIs2() {
        val raw = """{"version":2,"ignore_keywords":["提现到账"],"templates":[]}"""
        val rules = AppMatchRules.fromJson(raw)
        assertTrue(AppMatchRules.needsV4Reset(raw, rules))
    }

    @Test
    fun needsV4Reset_whenTemplatesFieldMissing() {
        // version 写成 4 但仍缺 templates：旧形态
        val raw = """{"version":4,"ignore_keywords":["提现到账"],"match_keywords":["收款"]}"""
        val rules = AppMatchRules.fromJson(raw)
        assertTrue(AppMatchRules.needsV4Reset(raw, rules))
    }

    @Test
    fun needsV4Reset_whenBareIgnoreKeyword() {
        val raw = """
            {"version":4,"ignore_keywords":["提现"],"templates":[{"id":"t1","channel":"wechat","pkg":"com.tencent.mm","title_equals":["微信收款助手"]}]}
        """.trimIndent()
        val rules = AppMatchRules.fromJson(raw)
        assertTrue(AppMatchRules.needsV4Reset(raw, rules))
    }

    @Test
    fun needsV4Reset_whenVersionIs4() {
        // v4 缺店员通模板，须升到 v5 默认
        val raw = """
            {"version":4,"ignore_keywords":["提现到账"],"templates":[{"id":"t1","channel":"wechat","pkg":"com.tencent.mm","title_equals":["微信收款助手"]}]}
        """.trimIndent()
        val rules = AppMatchRules.fromJson(raw)
        assertTrue(AppMatchRules.needsV4Reset(raw, rules))
    }

    @Test
    fun needsV4Reset_falseForDefaultV5() {
        val raw = """
            {"version":5,"ignore_keywords":["提现到账"],"templates":[{"id":"t1","channel":"wechat","pkg":"com.tencent.mm","title_equals":["微信收款助手"]}]}
        """.trimIndent()
        val rules = AppMatchRules.fromJson(raw)
        assertFalse(AppMatchRules.needsV4Reset(raw, rules))
    }
}
