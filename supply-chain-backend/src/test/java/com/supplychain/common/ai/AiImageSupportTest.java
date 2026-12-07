package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 附件最小化不是压缩质量问题，是两道闸：字节与像素要在真正解码之前挡住（一张几百 KB 的图解开可以是几十亿像素），
 * EXIF/GPS 必须随重编码一起丢掉——客户端「已清理」不算数，微信侧的临时文件本身就带定位。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class AiImageSupportTest {

    /** SOI 之后插一段 APP1：长度 0x16 + "Exif\0\0" + 只有一张空 IFD 的 TIFF 头 */
    private static final byte[] EXIF_APP1 = hex("FFE1001645786966000049492A0008000000000000000000");

    private static final String PREFIX = "data:image/jpeg;base64,";

    @Test
    void onlyBitmapsImageIoCanReadAreDecodable() {
        assertTrue(AiImageSupport.isDecodable("jpg"));
        assertTrue(AiImageSupport.isDecodable("JPEG"));
        assertTrue(AiImageSupport.isDecodable("png"));
        assertTrue(AiImageSupport.isDecodable("bmp"));
        assertTrue(AiImageSupport.isDecodable("gif"));
        assertFalse(AiImageSupport.isDecodable("webp"));
        assertFalse(AiImageSupport.isDecodable("heic"));
        assertFalse(AiImageSupport.isDecodable("pdf"));
        assertFalse(AiImageSupport.isDecodable(null));
    }

    @Test
    void emptyAndOversizedSourcesAreRejected() {
        assertEquals("AI_IMAGE_REJECTED", assertThrows(BusinessException.class,
                () -> AiImageSupport.jpegDataUrl(null)).getErrorCode());
        assertTrue(assertThrows(BusinessException.class,
                () -> AiImageSupport.jpegDataUrl(new byte[0])).getMessage().contains("报价图片为空"));
        assertTrue(assertThrows(BusinessException.class,
                () -> AiImageSupport.jpegDataUrl(new byte[8 * 1024 * 1024 + 1]))
                .getMessage().contains("超过 8MB"));
    }

    /**
     * 像素上限管的是解码时的内存放大，所以只改 IHDR 声明的宽高就能验证：
     * 解出 9000×9000 的位图之前就该拒收
     */
    @Test
    void declaredPixelCountIsCheckedBeforeDecoding() throws IOException {
        byte[] png = resizePngHeader(bytes(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png"),
                9000, 9000);
        assertTrue(pngLayoutAssumptionHolds(png));

        BusinessException error = assertThrows(BusinessException.class, () -> AiImageSupport.jpegDataUrl(png));

        assertEquals("AI_IMAGE_REJECTED", error.getErrorCode());
        assertTrue(error.getMessage().contains("像素过高"));
    }

    /** JDK 没有 webp 解码器，拒收比交给模型猜要强 */
    @Test
    void undecodableBytesAreRejected() {
        byte[] webpLike = "RIFF2222WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);

        assertTrue(assertThrows(BusinessException.class,
                () -> AiImageSupport.jpegDataUrl(webpLike)).getMessage().contains("无法解析"));
    }

    @Test
    void jpegOutputCarriesNoExifOrGps() throws IOException {
        byte[] source = withExif(bytes(gradient(120, 90), "jpg"));
        assertTrue(containsAscii(source, "Exif"));

        byte[] result = Base64.getDecoder().decode(AiImageSupport.jpegDataUrl(source).substring(PREFIX.length()));

        assertFalse(containsAscii(result, "Exif"));
        assertFalse(containsAscii(result, "GPS"));
        assertEquals(0xFF, result[0] & 0xFF);
        assertEquals(0xD8, result[1] & 0xFF);
    }

    @Test
    void transparentPngIsFlattenedOntoWhite() throws IOException {
        BufferedImage argb = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        argb.setRGB(23, 23, 0xFFFF0000);

        BufferedImage out = read(AiImageSupport.jpegDataUrl(bytes(argb, "png")));

        int corner = out.getRGB(0, 0);
        assertTrue(((corner >> 16) & 0xFF) > 240 && ((corner >> 8) & 0xFF) > 240 && (corner & 0xFF) > 240,
                "透明区要铺白底而不是发黑，实际 " + Integer.toHexString(corner));
        int dot = out.getRGB(23, 23);
        assertTrue(((dot >> 16) & 0xFF) > ((dot >> 8) & 0xFF) + 40, "不透明的红色标记要留得出来");
    }

    @Test
    void longEdgeStaysWithinTheCapAndBudget() throws IOException {
        BufferedImage out = read(AiImageSupport.jpegDataUrl(bytes(gradient(3000, 1200), "jpg")));

        assertTrue(Math.max(out.getWidth(), out.getHeight()) <= 2048,
                "长边 " + out.getWidth() + "x" + out.getHeight() + " 没收敛到上限内");
        assertFalse(out.getColorModel().hasAlpha());
    }

    @Test
    void dataUrlIsInlineReady() throws IOException {
        String dataUrl = AiImageSupport.jpegDataUrl(bytes(gradient(200, 160), "jpg"));

        assertTrue(dataUrl.startsWith(PREFIX));
        assertTrue(dataUrl.length() <= 1_500_000 * 4 / 3 + PREFIX.length());
    }

    private static byte[] bytes(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ImageIO.write(image, format, buffer);
        return buffer.toByteArray();
    }

    private static BufferedImage gradient(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                image.setRGB(x, y, (x * 7 + y * 13) & 0xFFFFFF);
            }
        }
        return image;
    }

    private static BufferedImage read(String dataUrl) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(
                Base64.getDecoder().decode(dataUrl.substring(PREFIX.length()))));
    }

    private static byte[] withExif(byte[] jpeg) {
        byte[] out = new byte[jpeg.length + EXIF_APP1.length];
        System.arraycopy(jpeg, 0, out, 0, 2);
        System.arraycopy(EXIF_APP1, 0, out, 2, EXIF_APP1.length);
        System.arraycopy(jpeg, 2, out, 2 + EXIF_APP1.length, jpeg.length - 2);
        return out;
    }

    /** 改完 IHDR 的宽高要重算这一段与其后的 CRC，否则读取侧连头都不认 */
    private static byte[] resizePngHeader(byte[] png, int width, int height) {
        ByteBuffer buffer = ByteBuffer.wrap(png);
        buffer.position(16);
        buffer.putInt(width);
        buffer.putInt(height);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        buffer.position(29);
        buffer.putInt((int) crc.getValue());
        return png;
    }

    private static boolean pngLayoutAssumptionHolds(byte[] png) {
        return (png[0] & 0xFF) == 0x89 && png[12] == 'I' && png[13] == 'H'
                && ByteBuffer.wrap(png, 8, 4).getInt() == 13;
    }

    private static boolean containsAscii(byte[] bytes, String needle) {
        byte[] pattern = needle.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int index = 0; index + pattern.length <= bytes.length; index++) {
            for (int offset = 0; offset < pattern.length; offset++) {
                if (bytes[index + offset] != pattern[offset]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int index = 0; index < out.length; index++) {
            out[index] = (byte) Integer.parseInt(value.substring(index * 2, index * 2 + 2), 16);
        }
        return out;
    }
}
