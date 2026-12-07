package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PDF 通道的三条口径：页数与内联预算一起封顶（三页不能发出三倍请求体）、
 * 只有要打开密码的才拒收（导出件普遍带所有者密码，一并拒掉等于整条通道不能用）、
 * 后缀写成 pdf 但内容不是的要在渲染前挡下。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class AiPdfSupportTest {

    private static final String PREFIX = "data:image/jpeg;base64,";

    @Test
    void onlyPdfExtensionRoutesHere() {
        assertTrue(AiPdfSupport.isPdf("pdf"));
        assertTrue(AiPdfSupport.isPdf("PDF"));
        assertFalse(AiPdfSupport.isPdf("xlsx"));
        assertFalse(AiPdfSupport.isPdf(null));
    }

    @Test
    void rendersEveryPageUpToTheCap() throws IOException {
        AiPdfSupport.Pages pages = AiPdfSupport.jpegPages(pdf(4, PDRectangle.A4, false));

        assertEquals(3, pages.readPages());
        assertEquals(4, pages.totalPages());
        assertTrue(pages.truncated());
        assertEquals(3, pages.dataUrls().size());
        assertTrue(pages.dataUrls().get(0).startsWith(PREFIX));
    }

    /**
     * 单张图的内联上限是 1.5MB，三页分摊到每页 500KB：不封顶的话一次三页就是三倍的请求体，
     * 而这条链路走的是同步请求线程
     */
    @Test
    void pageBudgetScalesWithPageCount() throws IOException {
        String single = AiPdfSupport.jpegPages(pdf(1, PDRectangle.A4, false)).dataUrls().get(0);
        List<String> triple = AiPdfSupport.jpegPages(pdf(3, PDRectangle.A4, false)).dataUrls();

        assertTrue(decodedBytes(single).length <= 1_500_000);
        for (String dataUrl : triple) {
            assertTrue(decodedBytes(dataUrl).length <= 500_000,
                    "每页应分摊到 500KB 以内，实际 " + decodedBytes(dataUrl).length);
        }
    }

    @Test
    void renderedPagesStayInsideThePixelCeiling() throws IOException {
        AiPdfSupport.Pages pages = AiPdfSupport.jpegPages(pdf(1, new PDRectangle(2000F, 1200F), false));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(decodedBytes(pages.dataUrls().get(0))));

        assertTrue(image.getWidth() <= 2048 && image.getHeight() <= 2048,
                "渲染长边超限: " + image.getWidth() + "x" + image.getHeight());
        assertTrue(image.getWidth() > 200 && image.getHeight() > 100);
    }

    @Test
    void blankPdfStillProducesOnePage() throws IOException {
        assertEquals(1, AiPdfSupport.jpegPages(pdf(1, PDRectangle.A4, false)).readPages());
    }

    @Test
    void refusesContentThatIsNotReallyPdf() {
        // 把 docx 改名成 pdf 的情况：不能交给渲染层抛栈，要说清是文件本身不对
        BusinessException renamed = assertThrows(BusinessException.class,
                () -> AiPdfSupport.jpegPages("PK zip renamed to pdf".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(renamed.getMessage().contains("不是 PDF"), renamed.getMessage());

        BusinessException broken = assertThrows(BusinessException.class,
                () -> AiPdfSupport.jpegPages("%PDF-1.7 but the body is gone".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(broken.getMessage().contains("解析失败"), broken.getMessage());

        assertEquals("报价 PDF 是空文件，请重新选择",
                assertThrows(BusinessException.class,
                        () -> AiPdfSupport.jpegPages(new byte[0])).getMessage());
    }

    /**
     * 只设所有者密码（限制复制/打印）的导出件必须照常识别：微信、ERP 导出的 PDF 几乎都是这一类，
     * 按 isEncrypted 一律拒收等于整条通道形同虚设
     */
    @Test
    void ownerPasswordOnlyStillRenders() throws IOException {
        byte[] ownerOnly = protectedPdf(PDRectangle.A4, "owner", "");

        assertEquals(1, AiPdfSupport.jpegPages(ownerOnly).readPages());
    }

    @Test
    void asksForDecryptionWhenAnOpenPasswordIsRequired() throws IOException {
        byte[] locked = protectedPdf(PDRectangle.A4, "owner", "secret");

        BusinessException e = assertThrows(BusinessException.class, () -> AiPdfSupport.jpegPages(locked));

        assertTrue(e.getMessage().contains("打开密码"), e.getMessage());
    }

    private static byte[] pdf(int pages, PDRectangle size, boolean ownerPasswordOnly) throws IOException {
        return ownerPasswordOnly
                ? protectedPdf(size, "owner", "")
                : writePdf(pages, size, null);
    }

    private static byte[] protectedPdf(PDRectangle size, String ownerPassword, String userPassword)
            throws IOException {
        AccessPermission permission = new AccessPermission();
        StandardProtectionPolicy policy = new StandardProtectionPolicy(ownerPassword, userPassword, permission);
        policy.setEncryptionKeyLength(128);
        return writePdf(1, size, policy);
    }

    private static byte[] writePdf(int pages, PDRectangle size, StandardProtectionPolicy policy)
            throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            for (int index = 0; index < pages; index++) {
                PDPage page = new PDPage(size);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 16);
                    content.newLineAtOffset(40, size.getHeight() - 60);
                    content.showText("Page " + (index + 1) + "  APPLE  3.50  200");
                    content.endText();
                }
            }
            if (policy != null) {
                document.protect(policy);
            }
            document.save(buffer);
            return buffer.toByteArray();
        }
    }

    private static byte[] decodedBytes(String dataUrl) {
        return Base64.getDecoder().decode(dataUrl.substring(PREFIX.length()));
    }
}
