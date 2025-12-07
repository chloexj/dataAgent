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
@RequestMapping("/analysis")
public class TrendAnalysisController {

    private final JdbcTemplate jdbcTemplate;
    private final LlmService llmService;

    public TrendAnalysisController(JdbcTemplate jdbcTemplate, LlmService llmService) {
        this.jdbcTemplate = jdbcTemplate;
        this.llmService = llmService;
    }

    @PostMapping("/trend")
    public Map<String, Object> trend(@RequestBody Map<String, String> body) {
        String question = body.get("question");

        // 1️⃣ 让模型生成“趋势分析 SQL”
        String sqlPrompt = """
你是一个 MySQL 数据分析助手。
数据库只有一张表：
sales(order_id, product, province, amount, order_date)

【重要规则】
province 字段的取值只能使用英文枚举：
Zhejiang, Guangdong, Jiangsu, Beijing, Shanghai
禁止使用中文省名。

请根据用户问题，生成【每日销量趋势】的 SQL：
要求：
1. 只输出 SELECT 语句
2. 必须按 order_date 分组
3. 只输出 SQL，不要解释
4. 结尾必须是分号 ;

用户问题：
%s
""".formatted(question);

        String sql = llmService.callLlm(sqlPrompt);

        // ✅ 防炸：模型没返回有效 SQL，直接返回错误
        if (sql == null || sql.trim().isEmpty() || !sql.toLowerCase().startsWith("select")) {
            Map<String, Object> error = new HashMap<>();
            error.put("question", question);
            error.put("sql", sql);
            error.put("error", "大模型没有生成有效的趋势分析 SQL");
            return error;
        }

        // 2️⃣ 执行 SQL，获取趋势数据
        List<Map<String, Object>> trendData;
        try {
            trendData = jdbcTemplate.queryForList(sql);
        } catch (Exception e) {
            e.printStackTrace();
            Map<String, Object> error = new HashMap<>();
            error.put("question", question);
            error.put("sql", sql);
            error.put("error", "趋势 SQL 执行失败");
            error.put("message", e.getMessage());
            return error;
        }

        // 3️⃣ 让 LLM 总结趋势
        String summaryPrompt = """
这是某省份最近一段时间的每日销量趋势数据（JSON）：
%s

请用一句中文总结这个趋势，例如：是整体上升、下降还是波动。
""".formatted(trendData.toString());

        String summary = llmService.callLlm(summaryPrompt);

        // 4️⃣ 统一返回
        Map<String, Object> result = new HashMap<>();
        result.put("question", question);
        result.put("sql", sql);
        result.put("trendData", trendData);
        result.put("summary", summary);

        return result;
    }
}
