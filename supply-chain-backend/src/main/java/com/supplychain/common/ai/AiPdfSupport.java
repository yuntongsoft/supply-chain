package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 报价单 PDF 转页图（AI-1-7）：视觉模型只收位图，这里把页面渲染成 JPEG 后走与拍照同一条通道。
 * 不做文本抽取——PDF 的文本流只按绘制顺序排列，没有列边界，抽出来的字串会把「单价」和「数量」
 * 挤进同一格，认错的数字比认不出更难发现。
 *
 * <p>渲染发生在请求线程上，所以页数与 DPI 都要有上限：A4 在 150DPI 是 1240×1754，
 * 再高对价目表的识别没有增益，只会把堆和 CPU 一起吃掉。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
public final class AiPdfSupport {

    /** 一次识别的内联总量与单图上限同源：多页要分摊，不能让三页 PDF 发出三倍的请求体 */
    private static final int TOTAL_BUDGET = 1_500_000;

    /** 分摊到这一档还不够就拒收，再小模型就读不清表格了 */
    private static final int MIN_PAGE_BUDGET = 400_000;

    /** 报价单极少超过三页，超出部分只说明不读取，免得供应商以为都填上了 */
    private static final int MAX_PAGES = 3;

    private static final int MIN_DPI = 60;

    private static final int MAX_DPI = 150;

    private static final byte[] MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private static final Set<String> PDF_EXTENSIONS = Set.of("pdf");

    private AiPdfSupport() {
    }

    public static boolean isPdf(String ext) {
        return ext != null && PDF_EXTENSIONS.contains(ext.toLowerCase(Locale.ROOT));
    }

    /**
     * @throws BusinessException 文件不是 PDF、需要密码、解不开或页图压不进预算——调用侧据此拒收，不发起模型调用
     */
    public static Pages jpegPages(byte[] source) {
        if (source == null || source.length == 0) {
            throw reject("报价 PDF 是空文件，请重新选择");
        }
        if (!isPdfFile(source)) {
            throw reject("这份附件不是 PDF 内容，请确认文件没有改名或损坏");
        }
        try (PDDocument document = Loader.loadPDF(source)) {
            int total = document.getNumberOfPages();
            if (total == 0) {
                throw reject("报价 PDF 里没有页面，请重新选择文件");
            }
            int pages = Math.min(total, MAX_PAGES);
            int budget = Math.max(MIN_PAGE_BUDGET, TOTAL_BUDGET / pages);
            PDFRenderer renderer = new PDFRenderer(document);
            List<String> dataUrls = new ArrayList<>(pages);
            for (int index = 0; index < pages; index++) {
                BufferedImage rendered = renderer.renderImageWithDPI(index, dpi(document.getPage(index)),
                        ImageType.RGB);
                String dataUrl = AiImageSupport.jpegDataUrl(rendered, budget);
                if (dataUrl == null) {
                    throw reject("报价 PDF 的页面太复杂，压不进上传上限，请改传表格文件");
                }
                dataUrls.add(dataUrl);
            }
            return new Pages(dataUrls, total);
        } catch (InvalidPasswordException e) {
            // 只设了所有者密码的导出件能正常渲染，只有要打开密码时才拦：这一类供应商自己就能解密
            throw reject("报价 PDF 设了打开密码，请解密后再上传");
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.warn("[报价识别] PDF 解析失败: size={}, cause={}", source.length, e.toString());
            throw reject("报价 PDF 解析失败，请改传表格或拍照上传");
        }
    }

    /**
     * 页面尺寸以 1/72 英寸为单位，先按长边折算到与位图通道同一个上限，再夹进 DPI 区间
     */
    private static float dpi(PDPage page) {
        PDRectangle box = page.getMediaBox();
        double longest = Math.max(box.getWidth(), box.getHeight());
        long fitted = longest <= 0 ? MAX_DPI : Math.round((double) AiImageSupport.maxEdge() * 72D / longest);
        return (float) Math.max(MIN_DPI, Math.min(MAX_DPI, fitted));
    }

    private static boolean isPdfFile(byte[] source) {
        if (source.length < MAGIC.length) {
            return false;
        }
        for (int index = 0; index < MAGIC.length; index++) {
            if (source[index] != MAGIC[index]) {
                return false;
            }
        }
        return true;
    }

    private static BusinessException reject(String message) {
        return new BusinessException("AI_QUOTE_FILE_UNREADABLE", message);
    }

    /**
     * @param totalPages 文档真实页数，用于告诉供应商后面还有没读的页
     */
    public record Pages(List<String> dataUrls, int totalPages) {

        public int readPages() {
            return dataUrls.size();
        }

        public boolean truncated() {
            return totalPages > dataUrls.size();
        }
    }
}
