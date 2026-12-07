package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * 附件最小化（ai-integration-plan §6.4 第 5 步）：先卡字节与像素上限，再解码、缩放、重编码成 JPEG，
 * EXIF 与 GPS 随重编码一起丢弃——客户端「已清理」不算数，上传参数由调用方控制，
 * 微信侧的临时文件本身就可能带定位信息。
 *
 * <p>像素上限管的是解码时的内存放大：几百 KB 的图解开可以是几十亿像素，一张就能把请求线程连队列一起拖死，
 * 而这条链路没有任何监控会告诉我们。超限一律拒收并让供应商重拍，不发起外呼。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public final class AiImageSupport {

    /** 单张原图字节上限，与上传接口的 20MB 之间留一层，超限的图本来也不该进模型 */
    private static final int MAX_SOURCE_BYTES = 8 * 1024 * 1024;

    /** 解码前的总像素上限，按宽×高判，不等真正解出来再判 */
    private static final long MAX_PIXELS = 40_000_000L;

    /** 重编码后的长边上限，也是读取时抽稀的目标 */
    private static final int MAX_EDGE = 2048;

    /** 缩到这一档还压不进字节上限就拒收，再小模型也读不清价目表了 */
    private static final int MIN_EDGE = 512;

    /** 内联 base64 的成品上限，对应 §6.2 给本地模型的「压到 ≤1.5MB」 */
    private static final int MAX_RESULT_BYTES = 1_500_000;

    /** JDK 自带 ImageIO 能解的位图；webp 没有内置解码器，只能拒收 */
    private static final Set<String> DECODABLE = Set.of("jpg", "jpeg", "png", "bmp", "gif");

    private static final float[] QUALITY_LADDER = {0.85f, 0.75f, 0.65f, 0.55f};

    static {
        // 服务器常以只读目录启动，默认的磁盘缓存流会在临时目录写不下而直接抛异常
        ImageIO.setUseCache(false);
    }

    private AiImageSupport() {
    }

    public static boolean isDecodable(String ext) {
        return ext != null && DECODABLE.contains(ext.toLowerCase(Locale.ROOT));
    }

    /** 长边上限给同包的 PDF 渲染侧复用，避免两处各写一个数把页图撑出两套口径 */
    static int maxEdge() {
        return MAX_EDGE;
    }

    /**
     * 把附件重编码成可直接内联的 data URL。
     *
     * @throws BusinessException 超字节、超像素、格式解不开或压不进上限——调用侧据此拒收，不发起外呼
     */
    public static String jpegDataUrl(byte[] source) {
        if (source == null || source.length == 0) {
            throw reject("报价图片为空，请重新拍照或选择文件");
        }
        if (source.length > MAX_SOURCE_BYTES) {
            throw reject("报价图片超过 8MB，请重新拍照后再传");
        }
        String dataUrl = jpegDataUrl(decode(source), MAX_RESULT_BYTES);
        if (dataUrl == null) {
            throw reject("报价图片压缩后仍然过大，请改拍清晰近景或分成多张上传");
        }
        return dataUrl;
    }

    /**
     * 已经拿到位图（PDF 渲染出的页图）时复用同一条缩放压缩链。
     *
     * @param maxBytes 内联预算，多页附件要按页数分摊，否则三页就是单图上限的三倍请求体
     * @return 压不进预算时返回 null，由调用侧按自己的上下文给文案
     */
    public static String jpegDataUrl(BufferedImage image, int maxBytes) {
        for (int edge = MAX_EDGE; edge >= MIN_EDGE; edge = edge * 3 / 4) {
            BufferedImage frame = fit(image, edge);
            for (float quality : QUALITY_LADDER) {
                byte[] jpeg = encode(frame, quality);
                if (jpeg.length <= maxBytes) {
                    return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg);
                }
            }
        }
        return null;
    }

    /**
     * 先只读头部拿宽高，按长边抽稀后再解，避免为一张超大图把整幅位图放进内存
     */
    private static BufferedImage decode(byte[] source) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw reject("图片格式无法解析，请改用手机相机拍摄的 JPG/PNG 照片");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw reject("报价图片像素过高，请重新拍照后再传");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int subsampling = (int) Math.min(8L, Math.ceil((double) Math.max(width, height) / MAX_EDGE));
                if (subsampling > 1) {
                    param.setSourceSubsampling(subsampling, subsampling, 0, 0);
                }
                // 只取首帧：GIF 的后续帧是动画，价目表用不上
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw reject("图片读取失败，请重新拍照后再传");
        }
    }

    /**
     * 缩到长边不超过 edge，并铺白底压平透明通道——带 alpha 的 PNG 直接写 JPEG 会整片发黑
     */
    private static BufferedImage fit(BufferedImage source, int edge) {
        int longest = Math.max(source.getWidth(), source.getHeight());
        double ratio = longest <= edge ? 1D : (double) edge / longest;
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        if (ratio >= 1D && source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /**
     * 元数据传 null：JPEG 写出侧只留 JFIF，原图里的 EXIF 与 GPS 不会被带进来
     */
    private static byte[] encode(BufferedImage image, float quality) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw reject("服务端缺少 JPEG 编码器，请联系管理员");
        }
        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream();
             ImageOutputStream out = ImageIO.createImageOutputStream(buffer)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(image, null, null), param);
            out.flush();
            return buffer.toByteArray();
        } catch (Exception e) {
            throw reject("图片重编码失败，请重新拍照后再传");
        } finally {
            writer.dispose();
        }
    }

    private static BusinessException reject(String message) {
        return new BusinessException("AI_IMAGE_REJECTED", message);
    }
}
