package ec.rehabelite;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/**
 * Synthetic exam files for the tests (MEJ-11), generated in memory: images and PDFs that carry recognizable metadata
 * ({@link #SECRET}) so the tests can check it is removed. No real image or document is ever used.
 */
public final class TestExamFiles {

    /** Text put in every kind of metadata; it must never reach the stored file. */
    public static final String SECRET = "SyntheticSecretMetadata";

    private TestExamFiles() {
    }

    /** A JPEG with an EXIF segment (orientation and a description), an XMP segment and a comment. */
    public static byte[] jpegWithMetadata(int width, int height, int orientation) {
        byte[] plain = image(width, height, "jpg");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2); // SOI
        segment(out, 0xE1, exif(orientation));
        segment(out, 0xE1, ("http://ns.adobe.com/xap/1.0/\0<x:xmpmeta>" + SECRET + "</x:xmpmeta>")
                .getBytes(StandardCharsets.US_ASCII));
        segment(out, 0xFE, (SECRET + " comment").getBytes(StandardCharsets.US_ASCII));
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }

    /** A PNG with tEXt, iTXt and tIME chunks before the image data. */
    public static byte[] pngWithMetadata(int width, int height) {
        byte[] plain = image(width, height, "png");
        int afterHeader = 8 + 25; // signature and IHDR chunk
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, afterHeader);
        chunk(out, "tEXt", ("Author\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
        chunk(out, "iTXt", ("Comment\0\0\0\0\0" + SECRET).getBytes(StandardCharsets.UTF_8));
        chunk(out, "tIME", new byte[] {0x07, (byte) 0xEA, 11, 30, 10, 0, 0});
        out.write(plain, afterHeader, plain.length - afterHeader);
        return out.toByteArray();
    }

    /** A one-page PDF whose document information and XMP carry {@link #SECRET}. */
    public static byte[] pdfWithMetadata() {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            PDDocumentInformation info = new PDDocumentInformation();
            info.setAuthor(SECRET);
            info.setTitle(SECRET);
            document.setDocumentInformation(info);
            PDMetadata metadata = new PDMetadata(document);
            metadata.importXMPMetadata(("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" + SECRET + "</x:xmpmeta>")
                    .getBytes(StandardCharsets.UTF_8));
            document.getDocumentCatalog().setMetadata(metadata);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A one-page PDF protected with a password. */
    public static byte[] encryptedPdf() {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-synthetic", "user-synthetic",
                    new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** An image with a different color in each quarter, so an orientation can be recognized. */
    public static byte[] image(int width, int height, String format) {
        BufferedImage image = quarters(width, height);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A progressive JPEG (SOF2, the scans of the JDK writer) of the four-quarter image, with color sampled 4:2:0. */
    public static byte[] progressiveJpeg(int width, int height) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new IIOImage(quarters(width, height), null, null), param);
            stream.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
    }

    /**
     * A sequential JPEG (SOF0, not progressive) with one scan per component, so its first scan has fewer components
     * than the frame: libjpeg keeps all its coefficients, like a progressive one. The JDK writer cannot write it, so it
     * is put together from three grayscale JPEGs of the same size and quality (the same standard tables): the scan of a
     * grayscale JPEG is exactly a non-interleaved scan of one component. Color 4:4:4, Y a gradient, Cb and Cr flat.
     */
    public static byte[] multiScanSequentialJpeg(int width, int height) {
        byte[] luma = grayJpeg(width, height, true);
        byte[] chroma = grayJpeg(width, height, false);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8});
        copySegments(luma, out, 0xE0); // JFIF: the three components are YCbCr
        copySegments(luma, out, 0xDB); // the quantization table, number 0
        byte[] frame = {0x08, (byte) (height >> 8), (byte) height, (byte) (width >> 8), (byte) width, 3,
            1, 0x11, 0, 2, 0x11, 0, 3, 0x11, 0};
        segment(out, 0xC0, frame);
        copySegments(luma, out, 0xC4); // the standard Huffman tables, numbers 0
        byte[][] scans = {scanData(luma), scanData(chroma), scanData(chroma)};
        for (int component = 1; component <= 3; component++) {
            segment(out, 0xDA, new byte[] {1, (byte) component, 0x00, 0, 63, 0});
            out.writeBytes(scans[component - 1]);
        }
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    /**
     * The same JPEG declaring another size in its frame header: enough to test what is decided from the headers before
     * decoding, without building a large image (decoding it would fail).
     */
    public static byte[] withFrameSize(byte[] jpeg, int width, int height) {
        byte[] copy = jpeg.clone();
        int position = 2;
        while (position + 3 < copy.length) {
            int marker = copy[position + 1] & 0xFF;
            int length = ((copy[position + 2] & 0xFF) << 8) | (copy[position + 3] & 0xFF);
            if (marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                copy[position + 5] = (byte) (height >> 8);
                copy[position + 6] = (byte) height;
                copy[position + 7] = (byte) (width >> 8);
                copy[position + 8] = (byte) width;
                return copy;
            }
            position += 2 + length;
        }
        throw new IllegalArgumentException("Not a JPEG with a frame header");
    }

    /**
     * A PNG of one flat color written by hand, of any bit depth and color type (2: RGB, 6: RGBA, 0: gray): even a large
     * one is a few KB and is built at once, while its decoded image takes width × height × bytes per pixel.
     */
    public static byte[] blankPng(int width, int height, int bitDepth, int colorType) {
        int channels = switch (colorType) {
            case 2 -> 3;
            case 6 -> 4;
            case 4 -> 2;
            default -> 1;
        };
        int rowBytes = 1 + width * channels * bitDepth / 8;
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] row = new byte[rowBytes]; // filter 0 and all samples 0 (black, transparent)
        byte[] buffer = new byte[64 * 1024];
        for (int y = 0; y < height; y++) {
            deflater.setInput(row);
            while (!deflater.needsInput()) {
                data.write(buffer, 0, deflater.deflate(buffer));
            }
        }
        deflater.finish();
        while (!deflater.finished()) {
            data.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        header.writeBytes(int32(width));
        header.writeBytes(int32(height));
        header.writeBytes(new byte[] {(byte) bitDepth, (byte) colorType, 0, 0, 0});
        chunk(out, "IHDR", header.toByteArray());
        chunk(out, "IDAT", data.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static byte[] grayJpeg(int width, int height, boolean gradient) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        byte[] pixels = ((java.awt.image.DataBufferByte) image.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = (byte) (gradient ? (x * 255 / Math.max(1, width - 1)) : 128);
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "jpg", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Copies every segment with that marker, up to the start of the scan. */
    private static void copySegments(byte[] jpeg, ByteArrayOutputStream out, int wanted) {
        int position = 2;
        while (position + 3 < jpeg.length && (jpeg[position + 1] & 0xFF) != 0xDA) {
            int length = ((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF);
            if ((jpeg[position + 1] & 0xFF) == wanted) {
                out.write(jpeg, position, 2 + length);
            }
            position += 2 + length;
        }
    }

    /** The entropy-coded data of the only scan of a JPEG: after its header, up to the final EOI. */
    private static byte[] scanData(byte[] jpeg) {
        int position = 2;
        while ((jpeg[position + 1] & 0xFF) != 0xDA) {
            position += 2 + (((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF));
        }
        int start = position + 2 + (((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF));
        return java.util.Arrays.copyOfRange(jpeg, start, jpeg.length - 2);
    }

    private static BufferedImage quarters(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height / 2);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height / 2);
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, height / 2, width, height - height / 2);
        graphics.dispose();
        return image;
    }

    /** Whether the bytes contain the text, as ASCII. */
    public static boolean contains(byte[] bytes, String text) {
        return new String(bytes, StandardCharsets.ISO_8859_1).contains(text);
    }

    /** Whether a JPEG has an APP1 to APP15 or a comment segment before its image data. */
    public static boolean hasJpegMetadata(byte[] jpeg) {
        int position = 2;
        while (position + 3 < jpeg.length) {
            int marker = jpeg[position + 1] & 0xFF;
            if (marker == 0xDA) {
                return false;
            }
            if ((marker >= 0xE1 && marker <= 0xEF) || marker == 0xFE) {
                return true;
            }
            position += 2 + (((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF));
        }
        return false;
    }

    private static byte[] exif(int orientation) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8}); // big endian, first IFD at 8
        byte[] description = (SECRET + "\0").getBytes(StandardCharsets.US_ASCII);
        int descriptionOffset = 8 + 2 + 2 * 12 + 4;
        out.writeBytes(new byte[] {0, 2});
        // ImageDescription (0x010E), ASCII
        out.writeBytes(new byte[] {0x01, 0x0E, 0, 2});
        out.writeBytes(int32(description.length));
        out.writeBytes(int32(descriptionOffset));
        // Orientation (0x0112), SHORT, 1 value
        out.writeBytes(new byte[] {0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0});
        out.writeBytes(int32(0)); // no next IFD
        out.writeBytes(description);
        return out.toByteArray();
    }

    private static byte[] int32(int value) {
        return new byte[] {(byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    private static void segment(ByteArrayOutputStream out, int marker, byte[] data) {
        int length = data.length + 2;
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) marker, (byte) (length >>> 8), (byte) length});
        out.writeBytes(data);
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.writeBytes(int32(data.length));
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.writeBytes(int32((int) crc.getValue()));
    }

}
