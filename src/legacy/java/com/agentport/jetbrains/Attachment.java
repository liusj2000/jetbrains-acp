package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.ImageIcon;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;
import static com.agentport.jetbrains.AcpClient.obj;

/** Immutable copy of explicitly selected content. No local path or temporary image file is sent. */
final class Attachment {
    static final int MAX_FILES = 8, MAX_FILE = 8 << 20, MAX_TOTAL = 12 << 20, MAX_TEXT = 512 << 10;
    final String name;
    final int bytes;
    final boolean image;
    final JsonObject block;
    final ImageIcon preview;

    private Attachment(String name, int bytes, JsonObject block, BufferedImage picture) {
        this.name = name;
        this.bytes = bytes;
        this.block = block;
        image = picture != null;
        if (picture == null) preview = null;
        else {
            double factor = 32.0 / Math.max(picture.getWidth(), picture.getHeight());
            BufferedImage small = new BufferedImage(Math.max(1, (int)(picture.getWidth() * factor)),
                    Math.max(1, (int)(picture.getHeight() * factor)), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = small.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(picture, 0, 0, small.getWidth(), small.getHeight(), null);
            } finally { g.dispose(); }
            preview = new ImageIcon(small);
        }
    }

    private static String uri(String name) throws IOException {
        try { return new URI("attachment", "", "/" + name, null).toString(); }
        catch (URISyntaxException e) { throw new IOException("附件名无效", e); }
    }

    private static void checkDimensions(int w, int h) throws IOException {
        if (w <= 0 || h <= 0 || (long) w * h > 16_000_000L || w > 16384 || h > 16384)
            throw new IOException("图片尺寸无效或超过 1600 万像素");
    }

    static Attachment clipboard(Image source, String name) throws IOException {
        if (source == null) throw new IOException("剪贴板中没有可读取的图片");
        ImageIcon loaded = new ImageIcon(source);
        int w = loaded.getIconWidth(), h = loaded.getIconHeight();
        checkDimensions(w, h);
        BufferedImage picture = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        try {
            if (!g.drawImage(source, 0, 0, null)) throw new IOException("图片尚未就绪，请重新复制");
        } finally { g.dispose(); }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(picture, "png", out)) throw new IOException("无法编码 PNG");
        return picture(name, out.toByteArray(), "image/png", picture);
    }

    private static Attachment picture(String name, byte[] data, String mime, BufferedImage picture) throws IOException {
        if (data.length > MAX_FILE) throw new IOException("单张图片不能超过 8 MiB");
        return new Attachment(name, data.length, obj("type", "image", "uri", uri(name),
                "mimeType", mime, "data", Base64.getEncoder().encodeToString(data)), picture);
    }

    static Attachment file(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("请选择普通文件，不能添加目录或符号链接");
        String name = path.getFileName().toString();
        if (name.chars().anyMatch(Character::isISOControl)) throw new IOException("文件名含控制字符");
        if (Files.size(path) > MAX_FILE) throw new IOException("单个附件不能超过 8 MiB");
        byte[] data;
        try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            data = input.readNBytes(MAX_FILE + 1);
        }
        if (data.length == 0 || data.length > MAX_FILE) throw new IOException("附件为空或超过 8 MiB");
        try (MemoryCacheImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (readers.hasNext()) {
                ImageReader reader = readers.next();
                try {
                    reader.setInput(stream, true, true);
                    checkDimensions(reader.getWidth(0), reader.getHeight(0));
                    BufferedImage picture = reader.read(0);
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (format.equals("png") || format.equals("jpeg") || format.equals("gif"))
                        return picture(name, data, "image/" + format, picture);
                    return clipboard(picture, name + ".png");
                } finally { reader.dispose(); }
            }
        }
        boolean pdf = data.length >= 5 && new String(data, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-");
        String lower = name.toLowerCase(Locale.ROOT);
        if (!pdf && lower.matches(".*\\.(png|jpg|jpeg|gif|bmp|pdf|webp)"))
            throw new IOException("文件格式无效或不支持，请转换成 PNG、JPEG 或 PDF");
        JsonObject resource = obj("uri", uri(name), "mimeType", pdf ? "application/pdf" : "text/plain");
        if (pdf) resource.addProperty("blob", Base64.getEncoder().encodeToString(data));
        else {
            if (data.length > MAX_TEXT) throw new IOException("文本附件不能超过 512 KiB");
            boolean utf16 = data.length >= 2 && ((data[0] == -1 && data[1] == -2) || (data[0] == -2 && data[1] == -1));
            String text;
            try {
                Charset charset = utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8;
                text = charset.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            } catch (CharacterCodingException ex) {
                throw new IOException("不支持的二进制或编码，请转换为 UTF-8 文本、图片或 PDF");
            }
            if (text.startsWith("\ufeff")) text = text.substring(1);
            if (text.isEmpty() || text.indexOf('\0') >= 0) throw new IOException("不能发送空文本或二进制数据");
            resource.addProperty("text", text);
        }
        return new Attachment(name, data.length, obj("type", "resource", "resource", resource), null);
    }

    @Override public String toString() { return name + "  (" + ((bytes + 1023) / 1024) + " KiB)"; }
}
