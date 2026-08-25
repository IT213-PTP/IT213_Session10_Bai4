package com.rikkeipay.controller;

import com.rikkeipay.service.LangfuseCustomUsageService;
import com.rikkeipay.service.RagLatencyTracingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

/**
 * REST Controller minh họa API Giám sát Chi phí & Latency
 */
@RestController
@RequestMapping("/api/v1/monitoring")
public class CostLatencyController {

    private final LangfuseCustomUsageService customUsageService;
    private final RagLatencyTracingService ragTracingService;

    public CostLatencyController(LangfuseCustomUsageService customUsageService,
                                 RagLatencyTracingService ragTracingService) {
        this.customUsageService = customUsageService;
        this.ragTracingService = ragTracingService;
    }

    @PostMapping("/record-usage")
    public ResponseEntity<Map<String, String>> recordUsage(@RequestBody Map<String, Object> request) {
        String model = (String) request.getOrDefault("model", "gemini-2.5-flash");
        String prompt = (String) request.getOrDefault("prompt", "Tư vấn hạn mức chuyển tiền");
        String response = (String) request.getOrDefault("response", "Hạn mức chuyển tiền tối đa là 500 triệu/ngày.");
        int promptTokens = ((Number) request.getOrDefault("prompt_tokens", 150)).intValue();
        int completionTokens = ((Number) request.getOrDefault("completion_tokens", 45)).intValue();

        Instant start = Instant.now().minusMillis(650);
        Instant end = Instant.now();

        customUsageService.recordCustomModelGeneration(model, prompt, response, promptTokens, completionTokens, start, end);

        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Đã gửi custom token usage telemetry thành công sang Langfuse"
        ));
    }

    @PostMapping("/execute-rag")
    public ResponseEntity<Map<String, String>> executeRag(@RequestBody Map<String, String> request) {
        String query = request.getOrDefault("query", "Quy định hạn mức chuyển tiền là gì?");
        String model = request.getOrDefault("model", "deepseek-v3");

        ragTracingService.executeRagQuery(query, model);

        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Đã thực hiện RAG Trace và phân tách Retrieval & Generation Spans thành công"
        ));
    }
}
