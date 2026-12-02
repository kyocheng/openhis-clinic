package com.geeke.utils;

import com.geeke.common.sequence.service.SequenceService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * 处方流水号生成。
 *
 * <p>编号格式：yyyyMMdd + 6 位日序号（如 20261202000001）。
 * 计数由 MySQL 的 {@code sys_squence} 表维护（规则见 {@code sys_code_rule.recipel_code}），
 * 不再依赖 Redis；后端/Redis 重启都不会导致当天重号。</p>
 */
@Component
@RequiredArgsConstructor
public class SerialNoUtils {

    private static final Logger logger = LoggerFactory.getLogger(SerialNoUtils.class);
    private static final String RULE_CODE = "recipel_code";

    private final SequenceService sequenceService;

    /**
     * 生成当天的下一个处方流水号。
     *
     * @return yyyyMMdd + 6 位序号
     */
    @Transactional
    public String generateSerialNo() {
        Map<String, Object> biz = new HashMap<>(2);
        // 前缀与最终编号共用同一个日期，避免跨零点时前缀和序号落在不同天
        biz.put("createDate", new Date());

        String serialNo;
        try {
            serialNo = sequenceService.generate(null, RULE_CODE, biz);
        } catch (DuplicateKeyException e) {
            // 每天首次生成时，极小概率出现并发插入序号行；此时重试一次即可
            logger.warn("处方序号行并发创建，重试一次：{}", e.getMessage());
            serialNo = sequenceService.generate(null, RULE_CODE, biz);
        }
        if (serialNo == null) {
            logger.error("缺少编号规则 {}，请执行 Code/medical2.0/back/mysql/migrations 下的迁移", RULE_CODE);
            throw new IllegalStateException("缺少编号规则 " + RULE_CODE);
        }
        return serialNo;
    }
}
