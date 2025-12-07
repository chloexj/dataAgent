package com.chloe.dataagent.controller;

import com.chloe.dataagent.service.LlmService;
import com.chloe.dataagent.service.RagService;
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
public class RootCauseAnalysisController {

    private final JdbcTemplate jdbcTemplate;
    private final LlmService llmService;
    private final RagService ragService;

    public RootCauseAnalysisController(
            JdbcTemplate jdbcTemplate,
            LlmService llmService,
            RagService ragService) {
        this.jdbcTemplate = jdbcTemplate;
        this.llmService = llmService;
        this.ragService = ragService;
    }
    @PostMapping("/root-cause")
    public Map<String, Object> rootCause(@RequestBody Map<String, String> body) {
        String question = body.get("question");

        // 1️⃣ 抽取省份（英文枚举）
        String extractPrompt = """
请从用户问题中提取省份名称，并只用以下英文枚举返回其中一个：
Zhejiang, Guangdong, Jiangsu, Beijing, Shanghai

只返回英文省份名，不要任何解释。

用户问题：
%s
""".formatted(question);

        String province = llmService.callLlm(extractPrompt);

        if (province == null || province.isBlank()) {
            return Map.of(
                    "question", question,
                    "error", "未能识别省份"
            );
        }

        // 2️⃣ 最近7天总销量
        String recentSql = String.format("""
SELECT SUM(amount) AS total
FROM sales
WHERE province = '%s'
  AND order_date >= CURDATE() - INTERVAL 7 DAY;
""", province);

        // 3️⃣ 之前7天总销量
        String previousSql = String.format("""
SELECT SUM(amount) AS total
FROM sales
WHERE province = '%s'
  AND order_date < CURDATE() - INTERVAL 7 DAY
  AND order_date >= CURDATE() - INTERVAL 14 DAY;
""", province);

        BigDecimal recentTotal = querySingleTotal(recentSql);
        BigDecimal previousTotal = querySingleTotal(previousSql);

        if (recentTotal == null) recentTotal = BigDecimal.ZERO;
        if (previousTotal == null) previousTotal = BigDecimal.ZERO;

        // 4️⃣ 计算变化率
        BigDecimal changeRate;
        if (previousTotal.compareTo(BigDecimal.ZERO) == 0) {
            changeRate = BigDecimal.ZERO;
        } else {
            changeRate = recentTotal
                    .subtract(previousTotal)
                    .divide(previousTotal, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));
        }

        // 5️⃣ 最近7天产品结构拆解（这一步是“根因核心”）
        String productSql = String.format("""
SELECT product, SUM(amount) AS total
FROM sales
WHERE province = '%s'
  AND order_date >= CURDATE() - INTERVAL 7 DAY
GROUP BY product
ORDER BY total DESC;
""", province);

        List<Map<String, Object>> productBreakdown = jdbcTemplate.queryForList(productSql);

        // 6️⃣ 让 LLM 做“根因解释”
        String knowledge = ragService.loadKnowledge();

        String ragSummaryPrompt = """
你是一个企业经营分析助手。

【业务知识】
%s

【数据分析结果】
%s 最近7天销量为 %s，之前7天为 %s，变化率为 %.2f%%。
最近7天各产品销量分布如下（JSON）：
%s

请结合【业务知识】和【数据结果】，用 1~2 句中文说明：
1. 是上涨还是下降
2. 哪些产品是主要驱动力
3. 是否与促销或政策存在合理关联
""".formatted(
                knowledge,
                province,
                recentTotal,
                previousTotal,
                changeRate,
                productBreakdown.toString()
        );

        String summary = llmService.callLlm(ragSummaryPrompt);

        // 7️⃣ 统一返回
        Map<String, Object> result = new HashMap<>();
        result.put("question", question);
        result.put("province", province);
        result.put("recentTotal", recentTotal);
        result.put("previousTotal", previousTotal);
        result.put("changeRate", changeRate);
        result.put("productBreakdown", productBreakdown);
        result.put("summary", summary);

        return result;
    }

    // ✅ 工具方法：执行 SUM(amount)
    private BigDecimal querySingleTotal(String sql) {
        List<Map<String, Object>> list = jdbcTemplate.queryForList(sql);
        if (list.isEmpty() || list.get(0).get("total") == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(list.get(0).get("total").toString());
    }
}
