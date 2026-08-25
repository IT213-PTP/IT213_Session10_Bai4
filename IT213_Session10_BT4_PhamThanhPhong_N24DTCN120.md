# Bài Tập 4: Giám Sát Chi Phí & Phân Tích Latency Trong Hệ Thống RikkeiPay

**Thông tin sinh viên:**
- **Họ và tên:** Phạm Thanh Phong
- **Mã sinh viên / Lớp:** N24DTCN120
- **Môn học:** IT213
- **Session:** Session 10 - Bài tập 4
- **Hệ sinh thái:** RIKKEI INTELLIGENT BANKING & ASSISTANT SUITE (RikkeiPay)

---

## 1. Cơ Chế Tính Toán Chi Phí (Token & Cost Tracking) Trên Langfuse

### 1.1. Cơ Chế Đếm Token Tự Động Từ Spring AI
Trong ứng dụng Spring AI, mỗi khi thực hiện cuộc gọi qua `ChatClient.call()`, Spring AI tự động trích xuất thông tin `Usage` từ đối tượng `ChatResponse` trả về bởi Provider (OpenAI, Ollama, Google Gemini, Anthropic, v.v.):
- **`inputTokens` (Prompt Tokens)**: Số lượng token trong câu hỏi của người dùng + System Prompt + Context RAG.
- **`outputTokens` (Completion Tokens)**: Số lượng token trong câu trả lời do LLM sinh ra.
- **`totalTokens`**: Tổng số token tiêu thụ (`inputTokens + outputTokens`).

Langfuse Java SDK / Advisor tự động đính kèm thông số `Usage` này vào đối tượng **Generation Telemetry** gửi về Langfuse Server.

---

### 1.2. Hướng Dẫn Cấu Hình Bảng Giá Model (Custom Model Prices) Trên Langfuse Dashboard
Để Langfuse tự động nhân số lượng Token đếm được ra **Tổng chi phí (USD)** của từng cuộc gọi, kỹ sư LLMOps thực hiện cấu hình trên **Langfuse Dashboard -> Settings -> Model Prices**:

1. **Thêm Model `gemini-2.5-flash`**:
   - **Model Name Matcher**: `gemini-2.5-flash`
   - **Input Price**: `$0.075` / 1,000,000 tokens
   - **Output Price**: `$0.300` / 1,000,000 tokens
   - **Unit**: `TOKENS`

2. **Thêm Model `deepseek-v3`**:
   - **Model Name Matcher**: `deepseek-v3`
   - **Input Price (Cache Miss)**: `$0.14` / 1,000,000 tokens
   - **Input Price (Cache Hit)**: `$0.014` / 1,000,000 tokens
   - **Output Price**: `$0.28` / 1,000,000 tokens
   - **Unit**: `TOKENS`

#### 📊 Bảng So Sánh Chi Phí Ước Tính Cho 1,000,000 Yêu Cầu Chuyển Tiền Tại RikkeiPay
*(Giả định trung bình 1 cuộc gọi RAG gồm: Input = 500 tokens, Output = 100 tokens)*

| Mô Hình (Model) | Chi Phí Input / 1M Requests | Chi Phí Output / 1M Requests | Tổng Chi Phí / 1M Requests | Đánh Giá Tối Ưu Chi Phí |
| :--- | :--- | :--- | :--- | :--- |
| **Gemini-2.5-Flash** | 500,000,000 * $0.075/1M = **$37.5** | 100,000,000 * $0.30/1M = **$30.0** | **$67.50 USD** (~1,700,000 VND) | **Rất tiết kiệm**, phản hồi nhanh. |
| **DeepSeek-V3 (Cache Miss)** | 500,000,000 * $0.14/1M = **$70.0** | 100,000,000 * $0.28/1M = **$28.0** | **$98.00 USD** (~2,480,000 VND) | Chi phí trung bình, suy luận sâu. |
| **DeepSeek-V3 (Prompt Cache Hit)**| 500,000,000 * $0.014/1M = **$7.0** | 100,000,000 * $0.28/1M = **$28.0** | **$35.00 USD** (~880,000 VND) | **Siêu tiết kiệm** khi dùng Prompt tĩnh lặp lại. |

---

## 2. Hướng Dẫn Phân Tích Biểu Đồ Latency Để Xác Định Bottleneck RAG

Khi một khách hàng thực hiện câu hỏi trên RikkeiPay Assistant và gặp tình trạng phản hồi chậm (> 3-5 giây), kỹ sư LLMOps cần mở giao diện **Trace Detail View** trên Langfuse để phân tích cây thực thi (**Trace Tree**).

```
┌────────────────────────────────────────────────────────────────────────┐
│ Root Trace: rag-query-pipeline (Total: 1570ms)                         │
├──────────────────────────────────────┬─────────────────────────────────┤
│ ├── Span: vector-db-retrieval        │ 120ms (7.6%)  [pgvector Search] │
│ └── Generation: llm-answer-generation│ 1450ms (92.4%) [DeepSeek Generation]│
└──────────────────────────────────────┴─────────────────────────────────┘
```

### 2.1. Ma Trận Chẩn Đoán Bottleneck RAG
Bằng cách so sánh độ trễ giữa `Retrieval Span` và `Generation Span`, ta xác định chính xác nguyên nhân gây chậm:

| Hiện Trạng Trên Langfuse Trace | Nguyên Nhân Cốt Lõi (Root Cause) | Giải Pháp Khắc Phục Lập Tức |
| :--- | :--- | :--- |
| **Retrieval Span chiếm > 60% tổng thời gian** (ví dụ: Retrieval 2.5s, Generation 0.8s) | 1. CSDL Supabase `pgvector` thiếu chỉ mục HNSW/IVFFlat.<br>2. Kích thước `top_k` quá lớn hoặc nạp chunk quá dài. | • Tạo HNSW index trên PostgreSQL.<br>• Giảm `top_k` từ 10 xuống 3-5.<br>• Tối ưu kích thước chunking (BT2 Session 08). |
| **Generation Span chiếm > 85% tổng thời gian** (ví dụ: Retrieval 0.1s, Generation 4.2s) | 1. Model LLM bị nghẽn mạng hoặc quá tải API.<br>2. Output token quá dài (LLM sinh câu văn rườm rà).<br>3. Thời gian **TTFT (Time To First Token)** của Provider lớn. | • Đổi mô hình sang `Gemini-2.5-Flash` (tốc độ cao hơn).<br>• Ép cấu trúc Output JSON ngắn gọn.<br>• Sử dụng Streaming Response (`Flux<String>`). |
| **Tổng Latency tăng vọt đột biến theo giờ cao điểm** | Nguồn lực Server Backend hoặc Docker Network bị quá tải CPU/RAM. | Scale out số lượng container Backend ứng dụng RikkeiPay. |

---

## 3. Mã Nguồn Java Minh Họa Gửi Token Usage & Latency Telemetry Thủ Công

### 3.1. Class Gửi Token Usage Thủ Cho Custom Models (`LangfuseCustomUsageService.java`)
> `file:///c:/Users/ACER/3D%20Objects/IT213/Session10/IT213_Session10_BT4_PhamThanhPhong_N24DTCN120/rikkei-pay-cost-latency-monitoring/src/main/java/com/rikkeipay/service/LangfuseCustomUsageService.java`

```java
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

@Service
public class LangfuseCustomUsageService {

    private static final Logger log = LoggerFactory.getLogger(LangfuseCustomUsageService.class);
    private final LangfuseClient langfuseClient;

    public LangfuseCustomUsageService(LangfuseClient langfuseClient) {
        this.langfuseClient = langfuseClient;
    }

    public void recordCustomModelGeneration(String modelName,
                                            String promptText,
                                            String responseText,
                                            int promptTokens,
                                            int completionTokens,
                                            Instant startTime,
                                            Instant endTime) {

        Trace trace = new Trace()
                .name("custom-llm-call-" + modelName)
                .metadata(Map.of("provider", "CUSTOM_GATEWAY"));

        try {
            langfuseClient.trace(trace);

            Usage usage = new Usage()
                    .inputTokens(promptTokens)
                    .outputTokens(completionTokens)
                    .totalTokens(promptTokens + completionTokens)
                    .unit("TOKENS");

            Generation generation = new Generation()
                    .name("generation-" + modelName)
                    .model(modelName)
                    .modelParameters(Map.of("temperature", 0.2, "max_tokens", 1024))
                    .input(promptText)
                    .output(responseText)
                    .usage(usage)
                    .startTime(startTime)
                    .endTime(endTime);

            langfuseClient.generation(generation);
            log.info("Ghi nhận thành công Generation Telemetry trên Langfuse cho Model [{}]", modelName);
        } catch (Exception e) {
            log.error("Lỗi khi gửi Custom Token Usage Telemetry: {}", e.getMessage(), e);
        }
    }
}
```

---

### 3.2. Class Phân Tách RAG Trace Thành Các Spans Độc Lập (`RagLatencyTracingService.java`)
> `file:///c:/Users/ACER/3D%20Objects/IT213/Session10/IT213_Session10_BT4_PhamThanhPhong_N24DTCN120/rikkei-pay-cost-latency-monitoring/src/main/java/com/rikkeipay/service/RagLatencyTracingService.java`

```java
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

@Service
public class RagLatencyTracingService {

    private static final Logger log = LoggerFactory.getLogger(RagLatencyTracingService.class);
    private final LangfuseClient langfuseClient;

    public RagLatencyTracingService(LangfuseClient langfuseClient) {
        this.langfuseClient = langfuseClient;
    }

    public void executeRagQuery(String userQuery, String modelName) {
        Instant traceStart = Instant.now();

        Trace trace = new Trace().name("rag-query-pipeline").input(userQuery);

        try {
            langfuseClient.trace(trace);

            // SPAN 1: RETRIEVAL VECTOR DB SPAN
            Instant retrievalStart = Instant.now();
            Thread.sleep(120); // Giả lập độ trễ PgVector 120ms
            List<String> docs = List.of("Quy định hạn mức chuyển tiền RikkeiPay 500tr/ngày");
            Instant retrievalEnd = Instant.now();

            Span retrievalSpan = new Span()
                    .name("vector-db-retrieval")
                    .input(Map.of("query", userQuery, "top_k", 3))
                    .output(Map.of("documents", docs))
                    .startTime(retrievalStart)
                    .endTime(retrievalEnd);
            langfuseClient.span(retrievalSpan);

            // SPAN 2: GENERATION LLM SPAN
            Instant generationStart = Instant.now();
            Thread.sleep(1450); // Giả lập độ trễ LLM Generation 1450ms
            String aiAnswer = "Hạn mức chuyển tiền tối đa là 500 triệu/ngày.";
            Instant generationEnd = Instant.now();

            Usage usage = new Usage().inputTokens(450).outputTokens(85).totalTokens(535).unit("TOKENS");
            Generation generation = new Generation()
                    .name("llm-answer-generation")
                    .model(modelName)
                    .input(Map.of("query", userQuery, "context", docs))
                    .output(aiAnswer)
                    .usage(usage)
                    .startTime(generationStart)
                    .endTime(generationEnd);
            langfuseClient.generation(generation);

            trace.output(aiAnswer);
            log.info("Hoàn tất RAG trace tổng thời gian: {}ms", Instant.now().toEpochMilli() - traceStart.toEpochMilli());
        } catch (Exception e) {
            log.error("Lỗi trong RAG pipeline: {}", e.getMessage(), e);
        }
    }
}
```

---

### 3.3. REST Controller Minh Họa API (`CostLatencyController.java`)
> `file:///c:/Users/ACER/3D%20Objects/IT213/Session10/IT213_Session10_BT4_PhamThanhPhong_N24DTCN120/rikkei-pay-cost-latency-monitoring/src/main/java/com/rikkeipay/controller/CostLatencyController.java`

```java
package com.rikkeipay.controller;

import com.rikkeipay.service.LangfuseCustomUsageService;
import com.rikkeipay.service.RagLatencyTracingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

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
        customUsageService.recordCustomModelGeneration(model, "Prompt demo", "Response demo", 150, 45, Instant.now().minusMillis(500), Instant.now());
        return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Đã gửi custom token usage telemetry sang Langfuse"));
    }

    @PostMapping("/execute-rag")
    public ResponseEntity<Map<String, String>> executeRag(@RequestBody Map<String, String> request) {
        ragTracingService.executeRagQuery("Hạn mức chuyển tiền là bao nhiêu?", "deepseek-v3");
        return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Đã thực hiện RAG Trace phân tách Spans thành công"));
    }
}
```

---

## 4. Kết Luận & Khuyến Nghị Vận Hành Cho RikkeiPay

1. **Tối Ưu Chi Phí**: 
   - Ưu tiên sử dụng **Gemini-2.5-Flash** cho các tác vụ giao tiếp thông thường để đạt hiệu năng chi phí tốt nhất ($67.50 USD / 1M lượt gọi).
   - Áp dụng **Prompt Caching** cho **DeepSeek-V3** nhằm giảm chi phí Input Token xuống còn $0.014 / 1M tokens đối với các System Prompt cố định.
2. **Tối Ưu Latency**:
   - Sử dụng **Trace Tree View** trên Langfuse để liên tục giám sát tỷ lệ thời gian giữa Vector Retrieval và LLM Generation.
   - Luôn đảm bảo chỉ mục **HNSW trên Supabase pgvector** được bảo trì định kỳ để giữ thời gian Retrieval < 150ms.
