package com.chloe.dataagent.controller;

import com.chloe.dataagent.service.LlmService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/nl2sql")
public class Nl2SqlController {

    private final LlmService llmService;
    private final JdbcTemplate jdbcTemplate;

    public Nl2SqlController(LlmService llmService, JdbcTemplate jdbcTemplate) {
        this.llmService = llmService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping
    public Map<String, Object> nl2sql(@RequestBody Map<String, String> body) {
        String question = body.get("question");

        // 1️⃣ 构造 Prompt：让模型“只生成 SQL”
        String prompt = """
你是一个 MySQL SQL 自动生成器，只输出一条【可以直接执行的 SQL】。

数据库只有这一张表：
sales(order_id, product, province, amount, order_date)

【强制规则】
1. 只允许输出 SELECT 语句
2. 不允许输出任何解释
3. 不允许输出 ``` 包裹
4. 不允许输出自然语言
5. 结尾必须是分号 ;

用户问题：
%s
""".formatted(question);

        // 2️⃣ 调用 LLM 生成 SQL
        String sql = llmService.callLlm(prompt);

        // 3️⃣ 执行 SQL
        List<Map<String, Object>> result;

        if (sql == null || sql.trim().isEmpty() || sql.contains("模型未返回有效结果")) {
            Map<String, Object> error = new HashMap<>();
            error.put("question", question);
            error.put("sql", sql);
            error.put("error", "大模型未返回有效 SQL");
            return error;
        }

        try {
            result = jdbcTemplate.queryForList(sql);
        } catch (Exception e) {
            e.printStackTrace();
            Map<String, Object> error = new HashMap<>();
            error.put("question", question);
            error.put("sql", sql);
            error.put("error", "SQL 执行失败");
            error.put("message", e.getMessage());
            return error;
        }


        // 4️⃣ 再让 LLM 把结果“翻译成人话”
        String summaryPrompt = """
这是 SQL 查询结果（JSON）：
%s

请用一句通俗易懂的中文总结这个结果。
""".formatted(result.toString());

        String summary = llmService.callLlm(summaryPrompt);

        // 5️⃣ 统一返回
        Map<String, Object> response = new HashMap<>();
        response.put("question", question);
        response.put("sql", sql);
        response.put("result", result);
        response.put("summary", summary);

        return response;
    }
}
