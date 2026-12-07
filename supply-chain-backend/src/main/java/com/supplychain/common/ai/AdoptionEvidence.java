package com.supplychain.common.ai;

/**
 * 一条草稿与业务既成事实的比对结果。
 * <p>
 * 计成三个数而不是一个状态位，因为一行日志可能代表一批草稿（补货建议一次生成几十行），
 * 指标 Service 只要把这些数相加就能得出环节口径的三态分布。
 * 展示出去的文案固定只有「已按建议执行 / 与建议不同 / 无可比对的实际单据」三句，
 * 出现第四个数就是给页面加了没人看得懂的一列。
 *
 * @param matched  人已按建议执行，且与草稿一致
 * @param differed 人改了建议的数或选项
 * @param noFact   还没有可比对的实际单据，按 §7 不并入分母
 * @param detail   「与建议不同」时那句差多少的人话，其余情况为 null
 */
public record AdoptionEvidence(int matched, int differed, int noFact, String detail) {

    /** 草稿对不上任何实际单据：单据被删、还没提交、或本轮根本没有可比字段 */
    public static AdoptionEvidence withoutFact() {
        return new AdoptionEvidence(0, 0, 1, null);
    }

    /** 一次生成铺开多行草稿的环节（补货建议）用这个：三个数是这一批里的行数 */
    public static AdoptionEvidence ofLines(int matched, int differed, int noFact, String detail) {
        return new AdoptionEvidence(matched, differed, noFact, detail);
    }

    /**
     * 一行日志就是一整份草稿的环节（评标建议、采购单草稿、报价识别）用这个归一：
     * 整份照做才算「已按建议执行」，改过其中任何一条就算「与建议不同」。
     * 按草稿里的条数计的话分子是品类行数、分母是日志行数，一次生成五个品类全对就是 500% 采纳率。
     */
    public static AdoptionEvidence ofDraft(boolean differedAny, String detail) {
        return new AdoptionEvidence(differedAny ? 0 : 1, differedAny ? 1 : 0, 0, detail);
    }
}
