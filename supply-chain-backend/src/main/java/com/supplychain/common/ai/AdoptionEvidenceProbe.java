package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiTaskLog;

import java.time.LocalDateTime;

/**
 * 采纳效果探针：一个环节一个实现，住在该环节自己领域表的模块里。
 * <p>
 * 指标 Service 只注入本接口，不认识任何业务 Mapper——「人最终填的数落在哪张表哪一列」是领域知识，
 * 抄进指标 SQL 就把报表层和询价/采购/销售三个模块耦死了，而指标 SQL 恰恰是最没人回头验的一类代码。
 * <p>
 * 环节确实没有既成事实可比时，登记进 {@link AdoptionExemptions} 而不是在这里返回「无可比对」：
 * 前者是设计决定，后者是运行时事实，混成一个值之后「探针漏装」就会看起来像「用户没用建议」。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public interface AdoptionEvidenceProbe {

    /** 本探针负责的环节 */
    AiTaskType task();

    /**
     * 读一条已采纳的调用记录，回查业务既成事实。
     * 单据被删、引用读不回、草稿里没有可比字段，一律按 noFact 处理而不抛——
     * 一个环节的取数失败不能让整页指标消失。
     */
    AdoptionEvidence loadDraftVsActual(AiTaskLog row);

    /**
     * 行级计数口径覆盖：批量草稿（补货建议）一次生成只落一行日志，
     * 「生成/采纳/忽略」必须回建议行数而不是日志行数。
     * 单草稿环节返回 null，由指标 Service 按调用记录的状态分布统计。
     */
    default Volume windowVolume(LocalDateTime start, LocalDateTime end) {
        return null;
    }

    /**
     * 一个环节在时间窗内的行级计数。
     *
     * @param pending      已生成但还没被人处置
     * @param insufficient 因数据不足而没有给出建议量的行，不计进 generated
     */
    record Volume(long generated, long adopted, long ignored, long pending, long insufficient) {
    }
}
