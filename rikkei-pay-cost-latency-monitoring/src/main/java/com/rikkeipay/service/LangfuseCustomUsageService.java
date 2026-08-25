package com.rikkeipay.service;

import io.langfuse.client.LangfuseClient;
import io.langfuse.client.model.Generation;
import io.langfuse.client.model.Trace;
import io.langfuse.client.model.Usage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

/**
 * Service minh họa gửi thủ công Token Usage và Latency Telemetry sang Langfuse
 * đối với các Custom LLM Models hoặc Local Models (như Ollama, DeepSeek-V3 custom endpoint)
 * không tự động cung cấp Usage Metadata qua Spring AI.
 */
@Service
public class LangfuseCustomUsageService {

    private static final Logger log = LoggerFactory.getLogger(LangfuseCustomUsageService.class);

    private final LangfuseClient langfuseClient;

    public LangfuseCustomUsageService(LangfuseClient langfuseClient) {
        this.langfuseClient = langfuseClient;
    }

    /**
     * Ghi nhận một lượt gọi LLM với thông số Token Usage thủ công.
     *
     * @param modelName        Tên model (vd: "gemini-2.5-flash", "deepseek-v3")
     * @param promptText       Nội dung prompt gửi đi
     * @param responseText     Nội dung câu trả lời sinh ra
     * @param promptTokens     Số lượng input tokens
     * @param completionTokens Số lượng output tokens
     * @param startTime        Thời điểm bắt đầu gọi API
     * @param endTime          Thời điểm kết thúc gọi API
     */
    public void recordCustomModelGeneration(String modelName,
                                            String promptText,
                                            String responseText,
                                            int promptTokens,
                                            int completionTokens,
                                            Instant startTime,
                                            Instant endTime) {

        log.info("Ghi nhận telemetry thủ công cho Model: [{}], InputTokens: [{}], OutputTokens: [{}]",
                modelName, promptTokens, completionTokens);

        // 1. Tạo Trace tổng quan cho lượt gọi
        Trace trace = new Trace()
                .name("custom-llm-call-" + modelName)
                .metadata(Map.of(
                        "provider", "CUSTOM_GATEWAY",
                        "environment", "production"
                ));

        try {
            langfuseClient.trace(trace);

            // 2. Tạo đối tượng Usage để báo cáo số lượng Token thủ công
            Usage usage = new Usage()
                    .inputTokens(promptTokens)
                    .outputTokens(completionTokens)
                    .totalTokens(promptTokens + completionTokens)
                    .unit("TOKENS");

            // 3. Khởi tạo và ghi nhận Generation span kèm thời gian latency & token usage
            Generation generation = new Generation()
                    .name("generation-" + modelName)
                    .model(modelName)
                    .modelParameters(Map.of(
                            "temperature", 0.2,
                            "max_tokens", 1024
                    ))
                    .input(promptText)
                    .output(responseText)
                    .usage(usage)
                    .startTime(startTime)
                    .endTime(endTime);

            // Gửi generation telemetry gắn kết với Trace
            langfuseClient.generation(generation);

            log.info("Ghi nhận thành công Generation Telemetry trên Langfuse cho Model [{}]", modelName);

        } catch (Exception e) {
            log.error("Lỗi khi gửi Custom Token Usage Telemetry lên Langfuse: {}", e.getMessage(), e);
        }
    }
}
