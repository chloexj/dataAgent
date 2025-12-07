package com.chloe.dataagent.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
//@Service
//public class LlmService {
//
//    private final ChatClient chatClient;
//
//    public LlmService(ChatClient chatClient) {
//        this.chatClient = chatClient;
//    }
//
//    public String callLlm(String promptText) {
//        try {
//            Prompt prompt = new Prompt(promptText);
//
//            return chatClient
//                    .call(prompt)
//                    .getResult()
//                    .getOutput()
//                    .getContent();
//
//        } catch (Exception e) {
//            e.printStackTrace();
//            return "调用大模型失败：" + e.getMessage();
//        }
//    }
//}
@Service
public class LlmService {

    @Value("${qwen.api.key}")
    private String apiKey;

    private static final String API_URL = "https://dashscope.aliyuncs.com/api/v1/services/aigc/text-generation/generation";

    public String callLlm(String prompt) {
        try {
            // 1️⃣ 构造请求体
            Map<String, Object> body = new HashMap<>();
            body.put("model", "qwen-plus");

            Map<String, Object> input = new HashMap<>();
            input.put("prompt", prompt);
            body.put("input", input);

            ObjectMapper mapper = new ObjectMapper();
            String jsonBody = mapper.writeValueAsString(body);

            // 2️⃣ 创建 HTTP 请求
            URL url = new URL(API_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            conn.setRequestProperty("Content-Type", "application/json");

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }

            // 3️⃣ 读取响应
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            conn.getResponseCode() >= 400 ? conn.getErrorStream() : conn.getInputStream(),
                            StandardCharsets.UTF_8))) {

                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }

            String rawResponse = sb.toString();
            System.out.println("【QWEN RAW RESPONSE】=" + rawResponse);

            // 4️⃣ 解析返回 JSON（兼容三种结构：string / array / 新版 choices）
            JsonNode root = mapper.readTree(rawResponse);

// ✅ 情况 1：现在你真实用到的这种（text 是字符串）
            JsonNode textNode = root.path("output").path("text");
            if (!textNode.isMissingNode() && textNode.isTextual()) {
                return textNode.asText().trim();   // ✅ 正确拿到你刚才那条 SQL
            }

// ✅ 情况 2：旧版（text 是数组）
            if (textNode.isArray() && textNode.size() > 0) {
                return textNode.get(0).asText().trim();
            }

// ✅ 情况 3：新版 choices 结构（兜底）
            JsonNode contentNode = root
                    .path("output")
                    .path("choices")
                    .path(0)
                    .path("message")
                    .path("content");

            if (!contentNode.isMissingNode() && !contentNode.asText().isBlank()) {
                return contentNode.asText().trim();
            }

// ✅ 最终兜底
            return "模型未返回有效结果";

        } catch (Exception e) {
            e.printStackTrace();
            return "调用大模型失败：" + e.getMessage();
        }
    }
}