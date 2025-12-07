package com.chloe.dataagent.controller;

import com.chloe.dataagent.service.LlmService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/analysis")
public class WowAnalysisController {

    private final JdbcTemplate jdbcTemplate;
    private final LlmService llmService;

    public WowAnalysisController(JdbcTemplate jdbcTemplate, LlmService llmService) {
        this.jdbcTemplate = jdbcTemplate;
        this.llmService = llmService;
    }

    @PostMapping("/wow")
    public Map<String, Object> wow(@RequestBody Map<String, String> body) {
        String question = body.get("question");

        // 1️⃣ 让模型抽取省份（仍然强制英文）
        String extractPrompt = """
请从用户问题中提取省份名称，并只用以下英文枚举返回其中一个：
Zhejiang, Guangdong, Jiangsu, Beijing, Shanghai

只返回英文省份名，不要任何解释。

用户问题：
%s
""".formatted(question);

        String province = llmService.callLlm(extractPrompt);

        // 防炸
        if (province == null || province.isBlank()) {
            Map<String, Object> error = new HashMap<>();
            error.put("question", question);
            error.put("error", "未能正确识别省份");
            return error;
        }

        // 2️⃣ 最近 7 天销量 SQL
        String recentSql = String.format("""
SELECT SUM(amount) AS total
FROM sales
WHERE province = '%s'
  AND order_date >= CURDATE() - INTERVAL 7 DAY;
""", province);

        // 3️⃣ 之前 7 天销量 SQL
        String previousSql = String.format("""
SELECT SUM(amount) AS total
FROM sales
WHERE province = '%s'
  AND order_date < CURDATE() - INTERVAL 7 DAY
  AND order_date >= CURDATE() - INTERVAL 14 DAY;
""", province);

        // 4️⃣ 执行 SQL
        BigDecimal recentTotal = querySingleTotal(recentSql);
        BigDecimal previousTotal = querySingleTotal(previousSql);

        if (recentTotal == null) recentTotal = BigDecimal.ZERO;
        if (previousTotal == null) previousTotal = BigDecimal.ZERO;

        // 5️⃣ 计算变化率
        BigDecimal changeRate;
        if (previousTotal.compareTo(BigDecimal.ZERO) == 0) {
            changeRate = BigDecimal.ZERO;
        } else {
            changeRate = recentTotal
                    .subtract(previousTotal)
                    .divide(previousTotal, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));
        }

        // 6️⃣ 让 LLM 生成业务总结
        String summaryPrompt = """
%s 最近7天销量为 %s，之前7天销量为 %s，变化率为 %.2f%%。
请用一句中文总结是上涨还是下降，以及幅度如何。
""".formatted(province, recentTotal, previousTotal, changeRate);

        String summary = llmService.callLlm(summaryPrompt);

        // 7️⃣ 统一返回
        Map<String, Object> result = new HashMap<>();
        result.put("question", question);
        result.put("province", province);
        result.put("sql_recent", recentSql);
        result.put("sql_previous", previousSql);
        result.put("recentTotal", recentTotal);
        result.put("previousTotal", previousTotal);
        result.put("changeRate", changeRate);
        result.put("summary", summary);

        return result;
    }

    // ✅ 工具方法：执行 SUM(amount) 这类只返回一行一列的 SQL
    private BigDecimal querySingleTotal(String sql) {
        List<Map<String, Object>> list = jdbcTemplate.queryForList(sql);
        if (list.isEmpty() || list.get(0).get("total") == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(list.get(0).get("total").toString());
    }
}