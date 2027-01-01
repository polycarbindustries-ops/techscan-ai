package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class DexCallReferenceAnalyzerTest {
    private fun edge(caller: String, callee: String, opcode: String = "INVOKE_VIRTUAL", offset: Int = 4) =
        DexCallEdge("base:classes.dex", caller, callee, opcode, offset)

    @Test fun reportsStaticEdgesAndDistinctCallersAndCallees() {
        val result = DexCallReferenceAnalyzer.buildResult(
            1, 3,
            listOf(edge("LA;->start()V", "LB;->move()V"), edge("LA;->start()V", "LC;->score()I"))
        )
        assertEquals(2, result.json.getInt("edge_count"))
        assertEquals(1, result.json.getInt("unique_callers"))
        assertEquals(2, result.json.getInt("unique_callees"))
        assertTrue(result.report.contains("STATIC DEX CALL-REFERENCE INDEX"))
        assertTrue(result.report.contains("not proven runtime execution"))
    }

    @Test fun deduplicatesIdenticalReferencesButPreservesDifferentOffsets() {
        val result = DexCallReferenceAnalyzer.buildResult(
            1, 1,
            listOf(edge("LA;->a()V", "LB;->b()V", offset = 4),
                edge("LA;->a()V", "LB;->b()V", offset = 4),
                edge("LA;->a()V", "LB;->b()V", offset = 8))
        )
        assertEquals(2, result.edges.size)
    }

    @Test fun labelsEveryEdgeAsStaticNotRuntimeProof() {
        val result = DexCallReferenceAnalyzer.buildResult(1, 1, listOf(edge("LA;", "LB;")))
        assertEquals("STATIC_REFERENCE_NOT_RUNTIME_PROOF",
            result.json.getJSONArray("edges").getJSONObject(0).getString("status"))
    }

    @Test fun appliesHardEdgeBound() {
        val input = (0..DexCallReferenceAnalyzer.MAX_EDGES).map {
            edge("LA;->m$it()V", "LB;->target()V", offset = it)
        }
        val result = DexCallReferenceAnalyzer.buildResult(1, input.size, input)
        assertEquals(DexCallReferenceAnalyzer.MAX_EDGES, result.edges.size)
        assertTrue(result.truncated)
    }
}
