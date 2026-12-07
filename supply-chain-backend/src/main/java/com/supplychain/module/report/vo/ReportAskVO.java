package com.supplychain.module.report.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 报表问答入参。数据集、指标、区间都不由前端指定，前端只把自己当前筛选的区间作为默认值传上来，
 * 这样「问屏幕上这批数」与报表页口径一致，而提问里点名的时间范围由服务端解析后再覆盖它。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReportAskVO {

    @NotBlank(message = "请输入要问的内容")
    @Size(max = 200, message = "提问不超过 200 字")
    @Schema(description = "中文提问，例如「上个月采购金额最高的三家门店」")
    private String question;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Schema(description = "页面当前筛选的开始日期，提问未点明时间时用它")
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @Schema(description = "页面当前筛选的结束日期，提问未点明时间时用它")
    private LocalDate endDate;
}
