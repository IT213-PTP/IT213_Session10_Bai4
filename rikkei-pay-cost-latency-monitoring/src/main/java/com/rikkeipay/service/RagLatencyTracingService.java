package com.rikkeipay.service;

import io.langfuse.client.LangfuseClient;
import io.langfuse.client.model.Generation;
import io.langfuse.client.model.Span;
import io.langfuse.client.model.Trace;
import io.langfuse.client.model.Usage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Service minh họa phân tách Trace RAG thành các Spans độc lập:
 * 1. Vector DB Retrieval Span (Đo độ trễ tìm kiếm pgvector)
 * 2. LLM Generation Span (Đo độ trễ sinh câu trả lời AI)
 * Giúp kỹ sư LLMOps xác định chính xác Bottleneck của luồng RAG trên Langfuse Dashboard.
 */
@Service
public class RagLatencyTracingService {

    private static final Logger log = LoggerFactory.getLogger(RagLatencyTracingService.class);

    private final LangfuseClient langfuseClient;

    public RagLatencyTracingService(LangfuseClient langfuseClient) {
        this.langfuseClient = langfuseClient;
    }

    /**
     * Giả lập quy trình RAG hoàn chỉnh kèm ghi nhận Latency Chi Tiết
     */
    public void executeRagQuery(String userQuery, String modelName) {
        Instant traceStart = Instant.now();

        // 1. Tạo Root Trace
        Trace trace = new Trace()
                .name("rag-query-pipeline")
                .input(userQuery)
                .metadata(Map.of("rag_type", "Defensive-RAG", "db", "Supabase-PgVector"));

        try {
            langfuseClient.trace(trace);

            // ==========================================
            // BƯỚC 1: TRUY VẤN VECTOR DATABASE (RETRIEVAL SPAN)
            // ==========================================
            Instant retrievalStart = Instant.now();
            log.info("Bắt đầu truy vấn Supabase pgvector cho câu hỏi: [{}]", userQuery);

            // Giả lập latency tìm kiếm pgvector (ví dụ: 120ms)
            Thread.sleep(120);
            List<String> retrievedDocs = List.of(
                    "Quy định chuyển tiền RikkeiPay: Hạn mức tối đa 500 triệu/ngày.",
                    "Chính sách bảo mật: Xác thực OTP cho giao dịch > 10 triệu."
            );
            Instant retrievalEnd = Instant.now();

            // Gửi Telemetry cho Retrieval Span
            Span retrievalSpan = new Span()
                    .name("vector-db-retrieval")
                    .input(Map.of("query", userQuery, "top_k", 3))
                    .output(Map.of("retrieved_count", retrievedDocs.size(), "documents", retrievedDocs))
                    .startTime(retrievalStart)
                    .endTime(retrievalEnd);
            langfuseClient.span(retrievalSpan);


            // ==========================================
            // BƯỚC 2: SINH CÂU TRẢ LỜI BẰNG LLM (GENERATION SPAN)
            // ==========================================
            Instant generationStart = Instant.now();
            log.info("Bắt đầu gửi Prompt + Grounding Context tới Model: [{}]", modelName);

            // Giả lập latency sinh văn bản của LLM (ví dụ: 1450ms)
            Thread.sleep(1450);
            String aiAnswer = "Theo quy định RikkeiPay, hạn mức chuyển tiền tối đa là 500 triệu/ngày và yêu cầu OTP cho giao dịch trên 10 triệu.";
            Instant generationEnd = Instant.now();

            // Gửi Telemetry cho Generation Span kèm Usage
            Usage usage = new Usage().inputTokens(450).outputTokens(85).totalTokens(535).unit("TOKENS");
            Generation generation = new Generation()
                    .name("llm-answer-generation")
                    .model(modelName)
                    .input(Map.of("user_query", userQuery, "context", retrievedDocs))
                    .output(aiAnswer)
                    .usage(usage)
                    .startTime(generationStart)
                    .endTime(generationEnd);
            langfuseClient.generation(generation);

            // Cập nhật kết quả cuối cùng cho Trace
            trace.output(aiAnswer);

            long totalDuration = Instant.now().toEpochMilli() - traceStart.toEpochMilli();
            log.info("Hoàn tất RAG pipeline tổng thời gian: {}ms (Retrieval: {}ms, Generation: {}ms)",
                    totalDuration,
                    retrievalEnd.toEpochMilli() - retrievalStart.toEpochMilli(),
                    generationEnd.toEpochMilli() - generationStart.toEpochMilli());

        } catch (Exception e) {
            log.error("Lỗi trong RAG pipeline: {}", e.getMessage(), e);
        }
    }
}
